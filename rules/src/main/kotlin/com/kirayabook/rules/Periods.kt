package com.kirayabook.rules

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class CycleMode { FIXED_DATE, JOINING_DATE }

/** One rent period. [end] is inclusive. */
data class Period(val start: LocalDate, val end: LocalDate, val due: LocalDate) {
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

    /** The k-th period of a tenancy (k = 0 is the first). */
    fun period(moveIn: LocalDate, mode: CycleMode, dueDay: Int, k: Int): Period = when (mode) {
        CycleMode.FIXED_DATE -> {
            val ym = YearMonth.from(moveIn).plusMonths(k.toLong())
            if (k == 0) {
                // First period runs from move-in to month end; due on the move-in date if it is not the 1st.
                val end = ym.atEndOfMonth()
                val due = if (moveIn.dayOfMonth == 1) fixedDue(ym, dueDay) else moveIn
                Period(moveIn, end, due)
            } else {
                Period(ym.atDay(1), ym.atEndOfMonth(), fixedDue(ym, dueDay))
            }
        }
        CycleMode.JOINING_DATE -> {
            val s = joiningStart(moveIn, k)
            val next = joiningStart(moveIn, k + 1)
            Period(s, next.minusDays(1), s)
        }
    }

    /**
     * All periods whose start is on or before [upTo] and on or before [endDate] (when set).
     * The last period is not clipped here; move-out decides the last month's amount.
     */
    fun periodsUpTo(moveIn: LocalDate, mode: CycleMode, dueDay: Int, upTo: LocalDate, endDate: LocalDate? = null): List<Period> {
        val limit = if (endDate != null && endDate < upTo) endDate else upTo
        val out = ArrayList<Period>()
        var k = 0
        while (k < 1200) {
            val p = period(moveIn, mode, dueDay, k)
            if (p.start > limit) break
            out.add(p)
            k++
        }
        return out
    }

    /** The period that contains [date] (date on or after move-in), or the first period. */
    fun periodContaining(moveIn: LocalDate, mode: CycleMode, dueDay: Int, date: LocalDate): Period {
        val all = periodsUpTo(moveIn, mode, dueDay, date)
        return all.lastOrNull() ?: period(moveIn, mode, dueDay, 0)
    }

    /** Inclusive days that [aStart..aEnd] and [bStart..bEnd] share (bEnd null = open). */
    fun overlapDays(aStart: LocalDate, aEnd: LocalDate, bStart: LocalDate, bEnd: LocalDate?): Long {
        val s = maxOf(aStart, bStart)
        val e = if (bEnd == null) aEnd else minOf(aEnd, bEnd)
        return if (e < s) 0 else ChronoUnit.DAYS.between(s, e) + 1
    }
}
