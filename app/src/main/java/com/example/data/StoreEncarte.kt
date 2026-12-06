package com.example.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class StoreEncarte(val id: Long, val name: String, val startDate: String, val endDate: String,
    val pdf: String, val image: String) {
    private fun parse(value: String): Long? {
        if (!timestamp.matches(value)) return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply {
                timeZone = TimeZone.getTimeZone("America/Fortaleza"); isLenient = false
            }.parse(value.substring(0, 19))?.time?.plus(
                value.substringAfter('.', "").take(3).padEnd(3, '0').toLong(),
            )
        }.getOrNull()
    }

    internal fun expiresAt(): Long? = parse(endDate)

    fun isActive(now: Long = System.currentTimeMillis()): Boolean {
        val start = parse(startDate) ?: return false
        val end = expiresAt() ?: return false
        return now in start..end
    }
    private companion object {
        val timestamp = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]+)?")
    }

    val validity: String get() = "${startDate.substring(8, 10)}/${startDate.substring(5, 7)} a ${endDate.substring(8, 10)}/${endDate.substring(5, 7)}"
}

/** The latest authoritative list is replaced only by a successful response. */
internal data class EncartesSnapshot(
    private val lastGood: List<StoreEncarte> = emptyList(),
    val isStale: Boolean = false,
) {
    fun fromCache(cached: List<StoreEncarte>) =
        if (cached.isEmpty()) this else EncartesSnapshot(cached, isStale = true)

    fun onSuccess(fresh: List<StoreEncarte>) = EncartesSnapshot(fresh)

    fun onFailure() = copy(isStale = true)

    fun activeAt(now: Long): List<StoreEncarte> = lastGood.filter { it.isActive(now) }

    fun millisUntilNextExpiry(now: Long): Long? = activeAt(now)
        .mapNotNull { it.expiresAt() }
        .minOrNull()
        ?.let { it - now + 1 }
}
