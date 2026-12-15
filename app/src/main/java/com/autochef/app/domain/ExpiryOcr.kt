package com.autochef.app.domain

import java.time.LocalDate
import java.time.YearMonth

/**
 * Expiry-date extraction from raw OCR packaging text (pure Kotlin, testable).
 *
 * Photos of labels carry dates like "EXP 12/31/2026", "BEST BY JAN 15 2027",
 * "USE BY 02/2027". OCR also garbles digits (O for 0, l for 1...), so
 * candidates get a confusable-normalization pass before regex parsing.
 *
 * Strategy:
 *  1. Find expiry keywords (EXP / BEST BY / USE BY / SELL BY / BEFORE...).
 *  2. Normalize likely digit confusables inside number-ish tokens only
 *     (word tokens like BEST are untouched).
 *  3. Parse date candidates: M/D/Y, Y-M-D, M/Y (-> last day of month),
 *     and month-name forms (JAN 15 2027 / 15 JAN 2027), 2-digit years OK.
 *  4. Score candidates: keyword proximity + plausible window count up;
 *     bare dates with no keyword near a LOT/batch code count down.
 *     Below-threshold candidates are rejected (return null) — a wrong
 *     expiry is worse than none, and the UI shows the field editable.
 *
 * [today] is a parameter so tests are deterministic.
 */
object ExpiryOcr {

    data class Hit(
        val epochDay: Long,
        /** The matched date text as seen (post-normalization). */
        val raw: String,
        val keywordMatched: Boolean
    )

    private val KEYWORD_REGEX = Regex(
        """(?i)\b(exp|expiry|expire|expires|best\s*by|best\s*before|use\s*by|use\s*before|sell\s*by|before|bb|bbd)\b"""
    )

    // Tokens that look numeric-ish (digits mixed with separators/confusables).
    private val NUMERIC_TOKEN = Regex("""[0-9OoIl|SsBb/\\\-.,:]+""")

