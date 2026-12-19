package com.kirayabook.rules

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class Deduction(val reason: String, val amount: Long)

data class SettlementResult(
    /** Unpaid dues at move-out, after final charges. */
    val dues: Long,
    val depositHeld: Long,
    /** Deposit used to pay the dues (ADJUST_TO_DUES). */
    val depositToDues: Long,
    /** Deductions taken from the deposit (DEDUCT). */
    val deductedFromDeposit: Long,
    /** Deductions the deposit could not cover; they become a DEDUCTION charge. */
    val deductionsOwed: Long,
    val deductionsTotal: Long,
    /** Deposit left to give back (REFUND). */
    val refund: Long,
    /** What the tenant still owes after the deposit is used. */
    val tenantOwes: Long,
) {
    /** Positive = refund to the tenant, negative = tenant owes. */
    val resultAmount: Long get() = if (tenantOwes > 0) -tenantOwes else refund
}

object Notice {
    /** Required leaving date = notice given on + notice days. */
    fun requiredLeavingDate(noticeGivenOn: LocalDate, noticeDays: Int): LocalDate = noticeGivenOn.plusDays(noticeDays.toLong())

    /** Days short of the notice period; 0 when the tenant left on or after the required date. */
    fun shortfallDays(noticeGivenOn: LocalDate?, noticeDays: Int, leaving: LocalDate): Long {
        val given = noticeGivenOn ?: leaving
        val required = requiredLeavingDate(given, noticeDays)
        val d = ChronoUnit.DAYS.between(leaving, required)
        return if (d > 0) d else 0
    }

    /** Shortfall charge = monthly rent × shortfall days ÷ 30 (a suggestion the owner can edit). */
    fun shortfallCharge(rent: Long, noticeGivenOn: LocalDate?, noticeDays: Int, leaving: LocalDate): Long =
        Money.share(rent, shortfallDays(noticeGivenOn, noticeDays, leaving), 30)
}

object Deposit {
    /** Deposit held = DEPOSIT payments − DEDUCT − REFUND − ADJUST_TO_DUES. */
    fun held(received: Long, deducted: Long, refunded: Long, adjusted: Long) = received - deducted - refunded - adjusted
}

/** Move-out settlement (spec: Deposit and move-out settlement). */
object SettlementCalculator {
    /**
     * [dues] are the unpaid dues after the final charges (final rent, shortfall, open electricity)
     * were added. Dues are covered from the deposit first, then deductions; what is left is the refund.
     */
    fun settle(dues: Long, depositHeld: Long, deductions: List<Deduction>): SettlementResult {
        val d = maxOf(0, dues)
        val held = maxOf(0, depositHeld)
        val toDues = minOf(d, held)
        val afterDues = held - toDues
        val dedTotal = deductions.sumOf { maxOf(0, it.amount) }
        val fromDeposit = minOf(dedTotal, afterDues)
        val owedDed = dedTotal - fromDeposit
        val refund = afterDues - fromDeposit
        val owes = (d - toDues) + owedDed
        return SettlementResult(
            dues = d,
            depositHeld = held,
            depositToDues = toDues,
            deductedFromDeposit = fromDeposit,
            deductionsOwed = owedDed,
            deductionsTotal = dedTotal,
            refund = refund,
            tenantOwes = owes,
        )
    }

    /**
     * The last rent amount for a tenancy leaving on [leaving] whose last period is [period];
     * [rent] is the full amount for that period (monthly rent × months).
     * Fixed date: pro-rata by default; joining date: full by default. [prorate] flips the default.
     */
    fun finalRent(rent: Long, mode: CycleMode, period: Period, leaving: LocalDate, prorate: Boolean): Long {
        if (!prorate) return rent
        // A quarterly or yearly block: rent for the days stayed out of the block's days.
        if (period.months > 1) return if (leaving >= period.end) rent else ProRata.lastPeriodJoining(rent, period, leaving)
        return when (mode) {
            CycleMode.FIXED_DATE -> if (leaving >= period.end) rent else ProRata.lastMonthFixed(rent, period.start, leaving)
            CycleMode.JOINING_DATE -> if (leaving >= period.end) rent else ProRata.lastPeriodJoining(rent, period, leaving)
        }
    }

    fun defaultProrate(mode: CycleMode) = mode == CycleMode.FIXED_DATE
}
