package com.example.data.acp

internal const val CAMPAIGN_PRODUCTS_PER_PAGE = 40

internal data class CampaignProductPage<T>(
    val rows: List<T>,
    val index: Int,
    val pageCount: Int,
    val first: Int,
    val last: Int,
    val total: Int
)

internal fun <T> campaignProductPage(rows: List<T>, requestedIndex: Int): CampaignProductPage<T> {
    val limit = CAMPAIGN_PRODUCTS_PER_PAGE
    val count = if (rows.isEmpty()) 1 else (rows.size - 1) / limit + 1
    val index = requestedIndex.coerceIn(0, count - 1)
    val offset = index * limit
    val end = offset + minOf(rows.size - offset, limit)
    return CampaignProductPage(
        rows.subList(offset, end), index, count,
        if (rows.isEmpty()) 0 else offset + 1,
        end,
        rows.size
    )
}

/** Called only after a recognized horizontal gesture; preserve vertical scrolling and boundaries. */
internal fun campaignPageAfterSwipe(index: Int, pageCount: Int, horizontalPx: Float, thresholdPx: Float): Int {
    if (pageCount <= 1 || thresholdPx <= 0f) return 0
    val delta = when {
        horizontalPx <= -thresholdPx -> 1
        horizontalPx >= thresholdPx -> -1
        else -> 0
    }
    return (index.coerceIn(0, pageCount - 1) + delta).coerceIn(0, pageCount - 1)
}
