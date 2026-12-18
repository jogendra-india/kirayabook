package com.kirayabook.rules

/** Amount in words in the Indian system (crore, lakh, thousand), in English and Hindi. */
object AmountInWords {
    private val enOnes = arrayOf(
        "Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
        "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen",
    )
    private val enTens = arrayOf("", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety")

    private val hi = arrayOf(
        "शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ",
        "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
        "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
        "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
        "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
        "पचास", "इक्यावन", "बावन", "तिरेपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
        "साठ", "इकसठ", "बासठ", "तिरेसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
        "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उन्यासी",
        "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी",
        "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पंचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे",
    )

    private fun en99(n: Int): String = when {
        n < 20 -> enOnes[n]
        n % 10 == 0 -> enTens[n / 10]
        else -> enTens[n / 10] + " " + enOnes[n % 10]
    }

    private fun parts(n: Long): List<Pair<Long, Int>> {
        // (value, unit index) with units: 0 = crore, 1 = lakh, 2 = thousand, 3 = hundred, 4 = ones
        val crore = n / 10_000_000
        val lakh = (n / 100_000) % 100
        val thousand = (n / 1000) % 100
        val hundred = (n / 100) % 10
        val ones = n % 100
        return listOf(crore to 0, lakh to 1, thousand to 2, hundred to 3, ones to 4)
    }

    /** "Twelve Thousand Five Hundred" for 12500 rupees. */
    fun english(rupees: Long): String {
        if (rupees == 0L) return enOnes[0]
        val units = arrayOf("Crore", "Lakh", "Thousand", "Hundred", "")
        val out = ArrayList<String>()
        for ((v, u) in parts(rupees)) {
            if (v == 0L) continue
            val words = if (u == 0 && v >= 100) english(v) else en99(v.toInt())
            out.add(if (units[u].isEmpty()) words else "$words ${units[u]}")
        }
        return out.joinToString(" ")
    }

    /** "बारह हज़ार पाँच सौ" for 12500 rupees. */
    fun hindi(rupees: Long): String {
        if (rupees == 0L) return hi[0]
        val units = arrayOf("करोड़", "लाख", "हज़ार", "सौ", "")
        val out = ArrayList<String>()
        for ((v, u) in parts(rupees)) {
            if (v == 0L) continue
            val words = if (u == 0 && v >= 100) hindi(v) else hi[v.toInt()]
            out.add(if (units[u].isEmpty()) words else "$words ${units[u]}")
        }
        return out.joinToString(" ")
    }

    /** Receipt line: "Rupees Twelve Thousand Five Hundred only" / "रुपये बारह हज़ार पाँच सौ मात्र". */
    fun receiptLine(paise: Long, hindi: Boolean): String {
        val r = paise / 100
        return if (hindi) "रुपये ${hindi(r)} मात्र" else "Rupees ${english(r)} only"
    }
}
