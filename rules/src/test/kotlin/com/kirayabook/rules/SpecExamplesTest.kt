package com.kirayabook.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

private fun d(s: String) = LocalDate.parse(s)
private fun r(x: Long) = Money.rupees(x)

/** Worked examples and acceptance criteria from the KirayaBook spec, one test each. */
class SpecExamplesTest {

    // ---------- Setup (AC-1, AC-2) ----------

    @Test fun ac1_pgCreatesRoomsAndBeds() {
        val rooms = RoomPlanner.plan(PropertyType.PG, 5, 2, r(6000), Numbering.HUNDREDS)
        assertEquals(listOf("101", "102", "103", "104", "105"), rooms.map { it.name })
        rooms.forEach {
            assertEquals(listOf("A", "B"), it.beds)
            assertEquals(r(6000), it.rent)
        }
    }

    @Test fun ac2_rentalRoomsHaveOneBed() {
        val rooms = RoomPlanner.plan(PropertyType.RENTAL, 4, 3, r(9000), Numbering.PLAIN)
        assertEquals(4, rooms.size)
        assertEquals(listOf("1", "2", "3", "4"), rooms.map { it.name })
        rooms.forEach { assertEquals(1, it.beds.size) }
    }

    @Test fun roomLetters() {
        assertEquals(listOf("A", "B", "Z", "AA", "AB"), listOf(0, 1, 25, 26, 27).map { RoomPlanner.letters(it) })
    }

    @Test fun ac3_upiIdNeedsAt() {
        assertFalse(UpiLinkBuilder.isValidVpa("ravi.okaxis"))
        assertTrue(UpiLinkBuilder.isValidVpa("ravi@okaxis"))
        assertTrue(UpiLinkBuilder.isValidVpa("name.surname-1@okhdfcbank"))
        assertFalse(UpiLinkBuilder.isValidVpa("@okaxis"))
    }

    // ---------- Rent charges (AC-4 to AC-10) ----------

    private fun terms(
        moveIn: String,
        mode: CycleMode = CycleMode.FIXED_DATE,
        dueDay: Int = 5,
        rent: Long = r(9000),
        rates: List<RateChange>? = null,
        chargeFrom: LocalDate? = null,
    ) = TenancyTerms(
        id = "t1", moveIn = d(moveIn), mode = mode, dueDay = dueDay,
        chargeFrom = chargeFrom, rates = rates ?: listOf(RateChange(rent, d(moveIn))),
    )

    @Test fun ac4_fixedDateFirstMonthProRataThenFullMonth() {
        val t = terms("2027-01-20")
        val jan = ChargeGenerator.generate(t, d("2027-01-20"), emptySet())
        assertEquals(1, jan.size)
        assertEquals(r(3484), jan[0].amount)
        assertEquals(d("2027-01-20"), jan[0].periodStart)
        assertEquals(d("2027-01-31"), jan[0].periodEnd)
        assertEquals(d("2027-01-20"), jan[0].due)

        val keys = jan.map { it.sourceKey }.toSet()
        assertTrue(ChargeGenerator.generate(t, d("2027-01-31"), keys).isEmpty())
        val feb = ChargeGenerator.generate(t, d("2027-02-01"), keys)
        assertEquals(1, feb.size)
        assertEquals(r(9000), feb[0].amount)
        assertEquals(d("2027-02-05"), feb[0].due)
    }

    @Test fun proRataExampleFromRules() {
        // ₹9,000, move-in 20 Jan: 12 ÷ 31 × 9,000 = ₹3,483.87, shown as ₹3,484.
        assertEquals(r(3484), ProRata.firstMonthFixed(r(9000), d("2027-01-20")))
    }

    @Test fun firstMonthFullSwitch() {
        val t = terms("2027-01-20").copy(firstMonthFull = true)
        assertEquals(r(9000), ChargeGenerator.generate(t, d("2027-01-20"), emptySet()).single().amount)
    }

    @Test fun ac5_dueDay31InFebruary() {
        val t = terms("2027-01-01", dueDay = 31)
        val all = ChargeGenerator.generate(t, d("2027-02-01"), emptySet())
        assertEquals(d("2027-01-31"), all[0].due)
        assertEquals(d("2027-02-28"), all[1].due)
    }

