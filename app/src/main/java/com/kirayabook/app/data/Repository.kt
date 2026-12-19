package com.kirayabook.app.data

import androidx.room.withTransaction
import com.kirayabook.rules.Allocator
import com.kirayabook.rules.ChargeGenerator
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.CycleMode
import com.kirayabook.rules.ElectricityMode
import com.kirayabook.rules.ElectricitySplitter
import com.kirayabook.rules.LateFee
import com.kirayabook.rules.LateFeeType
import com.kirayabook.rules.MeterChange
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.Occupant
import com.kirayabook.rules.PeriodCalculator
import com.kirayabook.rules.PropertyDefaults
import com.kirayabook.rules.PropertyType
import com.kirayabook.rules.RateChange
import com.kirayabook.rules.ReceiptNumberer
import com.kirayabook.rules.Recurring
import com.kirayabook.rules.RoomPlanner
import com.kirayabook.rules.TenancyTerms
import com.kirayabook.rules.UnitsResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** What "Earlier rent?" answered for an old move-in date. */
enum class EarlierRent { ALL_PAID, SOME_DUE }

data class NewTenant(
    val name: String,
    val phone: String,
    val bedId: String,
    val rent: Long,
    val moveIn: LocalDate,
    val deposit: Long = 0,
    val depositReceivedNow: Boolean = false,
    val depositMode: String = "CASH",
    val dueDay: Int? = null,
    val noticeDays: Int = 30,
    val phone2: String? = null,
    val idType: String? = null,
    val idNumber: String? = null,
    val emergencyName: String? = null,
    val emergencyPhone: String? = null,
    val notes: String? = null,
    val firstMonthFull: Boolean = false,
    val earlier: EarlierRent = EarlierRent.ALL_PAID,
    val earlierAmount: Long = 0,
    /** 1 monthly, 3 quarterly, 6 half-yearly, 12 yearly. */
    val cycleMonths: Int = 1,
)

data class ReadingInput(
    val roomId: String,
    val value: Double,
    val change: MeterChange? = null,
    /** A meter photo already saved in files/photos. */
    val photoFile: String? = null,
)

/** The whole database before a change, so Undo restores the exact prior state (AC-UX-7). */
class Checkpoint internal constructor(internal val data: BackupData)

@OptIn(ExperimentalCoroutinesApi::class)
class Repository(private val db: KirayaDb) {
    private val dao = db.dao()
    private val version = MutableStateFlow(0L)
    private val refreshLock = Mutex()

    /** Every screen reads this one snapshot; any write bumps it. */
    val snapshot: Flow<World> = version.mapLatest { load() }

    private fun bump() = version.update { it + 1 }

    // ---------------------------------------------------------------- reading

    suspend fun load(): World {
        val props = dao.properties().filter { it.deletedAt == null }
        val rooms = dao.rooms().filter { it.deletedAt == null }
        val beds = dao.beds().filter { it.deletedAt == null }
        val tenants = dao.tenants().filter { it.deletedAt == null }.associateBy { it.id }
        val rates = dao.rentRates().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val recurring = dao.recurring().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val charges = dao.charges().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val payments = dao.payments().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val txns = dao.depositTxns().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val msgs = dao.messages().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val settlements = dao.settlements().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val propById = props.associateBy { it.id }
        val bedById = beds.associateBy { it.id }
        val roomById = rooms.associateBy { it.id }
        val views = dao.tenancies().filter { it.deletedAt == null }.mapNotNull { t ->
            val tenant = tenants[t.tenantId] ?: return@mapNotNull null
            val prop = propById[t.propertyId] ?: return@mapNotNull null
            val bed = bedById[t.bedId]
            val room = bed?.let { roomById[it.roomId] }
            val cs = charges[t.id].orEmpty().sortedWith(compareBy({ it.dueDate }, { it.createdAt }))
            val ps = payments[t.id].orEmpty()
            val dues = ps.filter { it.purpose == "DUES" }
            TenancyView(
                tenancy = t,
                tenant = tenant,
                property = prop,
                room = room,
                bed = bed,
                rates = rates[t.id].orEmpty(),
                recurring = recurring[t.id].orEmpty(),
                charges = cs,
                payments = dues,
                depositPayments = ps.filter { it.purpose == "DEPOSIT" },
                depositTxns = txns[t.id].orEmpty(),
                messages = msgs[t.id].orEmpty(),
                settlement = settlements[t.id]?.maxByOrNull { it.createdAt },
                alloc = Allocator.allocate(cs.map { it.toIn() }, dues.map { it.toIn() }),
            )
        }
        return World(
            properties = props.sortedBy { it.createdAt },
            rooms = rooms,
            beds = beds,
            tenancies = views,
            readings = dao.readings().filter { it.deletedAt == null },
            bills = dao.bills().filter { it.deletedAt == null },
            photos = dao.photos().filter { it.deletedAt == null },
            expenses = dao.expenses().filter { it.deletedAt == null },
        )
    }

