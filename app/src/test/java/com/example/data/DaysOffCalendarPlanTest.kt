package com.example.data

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DaysOffCalendarPlanTest {
    private val alice = calendarHash("alice")
    private val bob = calendarHash("bob")
    private val dec = calendarDay(2026, 12, 24)!!
    private val dec29 = calendarDay(2026, 12, 29)!!
    private val nov = calendarDay(2026, 11, 30)!!
    private fun event(id: Long, date: CalendarDay, owner: String = alice) =
        ManagedCalendarEvent(id, calendarDescription(owner, date), DAYS_OFF_EVENT_TITLE, date.start, date.end, true)
    private fun desired(vararg days: CalendarDay) = CalendarDesired(setOf("2026-12"), days.toSet())

    @Test fun allDayUsesUtcAndPreservesDatesInAnyTimezone() {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = dec.start }
        assertEquals(24, utc.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, utc.get(Calendar.HOUR_OF_DAY))
        assertEquals(86_400_000L, dec.end - dec.start)
        assertNull(calendarDay(2026, 2, 29))
        assertNotNull(calendarDay(2028, 2, 29))
        assertEquals(dec, calendarDay("2026-12-24"))
    }
    @Test fun repeatSyncMakesNoDuplicatesAndOnlyOwnDatesChange() {
        val personal = ManagedCalendarEvent(12, "Aniversário pessoal", "Folga • NRD", dec.start, dec.end, true)
        val other = event(13, dec, bob)
        val old = event(14, nov)
        assertEquals(listOf(CalendarChange.Insert(dec)),
            planCalendarChanges(alice, desired(dec), listOf(personal, other, old)))
        assertTrue(planCalendarChanges(alice, desired(dec), listOf(personal, other, old, event(20, dec))).isEmpty())
        assertEquals(listOf(CalendarChange.Remove(event(21, dec))),
            planCalendarChanges(alice, desired(dec), listOf(event(20, dec), event(21, dec), other)))
    }
    @Test fun editedDateRemovesOnlyOwnedEventAndCreatesNewDay() {
        val existing = event(20, dec)
        assertEquals(listOf(CalendarChange.Insert(dec29), CalendarChange.Remove(existing)),
            planCalendarChanges(alice, desired(dec29), listOf(existing, event(14, nov), event(13, dec, bob))))
        val moved = existing.copy(start = dec29.start, end = dec29.end)
        assertEquals(listOf(CalendarChange.Update(moved, dec)),
            planCalendarChanges(alice, desired(dec), listOf(moved)))
    }
    @Test fun emptyKnownMonthRemovesButMissingMonthDoesNot() {
        val schedule = WorkSchedule("2026-12", 2026, 12, listOf(WorkScheduleEmployee("1", "", daysOff = emptyList(), vacationDays = listOf(29))))
        assertEquals(CalendarDesired(setOf("2026-12"), emptySet()), desiredCalendarDays(listOf(schedule)))
        assertEquals(listOf(CalendarChange.Remove(event(20, dec))),
            planCalendarChanges(alice, desiredCalendarDays(listOf(schedule)), listOf(event(20, dec))))
        assertTrue(planCalendarChanges(alice, desiredCalendarDays(emptyList()), listOf(event(20, dec))).isEmpty())
        val malformed = schedule.copy(employees = listOf(WorkScheduleEmployee("1", "", daysOff = listOf(32))))
        assertTrue(planCalendarChanges(alice, desiredCalendarDays(listOf(malformed)), listOf(event(20, dec))).isEmpty())
        assertEquals(setOf(dec), desiredCalendarDays(listOf(schedule.copy(employees = listOf(
            WorkScheduleEmployee("1", "", daysOff = listOf(24, 24), vacationDays = listOf(29)),
            WorkScheduleEmployee("2", "", daysOff = listOf(29))
        )))).dates)
    }
}