    @Test fun ac6_joiningDateMonthEnd() {
        val t = terms("2027-01-31", mode = CycleMode.JOINING_DATE)
        val all = ChargeGenerator.generate(t, d("2027-03-31"), emptySet())
        assertEquals(listOf(d("2027-01-31"), d("2027-02-28"), d("2027-03-31")), all.map { it.periodStart })
        assertEquals(listOf(d("2027-01-31"), d("2027-02-28"), d("2027-03-31")), all.map { it.due })
        // Joining date first month is always a full period.
        all.forEach { assertEquals(r(9000), it.amount) }
        assertEquals(d("2027-02-27"), all[0].periodEnd)
    }

    @Test fun joiningDatePeriods20th() {
        val ps = PeriodCalculator.periodsUpTo(d("2027-01-20"), CycleMode.JOINING_DATE, 5, d("2027-03-01"))
        assertEquals(listOf(d("2027-01-20") to d("2027-02-19"), d("2027-02-20") to d("2027-03-19")), ps.map { it.start to it.end })
    }

    @Test fun ac7_generationIsIdempotent() {
        val t = terms("2027-01-01")
        val keys = HashSet<String>()
        var created = 0
        repeat(3) {
            val n = ChargeGenerator.generate(t, d("2027-01-15"), keys)
            created += n.size
            keys += n.map { it.sourceKey }
        }
        assertEquals(1, created)
    }

    @Test fun ac8_missedMonthsAreCreated() {
        val t = terms("2027-02-01")
        val keys = ChargeGenerator.generate(t, d("2027-02-28"), emptySet()).map { it.sourceKey }.toSet()
        val later = ChargeGenerator.generate(t, d("2027-05-15"), keys)
        assertEquals(listOf(3, 4, 5), later.map { it.periodStart.monthValue })
    }

    @Test fun ac9_rentChangeKeepsOlderMonths() {
        val t = terms("2027-03-01", rates = listOf(RateChange(r(9000), d("2027-03-01")), RateChange(r(10000), d("2027-04-01"))))
        val all = ChargeGenerator.generate(t, d("2027-04-01"), emptySet())
        assertEquals(listOf(r(9000), r(10000)), all.map { it.amount })
    }

    @Test fun ac10_allPaidTillNowSkipsEarlierPeriods() {
        val today = d("2027-03-10")
        val moveIn = d("2026-11-15")
        val current = PeriodCalculator.periodContaining(moveIn, CycleMode.FIXED_DATE, 5, today)
        val t = terms("2026-11-15", chargeFrom = current.start)
        val all = ChargeGenerator.generate(t, today, emptySet())
        assertEquals(1, all.size)
        assertEquals(d("2027-03-01"), all[0].periodStart)
    }

    @Test fun recurringExtrasFollowRentPeriods() {
        val t = terms("2027-01-01").copy(recurring = listOf(Recurring("food", ChargeType.FOOD, r(3000), "Food", d("2027-02-10"), null)))
        val all = ChargeGenerator.generate(t, d("2027-03-01"), emptySet())
        assertEquals(listOf(ChargeType.RENT, ChargeType.RENT, ChargeType.FOOD, ChargeType.RENT, ChargeType.FOOD), all.map { it.type })
    }

    @Test fun fixedElectricityAddedWithRent() {
        val t = terms("2027-01-01").copy(fixedElectricity = r(500))
        val all = ChargeGenerator.generate(t, d("2027-01-01"), emptySet())
        assertEquals(listOf(ChargeType.RENT, ChargeType.ELECTRICITY), all.map { it.type })
    }

    @Test fun generationStopsAtEndDate() {
        val t = terms("2027-01-01").copy(endDate = d("2027-02-10"))
        assertEquals(2, ChargeGenerator.generate(t, d("2027-06-01"), emptySet()).size)
    }

    // ---------- Late fee (AC-11 to AC-13) ----------

    private val perDay = LateFeeRule(LateFeeType.PER_DAY, r(50), r(500), 5)

    @Test fun ac11_perDayLateFeeFreezesWhenPaid() {
        assertEquals(r(150), LateFee.amount(perDay, d("2027-01-05"), d("2027-01-13"), d("2027-01-13")))
        assertEquals(r(150), LateFee.amount(perDay, d("2027-01-05"), d("2027-01-13"), d("2027-02-20")))
    }

    @Test fun ac12_perDayLateFeeCapped() {
        assertEquals(r(500), LateFee.amount(perDay, d("2027-01-05"), null, d("2027-01-30")))
    }

