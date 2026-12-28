package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.text.Normalizer
import java.util.Locale

class ProductRepository(
    private val dao: ProductDao,
    private val dynamicTabDao: DynamicTabDao? = null,
    context: android.content.Context? = null
) {
    fun getAllTabs() = dynamicTabDao?.getAllTabs() ?: kotlinx.coroutines.flow.flowOf(emptyList())
    suspend fun insertTab(tab: DynamicTab) { dynamicTabDao?.insertTab(tab) }
    suspend fun updateTab(tab: DynamicTab) { dynamicTabDao?.updateTab(tab) }
    suspend fun deleteTab(tab: DynamicTab) { dynamicTabDao?.deleteTab(tab) }

    private val personal = context?.applicationContext?.let(::AccountCatalogActivity)
    val allProducts: Flow<List<Product>> = personal?.let { account ->
        combine(dao.getAllProducts(), account.snapshots) { products, snapshot -> account.project(products, snapshot) }
    } ?: dao.getAllProducts()
    val favorites: Flow<List<Product>> = allProducts.map { products -> products.filter { it.isFavorite }.sortedBy { it.name } }
    fun mostUsed(limit: Int): Flow<List<Product>> = dao.getMostUsed(limit)
    val history: Flow<List<Product>> = allProducts.map { products -> products.filter { it.lastSearchedAt > 0 }.sortedByDescending { it.lastSearchedAt }.take(10) }
    val productsCountByCategory: Flow<List<CategoryCount>> = dao.getAllProducts().map { products ->
        products
            .flatMap { product -> product.categoryNames().distinct().map { category -> category to product.code } }
            .groupingBy { it.first }
            .eachCount()
            .map { (category, count) -> CategoryCount(category, count) }
            .sortedByDescending { it.count }
    }
    val latestProductLocal = dao.getLatestProduct()

    fun searchProducts(query: String): Flow<List<Product>> =
        allProducts.map { products ->
            if (query.isBlank()) emptyList() else withContext(Dispatchers.Default) {
                rankProductsByRelevance(products, query)
            }
        }

    suspend fun getAllProductsSync() = dao.getAllProductsSync()
    suspend fun getProductByCodeSync(code: String) = dao.getProductByCodeSync(code)
    suspend fun cleanDuplicates() = dao.deleteDuplicates()
    suspend fun clearHistory(owner: String? = personalProfileAccountUid()) {
        if (personal != null && owner != personalProfileAccountUid()) return
        if (personal != null && owner != null) personal.clear(owner) else dao.clearHistory()
    }

    suspend fun syncPersonalActivity(owner: String) { personal?.sync(owner) }

    suspend fun hasLocalActivityToImport(owner: String): Boolean =
        personal?.canImport(owner) == true && dao.getAllProductsSync().any { it.isFavorite || it.lastSearchedAt > 0 }

    suspend fun importLocalActivity(owner: String) { personal?.importLocal(owner, dao.getAllProductsSync()) }

    suspend fun searchProductsSync(query: String): List<Product> {
        val raw = dao.getAllProductsSync()
        val products = personal?.project(raw, personal.snapshot()) ?: raw
        return if (query.isBlank()) products else withContext(Dispatchers.Default) {
            rankProductsByRelevance(products, query)
        }
    }

    fun getProductsByCategory(category: String): Flow<List<Product>> = allProducts.map { products ->
        products.filter { product -> product.categoryNames().any { it.equals(category, ignoreCase = true) } }
            .sortedBy { it.name }
    }

    fun searchProductsByCategory(category: String, query: String): Flow<List<Product>> =
        getProductsByCategory(category).map { products ->
            if (query.isBlank()) products else withContext(Dispatchers.Default) {
                rankProductsByRelevance(products, query)
            }
        }

    suspend fun toggleFavorite(product: Product, owner: String? = personalProfileAccountUid()) {
        if (personal != null && owner != personalProfileAccountUid()) return
        if (personal != null && owner != null) personal.toggle(owner, product.code)
        else dao.updateProduct(product.copy(isFavorite = !product.isFavorite))
    }

    suspend fun registerSearch(product: Product, owner: String? = personalProfileAccountUid()) {
        if (personal != null && owner != personalProfileAccountUid()) return
        if (personal != null && owner != null) {
            personal.record(owner, product.code)
            dao.incrementProductViewCount(product.code)
        } else dao.registerProductView(product.code, System.currentTimeMillis())
    }

    suspend fun updateGlobalUsageCount(code: String, searchCount: Int) {
        dao.updateGlobalUsageCount(code, searchCount)
    }

    suspend fun insertProducts(products: List<Product>) {
        val existingProducts = dao.getAllProductsSync().associateBy { it.code }
        val updatedProducts = mutableListOf<Product>()
        for (remote in products) {
            val local = existingProducts[remote.code]
            val memberships = when {
                remote.categoryMemberships.isNotBlank() -> remote.categoryMemberships
                local?.categoryMemberships?.isNotBlank() == true -> local.categoryMemberships
                else -> encodeProductCategories(listOfNotNull(remote.category.takeIf { it.isNotBlank() }))
            }
            updatedProducts += if (local != null) {
                remote.copy(
                    id = local.id,
                    isFavorite = local.isFavorite,
                    searchCount = local.searchCount,
                    lastSearchedAt = local.lastSearchedAt,
                    categoryMemberships = memberships
                )
            } else {
                remote.copy(categoryMemberships = memberships)
            }
        }
        dao.insertProducts(updatedProducts)
    }

    suspend fun deleteProduct(product: Product) {
        dao.deleteProduct(product)
    }

    suspend fun deleteProducts(products: List<Product>) {
        dao.deleteProducts(products)
    }

    suspend fun insertProduct(product: Product) {
        dao.insertProduct(product)
    }

    suspend fun updateProduct(product: Product) {
        dao.updateProduct(product)
    }


}

