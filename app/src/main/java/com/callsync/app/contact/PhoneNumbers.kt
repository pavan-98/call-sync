package com.callsync.app.contact

import java.util.Locale

object PhoneNumbers {
    /**
     * Key used to treat "+91 98765 43210", "098765 43210" and "9876543210" as the same contact:
     * the last 10 digits (or the whole text if it has no digits, e.g. "Private / unknown").
     */
    fun key(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.isEmpty()) number.trim().lowercase(Locale.ROOT) else digits.takeLast(10)
    }

    /**
     * Digits for a wa.me link (international format without "+"), or null if the number can't be
     * used. Local numbers get [countryCode] (e.g. "+91") added; returns null for a local number
     * when no country code is set.
     */
    fun whatsappDigits(number: String, countryCode: String): String? {
        val trimmed = number.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 6) return null
        val cc = countryCode.filter { it.isDigit() }
        return when {
            trimmed.startsWith("+") -> digits
            digits.startsWith("00") -> digits.drop(2)
            cc.isEmpty() -> null
            digits.startsWith(cc) && digits.length > 10 -> digits
            digits.startsWith("0") -> cc + digits.trimStart('0')
            else -> cc + digits
        }
    }

    /** Calling code ("+91") for a two-letter country (e.g. from the SIM), or "" if unknown. */
    fun callingCode(isoCountry: String?): String =
        CODES[isoCountry?.uppercase(Locale.ROOT)]?.let { "+$it" } ?: ""

    private val CODES = mapOf(
        "AE" to "971", "AF" to "93", "AR" to "54", "AT" to "43", "AU" to "61", "BD" to "880",
        "BE" to "32", "BH" to "973", "BR" to "55", "BT" to "975", "CA" to "1", "CH" to "41",
        "CL" to "56", "CN" to "86", "CO" to "57", "CZ" to "420", "DE" to "49", "DK" to "45",
        "DZ" to "213", "EG" to "20", "ES" to "34", "ET" to "251", "FI" to "358", "FR" to "33",
        "GB" to "44", "GH" to "233", "GR" to "30", "HK" to "852", "HU" to "36", "ID" to "62",
        "IE" to "353", "IL" to "972", "IN" to "91", "IQ" to "964", "IR" to "98", "IT" to "39",
        "JO" to "962", "JP" to "81", "KE" to "254", "KR" to "82", "KW" to "965", "LB" to "961",
        "LK" to "94", "MA" to "212", "MM" to "95", "MU" to "230", "MV" to "960", "MX" to "52",
        "MY" to "60", "NG" to "234", "NL" to "31", "NO" to "47", "NP" to "977", "NZ" to "64",
        "OM" to "968", "PE" to "51", "PH" to "63", "PK" to "92", "PL" to "48", "PT" to "351",
        "QA" to "974", "RO" to "40", "RU" to "7", "SA" to "966", "SE" to "46", "SG" to "65",
        "TH" to "66", "TR" to "90", "TW" to "886", "TZ" to "255", "UA" to "380", "UG" to "256",
        "US" to "1", "VN" to "84", "ZA" to "27", "ZW" to "263",
    )
}
