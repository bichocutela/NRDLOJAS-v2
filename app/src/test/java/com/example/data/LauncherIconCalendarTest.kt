package com.example.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LauncherIconCalendarTest {
    private fun at(date: String) = LauncherIconCalendar.active(LocalDate.parse(date))

    @Test fun christmasAndNewYearOverrideSummerAcrossYears() {
        assertEquals("christmas", at("2026-12-25"))
        assertEquals("new_year", at("2026-12-26"))
        assertEquals("new_year", at("2027-01-02"))
        assertEquals("summer", at("2027-01-03"))
    }

    @Test fun movableDatesAndFallbackForUnscheduledPeriods() {
        assertEquals("carnival", at("2027-02-09"))
        assertEquals("summer", at("2027-02-11"))
        assertEquals("easter", at("2027-03-28"))
        assertEquals("mothers_day", at("2027-05-09"))
        assertEquals("sao_joao", at("2027-06-24"))
        assertEquals("fathers_day", at("2027-08-08"))
        assertEquals("multicolor_glass", at("2027-09-15"))
    }

    @Test fun allEightRowsAreSuggestedAndAnEmptyCustomAgendaDoesNotReenableThem() {
        val today = LocalDate.parse("2026-12-06")
        assertEquals(8, LauncherIconCalendar.suggested(today).size)
        assertEquals("multicolor_glass", LauncherIconCalendar.active(today, emptyList()))
        assertFalse(LauncherIconCalendar.isValid(listOf(LauncherIconPeriod("christmas", "2027-02-30", "2027-03-01"))))
    }
}
