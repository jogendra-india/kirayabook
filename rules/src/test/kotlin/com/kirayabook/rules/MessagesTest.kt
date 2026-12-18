package com.kirayabook.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bugs found on a real phone: empty fields, doubled words and escaped links in shared texts. */
class MessagesTest {
    private val full = mapOf(
        "tenant_name" to "Test", "period" to "18 Dec – 17 Jan", "amount_due" to "1,500", "due_date" to "18 Dec 2026",
        "upi_id" to "owner@upi", "payee_name" to "Test Owner", "upi_link" to "upi://pay?pa=owner%40upi&am=1500.00&cu=INR",
        "owner_name" to "Test Owner",
    )

    @Test fun linkLeavesOutBlankPayee() {
        val link = UpiLinkBuilder.link("owner@upi", " ", 1_500_00, "Rent Dec Room 101")
        assertEquals("upi://pay?pa=owner%40upi&am=1500.00&cu=INR&tn=Rent%20Dec%20Room%20101", link)
        assertFalse(link.contains("amp;"))
    }

    @Test fun linkIsNotHtmlEscaped() {
        val link = UpiLinkBuilder.link("owner@upi", "A & B", 100_00, "x")
        assertTrue(link.contains("&pn=A%20%26%20B&am="))
        assertFalse(link.contains("&amp;"))
    }

    @Test fun reminderWithEverything() {
        val msg = MessageComposer.fill(MessageComposer.REMINDER_EN, full)
        assertEquals(
            "Hi Test, rent for 18 Dec – 17 Jan is ₹1,500, due on 18 Dec 2026.\n" +
                "Pay by UPI to owner@upi (Test Owner).\nUPI link: upi://pay?pa=owner%40upi&am=1500.00&cu=INR\n- Test Owner",
            msg,
        )
    }

    @Test fun blankPayeeLeavesNoEmptyBrackets() {
        val msg = MessageComposer.fill(MessageComposer.REMINDER_EN, full + mapOf("payee_name" to "", "owner_name" to ""))
        assertTrue(msg.contains("Pay by UPI to owner@upi.\n"))
        assertFalse(msg.contains("()"))
        assertFalse("no dangling sign-off", msg.lines().any { it.trim() == "-" })
        val hi = MessageComposer.fill(MessageComposer.REMINDER_HI, full + mapOf("payee_name" to ""))
        assertTrue(hi.contains("UPI से owner@upi पर भेजें।"))
    }

    @Test fun blankLinkDropsItsLine() {
        val msg = MessageComposer.fill(MessageComposer.REMINDER_EN, full + mapOf("upi_link" to ""))
        assertFalse(msg.contains("UPI link"))
    }

    @Test fun welcomeHasNoDoubledDueAndSkipsZeroDeposit() {
        val values = mapOf(
            "tenant_name" to "Test", "room" to "101 · B", "rent" to "1,500", "due_rule" to "due on the 18th of every month",
            "deposit" to "", "upi_id" to "owner@upi", "payee_name" to "", "owner_name" to "",
        )
        val msg = MessageComposer.fill(MessageComposer.WELCOME_EN, values)
        assertEquals("Welcome Test! Your room is 101 · B.\nRent ₹1,500, due on the 18th of every month.\nPay by UPI to owner@upi.", msg)
        assertFalse(msg.contains("Due", ignoreCase = false))
        val withDeposit = MessageComposer.fill(MessageComposer.WELCOME_EN, values + ("deposit" to "3,000"))
        assertTrue(withDeposit.contains("Security deposit: ₹3,000"))
    }

    @Test fun unknownPlaceholdersStay() {
        assertEquals("Hi {who}", MessageComposer.fill("Hi {who}", mapOf("x" to "")))
    }
}
