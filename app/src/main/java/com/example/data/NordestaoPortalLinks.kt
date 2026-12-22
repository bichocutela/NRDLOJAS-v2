package com.example.data

/** Official consumer-portal routes only. No personal or integration credentials. */
internal object NordestaoPortalLinks {
    const val origin = "https://pravoce.nordestao.com.br"
    const val showcase = "$origin/showcase"
    private val offerIdPattern = Regex("([1-9][0-9]{0,15}):([1-9][0-9]{0,15})")
    private const val maxSafeId = 9_007_199_254_740_991L

    fun offer(offerId: String): String? {
        val (campaign, item) = offerIdPattern.matchEntire(offerId)?.destructured ?: return null
        if (campaign.toLongOrNull()?.let { it in 1..maxSafeId } != true ||
            item.toLongOrNull()?.let { it in 1..maxSafeId } != true) return null
        return "$origin/promotion/detail/$campaign/$item"
    }
    /** Reject arbitrary hosts, userinfo, alternate ports and non-TLS main-frame navigation. */
    fun isTrusted(url: String): Boolean = runCatching {
        val uri = java.net.URI(url)
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("pravoce.nordestao.com.br", ignoreCase = true) &&
            uri.rawUserInfo == null && (uri.port == -1 || uri.port == 443)
    }.getOrDefault(false)

}
