package com.kirayabook.app.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.app.notify.Daily
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Spec acceptance tests that need the database (the pure rules ones are in :rules
 * SpecExamplesTest). Dummy names, phones and ID numbers only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class AcceptanceTest {
    private lateinit var db: KirayaDb
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now(IST)

    @Before fun setUp() {
        db = KirayaDb.inMemory(ApplicationProvider.getApplicationContext())
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    private suspend fun house(rooms: Int = 2): String =
        repo.createProperty("Test House", PropertyType.RENTAL, "Testpur", rooms, 1, 500_000, Numbering.PLAIN)

    private suspend fun tenant(pid: String, name: String, moveIn: LocalDate, bedIndex: Int = 0, deposit: Long = 0, depositNow: Boolean = false, idNumber: String? = null): String {
        val bed = repo.load().emptyBeds(pid)[bedIndex].second
        val id = repo.addTenant(
            NewTenant(
                name = name, phone = "900000000${bedIndex + 1}", bedId = bed.id, rent = 500_000, moveIn = moveIn,
                deposit = deposit, depositReceivedNow = depositNow, idType = idNumber?.let { "AADHAAR" }, idNumber = idNumber,
            ),
            "KB",
        )
        repo.refresh()
        return id
    }

    @Test fun ac16_deletePaymentThenUndoRestoresAllocationsAndReceipt() = runTest {
        val pid = house()
        val id = tenant(pid, "Test Tenant", today.withDayOfMonth(1))
        repo.recordPayment(id, 300_000, today, "UPI", "", "", "DUES", "KB")
        repo.refresh()
        val before = repo.load().tenancy(id)!!
        val payment = before.payments.single()

        val cp = repo.checkpoint()
        repo.deletePayment(payment)
        assertTrue(repo.load().tenancy(id)!!.payments.isEmpty())
        repo.restore(cp)
        repo.refresh()

        val after = repo.load().tenancy(id)!!
        assertEquals(payment.receiptNo, after.payments.single().receiptNo)
        assertEquals(payment.id, after.payments.single().id)
        assertEquals(before.alloc.allocations, after.alloc.allocations)
        assertEquals(before.due, after.due)
    }

    @Test fun ac22_summaryCountsOnlyTenantsWithSomethingDue() = runTest {
        val pid = house()
        val a = tenant(pid, "Test One", today.minusMonths(2).withDayOfMonth(1))
        val b = tenant(pid, "Test Two", today.minusMonths(2).withDayOfMonth(1))
        // Both have the current rent open and are past or near the due date: one summary for 2.
        val w = repo.load()
        val dueBoth = Daily.dueToday(w, today)
        val expect = listOf(a, b).count { w.tenancy(it)!!.rowStatus(today).name in setOf("OVERDUE", "DUE_SOON") }
        assertEquals(expect, dueBoth.first)
        // Everyone paid: nothing to tell, so no notification.
        listOf(a, b).forEach { repo.recordPayment(it, repo.load().tenancy(it)!!.due, today, "UPI", "", "", "DUES", "KB") }
        repo.refresh()
        assertEquals(0, Daily.dueToday(repo.load(), today).first)
    }

    @Test fun ac28_shortDepositLeavesTenantOwingUnderPastTenants() = runTest {
        val pid = house()
        val id = tenant(pid, "Test Ravi", today.withDayOfMonth(1), deposit = 200_000, depositNow = true)
        val t = repo.load().tenancy(id)!!
        val dues = t.due
        assertTrue(dues > 200_000)
        val plan = MoveOutPlanner.plan(t, today, prorate = false, shortfall = 0, deductions = emptyList())
        repo.moveOut(t, plan, "CASH")
        repo.refresh()
        val w = repo.load()
        val ended = w.tenancy(id)!!
        assertTrue(ended.isEnded)
        assertTrue("tenant should still owe after the deposit is used", ended.due in 1..(dues - 200_000))
        assertTrue(w.pastWithDues.any { it.id == id })
    }

    @Test fun ac33_restoreOnCleanInstallKeepsCountsAndBalances() = runTest {
        val pid = house(3)
        val a = tenant(pid, "Test One", today.minusMonths(1).withDayOfMonth(1), deposit = 300_000, depositNow = true, idNumber = "123412341234")
        val b = tenant(pid, "Test Two", today.withDayOfMonth(1))
        repo.recordPayment(a, 250_000, today, "UPI", "UTR1", "", "DUES", "KB")
        repo.recordPayment(b, 700_000, today, "CASH", "", "", "DUES", "KB")
        repo.addCharge(listOf(a), ChargeType.OTHER, 10_000, "Test", today, repeatMonthly = false)
        repo.refresh()
        val before = repo.exportData()
        val balances = repo.load().tenancies.associate { it.id to Triple(it.balance, it.depositHeld, it.payments.size) }
        val bytes = BackupFile.encode(before, "123456")

        // A clean install: a new, empty database.
        db.close()
        db = KirayaDb.inMemory(ApplicationProvider.getApplicationContext())
        repo = Repository(db)
        repo.importData(BackupFile.decode(bytes, "123456"))
        repo.refresh()

        val after = repo.exportData()
        assertEquals(before.tenants.size, after.tenants.size)
        assertEquals(before.tenancies.size, after.tenancies.size)
        assertEquals(before.charges.size, after.charges.size)
        assertEquals(before.payments.size, after.payments.size)
        assertEquals(before.depositTxns.size, after.depositTxns.size)
        assertEquals(before.rooms.size, after.rooms.size)
        assertEquals(before.beds.size, after.beds.size)
        assertEquals(balances, repo.load().tenancies.associate { it.id to Triple(it.balance, it.depositHeld, it.payments.size) })
        assertEquals("123412341234", FieldCrypto.decrypt(repo.load().tenancy(a)!!.tenant.idNumberEnc))
    }

    @Test fun ac34_wrongPinChangesNothing() = runTest {
        val pid = house()
        val id = tenant(pid, "Test Tenant", today.withDayOfMonth(1))
        val bytes = BackupFile.encode(repo.exportData(), "123456")
        repo.recordPayment(id, 100_000, today, "UPI", "", "", "DUES", "KB")
        repo.refresh()
        val before = repo.exportData()
        try {
            repo.importData(BackupFile.decode(bytes, "000000"))
            fail("a wrong PIN must not open the backup")
        } catch (_: WrongPinException) {
        }
        val after = repo.exportData()
        assertEquals(before.payments, after.payments)
        assertEquals(before.charges, after.charges)
    }

    @Test fun ac37_idNumberIsNotStoredPlainAndIsMaskedForDisplay() = runTest {
        val pid = house()
        val id = tenant(pid, "Test Tenant", today.withDayOfMonth(1), idNumber = "5555 6666 7777")
        val stored = db.dao().tenants().single().idNumberEnc
        assertNotNull(stored)
        assertFalse("the ID number must not be readable in the database", stored!!.contains("5555") || stored.contains("7777"))
        assertEquals("5555 6666 7777", FieldCrypto.decrypt(stored))
        assertEquals("XXXX XXXX 7777", FieldCrypto.mask(FieldCrypto.decrypt(repo.load().tenancy(id)!!.tenant.idNumberEnc)))
    }

    /** A tenant who changes rooms mid-period pays for their days in each room. */
    @Test fun electricitySplitFollowsARoomChange() = runTest {
        val pid = house(2)
        val w0 = repo.load()
        val (room1, bed1) = w0.emptyBeds(pid)[0]
        val (room2, bed2) = w0.emptyBeds(pid)[1]
        val start = today.minusDays(20)
        val a = tenant(pid, "Test Mover", today.minusDays(40))
        val prop = repo.load().property(pid)!!
        repo.saveReadings(prop, start, 800, 0, listOf(ReadingInput(room1.id, 1000.0), ReadingInput(room2.id, 500.0)))

        // A moves to room 2 ten days in; B moves into room 1 the same day.
        val moveDay = start.plusDays(10)
        repo.moveTo(repo.load().tenancy(a)!!.tenancy, bed2.id, moveDay)
        assertEquals(bed2.id, repo.load().tenancy(a)!!.tenancy.bedId)
        val b = repo.addTenant(NewTenant(name = "Test Newcomer", phone = "9000000002", bedId = bed1.id, rent = 500_000, moveIn = moveDay), "KB")
        repo.refresh()

        val res = repo.saveReadings(repo.load().property(pid)!!, today, 800, 0, listOf(ReadingInput(room1.id, 1210.0), ReadingInput(room2.id, 600.0)))
        assertTrue(res is Repository.ReadingsResult.Saved)
        val w = repo.load()
        val room1Bill = w.billsFor(room1.id).first()
        assertFalse("room 1 had people in it, so the owner should not pay", room1Bill.ownerPays)

        val elecA = w.tenancy(a)!!.charges.filter { it.chargeType == ChargeType.ELECTRICITY }
        val elecB = w.tenancy(b)!!.charges.filter { it.chargeType == ChargeType.ELECTRICITY }
        // A: 10 days in room 1 plus all of room 2's bill. B: the rest of room 1.
        assertEquals(2, elecA.size)
        assertEquals(1, elecB.size)
        val room1Total = elecA.filter { it.electricityBillId == room1Bill.id }.sumOf { it.amount } + elecB.sumOf { it.amount }
        assertEquals(room1Bill.total, room1Total)
        assertTrue(elecA.first { it.electricityBillId == room1Bill.id }.amount in 1 until room1Bill.total)
        assertEquals(w.billsFor(room2.id).first().total, elecA.first { it.electricityBillId != room1Bill.id }.amount)
    }
}
