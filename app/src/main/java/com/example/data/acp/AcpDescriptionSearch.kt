package com.example.data.acp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.text.Normalizer
import java.util.Locale

internal data class AcpDescriptionSearchSnapshot(
    val query: String, val categoryId: String?, val items: List<AcpProduct>,
    val queriedAtMillis: Long, val provider: String?, val partial: Boolean = false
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
    return AcpProductPage(items.drop(current * 20).take(20), current, pages, items.size, queriedAtMillis, partial = partial)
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
    if ('#' !in query && request.qualifiers.isEmpty()) {
        val snapshot = collectAccentDescription(query, request, category, preview = false)
        descriptionSearchSnapshot = snapshot
        return snapshot.page(page)
    }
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


/** A fixed set of Portuguese spellings derived only from the folded query.
 * Pick the longest searchable anchor with at most ten variants and check the
 * full normalized name locally, including existing size and token matching. */
private val portugueseSearchForms = mapOf(
    'a' to "aáàâã", 'e' to "eéê", 'i' to "ií", 'o' to "oóôõ", 'u' to "uúü", 'c' to "cç"
)

internal fun acpDescriptionSeeds(raw: String): List<String> {
    val key = normalizeAcpSearchText(raw)
    if (key.isBlank()) return emptyList()
    var best = ""
    var variants = Int.MAX_VALUE
    for (word in key.split(' ')) {
        for (start in word.indices) {
            var count = 1
            for (end in start until word.length) {
                count *= portugueseSearchForms[word[end]]?.length ?: 1
                if (count > 10) break
                val length = end - start + 1
                if (length > best.length || (length == best.length && count < variants)) {
                    best = word.substring(start, end + 1)
                    variants = count
                }
            }
        }
    }
    var seeds = listOf("")
    for (letter in best) {
        seeds = seeds.flatMap { prefix -> (portugueseSearchForms[letter] ?: letter.toString()).map { prefix + it } }
    }
    return (listOf(key) + seeds.filter { it.isNotBlank() }).distinct()
}

private data class AcpAccentSeedPlan(
    val seed: String, var next: Int = 0, var pages: Int = 1, var total: Int? = null,
    var received: Int = 0, val ids: MutableSet<String> = mutableSetOf()
)

/** Bounded round-robin: collect the first page of each spelling before
 * deeper pages so a broad match cannot starve the other spelling. */
internal suspend fun AcpApi.collectAccentDescription(
    query: String, request: AcpSearchRequest, category: AcpCategory?, preview: Boolean
): AcpDescriptionSearchSnapshot {
    val plans = acpDescriptionSeeds(request.query).map { AcpAccentSeedPlan(it) }
    val budget = if (preview) (if (request.query.length <= 3) 1 else 6) else 40
    val size = 250
    val found = linkedMapOf<Triple<String, String, String>, AcpProduct>()
    var reads = 0
    var stopped = false
    var provider: String? = null
    val queriedAt = System.currentTimeMillis()
    while (!stopped && reads < budget && plans.any { it.next < it.pages }) {
        for (plan in plans) {
            if (reads >= budget) break
            if (plan.next >= plan.pages) continue
            currentCoroutineContext().ensureActive()
            val index = plan.next
            val parameters = buildList {
                add("description" to plan.seed)
                add("pageSize" to size.toString())
                category?.let { add("productCategoryIds" to it.id) }
                add("pageIndex" to index.toString())
            }
            val root = try {
                if (preview) get("Product/all", parameters) else getFresh("Product/all", parameters)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (denied: AcpUnauthorized) {
                throw denied
            } catch (failure: java.io.IOException) {
                if (reads == 0) throw failure
                stopped = true
                break // Keep confirmed rows; do not retry a failed alternative.
            }
            val result = AcpProductParser.page(root, index)
            val source = root.optString("nrdProvider").takeIf { it.isNotBlank() }
            if (reads == 0) provider = source
            if (plan.total == null) {
                plan.total = result.totalCount
                plan.pages = result.totalPages.coerceAtLeast(1)
            }
            if (provider != source || result.pageIndex != index || result.totalCount != plan.total ||
                result.totalPages.coerceAtLeast(1) != plan.pages ||
                result.items.any { !plan.ids.add(it.id) }) {
                throw AcpFailure("O catálogo mudou durante a pesquisa. Pesquise novamente para atualizar a lista.")
            }
            plan.received += result.items.size
            plan.next++
            reads++
            if ((plan.next >= plan.pages && plan.received != plan.total) ||
                (plan.next < plan.pages && result.items.isEmpty())) {
                throw AcpFailure("A ACP retornou uma pesquisa incompleta. Tente novamente.")
            }
            for (item in result.items) {
                if (!item.matchesAcpSearch(request)) continue
                val key = Triple(item.code, item.barcode, if (item.code.isBlank() && item.barcode.isBlank()) item.id else "")
                if (key !in found) found[key] = item
            }
        }
    }
    currentCoroutineContext().ensureActive()
    val partial = stopped || plans.any { it.next < it.pages }
    return AcpDescriptionSearchSnapshot(query, category?.id, found.values.toList().orderedSearchMatches(query), queriedAt, provider, partial)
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
