package com.kirayabook.rules

import java.time.LocalDate
import java.time.YearMonth

data class MonthSummary(
    /** Charges (not waived) whose due date is in the month. */
    val expected: Long,
    /** How much of those charges has been paid. */
    val received: Long,
    /** DUES payments with paid_on in the month (cash that came in). */
    val collected: Long,
    val chargeCount: Int,
) {
    val due: Long get() = maxOf(0, expected - received)
    /** 0.0 to 1.0 for the progress ring. */
    val progress: Float get() = if (expected <= 0) 0f else (received.toFloat() / expected).coerceIn(0f, 1f)
    val allReceived: Boolean get() = chargeCount > 0 && due == 0L
}

/** The month card and the Month report use this same function (AC-30). */
object Summaries {
    fun month(results: List<AllocationResult>, payments: List<PaymentIn>, month: YearMonth): MonthSummary {
        var expected = 0L
        var received = 0L
        var count = 0
        results.forEach { r ->
            r.charges.filter { !it.charge.waived && YearMonth.from(it.charge.due) == month }.forEach {
                expected += it.charge.amount
                received += it.paid
                count++
            }
        }
        val collected = payments.filter { YearMonth.from(it.paidOn) == month }.sumOf { it.amount }
        return MonthSummary(expected, received, collected, count)
    }

    /** Twelve months of the financial year starting 1 April. */
    fun financialYearMonths(anyDate: LocalDate): List<YearMonth> {
        val start = YearMonth.from(ReceiptNumberer.fyStart(anyDate))
        return (0L until 12L).map { start.plusMonths(it) }
    }

    /**
     * On-time streak: months in a row (ending with the last finished month) where every rent
     * charge due in that month was fully paid by the 10th of the month or its due date if later.
     * A broken streak simply restarts from zero.
     */
    fun onTimeStreak(results: List<AllocationResult>, today: LocalDate): Int {
        var streak = 0
        var m = YearMonth.from(today).minusMonths(1)
        repeat(36) {
            val rents = results.flatMap { r -> r.charges.filter { it.charge.type == ChargeType.RENT && !it.charge.waived && YearMonth.from(it.charge.due) == m } }
            if (rents.isEmpty()) return streak
            val ok = rents.all { s ->
                val limit = maxOf(m.atDay(10), s.charge.due)
                s.fullyPaidOn != null && !s.fullyPaidOn.isAfter(limit)
            }
            if (!ok) return streak
            streak++
            m = m.minusMonths(1)
        }
        return streak
    }
}
