package com.kirayabook.app.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.app.AppContainer
import com.kirayabook.app.KirayaApp
import com.kirayabook.app.MainActivity
import com.kirayabook.app.data.IST
import com.kirayabook.app.data.KirayaDb
import com.kirayabook.app.data.ExpenseEntity
import com.kirayabook.app.data.NewTenant
import com.kirayabook.app.data.SettingsStore
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.util.UUID

private fun isWordChar(ch: Char): Boolean {
    val t = Character.getType(ch)
    return ch.isLetterOrDigit() || t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
}

/** Texts on screen squeezed so narrow that a word breaks after a few letters. */
fun brokenWords(compose: ComposeTestRule): List<String> {
    val nodes = compose.onAllNodes(SemanticsMatcher("has text") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true)
        .fetchSemanticsNodes()
    val out = mutableListOf<String>()
    compose.runOnIdle {
        for (n in nodes) {
            val action = n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            val results = mutableListOf<TextLayoutResult>()
            if (action(results) != true) continue
            for (r in results) {
                val text = r.layoutInput.text.text
                for (i in 0 until r.lineCount - 1) {
                    val end = r.getLineEnd(i, visibleEnd = false)
                    // Android breaks inside a word only when the word is wider than the line.
                    // A long name doing that at 2x font is fine; a line of a few letters is the
                    // squeezed-button bug ("R/e/c/e/i/v/e/d").
                    val lineChars = end - r.getLineStart(i)
                    if (end in 1 until text.length && isWordChar(text[end - 1]) && isWordChar(text[end]) && lineChars < 7) {
                        out += "\"$text\" breaks after \"${text.substring(0, end)}\""
                        break
                    }
                }
            }
        }
    }
    return out
}


/** The app with an in-memory database, a fresh settings file and no background work. */
class TestKirayaApp : KirayaApp() {
    override val runsBackgroundWork: Boolean = false
    override fun createContainer(): AppContainer = AppContainer(
        this,
        KirayaDb.inMemory(this),
        SettingsStore(
            this,
            PreferenceDataStoreFactory.create(produceFile = { File(filesDir, "test-${UUID.randomUUID()}.preferences_pb") }),
        ),
    )

    // Robolectric ends the app after each test. Without this, the old app's live view kept
    // querying its database while the next test started, and that query failed there
    // ("Illegal connection pointer", reported as uncaught exceptions before the test).
    override fun onTerminate() {
        container.close()
        super.onTerminate()
    }
}

