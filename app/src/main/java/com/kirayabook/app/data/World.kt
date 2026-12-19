package com.kirayabook.app.data

import com.kirayabook.rules.Allocator
import com.kirayabook.rules.AllocationResult
import com.kirayabook.rules.ChargeIn
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.CycleMode
import com.kirayabook.rules.Deposit
import com.kirayabook.rules.ElectricityMode
import com.kirayabook.rules.ExpenseIn
import com.kirayabook.rules.Profit
import com.kirayabook.rules.Profits
import com.kirayabook.rules.RentIncrease
import com.kirayabook.rules.LateFeeRule
import com.kirayabook.rules.LateFeeType
import com.kirayabook.rules.MonthSummary
import com.kirayabook.rules.Notice
import com.kirayabook.rules.PaymentIn
import com.kirayabook.rules.PeriodCalculator
import com.kirayabook.rules.PropertyType
import com.kirayabook.rules.RateChange
import com.kirayabook.rules.RentRates
import com.kirayabook.rules.RowStatus
import com.kirayabook.rules.SplitMethod
import com.kirayabook.rules.Summaries
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

val IST: ZoneId = ZoneId.of("Asia/Kolkata")
fun today(): LocalDate = LocalDate.now(IST)
fun String.date(): LocalDate = LocalDate.parse(this)
fun Long.istDate(): LocalDate = Instant.ofEpochMilli(this).atZone(IST).toLocalDate()

val PropertyEntity.propertyType: PropertyType get() = PropertyType.valueOf(type)
val PropertyEntity.cycle: CycleMode get() = CycleMode.valueOf(cycleMode)
val PropertyEntity.electricity: ElectricityMode get() = ElectricityMode.valueOf(electricityMode)
val PropertyEntity.split: SplitMethod get() = SplitMethod.valueOf(electricitySplit)
val PropertyEntity.lateFeeRule: LateFeeRule get() = LateFeeRule(LateFeeType.valueOf(lateFeeType), lateFeeAmount, lateFeeCap, graceDays)
val PropertyEntity.isPg: Boolean get() = propertyType == PropertyType.PG

val ChargeEntity.chargeType: ChargeType get() = ChargeType.valueOf(type)
fun ChargeEntity.toIn() = ChargeIn(id, chargeType, amount, dueDate.date(), createdAt, waived)
fun PaymentEntity.toIn() = PaymentIn(id, amount, paidOn.date(), createdAt)

/** Everything about one tenancy that the screens need, with its money worked out. */
data class TenancyView(
    val tenancy: TenancyEntity,
    val tenant: TenantEntity,
    val property: PropertyEntity,
    val room: RoomEntity?,
    val bed: BedEntity?,
    val rates: List<RentRateEntity>,
    val recurring: List<RecurringChargeEntity>,
    /** All charges including waived ones. */
    val charges: List<ChargeEntity>,
    /** DUES payments. */
    val payments: List<PaymentEntity>,
    val depositPayments: List<PaymentEntity>,
    val depositTxns: List<DepositTxnEntity>,
    val messages: List<MessageLogEntity>,
    val settlement: SettlementEntity?,
    val alloc: AllocationResult,
) {
    val id: String get() = tenancy.id
    val name: String get() = tenant.name
    val status: String get() = tenancy.status
    val isEnded: Boolean get() = tenancy.status == "ENDED"
    val cycle: CycleMode get() = CycleMode.valueOf(tenancy.cycleMode)
    val startDate: LocalDate get() = tenancy.startDate.date()

    fun rentOn(date: LocalDate): Long =
        if (rates.isEmpty()) 0 else RentRates.rateFor(rates.map { RateChange(it.amount, it.effectiveFrom.date()) }, date)

    val currentRent: Long get() = rentOn(today())

    /** "101 · A" for a PG bed, "101" for a rented room. */
    val placeLabel: String
        get() {
            val r = room?.name ?: "?"
            return if (property.isPg && bed != null) "$r · ${bed.label}" else r
        }

    val balance: Long get() = alloc.balance
    val due: Long get() = alloc.due
    val advance: Long get() = alloc.advance

    val depositReceived: Long get() = depositPayments.sumOf { it.amount }
    val depositHeld: Long
        get() = Deposit.held(
            depositReceived,
            depositTxns.filter { it.type == "DEDUCT" }.sumOf { it.amount },
            depositTxns.filter { it.type == "REFUND" }.sumOf { it.amount },
            depositTxns.filter { it.type == "ADJUST_TO_DUES" }.sumOf { it.amount },
        )

    fun rowStatus(day: LocalDate): RowStatus = Allocator.rowStatus(alloc, day)

    /** The leaving date once notice is given: notice date + notice days. */
    val leavingDate: LocalDate?
        get() = tenancy.endDate?.date()
            ?: tenancy.noticeGivenOn?.let { Notice.requiredLeavingDate(it.date(), tenancy.noticeDays) }

    fun remindedOn(day: LocalDate): Boolean =
        messages.any { it.kind == "REMINDER" && it.sentAt.istDate() == day }

    /** The oldest open charge, used for the reminder's period and due date. */
    val oldestOpen: ChargeEntity?
        get() = alloc.charges.filter { !it.charge.waived && it.open > 0 }
            .minByOrNull { it.charge.due }?.let { s -> charges.firstOrNull { it.id == s.charge.id } }

    val lastPayment: PaymentEntity? get() = (payments + depositPayments).maxWithOrNull(compareBy({ it.paidOn }, { it.createdAt }))

    /** 1 monthly, 3 quarterly, 6 half-yearly, 12 yearly. */
    val cycleMonths: Int get() = tenancy.cycleMonths.coerceIn(1, 12)

    fun currentPeriodStart(day: LocalDate) =
        PeriodCalculator.periodContaining(startDate, cycle, tenancy.dueDay, day, cycleMonths).start

    /** The day the rent last changed, or the move-in day. */
    val lastRentChange: LocalDate
        get() = rates.maxOfOrNull { it.effectiveFrom }?.date()?.let { maxOf(it, startDate) } ?: startDate

    /** Key for "Not now" on the rent increase reminder; a new rate makes a new key. */
    val increaseKey: String get() = "$id:$lastRentChange"
}

