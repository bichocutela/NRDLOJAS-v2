package com.example.data

import android.content.Context
import org.json.JSONObject

/** Armazena as pesquisas somente no aparelho do usuário. */
class ResearchRepository(context: Context) {
    private val preferences = context.getSharedPreferences("research_tracking", Context.MODE_PRIVATE)

    fun values(year: Int, month: Int): Map<Int, Int> {
        val json = preferences.getString(key(year, month), null) ?: return emptyMap()
        val result = mutableMapOf<Int, Int>()
        runCatching {
            val objectJson = JSONObject(json)
            objectJson.keys().forEach { day ->
                val value = objectJson.optInt(day, 0)
                if (value > 0) result[day.toInt()] = value
            }
        }
        return result
    }

    fun save(year: Int, month: Int, day: Int, amount: Int) {
        val values = values(year, month).toMutableMap()
        if (amount > 0) values[day] = amount else values.remove(day)
        val json = JSONObject().apply { values.forEach { (date, count) -> put(date.toString(), count) } }
        preferences.edit().putString(key(year, month), json.toString()).apply()
    }

    fun goal(): Int = preferences.getInt("goal", 0)
    fun setGoal(value: Int) = preferences.edit().putInt("goal", value.coerceAtLeast(0)).apply()
    fun absences(): Int = preferences.getInt("absences", 0)
    fun setAbsences(value: Int) = preferences.edit().putInt("absences", value.coerceAtLeast(0)).apply()
    fun reminderEnabled(): Boolean = preferences.getBoolean("reminder_enabled", false)
    fun setReminderEnabled(value: Boolean) = preferences.edit().putBoolean("reminder_enabled", value).apply()
    fun reminderText(): String = preferences.getString("reminder_text", "") ?: ""
    fun setReminderText(value: String) = preferences.edit().putString("reminder_text", value.take(160)).apply()

    private fun key(year: Int, month: Int) = "values_%04d_%02d".format(year, month)
}
