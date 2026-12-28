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
    val snapshot = collectAccentDescription(query, request, category, preview = false)
    descriptionSearchSnapshot = snapshot
    return snapshot.page(page)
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


/** Same prioritized seed set for brand#product and product#brand. Query both
 * groups instead of exhausting the first product name before trying the brand. */
internal fun acpHashSeeds(groups: List<String>): List<String> {
    val normalized = groups.map(::normalizeAcpSearchText).filter { it.isNotBlank() }.distinct().sorted()
    val lists = normalized.map(::acpDescriptionSeeds)
    val aliases = mapOf("kitkat" to listOf("kit kat"), "tiojoao" to listOf("tio joao", "tio joão"))
    return buildList {
        addAll(normalized)
        lists.forEach { list -> list.getOrNull(1)?.let { value -> add(value) } }
        for (group in normalized) {
            val compact = group.replace(" ", "")
            addAll(aliases[compact].orEmpty())
            if (' ' in group) add(compact) else if (group.length >= 6) add(group.take(4))
        }
        for (index in 1 until (lists.maxOfOrNull { it.size } ?: 0)) {
            lists.forEach { list -> list.getOrNull(index)?.let { value -> add(value) } }
        }
    }.distinct()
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
    val seeds = if (request.hashGroups.isNotEmpty()) acpHashSeeds(request.hashGroups) else acpDescriptionSeeds(request.query)
    val plans = seeds.map { AcpAccentSeedPlan(it) }
    val queryLength = if (request.hashGroups.isNotEmpty()) request.hashGroups.sumOf { it.length } else request.query.length
    val budget = if (preview) (if (queryLength <= 3) 1 else 6) else 40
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

