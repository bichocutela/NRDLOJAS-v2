package com.example.entrypoints

import com.example.data.WorkSchedule
import com.example.data.WorkScheduleEmployee
import java.text.SimpleDateFormat
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NrdDaysOffWidgetTest {
    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun manualDatesStayOrderedAcrossMonthsAndSkipPastInvalidAndDuplicateRows() {
        val now = GregorianCalendar(utc).apply { clear(); set(2026, 11, 21, 19, 15) }
        val dates = upcomingManualDaysOff(listOf(
            month(2027, 2, listOf(30, 3)),
            month(2026, 12, listOf(20, 21, 21, 29)),
            month(2027, 1, listOf(0, 2)),
            // Do not mix published rosters or other people's rows into manual results.
            month(2027, 1, listOf(1)).copy(employees = listOf(
                WorkScheduleEmployee("1", "", daysOff = listOf(1)),
                WorkScheduleEmployee("1234", "Outra pessoa", daysOff = listOf(1))
            )),
            month(2027, 1, listOf(1)).copy(employees = listOf(
                WorkScheduleEmployee("1234", "Outra pessoa", daysOff = listOf(1))
            ))
        ), now, 4)
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = utc }
        assertEquals(listOf("2026-12-21", "2026-12-29", "2027-01-02", "2027-02-03"), dates.map(formatter::format))
    }

    @Test
    fun ownerConsentIsRequiredAndDoesNotTransferToAnotherAccount() {
        assertFalse(mayShowDaysOff(null, "owner"))
        assertFalse(mayShowDaysOff("owner", null))
        assertFalse(mayShowDaysOff("owner", "another"))
        assertFalse(mayShowDaysOff("", ""))
        assertTrue(mayShowDaysOff("owner", "owner"))
    }

    @Test
    fun rowCountGrowsWhenWidgetIsStretchedAndHasASafeMaximum() {
        assertEquals(1, widgetDaysOffRowLimit(96))
        assertEquals(2, widgetDaysOffRowLimit(132))
        assertEquals(3, widgetDaysOffRowLimit(172))
        assertEquals(4, widgetDaysOffRowLimit(400))
    }

    private fun month(year: Int, month: Int, dates: List<Int>) = WorkSchedule(
        "%04d-%02d".format(Locale.ROOT, year, month),
        year, month, listOf(WorkScheduleEmployee("1", "", daysOff = dates)), 0L
    )
}