    @Test fun lateFeeNotBeforeGraceEnds() {
        assertEquals(0L, LateFee.amount(perDay, d("2027-01-05"), null, d("2027-01-10")))
        assertEquals(r(50), LateFee.amount(perDay, d("2027-01-05"), null, d("2027-01-11")))
        val flat = LateFeeRule(LateFeeType.FLAT, r(200), 0, 3)
        assertEquals(0L, LateFee.amount(flat, d("2027-01-05"), d("2027-01-08"), d("2027-01-20")))
        assertEquals(r(200), LateFee.amount(flat, d("2027-01-05"), null, d("2027-01-09")))
    }

    @Test fun ac11_lateFeeFromAllocation() {
        // Rent due 5 Jan, paid in full by one payment on 13 Jan: fully paid date comes from the allocator.
        val res = Allocator.allocate(
            listOf(ChargeIn("rent", ChargeType.RENT, r(9000), d("2027-01-05"), 1)),
            listOf(PaymentIn("p1", r(4000), d("2027-01-08"), 1), PaymentIn("p2", r(5000), d("2027-01-13"), 2)),
        )
        val paidOn = res.state("rent")!!.fullyPaidOn
        assertEquals(d("2027-01-13"), paidOn)
        assertEquals(r(150), LateFee.amount(perDay, d("2027-01-05"), paidOn, d("2027-03-01")))
    }

    @Test fun ac13_waivedFeeLeavesBalance() {
        val charges = listOf(
            ChargeIn("rent", ChargeType.RENT, r(9000), d("2027-01-05"), 1),
            ChargeIn("late", ChargeType.LATE_FEE, r(150), d("2027-01-11"), 2, waived = true),
        )
        val res = Allocator.allocate(charges, emptyList())
        assertEquals(r(9000), res.balance)
        assertTrue(res.charges.any { it.charge.id == "late" && it.charge.waived })
    }

    // ---------- Payments (AC-14, AC-15) ----------

    @Test fun ac14_fifoAllocation() {
        val charges = listOf(
            ChargeIn("feb", ChargeType.RENT, r(9000), d("2027-02-05"), 2),
            ChargeIn("jan", ChargeType.RENT, r(9000), d("2027-01-05"), 1),
        )
        val res = Allocator.allocate(charges, listOf(PaymentIn("p", r(12000), d("2027-02-06"), 1)))
        assertEquals(0L, res.state("jan")!!.open)
        // ₹3,000 goes to February, so ₹6,000 of February is still due. (The spec's AC-14 says
        // "₹3,000 due on February", which reads the ₹3,000 paid as the amount due; see README.)
        assertEquals(r(3000), res.state("feb")!!.paid)
        assertEquals(r(6000), res.state("feb")!!.open)
        assertEquals(r(6000), res.balance)
    }

    @Test fun ac15_extraMoneyIsAdvance() {
        val jan = ChargeIn("jan", ChargeType.RENT, r(9000), d("2027-01-05"), 1)
        val pay = PaymentIn("p", r(10000), d("2027-01-05"), 1)
        val res1 = Allocator.allocate(listOf(jan), listOf(pay))
        assertEquals(r(1000), res1.advance)
        val feb = ChargeIn("feb", ChargeType.RENT, r(9000), d("2027-02-05"), 2)
        val res2 = Allocator.allocate(listOf(jan, feb), listOf(pay))
        assertEquals(r(8000), res2.state("feb")!!.open)
        assertEquals(r(8000), res2.due)
    }

    @Test fun rentBeforeOtherChargesOnSameDay() {
        val charges = listOf(
            ChargeIn("food", ChargeType.FOOD, r(3000), d("2027-01-05"), 1),
            ChargeIn("rent", ChargeType.RENT, r(9000), d("2027-01-05"), 2),
        )
        val res = Allocator.allocate(charges, listOf(PaymentIn("p", r(9000), d("2027-01-05"), 1)))
        assertEquals(0L, res.state("rent")!!.open)
        assertEquals(r(3000), res.state("food")!!.open)
    }

