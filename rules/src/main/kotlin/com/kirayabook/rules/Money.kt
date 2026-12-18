package com.kirayabook.rules

/**
 * Money is a Long in paise (₹1 = 100). Every computed amount rounds half-up to the
 * nearest whole rupee, so results are always a multiple of 100.
 */
object Money {
    const val MIN_PAYMENT = 1_00L
    const val MAX_PAYMENT = 10_00_000_00L

    fun rupees(r: Long): Long = r * 100

    /** total × num ÷ den, rounded half-up to the rupee. num and den must be positive. */
    fun share(totalPaise: Long, num: Long, den: Long): Long {
        require(den > 0) { "den must be positive" }
        if (totalPaise == 0L || num == 0L) return 0
        val neg = (totalPaise < 0) xor (num < 0)
        val a = Math.abs(totalPaise) * Math.abs(num) // paise × num
        val d = den * 100 // rupees
        val rupees = (2 * a + d) / (2 * d)
        return (if (neg) -rupees else rupees) * 100
    }

    /** Round a paise amount half-up to whole rupees. */
    fun roundToRupee(paise: Long): Long = share(paise, 1, 1)

    /** Round a Double paise amount half-up to whole rupees. */
    fun roundToRupee(paise: Double): Long {
        val r = Math.floor(paise / 100.0 + 0.5 + 1e-9)
        return r.toLong() * 100
    }

    /** Indian grouping: 12500000 paise -> "₹1,25,000". Paise are dropped (amounts are whole rupees). */
    fun format(paise: Long, symbol: Boolean = true): String {
        val neg = paise < 0
        val rupees = Math.abs(paise) / 100
        val s = groupIndian(rupees)
        return (if (neg) "-" else "") + (if (symbol) "₹" else "") + s
    }

    fun groupIndian(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        var rest = s.dropLast(3)
        val parts = ArrayList<String>()
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }

    /** Parses a whole-rupee string typed by the owner ("12,500" or "12500") into paise. */
    fun parseRupees(text: String): Long? {
        val digits = text.filter { it.isDigit() }
        if (digits.isEmpty() || digits.length > 10) return null
        return digits.toLong() * 100
    }
}
