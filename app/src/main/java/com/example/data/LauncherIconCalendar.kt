package com.example.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class LauncherIconPeriod(val theme: String, val startDate: String, val endDate: String)

/** Calendar dates are inclusive and shared in the timezone of Natal, RN. */
object LauncherIconCalendar {
    const val FALLBACK = "multicolor_glass"
    val themes = listOf("christmas", "new_year", "carnival", "easter", "mothers_day", "sao_joao", "fathers_day", "summer")

    fun today(): LocalDate = LocalDate.now(ZoneId.of("America/Fortaleza"))

    fun isValid(periods: List<LauncherIconPeriod>): Boolean =
        periods.size <= themes.size && periods.map { it.theme }.distinct().size == periods.size &&
            periods.all { p ->
                val start = date(p.startDate)
                val end = date(p.endDate)
                p.theme in themes && start != null && end != null && !end.isBefore(start)
            }

    fun read(value: Any?): List<LauncherIconPeriod>? {
        val list = value as? List<*> ?: return null
        if (list.size > themes.size) return null
        val periods = list.map { item ->
            val map = item as? Map<*, *> ?: return null
            LauncherIconPeriod(
                map["theme"] as? String ?: return null,
                map["startDate"] as? String ?: return null,
                map["endDate"] as? String ?: return null
            )
        }
        return periods.takeIf { isValid(it) }
    }

    fun active(on: LocalDate, overrides: List<LauncherIconPeriod>? = null): String {
        val periods = overrides?.takeIf { isValid(it) } ?: (periodsFor(on.year - 1) + periodsFor(on.year))
        // Specific holidays take precedence over the longer summer period.
        return themes.firstOrNull { theme ->
            periods.any { it.theme == theme && on >= LocalDate.parse(it.startDate) && on <= LocalDate.parse(it.endDate) }
        } ?: FALLBACK
    }

    fun suggested(on: LocalDate): List<LauncherIconPeriod> {
        val periods = ((on.year - 1)..(on.year + 1)).flatMap(::periodsFor)
        return themes.map { theme ->
            periods.first { it.theme == theme && !LocalDate.parse(it.endDate).isBefore(on) }
        }
    }

    private fun date(value: String): LocalDate? =
        value.takeIf { it.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun periodsFor(year: Int): List<LauncherIconPeriod> {
        fun d(month: Int, day: Int) = LocalDate.of(year, month, day)
        fun p(key: String, first: LocalDate, last: LocalDate) = LauncherIconPeriod(key, first.toString(), last.toString())
        val easter = westernEaster(year)
        val carnival = easter.minusDays(47)
        val mothers = d(Month.MAY.value, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY))
        val fathers = d(Month.AUGUST.value, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY))
        return listOf(
            p("christmas", d(12, 1), d(12, 25)),
            p("new_year", d(12, 26), LocalDate.of(year + 1, 1, 2)),
            p("carnival", carnival.minusDays(4), carnival.plusDays(1)),
            p("easter", easter.minusDays(7), easter),
            p("mothers_day", mothers.minusDays(6), mothers),
            p("sao_joao", d(6, 1), d(6, 30)),
            p("fathers_day", fathers.minusDays(6), fathers),
            p("summer", d(12, 21), LocalDate.of(year + 1, 3, 20))
        )
    }

    // Gregorian computus, also used to derive Carnival's Tuesday.
    private fun westernEaster(y: Int): LocalDate {
        val a = y % 19
        val b = y / 100
        val c = y % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val n = h + l - 7 * m + 114
        return LocalDate.of(y, n / 31, n % 31 + 1)
    }
}
