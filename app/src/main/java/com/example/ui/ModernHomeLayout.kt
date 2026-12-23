package com.example.ui

/** Use available space, not device brands or orientation. Larger lettering gets
 * fewer columns, so every category remains reachable with a full label. */
internal fun modernHomeCategoryColumns(widthDp: Int, fontScale: Float): Int {
    val effectiveWidth = widthDp / fontScale.coerceAtLeast(1f)
    return when {
        effectiveWidth >= 760 -> 6
        effectiveWidth >= 328 -> 3
        effectiveWidth >= 220 -> 2
        else -> 1
    }
}

/** Width is the measured Home container, including the scroll-row padding. */
internal fun modernHomeCardWidth(widthDp: Int, fontScale: Float, largeText: Boolean): Int {
    val inner = (widthDp - 32).coerceAtLeast(1)
    val count = if (!largeText && fontScale <= 1.12f && inner >= 350) 3 else 2
    val desired = (inner - (count - 1) * 8) / count
    return desired.coerceIn(minOf(144.takeIf { count == 2 } ?: 110, inner), minOf(184, inner))
}

/** A two-pane catalog should not crowd a short window or a narrow split screen. */
internal fun useAdaptiveCatalogPanes(widthDp: Int, heightDp: Int): Boolean =
    widthDp >= 840 && heightDp >= 240