data class RoomView(
    val room: RoomEntity,
    val beds: List<BedEntity>,
    /** Live (ACTIVE or NOTICE) tenancy per bed id. */
    val occupants: Map<String, TenancyView>,
) {
    val filled: Int get() = beds.count { occupants.containsKey(it.id) }
    val anyOverdue: Boolean get() = occupants.values.any { it.rowStatus(today()) == RowStatus.OVERDUE }
}

/** One read of the whole database, shared by every screen. */
data class World(
    val properties: List<PropertyEntity>,
    val rooms: List<RoomEntity>,
    val beds: List<BedEntity>,
    val tenancies: List<TenancyView>,
    val readings: List<MeterReadingEntity>,
    val bills: List<ElectricityBillEntity>,
    val photos: List<PhotoEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
) {
    val activeProperties: List<PropertyEntity> get() = properties.filter { !it.archived }
    val live: List<TenancyView> get() = tenancies.filter { !it.isEnded }

    fun property(id: String?): PropertyEntity? = properties.firstOrNull { it.id == id }
    fun tenancy(id: String?): TenancyView? = tenancies.firstOrNull { it.id == id }
    fun room(id: String?): RoomEntity? = rooms.firstOrNull { it.id == id }

    /** The property to show: the saved choice if it still exists, else the first one. */
    fun currentProperty(savedId: String): PropertyEntity? =
        activeProperties.firstOrNull { it.id == savedId } ?: activeProperties.firstOrNull()

    fun roomsOf(propertyId: String): List<RoomView> {
        val liveByBed = live.associateBy { it.tenancy.bedId }
        return rooms.filter { it.propertyId == propertyId }
            .sortedWith(compareBy({ it.sortOrder }, { it.name }))
            .map { r ->
                val bs = beds.filter { it.roomId == r.id }.sortedWith(compareBy({ it.sortOrder }, { it.label }))
                RoomView(r, bs, bs.mapNotNull { b -> liveByBed[b.id]?.let { b.id to it } }.toMap())
            }
    }

    fun liveIn(propertyId: String) = live.filter { it.property.id == propertyId }

    fun emptyBeds(propertyId: String): List<Pair<RoomEntity, BedEntity>> =
        roomsOf(propertyId).flatMap { rv -> rv.beds.filter { !rv.occupants.containsKey(it.id) }.map { rv.room to it } }

    fun monthSummary(propertyId: String?, month: YearMonth): MonthSummary {
        val ts = tenancies.filter { propertyId == null || it.property.id == propertyId }
        return Summaries.month(ts.map { it.alloc }, ts.flatMap { t -> t.payments.map { it.toIn() } }, month)
    }

    fun lastReading(roomId: String): MeterReadingEntity? =
        readings.filter { it.roomId == roomId }.maxWithOrNull(compareBy({ it.readingDate }, { it.createdAt }))

    fun billsFor(roomId: String) = bills.filter { it.roomId == roomId }.sortedByDescending { it.periodEnd }

    fun photosOf(ownerId: String) = photos.filter { it.ownerId == ownerId }.sortedBy { it.createdAt }

    fun expensesOf(propertyId: String?, month: YearMonth? = null) = expenses
        .filter { (propertyId == null || it.propertyId == propertyId) && (month == null || YearMonth.from(it.date.date()) == month) }
        .sortedWith(compareByDescending<ExpenseEntity> { it.date }.thenByDescending { it.createdAt })

    fun profit(propertyId: String?, month: YearMonth): Profit {
        val ts = tenancies.filter { propertyId == null || it.property.id == propertyId }
        return Profits.month(ts.flatMap { t -> t.payments.map { it.toIn() } }, expensesOf(propertyId).map { ExpenseIn(it.date.date(), it.amount) }, month)
    }

    /** Live tenants whose rent has not changed for [months] months and who were not snoozed. */
    fun increaseDue(propertyId: String?, day: LocalDate, months: Int, snoozed: Set<String>): List<TenancyView> =
        live.filter { (propertyId == null || it.property.id == propertyId) && it.status == "ACTIVE" }
            .filter { RentIncrease.isDue(it.lastRentChange, day, months) && it.increaseKey !in snoozed }
            .sortedBy { it.lastRentChange }

    /** Tenants who left with money still owed (shown in Reports). */
    val pastWithDues: List<TenancyView> get() = tenancies.filter { it.isEnded && it.due > 0 }

    companion object {
        val EMPTY = World(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}
