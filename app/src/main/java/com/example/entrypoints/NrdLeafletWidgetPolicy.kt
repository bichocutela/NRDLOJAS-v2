package com.example.entrypoints

import com.example.data.StoreEncarte
import java.net.URI
import java.util.Locale

/** A launcher can retain a widget bitmap outside our process, so VIP permissions are never enough. */
internal object NrdLeafletWidgetPolicy {
    fun mayShowCover(serverConfirmed: Boolean, fields: Map<String, Any?>?): Boolean {
        if (!serverConfirmed || fields == null) return false
        val tabs = fields["tabAudience"] as? Map<*, *>
        return fields["publicAccess"] == true || tabs?.get("flyers") == "all"
    }

    fun coverUrl(raw: String): String? = runCatching {
        val uri = URI(raw)
        raw.takeIf {
            uri.scheme == "https" && uri.host == "datalakeidever.blob.core.windows.net" &&
                uri.port == -1 && uri.userInfo == null &&
                listOf(".png", ".jpg", ".jpeg", ".webp").any { uri.path.lowercase(Locale.ROOT).endsWith(it) }
        }
    }.getOrNull()

    data class Edition(val cover: StoreEncarte, val additionalCount: Int)

    fun select(editions: List<StoreEncarte>, now: Long): Edition? {
        val available = editions.filter { it.id > 0 && it.isActive(now) && coverUrl(it.image) != null }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<StoreEncarte> { it.startDate }.thenBy { it.id })
        return available.firstOrNull()?.let { Edition(it, available.size - 1) }
    }
}
