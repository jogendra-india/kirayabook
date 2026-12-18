package com.kirayabook.rules

import java.time.LocalDate

/** Receipt numbers: {prefix}-{financial year}-{4-digit sequence}, restarting on 1 April. */
object ReceiptNumberer {
    /** "2026-27" for any date from 1 Apr 2026 to 31 Mar 2027. */
    fun financialYear(date: LocalDate): String {
        val start = if (date.monthValue >= 4) date.year else date.year - 1
        return "$start-" + ((start + 1) % 100).toString().padStart(2, '0')
    }

    /** First day of the financial year that contains [date]. */
    fun fyStart(date: LocalDate): LocalDate =
        LocalDate.of(if (date.monthValue >= 4) date.year else date.year - 1, 4, 1)

    fun format(prefix: String, date: LocalDate, seq: Int): String =
        "${prefix.ifBlank { "KB" }}-${financialYear(date)}-${seq.toString().padStart(4, '0')}"

    /** The sequence of an existing receipt number in [fy], or null if it belongs to another year. */
    fun seqOf(receiptNo: String, fy: String): Int? {
        val tail = receiptNo.substringAfterLast('-')
        val yearPart = receiptNo.dropLast(tail.length + 1).takeLast(fy.length)
        return if (yearPart == fy) tail.toIntOrNull() else null
    }

    /** Next receipt number for a payment on [date], given the numbers already used. */
    fun next(prefix: String, date: LocalDate, existing: Collection<String>): String {
        val fy = financialYear(date)
        val max = existing.mapNotNull { seqOf(it, fy) }.maxOrNull() ?: 0
        return format(prefix, date, max + 1)
    }
}