    private val THREE_PART = Regex("""(\d{1,4})[/\-.](\d{1,2})[/\-.](\d{2,4})""")
    private val TWO_PART_SLASH = Regex("""(\d{1,2})[/\-](\d{4}|\d{2})\b""")
    private val MONTH_NAME_FIRST = Regex(
        """(?i)\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?(?:\s*,)?\s+(\d{2,4})\b"""
    )
    private val DAY_MONTH_FIRST = Regex(
        """(?i)\b(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s*,?\s*(\d{2,4})\b"""
    )
    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )
    private val LOT_REGEX = Regex("""(?i)\b(lot|batch|code|sn|ser\.?|no\.?)\b""")

    private data class Candidate(val date: LocalDate, val raw: String, val start: Int)

    /**
     * Best expiry date in [text], or null if nothing plausible is found.
     * Plausible window: not more than ~6 months in the past, not more
     * than 5 years ahead (food shelf-life sanity).
     */
    fun findExpiry(text: String, today: LocalDate = LocalDate.now()): Hit? {
        if (text.isBlank()) return null
        val normalized = normalizeConfusables(text)
        val keywords = KEYWORD_REGEX.findAll(normalized).map { it.range.first }.toList()
        val lotHit = LOT_REGEX.find(normalized)?.range?.first

        val candidates = mutableListOf<Candidate>()
        THREE_PART.findAll(normalized).forEach { m ->
            parseThreePart(m.groupValues[1], m.groupValues[2], m.groupValues[3], today)
                ?.let { candidates += Candidate(it, m.value, m.range.first) }
        }
        MONTH_NAME_FIRST.findAll(normalized).forEach { m ->
            val month = monthOf(m.groupValues[1]) ?: return@forEach
            parseMonthName(month, m.groupValues[2].toIntOrNull(), m.groupValues[3], today)
                ?.let { candidates += Candidate(it, m.value, m.range.first) }
        }
        DAY_MONTH_FIRST.findAll(normalized).forEach { m ->
            val month = monthOf(m.groupValues[2]) ?: return@forEach
            parseMonthName(month, m.groupValues[1].toIntOrNull(), m.groupValues[3], today)
                ?.let { candidates += Candidate(it, m.value, m.range.first) }
        }
        TWO_PART_SLASH.findAll(normalized).forEach { m ->
            // Avoid double-counting the tail of a three-part date (M/D/YYYY).
            if (m.range.first > 0 && normalized.getOrNull(m.range.first - 1) in setOf('/', '-', '.')) return@forEach
            parseTwoPart(m.groupValues[1].toIntOrNull(), m.groupValues[2], today)
                ?.let { candidates += Candidate(it, m.value, m.range.first) }
        }
        if (candidates.isEmpty()) return null

        val windowStart = today.minusDays(180)
        val windowEnd = today.plusYears(5)
        val inWindow = candidates.filter { it.date in windowStart..windowEnd }
        if (inWindow.isEmpty()) return null
        var best: Pair<Candidate, Int>? = null
        for (c in inWindow) {
            var score = 0
            val kwDistance = keywords.minOfOrNull { kotlin.math.abs(it - c.start) }
            val keywordBonus = when {
                kwDistance == null -> 0
                kwDistance <= 40 -> 6
                kwDistance <= 120 -> 3
                else -> 1
            }
            score += keywordBonus
            if (c.date in windowStart..windowEnd) score += 3
            // A full 3-part/month-name date is stronger evidence than M/Y.
            if (Regex("""[/\-.]""").findAll(c.raw).count() >= 2 || MONTHS.keys.any { c.raw.contains(it, ignoreCase = true) }) score += 2
            // Lot/batch-code penalty: date-like numbers near LOT with no
            // expiry keyword are probably batch codes, not expiries.
            if (lotHit != null && kwDistance == null && kotlin.math.abs(lotHit - c.start) <= 20) score -= 6
            if (best == null || score > best!!.second) best = c to score
        }
        val (winner, score) = best!!
        if (score < 5) return null
        return Hit(winner.date.toEpochDay(), winner.raw, keywords.isNotEmpty())
    }

    /** Parse an editable yyyy-MM-dd UI field. Blank/invalid -> null (no expiry). */
    fun parseEditableField(text: String): Long? {
        val t = text.trim()
        if (t.isEmpty()) return null
        return runCatching { LocalDate.parse(t).toEpochDay() }.getOrNull()
    }

    /** Format an epoch day for a yyyy-MM-dd field; null -> "". */
    fun formatEditable(epochDay: Long?): String =
        epochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: ""

    // ---- helpers ----

    private fun normalizeConfusables(text: String): String =
        NUMERIC_TOKEN.replace(text) { m ->
            val tok = m.value
            val looksNumeric = tok.any { it.isDigit() } || tok.any { it in "/-." }
            if (!looksNumeric) tok else tok.map { ch ->
                when (ch) {
                    'O', 'o' -> '0'
                    'l', 'I', '|' -> '1'
                    'S' -> '5'
                    'B' -> '8'
                    else -> ch
                }
            }.joinToString("")
        }

    private fun expandYear(raw: String, today: LocalDate): Int? {
        val y = raw.toIntOrNull() ?: return null
        return when {
            raw.length >= 4 -> y
            raw.length == 3 -> y // implausible; window check will reject
            else -> { // 2-digit pivot: within next decade -> 20xx, else 19xx
                val now2 = today.year % 100
                if (y <= now2 + 10) 2000 + y else 1900 + y
            }
        }
    }

    private fun parseThreePart(a: String, b: String, c: String, today: LocalDate): LocalDate? {
        // ISO order: YYYY-MM-DD (first segment is a plausible year)
        if (a.length == 4) {
            val y = a.toIntOrNull() ?: return null
            val m = b.toIntOrNull() ?: return null
            val d = c.toIntOrNull() ?: return null
            return safeDate(y, m, d)
        }
        var month = a.toIntOrNull() ?: return null
        var day = b.toIntOrNull() ?: return null
        val year = expandYear(c, today) ?: return null
        if (month > 12 && day in 1..12) { // DD/MM swap (EU labels)
            val t = month; month = day; day = t
        }
        return safeDate(year, month, day)
    }

    private fun parseTwoPart(a: Int?, bRaw: String, today: LocalDate): LocalDate? {
        val aVal = a ?: return null
        val year = expandYear(bRaw, today) ?: return null
        // M/YYYY -> last day of that month. YYYY/MM handled by caller ranges
        // only when first group is 1-2 digits, so a must be a month.
        if (aVal !in 1..12) return null
        return YearMonth.of(year, aVal).atEndOfMonth()
    }

    private fun parseMonthName(month: Int, day: Int?, yearRaw: String, today: LocalDate): LocalDate? {
        val d = day ?: return null
        val y = expandYear(yearRaw, today) ?: return null
        return safeDate(y, month, d)
    }

    private fun monthOf(raw: String): Int? {
        val k = raw.lowercase()
        return MONTHS[k] ?: MONTHS[k.take(3)]
    }

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? {
        if (y !in 1900..2200 || m !in 1..12 || d !in 1..31) return null
        return runCatching { LocalDate.of(y, m, d) }.getOrNull()
    }
}