    @Test fun statusesAndRowOrder() {
        val today = d("2027-01-10")
        val overdue = Allocator.allocate(listOf(ChargeIn("a", ChargeType.RENT, r(100), d("2027-01-05"), 1)), emptyList())
        val soon = Allocator.allocate(listOf(ChargeIn("a", ChargeType.RENT, r(100), d("2027-01-12"), 1)), emptyList())
        val paid = Allocator.allocate(listOf(ChargeIn("a", ChargeType.RENT, r(100), d("2027-01-05"), 1)), listOf(PaymentIn("p", r(100), d("2027-01-05"), 1)))
        assertEquals(RowStatus.OVERDUE, Allocator.rowStatus(overdue, today))
        assertEquals(RowStatus.DUE_SOON, Allocator.rowStatus(soon, today))
        assertEquals(RowStatus.PAID, Allocator.rowStatus(paid, today))
        // AC-31: overdue sorts first, then due soon, then paid.
        val sorted = listOf(paid, soon, overdue).sortedBy { Allocator.rowStatus(it, today).ordinal }
        assertEquals(listOf(overdue, soon, paid), sorted)
    }

    // ---------- Receipts (AC-17) ----------

    @Test fun ac17_receiptNumbersRestartInApril() {
        val used = ArrayList<String>()
        val a = ReceiptNumberer.next("KB", d("2027-01-05"), used).also { used += it }
        val b = ReceiptNumberer.next("KB", d("2027-03-31"), used).also { used += it }
        val c = ReceiptNumberer.next("KB", d("2027-04-01"), used).also { used += it }
        assertEquals("KB-2026-27-0001", a)
        assertEquals("KB-2026-27-0002", b)
        assertEquals("KB-2027-28-0001", c)
    }

    @Test fun amountInWords() {
        assertEquals("Rupees Twelve Thousand Five Hundred only", AmountInWords.receiptLine(r(12500), false))
        assertEquals("रुपये बारह हज़ार पाँच सौ मात्र", AmountInWords.receiptLine(r(12500), true))
        assertEquals("One Lakh Twenty Five Thousand", AmountInWords.english(125000))
        assertEquals("Two Crore Three Lakh Forty Thousand Nine", AmountInWords.english(20340009))
        assertEquals("एक लाख पच्चीस हज़ार", AmountInWords.hindi(125000))
        assertEquals("Ninety Nine", AmountInWords.english(99))
    }

    @Test fun indianGrouping() {
        assertEquals("₹1,25,000", Money.format(r(125000)))
        assertEquals("₹999", Money.format(r(999)))
        assertEquals("₹10,00,000", Money.format(r(1000000)))
        assertEquals("₹1,00,00,000", Money.format(r(10000000)))
        assertEquals(r(12500), Money.parseRupees("12,500"))
    }

    // ---------- Electricity (AC-18 to AC-21) ----------

    @Test fun ac18_splitByDays() {
        val units = (ElectricitySplitter.units(1250.0, 1430.0) as UnitsResult.Ok).units
        assertEquals(180.0, units, 0.0001)
        val total = ElectricitySplitter.total(units, r(8), 0)
        assertEquals(r(1440), total)
        val start = d("2027-01-01")
        val end = d("2027-01-30")
        val shares = ElectricitySplitter.split(
            total, start, end,
            listOf(Occupant("A", d("2026-12-01"), null), Occupant("B", d("2027-01-16"), null)),
            SplitMethod.BY_DAYS,
        )
        assertEquals(listOf(30L, 15L), shares.map { it.days })
        assertEquals(listOf(r(960), r(480)), shares.map { it.amount })
    }

    @Test fun ac19_equalSplitAddsUp() {
        val shares = ElectricitySplitter.split(
            r(1000), d("2027-01-01"), d("2027-01-31"),
            listOf(Occupant("A", d("2026-01-01"), null), Occupant("B", d("2026-01-01"), null), Occupant("C", d("2026-01-01"), null)),
            SplitMethod.EQUAL,
        )
        assertEquals(listOf(r(334), r(333), r(333)), shares.map { it.amount })
        assertEquals(r(1000), shares.sumOf { it.amount })
    }

    @Test fun byDaysRemainderGoesToMostDays() {
        val shares = ElectricitySplitter.split(
            r(1000), d("2027-01-01"), d("2027-01-30"),
            listOf(Occupant("A", d("2027-01-21"), null), Occupant("B", d("2026-01-01"), null), Occupant("C", d("2027-01-11"), null)),
            SplitMethod.BY_DAYS,
        )
        // days 10, 30, 20 of 60: 166.67, 500, 333.33 -> floors 166, 500, 333 = 999; +1 to B (most days).
        assertEquals(listOf(r(166), r(501), r(333)), shares.map { it.amount })
        assertEquals(r(1000), shares.sumOf { it.amount })
    }

