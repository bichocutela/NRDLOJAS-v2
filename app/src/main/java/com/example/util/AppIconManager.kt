package com.example.util

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import android.util.Log
import com.example.data.RemoteLauncherIconSettings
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
            expectedAlias = aliases[expectedTheme] ?: aliases.getValue(DEFAULT_ICON),
            enabledAliases = enabledAliases(context),
            componentStates = aliases.values.associateWith { aliasName ->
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

    /** Aplica o último agendamento válido mesmo quando o app estiver sem internet. */
    fun applyLastKnownRemoteIcon(context: Context): Boolean {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!preferences.contains(SAVED_THEME)) {
            Log.d(TAG, "Nenhum estado remoto salvo; aguardando leitura do Firestore")
            return false
        }
        return applyRemoteIcon(
            context,
            RemoteLauncherIconSettings(
                theme = preferences.getString(SAVED_THEME, DEFAULT_ICON) ?: DEFAULT_ICON,
                startDate = preferences.getString(SAVED_START, null),
                endDate = preferences.getString(SAVED_END, null)
            ),
            persist = false
        )
    }

    /** Aplica a configuração pública do Mestre; qualquer configuração inválida usa o original. */
    fun applyRemoteIcon(context: Context, settings: RemoteLauncherIconSettings): Boolean =
        applyRemoteIcon(context, settings, persist = true)

    private fun applyRemoteIcon(context: Context, settings: RemoteLauncherIconSettings, persist: Boolean): Boolean {
        val selectedIcon = activeTheme(settings)
        val selectedAlias = aliases[selectedIcon] ?: aliases.getValue(DEFAULT_ICON)
        val recoveryAlias = currentSingleEnabledAlias(context) ?: aliases.getValue(DEFAULT_ICON)
        return try {
            setOnlyAliasEnabled(context, selectedAlias)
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
        val theme = normalizeRemoteTheme(settings.theme)
        if (theme == DEFAULT_ICON) return DEFAULT_ICON
        val start = parseDate(settings.startDate)
        val end = parseDate(settings.endDate)
        if (settings.startDate != null && start == null || settings.endDate != null && end == null) return DEFAULT_ICON
        val today = LocalDate.now()
        if (start != null && today.isBefore(start)) return DEFAULT_ICON
        if (end != null && today.isAfter(end)) return DEFAULT_ICON
        if (start != null && end != null && end.isBefore(start)) return DEFAULT_ICON
        return theme
    }

    private fun normalizeRemoteTheme(value: String?): String = value?.trim()?.lowercase()?.takeIf {
        it in setOf("multicolor", "multicolor_glass", "christmas", "new_year", "summer", "carnival", "fathers_day", "mothers_day", "easter", "sao_joao")
    } ?: DEFAULT_ICON

    private fun isValidContract(settings: RemoteLauncherIconSettings): Boolean {
        val normalizedTheme = settings.theme.trim().lowercase()
        if (normalizedTheme !in setOf("multicolor", "multicolor_glass", "christmas", "new_year", "summer", "carnival", "fathers_day", "mothers_day", "easter", "sao_joao")) return false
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
            val enabledStates = aliases.values.map { aliasName ->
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
        aliases.values.forEach { aliasName ->
            packageManager.setComponentEnabledSetting(componentName(context, aliasName), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
        packageManager.setComponentEnabledSetting(componentName(context, enabledAlias), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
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
        return aliases.values.filter { aliasName ->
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