    /** Re-reads the database for every screen (after a restore or from the daily job). */
    fun invalidate() = bump()

    // ---------------------------------------------------------------- daily job

    /**
     * Adds rent, recurring and fixed electricity charges whose period has started, and updates
     * late fees (spec F2). Safe to run any number of times (AC-7).
     */
    suspend fun refresh(day: LocalDate = today()) {
        refreshLock.withLock {
            db.withTransaction {
                generate(day)
                // Late fees depend on when rent was paid in full, which depends on the charges;
                // two passes settle any change the first pass made.
                lateFees(day)
                lateFees(day)
            }
        }
        bump()
    }

    private suspend fun generate(day: LocalDate) {
        val props = dao.properties().associateBy { it.id }
        val rates = dao.rentRates().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val recurring = dao.recurring().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val existingKeys = dao.charges().mapNotNull { it.sourceKey }.toHashSet()
        val out = ArrayList<ChargeEntity>()
        dao.tenancies().filter { it.deletedAt == null && it.status != "ENDED" }.forEach { t ->
            val p = props[t.propertyId] ?: return@forEach
            val terms = TenancyTerms(
                id = t.id,
                moveIn = t.startDate.date(),
                mode = CycleMode.valueOf(t.cycleMode),
                dueDay = t.dueDay,
                endDate = t.endDate?.date(),
                chargeFrom = t.chargeFrom?.date(),
                firstMonthFull = t.firstMonthFull,
                firstMonthAmount = t.firstMonthAmount,
                rates = rates[t.id].orEmpty().map { RateChange(it.amount, it.effectiveFrom.date()) },
                recurring = recurring[t.id].orEmpty().map {
                    Recurring(it.id, ChargeType.valueOf(it.type), it.amount, it.note, it.startDate.date(), it.endDate?.date())
                },
                fixedElectricity = if (p.electricity == ElectricityMode.FIXED) p.electricityFixedAmount else null,
                everyMonths = t.cycleMonths.coerceIn(1, 12),
            )
            if (terms.rates.isEmpty()) return@forEach
            ChargeGenerator.generate(terms, day, existingKeys).forEach { n ->
                existingKeys += n.sourceKey
                out += ChargeEntity(
                    tenancyId = t.id,
                    type = n.type.name,
                    amount = n.amount,
                    periodStart = n.periodStart.toString(),
                    periodEnd = n.periodEnd.toString(),
                    dueDate = n.due.toString(),
                    note = n.note,
                    source = "AUTO",
                    sourceKey = n.sourceKey,
                )
            }
        }
        if (out.isNotEmpty()) dao.upsertCharges(out)
    }

    private suspend fun lateFees(day: LocalDate) {
        val props = dao.properties().associateBy { it.id }
        val allCharges = dao.charges().filter { it.deletedAt == null }.groupBy { it.tenancyId }
        val allPays = dao.payments().filter { it.deletedAt == null && it.purpose == "DUES" }.groupBy { it.tenancyId }
        val upserts = ArrayList<ChargeEntity>()
        dao.tenancies().filter { it.deletedAt == null && it.status != "ENDED" }.forEach { t ->
            val p = props[t.propertyId] ?: return@forEach
            val rule = p.lateFeeRule
            val cs = allCharges[t.id].orEmpty()
            val lateByKey = cs.filter { it.sourceKey?.startsWith("LATE:") == true }.associateBy { it.sourceKey!! }
            if (rule.type == LateFeeType.NONE || rule.amount <= 0) {
                // Turning the late fee off leaves fees already charged as they are.
                return@forEach
            }
            val alloc = Allocator.allocate(cs.map { it.toIn() }, allPays[t.id].orEmpty().map { it.toIn() })
            cs.filter { it.type == ChargeType.RENT.name && !it.waived }.forEach { rent ->
                val state = alloc.state(rent.id) ?: return@forEach
                val fee = LateFee.amount(rule, rent.dueDate.date(), state.fullyPaidOn, day)
                val key = LateFee.key(rent.id)
                val existing = lateByKey[key]
                when {
                    existing == null && fee > 0 -> upserts += ChargeEntity(
                        tenancyId = t.id,
                        type = ChargeType.LATE_FEE.name,
                        amount = fee,
                        periodStart = rent.periodStart,
                        periodEnd = rent.periodEnd,
                        dueDate = rent.dueDate.date().plusDays(rule.graceDays + 1L).toString(),
                        source = "AUTO",
                        sourceKey = key,
                    )
                    existing != null && !existing.waived && fee > 0 && existing.amount != fee ->
                        upserts += existing.copy(amount = fee, updatedAt = now())
                    existing != null && !existing.waived && fee == 0L -> dao.deleteCharge(existing.id)
                }
            }
        }
        if (upserts.isNotEmpty()) dao.upsertCharges(upserts)
    }

