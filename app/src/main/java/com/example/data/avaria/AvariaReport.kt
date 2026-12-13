package com.example.data.avaria

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val avariaUnits = listOf("kg", "un")

internal fun canUseAvariaCft(signedIn: Boolean, role: String, uid: String?): Boolean =
    signedIn && role == "mestre" && !uid.isNullOrBlank()

internal fun avariaToday(): String = SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(Date())

internal fun validAvariaDate(value: String): Boolean {
    if (!value.matches(Regex("[0-9]{2}/[0-9]{2}/20[0-9]{2}"))) return false
    return SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).apply { isLenient = false }.parseSafely(value)
}

private fun SimpleDateFormat.parseSafely(value: String) =
    try { parse(value) != null } catch (_: java.text.ParseException) { false }

internal data class AvariaScaleLabel(val productCode: String, val expiry: String?)

internal fun parseAvariaScaleLabel(raw: String, isCode128: Boolean): AvariaScaleLabel? {
    // Pilot allowlist: only the sample-matching 22-prefixed Code 128 profile. A plain EAN
    // or an unknown layout is not a scale-label match, even if the length fits.
    if (!isCode128 || !raw.matches(Regex("22[0-9]{17}0"))) return null
    val checksum = raw.take(12).mapIndexed { index, digit ->
        digit.digitToInt() * if (index % 2 == 0) 1 else 3
    }.sum()
    if ((10 - checksum % 10) % 10 != raw[12].digitToInt()) return null
    val encoded = raw.substring(13, 19)
    val expiry = if (encoded == "000000") null else
        "${encoded.take(2)}/${encoded.substring(2, 4)}/20${encoded.takeLast(2)}"
            .takeIf(::validAvariaDate) ?: return null
    // The digits following the product code are not a known weight field.
    return AvariaScaleLabel(raw.substring(1, 7), expiry)
}

internal fun parseAvariaAmount(raw: String, unit: String): Long? {
    val value = raw.trim()
    return when (unit) {
        "kg" -> {
            if (!value.matches(Regex("[0-9]{1,6}([,.][0-9]{1,3})?"))) return null
            value.replace(',', '.').toBigDecimal().movePointRight(3).longValueExact()
        }
        "un" -> if (value.matches(Regex("[0-9]{1,9}"))) value.toLong() else return null
        else -> return null
    }.takeIf { it > 0 }
}

internal fun formatAvariaAmount(amount: Long, unit: String): String =
    if (unit == "kg") "${amount / 1000},${(amount % 1000).toString().padStart(3, '0')} kg"
    else "$amount un"

internal data class AvariaEntry(
    val code: String,
    val name: String,
    val expiry: String?,
    val unit: String,
    val amount: Long,
    val manual: Boolean,
    val manufactured: String? = null,
    val lot: String? = null
)

internal data class AvariaGroupKey(val code: String, val expiry: String?, val unit: String)
internal data class AvariaLine(val key: AvariaGroupKey, val name: String, val total: Long, val manual: Boolean)

internal data class AvariaReport(
    val id: String,
    val day: String,
    val store: String,
    val sector: String,
    val entries: List<AvariaEntry> = emptyList(),
    val finalized: Boolean = false,
    val revision: Int = 1,
    val replacesId: String? = null
) {
    val control: String get() = avariaControl(id)
    val replacementLabel: String? get() = replacesId?.let {
        "Revisão $revision • Substitui o controle ${avariaControl(it)}"
    }

    fun correctedDraft(newId: String): AvariaReport {
        require(finalized && newId != id)
        return copy(id = newId, finalized = false, revision = revision + 1, replacesId = id)
    }

    fun lines(): List<AvariaLine> = entries.groupBy { AvariaGroupKey(it.code, it.expiry, it.unit) }
        .map { (key, amounts) ->
            val label = amounts.lastOrNull { !it.manual } ?: amounts.last()
            AvariaLine(key, label.name, amounts.sumOf { it.amount }, amounts.all { it.manual })
        }
}

internal fun avariaControl(id: String): String = id.takeLast(12)

internal fun newAvariaId(): String = "${System.currentTimeMillis()}-${java.util.UUID.randomUUID()}"

/** A draft does not supersede the last finalized report. Follow finalized revisions only. */
internal fun latestFinalizedAvariaCorrection(
    sourceId: String?, corrections: Map<String, AvariaReport>
): AvariaReport? {
    var latest: AvariaReport? = null
    val visited = mutableSetOf<String>()
    var id = sourceId
    while (id != null && visited.add(id)) {
        val next = corrections[id]?.takeIf { it.finalized && it.id !in visited } ?: break
        latest = next
        id = next.id
    }
    return latest
}