private val searchWhitespace = Regex("\\s+")
private val searchDiacritics = Regex("\\p{InCombiningDiacriticalMarks}+")

private data class SearchMatch(
    val product: Product,
    val relevance: Int,
    val normalizedName: String,
    val normalizedCode: String
)

internal fun rankProductsByRelevance(products: List<Product>, query: String): List<Product> {
    val normalizedQuery = query.unaccent().lowercase(Locale.ROOT).trim()
    if (normalizedQuery.isEmpty()) return emptyList()

    if ('#' in normalizedQuery) {
        val intensiveTerms = normalizedQuery
            .split('#')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (intensiveTerms.isEmpty()) return emptyList()
        return rankProductsByIntensiveTerms(products, intensiveTerms)
    }

    val tokens = normalizedQuery.split(searchWhitespace).filter { it.isNotEmpty() }
    val ranked = products.mapNotNull { product ->
        val normalizedName = product.name.unaccent().lowercase(Locale.ROOT).trim()
        val normalizedCode = product.code.trim().lowercase(Locale.ROOT)

        val relevance = when {
            normalizedCode == normalizedQuery -> 0
            normalizedCode.startsWith(normalizedQuery) -> 1
            normalizedCode.contains(normalizedQuery) -> 2
            normalizedName == normalizedQuery -> 3
            normalizedName.startsWith(normalizedQuery) -> 4
            searchWhitespace.splitToSequence(normalizedName).any { it.isNotEmpty() && it.startsWith(normalizedQuery) } -> 5
            normalizedName.contains(normalizedQuery) -> 6
            tokens.all { token -> normalizedName.contains(token) } -> 7
            else -> null
        } ?: return@mapNotNull null

        SearchMatch(product, relevance, normalizedName, normalizedCode)
    }

    return sortSearchMatches(ranked)
}

private fun rankProductsByIntensiveTerms(
    products: List<Product>,
    intensiveTerms: List<String>
): List<Product> {
    // Query tokenization is invariant across products. Compute it once, not per row.
    val tokensByTerm = intensiveTerms.map { it.split(searchWhitespace).filter(String::isNotEmpty) }
    val ranked = products.mapNotNull { product ->
        val normalizedName = product.name.unaccent().lowercase(Locale.ROOT).trim()
        val normalizedCode = product.code.trim().lowercase(Locale.ROOT)

        val matchesEveryParameter = tokensByTerm.all { termTokens ->
            termTokens.isNotEmpty() && termTokens.all { token ->
                normalizedName.contains(token) || normalizedCode.contains(token)
            }
        }

        if (!matchesEveryParameter) return@mapNotNull null

        SearchMatch(
            product = product,
            relevance = 0,
            normalizedName = normalizedName,
            normalizedCode = normalizedCode
        )
    }

    return sortSearchMatches(ranked)
}

private fun sortSearchMatches(matches: List<SearchMatch>): List<Product> {
    return matches.sortedWith(
        compareBy<SearchMatch> { it.relevance }
            .thenBy { it.normalizedName }
            .thenBy { it.product.name }
            .thenBy { it.normalizedCode }
            .thenByDescending { it.product.searchCount }
    ).map { it.product }
}

fun String.unaccent(): String {
    val temp = Normalizer.normalize(this, Normalizer.Form.NFD)
    return searchDiacritics.replace(temp, "")
}
