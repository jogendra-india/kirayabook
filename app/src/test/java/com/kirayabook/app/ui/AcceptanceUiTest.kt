package com.kirayabook.app.ui

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.app.KirayaApp
import com.kirayabook.app.MainActivity
import com.kirayabook.app.R
import com.kirayabook.app.data.IST
import com.kirayabook.app.data.NewTenant
import com.kirayabook.rules.MessageComposer
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URLDecoder
import java.time.LocalDate

/** Spec acceptance tests that need the real screens (AC-3, AC-UX-1, 2, 5, 9). Dummy data only. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestKirayaApp::class, qualifiers = "en-w411dp-h823dp-xhdpi")
class AcceptanceUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val today: LocalDate = LocalDate.now(IST)
    private val app get() = ApplicationProvider.getApplicationContext<KirayaApp>()
    private fun str(@StringRes id: Int) = app.getString(id)

    /** One house with 2 rooms and one tenant who owes this month's rent. */
    private fun seed(upi: Boolean = true): String = runBlocking {
        val c = app.container
        val st = c.settingsStore
        st.setLanguage("en")
        if (upi) {
            st.setUpi("test.owner@upi", "")
            st.setUpiAsked()
        }
        st.setNotifAsked()
        st.setOwner("Test Owner", "9000000009", "", "")
        val pid = c.repo.createProperty("Test House", PropertyType.RENTAL, "Testpur", 2, 1, 500_000, Numbering.PLAIN)
        st.setCurrentProperty(pid)
        val bed = c.repo.load().emptyBeds(pid).first().second
        val id = c.repo.addTenant(NewTenant(name = "Test Tenant", phone = "9000000001", bedId = bed.id, rent = 500_000, moveIn = today.withDayOfMonth(1)), "KB")
        c.repo.refresh()
        id
    }

    private fun idle() {
        compose.waitForIdle()
        Thread.sleep(50)
        compose.waitForIdle()
    }

    @Test fun acUx1_fullPaymentFromHomeTakesTwoTaps() {
        val id = seed()
        assertTrue(runBlocking { app.container.repo.load().tenancy(id)!!.due } > 0)
        ActivityScenario.launch(MainActivity::class.java).use {
            idle()
            // Tap 1: Received on the tenant's row.
            compose.onAllNodes(hasText(str(R.string.received_btn)) and hasClickAction()).onFirst().performClick()
            idle()
            // Tap 2: Save in the sheet (the amount is already the full due).
            compose.onAllNodes(hasText(str(R.string.save)) and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(5_000) { runBlocking { app.container.repo.load().tenancy(id)!!.payments.isNotEmpty() } }
            assertEquals(0L, runBlocking { app.container.repo.load().tenancy(id)!!.due })
        }
    }

    @Test fun acUx1_reminderOpensTheMessageInOneTap() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            idle()
            compose.onAllNodes(hasContentDescription(str(R.string.remind_whatsapp)) and hasClickAction()).onFirst().performClick()
            var started: Intent? = null
            compose.waitUntil(5_000) {
                started = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
                started != null
            }
            val i = started!!
            val inner = if (i.action == Intent.ACTION_CHOOSER) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: i else i
            // WhatsApp first, then wa.me, then SMS: no WhatsApp in tests, so any of them may open.
            val text = inner.getStringExtra(Intent.EXTRA_TEXT) ?: inner.getStringExtra("sms_body") ?: URLDecoder.decode(inner.dataString ?: "", "UTF-8")
            assertTrue("the reminder should name the tenant: $text", text.contains("Test Tenant"))
            assertTrue("the reminder should carry the UPI ID: $text", text.contains("test.owner@upi"))
        }
    }

    @Test fun acUx2_addTenantWithOnlyTheRequiredFields() {
        seed()
        ActivityScenario.launch(MainActivity::class.java).use {
            idle()
            compose.runOnIdle { app.container.nav.push(Screen.TenantForm()) }
            idle()
            compose.onAllNodes(hasSetTextAction() and hasText(str(R.string.name), substring = true)).onFirst().performTextInput("Test Newcomer")
            compose.onAllNodes(hasSetTextAction() and hasText(str(R.string.phone), substring = true)).onFirst().performTextInput("9000000002")
            compose.onAllNodes(hasText(str(R.string.pick_room), substring = true) and hasClickAction()).onFirst().performClick()
            idle()
            compose.onAllNodes(hasClickAction() and hasAnyAncestor(isPopup())).onFirst().performClick()
            idle()
            // Rent comes from the room and move-in defaults to today: nothing else to fill.
            compose.onAllNodes(hasText(str(R.string.save)) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(5_000) { runBlocking { app.container.repo.load().tenancies.any { it.name == "Test Newcomer" } } }
            val t = runBlocking { app.container.repo.load().tenancies.first { it.name == "Test Newcomer" } }
            assertEquals(500_000L, t.currentRent)
        }
    }

    @Test fun ac3_upiIdWithoutAtIsRefused() {
        seed(upi = false)
        ActivityScenario.launch(MainActivity::class.java).use {
            idle()
            val field = compose.onAllNodes(hasSetTextAction() and hasText(str(R.string.upi_id), substring = true)).onFirst()
            field.performTextInput("testowner")
            compose.onAllNodes(hasText(str(R.string.save)) and hasClickAction()).onFirst().performClick()
            idle()
            assertEquals("Enter a UPI ID like name@okhdfcbank", str(R.string.err_upi))
            compose.onAllNodes(hasText(str(R.string.err_upi), substring = true)).onFirst().assertExistsCompat()
            assertEquals("", runBlocking { app.container.settings.first { it != null }!!.upiVpa })

            field.performTextReplacement("test.owner@upi")
            compose.onAllNodes(hasText(str(R.string.save)) and hasClickAction()).onFirst().performClick()
            compose.waitUntil(5_000) { runBlocking { app.container.settings.first { it != null }!!.upiVpa } == "test.owner@upi" }
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() {
        assertNotNull(fetchSemanticsNode())
    }

    // ------------------------------------------------------------------ words and languages

    private fun strings(dir: String): Map<String, String> {
        val f = File(System.getProperty("user.dir"), "src/main/res/$dir/strings.xml")
        return Regex("<string name=\"([^\"]+)\">(.*?)</string>").findAll(f.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun templates(): List<String> = MessageComposer::class.java.declaredFields
        .filter { it.type == String::class.java }
        .mapNotNull { f -> runCatching { f.isAccessible = true; f.get(null) as? String }.getOrNull() }

    @Test fun acUx5_noAccountingWords() {
        val banned = Regex("\\b(credit|debit|ledger|invoice|allocation)s?\\b|क्रेडिट|डेबिट|लेजर|लेज़र|इनवॉइस|इनवॉयस", RegexOption.IGNORE_CASE)
        val texts = strings("values").values + strings("values-hi").values + templates()
        assertTrue(templates().isNotEmpty())
        val hits = texts.filter { banned.containsMatchIn(it) }
        assertTrue("Words the owner should never see: $hits", hits.isEmpty())
    }

    @Test fun acUx9_everyStringHasHindiAndNoEnglishIsLeftOver() {
        val en = strings("values")
        val hi = strings("values-hi")
        val missing = en.keys - hi.keys - setOf("app_name")
        assertTrue("No Hindi for: $missing", missing.isEmpty())
        // Brand and payment names stay as they are; everything else must differ from English.
        val sameOk = setOf("mode_upi", "app_name")
        val untranslated = hi.filter { (k, v) -> k !in sameOk && v == en[k] }.keys
        assertTrue("Left in English: $untranslated", untranslated.isEmpty())
        val latinOnly = hi.filter { (k, v) -> k !in sameOk && v.none { it in '\u0900'..'\u097F' } }.keys
        assertTrue("Hindi strings with no Hindi letters: $latinOnly", latinOnly.isEmpty())
    }
}
