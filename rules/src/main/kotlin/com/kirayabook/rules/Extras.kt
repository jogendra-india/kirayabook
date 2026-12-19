package com.kirayabook.rules

import java.time.LocalDate
import java.time.YearMonth

/** Rent increase reminder (version 1.1): rent unchanged for [afterMonths] months is due a look. */
object RentIncrease {
    const val DEFAULT_MONTHS = 11

    /** The date the reminder shows: the last rent change (or move-in) plus [afterMonths]. */
    fun remindOn(lastChange: LocalDate, afterMonths: Int = DEFAULT_MONTHS): LocalDate =
        lastChange.plusMonths(afterMonths.coerceIn(1, 60).toLong())

    fun isDue(lastChange: LocalDate, today: LocalDate, afterMonths: Int = DEFAULT_MONTHS): Boolean =
        !today.isBefore(remindOn(lastChange, afterMonths))

    /** The new rent for a raise of [percent] %, rounded to the nearest ₹10 (paise in, paise out). */
    fun raised(rent: Long, percent: Int): Long {
        val raw = rent * (100 + percent) / 100.0
        return Math.round(raw / 1000.0) * 1000
    }
}

/** One line of a tenant's monthly statement: a charge (+) or a payment (−). */
data class StatementLine(val date: LocalDate, val label: String, val charge: Long, val paid: Long)

data class Statement(
    val month: YearMonth,
    /** Unpaid before the month began; negative is advance. */
    val opening: Long,
    val lines: List<StatementLine>,
) {
    val charged: Long get() = lines.sumOf { it.charge }
    val paid: Long get() = lines.sumOf { it.paid }
    val closing: Long get() = opening + charged - paid
}

data class StatementCharge(val due: LocalDate, val label: String, val amount: Long, val waived: Boolean)
data class StatementPayment(val paidOn: LocalDate, val label: String, val amount: Long)

/** Monthly statement per tenant (version 1.1): opening balance, the month's lines, closing balance. */
object Statements {
    fun build(month: YearMonth, charges: List<StatementCharge>, payments: List<StatementPayment>): Statement {
        val start = month.atDay(1)
        val live = charges.filter { !it.waived }
        val opening = live.filter { it.due < start }.sumOf { it.amount } - payments.filter { it.paidOn < start }.sumOf { it.amount }
        val lines = live.filter { YearMonth.from(it.due) == month }.map { StatementLine(it.due, it.label, it.amount, 0) } +
            payments.filter { YearMonth.from(it.paidOn) == month }.map { StatementLine(it.paidOn, it.label, 0, it.amount) }
        // Charges before payments on the same day, so the running balance reads naturally.
        return Statement(month, opening, lines.sortedWith(compareBy({ it.date }, { if (it.charge > 0) 0 else 1 })))
    }
}

/** Expense categories (version 1.1: expenses and profit). */
enum class ExpenseType { REPAIR, ELECTRICITY_BILL, WATER, MAINTENANCE, SALARY, TAX, LOAN, OTHER }

data class ExpenseIn(val date: LocalDate, val amount: Long)

data class Profit(val received: Long, val spent: Long) {
    val profit: Long get() = received - spent
}

object Profits {
    /** Money received (DUES payments in the month) minus expenses dated in the month. */
    fun month(payments: List<PaymentIn>, expenses: List<ExpenseIn>, month: YearMonth) = Profit(
        payments.filter { YearMonth.from(it.paidOn) == month }.sumOf { it.amount },
        expenses.filter { YearMonth.from(it.date) == month }.sumOf { it.amount },
    )
}

/** CSV that opens cleanly in Excel and Google Sheets. */
object Csv {
    /** Quotes when needed; a text cell starting with = + - @ gets a leading ' so it is never run as a formula. */
    fun cell(v: String, isNumber: Boolean = false): String {
        val safe = if (!isNumber && v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    /** Rupees with two decimals and no grouping, e.g. 12500.00. */
    fun rupees(paise: Long): String = (if (paise < 0) "-" else "") + "${Math.abs(paise) / 100}.${"%02d".format(Math.abs(paise) % 100)}"

    fun table(header: List<String>, rows: List<List<String>>, numberCols: Set<Int> = emptySet()): String {
        val sb = StringBuilder("\uFEFF") // BOM so Excel reads Hindi names correctly
        sb.append(header.joinToString(",") { cell(it) }).append("\r\n")
        rows.forEach { r -> sb.append(r.mapIndexed { i, v -> cell(v, i in numberCols) }.joinToString(",")).append("\r\n") }
        return sb.toString()
    }
}
