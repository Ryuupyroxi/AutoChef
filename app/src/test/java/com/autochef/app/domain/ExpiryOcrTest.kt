package com.autochef.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * ExpiryOcr: keyword-aware date extraction from raw label OCR text.
 * Fixed "today" (2026-12-15) so every assertion is deterministic.
 */
class ExpiryOcrTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 15)

    private fun epoch(y: Int, m: Int, d: Int): Long = LocalDate.of(y, m, d).toEpochDay()

    // --- the formats labels actually use ---

    @Test fun expSlashDate() {
        val hit = ExpiryOcr.findExpiry("WHOLE MILK EXP 12/31/2026 1 GAL", today)
        assertEquals(epoch(2026, 12, 31), hit?.epochDay)
        assertTrue(hit!!.keywordMatched)
    }

    @Test fun bestByMonthName() {
        val hit = ExpiryOcr.findExpiry("BEST BY JAN 15 2027", today)
        assertEquals(epoch(2027, 1, 15), hit?.epochDay)
    }

    @Test fun useByDotDate() {
        val hit = ExpiryOcr.findExpiry("USE BY. 03.05.2027", today)
        assertEquals(epoch(2027, 3, 5), hit?.epochDay)
    }

    @Test fun monthYearGoesToMonthEnd() {
        val hit = ExpiryOcr.findExpiry("EXP 02/2027", today)
        assertEquals(epoch(2027, 2, 28), hit?.epochDay)
    }

    @Test fun isoDate() {
        val hit = ExpiryOcr.findExpiry("SELL BY 2027-01-31", today)
        assertEquals(epoch(2027, 1, 31), hit?.epochDay)
    }

    @Test fun twoDigitYear() {
        val hit = ExpiryOcr.findExpiry("BEST BEFORE 06/30/27", today)
        assertEquals(epoch(2027, 6, 30), hit?.epochDay)
    }

    // --- OCR confusables ---

    @Test fun letterOReadAsZero() {
        val hit = ExpiryOcr.findExpiry("EXP 12/31/2O27", today)
        assertEquals(epoch(2027, 12, 31), hit?.epochDay)
    }

    @Test fun dayFirstEuropeanLabel() {
        // 31/12 can't be M/D, so it must be D/M.
        val hit = ExpiryOcr.findExpiry("USE BY 31/12/2026", today)
        assertEquals(epoch(2026, 12, 31), hit?.epochDay)
    }

    // --- rejections: wrong dates are worse than none ---

    @Test fun lotCodeAloneIsNotAnExpiry() {
        assertNull(ExpiryOcr.findExpiry("LOT 12/31/2026 ABC", today))
    }

    @Test fun noDateReturnsNull() {
        assertNull(ExpiryOcr.findExpiry("ORGANIC WHOLE MILK 1 GAL", today))
        assertNull(ExpiryOcr.findExpiry("", today))
    }

    @Test fun farFutureDateRejected() {
        assertNull(ExpiryOcr.findExpiry("EXP 12/31/2099", today))
    }

    @Test fun longPastDateRejected() {
        assertNull(ExpiryOcr.findExpiry("BEST BY 01/01/2020", today))
    }

    @Test fun unrealisticDayRejected() {
        // Month 13 / day 40 after swap still invalid -> no candidate.
        assertNull(ExpiryOcr.findExpiry("EXP 13/40/2027", today))
    }

    // --- keyword proximity beats a stray bare date ---

    @Test fun keywordDateWinsOverStrayDate() {
        val hit = ExpiryOcr.findExpiry("PACKED 12/31/2021 ... BEST BY 06/30/2027", today)
        assertEquals(epoch(2027, 6, 30), hit?.epochDay)
    }

    // --- editable-field helpers (confirm UI) ---

    @Test fun editableFieldRoundTrip() {
        assertEquals(epoch(2027, 1, 15), ExpiryOcr.parseEditableField("2027-01-15"))
        assertEquals("2027-01-15", ExpiryOcr.formatEditable(epoch(2027, 1, 15)))
    }

    @Test fun editableFieldBlankAndGarbageAreNone() {
        assertNull(ExpiryOcr.parseEditableField(""))
        assertNull(ExpiryOcr.parseEditableField("   "))
        assertNull(ExpiryOcr.parseEditableField("next Tuesday"))
        assertEquals("", ExpiryOcr.formatEditable(null))
    }
}