/**
 * Every main screen on a small phone with a large font, in light and dark, English and Hindi.
 * Fails when any text is squeezed so a word breaks after a few letters (the "R/e/c/e/i/v/e/d"
 * bug from a 5" phone).
 * Pictures of each screen go to app/build/screens for a look by eye; CI uploads them.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestKirayaApp::class)
class SmallScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val today: LocalDate = LocalDate.now(IST)

    private class Ids(val pid: String, val dueTenant: String, val paidTenant: String, val payment: String, val room: String)

    private fun seed(hindi: Boolean): Ids = runBlocking {
        val c = ApplicationProvider.getApplicationContext<KirayaApp>().container
        val st = c.settingsStore
        st.setLanguage(if (hindi) "hi" else "en")
        st.setUpi("test.owner@upi", "")
        st.setUpiAsked()
        st.setNotifAsked()
        st.setOwner("Test Owner", "9000000009", "", "")
        val repo = c.repo
        val pid = repo.createProperty("Shanti Ladies PG Hostel", PropertyType.PG, "Testpur", 4, 2, 650_000, Numbering.PLAIN)
        st.setCurrentProperty(pid)
        val beds = repo.load().emptyBeds(pid)
        val due = repo.addTenant(
            NewTenant(
                name = "Venkataramanan Subramaniam", phone = "9000000001", bedId = beds[0].second.id, rent = 650_000,
                moveIn = today.minusMonths(2).withDayOfMonth(5), deposit = 1_300_000, phone2 = "9000000002",
            ),
            "KB",
        )
        val paid = repo.addTenant(
            NewTenant(name = "Test Tenant", phone = "9000000003", bedId = beds[1].second.id, rent = 650_000, moveIn = today.withDayOfMonth(1), deposit = 650_000, depositReceivedNow = true),
            "KB",
        )
        val w = repo.load()
        val pay = repo.recordPayment(paid, w.tenancy(paid)!!.due, today, "UPI", "", "", "DUES", "KB")
        repo.recordPayment(due, 200_000, today, "CASH", "", "", "DUES", "KB")
        repo.saveExpense(ExpenseEntity(propertyId = pid, date = today.toString(), type = "REPAIR", amount = 150_000, note = "Water tank cleaning and motor repair"))
        repo.updateProperty(repo.load().property(pid)!!.copy(electricityMode = "METER", commonMeter = true))
        repo.refresh()
        val room = repo.load().tenancy(due)!!.room!!.id
        Ids(pid, due, paid, pay.id, room)
    }

    private fun brokenWords() = brokenWords(compose)

    private fun shoot(name: String) {
        runCatching {
            val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.onFailure { println("screenshot $name failed: $it") }
    }

    private fun runAll(width: Int, font: Float, night: Boolean, hindi: Boolean, a11y: Boolean = false) {
        val lang = if (hindi) "hi" else "en"
        RuntimeEnvironment.setQualifiers("$lang-w${width}dp-h${(width * 16) / 9}dp-${if (night) "night" else "notnight"}-xhdpi")
        RuntimeEnvironment.setFontScale(font)
        val ids = seed(hindi)
        val nav = ApplicationProvider.getApplicationContext<KirayaApp>().container.nav
        val tag = "w${width}_f${(font * 10).toInt()}_${if (night) "dark" else "light"}_$lang"
        val problems = mutableListOf<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            val screens = listOf<Pair<String, () -> Unit>>(
                "home" to { nav.home(0) },
                "rooms" to { nav.home(1) },
                "more" to { nav.home(2) },
                "tenant_due" to { nav.home(0); nav.push(Screen.Tenant(ids.dueTenant)) },
                "tenant_paid" to { nav.home(0); nav.push(Screen.Tenant(ids.paidTenant)) },
                "receipt" to { nav.home(0); nav.push(Screen.Receipt(ids.paidTenant, ids.payment)) },
                "tenant_form" to { nav.home(0); nav.push(Screen.TenantForm()) },
                "edit_tenant" to { nav.home(0); nav.push(Screen.TenantForm(tenancyId = ids.dueTenant)) },
                "room" to { nav.home(1); nav.push(Screen.Room(ids.room)) },
                "readings" to { nav.home(1); nav.push(Screen.Readings(ids.pid)) },
                "move_out" to { nav.home(0); nav.push(Screen.MoveOut(ids.dueTenant)) },
                "reminders" to { nav.home(0); nav.push(Screen.Reminders(ids.pid)) },
                "reports" to { nav.home(2); nav.push(Screen.Reports) },
                "expenses" to { nav.home(2); nav.push(Screen.Expenses) },
                "settings" to { nav.home(2); nav.push(Screen.Settings) },
                "backup" to { nav.home(2); nav.push(Screen.Backup) },
                "properties" to { nav.home(2); nav.push(Screen.Properties) },
                "property_edit" to { nav.home(2); nav.push(Screen.PropertyEdit(ids.pid)) },
                "templates" to { nav.home(2); nav.push(Screen.Templates) },
            )
            for ((name, go) in screens) {
                compose.runOnIdle { go() }
                compose.waitForIdle()
                Thread.sleep(50)
                compose.waitForIdle()
                brokenWords().forEach { problems += "$name: $it" }
                if (a11y) {
                    touchProblems(compose).forEach { problems += "$name: $it" }
                    val (cut, trimmed) = clippedTexts(compose)
                    cut.forEach { problems += "$name: cut off $it" }
                    if (trimmed.isNotEmpty()) println("[$tag] $name trimmed with ellipsis: $trimmed")
                }
                shoot("${tag}_$name")
            }
        }
        assertTrue("Layout problems at $tag:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun w320_bigFont_light_english() = runAll(320, 1.3f, night = false, hindi = false)
    @Test fun w320_hugeFont_dark_english() = runAll(320, 2.0f, night = true, hindi = false)
    // AC-UX-3 and AC-UX-4: 360dp wide, 130% font, both languages.
    @Test fun w360_bigFont_dark_hindi() = runAll(360, 1.3f, night = true, hindi = true, a11y = true)
    @Test fun w360_bigFont_light_english() = runAll(360, 1.3f, night = false, hindi = false, a11y = true)
    @Test fun w320_normalFont_light_hindi() = runAll(320, 1.0f, night = false, hindi = true)
    @Test fun w411_normalFont_light_english() = runAll(411, 1.0f, night = false, hindi = false, a11y = true)
}
