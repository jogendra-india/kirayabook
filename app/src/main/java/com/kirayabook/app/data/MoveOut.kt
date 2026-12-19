package com.kirayabook.app.data

import com.kirayabook.rules.ChargeGenerator
import com.kirayabook.rules.Deduction
import com.kirayabook.rules.Notice
import com.kirayabook.rules.Period
import com.kirayabook.rules.PeriodCalculator
import com.kirayabook.rules.SettlementCalculator
import java.time.LocalDate

/**
 * Everything S13 shows before the owner confirms, worked out the same way [Repository.moveOut]
 * writes it (spec: Deposit and move-out settlement).
 */
data class SettlementPlan(
    val leaving: LocalDate,
    val lastPeriod: Period,
    /** Rent for the last period after the pro-rata switch. */
    val finalRent: Long,
    /** The last period's rent charge as it stands now, if it exists. */
    val existingLastRent: ChargeEntity?,
    /** Automatic charges for periods that start after the leaving date; they are removed. */
    val removed: List<ChargeEntity>,
    val shortfall: Long,
    val deductions: List<Deduction>,
    /** Dues after the final charges, before the deposit. Negative means advance. */
    val dues: Long,
    val depositHeld: Long,
    val depositToDues: Long,
    val deductedFromDeposit: Long,
    /** Parts of deductions the deposit could not cover; added as charges the tenant owes. */
    val deductionsOwed: Long,
    /** Advance money given back with the refund. */
    val advanceReturned: Long,
    val refund: Long,
    val owes: Long,
) {
    /** Positive = refund, negative = tenant owes. */
    val resultAmount: Long get() = if (owes > 0) -owes else refund
    val deductionsTotal: Long get() = deductions.sumOf { maxOf(0, it.amount) }
}

object MoveOutPlanner {
    fun suggestedShortfall(t: TenancyView, leaving: LocalDate): Long =
        Notice.shortfallCharge(t.rentOn(leaving), t.tenancy.noticeGivenOn?.date(), t.tenancy.noticeDays, leaving)

    fun plan(
        t: TenancyView,
        leaving: LocalDate,
        prorate: Boolean,
        shortfall: Long,
        deductions: List<Deduction>,
    ): SettlementPlan {
        val last = PeriodCalculator.periodContaining(t.startDate, t.cycle, t.tenancy.dueDay, leaving, t.cycleMonths)
        val rent = t.rentOn(last.start) * last.months
        val lastKey = ChargeGenerator.rentKey(t.id, last.start)
        val existing = t.charges.firstOrNull { it.sourceKey == lastKey }
        // A full last period keeps the charge as it is (the first period may already be pro-rata).
        val finalRent = if (!prorate || leaving >= last.end) {
            existing?.amount ?: rent
        } else {
            SettlementCalculator.finalRent(rent, t.cycle, last, leaving, true)
        }
        val removed = t.charges.filter { c ->
            c.source == "AUTO" && c.periodStart.date() > leaving && c.electricityBillId == null &&
                (c.sourceKey?.startsWith("RENT:") == true || c.sourceKey?.startsWith("REC:") == true || c.sourceKey?.startsWith("ELEC:") == true)
        }
        val removedLive = removed.filter { !it.waived }.sumOf { it.amount }
        val lastDelta = if (existing == null) finalRent else if (existing.waived) 0 else finalRent - existing.amount
        var b = t.balance - removedLive + lastDelta + maxOf(0, shortfall)
        val dues = b
        var held = maxOf(0, t.depositHeld)
        val depositHeld = held
        val toDues = if (b > 0) minOf(b, held) else 0
        held -= toDues
        b -= toDues
        var fromDep = 0L
        var owedDed = 0L
        deductions.forEach { d ->
            val a = maxOf(0, d.amount)
            val take = minOf(a, held)
            held -= take
            fromDep += take
            owedDed += a - take
        }
        b += owedDed
        val advanceReturned = if (b < 0) -b else 0
        b = maxOf(0, b)
        return SettlementPlan(
            leaving = leaving,
            lastPeriod = last,
            finalRent = finalRent,
            existingLastRent = existing,
            removed = removed,
            shortfall = maxOf(0, shortfall),
            deductions = deductions.filter { it.amount > 0 },
            dues = dues,
            depositHeld = depositHeld,
            depositToDues = toDues,
            deductedFromDeposit = fromDep,
            deductionsOwed = owedDed,
            advanceReturned = advanceReturned,
            refund = held + advanceReturned,
            owes = b,
        )
    }
}
