package com.kirayabook.rules

import java.net.URLEncoder

/** UPI deep links and WhatsApp links (spec: Reminders, receipts and UPI). */
object UpiLinkBuilder {
    private val vpaRegex = Regex("^[A-Za-z0-9._-]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}$")

    fun isValidVpa(vpa: String): Boolean = vpaRegex.matches(vpa.trim())

    /** URL-encodes with %20 for spaces (not +), as UPI apps expect. */
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun amountText(paise: Long): String {
        val r = paise / 100
        val p = Math.abs(paise % 100)
        return "$r." + p.toString().padStart(2, '0')
    }

    /** Keeps the note under 50 characters. */
    fun note(text: String): String = if (text.length <= 49) text else text.take(49)

    /**
     * upi://pay?pa={vpa}&pn={payee}&am={amount}&cu=INR&tn={note}. The amount is left out when
     * [amountPaise] is null or zero, so the tenant types it. The payee name is left out when blank,
     * so UPI apps show the name registered with the bank instead of an empty one.
     */
    fun link(vpa: String, payeeName: String, amountPaise: Long?, note: String): String {
        val sb = StringBuilder("upi://pay?pa=").append(enc(vpa.trim()))
        if (payeeName.isNotBlank()) sb.append("&pn=").append(enc(payeeName.trim()))
        if (amountPaise != null && amountPaise > 0) sb.append("&am=").append(amountText(amountPaise))
        sb.append("&cu=INR")
        if (note.isNotBlank()) sb.append("&tn=").append(enc(note(note.trim())))
        return sb.toString()
    }
}

object Phone {
    /** The 10-digit Indian mobile number in [raw], or null. Accepts "+91 98765 43210", "098765...". */
    fun tenDigits(raw: String): String? {
        var d = raw.filter { it.isDigit() }
        if (d.length == 12 && d.startsWith("91")) d = d.drop(2)
        if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
        return if (d.length == 10) d else null
    }

    fun isValid(raw: String) = tenDigits(raw) != null

    fun whatsAppLink(raw: String, text: String): String? {
        val d = tenDigits(raw) ?: return null
        return "https://wa.me/91$d?text=" + UpiLinkBuilder.enc(text)
    }

    /** "98765 43210" for display. */
    fun pretty(raw: String): String = tenDigits(raw)?.let { it.take(5) + " " + it.drop(5) } ?: raw
}

/**
 * Fills {placeholders} in a message template. Unknown placeholders are left as they are.
 *
 * A placeholder whose value is blank never leaves a hole in the message: "({key})" is dropped
 * with the space before it, and any other line that holds a blank placeholder is dropped whole
 * (for example "UPI link: {upi_link}" or the "- {owner_name}" sign-off).
 */
object MessageComposer {
    const val REMINDER_EN = "Hi {tenant_name}, rent for {period} is ₹{amount_due}, due on {due_date}.\n" +
        "Pay by UPI to {upi_id} ({payee_name}).\nUPI link: {upi_link}\n- {owner_name}"
    const val REMINDER_HI = "नमस्ते {tenant_name}, {period} का किराया ₹{amount_due} है, {due_date} तक देना है।\n" +
        "UPI से {upi_id} ({payee_name}) पर भेजें।\nUPI लिंक: {upi_link}\n- {owner_name}"
    const val REMINDER_NO_UPI_EN = "Hi {tenant_name}, rent for {period} is ₹{amount_due}, due on {due_date}.\n- {owner_name}"
    const val REMINDER_NO_UPI_HI = "नमस्ते {tenant_name}, {period} का किराया ₹{amount_due} है, {due_date} तक देना है।\n- {owner_name}"
    const val WELCOME_EN = "Welcome {tenant_name}! Your room is {room}.\nRent ₹{rent}, {due_rule}.\nSecurity deposit: ₹{deposit}\n" +
        "Pay by UPI to {upi_id} ({payee_name}).\n- {owner_name}"
    const val WELCOME_HI = "स्वागत है {tenant_name}! आपका कमरा {room} है।\nकिराया ₹{rent}, {due_rule} देना है।\nसिक्योरिटी डिपॉज़िट: ₹{deposit}\n" +
        "UPI से {upi_id} ({payee_name}) पर भेजें।\n- {owner_name}"
    const val RECEIPT_EN = "Received ₹{amount} for {period}. Receipt attached. Thank you!\n- {owner_name}"
    const val RECEIPT_HI = "{period} के लिए ₹{amount} मिल गए। रसीद साथ में है। धन्यवाद!\n- {owner_name}"
    const val SETTLEMENT_EN = "Your final settlement is attached. Refund: ₹{refund}.\n- {owner_name}"
    const val SETTLEMENT_HI = "आपका अंतिम हिसाब साथ में है। वापसी: ₹{refund}।\n- {owner_name}"
    const val SETTLEMENT_OWES_EN = "Your final settlement is attached. Amount to pay: ₹{owes}.\n- {owner_name}"
    const val SETTLEMENT_OWES_HI = "आपका अंतिम हिसाब साथ में है। देने हैं: ₹{owes}।\n- {owner_name}"
    const val SETTLEMENT_EVEN_EN = "Your final settlement is attached. Nothing is due either way.\n- {owner_name}"
    const val SETTLEMENT_EVEN_HI = "आपका अंतिम हिसाब साथ में है। किसी का कुछ बाकी नहीं।\n- {owner_name}"

    fun fill(template: String, values: Map<String, String>): String {
        val blank = values.filterValues { it.isBlank() }.keys
        val lines = template.split("\n").mapNotNull { raw ->
            var line = raw
            blank.forEach { k -> line = line.replace(" ({$k})", "").replace("({$k})", "") }
            if (blank.any { line.contains("{$it}") }) return@mapNotNull null
            values.forEach { (k, v) -> line = line.replace("{$k}", v) }
            line
        }
        return lines.joinToString("\n")
    }
}
