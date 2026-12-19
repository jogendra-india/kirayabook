package com.kirayabook.rules

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class ChargeType { RENT, ELECTRICITY, MAINTENANCE, FOOD, WATER, REPAIR, LATE_FEE, NOTICE_SHORTFALL, DEDUCTION, OTHER }

data class RateChange(val amount: Long, val effectiveFrom: LocalDate)

data class Recurring(
    val id: String,
    val type: ChargeType,
    val amount: Long,
    val note: String,
    val start: LocalDate,
    val end: LocalDate?,
)

/** Everything the charge generator needs to know about one tenancy. */
data class TenancyTerms(
    val id: String,
    val moveIn: LocalDate,
    val mode: CycleMode,
    val dueDay: Int,
    val endDate: LocalDate? = null,
    /** Periods that start before this date are not charged ("All paid till now"). */
    val chargeFrom: LocalDate? = null,
    /** Fixed-date first month: charge the full month instead of pro-rata. */
    val firstMonthFull: Boolean = false,
    /** Owner's own amount for the first month, if they changed it. */
    val firstMonthAmount: Long? = null,
    val rates: List<RateChange>,
    val recurring: List<Recurring> = emptyList(),
    /** Electricity in FIXED mode: this amount is added with each month of rent. */
    val fixedElectricity: Long? = null,
    /** Rent cycle in months: 1 monthly, 3 quarterly, 6 half-yearly, 12 yearly. Rates stay per month. */
    val everyMonths: Int = 1,
)

data class NewCharge(
    val type: ChargeType,
    val amount: Long,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val due: LocalDate,
    val sourceKey: String,
    val note: String = "",
)

object ProRata {
    /** Fixed date, first month: rent × days stayed ÷ days in that month. */
    fun firstMonthFixed(rent: Long, moveIn: LocalDate): Long {
        val len = moveIn.lengthOfMonth().toLong()
        val days = len - moveIn.dayOfMonth + 1
        return Money.share(rent, days, len)
    }

    /** Fixed date, last month: rent × days stayed (leaving day included) ÷ days in month. */
    fun lastMonthFixed(rent: Long, periodStart: LocalDate, leaving: LocalDate): Long {
        val len = leaving.lengthOfMonth().toLong()
        val days = ChronoUnit.DAYS.between(periodStart, leaving) + 1
        return Money.share(rent, days, len)
    }

    /** Joining date, last month with the switch on: rent × days stayed ÷ days in that period. */
    fun lastPeriodJoining(rent: Long, period: Period, leaving: LocalDate): Long {
        val days = ChronoUnit.DAYS.between(period.start, leaving) + 1
        return Money.share(rent, days, period.days)
    }

    /** Whether the first month is a part month (fixed date, move-in not on the 1st). */
    fun firstMonthIsPart(mode: CycleMode, moveIn: LocalDate) = mode == CycleMode.FIXED_DATE && moveIn.dayOfMonth != 1
}

object RentRates {
    /** The rate for a period is the latest change on or before the period start. */
    fun rateFor(rates: List<RateChange>, periodStart: LocalDate): Long {
        require(rates.isNotEmpty()) { "a tenancy needs a rent" }
        val sorted = rates.sortedBy { it.effectiveFrom }
        return sorted.lastOrNull { it.effectiveFrom <= periodStart }?.amount ?: sorted.first().amount
    }
}

/** Creates rent, recurring and fixed electricity charges. Safe to run any number of times. */
object ChargeGenerator {
    fun rentKey(tenancyId: String, start: LocalDate) = "RENT:$tenancyId:$start"
    fun recurringKey(recId: String, start: LocalDate) = "REC:$recId:$start"
    fun fixedElecKey(tenancyId: String, start: LocalDate) = "ELEC:$tenancyId:$start"

    fun generate(t: TenancyTerms, today: LocalDate, existingKeys: Set<String>): List<NewCharge> {
        val out = ArrayList<NewCharge>()
        val periods = PeriodCalculator.periodsUpTo(t.moveIn, t.mode, t.dueDay, today, t.endDate, t.everyMonths)
        periods.forEachIndexed { k, p ->
            if (t.chargeFrom != null && p.start < t.chargeFrom) return@forEachIndexed
            val rent = RentRates.rateFor(t.rates, p.start)
            val rk = rentKey(t.id, p.start)
            if (rk !in existingKeys) {
                val amount = when {
                    k == 0 && t.firstMonthAmount != null -> t.firstMonthAmount
                    k == 0 && ProRata.firstMonthIsPart(t.mode, t.moveIn) && !t.firstMonthFull ->
                        ProRata.firstMonthFixed(rent, t.moveIn)
                    else -> rent * p.months
                }
                out.add(NewCharge(ChargeType.RENT, amount, p.start, p.end, p.due, rk))
            }
            t.recurring.forEach { r ->
                val active = r.start <= p.end && (r.end == null || r.end >= p.start)
                val key = recurringKey(r.id, p.start)
                if (active && key !in existingKeys) {
                    out.add(NewCharge(r.type, r.amount * p.months, p.start, p.end, p.due, key, r.note))
                }
            }
            t.fixedElectricity?.takeIf { it > 0 }?.let { amt ->
                val key = fixedElecKey(t.id, p.start)
                if (key !in existingKeys) out.add(NewCharge(ChargeType.ELECTRICITY, amt * p.months, p.start, p.end, p.due, key))
            }
        }
        return out
    }
}

enum class LateFeeType { NONE, FLAT, PER_DAY }

data class LateFeeRule(val type: LateFeeType, val amount: Long, val cap: Long, val graceDays: Int)

object LateFee {
    fun key(rentChargeId: String) = "LATE:$rentChargeId"

    /**
     * Late fee for one RENT charge. [fullyPaidOn] is the date the rent became fully paid, or null.
     * Per-day fees grow daily and freeze once the rent is paid. Returns 0 when no fee applies.
     */
    fun amount(rule: LateFeeRule, due: LocalDate, fullyPaidOn: LocalDate?, today: LocalDate): Long {
        if (rule.type == LateFeeType.NONE || rule.amount <= 0) return 0
        val lateFrom = due.plusDays(rule.graceDays.toLong())
        val end = fullyPaidOn ?: today
        val daysLate = ChronoUnit.DAYS.between(lateFrom, end)
        if (daysLate <= 0) return 0
        return when (rule.type) {
            LateFeeType.FLAT -> rule.amount
            LateFeeType.PER_DAY -> {
                val fee = rule.amount * daysLate
                if (rule.cap > 0) minOf(fee, rule.cap) else fee
            }
            LateFeeType.NONE -> 0
        }
    }
}
