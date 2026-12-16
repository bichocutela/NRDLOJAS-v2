package com.example.data.acp

/** The server writes a complete snapshot with a UTC millisecond timestamp. */
private val snapshotTimestamp = Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\.[0-9]{3}Z""")
private const val MAX_SEEN_CAMPAIGNS = 2_048

internal data class CampaignAlertDecision(val seen: List<String>, val newlyCurrent: List<String>)

internal fun isCampaignAlertSnapshotUsable(checkedAt: String?, stale: Boolean, previouslyCheckedAt: String?): Boolean =
    !stale && checkedAt != null && snapshotTimestamp.matches(checkedAt) &&
        (previouslyCheckedAt == null || checkedAt >= previouslyCheckedAt)

internal fun campaignAlertDecision(seen: List<String>?, currentKeys: List<String>): CampaignAlertDecision? {
    val current = currentKeys.distinct()
    if (current.size > MAX_SEEN_CAMPAIGNS) return null // Never publish an unreliable, truncated baseline.
    val previous = seen.orEmpty().toHashSet()
    val next = (seen.orEmpty().filterNot(current.toHashSet()::contains) + current).takeLast(MAX_SEEN_CAMPAIGNS)
    return CampaignAlertDecision(next, if (seen == null) emptyList() else current.filterNot(previous::contains))
}

/** Notification IDs live only in authenticated app memory; reject malformed external intents. */
internal fun validCampaignAlertId(id: String?): Boolean =
    id != null && id.length in 1..300 && id.any { !it.isWhitespace() } && id.none(Character::isISOControl)