    // ---------------------------------------------------------------- undo

    suspend fun checkpoint(): Checkpoint = Checkpoint(exportData(includeDeleted = true, plainIds = false))

    suspend fun restore(cp: Checkpoint) {
        replaceAll(cp.data, idsArePlain = false)
        bump()
    }

    // ---------------------------------------------------------------- properties and rooms

    suspend fun createProperty(
        name: String,
        type: PropertyType,
        city: String,
        rooms: Int,
        bedsPerRoom: Int,
        rent: Long,
        numbering: Numbering,
    ): String {
        val d = PropertyDefaults.of(type)
        val prop = PropertyEntity(
            name = name.trim().ifBlank { if (type == PropertyType.PG) "My PG" else "My House" },
            type = type.name,
            city = city.trim(),
            cycleMode = d.cycleMode.name,
            dueDay = d.dueDay,
            graceDays = d.graceDays,
            lateFeeType = d.lateFee.name,
            electricityMode = d.electricity.name,
            electricitySplit = d.split.name,
        )
        val plan = RoomPlanner.plan(type, rooms, bedsPerRoom, rent, numbering)
        val roomRows = ArrayList<RoomEntity>()
        val bedRows = ArrayList<BedEntity>()
        plan.forEachIndexed { i, pr ->
            val r = RoomEntity(propertyId = prop.id, name = pr.name, defaultRent = pr.rent, sortOrder = i)
            roomRows += r
            pr.beds.forEachIndexed { j, label -> bedRows += BedEntity(roomId = r.id, label = label, sortOrder = j) }
        }
        db.withTransaction {
            dao.upsertProperty(prop)
            dao.upsertRooms(roomRows)
            dao.upsertBeds(bedRows)
        }
        bump()
        return prop.id
    }

    suspend fun updateProperty(p: PropertyEntity) {
        dao.upsertProperty(p.copy(updatedAt = now()))
        refresh()
    }

    suspend fun addRoom(property: PropertyEntity, name: String, rent: Long, beds: Int, floor: String? = null): String {
        val existing = dao.rooms().filter { it.propertyId == property.id && it.deletedAt == null }
        val r = RoomEntity(
            propertyId = property.id,
            name = name.trim(),
            defaultRent = rent,
            floor = floor?.trim()?.ifBlank { null },
            sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1,
        )
        val count = if (property.isPg) beds.coerceIn(1, 8) else 1
        db.withTransaction {
            dao.upsertRooms(listOf(r))
            dao.upsertBeds((0 until count).map { BedEntity(roomId = r.id, label = RoomPlanner.letters(it), sortOrder = it) })
        }
        bump()
        return r.id
    }

    suspend fun updateRoom(r: RoomEntity) {
        dao.upsertRooms(listOf(r.copy(updatedAt = now())))
        bump()
    }

    suspend fun addBed(roomId: String) {
        val beds = dao.beds().filter { it.roomId == roomId && it.deletedAt == null }
        val labels = beds.map { it.label }.toSet()
        var i = 0
        while (RoomPlanner.letters(i) in labels) i++
        dao.upsertBeds(listOf(BedEntity(roomId = roomId, label = RoomPlanner.letters(i), sortOrder = (beds.maxOfOrNull { it.sortOrder } ?: -1) + 1)))
        bump()
    }

    /** Removes an empty bed. Returns false when someone lives in it. */
    suspend fun removeBed(bedId: String): Boolean {
        val taken = dao.tenancies().any { it.bedId == bedId && it.deletedAt == null && it.status != "ENDED" }
        if (taken) return false
        val bed = dao.beds().firstOrNull { it.id == bedId } ?: return false
        dao.upsertBeds(listOf(bed.copy(deletedAt = now(), updatedAt = now())))
        bump()
        return true
    }

    /** Deletes an empty room. Returns false when someone lives in it. */
    suspend fun removeRoom(roomId: String): Boolean {
        val beds = dao.beds().filter { it.roomId == roomId }
        val bedIds = beds.map { it.id }.toSet()
        if (dao.tenancies().any { it.bedId in bedIds && it.deletedAt == null && it.status != "ENDED" }) return false
        val room = dao.rooms().firstOrNull { it.id == roomId } ?: return false
        db.withTransaction {
            dao.upsertRooms(listOf(room.copy(deletedAt = now(), updatedAt = now())))
            dao.upsertBeds(beds.map { it.copy(deletedAt = now(), updatedAt = now()) })
        }
        bump()
        return true
    }

    // ---------------------------------------------------------------- tenants

