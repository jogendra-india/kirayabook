package com.kirayabook.app.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.kirayabook.app.R
import com.kirayabook.rules.Phone
import java.io.File
import java.io.FileOutputStream

/**
 * WhatsApp, SMS and file sharing (spec: WhatsApp and SMS sharing). The owner always presses
 * Send in WhatsApp; the app never sends anything by itself.
 */
object Share {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    fun installed(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun hasWhatsApp(ctx: Context) = installed(ctx, WHATSAPP) || installed(ctx, WHATSAPP_BUSINESS)

    /** Which channel a send went through, for the message log. */
    enum class Channel { WHATSAPP, SMS, SHARE }

    /** WhatsApp's own id for an Indian number, so a share lands in that person's chat. */
    private fun jid(ten: String) = "91$ten@s.whatsapp.net"

    private fun whatsAppPackage(ctx: Context): String? = listOf(WHATSAPP, WHATSAPP_BUSINESS).firstOrNull { installed(ctx, it) }

    /**
     * Opens a chat with [phone] and [text] ready. WhatsApp first, as a plain share into that chat,
     * so the text arrives exactly as written (a wa.me link is only the fallback). SMS when WhatsApp
     * is missing. Returns the channel used, or null when nothing could open.
     *
     * Text only: a picture (the UPI QR) goes through [sendImage], whose fallbacks keep the picture.
     */
    fun sendText(ctx: Context, phone: String, text: String): Channel? {
        val ten = Phone.tenDigits(phone)
        val pkg = whatsAppPackage(ctx)
        if (ten != null && pkg != null) {
            val send = Intent(Intent.ACTION_SEND).setPackage(pkg).setType("text/plain")
                .putExtra("jid", jid(ten)).putExtra(Intent.EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(ctx, send)) return Channel.WHATSAPP
            val link = Phone.whatsAppLink(ten, text)!!
            if (tryStart(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return Channel.WHATSAPP
        }
        if (ten != null) {
            val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+91$ten"))
                .putExtra("sms_body", text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(ctx, sms)) return Channel.SMS
        }
        return if (shareText(ctx, text)) Channel.SHARE else null
    }

    /**
     * Sends the PNG [image] with [text] as its caption: straight into [phone]'s WhatsApp chat
     * when the number is known, else WhatsApp's own chat picker, else the share sheet. Every
     * step carries the picture; none falls back to a text-only share, a wa.me link or SMS,
     * which cannot carry it.
     */
    fun sendImage(ctx: Context, phone: String, text: String, image: File): Channel? =
        shareFile(ctx, image, "image/png", text, toWhatsApp = true, phone = phone)

    fun sendSms(ctx: Context, phone: String, text: String): Boolean {
        val ten = Phone.tenDigits(phone) ?: return false
        val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+91$ten")).putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return tryStart(ctx, sms)
    }

    fun shareText(ctx: Context, text: String): Boolean {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        return tryStart(ctx, Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun uriFor(ctx: Context, file: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)

    /**
     * Shares a file (PDF or QR image) with [text]. With [toWhatsApp] and WhatsApp installed the
     * WhatsApp chat picker opens directly; otherwise the Android share sheet.
     */
    fun shareFile(ctx: Context, file: File, mime: String, text: String, toWhatsApp: Boolean, phone: String? = null): Channel? {
        val uri = uriFor(ctx, file)
        val base = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        base.clipData = ClipData.newRawUri(file.name, uri)
        if (toWhatsApp) {
            whatsAppPackage(ctx)?.let { pkg ->
                val ten = phone?.let { Phone.tenDigits(it) }
                if (ten != null && tryStart(ctx, Intent(base).setPackage(pkg).putExtra("jid", jid(ten)))) return Channel.WHATSAPP
                if (tryStart(ctx, Intent(base).setPackage(pkg))) return Channel.WHATSAPP
            }
        }
        val chooser = Intent.createChooser(base, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return if (tryStart(ctx, chooser)) Channel.SHARE else null
    }

    fun dial(ctx: Context, phone: String) {
        val ten = Phone.tenDigits(phone) ?: phone.filter { it.isDigit() || it == '+' }
        tryStart(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$ten")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openUrl(ctx: Context, url: String) {
        tryStart(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun tryStart(ctx: Context, i: Intent): Boolean = try {
        ctx.startActivity(i)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    fun shareDir(ctx: Context): File = File(ctx.cacheDir, "share").apply { mkdirs() }
}

/** UPI QR (spec: UPI QR and link): ZXing, error correction M. */
object Qr {
    fun matrix(text: String, size: Int): Bitmap {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (m[x, y]) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    /**
     * A card image with the 600×600 QR, the owner's name, amount, room and "Scan with any UPI
     * app", saved for sharing.
     */
    fun card(ctx: Context, link: String, payee: String, amount: String, room: String, vpa: String): File {
        val w = 720
        val h = 1000
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val teal = Color.parseColor("#0F766E")
        val bar = Paint().apply { color = teal }
        c.drawRect(0f, 0f, w.toFloat(), 120f, bar)
        val regular = ResourcesCompat.getFont(ctx, R.font.mukta_regular) ?: Typeface.DEFAULT
        val bold = ResourcesCompat.getFont(ctx, R.font.mukta_bold) ?: Typeface.DEFAULT_BOLD
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        p.color = Color.WHITE; p.typeface = bold; p.textSize = 44f
        c.drawText(payee.ifBlank { vpa }, w / 2f, 78f, p)
        val qr = matrix(link, 600)
        c.drawBitmap(qr, (w - 600) / 2f, 150f, null)
        p.color = Color.parseColor("#111827"); p.typeface = bold; p.textSize = 52f
        if (amount.isNotBlank()) c.drawText(amount, w / 2f, 820f, p)
        p.typeface = regular; p.textSize = 32f; p.color = Color.parseColor("#4B5563")
        if (room.isNotBlank()) c.drawText(room, w / 2f, 870f, p)
        c.drawText(vpa, w / 2f, 915f, p)
        p.color = teal; p.typeface = bold; p.textSize = 32f
        c.drawText(ctx.getString(R.string.qr_scan_line), w / 2f, 968f, p)
        val f = File(Share.shareDir(ctx), "upi_qr.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }
}
