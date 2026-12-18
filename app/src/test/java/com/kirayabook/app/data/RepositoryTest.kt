package com.kirayabook.app.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Repository flows on a real (in-memory) Room database. Dummy names and numbers only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class RepositoryTest {
    private lateinit var db: KirayaDb
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now(IST)

    @Before fun setUp() {
        db = KirayaDb.inMemory(ApplicationProvider.getApplicationContext())
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    private suspend fun oneTenant(rent: Long = 500_000, moveIn: LocalDate = today.withDayOfMonth(1)): String {
        val pid = repo.createProperty("Test House", PropertyType.RENTAL, "Testpur", 2, 1, rent, Numbering.PLAIN)
        val bed = repo.load().emptyBeds(pid).first().second
        val id = repo.addTenant(NewTenant(name = "Test Tenant", phone = "9000000001", bedId = bed.id, rent = rent, moveIn = moveIn), "KB")
        repo.refresh()
        return id
    }

    @Test fun addTenantChargesRentAndPaymentClearsIt() = runTest {
        val id = oneTenant()
        val before = repo.load().tenancy(id)!!
        assertTrue("rent should be charged for the current month", before.due > 0)
        repo.recordPayment(id, before.due, today, "UPI", "", "", "DUES", "KB")
        repo.refresh()
        val after = repo.load().tenancy(id)!!
        assertEquals(0L, after.due)
        assertEquals(1, after.payments.size)
        assertTrue(after.payments.first().receiptNo.startsWith("KB-"))
    }

    @Test fun extraPaymentBecomesAdvance() = runTest {
        val id = oneTenant()
        val due = repo.load().tenancy(id)!!.due
        repo.recordPayment(id, due + 100_000, today, "CASH", "", "", "DUES", "KB")
        repo.refresh()
        assertEquals(100_000L, repo.load().tenancy(id)!!.advance)
    }

    @Test fun undoRestoresEverything() = runTest {
        val id = oneTenant()
        val cp = repo.checkpoint()
        val due = repo.load().tenancy(id)!!.due
        repo.recordPayment(id, due, today, "UPI", "", "", "DUES", "KB")
        repo.refresh()
        assertEquals(0L, repo.load().tenancy(id)!!.due)
        repo.restore(cp)
        val back = repo.load().tenancy(id)!!
        assertEquals(due, back.due)
        assertTrue(back.payments.isEmpty())
    }

    @Test fun backupRoundTripKeepsData() = runTest {
        val id = oneTenant()
        repo.recordPayment(id, 200_000, today, "UPI", "UTR123", "", "DUES", "KB")
        repo.refresh()
        val original = repo.load().tenancy(id)!!
        val bytes = BackupFile.encode(repo.exportData(), "123456")

        try {
            BackupFile.decode(bytes, "654321")
            fail("wrong PIN must not open the backup")
        } catch (_: WrongPinException) {
        }

        repo.deleteAll()
        assertTrue(repo.load().tenancies.isEmpty())
        repo.importData(BackupFile.decode(bytes, "123456"))
        val restored = repo.load().tenancy(id)!!
        assertEquals(original.name, restored.name)
        assertEquals(original.due, restored.due)
        assertEquals(original.payments.map { it.receiptNo }, restored.payments.map { it.receiptNo })
    }

    @Test fun notABackupFileIsRejected() {
        try {
            BackupFile.decode("hello".toByteArray(), "123456")
            fail("random bytes must not decode")
        } catch (_: BadBackupException) {
        }
    }

    @Test fun moveOutEndsTenancyAndFreesBed() = runTest {
        val id = oneTenant(moveIn = today.minusMonths(3).withDayOfMonth(1))
        val t = repo.load().tenancy(id)!!
        repo.recordPayment(id, t.due, today, "UPI", "", "", "DUES", "KB")
        repo.refresh()
        val paid = repo.load().tenancy(id)!!
        val plan = MoveOutPlanner.plan(paid, today, prorate = false, shortfall = 0, deductions = emptyList())
        repo.moveOut(paid, plan, "UPI")
        val w = repo.load()
        val ended = w.tenancy(id)!!
        assertTrue(ended.isEnded)
        assertEquals(2, w.emptyBeds(ended.property.id).size)
    }
}
