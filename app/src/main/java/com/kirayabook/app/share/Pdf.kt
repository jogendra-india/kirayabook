package com.kirayabook.app.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import com.kirayabook.app.R
import com.kirayabook.app.data.PaymentEntity
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.SettlementPlan
import com.kirayabook.app.data.TenancyView
import com.kirayabook.app.data.chargesPaidBy
import com.kirayabook.app.data.date
import com.kirayabook.app.ui.chargeLabel
import com.kirayabook.app.ui.fmtDate
import com.kirayabook.app.ui.fmtMonth
import com.kirayabook.app.ui.fmtPeriod
import com.kirayabook.app.ui.modeLabel
import com.kirayabook.rules.AmountInWords
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.Money
import com.kirayabook.rules.Statement
import java.io.File
import java.io.FileOutputStream
import java.time.YearMonth

/**
 * Receipts (A5), settlement statements and the year summary (A4), drawn with PdfDocument and
 * the bundled Mukta font so Hindi renders (spec: PDF documents). [ctx] must be localized.
 */
object Pdf {
    private class Writer(ctx: Context, val width: Int, val height: Int) {
        val doc = PdfDocument()
        private val regular: Typeface = ResourcesCompat.getFont(ctx, R.font.mukta_regular) ?: Typeface.DEFAULT
        private val bold: Typeface = ResourcesCompat.getFont(ctx, R.font.mukta_bold) ?: Typeface.DEFAULT_BOLD
        private var page: PdfDocument.Page? = null
        lateinit var c: Canvas
        var y = 0f
        val margin = 36f
        private var pageNo = 0

