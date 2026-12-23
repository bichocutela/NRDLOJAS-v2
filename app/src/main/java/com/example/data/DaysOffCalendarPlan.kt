package com.example.data

import java.security.MessageDigest
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

internal const val CALENDAR_DAY_MS = 86_400_000L
internal const val DAYS_OFF_EVENT_TITLE = "Folga • NRD"
private const val DESCRIPTION_PREFIX = "Folga manual registrada no NRD.\nNRD:folga:v1:"

internal fun calendarHash(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }

internal data class CalendarDay(val key: String, val start: Long) {
    val end: Long get() = start + CALENDAR_DAY_MS
    val month: String get() = key.substring(0, 7)
}
internal fun calendarDay(year: Int, month: Int, day: Int): CalendarDay? {
    if (year !in 2000..2100 || month !in 1..12 || day !in 1..31) return null
    val utc = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply {
        isLenient = false; clear(); set(year, month - 1, day)
    }
    return runCatching {
        CalendarDay(String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day), utc.timeInMillis)
    }.getOrNull()
}
internal fun calendarDay(key: String): CalendarDay? {
    if (!key.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) return null
    val (year, month, day) = key.split('-').map(String::toInt)
    return calendarDay(year, month, day)
}
internal fun calendarDescriptionPrefix(owner: String) = "$DESCRIPTION_PREFIX$owner:"
internal fun calendarDescription(owner: String, day: CalendarDay) = calendarDescriptionPrefix(owner) + day.key
internal fun ownedCalendarDay(owner: String, description: String?): CalendarDay? {
    val prefix = calendarDescriptionPrefix(owner)
    val value = description ?: return null
    if (!value.startsWith(prefix)) return null
    return calendarDay(value.removePrefix(prefix))
}
internal data class CalendarDesired(val knownMonths: Set<String>, val dates: Set<CalendarDay>)
internal fun desiredCalendarDays(schedules: List<WorkSchedule>): CalendarDesired {
    val months = mutableSetOf<String>()
    val dates = mutableSetOf<CalendarDay>()
    for (schedule in schedules) {
        val first = calendarDay(schedule.year, schedule.month, 1) ?: continue
        if (first.month != schedule.monthKey) continue
        val employee = schedule.employees.firstOrNull { it.registration.filter(Char::isDigit) == "1" } ?: continue
        // Unknown or malformed months are not deletion instructions; an explicitly saved zero-day month is.
        val parsed = employee.daysOff.map { calendarDay(schedule.year, schedule.month, it) }
        if (parsed.any { it == null }) continue
        months += first.month
        dates += parsed.filterNotNull()
    }
    return CalendarDesired(months, dates)
}
internal data class ManagedCalendarEvent(
    val id: Long, val description: String?, val title: String?, val start: Long, val end: Long, val allDay: Boolean
)
internal sealed interface CalendarChange {
    data class Insert(val date: CalendarDay) : CalendarChange
    data class Update(val event: ManagedCalendarEvent, val date: CalendarDay) : CalendarChange
    data class Remove(val event: ManagedCalendarEvent) : CalendarChange
}
internal fun planCalendarChanges(owner: String, desired: CalendarDesired, existing: List<ManagedCalendarEvent>): List<CalendarChange> {
    val managed = existing.mapNotNull { event -> ownedCalendarDay(owner, event.description)?.let { it to event } }
        .filter { (date, _) -> date.month in desired.knownMonths }.groupBy({ it.first }, { it.second })
    val changes = mutableListOf<CalendarChange>()
    desired.dates.sortedBy { it.key }.forEach { date ->
        val events = managed[date].orEmpty().sortedBy { it.id }
        val keep = events.firstOrNull()
        if (keep == null) changes += CalendarChange.Insert(date)
        else {
            if (!keep.allDay || keep.start != date.start || keep.end != date.end || keep.title != DAYS_OFF_EVENT_TITLE)
                changes += CalendarChange.Update(keep, date)
            events.drop(1).forEach { changes += CalendarChange.Remove(it) }
        }
    }
    managed.filterKeys { it !in desired.dates }.values.flatten().forEach { changes += CalendarChange.Remove(it) }
    return changes
}
