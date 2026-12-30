package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Product
import com.example.data.CategoryDefinition
import com.example.data.CatalogSnapshot
import com.example.data.CatalogAdminOperations
import com.example.data.CatalogHistoryBackend
import com.example.data.ProductImportCommitResult
import com.example.data.ProductImportRow
import com.example.data.FirebaseService
import com.example.data.HomeSettings
import com.example.data.ProductRepository
import com.example.data.ProductStandards
import com.example.data.RemoteHomeSettings
import com.example.data.UserPreferences
import com.example.data.DynamicPageCodec
import com.example.data.DynamicTabsRemoteService
import com.example.data.rankGloballyMostUsedProducts
import com.example.data.rankLatestAddedProducts
import com.example.util.FcmTopicSubscription
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainViewModel(private val repository: ProductRepository, val userPreferences: UserPreferences) : ViewModel() {
    val authRepository = com.example.data.AuthRepository()

    private val _latestProduct = MutableStateFlow<Map<String, Any>?>(null)
    val latestProduct = _latestProduct.asStateFlow()

    private val _isSyncingTabs = MutableStateFlow(false)
    val isSyncingTabs: StateFlow<Boolean> = _isSyncingTabs.asStateFlow()
    private val _syncMessage = MutableSharedFlow<String>()
    val syncMessage = _syncMessage.asSharedFlow()
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()
    private val _catalogSnapshots = MutableStateFlow<List<CatalogSnapshot>>(emptyList())
    val catalogSnapshots: StateFlow<List<CatalogSnapshot>> = _catalogSnapshots.asStateFlow()
    private val _isLoadingCatalogHistory = MutableStateFlow(false)
    val isLoadingCatalogHistory: StateFlow<Boolean> = _isLoadingCatalogHistory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _newProductsCount = MutableStateFlow(0)
    val newProductsCount: StateFlow<Int> = _newProductsCount.asStateFlow()
    private val recentlyCountedProducts = mutableMapOf<String, Long>()
    private val _globalMostUsed = MutableStateFlow(GlobalMostUsedState())
    private val _latestAdded = MutableStateFlow<List<Product>>(emptyList())
    val latestAdded: StateFlow<List<Product>> = combine(_latestAdded, repository.favorites) { products, favorites ->
        val codes = favorites.map { it.code }.toSet()
        products.map { it.copy(isFavorite = it.code in codes) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val remoteHomeSettings = FirebaseService.observeHomeSettings()
        .onStart { emit(RemoteHomeSettings()) }
        .catch { emit(RemoteHomeSettings()) }

    val homeSettings: StateFlow<HomeSettings> = combine(
        remoteHomeSettings,
        userPreferences.mostUsedLimit,
        userPreferences.carouselIntervalSeconds
    ) { remote, localMostUsedLimit, localCarouselIntervalSeconds ->
        HomeSettings(
            showCategories = remote.showCategories ?: true,
            showMostUsed = remote.showMostUsed ?: true,
            showHistory = remote.showHistory ?: true,
            showFavorites = remote.showFavorites ?: true,
            showDrawerIcon = remote.showDrawerIcon ?: false,
            showNotificationIcon = remote.showNotificationIcon ?: false,
            mostUsedLimit = (remote.mostUsedLimit ?: localMostUsedLimit).coerceIn(1, 50),
            carouselIntervalSeconds = (remote.carouselIntervalSeconds ?: localCarouselIntervalSeconds).coerceIn(3, 30)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeSettings())

    private val remoteCategories = FirebaseService.observeCategories()
        .onStart { emit(CategoryDefinition.defaults) }
        .catch { emit(CategoryDefinition.defaults) }

    val categoryDefinitions: StateFlow<List<CategoryDefinition>> = remoteCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CategoryDefinition.defaults)

    val activeCategoryNames: StateFlow<List<String>> = categoryDefinitions
        .map { definitions ->
            definitions
                .filter { it.isActive }
                .sortedWith(compareBy<CategoryDefinition> { it.displayOrder }.thenBy { it.name })
                .map { it.name }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CategoryDefinition.defaults.map { it.name })

    val favorites = repository.favorites.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val mostUsed = combine(
        homeSettings.map { it.mostUsedLimit }.distinctUntilChanged(),
        _globalMostUsed,
        repository.favorites
    ) { limit, globalMostUsed, favorites ->
        val codes = favorites.map { it.code }.toSet()
        globalMostUsed.products.take(limit).map { it.copy(isFavorite = it.code in codes) }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notificationHistory = userPreferences.notificationHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allProducts = repository.allProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val productsCountByCategory = repository.productsCountByCategory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val latestProductLocal = repository.latestProductLocal.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            val installationId = userPreferences.getOrCreateInstallationId()
            val notificationsEnabled = userPreferences.notificationsEnabled.first()
            FcmTopicSubscription.reconcileSuggestionTopic(notificationsEnabled, installationId)
        }
        viewModelScope.launch {
            DynamicTabsRemoteService.observe().collect { remoteTabs ->
                val localTabs = repository.getAllTabs().first()
                remoteTabs.forEach { remoteTab ->
                    val localTab = localTabs.find { it.id == remoteTab.id }
                    if (localTab != remoteTab) {
                        repository.insertTab(remoteTab)
                    }
                }
                val remoteIds = remoteTabs.map { it.id }.toSet()
                val tabsToDelete = localTabs.filter { localTab ->
                    localTab.id !in remoteIds &&
                        DynamicPageCodec.decodeDocument(localTab.content)?.enabled != false
                }
                if (tabsToDelete.isNotEmpty() && !_isSyncingTabs.value) {
                    tabsToDelete.forEach { repository.deleteTab(it) }
                }
            }
        }
        viewModelScope.launch {
            FirebaseService.observeBannerUrl().collect { url ->
                if (url != null) {
                    userPreferences.setBannerImageUri(url)
                }
            }
        }
        viewModelScope.launch {
            FirebaseService.observeLatestProduct().collect {
                _latestProduct.value = it
            }
        }
        viewModelScope.launch {
            FirebaseService.observeProductCatalog().collect { catalog ->
                val remoteUsage = catalog.usage
                val localProducts = repository.getAllProductsSync()
                val localProductsByCode = localProducts.associateBy { it.code }
                val rankedUsage = remoteUsage.map { usage ->
                    val local = localProductsByCode[usage.product.code]
                    if (local == null) usage else usage.copy(
                        product = usage.product.copy(
                            id = local.id,
                            isFavorite = local.isFavorite,
                            lastSearchedAt = local.lastSearchedAt
                        )
                    )
                }
                _globalMostUsed.value = GlobalMostUsedState(
                    isLoaded = true,
                    products = rankGloballyMostUsedProducts(rankedUsage)
                )
                _latestAdded.value = rankLatestAddedProducts(rankedUsage)
                val remoteProducts = remoteUsage.map { it.product }
                val toDelete = catalog.productsToDelete(localProducts)

                if (toDelete.isNotEmpty() && !_isSyncing.value) {
                    repository.deleteProducts(toDelete)
                }

                val localByCode = localProducts.associateBy { it.code }
                val missingOrUpdated = remoteProducts.mapNotNull { remote ->
                    val local = localByCode[remote.code]
                    if (local == null) {
                        remote
                    } else if (
                        local.name != remote.name || local.imageUrl != remote.imageUrl ||
                        local.category != remote.category || local.unit != remote.unit ||
                        local.categoryMemberships != remote.categoryMemberships ||
                        local.searchCount != remote.searchCount
                    ) {
                        remote.copy(id = local.id, lastSearchedAt = local.lastSearchedAt, isFavorite = local.isFavorite)
                    } else {
                        null
                    }
                }
                if (missingOrUpdated.isNotEmpty() && !_isSyncing.value) {
                    repository.insertProducts(missingOrUpdated)
                }
                remoteProducts.forEach { remote ->
                    val local = localByCode[remote.code]
                    if (local != null && local.searchCount != remote.searchCount) {
                        repository.updateGlobalUsageCount(remote.code, remote.searchCount)
                    }
                }
            }
        }
        // O listener do catálogo também traz as categorias; não repetir consultas na inicialização.
    }

    val searchResults: StateFlow<List<Product>> = _searchQuery
        .debounce(300)
        .flatMapLatest { query ->
            if (query.isBlank()) flowOf(emptyList())
            else repository.searchProducts(com.example.data.storeProductLookupCode(query))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateSearchQuery(query: String) {
        // Keep editable text intact: trimming here consumes the space before the next word.
        // Normalize scale labels only when executing the lookup above.
        _searchQuery.value = query
    }

    fun onProductSearched(product: Product) {
        val owner = com.example.data.personalProfileAccountUid()
        val now = android.os.SystemClock.elapsedRealtime()
        val activityKey = "${owner.orEmpty()}:${product.code}"
        val lastCountedAt = recentlyCountedProducts[activityKey]
        if (lastCountedAt != null && now - lastCountedAt < GLOBAL_VIEW_DEBOUNCE_MS) return
        recentlyCountedProducts[activityKey] = now
        viewModelScope.launch {
            repository.registerSearch(product, owner)
            FirebaseService.registerGlobalProductView(product.code)
        }
    }

    fun clearHistory() {
        val owner = com.example.data.personalProfileAccountUid()
        viewModelScope.launch { repository.clearHistory(owner) }
    }
    suspend fun syncPersonalActivity(owner: String) = repository.syncPersonalActivity(owner)
    suspend fun hasLocalActivityToImport(owner: String) = repository.hasLocalActivityToImport(owner)
    suspend fun importLocalActivity(owner: String) = repository.importLocalActivity(owner)

    fun markNotificationRead(id: Long) {
        viewModelScope.launch { userPreferences.markNotificationRead(id) }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch { userPreferences.markAllNotificationsRead() }
    }

    fun toggleFavorite(product: Product) {
        val owner = com.example.data.personalProfileAccountUid()
        viewModelScope.launch { repository.toggleFavorite(product, owner) }
    }

    fun getProductsByCategory(category: String) = repository.getProductsByCategory(category)
    internal suspend fun findAvariaProduct(code: String) = repository.getProductByCodeSync(code)

    fun searchProducts(query: String) = repository.searchProducts(com.example.data.storeProductLookupCode(query))
    fun searchProductsByCategory(category: String, query: String) = repository.searchProductsByCategory(category, com.example.data.storeProductLookupCode(query))

    suspend fun addCategory(name: String): Boolean {
        val cleanName = name.trim().replace(Regex("\\s+"), " ")
        if (cleanName.isBlank()) {
            _syncMessage.emit("Informe um nome para a categoria.")
            return false
        }
        if (categoryDefinitions.value.any { it.name.equals(cleanName, ignoreCase = true) }) {
            _syncMessage.emit("Essa categoria já existe.")
            return false
        }
        val existingIds = categoryDefinitions.value.map { it.id }.toSet()
        val baseId = ProductStandards.categoryId(cleanName)
        var id = baseId
        var suffix = 2
        while (id in existingIds) {
            id = "$baseId-$suffix"
            suffix += 1
        }
        val updated = categoryDefinitions.value + CategoryDefinition(
            id = id,
            name = cleanName,
            displayOrder = categoryDefinitions.value.size,
            isActive = true
        )
        return saveCategoryDefinitions(updated, "Categoria adicionada para todos os usuários.")
    }

    suspend fun renameCategory(category: CategoryDefinition, newName: String): Boolean {
        val cleanName = newName.trim().replace(Regex("\\s+"), " ")
        if (cleanName.isBlank()) {
            _syncMessage.emit("Informe um nome para a categoria.")
            return false
        }
        if (categoryDefinitions.value.any { it.id != category.id && it.name.equals(cleanName, ignoreCase = true) }) {
            _syncMessage.emit("Essa categoria já existe.")
            return false
        }
        if (category.name == cleanName) return true

        val productsToRename = repository.getProductsByCategory(category.name).first()
        val updated = categoryDefinitions.value.map {
            if (it.id == category.id) it.copy(name = cleanName) else it
        }

        val renamedProducts = CatalogAdminOperations.renameProductsCategorySafely(category.name, cleanName)
        if (!renamedProducts) {
            _syncMessage.emit("Não foi possível atualizar os produtos da categoria. Nenhuma mudança parcial foi mantida.")
            return false
        }

        val savedCategory = FirebaseService.saveCategories(updated)
        if (!savedCategory) {
            val rolledBack = CatalogAdminOperations.rollbackProductsCategory(cleanName, category.name)
            _syncMessage.emit(
                if (rolledBack) {
                    "Não foi possível salvar o novo nome da categoria. As alterações foram desfeitas."
                } else {
                    "Falha ao salvar a categoria e ao desfazer todos os produtos. Use o diagnóstico antes de tentar novamente."
                }
            )
            return false
        }

        productsToRename.forEach { product ->
            repository.updateProduct(product.copy(category = cleanName))
        }
        _syncMessage.emit("Categoria renomeada para todos os usuários.")
        return true
    }

    suspend fun setCategoryActive(category: CategoryDefinition, isActive: Boolean): Boolean {
        if (!isActive && categoryDefinitions.value.count { it.isActive } <= 1) {
            _syncMessage.emit("Mantenha pelo menos uma categoria ativa.")
            return false
        }
        val updated = categoryDefinitions.value.map {
            if (it.id == category.id) it.copy(isActive = isActive) else it
        }
        return saveCategoryDefinitions(
            updated,
            if (isActive) "Categoria ativada para todos os usuários." else "Categoria ocultada da seleção."
        )
    }

    suspend fun moveCategory(category: CategoryDefinition, direction: Int): Boolean {
        val ordered = categoryDefinitions.value
            .sortedWith(compareBy<CategoryDefinition> { it.displayOrder }.thenBy { it.name })
            .toMutableList()
        val index = ordered.indexOfFirst { it.id == category.id }
        val targetIndex = index + direction
        if (index < 0 || targetIndex !in ordered.indices) return false
        val moved = ordered.removeAt(index)
        ordered.add(targetIndex, moved)
        return saveCategoryDefinitions(ordered, "Ordem das categorias atualizada para todos.")
    }

    private suspend fun saveCategoryDefinitions(categories: List<CategoryDefinition>, successMessage: String): Boolean {
        val ordered = categories.mapIndexed { index, category -> category.copy(displayOrder = index) }
        if (ordered.none { it.isActive }) {
            _syncMessage.emit("Mantenha pelo menos uma categoria ativa.")
            return false
        }
        val saved = FirebaseService.saveCategories(ordered)
        _syncMessage.emit(if (saved) successMessage else "Não foi possível salvar as categorias.")
        return saved
    }

    suspend fun updateSelectedProductsCategory(products: List<Product>, category: String): Boolean {
        val cleanCategory = category.trim()
        if (products.isEmpty() || cleanCategory !in activeCategoryNames.value) {
            _syncMessage.emit("Selecione produtos e uma categoria ativa.")
            return false
        }
        val saved = FirebaseService.updateProductsCategory(products.map { it.code }, cleanCategory)
        if (!saved) {
            _syncMessage.emit("Não foi possível alterar os produtos selecionados.")
            return false
        }
        repository.insertProducts(products.map { it.copy(category = cleanCategory) })
        _syncMessage.emit("${products.size} produto(s) atualizado(s) com sucesso.")
        return true
    }

    suspend fun deleteSelectedProducts(products: List<Product>): Boolean {
        if (products.isEmpty()) {
            _syncMessage.emit("Selecione pelo menos um produto.")
            return false
        }
        val deleted = FirebaseService.deleteProducts(products.map { it.code })
        if (!deleted) {
            _syncMessage.emit("Não foi possível excluir os produtos selecionados.")
            return false
        }
        repository.deleteProducts(products)
        _syncMessage.emit("${products.size} produto(s) excluído(s) com sucesso.")
        return true
    }

    suspend fun importProducts(rows: List<ProductImportRow>): ProductImportCommitResult {
        if (rows.isEmpty()) {
            return ProductImportCommitResult(0, 0, listOf("Nenhuma linha válida para importar."))
        }
        val activeCategories = activeCategoryNames.value
        val activeCategoryByKey = activeCategories.associateBy { ProductStandards.searchNameFrom(it) }
        val existingCodes = repository.getAllProductsSync().map { it.code.trim() }.toSet()
        val seenCodes = mutableSetOf<String>()
        val errors = mutableListOf<String>()
        val candidates = rows.mapNotNull { row ->
            val code = row.code.trim()
            val category = activeCategoryByKey[ProductStandards.searchNameFrom(row.category.trim())]
            when {
                code in existingCodes -> {
                    errors += "Linha ${row.lineNumber}: código $code já existe localmente e foi ignorado."
                    null
                }
                !seenCodes.add(code) -> {
                    errors += "Linha ${row.lineNumber}: código $code repetido na própria planilha."
                    null
                }
                category == null -> {
                    errors += "Linha ${row.lineNumber}: categoria '${row.category}' não está ativa."
                    null
                }
                else -> Product(
                    code = code,
                    name = ProductStandards.normalizeProductName(row.name.trim()),
                    searchName = ProductStandards.searchNameFrom(ProductStandards.normalizeProductName(row.name.trim())),
                    category = category,
                    unit = row.unit.trim().ifBlank { "UN" },
                    imageUrl = row.imageUrl?.trim()?.takeIf { it.isNotBlank() }
                )
            }
        }
        if (candidates.isEmpty()) {
            return ProductImportCommitResult(0, rows.size, errors.ifEmpty { listOf("Nenhum produto novo foi encontrado.") })
        }

        val remoteResult = CatalogAdminOperations.saveImportedProductsIfAbsent(candidates)
        remoteResult.duplicateCodes.forEach { code ->
            errors += "Código $code já existia na nuvem e não foi sobrescrito."
        }
        if (remoteResult.savedProducts.isNotEmpty()) {
            repository.insertProducts(remoteResult.savedProducts)
            _newProductsCount.value += remoteResult.savedProducts.size
        }
        if (remoteResult.failed) {
            errors += "A importação foi interrompida com segurança: ${remoteResult.message ?: "falha remota"}."
        }

        val importedCount = remoteResult.savedProducts.size
        val skippedRows = rows.size - importedCount
        if (importedCount > 0) {
            _syncMessage.emit("$importedCount produto(s) importado(s) sem sobrescrever códigos existentes.")
        }
        return ProductImportCommitResult(importedCount, skippedRows, errors)
    }

    suspend fun checkDuplicateCode(code: String, currentId: Int? = null): Product? {
        val normalizedCode = code.trim()
        val existingProduct = repository.getProductByCodeSync(normalizedCode)
        if (existingProduct != null && existingProduct.id != currentId) {
            return existingProduct
        }
        return null
    }

    suspend fun updateProductSuspend(oldProduct: Product, newProduct: Product): Boolean {
        val normalizedCode = newProduct.code.trim()
        val requestedCategory = newProduct.category.trim()
        if (normalizedCode.isBlank()) {
            _syncMessage.emit("Informe um código válido.")
            return false
        }
        if (requestedCategory != oldProduct.category && requestedCategory !in activeCategoryNames.value) {
            _syncMessage.emit("Selecione uma categoria ativa para alterar a categoria do produto.")
            return false
        }
        val normalizedName = ProductStandards.normalizeProductName(newProduct.name)
        if (normalizedName.isBlank()) {
            _syncMessage.emit("Informe o nome do produto.")
            return false
        }
        val finalProductCategory = if (requestedCategory == oldProduct.category) oldProduct.category else requestedCategory
        var finalProduct = newProduct.copy(
            id = oldProduct.id,
            code = normalizedCode,
            name = normalizedName,
            searchName = ProductStandards.searchNameFrom(normalizedName),
            category = finalProductCategory
        )

        if (oldProduct.code != normalizedCode) {
            val existingLocal = repository.getProductByCodeSync(normalizedCode)
            if (existingLocal != null && existingLocal.id != oldProduct.id) {
                _syncMessage.emit("Código já cadastrado\n\nO código $normalizedCode já pertence ao produto:\n${existingLocal.name}")
                return false
            }
        }

        if (newProduct.imageUrl?.startsWith("content://") == true) {
            val uri = android.net.Uri.parse(newProduct.imageUrl)
            val url = FirebaseService.uploadImageToStorage(
                uri,
                "products/${newProduct.code}_${System.currentTimeMillis()}.jpg"
            )
            if (url != null) {
                finalProduct = finalProduct.copy(imageUrl = url)
            } else {
                _syncMessage.emit("Não foi possível enviar a foto. Tente novamente.")
                return false
            }
        }

        if (!FirebaseService.isFirebaseConfigured()) {
            _syncMessage.emit("Nuvem não configurada. Não foi possível atualizar.")
            return false
        }

        if (oldProduct.code != finalProduct.code) {
            val result = CatalogAdminOperations.replaceProductCodeAtomically(oldProduct.code, finalProduct)
            if (!result.success) {
                _syncMessage.emit(
                    if (result.duplicate) "O novo código já está em uso na nuvem. Nenhuma alteração foi feita."
                    else "Não foi possível alterar o código. ${result.message.orEmpty()}".trim()
                )
                return false
            }
            repository.updateProduct(finalProduct)
            FirebaseService.publishProductEvent("CODE_CHANGED", finalProduct.name, null, finalProduct.code)
            _syncMessage.emit("Produto atualizado na nuvem!")
            return true
        }

        val saveSuccess = FirebaseService.saveProduct(finalProduct)
        if (!saveSuccess) {
            _syncMessage.emit("Erro ao atualizar produto na nuvem.")
            return false
        }
        repository.updateProduct(finalProduct)
        if (oldProduct.name != finalProduct.name || oldProduct.category != finalProduct.category ||
            oldProduct.unit != finalProduct.unit || oldProduct.imageUrl != finalProduct.imageUrl ||
            oldProduct.categoryMemberships != finalProduct.categoryMemberships) {
            FirebaseService.publishProductEvent("INFO_CHANGED", finalProduct.name, oldProduct.name, finalProduct.code)
        }
        _syncMessage.emit("Produto atualizado na nuvem!")
        return true
    }

    suspend fun removeProductImage(product: Product): Boolean {
        val updatedProduct = product.copy(imageUrl = null)
        if (FirebaseService.isFirebaseConfigured()) {
            val success = FirebaseService.saveProduct(updatedProduct)
            if (success) {
                repository.updateProduct(updatedProduct)
                if (product.imageUrl != null) FirebaseService.publishProductEvent("INFO_CHANGED", product.name, null, product.code)
                _syncMessage.emit("Foto removida com sucesso.")
                return true
            }
            _syncMessage.emit("Não foi possível remover a foto.")
            return false
        }
        _syncMessage.emit("Não foi possível remover a foto. Verifique a conexão e tente novamente.")
        return false
    }

    suspend fun deleteProductSuspend(product: Product): Boolean {
        if (FirebaseService.isFirebaseConfigured()) {
            val success = FirebaseService.deleteProduct(product.code)
            if (success) {
                repository.deleteProduct(product)
                _syncMessage.emit("Produto excluído com sucesso.")
                return true
            }
            _syncMessage.emit("Não foi possível excluir o produto. Tente novamente.")
            return false
        }
        _syncMessage.emit("Não foi possível excluir o produto. Verifique a conexão e tente novamente.")
        return false
    }

    fun updateProduct(oldProduct: Product, newProduct: Product) {
        viewModelScope.launch { updateProductSuspend(oldProduct, newProduct) }
    }

    fun updateProductLocally(product: Product) {
        viewModelScope.launch { repository.updateProduct(product) }
    }

    suspend fun addProductSuspend(
        name: String,
        code: String,
        category: String,
        unit: String,
        imageUrl: String? = null
    ): Boolean {
        val normalizedCode = code.trim()
        val normalizedCategory = category.trim()
        val normalizedName = ProductStandards.normalizeProductName(name)
        if (normalizedCode.isBlank() || normalizedName.isBlank()) {
            _syncMessage.emit("Informe nome e código válidos.")
            return false
        }
        if (normalizedCategory !in activeCategoryNames.value) {
            _syncMessage.emit("Selecione uma categoria ativa para adicionar o produto.")
            return false
        }
        val existingProduct = repository.getProductByCodeSync(normalizedCode)
        if (existingProduct != null) {
            _syncMessage.emit("Código já cadastrado\n\nJá existe um produto utilizando o código $normalizedCode:\n${existingProduct.name}")
            return false
        }

        var finalImageUrl = imageUrl
        if (imageUrl?.startsWith("content://") == true) {
            val uri = android.net.Uri.parse(imageUrl)
            val url = FirebaseService.uploadImageToStorage(uri, "products/${code}_${System.currentTimeMillis()}.jpg")
            if (url != null) {
                finalImageUrl = url
            } else {
                _syncMessage.emit("Não foi possível enviar a foto. Tente novamente.")
                return false
            }
        }
        val product = Product(
            code = normalizedCode,
            name = normalizedName,
            searchName = ProductStandards.searchNameFrom(normalizedName),
            category = normalizedCategory,
            unit = unit,
            imageUrl = finalImageUrl
        )

        val result = CatalogAdminOperations.createProductIfAbsent(product)
        if (!result.success) {
            _syncMessage.emit(
                if (result.duplicate) "Código já cadastrado na nuvem. Nenhum produto foi sobrescrito."
                else "Erro ao salvar produto na nuvem. ${result.message.orEmpty()}".trim()
            )
            return false
        }

        repository.insertProduct(product)
        FirebaseService.publishProductEvent("NEW_PRODUCT", product.name, null, product.code)
        _syncMessage.emit("Produto adicionado na nuvem!")
        _newProductsCount.value += 1
        return true
    }

    fun addProduct(name: String, code: String, category: String, unit: String, imageUrl: String? = null) {
        viewModelScope.launch { addProductSuspend(name, code, category, unit, imageUrl) }
    }

    fun refreshCatalogHistory() {
        viewModelScope.launch {
            _isLoadingCatalogHistory.value = true
            try {
                val snapshots = CatalogHistoryBackend.listSnapshots()
                _catalogSnapshots.value = snapshots
                if (snapshots.isEmpty() && !FirebaseService.lastError.isNullOrBlank()) {
                    _syncMessage.emit("Não foi possível consultar os backups: ${FirebaseService.lastError}")
                }
            } finally {
                _isLoadingCatalogHistory.value = false
            }
        }
    }

    fun createCatalogSnapshot() {
        viewModelScope.launch {
            _isLoadingCatalogHistory.value = true
            try {
                val localProducts = repository.getAllProductsSync()
                val snapshot = CatalogHistoryBackend.createSnapshot(localProducts)
                if (snapshot != null) {
                    _catalogSnapshots.value = listOf(snapshot) + _catalogSnapshots.value
                    _syncMessage.emit("Backup criado com ${snapshot.productCount} produto(s).")
                } else {
                    _syncMessage.emit(
                        "Não foi possível criar o backup${FirebaseService.lastError?.let { ": $it" }.orEmpty()}."
                    )
                }
            } finally {
                _isLoadingCatalogHistory.value = false
            }
        }
    }

    fun restoreCatalogSnapshot(snapshotId: String) {
        viewModelScope.launch {
            _isLoadingCatalogHistory.value = true
            try {
                val currentProducts = repository.getAllProductsSync()
                val result = CatalogHistoryBackend.restoreSnapshot(snapshotId, currentProducts)
                result.restoredProducts?.let { repository.insertProducts(it) }
                if (result.success) {
                    val restoredCodes = result.restoredProducts.orEmpty().map { it.code }.toSet()
                    val currentProducts = repository.getAllProductsSync()
                    val staleProducts = currentProducts.filter { it.code !in restoredCodes }
                    if (staleProducts.isNotEmpty()) repository.deleteProducts(staleProducts)
                }
                _syncMessage.emit(result.message)
                if (result.success) {
                    _catalogSnapshots.value = CatalogHistoryBackend.listSnapshots()
                }
            } finally {
                _isLoadingCatalogHistory.value = false
            }
        }
    }

    /**
     * Sincronização interna de inicialização: somente nuvem -> aparelho.
     * Nunca altera, migra ou reclassifica documentos remotos.
     */
    fun syncProductsFromFirebase() {
        viewModelScope.launch {
            _isSyncing.value = true
            if (!FirebaseService.isFirebaseConfigured()) {
                android.util.Log.w("NRD", "Catálogo: configuração da nuvem indisponível")
                _syncMessage.emit("Não foi possível conectar ao catálogo. Tente novamente mais tarde.")
                _isSyncing.value = false
                return@launch
            }
            try {
                val localProducts = repository.getAllProductsSync()
                val remoteProducts = FirebaseService.getAllProducts()
                if (remoteProducts.isEmpty() && localProducts.isNotEmpty()) {
                    _syncMessage.emit("Sincronização automática interrompida: a nuvem retornou um catálogo vazio. Os dados locais foram preservados.")
                    return@launch
                }
                repository.cleanDuplicates()
                val remoteIds = remoteProducts.map { it.code }.toSet()
                val toDelete = localProducts.filter { it.code !in remoteIds }
                if (toDelete.isNotEmpty()) repository.deleteProducts(toDelete)

                val localByCode = localProducts.associateBy { it.code }
                val missingOrUpdated = remoteProducts.mapNotNull { remote ->
                    val local = localByCode[remote.code]
                    if (local == null) {
                        remote
                    } else if (
                        local.name != remote.name || local.imageUrl != remote.imageUrl ||
                        local.category != remote.category || local.unit != remote.unit ||
                        local.categoryMemberships != remote.categoryMemberships ||
                        local.searchCount != remote.searchCount
                    ) {
                        remote.copy(id = local.id, lastSearchedAt = local.lastSearchedAt, isFavorite = local.isFavorite)
                    } else {
                        null
                    }
                }
                if (missingOrUpdated.isNotEmpty()) repository.insertProducts(missingOrUpdated)
                remoteProducts.forEach { remote ->
                    val local = localByCode[remote.code]
                    if (local != null && local.searchCount != remote.searchCount) {
                        repository.updateGlobalUsageCount(remote.code, remote.searchCount)
                    }
                }
            } catch (e: Exception) {
                _syncMessage.emit("Não foi possível atualizar o catálogo local. Os dados deste aparelho foram preservados.")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun clearNewProductsCount() {
        _newProductsCount.value = 0
    }

    private companion object {
        const val GLOBAL_VIEW_DEBOUNCE_MS = 5 * 60_000L
    }

    val dynamicTabs: StateFlow<List<com.example.data.DynamicTab>> = repository.getAllTabs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun insertTab(tab: com.example.data.DynamicTab) = viewModelScope.launch {
        if (_isSyncingTabs.value) return@launch
        _isSyncingTabs.value = true
        try {
            val before = repository.getAllTabs().first()
            val candidate = tab.copy(displayOrder = before.size)
            val isDraft = DynamicPageCodec.decodeDocument(candidate.content)?.enabled == false
            repository.insertTab(candidate)

            if (isDraft) {
                _syncMessage.emit("Rascunho salvo. Ele continua oculto para os usuários até você ativar.")
                return@launch
            }

            val persistedCandidate = repository.getAllTabs().first()
                .filter {
                    it.title == candidate.title &&
                        it.content == candidate.content &&
                        it.displayOrder == candidate.displayOrder
                }
                .maxByOrNull { it.id }
                ?: candidate

            val saved = DynamicTabsRemoteService.publish(listOf(persistedCandidate))
            if (!saved) {
                repository.deleteTab(persistedCandidate)
                _syncMessage.emit(
                    DynamicTabsRemoteService.lastError?.let { "Não foi possível publicar a aba: $it" }
                        ?: "Não foi possível publicar a aba. O conteúdo local foi desfeito."
                )
            } else {
                _syncMessage.emit("Aba criada para todos os usuários.")
            }
        } finally {
            _isSyncingTabs.value = false
        }
    }

    fun updateTab(tab: com.example.data.DynamicTab) = viewModelScope.launch {
        if (_isSyncingTabs.value) return@launch
        _isSyncingTabs.value = true
        try {
            val before = repository.getAllTabs().first()
            val previous = before.firstOrNull { it.id == tab.id }
            val isDraft = DynamicPageCodec.decodeDocument(tab.content)?.enabled == false
            val wasDraft = previous?.let {
                DynamicPageCodec.decodeDocument(it.content)?.enabled == false
            } == true

            repository.updateTab(tab)

            if (isDraft && wasDraft) {
                _syncMessage.emit("Rascunho atualizado. Ele continua oculto para os usuários.")
                return@launch
            }

            if (isDraft) {
                val hiddenRemotely = DynamicTabsRemoteService.delete(tab)
                if (!hiddenRemotely) {
                    previous?.let { repository.updateTab(it) }
                    _syncMessage.emit(
                        DynamicTabsRemoteService.lastError?.let { "Não foi possível ocultar a versão publicada: $it" }
                            ?: "Não foi possível ocultar a versão publicada. A versão anterior foi restaurada."
                    )
                } else {
                    _syncMessage.emit("Rascunho salvo. O conteúdo foi retirado dos usuários e ficou no Painel Mestre.")
                }
                return@launch
            }

            val saved = DynamicTabsRemoteService.publish(listOf(tab))
            if (!saved) {
                previous?.let { repository.updateTab(it) }
                _syncMessage.emit(
                    DynamicTabsRemoteService.lastError?.let { "Não foi possível publicar a alteração: $it" }
                        ?: "Não foi possível publicar a alteração da aba. A versão anterior foi restaurada."
                )
            } else {
                _syncMessage.emit("Aba atualizada para todos os usuários.")
            }
        } finally {
            _isSyncingTabs.value = false
        }
    }

    fun moveTab(tab: com.example.data.DynamicTab, direction: Int) = viewModelScope.launch {
        if (_isSyncingTabs.value) return@launch
        val current = repository.getAllTabs().first()
            .sortedWith(compareBy<com.example.data.DynamicTab> { it.displayOrder }.thenBy { it.id })
        val index = current.indexOfFirst { it.id == tab.id }
        val targetIndex = index + direction
        if (index < 0 || targetIndex !in current.indices) return@launch

        _isSyncingTabs.value = true
        try {
            val reordered = current.toMutableList().apply {
                val moved = removeAt(index)
                add(targetIndex, moved)
            }.mapIndexed { order, item -> item.copy(displayOrder = order) }
            reordered.forEach { repository.updateTab(it) }

            val publishableTabs = reordered.filter {
                DynamicPageCodec.decodeDocument(it.content)?.enabled != false
            }
            val saved = publishableTabs.isEmpty() || DynamicTabsRemoteService.publish(publishableTabs)
            if (!saved) {
                current.forEachIndexed { order, item -> repository.updateTab(item.copy(displayOrder = order)) }
                _syncMessage.emit("Não foi possível publicar a nova ordem. A ordem anterior foi restaurada.")
            } else {
                _syncMessage.emit(
                    if (DynamicPageCodec.decodeDocument(tab.content)?.enabled == false)
                        "Ordem do rascunho atualizada no Painel Mestre."
                    else "Ordem das abas atualizada para todos."
                )
            }
        } finally {
            _isSyncingTabs.value = false
        }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch {
            val success = deleteProductSuspend(product)
            if (!success) {
                _syncMessage.emit("O produto foi preservado porque a exclusão remota falhou.")
            }
        }
    }

    fun deleteTab(tab: com.example.data.DynamicTab) = viewModelScope.launch {
        if (_isSyncingTabs.value) return@launch
        _isSyncingTabs.value = true
        try {
            val isDraft = DynamicPageCodec.decodeDocument(tab.content)?.enabled == false
            if (isDraft) {
                repository.deleteTab(tab)
                _syncMessage.emit("Rascunho excluído do Painel Mestre.")
                return@launch
            }

            val deleted = DynamicTabsRemoteService.delete(tab)
            if (deleted) repository.deleteTab(tab)
            _syncMessage.emit(
                if (deleted) "Aba excluída para todos os usuários."
                else DynamicTabsRemoteService.lastError ?: "Não foi possível excluir a aba na nuvem; os dados foram preservados."
            )
        } finally {
            _isSyncingTabs.value = false
        }
    }

    fun setOnboardingShown() {
        viewModelScope.launch { userPreferences.setOnboardingShown(true) }
    }
}

private data class GlobalMostUsedState(
    val isLoaded: Boolean = false,
    val products: List<Product> = emptyList()
)
