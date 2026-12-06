package com.example.util

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import android.util.Log
import com.example.data.RemoteLauncherIconSettings
import com.example.data.LauncherIconFit
import com.example.data.LauncherIconFitting
import com.example.data.LauncherIconCalendar
import com.example.data.LauncherIconPeriod
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException

object AppIconManager {
    private const val TAG = "AppIconManager"
    // Os aliases são declarados no namespace Kotlin/Manifest (com.example),
    // enquanto o applicationId distribuído é com.aistudio.codigomercado.xzbkql.
    private const val MANIFEST_NAMESPACE = "com.example"
    private const val DEFAULT_ICON = "multicolor"
    private const val PREFS = "launcher_icon_state"
    private const val SAVED_THEME = "saved_theme"
    private const val SAVED_START = "saved_start"
    private const val SAVED_END = "saved_end"
    private const val SAVED_REVISION = "saved_revision"
    private const val SAVED_CALENDAR_ENABLED = "saved_calendar_enabled"
    private const val SAVED_FITS = "saved_icon_fits"
    private const val SAVED_CALENDAR = "saved_calendar"
    private const val LAST_RESULT = "last_result"
    private const val LAST_ALIAS = "last_alias"
    private const val LAST_ERROR = "last_error"

    private val aliases = linkedMapOf(
        "multicolor" to "MainActivityMulticolor",
        "multicolor_glass" to "MainActivityMulticolorGlass",
        "red" to "MainActivityRed",
        "green" to "MainActivityGreen",
        "blue" to "MainActivityBlue",
        "orange" to "MainActivityOrange",
        "gold" to "MainActivityGold",
        "christmas" to "MainActivityChristmas",
        "new_year" to "MainActivityNewYear",
        "summer" to "MainActivitySummer",
        "carnival" to "MainActivityCarnival",
        "fathers_day" to "MainActivityFathersDay",
        "mothers_day" to "MainActivityMothersDay",
        "easter" to "MainActivityEaster",
        "sao_joao" to "MainActivitySaoJoao"
    )

    private val managedAliases = aliases.values + aliases.flatMap { (theme, alias) ->
        LauncherIconFit.entries.filter { it != LauncherIconFit.STANDARD }
            .map { LauncherIconFitting.alias(theme, alias, it) }.filter { it != alias }
    }

    private fun aliasFor(theme: String, settings: RemoteLauncherIconSettings): String {
        val base = aliases[theme] ?: aliases.getValue(DEFAULT_ICON)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return base
        return LauncherIconFitting.alias(theme, base, settings.fits[theme])
    }

    data class LauncherIconDiagnostic(
        val remoteTheme: String,
        val remoteStartDate: String?,
        val remoteEndDate: String?,
        val remoteRevision: Long,
        val expectedTheme: String,
        val expectedAlias: String,
        val enabledAliases: List<String>,
        val componentStates: Map<String, String>,
        val lastResult: String,
        val lastAlias: String,
        val lastError: String
    )

