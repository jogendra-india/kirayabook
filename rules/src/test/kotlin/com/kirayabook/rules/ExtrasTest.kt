package com.kirayabook.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Version 1.1 features: longer cycles, rent increase reminder, statements, profit and CSV. */
class ExtrasTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun quarterlyFixedDateFromThe1st() {
        val ps = PeriodCalculator.periodsUpTo(d("2026-01-01"), CycleMode.FIXED_DATE, 5, d("2026-07-10"), every = 3)
        assertEquals(3, ps.size)
        assertEquals(Period(d("2026-01-01"), d("2026-03-31"), d("2026-01-05"), 3), ps[0])
        assertEquals(Period(d("2026-04-01"), d("2026-06-30"), d("2026-04-05"), 3), ps[1])
        assertEquals(d("2026-07-01"), ps[2].start)
    }

    @Test fun quarterlyFixedDatePartFirstMonth() {
        val ps = PeriodCalculator.periodsUpTo(d("2026-01-20"), CycleMode.FIXED_DATE, 5, d("2026-05-01"), every = 3)
        assertEquals(Period(d("2026-01-20"), d("2026-01-31"), d("2026-01-20"), 1), ps[0])
        assertEquals(Period(d("2026-02-01"), d("2026-04-30"), d("2026-02-05"), 3), ps[1])
        assertEquals(d("2026-05-01"), ps[2].start)
    }

    @Test fun yearlyJoiningDate() {
        val p = PeriodCalculator.period(d("2026-03-15"), CycleMode.JOINING_DATE, 15, 1, 12)
        assertEquals(Period(d("2027-03-15"), d("2028-03-14"), d("2027-03-15"), 12), p)
    }

    @Test fun monthlyIsUnchanged() {
        val a = PeriodCalculator.period(d("2026-01-20"), CycleMode.FIXED_DATE, 5, 2)
        assertEquals(Period(d("2026-03-01"), d("2026-03-31"), d("2026-03-05"), 1), a)
    }

    @Test fun quarterlyChargesThreeMonthsOfRentAndRecurring() {
        val t = TenancyTerms(
            id = "t1", moveIn = d("2026-01-01"), mode = CycleMode.FIXED_DATE, dueDay = 5,
            rates = listOf(RateChange(10_000_00, d("2026-01-01"))),
            recurring = listOf(Recurring("r1", ChargeType.MAINTENANCE, 500_00, "", d("2026-01-01"), null)),
            everyMonths = 3,
        )
        val cs = ChargeGenerator.generate(t, d("2026-04-02"), emptySet())
        val rents = cs.filter { it.type == ChargeType.RENT }
        assertEquals(listOf(30_000_00L, 30_000_00L), rents.map { it.amount })
        assertEquals(listOf(1_500_00L, 1_500_00L), cs.filter { it.type == ChargeType.MAINTENANCE }.map { it.amount })
    }

    @Test fun quarterlyPartFirstMonthIsProRataOfOneMonth() {
        val t = TenancyTerms(
            id = "t1", moveIn = d("2026-04-16"), mode = CycleMode.FIXED_DATE, dueDay = 5,
            rates = listOf(RateChange(9_000_00, d("2026-04-16"))), everyMonths = 3,
        )
        val cs = ChargeGenerator.generate(t, d("2026-05-01"), emptySet())
        assertEquals(listOf(4_500_00L, 27_000_00L), cs.map { it.amount })
    }

    @Test fun leavingMidQuarterPaysTheDaysStayed() {
        val p = Period(d("2026-04-01"), d("2026-06-30"), d("2026-04-05"), 3) // 91 days
        val r = SettlementCalculator.finalRent(27_300_00, CycleMode.FIXED_DATE, p, d("2026-05-10"), true) // 40 days
        assertEquals(12_000_00, r)
    }

    @Test fun rentIncreaseAfterElevenMonths() {
        assertFalse(RentIncrease.isDue(d("2026-01-10"), d("2026-12-09")))
        assertTrue(RentIncrease.isDue(d("2026-01-10"), d("2026-12-10")))
        assertEquals(d("2027-01-10"), RentIncrease.remindOn(d("2026-01-10"), 12))
        assertEquals(10_500_00, RentIncrease.raised(10_000_00, 5))
        assertEquals(8_190_00, RentIncrease.raised(7_800_00, 5)) // 8190 exactly
        assertEquals(6_830_00, RentIncrease.raised(6_500_00, 5)) // 6825 -> 6830
    }

    @Test fun statementOpeningLinesClosing() {
        val m = YearMonth.of(2026, 3)
        val s = Statements.build(
            m,
            listOf(
                StatementCharge(d("2026-02-05"), "Rent Feb", 8_000_00, false),
                StatementCharge(d("2026-03-05"), "Rent Mar", 8_000_00, false),
                StatementCharge(d("2026-03-10"), "Electricity", 640_00, false),
                StatementCharge(d("2026-03-12"), "Late fee", 100_00, true),
            ),
            listOf(
                StatementPayment(d("2026-02-07"), "UPI", 6_000_00),
                StatementPayment(d("2026-03-05"), "Cash", 9_000_00),
            ),
        )
        assertEquals(2_000_00, s.opening)
        assertEquals(8_640_00, s.charged)
        assertEquals(9_000_00, s.paid)
        assertEquals(1_640_00, s.closing)
        assertEquals(listOf("Rent Mar", "Cash", "Electricity"), s.lines.map { it.label })
    }

    @Test fun profitForMonth() {
        val p = Profits.month(
            listOf(PaymentIn("p1", 10_000_00, d("2026-03-03"), 0), PaymentIn("p2", 5_000_00, d("2026-04-01"), 0)),
            listOf(ExpenseIn(d("2026-03-20"), 2_500_00), ExpenseIn(d("2026-02-28"), 100_00)),
            YearMonth.of(2026, 3),
        )
        assertEquals(10_000_00, p.received)
        assertEquals(2_500_00, p.spent)
        assertEquals(7_500_00, p.profit)
    }

    @Test fun csvQuotesAndBlocksFormulas() {
        assertEquals("\"Sharma, R\"", Csv.cell("Sharma, R"))
        assertEquals("\"He said \"\"hi\"\"\"", Csv.cell("He said \"hi\""))
        assertEquals("'=SUM(A1)", Csv.cell("=SUM(A1)"))
        assertEquals("12500.50", Csv.rupees(12_500_50))
        assertEquals("-5.05", Csv.rupees(-505))
        val t = Csv.table(listOf("Name", "Amount"), listOf(listOf("राम", "-1.00")), setOf(1))
        assertTrue(t.startsWith("\uFEFFName,Amount\r\nराम,-1.00\r\n"))
    }
}
