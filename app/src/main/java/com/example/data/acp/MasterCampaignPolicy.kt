package com.example.data.acp

import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal enum class MasterCampaignPeriod(val label: String) {
    UPCOMING("Em breve"), CURRENT("Vigentes"), CLOSED("Encerradas"), REVIEW("Conferir datas")
}

private val isoDate = Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}""")
private val utc = TimeZone.getTimeZone("UTC")
internal val natalCampaignZone: TimeZone = TimeZone.getTimeZone("America/Fortaleza")

internal fun verifiedCampaignDate(value: String?): String? = value?.takeIf {
    isoDate.matches(it) && runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            isLenient = false
            timeZone = utc
        }.parse(it) != null
    }.getOrDefault(false)
}

internal fun natalCampaignDate(now: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        timeZone = natalCampaignZone
    }.format(Date(now))

internal fun campaignPeriod(
    startDate: String?, endDate: String?, today: String,
    archived: Boolean = false, active: Boolean? = null, status: String? = null
): MasterCampaignPeriod {
    val terminal = status?.trim()?.lowercase(Locale.ROOT) in setOf(
        "archived", "encerrada", "cancelada", "cancelled", "canceled",
        "ended", "expired", "concluída", "finalizada", "completed", "arquivada"
    )
    if (archived || terminal) return MasterCampaignPeriod.CLOSED
    val start = verifiedCampaignDate(startDate) ?: return MasterCampaignPeriod.REVIEW
    val end = verifiedCampaignDate(endDate) ?: return MasterCampaignPeriod.REVIEW
    if (start > end) return MasterCampaignPeriod.REVIEW
    return when {
        today > end -> MasterCampaignPeriod.CLOSED
        today < start -> MasterCampaignPeriod.UPCOMING
        active == false -> MasterCampaignPeriod.REVIEW
        else -> MasterCampaignPeriod.CURRENT
    }
}

internal fun exactMasterCampaignUid(email: String?, uid: String?): String? =
    uid?.takeIf { it.isNotBlank() && email?.trim()?.lowercase(Locale.ROOT) == "mestre@nrdlojas.com" }

private val rangeInCampaignTitle = Regex("""\b(\d{2}/\d{2})(?:/\d{4})?\s+(?:a|até)\s+(\d{2}/\d{2})(?:/\d{4})?\b""", RegexOption.IGNORE_CASE)

/** The title is checked for operator review only, never for classifying or dating a campaign. */
internal fun campaignTitleDateMismatch(title: String, start: String?, end: String?): Boolean {
    val range = rangeInCampaignTitle.find(title) ?: return false
    val startDate = verifiedCampaignDate(start) ?: return false
    val endDate = verifiedCampaignDate(end) ?: return false
    fun dayAndMonth(iso: String) = "${iso.substring(8)}/${iso.substring(5, 7)}"
    return range.groupValues[1] != dayAndMonth(startDate) || range.groupValues[2] != dayAndMonth(endDate)
}

internal enum class MasterCampaignSort(val label: String) {
    RECENT("Recentes primeiro"), OLD("Antigas primeiro"), FUTURE("Futuras: próximas primeiro")
}

internal fun compareCampaignDates(left: String?, right: String?, order: MasterCampaignSort): Int {
    val a = verifiedCampaignDate(left)
    val b = verifiedCampaignDate(right)
    return when {
        a == b -> 0
        a == null -> 1
        b == null -> -1
        order == MasterCampaignSort.RECENT -> b.compareTo(a)
        else -> a.compareTo(b)
    }
}

/** Brazilian Portuguese collation groups accent and case variants under the same base letter. */
internal fun <T> sortCampaignProductsByName(rows: Iterable<T>, name: (T) -> String): List<T> {
    val collator = Collator.getInstance(Locale.forLanguageTag("pt-BR")).apply {
        strength = Collator.PRIMARY
        decomposition = Collator.CANONICAL_DECOMPOSITION
    }
    return rows.sortedWith { a, b -> collator.compare(name(a), name(b)) }
}
