package com.kirayabook.app.ui

import android.content.Context
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.PaymentEntity
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.SettlementPlan
import com.kirayabook.app.data.TenancyView
import com.kirayabook.app.data.chargesPaidBy
import com.kirayabook.app.data.date
import com.kirayabook.app.data.today
import com.kirayabook.app.localized
import com.kirayabook.app.share.Pdf
import com.kirayabook.app.share.Qr
import com.kirayabook.app.share.Share
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.CycleMode
import com.kirayabook.rules.MessageComposer
import com.kirayabook.rules.Money
import com.kirayabook.rules.UpiLinkBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Messages to tenants. Each one opens WhatsApp (or SMS) with the text ready; the owner presses
 * Send. Every send is logged so the row shows "Reminded today".
 */
object Actions {
    private fun amt(paise: Long) = Money.format(paise, symbol = false)

    fun upiNote(t: TenancyView): String {
        val month = t.oldestOpen?.periodStart?.date() ?: today()
        val m = month.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH))
        return UpiLinkBuilder.note("Rent $m Room ${t.room?.name ?: ""}".trim())
    }

    /** Name shown to the tenant next to the UPI ID. Blank when the owner gave none, and then left out. */
    fun payee(s: Settings): String = s.upiPayee.trim().ifBlank { s.ownerName.trim() }

    fun upiLink(t: TenancyView, s: Settings, amount: Long): String? =
        if (s.hasUpi) UpiLinkBuilder.link(s.upiVpa, payee(s), amount, upiNote(t)) else null

    /** English ordinal for the welcome text: 1st, 2nd, 3rd, 11th, 18th, 22nd. */
    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    private fun welcomeDue(ctx: Context, t: TenancyView, hindi: Boolean): String {
        val day = if (t.cycle == CycleMode.FIXED_DATE) t.tenancy.dueDay else t.startDate.dayOfMonth
        val l = ctx.localized(if (hindi) "hi" else "en")
        return l.getString(R.string.welcome_due, if (hindi) day.toString() else ordinal(day))
    }

    fun reminderTemplate(s: Settings, hindi: Boolean): String {
        val custom = if (hindi) s.reminderHi else s.reminderEn
        return when {
            custom.isNotBlank() -> custom
            !s.hasUpi -> if (hindi) MessageComposer.REMINDER_NO_UPI_HI else MessageComposer.REMINDER_NO_UPI_EN
            else -> if (hindi) MessageComposer.REMINDER_HI else MessageComposer.REMINDER_EN
        }
    }

    fun reminderText(t: TenancyView, s: Settings, hindi: Boolean): String {
        val open = t.oldestOpen
        val due = open?.dueDate?.date() ?: today()
        // The amount is everything due, so the period covers every open charge, not just the oldest.
        val openIds = t.alloc.charges.filter { !it.charge.waived && it.open > 0 }.map { it.charge.id }.toSet()
        val openCharges = t.charges.filter { it.id in openIds }
        val period = if (openCharges.isNotEmpty()) {
            fmtPeriod(openCharges.minOf { it.periodStart }.date(), openCharges.maxOf { it.periodEnd }.date(), hindi)
        } else fmtDate(today(), hindi)
        val amount = t.due
        return MessageComposer.fill(
            reminderTemplate(s, hindi),
            mapOf(
                "tenant_name" to t.name,
                "period" to period,
                "amount_due" to amt(amount),
                "due_date" to fmtDate(due, hindi),
                "upi_id" to s.upiVpa,
                "payee_name" to payee(s),
                "upi_link" to (upiLink(t, s, amount) ?: ""),
                "owner_name" to s.ownerName.trim(),
            ),
        ).trim()
    }

    /** Opens WhatsApp for one tenant (S14, AC-23). Returns false when nothing could open. */
    suspend fun remind(ctx: Context, t: TenancyView, s: Settings, hindi: Boolean, toSecond: Boolean = false): Boolean {
        val phone = if (toSecond) t.tenant.phone2 ?: return false else t.tenant.phone
        val qr = upiLink(t, s, t.due)?.let { link ->
            runCatching { withContext(Dispatchers.IO) { qrCard(ctx, t, s, link) } }.getOrNull()
        }
        val text = reminderText(t, s, hindi)
        val ch = (if (qr != null) Share.sendImage(ctx, phone, text, qr) else Share.sendText(ctx, phone, text)) ?: return false
        ctx.container.repo.logMessage(t.id, "REMINDER", ch.name)
        return true
    }

    fun dueRule(ctx: Context, t: TenancyView): String {
        val rule = if (t.cycle == CycleMode.FIXED_DATE) ctx.getString(R.string.due_rule_fixed, t.tenancy.dueDay)
        else ctx.getString(R.string.due_rule_joining, t.startDate.dayOfMonth)
        return if (t.cycleMonths > 1) ctx.getString(cycleLabel(t.cycleMonths)) + " · " + rule else rule
    }

    fun cycleLabel(months: Int): Int = when (months) {
        3 -> R.string.cycle_quarterly
        6 -> R.string.cycle_half_yearly
        12 -> R.string.cycle_yearly
        else -> R.string.cycle_monthly
    }

    suspend fun welcome(ctx: Context, t: TenancyView, s: Settings, hindi: Boolean): Boolean {
        val tpl = if (hindi) MessageComposer.WELCOME_HI else MessageComposer.WELCOME_EN
        val text = MessageComposer.fill(
            tpl,
            mapOf(
                "tenant_name" to t.name,
                "room" to t.placeLabel,
                "rent" to amt(t.currentRent),
                "due_rule" to welcomeDue(ctx, t, hindi),
                "deposit" to if (t.tenancy.depositAgreed > 0) amt(t.tenancy.depositAgreed) else "",
                "upi_id" to if (s.hasUpi) s.upiVpa else "",
                "payee_name" to payee(s),
                "owner_name" to s.ownerName.trim(),
            ),
        )
        val ch = Share.sendText(ctx, t.tenant.phone, text.trim()) ?: return false
        ctx.container.repo.logMessage(t.id, "WELCOME", ch.name)
        return true
    }

    suspend fun receiptFile(ctx: Context, t: TenancyView, p: PaymentEntity, s: Settings): File =
        withContext(Dispatchers.IO) { Pdf.receipt(ctx, t, p, s) }

    fun settlementText(plan: SettlementPlan, s: Settings, hindi: Boolean): String {
        val tpl = when {
            plan.refund > 0 -> if (hindi) MessageComposer.SETTLEMENT_HI else MessageComposer.SETTLEMENT_EN
            plan.owes > 0 -> if (hindi) MessageComposer.SETTLEMENT_OWES_HI else MessageComposer.SETTLEMENT_OWES_EN
            else -> if (hindi) MessageComposer.SETTLEMENT_EVEN_HI else MessageComposer.SETTLEMENT_EVEN_EN
        }
        return MessageComposer.fill(
            tpl,
            mapOf("refund" to amt(plan.refund), "owes" to amt(plan.owes), "owner_name" to s.ownerName.trim()),
        ).trim()
    }

    fun receiptText(t: TenancyView, p: PaymentEntity, s: Settings, hindi: Boolean): String {
        val paid = t.chargesPaidBy(p)
        val period = when {
            p.purpose == "DEPOSIT" -> if (hindi) "सिक्योरिटी डिपॉज़िट" else "security deposit"
            paid.isEmpty() -> if (hindi) "एडवांस किराया" else "advance rent"
            else -> paid.filter { it.type == ChargeType.RENT.name }.ifEmpty { paid }
                .map { fmtPeriod(it.periodStart.date(), it.periodEnd.date(), hindi) }.distinct().joinToString(", ")
        }
        val tpl = if (hindi) MessageComposer.RECEIPT_HI else MessageComposer.RECEIPT_EN
        return MessageComposer.fill(tpl, mapOf("amount" to amt(p.amount), "period" to period, "owner_name" to s.ownerName.trim())).trim()
    }

    /** Shares the receipt PDF; WhatsApp asks the owner to pick the chat. */
    suspend fun sendReceipt(ctx: Context, t: TenancyView, p: PaymentEntity, s: Settings, hindi: Boolean, toWhatsApp: Boolean = true): Boolean {
        val f = runCatching { receiptFile(ctx, t, p, s) }.getOrElse { return false }
        val ch = Share.shareFile(ctx, f, "application/pdf", receiptText(t, p, s, hindi), toWhatsApp, if (toWhatsApp) t.tenant.phone else null) ?: return false
        ctx.container.repo.logMessage(t.id, "RECEIPT", ch.name)
        return true
    }

    private fun qrCard(ctx: Context, t: TenancyView, s: Settings, link: String): File =
        Qr.card(ctx, link, payee(s), if (t.due > 0) Money.format(t.due) else "", t.placeLabel, s.upiVpa)

    suspend fun shareQr(ctx: Context, t: TenancyView, s: Settings, hindi: Boolean): Boolean {
        val link = upiLink(t, s, t.due) ?: return false
        val f = withContext(Dispatchers.IO) { qrCard(ctx, t, s, link) }
        return Share.shareFile(ctx, f, "image/png", reminderText(t, s, hindi), true, t.tenant.phone) != null
    }

    suspend fun shareSettlement(ctx: Context, t: TenancyView, plan: SettlementPlan, s: Settings, hindi: Boolean): Boolean {
        val f = runCatching { withContext(Dispatchers.IO) { Pdf.settlement(ctx, t, plan, s) } }.getOrElse { return false }
        val text = settlementText(plan, s, hindi)
        val ch = Share.shareFile(ctx, f, "application/pdf", text, true, t.tenant.phone) ?: return false
        ctx.container.repo.logMessage(t.id, "SETTLEMENT", ch.name)
        return true
    }

    /** The month's charges and payments for one tenant, labelled in the app's language. */
    fun statement(ctx: Context, t: TenancyView, month: java.time.YearMonth, hindi: Boolean): com.kirayabook.rules.Statement =
        com.kirayabook.rules.Statements.build(
            month,
            t.charges.map { ch ->
                val type = ChargeType.valueOf(ch.type)
                val base = when (ch.note) {
                    com.kirayabook.app.data.Repository.EARLIER_DUES -> ctx.getString(R.string.earlier_dues)
                    com.kirayabook.app.data.Repository.ADVANCE_RETURNED -> ctx.getString(R.string.advance_returned)
                    else -> ctx.getString(chargeLabel(type))
                }
                val extra = if (type == ChargeType.RENT || type == ChargeType.ELECTRICITY) " " + fmtPeriod(ch.periodStart.date(), ch.periodEnd.date(), hindi) else ""
                com.kirayabook.rules.StatementCharge(ch.dueDate.date(), base + extra, ch.amount, ch.waived)
            },
            t.payments.map { p ->
                com.kirayabook.rules.StatementPayment(
                    p.paidOn.date(),
                    ctx.getString(R.string.received) + " · " + ctx.getString(modeLabel(p.mode)) + if (p.receiptNo.isNotBlank()) " · ${p.receiptNo}" else "",
                    p.amount,
                )
            },
        )

    suspend fun shareStatement(ctx: Context, t: TenancyView, month: java.time.YearMonth, s: Settings, hindi: Boolean, toWhatsApp: Boolean): Boolean {
        val st = statement(ctx, t, month, hindi)
        val f = runCatching { withContext(Dispatchers.IO) { Pdf.statement(ctx, t, st, s) } }.getOrElse { return false }
        val text = ctx.getString(R.string.statement_share_text, fmtMonth(month, hindi))
        return Share.shareFile(ctx, f, "application/pdf", text, toWhatsApp, if (toWhatsApp) t.tenant.phone else null) != null
    }
}