    suspend fun addTenant(n: NewTenant, receiptPrefix: String, day: LocalDate = today()): String {
        val bed = dao.beds().first { it.id == n.bedId }
        val room = dao.rooms().first { it.id == bed.roomId }
        val prop = dao.properties().first { it.id == room.propertyId }
        val mode = prop.cycle
        val dueDay = if (mode == CycleMode.FIXED_DATE) (n.dueDay ?: prop.dueDay) else n.moveIn.dayOfMonth
        val tenant = TenantEntity(
            name = n.name.trim(),
            phone = n.phone.trim(),
            phone2 = n.phone2?.trim()?.ifBlank { null },
            idType = n.idType?.ifBlank { null },
            idNumberEnc = FieldCrypto.encrypt(n.idNumber),
            emergencyName = n.emergencyName?.trim()?.ifBlank { null },
            emergencyPhone = n.emergencyPhone?.trim()?.ifBlank { null },
            notes = n.notes?.trim()?.ifBlank { null },
        )
        // Old move-in date: charges start from the period that contains today (spec: Earlier rent?).
        val every = n.cycleMonths.coerceIn(1, 12)
        val current = PeriodCalculator.periodContaining(n.moveIn, mode, dueDay, maxOf(day, n.moveIn), every)
        val chargeFrom = if (current.start > n.moveIn) current.start.toString() else null
        val tenancy = TenancyEntity(
            tenantId = tenant.id,
            bedId = bed.id,
            propertyId = prop.id,
            startDate = n.moveIn.toString(),
            noticeDays = n.noticeDays,
            cycleMode = mode.name,
            dueDay = dueDay,
            depositAgreed = n.deposit,
            chargeFrom = chargeFrom,
            firstMonthFull = n.firstMonthFull,
            cycleMonths = every,
        )
        db.withTransaction {
            dao.upsertTenant(tenant)
            dao.upsertTenancy(tenancy)
            dao.upsertRentRate(RentRateEntity(tenancyId = tenancy.id, amount = n.rent, effectiveFrom = n.moveIn.toString()))
            if (chargeFrom != null && n.earlier == EarlierRent.SOME_DUE && n.earlierAmount > 0) {
                dao.upsertCharges(
                    listOf(
                        ChargeEntity(
                            tenancyId = tenancy.id,
                            type = ChargeType.OTHER.name,
                            amount = n.earlierAmount,
                            periodStart = n.moveIn.toString(),
                            periodEnd = current.start.minusDays(1).toString(),
                            dueDate = day.toString(),
                            note = EARLIER_DUES,
                        ),
                    ),
                )
            }
            if (n.depositReceivedNow && n.deposit > 0) {
                dao.upsertPayment(
                    PaymentEntity(
                        tenancyId = tenancy.id,
                        amount = n.deposit,
                        paidOn = n.moveIn.toString(),
                        mode = n.depositMode,
                        purpose = "DEPOSIT",
                        receiptNo = ReceiptNumberer.next(receiptPrefix, n.moveIn, dao.receiptNumbers()),
                    ),
                )
            }
        }
        refresh(day)
        return tenancy.id
    }

    suspend fun updateTenant(tenant: TenantEntity, idNumber: String?, tenancy: TenancyEntity) {
        db.withTransaction {
            dao.upsertTenant(tenant.copy(idNumberEnc = FieldCrypto.encrypt(idNumber), updatedAt = now()))
            dao.upsertTenancy(tenancy.copy(updatedAt = now()))
        }
        refresh()
    }

    /** Only for a tenant with no payments (S6); otherwise the owner uses Move out. */
    suspend fun deleteTenancy(tenancyId: String): Boolean {
        val t = dao.tenancies().firstOrNull { it.id == tenancyId } ?: return false
        if (dao.payments().any { it.tenancyId == tenancyId && it.deletedAt == null }) return false
        removeTenancyRows(t, soft = true)
        bump()
        return true
    }

    /** "Delete one ended tenant permanently" (spec: Privacy). */
    suspend fun deleteEndedForever(tenancyId: String) {
        val t = dao.tenancies().firstOrNull { it.id == tenancyId } ?: return
        if (t.status != "ENDED") return
        removeTenancyRows(t, soft = false)
        bump()
    }