    @Test fun ac20_lowerReadingBlocks() {
        assertEquals(UnitsResult.LowerThanPrevious, ElectricitySplitter.units(1430.0, 1200.0))
        val u = ElectricitySplitter.units(1430.0, 50.0, MeterChange(oldFinal = 1500.0, newStart = 0.0)) as UnitsResult.Ok
        assertEquals(120.0, u.units, 0.0001)
    }

    @Test fun ac21_emptyRoomNoShares() {
        assertTrue(ElectricitySplitter.split(r(500), d("2027-01-01"), d("2027-01-31"), emptyList(), SplitMethod.BY_DAYS).isEmpty())
        val leftBefore = listOf(Occupant("A", d("2026-01-01"), d("2026-12-31")))
        assertTrue(ElectricitySplitter.split(r(500), d("2027-01-01"), d("2027-01-31"), leftBefore, SplitMethod.BY_DAYS).isEmpty())
    }

    // ---------- Reminders, UPI (AC-23, AC-24) ----------

    @Test fun ac23_whatsAppLink() {
        val link = Phone.whatsAppLink("98765 43210", "Hi Ravi, rent ₹8,500")!!
        assertTrue(link.startsWith("https://wa.me/919876543210?text="))
        assertTrue(link.contains("Hi%20Ravi"))
        assertEquals("9876543210", Phone.tenDigits("+91 98765-43210"))
        assertEquals("9876543210", Phone.tenDigits("09876543210"))
        assertEquals(null, Phone.tenDigits("12345"))
    }

    @Test fun ac24_upiLink() {
        val link = UpiLinkBuilder.link("ravi@okaxis", "Ravi Kumar", r(8500), "Rent Dec Room 101")
        assertEquals("upi://pay?pa=ravi%40okaxis&pn=Ravi%20Kumar&am=8500.00&cu=INR&tn=Rent%20Dec%20Room%20101", link)
        assertTrue(UpiLinkBuilder.note("x".repeat(80)).length < 50)
    }

    @Test fun reminderTemplateFills() {
        val msg = MessageComposer.fill(MessageComposer.REMINDER_EN, mapOf("tenant_name" to "Ravi", "amount_due" to "8,500"))
        assertTrue(msg.startsWith("Hi Ravi, rent for {period} is ₹8,500"))
    }

    // ---------- Deposit and move-out (AC-27 to AC-29) ----------

    @Test fun ac27_refundAfterDuesAndCleaning() {
        val s = SettlementCalculator.settle(dues = r(2300), depositHeld = r(8000), deductions = listOf(Deduction("Cleaning", r(500))))
        assertEquals(r(5200), s.refund)
        assertEquals(r(5200), s.resultAmount)
        assertEquals(r(2300), s.depositToDues)
        assertEquals(r(500), s.deductedFromDeposit)
        // Deposit held after all entries is zero.
        assertEquals(0L, Deposit.held(r(8000), s.deductedFromDeposit, s.refund, s.depositToDues))
    }

    @Test fun ac28_tenantOwesWhenDepositShort() {
        val s = SettlementCalculator.settle(dues = r(3500), depositHeld = r(2000), deductions = emptyList())
        assertEquals(r(1500), s.tenantOwes)
        assertEquals(-r(1500), s.resultAmount)
        assertEquals(0L, s.refund)
    }

    @Test fun deductionsBeyondDepositAreOwed() {
        val s = SettlementCalculator.settle(dues = r(1000), depositHeld = r(1500), deductions = listOf(Deduction("Repair", r(800))))
        assertEquals(r(500), s.deductedFromDeposit)
        assertEquals(r(300), s.deductionsOwed)
        assertEquals(r(300), s.tenantOwes)
    }

