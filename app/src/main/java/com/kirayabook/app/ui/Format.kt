package com.kirayabook.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kirayabook.app.R
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** True when the app runs in Hindi. Set once at the root from the settings. */
val LocalHindi = staticCompositionLocalOf { false }

fun rupees(paise: Long): String = Money.format(paise)

private val HI = Locale.forLanguageTag("hi-IN")
private val EN = Locale.forLanguageTag("en-IN")
private fun loc(hindi: Boolean) = if (hindi) HI else EN

/** "5 Jan 2027" / "5 जन॰ 2027" (spec: Languages). Western digits in both. */
fun fmtDate(d: LocalDate, hindi: Boolean): String =
    d.format(DateTimeFormatter.ofPattern("d MMM yyyy", loc(hindi))).westernDigits()

fun fmtShort(d: LocalDate, hindi: Boolean): String =
    d.format(DateTimeFormatter.ofPattern("d MMM", loc(hindi))).westernDigits()

fun fmtMonth(m: YearMonth, hindi: Boolean): String =
    m.format(DateTimeFormatter.ofPattern("MMMM yyyy", loc(hindi))).westernDigits()

fun fmtMonthShort(m: YearMonth, hindi: Boolean): String =
    m.format(DateTimeFormatter.ofPattern("MMM", loc(hindi)))

/** "Jan 2027" or "20 Jan – 19 Feb" for a period. */
fun fmtPeriod(start: LocalDate, end: LocalDate, hindi: Boolean): String =
    if (start.dayOfMonth == 1 && end == start.withDayOfMonth(start.lengthOfMonth())) {
        start.format(DateTimeFormatter.ofPattern("MMM yyyy", loc(hindi))).westernDigits()
    } else if (start == end) {
        fmtDate(start, hindi)
    } else {
        fmtShort(start, hindi) + " – " + fmtShort(end, hindi)
    }

/** Some phones print Devanagari digits for the Hindi locale; the spec wants Western digits. */
private fun String.westernDigits(): String = buildString {
    for (ch in this@westernDigits) append(if (ch in '०'..'९') '0' + (ch - '०') else ch)
}

@Composable
fun hindi(): Boolean = LocalHindi.current

fun chargeLabel(type: ChargeType): Int = when (type) {
    ChargeType.RENT -> R.string.ch_rent
    ChargeType.ELECTRICITY -> R.string.ch_electricity
    ChargeType.MAINTENANCE -> R.string.ch_maintenance
    ChargeType.FOOD -> R.string.ch_food
    ChargeType.WATER -> R.string.ch_water
    ChargeType.REPAIR -> R.string.ch_repair
    ChargeType.LATE_FEE -> R.string.ch_late_fee
    ChargeType.NOTICE_SHORTFALL -> R.string.ch_notice
    ChargeType.DEDUCTION -> R.string.ch_deduction
    ChargeType.OTHER -> R.string.ch_other
}

fun modeLabel(mode: String): Int = when (mode) {
    "UPI" -> R.string.mode_upi
    "CASH" -> R.string.mode_cash
    "BANK" -> R.string.mode_bank
    "CHEQUE" -> R.string.mode_cheque
    else -> R.string.mode_other
}

/** Initials for the avatar: "Ravi Kumar" -> "RK". */
fun initials(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "?" }

/** Whole rupees typed in a field, to paise. Null when empty. */
fun parseAmount(text: String): Long? = Money.parseRupees(text)

fun amountText(paise: Long): String = if (paise <= 0) "" else (paise / 100).toString()

/** The stored electricity note ("Common area · 42 units") in the app's language. */
fun electricityNote(ctx: android.content.Context, note: String): String =
    note.replace(com.kirayabook.app.data.Repository.COMMON_AREA, ctx.getString(R.string.common_area))
        .replace(Regex("(\\d) units$"), "$1 " + ctx.getString(R.string.units_word))

@Composable
fun electricityNote(note: String): String = electricityNote(androidx.compose.ui.platform.LocalContext.current, note)