        init { newPage() }

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNo).create())
            c = page!!.canvas
            y = margin
        }

        private fun paint(size: Float, isBold: Boolean, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; typeface = if (isBold) bold else regular; this.color = color
        }

        private fun ensure(space: Float) { if (y + space > height - margin) newPage() }

        fun header(title: String, sub: String?, logo: Bitmap? = null) {
            val bar = Paint().apply { color = TEAL }
            c.drawRect(0f, 0f, width.toFloat(), 64f, bar)
            val x = logo?.let { logo(it) } ?: margin
            c.drawText(title, x, 42f, paint(22f, true, Color.WHITE))
            if (sub != null) {
                val p = paint(11f, false, Color.WHITE)
                c.drawText(sub, width - margin - p.measureText(sub), 40f, p)
            }
            y = 96f
        }

        /** Text wrapped to the page width. */
        fun text(s: String, size: Float = 11f, isBold: Boolean = false, color: Int = INK, gap: Float = 6f) {
            val p = paint(size, isBold, color)
            val maxW = width - 2 * margin
            s.split("\n").forEach { para ->
                var line = ""
                para.split(" ").forEach { word ->
                    val t = if (line.isEmpty()) word else "$line $word"
                    if (p.measureText(t) > maxW && line.isNotEmpty()) {
                        ensure(size + gap); y += size; c.drawText(line, margin, y, p); y += gap; line = word
                    } else line = t
                }
                ensure(size + gap); y += size; c.drawText(line, margin, y, p); y += gap
            }
        }

        /** "Label ........ value" on one line, or label above value when both don't fit. */
        fun row(label: String, value: String, isBold: Boolean = false, size: Float = 11f, color: Int = INK) {
            val lp = paint(size, isBold, if (isBold) INK else GREY)
            val vp = paint(size, isBold, color)
            val maxW = width - 2 * margin
            if (lp.measureText(label) + vp.measureText(value) + 16f > maxW) {
                text(label, size = size, isBold = isBold, color = if (isBold) INK else GREY, gap = 2f)
                text(value, size = size, isBold = isBold, color = color, gap = 8f)
                return
            }
            ensure(size + 8f)
            y += size
            c.drawText(label, margin, y, lp)
            c.drawText(value, width - margin - vp.measureText(value), y, vp)
            y += 8f
        }

        fun line() {
            ensure(12f)
            y += 4f
            c.drawLine(margin, y, width - margin, y, Paint().apply { color = LINE; strokeWidth = 1f })
            y += 8f
        }

        fun space(h: Float) { y += h }

        /** A picture (signature) at the right edge, [boxH] tall, keeping its shape. */
        fun imageRight(b: Bitmap, boxW: Float, boxH: Float) {
            ensure(boxH + 6f)
            val scale = minOf(boxW / b.width, boxH / b.height)
            val w = b.width * scale
            val h = b.height * scale
            val left = width - margin - w
            c.drawBitmap(b, null, RectF(left, y, left + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
            y += h + 4f
        }

        /** Right-aligned small text, used under the signature. */
        fun textRight(s: String, size: Float = 10f, color: Int = GREY) {
            val p = paint(size, false, color)
            ensure(size + 6f)
            y += size
            c.drawText(s, width - margin - p.measureText(s), y, p)
            y += 6f
        }

        /** A logo in the header bar, at its left, before the title. Returns the x where the title starts. */
        fun logo(b: Bitmap): Float {
            val h = 44f
            val w = b.width * (h / b.height)
            c.drawBitmap(b, null, RectF(margin, 10f, margin + w, 10f + h), Paint(Paint.FILTER_BITMAP_FLAG))
            return margin + w + 10f
        }

        /** Four columns: date, what, charged, paid (monthly statement). */
        fun cols(a: String, b: String, cc: String, d: String, isBold: Boolean = false) {
            val p = paint(10f, isBold, INK)
            val gp = paint(10f, isBold, if (isBold) INK else GREY)
            ensure(18f)
            y += 11f
            val right = width - margin
            c.drawText(a, margin, y, gp)
            // Clip long labels so they never run into the money columns.
            var label = b
            val maxW = right - 150f - (margin + 70f)
            while (label.length > 3 && p.measureText(label) > maxW) label = label.dropLast(2) + "…"
            c.drawText(label, margin + 70f, y, p)
            c.drawText(cc, right - 80f - p.measureText(cc), y, p)
            c.drawText(d, right - p.measureText(d), y, p)
            y += 7f
        }

        fun bar(label: String, value: String, fraction: Float) {
            ensure(24f)
            val lp = paint(10f, false, GREY)
            y += 14f
            c.drawText(label, margin, y, lp)
            val x0 = margin + 70f
            val maxW = width - 2 * margin - 170f
            c.drawRect(x0, y - 10f, x0 + maxW * fraction.coerceIn(0f, 1f), y + 2f, Paint().apply { color = TEAL })
            val vp = paint(10f, true, INK)
            c.drawText(value, width - margin - vp.measureText(value), y, vp)
            y += 8f
        }

        fun save(file: File): File {
            page?.let { doc.finishPage(it) }
            page = null
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            return file
        }
    }

    private val TEAL = Color.parseColor("#0F766E")
    private val INK = Color.parseColor("#111827")
    private val GREY = Color.parseColor("#4B5563")
    private val GREEN = Color.parseColor("#16A34A")
    private val RED = Color.parseColor("#DC2626")
    private val LINE = Color.parseColor("#E2E1DA")

    private fun logoOf(ctx: Context, s: Settings): Bitmap? = if (s.logoFile.isBlank()) null else Photos.load(ctx, s.logoFile, 300)

    /** Owner name, PAN, address and the signature picture when set (spec: Receipts). */
    private fun ownerBlock(ctx: Context, w: Writer, s: Settings, withPan: Boolean = true) {
        if (s.ownerName.isNotBlank()) w.row(ctx.getString(R.string.pdf_owner), s.ownerName.trim(), isBold = true)
        if (withPan && s.pan.isNotBlank()) w.row(ctx.getString(R.string.pdf_pan), s.pan)
        if (s.ownerAddress.isNotBlank()) w.text(s.ownerAddress, size = 10f, color = GREY)
        val sig = if (s.signatureFile.isBlank()) null else Photos.load(ctx, s.signatureFile, 600)
        if (sig != null) {
            w.space(6f)
            w.imageRight(sig, 140f, 50f)
            w.textRight(ctx.getString(R.string.pdf_signature))
        }
    }

    private fun safe(s: String) = s.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').ifBlank { "tenant" }

    fun receiptFile(ctx: Context, p: PaymentEntity, name: String): File {
        val year = p.paidOn.take(4)
        return File(File(ctx.filesDir, "receipts/$year"), "Receipt_${p.receiptNo.ifBlank { p.id.take(8) }}_${safe(name)}.pdf")
    }

    /** Receipt for one payment (spec: Receipts; AC-25). */
    fun receipt(ctx: Context, t: TenancyView, p: PaymentEntity, s: Settings): File {
        val hi = s.isHindi
        val w = Writer(ctx, 420, 595)
        w.header(ctx.getString(R.string.pdf_receipt_title), p.receiptNo, logoOf(ctx, s))
        w.row(ctx.getString(R.string.pdf_receipt_no), p.receiptNo, isBold = true)
        w.row(ctx.getString(R.string.pdf_date), fmtDate(p.paidOn.date(), hi))
        w.row(ctx.getString(R.string.pdf_received_from), t.name, isBold = true)
        w.line()
        w.row(ctx.getString(R.string.pdf_amount), Money.format(p.amount), isBold = true, size = 16f, color = GREEN)
        w.text(AmountInWords.receiptLine(p.amount, hi), size = 10f, color = GREY)
        w.space(4f)
        val forWhat = if (p.purpose == "DEPOSIT") ctx.getString(R.string.pdf_for_deposit) else {
            val paid = t.chargesPaidBy(p)
            if (paid.isEmpty()) ctx.getString(R.string.pdf_for_advance)
            else paid.joinToString(", ") { c ->
                ctx.getString(chargeLabel(ChargeType.valueOf(c.type))) + " " + fmtPeriod(c.periodStart.date(), c.periodEnd.date(), hi)
            }
        }
        w.text(ctx.getString(R.string.pdf_towards) + ": " + forWhat, size = 11f)
        w.row(ctx.getString(R.string.pdf_mode), ctx.getString(modeLabel(p.mode)) + if (p.reference.isNotBlank()) " · ${p.reference}" else "")
        w.row(ctx.getString(R.string.pdf_room), t.placeLabel + " · " + t.property.name)
        val addr = listOf(t.property.address, t.property.city).filter { it.isNotBlank() }.joinToString(", ")
        if (addr.isNotBlank()) w.text(addr, size = 10f, color = GREY)
        w.line()
        ownerBlock(ctx, w, s)
        w.space(10f)
        w.text(ctx.getString(R.string.pdf_computer_generated), size = 9f, color = GREY)
        return w.save(receiptFile(ctx, p, t.name))
    }

    /** Settlement statement for S13. */
    fun settlement(ctx: Context, t: TenancyView, plan: SettlementPlan, s: Settings): File {
        val hi = s.isHindi
        val w = Writer(ctx, 595, 842)
        w.header(ctx.getString(R.string.pdf_settlement_title), fmtDate(plan.leaving, hi), logoOf(ctx, s))
        w.row(ctx.getString(R.string.pdf_tenant), t.name, isBold = true)
        w.row(ctx.getString(R.string.pdf_room), t.placeLabel + " · " + t.property.name)
        w.row(ctx.getString(R.string.pdf_moved_in), fmtDate(t.startDate, hi))
        w.row(ctx.getString(R.string.pdf_leaving), fmtDate(plan.leaving, hi))
        w.line()
        w.row(ctx.getString(R.string.pdf_final_rent) + " (" + fmtPeriod(plan.lastPeriod.start, plan.lastPeriod.end, hi) + ")", Money.format(plan.finalRent))
        if (plan.shortfall > 0) w.row(ctx.getString(R.string.pdf_shortfall), Money.format(plan.shortfall))
        w.row(ctx.getString(R.string.pdf_dues), if (plan.dues >= 0) Money.format(plan.dues) else ctx.getString(R.string.advance_amount, Money.format(-plan.dues)), isBold = true)
        w.row(ctx.getString(R.string.pdf_deposit_held), Money.format(plan.depositHeld))
        if (plan.depositToDues > 0) w.row(ctx.getString(R.string.pdf_deposit_to_dues), "− " + Money.format(plan.depositToDues))
        plan.deductions.forEach { d -> w.row(ctx.getString(R.string.pdf_deduction) + ": " + d.reason, "− " + Money.format(d.amount)) }
        w.line()
        if (plan.owes > 0) {
            w.row(ctx.getString(R.string.pdf_tenant_owes), Money.format(plan.owes), isBold = true, size = 16f, color = RED)
        } else {
            w.row(ctx.getString(R.string.pdf_refund), Money.format(plan.refund), isBold = true, size = 16f, color = GREEN)
        }
        w.space(12f)
        ownerBlock(ctx, w, s, withPan = false)
        w.space(10f)
        w.text(ctx.getString(R.string.pdf_computer_generated), size = 9f, color = GREY)
        val f = File(File(ctx.filesDir, "receipts/${plan.leaving.year}"), "Settlement_${safe(t.name)}_${plan.leaving}.pdf")
        return w.save(f)
    }

    /** Year in review: rent received per month of the financial year (S15). */
    fun yearSummary(
        ctx: Context, fyLabel: String, months: List<Pair<YearMonth, Long>>, total: Long, propertyName: String, s: Settings,
        spent: List<Pair<YearMonth, Long>> = emptyList(),
    ): File {
        val hi = s.isHindi
        val w = Writer(ctx, 595, 842)
        w.header(ctx.getString(R.string.pdf_year_title), fyLabel, logoOf(ctx, s))
        w.row(ctx.getString(R.string.pdf_property), propertyName)
        if (s.ownerName.isNotBlank()) w.row(ctx.getString(R.string.pdf_owner), s.ownerName.trim())
        if (s.pan.isNotBlank()) w.row(ctx.getString(R.string.pdf_pan), s.pan)
        w.line()
        val max = months.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1L
        months.forEach { (m, v) -> w.bar(fmtMonth(m, hi), Money.format(v), v.toFloat() / max) }
        w.line()
        w.row(ctx.getString(R.string.pdf_year_total), Money.format(total), isBold = true, size = 16f, color = GREEN)
        val spentTotal = spent.sumOf { it.second }
        if (spentTotal > 0) {
            w.space(6f)
            w.text(ctx.getString(R.string.expenses), size = 13f, isBold = true)
            spent.filter { it.second > 0 }.forEach { (m, v) -> w.row(fmtMonth(m, hi), Money.format(v)) }
            w.row(ctx.getString(R.string.total_spent), Money.format(spentTotal), isBold = true)
            w.line()
            w.row(ctx.getString(R.string.profit), Money.format(total - spentTotal), isBold = true, size = 16f, color = if (total >= spentTotal) GREEN else RED)
        }
        w.text(ctx.getString(R.string.pdf_year_note), size = 9f, color = GREY)
        w.space(10f)
        w.text(ctx.getString(R.string.pdf_computer_generated), size = 9f, color = GREY)
        return w.save(File(File(ctx.cacheDir, "share"), "Rent_income_${fyLabel}.pdf"))
    }

    /** Monthly statement per tenant (version 1.1): opening balance, the month's lines, closing balance. */
    fun statement(ctx: Context, t: TenancyView, st: Statement, s: Settings): File {
        val hi = s.isHindi
        val w = Writer(ctx, 595, 842)
        w.header(ctx.getString(R.string.pdf_statement_title), fmtMonth(st.month, hi), logoOf(ctx, s))
        w.row(ctx.getString(R.string.pdf_tenant), t.name, isBold = true)
        w.row(ctx.getString(R.string.pdf_room), t.placeLabel + " · " + t.property.name)
        w.line()
        w.row(ctx.getString(R.string.pdf_opening), balanceText(ctx, st.opening))
        w.space(4f)
        w.cols(ctx.getString(R.string.pdf_date), ctx.getString(R.string.pdf_details), ctx.getString(R.string.pdf_charged), ctx.getString(R.string.pdf_paid), isBold = true)
        if (st.lines.isEmpty()) w.text(ctx.getString(R.string.pdf_nothing_this_month), size = 10f, color = GREY)
        st.lines.forEach { l ->
            w.cols(fmtShortDate(l.date, hi), l.label, if (l.charge > 0) Money.format(l.charge) else "", if (l.paid > 0) Money.format(l.paid) else "")
        }
        w.line()
        w.row(ctx.getString(R.string.pdf_charged_month), Money.format(st.charged))
        w.row(ctx.getString(R.string.pdf_paid_month), Money.format(st.paid))
        w.row(ctx.getString(R.string.pdf_closing), balanceText(ctx, st.closing), isBold = true, size = 15f, color = if (st.closing > 0) RED else GREEN)
        w.space(12f)
        ownerBlock(ctx, w, s, withPan = false)
        w.space(10f)
        w.text(ctx.getString(R.string.pdf_computer_generated), size = 9f, color = GREY)
        return w.save(File(File(ctx.cacheDir, "share"), "Statement_${safe(t.name)}_${st.month}.pdf"))
    }

    private fun balanceText(ctx: Context, v: Long): String = when {
        v > 0 -> ctx.getString(R.string.amount_due, Money.format(v))
        v < 0 -> ctx.getString(R.string.advance_amount, Money.format(-v))
        else -> ctx.getString(R.string.all_clear)
    }

    private fun fmtShortDate(d: java.time.LocalDate, hi: Boolean) = com.kirayabook.app.ui.fmtShort(d, hi)
}
