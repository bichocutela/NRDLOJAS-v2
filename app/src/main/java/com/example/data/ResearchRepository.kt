package com.example.data

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * Pesquisas pessoais: visitante mantém registros locais. Conta autenticada possui
 * armazenamento isolado e merge por dia/campo. A base antiga sem dono comprovado
 * permanece no visitante até importação explícita.
 */
class ResearchRepository(context: Context, private val ownerUid: String? = null) {
    private val preferences = context.applicationContext.getSharedPreferences("research_tracking", Context.MODE_PRIVATE)
    private val cloud = ownerUid?.let { uid ->
        PersonalProfileSync(context, uid, "research") { field, value ->
            when (field) {
                "goal", "absences" -> value.toIntOrNull()?.let { it >= 0 } == true
                "reminder_enabled" -> value == "true" || value == "false"
                "reminder_text" -> value.length <= 160
                else -> Regex("day_[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(field) &&
                    value.toIntOrNull()?.let { it in 0..99999 } == true
            }
        }
    }

    fun values(year: Int, month: Int): Map<Int, Int> {
        val account = cloud
        if (account != null) {
            val prefix = String.format(Locale.ROOT, "day_%04d-%02d-", year, month)
            return account.fields().mapNotNull { (field, item) ->
                if (!field.startsWith(prefix)) return@mapNotNull null
                val day = field.removePrefix(prefix).toIntOrNull() ?: return@mapNotNull null
                val amount = item.value.toIntOrNull() ?: return@mapNotNull null
                if (day in 1..31 && amount > 0) day to amount else null
            }.toMap()
        }
        return localValues(key(year, month))
    }

    private fun localValues(key: String): Map<Int, Int> {
        val json = preferences.getString(key, null) ?: return emptyMap()
        val result = mutableMapOf<Int, Int>()
        runCatching {
            val objectJson = JSONObject(json)
            objectJson.keys().forEach { day ->
                val value = objectJson.optInt(day, 0)
                val date = day.toIntOrNull()
                if (value > 0 && date != null && date in 1..31) result[date] = value
            }
        }
        return result
    }

    fun save(year: Int, month: Int, day: Int, amount: Int) {
        require(year in 1900..9999 && month in 1..12 && day in 1..java.util.GregorianCalendar(year, month - 1, 1).getActualMaximum(java.util.Calendar.DAY_OF_MONTH))
        val account = cloud
        if (account != null) {
            account.write(String.format(Locale.ROOT, "day_%04d-%02d-%02d", year, month, day), amount.coerceIn(0, 99999).toString())
            return
        }
        val values = values(year, month).toMutableMap()
        if (amount > 0) values[day] = amount else values.remove(day)
        val json = JSONObject().apply { values.forEach { (date, count) -> put(date.toString(), count) } }
        preferences.edit().putString(key(year, month), json.toString()).apply()
    }

    fun goal(): Int = if (cloud != null) cloud.value("goal")?.toIntOrNull() ?: 0 else preferences.getInt("goal", 0)
    fun setGoal(value: Int) { val safe = value.coerceAtLeast(0); if (cloud != null) cloud.write("goal", safe.toString()) else preferences.edit().putInt("goal", safe).apply() }
    fun absences(): Int = if (cloud != null) cloud.value("absences")?.toIntOrNull() ?: 0 else preferences.getInt("absences", 0)
    fun setAbsences(value: Int) { val safe = value.coerceAtLeast(0); if (cloud != null) cloud.write("absences", safe.toString()) else preferences.edit().putInt("absences", safe).apply() }
    fun reminderEnabled(): Boolean = if (cloud != null) cloud.value("reminder_enabled") == "true" else preferences.getBoolean("reminder_enabled", false)
    fun setReminderEnabled(value: Boolean) { if (cloud != null) cloud.write("reminder_enabled", value.toString()) else preferences.edit().putBoolean("reminder_enabled", value).apply() }
    fun reminderText(): String = if (cloud != null) cloud.value("reminder_text").orEmpty() else preferences.getString("reminder_text", "") ?: ""
    fun setReminderText(value: String) { val safe = value.take(160); if (cloud != null) cloud.write("reminder_text", safe) else preferences.edit().putString("reminder_text", safe).apply() }

    fun hasLocalRecordsToImport(): Boolean = cloud != null && !preferences.getBoolean("imported_for_$ownerUid", false) &&
        (preferences.all.keys.any { it.startsWith("values_") && localValues(it).isNotEmpty() } ||
            listOf("goal", "absences", "reminder_enabled", "reminder_text").any(preferences::contains))

    /** User confirms ownership. Seed missing fields only, so remote records and deletions win. */
    fun importLocalRecords(): Boolean {
        val account = cloud ?: return false
        if (personalProfileAccountUid() != ownerUid) return false
        preferences.all.keys.filter { Regex("values_[0-9]{4}_[0-9]{2}").matches(it) }.forEach { key ->
            val prefix = key.removePrefix("values_").replace('_', '-')
            localValues(key).forEach { (day, amount) ->
                account.seed("day_$prefix-${day.toString().padStart(2, '0')}", amount.coerceIn(0, 99999).toString())
            }
        }
        if (preferences.contains("goal")) account.seed("goal", preferences.getInt("goal", 0).coerceAtLeast(0).toString())
        if (preferences.contains("absences")) account.seed("absences", preferences.getInt("absences", 0).coerceAtLeast(0).toString())
        if (preferences.contains("reminder_enabled")) account.seed("reminder_enabled", preferences.getBoolean("reminder_enabled", false).toString())
        if (preferences.contains("reminder_text")) account.seed("reminder_text", preferences.getString("reminder_text", "").orEmpty().take(160))
        preferences.edit().putBoolean("imported_for_$ownerUid", true).apply()
        return true
    }

    suspend fun sync(): Boolean = cloud?.sync() ?: false

    private fun key(year: Int, month: Int) = String.format(Locale.ROOT, "values_%04d_%02d", year, month)
}