    fun diagnose(context: Context, settings: RemoteLauncherIconSettings): LauncherIconDiagnostic {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expectedTheme = activeTheme(settings)
        return LauncherIconDiagnostic(
            remoteTheme = settings.theme,
            remoteStartDate = settings.startDate,
            remoteEndDate = settings.endDate,
            remoteRevision = settings.revision,
            expectedTheme = expectedTheme,
            expectedAlias = aliasFor(expectedTheme, settings),
            enabledAliases = enabledAliases(context),
            componentStates = managedAliases.associateWith { aliasName ->
                when (context.packageManager.getComponentEnabledSetting(componentName(context, aliasName))) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> "ENABLED"
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> "DISABLED"
                    else -> "DEFAULT"
                }
            },
            lastResult = preferences.getString(LAST_RESULT, "sem registro").orEmpty(),
            lastAlias = preferences.getString(LAST_ALIAS, "-").orEmpty(),
            lastError = preferences.getString(LAST_ERROR, "-").orEmpty()
        )
    }

    /** Reavalia o agendamento salvo e o calendário padrão, inclusive offline. */
    @Synchronized
    fun applyLastKnownRemoteIcon(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val calendar = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) p.getString(SAVED_CALENDAR, null)?.let(::decodePeriods) else null
        return applyRemoteIcon(
            context,
            RemoteLauncherIconSettings(
                theme = p.getString(SAVED_THEME, DEFAULT_ICON) ?: DEFAULT_ICON,
                startDate = p.getString(SAVED_START, null),
                endDate = p.getString(SAVED_END, null),
                revision = p.getLong(SAVED_REVISION, 0L),
                calendarEnabled = p.getString(SAVED_CALENDAR_ENABLED, null)?.toBooleanStrictOrNull(),
                calendarPeriods = calendar,
                fits = decodeFits(p.getString(SAVED_FITS, null))
            ),
            persist = false
        )
    }

    @Synchronized
    fun applyRemoteIcon(context: Context, settings: RemoteLauncherIconSettings): Boolean {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(SAVED_REVISION, 0L)
        if (settings.revision < saved) return false
        return applyRemoteIcon(context, settings, persist = true)
    }

    private fun decodeFits(json: String?): Map<String, LauncherIconFit> = runCatching {
        if (json == null) return@runCatching emptyMap()
        val objectValue = JSONObject(json)
        LauncherIconFitting.read(LauncherIconFitting.themes.associateWith { objectValue.opt(it) })
    }.getOrDefault(emptyMap())

    private fun decodePeriods(json: String): List<LauncherIconPeriod>? = runCatching {
        val array = JSONArray(json)
        if (array.length() > LauncherIconCalendar.themes.size) return@runCatching null
        val rows = (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            mapOf("theme" to item.getString("theme"), "startDate" to item.getString("startDate"), "endDate" to item.getString("endDate"))
        }
        LauncherIconCalendar.read(rows)
    }.getOrNull()

    private fun encodePeriods(periods: List<LauncherIconPeriod>): String = JSONArray().apply {
        periods.forEach { p ->
            put(JSONObject().put("theme", p.theme).put("startDate", p.startDate).put("endDate", p.endDate))
        }
    }.toString()

    private fun applyRemoteIcon(context: Context, settings: RemoteLauncherIconSettings, persist: Boolean): Boolean {
        val selectedIcon = activeTheme(settings)
        val selectedAlias = aliasFor(selectedIcon, settings)
        val recoveryAlias = currentSingleEnabledAlias(context) ?: aliases.getValue(DEFAULT_ICON)
        return try {
            if (currentSingleEnabledAlias(context) != selectedAlias) setOnlyAliasEnabled(context, selectedAlias)
            if (!verifyIconState(context, selectedAlias)) {
                Log.e(TAG, "Estado de launcher inválido após aplicar $selectedIcon")
                saveLastResult(context, "FALHA: aliases não ficaram consistentes", selectedAlias, "aliases habilitados=${enabledAliases(context)}")
                restoreSingleAlias(context, recoveryAlias)
                false
            } else {
                saveLastResult(context, "OK", selectedAlias, null)
                if (persist && isValidContract(settings)) context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(SAVED_THEME, normalizeRemoteTheme(settings.theme))
                    .putString(SAVED_START, settings.startDate)
                    .putString(SAVED_END, settings.endDate)
                    .putLong(SAVED_REVISION, settings.revision)
                    .putString(SAVED_CALENDAR_ENABLED, settings.calendarEnabled?.toString())
                    .putString(SAVED_CALENDAR, settings.calendarPeriods?.let(::encodePeriods))
                    .putString(SAVED_FITS, JSONObject(settings.fits.mapValues { it.value.wire }).toString())
                    .apply()
                true
            }
        } catch (exception: Exception) {
            Log.e(TAG, "Não foi possível aplicar o ícone $selectedIcon", exception)
            saveLastResult(context, "FALHA: exceção", selectedAlias, exception.javaClass.simpleName + ": " + (exception.message ?: "sem mensagem"))
            restoreSingleAlias(context, recoveryAlias)
            false
        }
    }

    private fun saveLastResult(context: Context, result: String, alias: String, error: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(LAST_RESULT, result)
            .putString(LAST_ALIAS, alias)
            .putString(LAST_ERROR, error ?: "-")
            .apply()
    }

    private fun activeTheme(settings: RemoteLauncherIconSettings): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return if (settings.calendarEnabled != true && settings.startDate == null && settings.endDate == null)
                normalizeRemoteTheme(settings.theme) else DEFAULT_ICON
        }
        val calendar = { LauncherIconCalendar.active(LauncherIconCalendar.today(), settings.calendarPeriods) }
        if (settings.calendarEnabled == true) return calendar()
        val manual = manualTheme(settings)
        if (settings.calendarEnabled == false) return manual ?: LauncherIconCalendar.FALLBACK
        // Existing seasonal/manual selections retain priority until their end date.
        return manual?.takeUnless { it == DEFAULT_ICON } ?: calendar()
    }

    private fun manualTheme(settings: RemoteLauncherIconSettings): String? {
        val theme = normalizeRemoteTheme(settings.theme)
        val start = parseDate(settings.startDate)
        val end = parseDate(settings.endDate)
        if (settings.startDate != null && start == null || settings.endDate != null && end == null) return null
        val today = LocalDate.now()
        if (start != null && today.isBefore(start)) return null
        if (end != null && today.isAfter(end)) return null
        if (start != null && end != null && end.isBefore(start)) return null
        return theme
    }

    private fun normalizeRemoteTheme(value: String?): String = value?.trim()?.lowercase()?.takeIf {
        it in setOf("multicolor", "multicolor_glass", "christmas", "new_year", "summer", "carnival", "fathers_day", "mothers_day", "easter", "sao_joao")
    } ?: DEFAULT_ICON

    private fun isValidContract(settings: RemoteLauncherIconSettings): Boolean {
        if (settings.calendarPeriods?.let { !LauncherIconCalendar.isValid(it) } == true) return false
        if (settings.calendarEnabled == true) return true
        val normalizedTheme = settings.theme.trim().lowercase()
        if (normalizedTheme !in setOf("multicolor", "multicolor_glass", "christmas", "new_year", "summer", "carnival", "fathers_day", "mothers_day", "easter", "sao_joao")) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val start = parseDate(settings.startDate)
        val end = parseDate(settings.endDate)
        if (settings.startDate != null && start == null || settings.endDate != null && end == null) return false
        return start == null || end == null || !end.isBefore(start)
    }

    private fun parseDate(value: String?): LocalDate? = value?.trim()?.takeIf { it.isNotBlank() }?.let {
        try { LocalDate.parse(it) } catch (_: DateTimeParseException) { null }
    }

    private fun setOnlyAliasEnabled(context: Context, enabledAlias: String) {
        val packageManager = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val enabledStates = managedAliases.map { aliasName ->
                PackageManager.ComponentEnabledSetting(
                    componentName(context, aliasName),
                    if (aliasName == enabledAlias) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            packageManager.setComponentEnabledSettings(enabledStates)
            return
        }
        // On older Android enable the destination first so a failure cannot leave no entry.
        packageManager.setComponentEnabledSetting(componentName(context, enabledAlias), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        enabledAliases(context).filter { it != enabledAlias }.forEach { aliasName ->
            packageManager.setComponentEnabledSetting(componentName(context, aliasName), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }

    private fun restoreSingleAlias(context: Context, preferredAlias: String) {
        runCatching { setOnlyAliasEnabled(context, preferredAlias) }
            .onFailure { Log.e(TAG, "Não foi possível restaurar o ícone original", it) }
    }

    private fun currentSingleEnabledAlias(context: Context): String? = enabledAliases(context).singleOrNull()

    private fun verifyIconState(context: Context, expectedAlias: String): Boolean {
        val enabled = enabledAliases(context)
        return enabled.size == 1 && enabled.single() == expectedAlias
    }

    private fun enabledAliases(context: Context): List<String> {
        val packageManager = context.packageManager
        val defaultAlias = aliases.getValue(DEFAULT_ICON)
        return managedAliases.filter { aliasName ->
            when (packageManager.getComponentEnabledSetting(componentName(context, aliasName))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> aliasName == defaultAlias
                else -> false
            }
        }
    }

    private fun componentName(context: Context, aliasName: String) =
        ComponentName(context.packageName, "$MANIFEST_NAMESPACE.$aliasName")
}
