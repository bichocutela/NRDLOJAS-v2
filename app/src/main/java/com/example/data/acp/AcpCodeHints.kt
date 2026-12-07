package com.example.data.acp

import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal data class AcpCodeHint(
    val code: String,
    val barcode: String,
    val description: String,
    val imageUrl: String? = null
) {
    fun asProduct() = AcpProduct(
        id = "hint:$code:$barcode", code = code, barcode = barcode, description = description,
        value = null, previousValue = null, clubValue = null, wholesaleValue = null, wholesaleQuantity = null,
        quantityTake = null, quantityPay = null, cashback = null, cashbackValue = null, secondUnitDiscount = null,
        unitLimitPerCPF = null, unit = null, categories = emptyList(), imageUrl = imageUrl
    )
}

/** Only identities seen in successful price queries; no prices or second network scan. */
internal class AcpKnownCodes {
    private val entries = linkedMapOf<Pair<String, String>, AcpCodeHint>()

    @Synchronized
    fun remember(root: JSONObject) {
        val products = root.optJSONArray("items") ?: return
        for (index in 0 until products.length()) {
            val item = products.optJSONObject(index) ?: continue
            fun text(name: String) = if (item.isNull(name)) "" else item.optString(name).trim()
            val code = text("code")
            val barcode = text("barCode")
            val description = text("description")
            if ((code.isEmpty() && barcode.isEmpty()) || description.isBlank()) continue
            val key = code to barcode
            entries.remove(key)
            entries[key] = AcpCodeHint(code, barcode, description)
            if (entries.size > 3_000) entries.remove(entries.keys.first())
        }
    }

    @Synchronized fun values(): List<AcpCodeHint> = entries.values.toList()
    @Synchronized fun clear() { entries.clear() }
}

private fun codeRank(value: String, query: String): Int {
    val digits = value.trim()
    if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return Int.MAX_VALUE
    return when {
        digits == query -> 0
        digits.startsWith(query) -> 1
        digits.endsWith(query) -> 2
        digits.contains(query) -> 3
        else -> Int.MAX_VALUE
    }
}

private fun AcpCodeHint.rank(query: String): Int = minOf(codeRank(code, query), codeRank(barcode, query))

internal fun matchingAcpCodeHints(
    query: String, found: List<AcpProduct>, known: List<AcpCodeHint>, local: List<AcpCodeHint>
): List<AcpCodeHint> {
    if (query.isEmpty() || query.any { it !in '0'..'9' }) return emptyList()
    val exact: (AcpProduct) -> Boolean = { it.code == query || it.barcode == query }
    if (found.any(exact)) return emptyList()
    val coveredCodes = (found.map { it.code } + known.map { it.code }).filter { it.isNotBlank() }.toSet()
    val foundIds = found.map { it.code to it.barcode }.toSet()
    return (known + local.filter { it.code !in coveredCodes })
        .asSequence()
        .filter { it.rank(query) != Int.MAX_VALUE && (it.code to it.barcode) !in foundIds }
        .distinctBy { it.code to it.barcode }
        .sortedWith(compareBy<AcpCodeHint> { it.rank(query) }.thenBy { normalizeAcpSearchText(it.description) }
            .thenBy { it.code }.thenBy { it.barcode })
        .take(20)
        .toList()
}

internal suspend fun AcpProductPage.withMatchingCodeHints(api: AcpApi, query: String): AcpProductPage {
    if (query.length !in 1..14 || query.any { it !in '0'..'9' }) return this
    val matching = items.map { item -> item to minOf(codeRank(item.code, query), codeRank(item.barcode, query)) }
        .filter { it.second != Int.MAX_VALUE }.sortedBy { it.second }.map { it.first }
    if (pageIndex != 0 || matching.any { it.code == query || it.barcode == query }) return copy(items = matching)
    val local = try { api.lookupLocalCodes(query) }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { emptyList() }
    return copy(items = matching, codeHints = matchingAcpCodeHints(query, matching, api.knownCodes.values(), local))
}
