package com.kirayabook.rules

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class CycleMode { FIXED_DATE, JOINING_DATE }

/**
 * One rent period. [end] is inclusive. [months] is how many months of rent it holds: 1 for a
 * monthly cycle, 3 for quarterly, and so on (a part first month is always 1).
 */
data class Period(val start: LocalDate, val end: LocalDate, val due: LocalDate, val months: Int = 1) {
    val days: Long get() = ChronoUnit.DAYS.between(start, end) + 1
}

/** Periods and due dates for both rent cycles (spec: Business rules > Rent cycles). */
object PeriodCalculator {

    /** The due date for a fixed-date month: the due day, or the month's last day when shorter. */
    fun fixedDue(month: YearMonth, dueDay: Int): LocalDate =
        month.atDay(dueDay.coerceIn(1, 31).coerceAtMost(month.lengthOfMonth()))

    /** Start of the k-th joining-date period (k = 0 is the move-in day). */
    fun joiningStart(moveIn: LocalDate, k: Int): LocalDate {
        val ym = YearMonth.from(moveIn).plusMonths(k.toLong())
        return ym.atDay(moveIn.dayOfMonth.coerceAtMost(ym.lengthOfMonth()))
    }

    /**
     * The k-th period of a tenancy (k = 0 is the first). [every] is the cycle length in months:
     * 1 monthly, 3 quarterly, 6 half-yearly, 12 yearly.
     *
     * Fixed date with a longer cycle: a part first month (move-in not on the 1st) is its own
     * one-month period, then blocks of [every] months start on the 1st of the next month.
     * Joining date: blocks of [every] months from the move-in day.
     */
    fun period(moveIn: LocalDate, mode: CycleMode, dueDay: Int, k: Int, every: Int = 1): Period {
        val n = every.coerceIn(1, 12)
        return when (mode) {
            CycleMode.FIXED_DATE -> {
                val first = YearMonth.from(moveIn)
                val part = moveIn.dayOfMonth != 1
                if (k == 0 && part) {
                    // First period runs from move-in to month end, due on the move-in date.
                    Period(moveIn, first.atEndOfMonth(), moveIn, 1)
                } else {
                    val blockStart = if (part) first.plusMonths(1 + (k - 1).toLong() * n) else first.plusMonths(k.toLong() * n)
                    val blockEnd = blockStart.plusMonths(n - 1L)
                    Period(blockStart.atDay(1), blockEnd.atEndOfMonth(), fixedDue(blockStart, dueDay), n)
                }
            }
            CycleMode.JOINING_DATE -> {
                val s = joiningStart(moveIn, k * n)
                val next = joiningStart(moveIn, (k + 1) * n)
                Period(s, next.minusDays(1), s, n)
            }
        }
    }

    /**
     * All periods whose start is on or before [upTo] and on or before [endDate] (when set).
     * The last period is not clipped here; move-out decides the last month's amount.
     */
    fun periodsUpTo(moveIn: LocalDate, mode: CycleMode, dueDay: Int, upTo: LocalDate, endDate: LocalDate? = null, every: Int = 1): List<Period> {
        val limit = if (endDate != null && endDate < upTo) endDate else upTo
        val out = ArrayList<Period>()
        var k = 0
        while (k < 1200) {
            val p = period(moveIn, mode, dueDay, k, every)
            if (p.start > limit) break
            out.add(p)
            k++
        }
        return out
    }

    /** The period that contains [date] (date on or after move-in), or the first period. */
    fun periodContaining(moveIn: LocalDate, mode: CycleMode, dueDay: Int, date: LocalDate, every: Int = 1): Period {
        val all = periodsUpTo(moveIn, mode, dueDay, date, every = every)
        return all.lastOrNull() ?: period(moveIn, mode, dueDay, 0, every)
    }

    /** Inclusive days that [aStart..aEnd] and [bStart..bEnd] share (bEnd null = open). */
    fun overlapDays(aStart: LocalDate, aEnd: LocalDate, bStart: LocalDate, bEnd: LocalDate?): Long {
        val s = maxOf(aStart, bStart)
        val e = if (bEnd == null) aEnd else minOf(aEnd, bEnd)
        return if (e < s) 0 else ChronoUnit.DAYS.between(s, e) + 1
    }
}
