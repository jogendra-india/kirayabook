package com.kirayabook.rules

import java.time.LocalDate

data class ChargeIn(
    val id: String,
    val type: ChargeType,
    val amount: Long,
    val due: LocalDate,
    val createdAt: Long,
    val waived: Boolean = false,
)

data class PaymentIn(val id: String, val amount: Long, val paidOn: LocalDate, val createdAt: Long)

data class Allocation(val paymentId: String, val chargeId: String, val amount: Long)

enum class ChargeStatus { PAID, PARTLY_PAID, OVERDUE, DUE_SOON, UPCOMING }

/** Row status on Home, worst first. */
enum class RowStatus { OVERDUE, DUE_SOON, UPCOMING, PAID, ADVANCE }

data class ChargeState(val charge: ChargeIn, val paid: Long, val fullyPaidOn: LocalDate?) {
    val open: Long get() = charge.amount - paid
}

data class AllocationResult(
    val allocations: List<Allocation>,
    val charges: List<ChargeState>,
    /** Charges not waived − DUES payments. Negative means advance. */
    val balance: Long,
) {
    val advance: Long get() = if (balance < 0) -balance else 0
    val due: Long get() = if (balance > 0) balance else 0
    fun state(chargeId: String) = charges.firstOrNull { it.charge.id == chargeId }

    /** The charges each payment paid for, used to print periods on a receipt. */
    fun chargesPaidBy(paymentId: String): List<String> = allocations.filter { it.paymentId == paymentId }.map { it.chargeId }
}

/** First-in-first-out allocation of DUES payments to charges (spec: Payments and balance). */
object Allocator {
    private fun typeRank(t: ChargeType) = if (t == ChargeType.RENT) 0 else 1

    fun allocate(charges: List<ChargeIn>, payments: List<PaymentIn>): AllocationResult {
        val live = charges.filter { !it.waived }
            .sortedWith(compareBy<ChargeIn>({ it.due }, { typeRank(it.type) }, { it.createdAt }, { it.id }))
        val pays = payments.sortedWith(compareBy<PaymentIn>({ it.paidOn }, { it.createdAt }, { it.id }))
        val paid = LongArray(live.size)
        val doneOn = arrayOfNulls<LocalDate>(live.size)
        val allocs = ArrayList<Allocation>()
        var ci = 0
        for (p in pays) {
            var left = p.amount
            while (left > 0 && ci < live.size) {
                val need = live[ci].amount - paid[ci]
                if (need <= 0) { ci++; continue }
                val take = minOf(need, left)
                paid[ci] += take
                left -= take
                allocs.add(Allocation(p.id, live[ci].id, take))
                if (paid[ci] == live[ci].amount) {
                    doneOn[ci] = p.paidOn
                    ci++
                }
            }
        }
        // Zero-amount charges count as paid on their due date.
        live.forEachIndexed { i, c -> if (c.amount <= 0 && doneOn[i] == null) doneOn[i] = c.due }
        val states = live.mapIndexed { i, c -> ChargeState(c, paid[i], doneOn[i]) } +
            charges.filter { it.waived }.map { ChargeState(it, 0, null) }
        val balance = live.sumOf { it.amount } - payments.sumOf { it.amount }
        return AllocationResult(allocs, states, balance)
    }

    fun status(s: ChargeState, today: LocalDate): ChargeStatus = when {
        s.charge.waived || s.open <= 0 -> ChargeStatus.PAID
        today > s.charge.due -> ChargeStatus.OVERDUE
        s.paid > 0 -> ChargeStatus.PARTLY_PAID
        !s.charge.due.isAfter(today.plusDays(3)) -> ChargeStatus.DUE_SOON
        else -> ChargeStatus.UPCOMING
    }

    /** The worst status among a tenant's open charges. */
    fun rowStatus(r: AllocationResult, today: LocalDate): RowStatus {
        val open = r.charges.filter { !it.charge.waived && it.open > 0 }.map { status(it, today) }
        return when {
            ChargeStatus.OVERDUE in open -> RowStatus.OVERDUE
            ChargeStatus.DUE_SOON in open || ChargeStatus.PARTLY_PAID in open -> RowStatus.DUE_SOON
            ChargeStatus.UPCOMING in open -> RowStatus.UPCOMING
            r.advance > 0 -> RowStatus.ADVANCE
            else -> RowStatus.PAID
        }
    }
}
