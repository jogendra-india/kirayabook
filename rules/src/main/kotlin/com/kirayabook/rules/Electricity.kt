package com.kirayabook.rules

import java.time.LocalDate

enum class ElectricityMode { INCLUDED, FIXED, METER }
enum class SplitMethod { EQUAL, BY_DAYS }

data class Occupant(val tenancyId: String, val start: LocalDate, val end: LocalDate?)

data class Share(val tenancyId: String, val days: Long, val amount: Long)

sealed class UnitsResult {
    data class Ok(val units: Double) : UnitsResult()
    /** The current reading is lower than the previous one: ask "Meter changed?". */
    object LowerThanPrevious : UnitsResult()
}

data class MeterChange(val oldFinal: Double, val newStart: Double)

/** Units, bill total and exact-rupee shares (spec: Electricity, meter mode). */
object ElectricitySplitter {

    fun units(previous: Double, current: Double, change: MeterChange? = null): UnitsResult {
        if (change != null) {
            val u = (change.oldFinal - previous) + (current - change.newStart)
            return if (u < 0) UnitsResult.LowerThanPrevious else UnitsResult.Ok(u)
        }
        return if (current < previous) UnitsResult.LowerThanPrevious else UnitsResult.Ok(current - previous)
    }

    /** units × rate per unit + fixed amount, rounded to the rupee. Rate and fixed are in paise. */
    fun total(units: Double, ratePerUnit: Long, fixed: Long): Long =
        Money.roundToRupee(units * ratePerUnit + fixed)

    /**
     * Splits [total] among tenants who stayed any day in [start]..[end]. Shares are rounded down
     * to the rupee and the remaining rupees go one each to the tenants with the most days, so the
     * shares always add up to the total. An empty room returns no shares ("Owner pays").
     */
    fun split(total: Long, start: LocalDate, end: LocalDate, occupants: List<Occupant>, method: SplitMethod): List<Share> {
        val withDays = occupants.map { it to PeriodCalculator.overlapDays(start, end, it.start, it.end) }
            .filter { it.second > 0 }
        if (withDays.isEmpty() || total <= 0) return emptyList()
        val totalRupees = total / 100
        val sumDays = withDays.sumOf { it.second }
        val base = withDays.map { (o, d) ->
            val r = when (method) {
                SplitMethod.BY_DAYS -> totalRupees * d / sumDays
                SplitMethod.EQUAL -> totalRupees / withDays.size
            }
            o to r
        }.toMutableList()
        var left = totalRupees - base.sumOf { it.second }
        // Most days first; ties keep the given order.
        val order = withDays.indices.sortedWith(compareByDescending<Int> { withDays[it].second }.thenBy { it })
        var i = 0
        while (left > 0) {
            val idx = order[i % order.size]
            base[idx] = base[idx].first to base[idx].second + 1
            left--
            i++
        }
        return base.mapIndexed { idx, (o, r) -> Share(o.tenancyId, withDays[idx].second, r * 100) }
    }
}