    private suspend fun removeTenancyRows(t: TenancyEntity, soft: Boolean) {
        val stamp = now()
        db.withTransaction {
            if (soft) {
                dao.upsertTenancy(t.copy(deletedAt = stamp, updatedAt = stamp))
                dao.upsertCharges(dao.charges().filter { it.tenancyId == t.id }.map { it.copy(deletedAt = stamp, updatedAt = stamp) })
                val otherUse = dao.tenancies().any { it.tenantId == t.tenantId && it.id != t.id && it.deletedAt == null }
                if (!otherUse) dao.tenants().firstOrNull { it.id == t.tenantId }?.let { dao.upsertTenant(it.copy(deletedAt = stamp, updatedAt = stamp)) }
            } else {
                // Permanent delete: blank out personal details and mark everything deleted.
                dao.upsertTenancy(t.copy(deletedAt = stamp, updatedAt = stamp))
                dao.charges().filter { it.tenancyId == t.id }.forEach { dao.deleteCharge(it.id) }
                dao.payments().filter { it.tenancyId == t.id }.forEach { dao.deletePayment(it.id) }
                dao.photos().filter { it.ownerId == t.tenantId }.forEach { dao.deletePhoto(it.id) }
                dao.tenants().firstOrNull { it.id == t.tenantId }?.let {
                    dao.upsertTenant(
                        it.copy(
                            name = "-", phone = "", phone2 = null, idType = null, idNumberEnc = null,
                            emergencyName = null, emergencyPhone = null, notes = null, deletedAt = stamp, updatedAt = stamp,
                        ),
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- payments

    suspend fun recordPayment(
        tenancyId: String,
        amount: Long,
        paidOn: LocalDate,
        mode: String,
        reference: String,
        note: String,
        purpose: String,
        receiptPrefix: String,
    ): PaymentEntity {
        val p = PaymentEntity(
            tenancyId = tenancyId,
            amount = amount,
            paidOn = paidOn.toString(),
            mode = mode,
            reference = reference.trim(),
            note = note.trim(),
            purpose = purpose,
            receiptNo = ReceiptNumberer.next(receiptPrefix, paidOn, dao.receiptNumbers()),
        )
        dao.upsertPayment(p)
        refresh()
        return p
    }

    /** Edits keep the receipt number. */
    suspend fun updatePayment(p: PaymentEntity) {
        dao.upsertPayment(p.copy(updatedAt = now()))
        refresh()
    }

    suspend fun deletePayment(p: PaymentEntity) {
        dao.deletePayment(p.id)
        refresh()
    }

    // ---------------------------------------------------------------- charges

    /**
     * S9 Add charge for one or more tenancies. A one-off charge is due on [date]; with
     * [repeatMonthly] it becomes a recurring charge created with each rent period from [date].
     */
    suspend fun addCharge(tenancyIds: List<String>, type: ChargeType, amount: Long, note: String, date: LocalDate, repeatMonthly: Boolean) {
        db.withTransaction {
            tenancyIds.forEach { id ->
                if (repeatMonthly) {
                    dao.upsertRecurring(RecurringChargeEntity(tenancyId = id, type = type.name, amount = amount, note = note.trim(), startDate = date.toString()))
                } else {
                    dao.upsertCharges(
                        listOf(
                            ChargeEntity(
                                tenancyId = id, type = type.name, amount = amount, periodStart = date.toString(),
                                periodEnd = date.toString(), dueDate = date.toString(), note = note.trim(),
                            ),
                        ),
                    )
                }
            }
        }
        refresh()
    }

    suspend fun updateCharge(c: ChargeEntity) {
        dao.upsertCharges(listOf(c.copy(updatedAt = now())))
        refresh()
    }

    /** Waive keeps the charge in history, marked waived (AC-13). */
    suspend fun setWaived(c: ChargeEntity, waived: Boolean) = updateCharge(c.copy(waived = waived))

    suspend fun deleteCharge(c: ChargeEntity) {
        // Generated charges would come back on the next refresh, so they are waived instead.
        if (c.sourceKey != null && c.electricityBillId == null) setWaived(c, true)
        else {
            dao.deleteCharge(c.id)
            refresh()
        }
    }

    suspend fun stopRecurring(r: RecurringChargeEntity, from: LocalDate = today()) {
        dao.upsertRecurring(r.copy(endDate = from.minusDays(1).toString(), updatedAt = now()))
        bump()
    }

    // ---------------------------------------------------------------- rent, notice, moving

    /** A new rate applies to periods starting on or after [from]; earlier charges never change (AC-9). */
    suspend fun changeRent(tenancyId: String, amount: Long, from: LocalDate) {
        dao.upsertRentRate(RentRateEntity(tenancyId = tenancyId, amount = amount, effectiveFrom = from.toString()))
        refresh()
    }

    suspend fun giveNotice(t: TenancyEntity, givenOn: LocalDate) {
        dao.upsertTenancy(t.copy(status = "NOTICE", noticeGivenOn = givenOn.toString(), updatedAt = now()))
        bump()
    }

    suspend fun cancelNotice(t: TenancyEntity) {
        dao.upsertTenancy(t.copy(status = "ACTIVE", noticeGivenOn = null, updatedAt = now()))
        bump()
    }

    /** Moving ends nothing: the tenancy just points at the new bed and keeps its balance. */
    suspend fun moveTo(t: TenancyEntity, bedId: String, on: LocalDate = today()) {
        if (bedId == t.bedId) return
        val bed = dao.beds().first { it.id == bedId }
        val room = dao.rooms().first { it.id == bed.roomId }
        // Keep the old bed with its dates, so electricity for that room still counts these days.
        val held = t.bedStays().last()
        val history = if (on > held.start) {
            listOfNotNull(t.bedHistory?.takeIf { it.isNotBlank() }, "${t.bedId}|${held.start}|${on.minusDays(1)}").joinToString(";")
        } else {
            t.bedHistory
        }
        dao.upsertTenancy(t.copy(bedId = bedId, propertyId = room.propertyId, bedHistory = history, updatedAt = now()))
        bump()
    }

    /**
     * Writes the settlement from S13 (spec: Deposit and move-out settlement): final charges,
     * dues from deposit, deductions, refund, then ENDED.
     */
    suspend fun moveOut(t: TenancyView, plan: SettlementPlan, refundMode: String) {
        val leaving = plan.leaving
        val day = leaving.toString()
        val stamp = now()
        db.withTransaction {
            // 1. Final charges.
            plan.removed.forEach { dao.upsertCharges(listOf(it.copy(deletedAt = stamp, updatedAt = stamp))) }
            val last = plan.existingLastRent
            if (last == null) {
                dao.upsertCharges(
                    listOf(
                        ChargeEntity(
                            tenancyId = t.id, type = ChargeType.RENT.name, amount = plan.finalRent,
                            periodStart = plan.lastPeriod.start.toString(), periodEnd = plan.lastPeriod.end.toString(),
                            dueDate = plan.lastPeriod.due.toString(), source = "AUTO",
                            sourceKey = ChargeGenerator.rentKey(t.id, plan.lastPeriod.start),
                        ),
                    ),
                )
            } else if (!last.waived && last.amount != plan.finalRent) {
                dao.upsertCharges(listOf(last.copy(amount = plan.finalRent, updatedAt = stamp)))
            }
            val extra = ArrayList<ChargeEntity>()
            if (plan.shortfall > 0) {
                extra += ChargeEntity(
                    tenancyId = t.id, type = ChargeType.NOTICE_SHORTFALL.name, amount = plan.shortfall,
                    periodStart = day, periodEnd = day, dueDate = day,
                )
            }
            // 2. Dues covered from the deposit first.
            if (plan.depositToDues > 0) {
                dao.upsertPayment(
                    PaymentEntity(
                        tenancyId = t.id, amount = plan.depositToDues, paidOn = day, mode = "OTHER",
                        note = FROM_DEPOSIT, purpose = "DUES",
                    ),
                )
            }
            val txns = ArrayList<DepositTxnEntity>()
            if (plan.depositToDues > 0) txns += DepositTxnEntity(tenancyId = t.id, type = "ADJUST_TO_DUES", amount = plan.depositToDues, date = day)
            // 3. Deductions: from the deposit while it lasts, the rest as charges the tenant owes.
            var held = plan.depositHeld - plan.depositToDues
            plan.deductions.forEach { d ->
                val take = minOf(d.amount, held)
                held -= take
                if (take > 0) txns += DepositTxnEntity(tenancyId = t.id, type = "DEDUCT", amount = take, date = day, reason = d.reason)
                if (d.amount - take > 0) {
                    extra += ChargeEntity(
                        tenancyId = t.id, type = ChargeType.DEDUCTION.name, amount = d.amount - take,
                        periodStart = day, periodEnd = day, dueDate = day, note = d.reason,
                    )
                }
            }
            // 4. Advance left over goes back with the refund, so the balance ends at zero.
            if (plan.advanceReturned > 0) {
                extra += ChargeEntity(
                    tenancyId = t.id, type = ChargeType.OTHER.name, amount = plan.advanceReturned,
                    periodStart = day, periodEnd = day, dueDate = day, note = ADVANCE_RETURNED,
                )
            }
            if (extra.isNotEmpty()) dao.upsertCharges(extra)
            if (held > 0) txns += DepositTxnEntity(tenancyId = t.id, type = "REFUND", amount = held, date = day, reason = refundMode)
            if (txns.isNotEmpty()) dao.upsertDepositTxns(txns)
            dao.upsertSettlement(
                SettlementEntity(
                    tenancyId = t.id, leavingDate = day, finalRent = plan.finalRent, shortfall = plan.shortfall,
                    dues = plan.dues, deductionsTotal = plan.deductionsTotal, depositHeld = plan.depositHeld,
                    resultAmount = plan.resultAmount,
                ),
            )
            dao.upsertTenancy(
                t.tenancy.copy(
                    status = "ENDED", endDate = day, updatedAt = stamp,
                    noticeGivenOn = t.tenancy.noticeGivenOn ?: day,
                ),
            )
        }
        bump()
    }

    // ---------------------------------------------------------------- electricity

    sealed class ReadingsResult {
        data class Saved(val bills: Int, val charges: Int) : ReadingsResult()
        data class TooLow(val roomId: String) : ReadingsResult()
    }

    /**
     * S12: saves the readings and, for rooms with an earlier reading, creates the bill and one
     * ELECTRICITY charge per tenant, due 5 days later (spec: Electricity, meter mode).
     */
    suspend fun saveReadings(property: PropertyEntity, date: LocalDate, rate: Long, fixed: Long, inputs: List<ReadingInput>): ReadingsResult {
        val readings = dao.readings().filter { it.deletedAt == null }
        val tenancies = dao.tenancies().filter { it.deletedAt == null }
        val beds = dao.beds()
        val rooms = dao.rooms().filter { it.deletedAt == null }
        // Check every row first so nothing is saved when one is wrong (AC-20).
        inputs.forEach { inp ->
            val prev = readings.filter { it.roomId == inp.roomId }.maxWithOrNull(compareBy({ it.readingDate }, { it.createdAt }))
            if (prev != null && ElectricitySplitter.units(prev.value, inp.value, inp.change) is UnitsResult.LowerThanPrevious) {
                return ReadingsResult.TooLow(inp.roomId)
            }
        }
        var billCount = 0
        val charges = ArrayList<ChargeEntity>()
        db.withTransaction {
            inputs.forEach { inp ->
                val prev = readings.filter { it.roomId == inp.roomId }.maxWithOrNull(compareBy({ it.readingDate }, { it.createdAt }))
                val reading = MeterReadingEntity(roomId = inp.roomId, readingDate = date.toString(), value = inp.value)
                dao.upsertReadings(listOf(reading))
                inp.photoFile?.let { dao.upsertPhotos(listOf(PhotoEntity(ownerType = PHOTO_READING, ownerId = reading.id, fileName = it))) }
                if (prev == null) return@forEach
                val units = (ElectricitySplitter.units(prev.value, inp.value, inp.change) as UnitsResult.Ok).units
                val start = prev.readingDate.date()
                val total = ElectricitySplitter.total(units, rate, fixed)
                // The common-area meter is shared by every bed of the property.
                val common = isCommonMeter(inp.roomId)
                val roomIds = if (common) rooms.filter { it.propertyId == property.id }.map { it.id }.toSet() else setOf(inp.roomId)
                val roomBeds = beds.filter { it.roomId in roomIds }.map { it.id }.toSet()
                // Everyone who slept in this room during the period, including those who have
                // since moved to another room (their days here, not their whole tenancy).
                val occ = tenancies.mapNotNull { t ->
                    val here = t.bedStays().filter { it.bedId in roomBeds }
                    if (here.isEmpty()) null
                    else Occupant(t.id, here.minOf { it.start }, if (here.any { it.end == null }) null else here.maxOf { it.end!! })
                }.filter { PeriodCalculator.overlapDays(start, date, it.start, it.end) > 0 }
                val shares = if (total > 0 && occ.isNotEmpty()) ElectricitySplitter.split(total, start, date, occ, property.split) else emptyList()
                val bill = ElectricityBillEntity(
                    roomId = inp.roomId, periodStart = start.toString(), periodEnd = date.toString(),
                    prevValue = inp.change?.newStart ?: prev.value, currValue = inp.value, units = units, rate = rate,
                    fixedAmount = fixed, total = total, ownerPays = occ.isEmpty(),
                )
                dao.upsertBills(listOf(bill))
                billCount++
                shares.filter { it.amount > 0 }.forEach { s ->
                    charges += ChargeEntity(
                        tenancyId = s.tenancyId, type = ChargeType.ELECTRICITY.name, amount = s.amount,
                        periodStart = start.toString(), periodEnd = date.toString(),
                        dueDate = date.plusDays(5).toString(), note = (if (common) "$COMMON_AREA · " else "") + "${formatUnits(units)} units",
                        source = "AUTO", sourceKey = "EBILL:${bill.id}:${s.tenancyId}", electricityBillId = bill.id,
                    )
                }
            }
            if (charges.isNotEmpty()) dao.upsertCharges(charges)
        }
        refresh()
        return ReadingsResult.Saved(billCount, charges.size)
    }

    // ---------------------------------------------------------------- photos and expenses

    suspend fun addPhoto(ownerType: String, ownerId: String, fileName: String) {
        dao.upsertPhotos(listOf(PhotoEntity(ownerType = ownerType, ownerId = ownerId, fileName = fileName)))
        bump()
    }

    /** Soft delete, so Undo brings it back; the file stays until nothing points at it. */
    suspend fun deletePhoto(p: PhotoEntity) {
        dao.upsertPhotos(listOf(p.copy(deletedAt = now(), updatedAt = now())))
        bump()
    }

    suspend fun saveExpense(e: ExpenseEntity) {
        dao.upsertExpenses(listOf(e.copy(updatedAt = now())))
        bump()
    }

    suspend fun deleteExpense(e: ExpenseEntity) {
        dao.upsertExpenses(listOf(e.copy(deletedAt = now(), updatedAt = now())))
        bump()
    }

    /** Every photo file any row points at, deleted rows included (they may come back with Undo). */
    suspend fun referencedFiles(extra: Collection<String> = emptyList()): Set<String> =
        (dao.photos().map { it.fileName } + extra).filter { it.isNotBlank() }.toSet()

    // ---------------------------------------------------------------- messages

    suspend fun logMessage(tenancyId: String, kind: String, channel: String) {
        dao.upsertMessage(MessageLogEntity(tenancyId = tenancyId, kind = kind, channel = channel))
        bump()
    }

    // ---------------------------------------------------------------- backup

    /**
     * All rows as one object. With [plainIds] the ID numbers are decrypted, because the Keystore
     * key cannot leave the phone; the backup file itself is encrypted with the backup PIN.
     */
    suspend fun exportData(includeDeleted: Boolean = true, plainIds: Boolean = true): BackupData {
        fun <T> keep(list: List<T>, deleted: (T) -> Long?) = if (includeDeleted) list else list.filter { deleted(it) == null }
        return BackupData(
            exportedAt = now(),
            properties = keep(dao.properties()) { it.deletedAt },
            rooms = keep(dao.rooms()) { it.deletedAt },
            beds = keep(dao.beds()) { it.deletedAt },
            tenants = keep(dao.tenants()) { it.deletedAt }.map {
                if (plainIds) it.copy(idNumberEnc = FieldCrypto.decrypt(it.idNumberEnc)?.let { v -> "plain:$v" }) else it
            },
            tenancies = keep(dao.tenancies()) { it.deletedAt },
            rentRates = keep(dao.rentRates()) { it.deletedAt },
            recurring = keep(dao.recurring()) { it.deletedAt },
            charges = keep(dao.charges()) { it.deletedAt },
            payments = keep(dao.payments()) { it.deletedAt },
            depositTxns = keep(dao.depositTxns()) { it.deletedAt },
            readings = keep(dao.readings()) { it.deletedAt },
            bills = keep(dao.bills()) { it.deletedAt },
            settlements = keep(dao.settlements()) { it.deletedAt },
            messages = keep(dao.messages()) { it.deletedAt },
            photos = keep(dao.photos()) { it.deletedAt },
            expenses = keep(dao.expenses()) { it.deletedAt },
        )
    }

    /** Restore replaces all data (S17). */
    suspend fun importData(data: BackupData) {
        replaceAll(data, idsArePlain = true)
        refresh()
    }

    private suspend fun replaceAll(data: BackupData, idsArePlain: Boolean) {
        db.withTransaction {
            clearTables()
            dao.upsertProperties(data.properties)
            dao.upsertRooms(data.rooms)
            dao.upsertBeds(data.beds)
            dao.upsertTenants(
                data.tenants.map { t ->
                    if (idsArePlain) {
                        val v = t.idNumberEnc
                        t.copy(idNumberEnc = if (v != null && v.startsWith("plain:")) FieldCrypto.encrypt(v.removePrefix("plain:")) else v)
                    } else t
                },
            )
            dao.upsertTenancies(data.tenancies)
            dao.upsertRentRates(data.rentRates)
            dao.upsertRecurrings(data.recurring)
            dao.upsertCharges(data.charges)
            dao.upsertPayments(data.payments)
            dao.upsertDepositTxns(data.depositTxns)
            dao.upsertReadings(data.readings)
            dao.upsertBills(data.bills)
            dao.upsertSettlements(data.settlements)
            dao.upsertMessages(data.messages)
            dao.upsertPhotos(data.photos)
            dao.upsertExpenses(data.expenses)
        }
    }

    private suspend fun clearTables() {
        dao.clearPhotos(); dao.clearExpenses()
        dao.clearMessages(); dao.clearSettlements(); dao.clearBills(); dao.clearReadings(); dao.clearDepositTxns()
        dao.clearPayments(); dao.clearCharges(); dao.clearRecurring(); dao.clearRentRates(); dao.clearTenancies()
        dao.clearTenants(); dao.clearBeds(); dao.clearRooms(); dao.clearProperties()
    }

    suspend fun deleteAll() {
        db.withTransaction { clearTables() }
        bump()
    }

    companion object {
        /** Stored notes; the screens translate these known values. */
        const val EARLIER_DUES = "Earlier dues"
        const val FROM_DEPOSIT = "From deposit"
        const val ADVANCE_RETURNED = "Advance returned"
        const val COMMON_AREA = "Common area"
        const val PHOTO_TENANT = "TENANT"
        const val PHOTO_READING = "READING"
        const val PHOTO_EXPENSE = "EXPENSE"

        fun formatUnits(u: Double): String =
            if (u == Math.floor(u)) u.toLong().toString() else String.format(java.util.Locale.US, "%.1f", u)
    }
}

/** Convenience for receipt PDFs: the charges this payment paid. */
fun TenancyView.chargesPaidBy(p: PaymentEntity): List<ChargeEntity> {
    val ids = alloc.chargesPaidBy(p.id).toSet()
    return charges.filter { it.id in ids }
}
