package com.kirayabook.app.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.app.AppContainer
import com.kirayabook.app.notify.Widget
import com.kirayabook.app.share.BackupIO
import com.kirayabook.app.share.Photos
import com.kirayabook.app.ui.Actions
import com.kirayabook.app.ui.CsvExport
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.ElectricityMode
import com.kirayabook.rules.ExpenseType
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** Version 1.1 features on a real Room database. Dummy names and numbers only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class NewFeaturesTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val today: LocalDate = LocalDate.now(IST)

    private fun container(db: KirayaDb = KirayaDb.inMemory(ctx)) = AppContainer(
        ctx, db,
        SettingsStore(ctx, PreferenceDataStoreFactory.create(produceFile = { File(ctx.filesDir, "t-${UUID.randomUUID()}.preferences_pb") })),
    )

    private suspend fun house(repo: Repository, rooms: Int = 2): String =
        repo.createProperty("Test House", PropertyType.RENTAL, "Testpur", rooms, 1, 1_000_000, Numbering.PLAIN)

    private suspend fun tenant(repo: Repository, pid: String, n: Int, moveIn: LocalDate, cycle: Int = 1, rent: Long = 1_000_000): String {
        val bed = repo.load().emptyBeds(pid).first().second
        return repo.addTenant(
            NewTenant(name = "Test Tenant $n", phone = "900000000$n", bedId = bed.id, rent = rent, moveIn = moveIn, dueDay = 1, cycleMonths = cycle),
            "KB",
        )
    }

    @Test fun quarterlyTenantIsChargedThreeMonthsAtOnce() = runTest {
        val db = KirayaDb.inMemory(ctx)
        val repo = Repository(db)
        val pid = house(repo)
        val start = today.withDayOfMonth(1)
        val id = tenant(repo, pid, 1, start, cycle = 3)
        val t = repo.load().tenancy(id)!!
        assertEquals(3, t.cycleMonths)
        val rent = t.charges.filter { it.chargeType == ChargeType.RENT }
        assertEquals(1, rent.size)
        assertEquals(3_000_000L, rent.first().amount)
        assertEquals(start.plusMonths(3).minusDays(1).toString(), rent.first().periodEnd)
        assertTrue(Actions.dueRule(ctx, t).isNotBlank())
        db.close()
    }

    @Test fun commonMeterBillIsSplitAmongEveryTenant() = runTest {
        val db = KirayaDb.inMemory(ctx)
        val repo = Repository(db)
        val pid = house(repo)
        val moveIn = today.minusMonths(3).withDayOfMonth(1)
        val a = tenant(repo, pid, 1, moveIn)
        val b = tenant(repo, pid, 2, moveIn)
        val p0 = repo.load().property(pid)!!
        repo.updateProperty(p0.copy(electricityMode = ElectricityMode.METER.name, electricityRatePerUnit = 800, commonMeter = true))
        val p = repo.load().property(pid)!!
        val meter = commonMeterId(pid)
        repo.saveReadings(p, today.minusDays(30), 800, 0, listOf(ReadingInput(meter, 1000.0)))
        val r = repo.saveReadings(p, today, 800, 0, listOf(ReadingInput(meter, 1100.0, photoFile = "meter-1.jpg")))
        assertTrue(r is Repository.ReadingsResult.Saved)
        val elec = db.dao().charges().filter { it.type == ChargeType.ELECTRICITY.name }
        assertEquals(setOf(a, b), elec.map { it.tenancyId }.toSet())
        assertEquals(80_000L, elec.sumOf { it.amount })
        assertTrue(elec.all { it.note.startsWith(Repository.COMMON_AREA) })
        val photo = db.dao().photos().single()
        assertEquals(Repository.PHOTO_READING, photo.ownerType)
        assertEquals("meter-1.jpg", photo.fileName)
        db.close()
    }

    @Test fun expensesGiveProfitAndDeleteUndoes() = runTest {
        val db = KirayaDb.inMemory(ctx)
        val repo = Repository(db)
        val pid = house(repo)
        val id = tenant(repo, pid, 1, today.withDayOfMonth(1))
        repo.recordPayment(id, 1_000_000, today, "UPI", "", "", "DUES", "KB")
        val e = ExpenseEntity(propertyId = pid, date = today.toString(), type = ExpenseType.REPAIR.name, amount = 250_000, note = "Tap")
        repo.saveExpense(e)
        val ym = YearMonth.from(today)
        val pr = repo.load().profit(pid, ym)
        assertEquals(1_000_000L, pr.received)
        assertEquals(250_000L, pr.spent)
        assertEquals(750_000L, pr.profit)
        val csv = CsvExport.year(ctx, repo.load(), pid, listOf(ym), "test").readText()
        assertTrue(csv.contains("Tap") && csv.contains("2500.00") && csv.contains("10000.00"))
        repo.deleteExpense(e)
        assertEquals(0L, repo.load().profit(pid, ym).spent)
        db.close()
    }

    @Test fun rentIncreaseIsDueAfterElevenMonthsAndCanBeSnoozed() = runTest {
        val db = KirayaDb.inMemory(ctx)
        val repo = Repository(db)
        val pid = house(repo)
        val old = tenant(repo, pid, 1, today.minusMonths(12).withDayOfMonth(1))
        tenant(repo, pid, 2, today.withDayOfMonth(1))
        val w = repo.load()
        val due = w.increaseDue(pid, today, 11, emptySet())
        assertEquals(listOf(old), due.map { it.id })
        assertTrue(w.increaseDue(pid, today, 11, setOf(due.first().increaseKey)).isEmpty())
        db.close()
    }

    @Test fun statementAndWidgetLinesUseTheMonthsMoney() = runTest {
        val db = KirayaDb.inMemory(ctx)
        val repo = Repository(db)
        val pid = house(repo)
        val id = tenant(repo, pid, 1, today.withDayOfMonth(1))
        repo.recordPayment(id, 400_000, today, "CASH", "", "", "DUES", "KB")
        val w = repo.load()
        val st = Actions.statement(ctx, w.tenancy(id)!!, YearMonth.from(today), false)
        assertEquals(1_000_000L, st.charged)
        assertEquals(400_000L, st.paid)
        assertEquals(600_000L, st.closing)
        val lines = Widget.lines(ctx, w, pid, false)
        assertTrue(lines.title.startsWith("Test House"))
        assertTrue(lines.received.contains("4,000"))
        assertTrue(lines.due.contains("6,000"))
        db.close()
    }

    @Test fun backupCarriesPhotosAndOwnerProfile() = runTest {
        val c = container()
        val pid = house(c.repo)
        val id = tenant(c.repo, pid, 1, today.withDayOfMonth(1))
        val bytes = ByteArray(64) { it.toByte() }
        File(Photos.dir(ctx), "id-card-1.jpg").writeBytes(bytes)
        File(Photos.dir(ctx), "sign-1.png").writeBytes(bytes.reversedArray())
        c.repo.addPhoto(Repository.PHOTO_TENANT, id, "id-card-1.jpg")
        c.settingsStore.setOwner("Test Owner", "9000000009", "Test Road", "")
        c.settingsStore.setSignature("sign-1.png")

        val data = BackupFile.decode(BackupFile.encode(BackupIO.full(ctx, c), "123456"), "123456")
        assertEquals(2, data.photoFiles.size)
        assertEquals("Test Owner", data.owner?.name)

        // Wipe everything, then restore into a fresh install.
        c.repo.deleteAll()
        Photos.purge(ctx, emptySet())
        assertFalse(File(Photos.dir(ctx), "id-card-1.jpg").exists())
        val fresh = container()
        BackupIO.restore(ctx, fresh, data)
        assertArrayEquals(bytes, File(Photos.dir(ctx), "id-card-1.jpg").readBytes())
        assertTrue(File(Photos.dir(ctx), "sign-1.png").exists())
        assertEquals("id-card-1.jpg", fresh.repo.load().photosOf(id).single().fileName)
        val s = fresh.settingsStore.get()
        assertEquals("Test Owner", s.ownerName)
        assertEquals("sign-1.png", s.signatureFile)
    }

    @Test fun badPhotoNamesInABackupAreIgnored() {
        Photos.decode(ctx, mapOf("../evil.jpg" to "AAAA", "ok-1.jpg" to "AAAA"))
        assertFalse(File(ctx.filesDir, "evil.jpg").exists())
        assertTrue(File(Photos.dir(ctx), "ok-1.jpg").exists())
    }

    @Test fun databaseFromTheLastVersionUpgradesAndKeepsTenants() = runTest {
        val name = "upgrade-${UUID.randomUUID()}.db"
        val first = KirayaDb.build(ctx, name)
        val repo = Repository(first)
        val pid = house(repo)
        val id = tenant(repo, pid, 1, today.withDayOfMonth(1))
        first.close()

        // Turn the file back into the version 2 layout: no photo or expense tables, no new columns.
        val raw = SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE)
        raw.execSQL("DROP TABLE photo")
        raw.execSQL("DROP TABLE expense")
        dropColumn(raw, "tenancy", "cycleMonths")
        dropColumn(raw, "property", "commonMeter")
        raw.version = 2
        raw.close()

        val upgraded = KirayaDb.build(ctx, name)
        val w = Repository(upgraded).load()
        val t = w.tenancy(id)
        assertNotNull(t)
        assertEquals(1, t!!.cycleMonths)
        assertFalse(w.property(pid)!!.commonMeter)
        assertTrue(upgraded.dao().photos().isEmpty())
        assertTrue(upgraded.dao().expenses().isEmpty())
        upgraded.close()
    }

    private fun dropColumn(db: SQLiteDatabase, table: String, column: String) {
        val create = db.rawQuery("SELECT sql FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)).use { it.moveToFirst(); it.getString(0) }
        val indexes = db.rawQuery("SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name=? AND sql IS NOT NULL", arrayOf(table)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        val cols = db.rawQuery("PRAGMA table_info(`$table`)", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(1)) }
        }.filter { it != column }.joinToString(",") { "`$it`" }
        val without = create.replace(Regex(",\\s*`$column`[^,)]*"), "")
        assertFalse(without.contains(column))
        db.execSQL("ALTER TABLE `$table` RENAME TO `${table}_old`")
        db.execSQL(without)
        db.execSQL("INSERT INTO `$table` ($cols) SELECT $cols FROM `${table}_old`")
        db.execSQL("DROP TABLE `${table}_old`")
        indexes.forEach { db.execSQL(it) }
    }
}
