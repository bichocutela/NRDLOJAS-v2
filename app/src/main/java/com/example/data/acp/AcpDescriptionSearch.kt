package com.example.data.acp

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.text.Normalizer
import java.util.Locale

internal data class AcpDescriptionSearchSnapshot(
    val query: String, val categoryId: String?, val items: List<AcpProduct>,
    val queriedAtMillis: Long, val provider: String?
)

internal fun List<AcpProduct>.orderedSearchMatches(query: String): List<AcpProduct> =
    filter { it.matchesAcpSearch(query) }.sortedWith(
        compareBy<AcpProduct> { Normalizer.normalize(it.description, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT) }
            .thenBy { it.code }.thenBy { it.barcode }.thenBy { it.id }
    )

internal fun AcpDescriptionSearchSnapshot.page(index: Int): AcpProductPage {
    val pages = (items.size + 19) / 20
    val current = index.coerceIn(0, (pages - 1).coerceAtLeast(0))
    return AcpProductPage(items.drop(current * 20).take(20), current, pages, items.size, queriedAtMillis)
}

/** Read only the filtered query, then filter/order before splitting the local pages. */
internal suspend fun AcpApi.descriptionSearch(query: String, category: AcpCategory?, page: Int, fresh: Boolean): AcpProductPage {
    val cached = descriptionSearchSnapshot
    if (!fresh && cached != null && cached.query == query && cached.categoryId == category?.id &&
        (page > 0 || System.currentTimeMillis() - cached.queriedAtMillis in 0L..60_000L)) {
        confirmAccess()
        return cached.page(page)
    }
    val request = acpSearchRequest(query)
    val upstreamQuery = request.query
    if (upstreamQuery.isBlank()) throw AcpFailure("Digite uma palavra, código ou código de barras para pesquisar.")
    descriptionSearchSnapshot = null // Release the previous query before collecting its replacement.
    val seeds = listOf(upstreamQuery) + if (request.qualifiers.isNotEmpty() && upstreamQuery.length > 4)
        listOf(upstreamQuery.take(4)) else emptyList()
    // The shorter seed is a fallback for providers that do not ignore accents.
    // It is never shown directly: both the full product and qualifier are still checked.
    for ((attempt, seed) in seeds.withIndex()) {
        val snapshot = loadDescriptionMatches(query, request, seed, category)
        if (snapshot.items.isNotEmpty() || attempt == seeds.lastIndex) {
            descriptionSearchSnapshot = snapshot
            return snapshot.page(page)
        }
    }
    error("Missing description seed")
}

private suspend fun AcpApi.loadDescriptionMatches(
    query: String, request: AcpSearchRequest, seed: String, category: AcpCategory?
): AcpDescriptionSearchSnapshot {
    val parameters = buildList {
        add("description" to seed)
        add("pageSize" to "250")
        category?.let { add("productCategoryIds" to it.id) }
    }
    val products = mutableListOf<AcpProduct>()
    var receivedCount = 0
    val ids = mutableSetOf<String>()
    var total: Int? = null
    var source: String? = null
    val queriedAt = System.currentTimeMillis()
    for (index in 0 until 40) {
        currentCoroutineContext().ensureActive()
        val root = getFresh("Product/all", parameters + ("pageIndex" to index.toString()))
        val result = AcpProductParser.page(root, index)
        val provider = root.optString("nrdProvider").takeIf { it.isNotBlank() }
        if (index == 0) { total = result.totalCount; source = provider }
        if (result.pageIndex != index || result.totalCount != total || provider != source ||
            result.items.any { !ids.add(it.id) }) {
            throw AcpFailure("O catálogo mudou durante a pesquisa. Pesquise novamente para atualizar a lista.")
        }
        receivedCount += result.items.size
        products += result.items.filter { it.matchesAcpSearch(request) }
        if (index + 1 >= result.totalPages) {
            if (receivedCount != total) throw AcpFailure("A ACP retornou uma pesquisa incompleta. Tente novamente.")
            currentCoroutineContext().ensureActive()
            return AcpDescriptionSearchSnapshot(query, category?.id, products.orderedSearchMatches(query), queriedAt, source)
        }
        if (result.items.isEmpty()) throw AcpFailure("A ACP retornou uma página incompleta. Tente novamente.")
    }
    throw AcpFailure("A pesquisa tem mais de 10.000 produtos. Acrescente outra palavra ou use # para refinar.")
}
