package com.kirayabook.app.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.app.data.IST
import com.kirayabook.app.data.KirayaDb
import com.kirayabook.app.data.NewTenant
import com.kirayabook.app.data.Repository
import com.kirayabook.app.data.Settings
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The texts that go to tenants, checked for the problems seen on a real phone. Dummy data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class ShareTextTest {
    private lateinit var db: KirayaDb
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now(IST)
    private val noName = Settings(languageChosen = true, lang = "en", upiVpa = "test.owner@upi", upiAsked = true)

    @Before fun setUp() {
        db = KirayaDb.inMemory(ApplicationProvider.getApplicationContext())
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    private suspend fun tenant(deposit: Long = 0, depositNow: Boolean = false): String {
        val pid = repo.createProperty("Test PG", PropertyType.PG, "Testpur", 2, 1, 150_000, Numbering.PLAIN)
        val bed = repo.load().emptyBeds(pid).first().second
        return repo.addTenant(
            NewTenant(name = "Test Tenant", phone = "9000000001", bedId = bed.id, rent = 150_000, moveIn = today, deposit = deposit, depositReceivedNow = depositNow),
            "KB",
        )
    }

    private fun assertClean(text: String) {
        assertFalse(text, text.contains("()"))
        assertFalse(text, text.contains("&amp;"))
        assertFalse(text, text.contains("pn=&"))
        assertFalse(text, Regex("(?i)\\bdue due\\b").containsMatchIn(text))
        assertFalse(text, text.contains("{"))
    }

    @Test fun depositIsNotRecordedUnlessTicked() = runTest {
        val id = tenant(deposit = 150_000)
        val t = repo.load().tenancy(id)!!
        assertTrue(t.depositPayments.isEmpty())
        assertEquals(150_000L, t.tenancy.depositAgreed)
    }

    @Test fun reminderWithoutPayeeNameHasNoEmptyBrackets() = runTest {
        val id = tenant()
        val t = repo.load().tenancy(id)!!
        for (hindi in listOf(false, true)) {
            val text = Actions.reminderText(t, noName, hindi)
            assertClean(text)
            assertTrue(text, text.contains("upi://pay?pa=test.owner%40upi&am=1500.00"))
        }
    }

    @Test fun payeeFallsBackToOwnerName() = runTest {
        val id = tenant()
        val t = repo.load().tenancy(id)!!
        val text = Actions.reminderText(t, noName.copy(ownerName = "Test Owner"), false)
        assertTrue(text, text.contains("(Test Owner)"))
        assertTrue(text, text.contains("pn=Test%20Owner"))
    }

    @Test fun depositReceiptSaysDeposit() = runTest {
        val id = tenant(deposit = 150_000, depositNow = true)
        val t = repo.load().tenancy(id)!!
        val p = t.depositPayments.single()
        val en = Actions.receiptText(t, p, noName, false)
        assertTrue(en, en.contains("security deposit"))
        assertClean(en)
        val hi = Actions.receiptText(t, p, noName, true)
        assertTrue(hi, hi.contains("सिक्योरिटी"))
    }
}