    @Test fun ac29_noticeShortfall() {
        // Notice 10 Jan + 30 days = 9 Feb; leaving 25 Jan is 15 days short.
        assertEquals(15L, Notice.shortfallDays(d("2027-01-10"), 30, d("2027-01-25")))
        // Rule: rent × shortfall days ÷ 30 = 9,000 × 15 ÷ 30 = ₹4,500. (The spec's AC-29 prints ₹3,600,
        // which does not match its own formula; the formula is followed, see README.)
        assertEquals(r(4500), Notice.shortfallCharge(r(9000), d("2027-01-10"), 30, d("2027-01-25")))
        assertEquals(0L, Notice.shortfallCharge(r(9000), d("2027-01-10"), 30, d("2027-02-09")))
        // No notice: notice date = leaving date, so the whole period is short.
        assertEquals(30L, Notice.shortfallDays(null, 30, d("2027-01-25")))
    }

    @Test fun lastMonthProRata() {
        val p = PeriodCalculator.period(d("2026-10-01"), CycleMode.FIXED_DATE, 5, 3) // Jan 2027
        assertEquals(d("2027-01-01"), p.start)
        // 25 days of 31 × 9,000 = 7,258.06 -> 7,258
        assertEquals(r(7258), SettlementCalculator.finalRent(r(9000), CycleMode.FIXED_DATE, p, d("2027-01-25"), true))
        assertEquals(r(9000), SettlementCalculator.finalRent(r(9000), CycleMode.FIXED_DATE, p, d("2027-01-25"), false))
        val jp = PeriodCalculator.period(d("2026-12-20"), CycleMode.JOINING_DATE, 5, 1) // 20 Jan to 19 Feb
        // 10 days of 31 × 9,000 = 2,903.2 -> 2,903
        assertEquals(r(2903), SettlementCalculator.finalRent(r(9000), CycleMode.JOINING_DATE, jp, d("2027-01-29"), true))
    }

    // ---------- Home (AC-30, AC-32) ----------

    @Test fun ac30_monthSummaryAndCelebration() {
        val jan = YearMonth.of(2027, 1)
        val res = Allocator.allocate(
            listOf(ChargeIn("a", ChargeType.RENT, r(9000), d("2027-01-05"), 1), ChargeIn("b", ChargeType.RENT, r(6000), d("2027-02-05"), 2)),
            listOf(PaymentIn("p", r(4000), d("2027-01-06"), 1)),
        )
        val s = Summaries.month(listOf(res), listOf(PaymentIn("p", r(4000), d("2027-01-06"), 1)), jan)
        assertEquals(r(9000), s.expected)
        assertEquals(r(4000), s.received)
        assertEquals(r(5000), s.due)
        assertFalse(s.allReceived)
        val paid = Allocator.allocate(listOf(ChargeIn("a", ChargeType.RENT, r(9000), d("2027-01-05"), 1)), listOf(PaymentIn("p", r(9000), d("2027-01-06"), 1)))
        assertTrue(Summaries.month(listOf(paid), emptyList(), jan).allReceived)
        assertFalse(Summaries.month(emptyList(), emptyList(), jan).allReceived)
    }

    @Test fun onTimeStreak() {
        val rents = (1..3).map { m -> ChargeIn("r$m", ChargeType.RENT, r(100), LocalDate.of(2027, m, 5), m.toLong()) }
        val pays = (1..3).map { m -> PaymentIn("p$m", r(100), LocalDate.of(2027, m, 8), m.toLong()) }
        val res = Allocator.allocate(rents, pays)
        assertEquals(3, Summaries.onTimeStreak(listOf(res), d("2027-04-02")))
        val late = Allocator.allocate(rents, pays.mapIndexed { i, p -> if (i == 1) p.copy(paidOn = d("2027-02-20")) else p })
        assertEquals(1, Summaries.onTimeStreak(listOf(late), d("2027-04-02")))
    }

    @Test fun financialYearMonths() {
        val ms = Summaries.financialYearMonths(d("2027-02-10"))
        assertEquals(YearMonth.of(2026, 4), ms.first())
        assertEquals(YearMonth.of(2027, 3), ms.last())
    }

    @Test fun defaultsByType() {
        val pg = PropertyDefaults.of(PropertyType.PG)
        assertEquals(CycleMode.JOINING_DATE, pg.cycleMode)
        assertEquals(3, pg.graceDays)
        assertEquals(1, pg.depositMonths)
        assertEquals(ElectricityMode.INCLUDED, pg.electricity)
        val rental = PropertyDefaults.of(PropertyType.RENTAL)
        assertEquals(CycleMode.FIXED_DATE, rental.cycleMode)
        assertEquals(5, rental.dueDay)
        assertEquals(ElectricityMode.METER, rental.electricity)
    }
}
