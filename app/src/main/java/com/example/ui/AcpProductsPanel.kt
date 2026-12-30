package com.example.ui

import com.example.data.acp.systemDisplayText

import com.example.data.ProductStandards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.data.CategoryDefinition
import com.example.data.AppearanceSettings
import com.example.data.FirebaseService
import com.example.data.NrdProductImportService
import com.example.data.acp.*
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.glassSoftShadow
import com.example.ui.theme.expressiveShadow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class NrdIdentifier { BARCODE, PRODUCT_CODE }

private const val AUTO_PRICE_REFRESH_MILLIS = 15_000L

/** A scanner sets the search text and starts the explicit request in the same frame.
 *  The query observer must not cancel that in-flight request. */
internal fun preserveExplicitAcpSearch(query: String, lastExplicitQuery: String?): Boolean =
    query.trim().isNotEmpty() && query.trim() == lastExplicitQuery

private enum class AcpFeaturedSort(val label: String) {
    MAIOR_DESCONTO("Maior desconto"),
    MENOS_DESCONTO("Menos desconto"),
    NOME("Nome"),
    MENOR_PRECO("Menor preço"),
    MAIOR_PRECO("Maior preço")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun AcpProductsPanel(
    searchPlaceholder: String = "Faça sua busca",
    api: AcpApi,
    canAddToNrd: Boolean,
    appearance: AppearanceSettings,
    historyExportBusy: Boolean,
    historyExportMessage: String?,
    onExportHistory: (String, Int) -> Unit,
    externalPdfUri: String? = null,
    externalPdfRequestKey: Long = 0L,
    onExternalPdfConsumed: () -> Unit = {},
    compactWidget: Boolean = false,
    startWithScanner: Boolean = false,
    autoFocusSearch: Boolean = false,
    onSessionExpired: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val expressiveStyle = LocalExpressiveStyle.current
    val glassStyle = LocalGlassSoftStyle.current
    val isExpressive = expressiveStyle.enabled
    val screenProfile = rememberNrdScreenProfile()
    val offerValidityByKey by remember { AcpOfferValidityStore.observeAll() }
        .collectAsState(initial = emptyMap())
    val freshStore = remember(context) { AcpSecureStore(context.applicationContext) }
    val keyboard = LocalSoftwareKeyboardController.current
    val inheritedKeyboard = LocalSearchKeyboardState.current
    val searchKeyboard = inheritedKeyboard ?: remember { SearchKeyboardState() }
    if (inheritedKeyboard == null) BindSearchKeyboard(searchKeyboard)
    val nrdCategoriesFlow = remember { FirebaseService.observeCategories() }
    val nrdDefinitions by nrdCategoriesFlow.collectAsState(initial = CategoryDefinition.defaults)
    val activeNrdCategories = remember(nrdDefinitions) {
        nrdDefinitions.filter { it.isActive }
            .sortedWith(compareBy<CategoryDefinition> { it.displayOrder }.thenBy { it.name })
            .map { it.name }
    }
    val canCopyDiagnostic =
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email?.trim()?.lowercase() == "mestre@nrdlojas.com"

    var query by remember { mutableStateOf("") }
    var page by remember { mutableStateOf<AcpProductPage?>(null) }
    var discountOrder by remember { mutableStateOf(AcpSearchDiscountOrder.DEFAULT) }
    var discountMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshMessage by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var selected by remember { mutableStateOf<AcpProduct?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var scanning by rememberSaveable { mutableStateOf(startWithScanner) }
    var campaigns by remember { mutableStateOf<List<AcpCampaign>>(emptyList()) }
    var previewCampaignOffers by remember { mutableStateOf<Map<String, List<AcpOffer>>>(emptyMap()) }
    var offersLoading by remember { mutableStateOf(false) }
    var offersWarning by remember { mutableStateOf<String?>(null) }
    var integration by remember { mutableStateOf<AcpIntegrationInfo?>(null) }
    var detailBusy by remember { mutableStateOf(false) }
    var detailWarning by remember { mutableStateOf<String?>(null) }
    var syncExpanded by remember { mutableStateOf(false) }
    var lastExplicitQuery by remember { mutableStateOf<String?>(null) }

    var featuredOffers by remember { mutableStateOf<List<AcpFeaturedOffer>>(emptyList()) }
    var featuredLoading by remember { mutableStateOf(false) }
    var featuredError by remember { mutableStateOf<String?>(null) }
    var featuredVisible by remember { mutableStateOf(!compactWidget) }
    var featuredExpanded by remember { mutableStateOf(false) }
    var featuredSort by remember { mutableStateOf(AcpFeaturedSort.MENOR_PRECO) }
    var featuredServerPage by remember { mutableIntStateOf(0) }
    var featuredHasMore by remember { mutableStateOf(true) }
    var featuredJob by remember { mutableStateOf<Job?>(null) }
    var featuredRefreshJob by remember { mutableStateOf<Job?>(null) }
    val remoteHomeSettings by remember { FirebaseService.observeHomeSettings() }
        .collectAsState(initial = com.example.data.RemoteHomeSettings())
    val featuredIntervalSeconds = (remoteHomeSettings.carouselIntervalSeconds ?: 4).coerceIn(3, 30)

    fun refreshFeaturedFromAcp(): Job {
        featuredRefreshJob?.takeIf { it.isActive }?.let { return it }
        return scope.launch {
            featuredLoading = true
            featuredError = null
            try {
                val latest = api.featuredOffersPage(page = 0, forceFresh = true)
                if (query.isBlank() && featuredVisible) {
                    // A ACP é a fonte da verdade: a primeira página nova substitui a antiga.
                    // Assim uma oferta removida da ACP não sobrevive apenas por estar em cache.
                    featuredOffers = latest.items
                    featuredServerPage = 0
                    featuredHasMore = latest.hasMore
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (query.isBlank() && featuredVisible) featuredOffers = emptyList()
                featuredError = acpErrorMessage(failure)
            } finally {
                featuredLoading = false
                featuredRefreshJob = null
            }
        }.also { featuredRefreshJob = it }
    }

    fun loadFeaturedPage(serverPage: Int, append: Boolean, loadAll: Boolean = false) {
        if (append) featuredRefreshJob?.cancel()
        if (featuredLoading || serverPage < 0) return
        featuredLoading = true
        featuredJob = scope.launch {
            try {
                var nextPage = serverPage
                var shouldAppend = append
                var more = true
                do {
                    val result = api.featuredOffersPage(nextPage)
                    val loaded = result.items
                    if (shouldAppend) {
                        featuredOffers = (featuredOffers + loaded)
                            .distinctBy { "${it.product.id}|${it.offer.family}" }
                    } else {
                        featuredOffers = loaded
                    }
                    featuredServerPage = nextPage
                    more = result.hasMore
                    featuredHasMore = more
                    shouldAppend = true
                    nextPage++
                    // Yield between ACP pages so search and the rest of the screen
                    // remain responsive while the complete ordering is assembled.
                    if (loadAll && more) delay(40)
                } while (loadAll && more)
            } catch (_: Exception) {
                if (!append) featuredOffers = emptyList()
                featuredHasMore = false
            } finally {
                featuredLoading = false
                featuredJob = null
            }
            if (!append && !loadAll) refreshFeaturedFromAcp()
        }
    }

    LaunchedEffect(api, compactWidget) {
        if (compactWidget) return@LaunchedEffect
        // Ao abrir, consulta a ACP imediatamente antes de considerar a lista sincronizada.
        refreshFeaturedFromAcp().join()
        while (true) {
            delay(5 * 60 * 1000L)
            if (query.isBlank() && featuredVisible) refreshFeaturedFromAcp().join()
        }
    }

    var detail by remember { mutableStateOf<AcpProduct?>(null) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var detailTime by remember { mutableStateOf<Long?>(null) }
    var detailAttempt by remember { mutableIntStateOf(0) }

    var barcodeDialogProduct by remember { mutableStateOf<com.example.data.Product?>(null) }
    var addToNrdProduct by remember { mutableStateOf<AcpProduct?>(null) }
    var nrdIdentifier by remember { mutableStateOf(NrdIdentifier.BARCODE) }
    var selectedNrdCategories by remember { mutableStateOf<Set<String>>(emptySet()) }
    var nrdCategoriesExpanded by remember { mutableStateOf(false) }
    var nrdSaving by remember { mutableStateOf(false) }
    var nrdError by remember { mutableStateOf<String?>(null) }
    var nrdActionMessage by remember { mutableStateOf<String?>(null) }
    var visualMixImportOpen by rememberSaveable { mutableStateOf(false) }

    fun closeAddToNrd() {
        if (nrdSaving) return
        addToNrdProduct = null
        selectedNrdCategories = emptySet()
        nrdCategoriesExpanded = false
        nrdError = null
    }

    fun prepareAddToNrd(product: AcpProduct) {
        addToNrdProduct = product
        nrdIdentifier = if (product.barcode.isNotBlank()) NrdIdentifier.BARCODE else NrdIdentifier.PRODUCT_CODE
        selectedNrdCategories = emptySet()
        nrdCategoriesExpanded = false
        nrdError = null
        nrdActionMessage = null
    }

    fun closeDetail() {
        selected = null
        detail = null
        campaigns = emptyList()
        integration = null
        detailTime = null
        detailError = null
        detailWarning = null
        syncExpanded = false
        addToNrdProduct = null
        nrdActionMessage = null
    }

    fun openProduct(product: AcpProduct) {
        searchKeyboard.hide()
        closeDetail()
        detailBusy = true
        selected = product
        detailAttempt++
    }

    fun search(index: Int = 0, interactive: Boolean = true, queryOverride: String? = null, sortOverride: AcpSearchDiscountOrder? = null) {
        // Scanner callbacks can run before Compose recomposes after `query = code`.
        // Accept the scanned value directly so the explicit search never reads the
        // previous query from the closure.
        val searchText = (queryOverride ?: query).trim()
        if (searchText.isBlank()) {
            if (interactive) error = "Digite um código, código de barras ou descrição."
            return
        }
        val selectedOrder = sortOverride ?: discountOrder
        searchJob?.cancel()
        val ticket = ++generation
        refreshing = false
        featuredJob?.cancel()
        featuredRefreshJob?.cancel()
        api.stopBackgroundSync()
        featuredVisible = false
        featuredExpanded = false
        if (interactive) {
            busy = true
            lastExplicitQuery = searchText
            searchKeyboard.hide()
        } else {
            // Sugestões nunca prendem a interface nem escondem o teclado.
            busy = true
        }
        error = null
        offersWarning = null
        closeDetail()
        if (index == 0 && canCopyDiagnostic && interactive) api.beginDiagnosticSession()
        searchJob = scope.launch {
            try {
                val result = if (interactive) {
                    // Busca explícita sempre vai direto ao ACP. As sugestões em segundo plano
                    // consultam um conjunto limitado de páginas; a busca completa fica para o botão.
                    api.searchProductsUnifiedFresh(searchText, index, freshStore, forceDescriptionRefresh = index == 0 && sortOverride == null, discountOrder = selectedOrder, validity = offerValidityByKey)
                } else {
                    val clean = com.example.data.storeProductLookupCode(searchText)
                    if (clean.length < 3 && clean.all { it in '0'..'9' }) {
                        // Short typing uses only on-device matches.
                        AcpProductPage(emptyList(), index, 0, 0).withMatchingCodeHints(api, clean)
                    } else api.searchProductsSuggestion(clean, index)
                }
                if (ticket != generation) return@launch

                // Product/all é o caminho crítico. Assim que ele responde, o produto já fica
                // disponível e clicável. Dados complementares não seguram mais a pesquisa.
                page = result
                if (interactive) discountOrder = selectedOrder
                busy = false
                previewCampaignOffers = emptyMap()
                offersLoading = true
                val campaignOffers = try {
                    api.campaignOffersFor(result.items)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: AcpUnauthorized) {
                    if (ticket == generation) onSessionExpired()
                    emptyMap()
                } catch (_: Exception) {
                    if (ticket == generation) offersWarning = "Não foi possível conferir as campanhas. Toque em Atualizar para tentar novamente."
                    emptyMap()
                }
                if (ticket != generation) return@launch
                previewCampaignOffers = campaignOffers
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: AcpUnauthorized) {
                if (ticket == generation) onSessionExpired()
            } catch (failure: Exception) {
                if (ticket == generation) error = acpErrorMessage(failure)
            } finally {
                if (ticket == generation) { busy = false; offersLoading = false }
            }
        }
    }

    fun refreshFromAcp() {
        if (refreshing) return
        searchJob?.cancel()
        val ticket = ++generation
        refreshing = true
        error = null
        refreshMessage = null
        closeDetail()
        searchJob = scope.launch {
            try {
                // Confirma/reutiliza a sessão existente. Se ela expirou, AcpApi renova sem
                // afetar o login do NRD e sem transformar o gesto em logout.
                api.confirmAccess()
                val clean = query.trim()
                if (clean.isBlank()) {
                    // Sem pesquisa aberta, o gesto atualiza justamente os destaques visíveis.
                    featuredRefreshJob?.cancel()
                    val latest = api.featuredOffersPage(page = 0, forceFresh = true)
                    if (ticket != generation) return@launch
                    featuredOffers = latest.items
                    featuredServerPage = 0
                    featuredHasMore = latest.hasMore
                    featuredError = null
                    integration = try { api.integrationInfo() } catch (_: Exception) { null }
                    refreshMessage = "Ofertas em destaque atualizadas agora pelo Sistema."
                } else {
                    val targetPage = page?.pageIndex ?: 0
                    val fresh = api.searchProductsUnifiedFresh(clean, targetPage, freshStore, discountOrder = discountOrder, validity = offerValidityByKey)
                    if (ticket != generation) return@launch
                    page = fresh
                    lastExplicitQuery = clean
                    offersLoading = true
                    offersWarning = null
                    val refreshedOffers = try {
                        api.campaignOffersFor(fresh.items)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (ticket == generation) offersWarning = "Não foi possível conferir as campanhas. Toque em Atualizar para tentar novamente."
                        emptyMap()
                    }
                    if (ticket != generation) return@launch
                    previewCampaignOffers = refreshedOffers
                    refreshMessage = "Preços atualizados agora pelo Sistema."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (ticket == generation) {
                    // Mantém a tela autenticada. O gesto nunca expulsa o usuário da conta.
                    error = acpErrorMessage(failure)
                }
            } finally {
                if (ticket == generation) { refreshing = false; offersLoading = false }
            }
        }
    }

    // Comportamento do editor web: enquanto o nome é digitado, os candidatos aparecem abaixo.
    // Um debounce curto evita uma chamada por tecla, e cada nova digitação cancela a anterior.
    LaunchedEffect(query) {
        val clean = query.trim()
        if (preserveExplicitAcpSearch(clean, lastExplicitQuery)) return@LaunchedEffect
        searchJob?.cancel()
        generation++
        busy = false
        refreshing = false
        offersLoading = false
        offersWarning = null
        previewCampaignOffers = emptyMap()
        page = null
        discountOrder = AcpSearchDiscountOrder.DEFAULT
        if (clean != lastExplicitQuery) lastExplicitQuery = null
        if (clean.isEmpty()) {
            searchJob?.cancel()
            generation++
            busy = false
            page = null
            previewCampaignOffers = emptyMap()
            error = null
            lastExplicitQuery = null
            featuredVisible = !compactWidget
            if (!compactWidget) api.warmFeaturedCatalog()
            return@LaunchedEffect
        }
        if ((clean.length < 2 && clean.any { it !in '0'..'9' }) || clean == lastExplicitQuery) return@LaunchedEffect
        delay(300)
        if (query.trim() == clean && clean != lastExplicitQuery) {
            search(index = 0, interactive = false)
        }
    }

    // Mantém a consulta visível próxima do ACP sem exigir gesto do usuário.
    // O ACP não envia eventos para este cliente; por isso fazemos uma leitura leve e silenciosa
    // somente enquanto existe uma busca aberta. "Atualizar" e pull-to-refresh continuam sendo
    // o caminho imediato, sem aguardar o próximo ciclo.
    LaunchedEffect(api, query, page?.pageIndex, compactWidget, discountOrder) {
        if (compactWidget) return@LaunchedEffect
        while (true) {
            delay(AUTO_PRICE_REFRESH_MILLIS)
            val clean = query.trim()
            val currentPage = page ?: continue
            val ticket = generation
            val limitedPreview = lastExplicitQuery != clean && ('#' in clean || clean.all { it in '0'..'9' })
            if (clean.length < 2 || busy || refreshing || limitedPreview) continue

            try {
                val fresh = api.searchProductsUnifiedFresh(clean, currentPage.pageIndex, freshStore, discountOrder = discountOrder, validity = offerValidityByKey)
                if (ticket != generation || query.trim() != clean || page?.pageIndex != currentPage.pageIndex) continue

                page = fresh
                val currentSelected = selected
                if (currentSelected != null) {
                    fresh.items.firstOrNull { item -> item.id == currentSelected.id }?.let { updated ->
                        detail = updated
                        detailTime = System.currentTimeMillis()
                        selected = updated
                    }
                }

                // Mantém também os selos/condições que já são montados para a lista.
                val refreshedOffers = try {
                    api.campaignOffersFor(fresh.items)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    previewCampaignOffers
                }
                if (ticket == generation && query.trim() == clean && page?.pageIndex == currentPage.pageIndex) {
                    previewCampaignOffers = refreshedOffers
                    offersWarning = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: AcpUnauthorized) {
                onSessionExpired()
                return@LaunchedEffect
            } catch (_: Exception) {
                // Falha automática é silenciosa. O usuário mantém os últimos dados visíveis
                // e ainda pode usar Atualizar/pull-to-refresh para uma tentativa imediata.
            }
        }
    }

    LaunchedEffect(selected, detailAttempt) {
        val requested = selected ?: return@LaunchedEffect
        detail = null
        detailError = null
        detailTime = null
        campaigns = emptyList()
        integration = null
        detailWarning = null
        detailBusy = true
        val warnings = mutableListOf<String>()
        val product = try {
            api.refreshProductFreshForUi(requested, freshStore)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AcpUnauthorized) {
            closeDetail()
            onSessionExpired()
            return@LaunchedEffect
        } catch (failure: Exception) {
            detailError = acpErrorMessage(failure)
            detailBusy = false
            return@LaunchedEffect
        }
        detail = product
        detailTime = System.currentTimeMillis()
        page = page?.let { old ->
            old.copy(items = old.items.map { item ->
                if (item.id == requested.id && item.code == requested.code && item.barcode == requested.barcode) product else item
            })
        }
        try {
            campaigns = api.campaignsFor(product)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AcpUnauthorized) {
            closeDetail()
            onSessionExpired()
            detailBusy = false
            return@LaunchedEffect
        } catch (_: Exception) {
            warnings += "As campanhas não puderam ser consultadas agora."
        }
        try {
            integration = api.integrationInfo()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AcpUnauthorized) {
            closeDetail()
            onSessionExpired()
            detailBusy = false
            return@LaunchedEffect
        } catch (_: Exception) {
            warnings += "O status de sincronização não pôde ser consultado agora."
        } finally {
            detailWarning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" ")
            detailBusy = false
        }
    }

    val result = page
    val resultsListState = rememberLazyListState()
    val widgetFocus = remember { FocusRequester() }
    var didAutoFocus by remember { mutableStateOf(false) }
    LaunchedEffect(compactWidget, autoFocusSearch, inheritedKeyboard?.sheetReady) {
        if (!didAutoFocus && (compactWidget || (autoFocusSearch && inheritedKeyboard?.sheetReady == true)) && !startWithScanner) {
            didAutoFocus = true
            withFrameNanos { }
            widgetFocus.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        }
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { refreshFromAcp() },
        modifier = if (inheritedKeyboard == null) Modifier.fillMaxSize().dismissSearchKeyboardOnOutsideTap(searchKeyboard)
        else Modifier.fillMaxSize()
    ) {
    LazyColumn(
        state = resultsListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it.take(200)
                    lastExplicitQuery = null
                    refreshMessage = null
                    error = null
                },
                placeholder = { Text(searchPlaceholder) },
                supportingText = { Text("Código, EAN, produto#marca ou marca#produto") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (compactWidget && query.isNotEmpty()) {
                            IconButton(onClick = {
                                searchJob?.cancel()
                                generation++
                                query = ""
                                lastExplicitQuery = null
                                page = null
                                error = null
                                refreshMessage = null
                            }) { Icon(Icons.Default.Close, contentDescription = "Limpar busca") }
                        }
                        IconButton(onClick = { searchKeyboard.hide(); scanning = true }, enabled = !busy || compactWidget) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Ler código de barras")
                        }
                    }
                },
                singleLine = true,
                shape = if (isExpressive) RoundedCornerShape(30.dp) else RoundedCornerShape(28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .searchKeyboardField(searchKeyboard)
                    .then(if (compactWidget || autoFocusSearch) Modifier.focusRequester(widgetFocus) else Modifier)
                    .glassSoftShadow(
                        if (isExpressive) RoundedCornerShape(30.dp) else RoundedCornerShape(28.dp),
                        if (isExpressive) 3.dp else 0.dp
                    )
                    .expressiveShadow(
                        if (isExpressive) RoundedCornerShape(30.dp) else RoundedCornerShape(28.dp),
                        7.dp
                    ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() })
            )
        }

        item {
            Button(
                onClick = { search() },
                enabled = !busy && query.isNotBlank(),
                shape = if (isExpressive) RoundedCornerShape(28.dp) else RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (isExpressive) 58.dp else 54.dp)
                    .glassSoftShadow(
                        if (isExpressive) RoundedCornerShape(28.dp) else RoundedCornerShape(26.dp),
                        if (isExpressive) 4.dp else 0.dp
                    )
                    .expressiveShadow(
                        if (isExpressive) RoundedCornerShape(28.dp) else RoundedCornerShape(26.dp),
                        8.dp
                    )
            ) {
                Icon(Icons.Default.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "Pesquisando…" else "Pesquisar produto", fontWeight = FontWeight.Bold)
            }
        }

        featuredError?.let { message ->
            item { Text("Não foi possível atualizar os destaques do Sistema: $message", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }

        if (featuredVisible && (featuredLoading || featuredOffers.isNotEmpty())) {
            item {
                AcpFeaturedOffers(
                    offers = featuredOffers,
                    loading = featuredLoading,
                    expanded = featuredExpanded,
                    sort = featuredSort,
                    intervalSeconds = featuredIntervalSeconds,
                    serverPage = featuredServerPage,
                    hasMore = featuredHasMore,
                    appearance = appearance,
                    validityByOffer = offerValidityByKey,
                    onToggleExpanded = { featuredExpanded = !featuredExpanded },
                    onHide = { featuredVisible = false },
                    onSortChanged = { featuredSort = it },
                    onLoadNextServerPage = { loadFeaturedPage(featuredServerPage + 1, append = true) },
                    onOpen = { openProduct(it.product) }
                )
            }
        } else if (!compactWidget && !featuredVisible) {
            item {
                OutlinedButton(
                    onClick = { featuredVisible = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = if (isExpressive) RoundedCornerShape(26.dp) else RoundedCornerShape(22.dp)
                ) {
                    Text("Mostrar ofertas em destaque", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (!compactWidget) item {
            VisualMixOrderImportButton(
                onClick = { visualMixImportOpen = true }
            )
        }

        // Ferramenta histórica somente do Mestre. A pesquisa é iniciada manualmente
        // e nunca mistura cartazes já impressos com ofertas vigentes.
        if (canAddToNrd && canCopyDiagnostic) {
            item(key = "Sistema-history-evidence") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AcpEvidencePanel(
                        api = api,
                        store = freshStore,
                        exportBusy = historyExportBusy,
                        onExport = onExportHistory
                    )
                    historyExportMessage?.let { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        refreshMessage?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        }
        error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
        if (offersLoading) item { Text("Conferindo ofertas e vigências…", style = MaterialTheme.typography.bodySmall) }
        offersWarning?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }

        if (result != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Consulta: ${acpQueryTime(result.queriedAtMillis)}", style = MaterialTheme.typography.bodySmall)
                        if (result.partial) Text("Resultados parciais · refine a busca ou toque em Pesquisar produto.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        if (result.items.isNotEmpty()) {
                            val label = if (result.items.size == 1) "resultado nesta página" else "resultados nesta página"
                            Text("${result.items.size} $label", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Box {
                        TextButton(onClick = { discountMenu = true }, enabled = !busy && !refreshing && result.items.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(if (discountOrder == AcpSearchDiscountOrder.DEFAULT) "Desconto" else discountOrder.label,
                                maxLines = 2, style = MaterialTheme.typography.labelMedium)
                        }
                        DropdownMenu(expanded = discountMenu, onDismissRequest = { discountMenu = false }) {
                            AcpSearchDiscountOrder.entries.forEach { order ->
                                DropdownMenuItem(text = { Text(order.label) }, onClick = {
                                    discountMenu = false
                                    search(index = 0, sortOverride = order)
                                })
                            }
                        }
                    }
                    TextButton(
                        onClick = { refreshFromAcp() },
                        enabled = !busy && !refreshing,
                        shape = if (isExpressive) RoundedCornerShape(18.dp) else MaterialTheme.shapes.small,
                        colors = ButtonDefaults.textButtonColors(
                            containerColor = if (isExpressive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                            contentColor = if (isExpressive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                        )
                    ) { Text("Atualizar") }
                }
            }
        }

        if (result == null && !busy && error == null) {
            item { Text("Digite parte de um código ou use produto#marca em qualquer ordem, como chocolate#kitkat.") }
        }
        if (result != null && result.items.isEmpty() && result.codeHints.isEmpty() && !busy && error == null) {
            item {
                val clean = query.trim()
                Text(when {
                    clean.isNotEmpty() && clean.all { it in '0'..'9' } ->
                        "Nenhum EAN ou código interno compatível nos resultados disponíveis."
                    '#' in query && lastExplicitQuery != clean ->
                        "Nenhuma sugestão nesta página. Toque em Pesquisar produto para consultar todos os resultados."
                    result.partial -> "Nenhum resultado confirmado nesta busca limitada. Refine os termos ou toque em Pesquisar produto."
                    else -> "Nenhum produto compatível. Confira se digitou o código, o produto ou a marca corretamente."
                })
            }
        }

        itemsIndexed(result?.items.orEmpty(), key = { index, product -> "${product.id}:$index" }) { _, product ->
            val previewOffers = product.visibleOffers(previewCampaignOffers[product.id].orEmpty(), savedValidity = { family ->
                offerValidityByKey[AcpOfferValidityStore.keyFor(product.description, family)]
            })
            val shareLayer = rememberGraphicsLayer()
            val resultCardShape = if (isExpressive) {
                RoundedCornerShape(
                    when {
                        screenProfile.veryCompact -> 22.dp
                        screenProfile.compact -> 24.dp
                        else -> 30.dp
                    }
                )
            } else {
                MaterialTheme.shapes.medium
            }
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassSoftShadow(resultCardShape, if (isExpressive) 3.dp else 0.dp)
                    .expressiveShadow(resultCardShape, 6.dp)
                    .drawWithContent {
                        shareLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(shareLayer)
                    }
                    .combinedClickable(
                        enabled = !busy,
                        onClick = { openProduct(product) },
                        onLongClick = {
                            scope.launch {
                                val copied = copyProductCardToClipboard(
                                    context = context,
                                    layer = shareLayer,
                                    productName = product.description
                                )
                                Toast.makeText(
                                    context,
                                    if (copied) "Copiado na Área de Transferência"
                                    else "Não foi possível copiar o quadradinho.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ),
                shape = resultCardShape,
                colors = CardDefaults.outlinedCardColors(
                    containerColor = when {
                        glassStyle.enabled -> MaterialTheme.colorScheme.surface
                        isExpressive -> MaterialTheme.colorScheme.surfaceContainerLow
                        else -> MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isExpressive) {
                                if (screenProfile.compact) 14.dp else 16.dp
                            } else {
                                10.dp
                            },
                            vertical = if (isExpressive) {
                                if (screenProfile.compact) 13.dp else 15.dp
                            } else {
                                10.dp
                            }
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isExpressive) 6.dp else 4.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AutomaticProductThumbnail(product.code, product.description, product.barcode, product.imageUrl, Modifier.size(56.dp))
                        Text(
                            ProductStandards.formatProductName(product.description),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isExpressive) FontWeight.ExtraBold else FontWeight.Normal
                        )
                    }
                    AcpResultCodes(product.code, product.barcode, query)
                    if (discountOrder != AcpSearchDiscountOrder.DEFAULT) {
                        val best = previewOffers.mapNotNull { offer -> offer.comparableDiscountPercent()?.let { offer to it } }
                            .maxByOrNull { it.second }
                        best?.let { (offer, percent) ->
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                                Text("${percent.setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')}% de desconto • ${offer.title}",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                    if (previewOffers.none { it.price != null }) Surface(
                        shape = if (isExpressive) {
                            RoundedCornerShape(if (screenProfile.compact) 14.dp else 18.dp)
                        } else {
                            MaterialTheme.shapes.small
                        },
                        color = if (isExpressive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                        contentColor = if (isExpressive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    ) {
                        Text(
                            "${if (offersLoading || offersWarning != null) "Preço cadastrado" else "Preço"}: ${product.normalPrice(fallback = offerValidityByKey[AcpOfferValidityStore.keyFor(product.description, AcpOfferFamily.DE_POR)])?.brl() ?: "não informado"}${product.unit?.let { " / $it" } ?: ""}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isExpressive) FontWeight.ExtraBold else FontWeight.Normal,
                            modifier = Modifier.padding(
                                horizontal = if (isExpressive) {
                                    if (screenProfile.compact) 11.dp else 12.dp
                                } else {
                                    0.dp
                                },
                                vertical = if (isExpressive) {
                                    if (screenProfile.compact) 8.dp else 9.dp
                                } else {
                                    0.dp
                                }
                            )
                        )
                    }
                    product.unitLimitPerCPF?.takeIf { it.signum() > 0 }?.let {
                        Text("Limite: ${it.quantity()} un. por CPF", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewOffers.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        previewOffers.forEach { offer ->
                            AcpOfferPoster(
                                offer = offer,
                                compact = true,
                                productName = product.description,
                                banner = appearance.activeOfferBanner(offer.bannerKey),
                                validityOverride = offer.validityFor(product,
                                    offerValidityByKey[AcpOfferValidityStore.keyFor(product.description, offer.family)]
                                )
                            )
                        }
                    } else if (!offersLoading && offersWarning == null) {
                        val standardBanner = appearance.activeOfferBanner(com.example.data.OFFER_BANNER_STANDARD)
                        if (standardBanner != null) {
                            AcpOfferPoster(
                                offer = AcpOffer(
                                    "Preço cadastrado",
                                    "Produto sem promoção especial.",
                                    product.value
                                ),
                                compact = true,
                                productName = product.description,
                                banner = standardBanner,
                                // Regular price is not a promotion: never show expired manual offer dates.
                                validityOverride = null
                            )
                        } else {
                            Text("Sem promoção explícita identificada no cadastro do produto.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(
                        "Ver ficha completa",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isExpressive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        fontWeight = if (isExpressive) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        if (result != null && result.codeHints.isNotEmpty()) {
            item { Text("Códigos compatíveis · toque para consultar o preço", style = MaterialTheme.typography.labelLarge) }
            itemsIndexed(result.codeHints, key = { index, hint -> "code-hint:${hint.code}:${hint.barcode}:$index" }) { _, hint ->
                OutlinedCard(
                    onClick = { openProduct(hint.asProduct()) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(ProductStandards.formatProductName(hint.description), style = MaterialTheme.typography.titleMedium)
                        AcpResultCodes(hint.code, hint.barcode, query)
                    }
                }
            }
        }

        if (result != null && result.totalPages > 1) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            search(result.pageIndex - 1)
                            scope.launch { resultsListState.animateScrollToItem(0) }
                        },
                        enabled = !busy && result.pageIndex > 0
                    ) { Text("Anterior") }
                    Text("${result.pageIndex + 1} / ${result.totalPages}", style = MaterialTheme.typography.labelLarge)
                    TextButton(
                        onClick = {
                            search(result.pageIndex + 1)
                            scope.launch { resultsListState.animateScrollToItem(0) }
                        },
                        enabled = !busy && result.pageIndex + 1 < result.totalPages
                    ) { Text("Próxima") }
                }
            }
        }
    }
    }

    if (!compactWidget) VisualMixOrderImportHost(
        api = api,
        open = visualMixImportOpen,
        externalPdfUri = externalPdfUri,
        externalPdfRequestKey = externalPdfRequestKey,
        onExternalPdfConsumed = onExternalPdfConsumed,
        onDismiss = { visualMixImportOpen = false }
    )

    if (scanning) {
        AcpBarcodeScanner(
            onDismiss = { scanning = false },
            onResult = { code ->
                scanning = false
                // Start with the decoded value directly, before changing the text field.
                // This prevents a recomposition from treating the scan as a typed search.
                search(queryOverride = code)
                query = code
            }
        )
    }

    selected?.let { requested ->
        AlertDialog(
            onDismissRequest = { closeDetail() },
            modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 560.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            title = { SelectionContainer { Text(ProductStandards.formatProductName(detail?.description ?: requested.description)) } },
            text = {
                SelectionContainer {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (detail == null && detailBusy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Consultando preços…")
                    }
                    detailError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                        Text("Não foi possível confirmar os preços agora.")
                        TextButton(onClick = { openProduct(requested) }) { Text("Tentar novamente") }
                    }
                    detail?.let { product ->
                        detailTime?.let { Text("Consultado em ${acpQueryTime(it)}", style = MaterialTheme.typography.bodySmall) }
                        NrdTwoActionLayout(
                            stackOnCompact = true,
                            first = { actionModifier ->
                                TextButton(
                                    onClick = { openProduct(product) },
                                    enabled = !detailBusy,
                                    modifier = actionModifier
                                ) { Text("Atualizar preços", maxLines = 2) }
                            },
                            second = { actionModifier ->
                                OutlinedButton(
                                    onClick = {
                                        val barcodeValue = product.barcode.ifBlank { product.code }.trim()
                                        if (barcodeValue.isNotBlank()) {
                                            barcodeDialogProduct = com.example.data.Product(
                                                code = barcodeValue,
                                                name = product.description,
                                                searchName = product.description.lowercase(Locale.getDefault()),
                                                category = product.categories.firstOrNull().orEmpty().ifBlank { "Varejo" },
                                                unit = product.unit ?: "un"
                                            )
                                        }
                                    },
                                    enabled = !detailBusy && (product.barcode.isNotBlank() || product.code.isNotBlank()),
                                    modifier = actionModifier
                                ) { Text("Ver Cód Barra", maxLines = 2) }
                            }
                        )
                        if (canAddToNrd) {
                            OutlinedButton(
                                onClick = { prepareAddToNrd(product) },
                                enabled = !detailBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Adicionar ao NRD")
                            }
                        }
                        nrdActionMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                        AcpCommercialProductContent(
                            item = product,
                            additionalOffers = campaigns.flatMap { it.offersFor(product) },
                            bannerFor = { offer -> appearance.activeOfferBanner(offer.bannerKey) },
                            showAdminDetails = canCopyDiagnostic
                        )
                        HorizontalDivider()
                        ActiveFlyerOffersForAcpProduct(product)
                        if (canCopyDiagnostic) OutlinedCard(onClick = { syncExpanded = !syncExpanded }, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Sincronização", style = MaterialTheme.typography.titleMedium)
                                    Text(if (syncExpanded) "▲" else "▼")
                                }
                                if (syncExpanded) {
                                    if (detailBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                                    integration?.let { info ->
                                        Text("Código de status: ${info.status?.toString() ?: "não informado"}")
                                        Text("Última execução: ${acpDateLabel(info.lastRun, includeTime = true) ?: "não informada"}")
                                        Text("Última execução completa: ${acpDateLabel(info.lastCompleteRun, includeTime = true) ?: "não informada"}")
                                        info.message?.let { Text("Mensagem: $it") }
                                        info.id?.let { Text("ID da integração: $it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                    if (!detailBusy && integration == null) Text("Status de sincronização indisponível.")
                                }
                            }
                        }

                        if (campaigns.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Campanhas vinculadas", style = MaterialTheme.typography.titleMedium)
                            campaigns.forEach { campaign ->
                                ElevatedCard(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(systemDisplayText(campaign.name, canCopyDiagnostic), style = MaterialTheme.typography.titleSmall)
                                        campaign.code?.let { Text("Código: $it") }
                                        campaign.description?.takeIf { it != campaign.name }?.let { Text(systemDisplayText(it, canCopyDiagnostic)) }
                                        Text("Início: ${acpDateLabel(campaign.startDate) ?: "não informado"} • Fim: ${acpDateLabel(campaign.endDate) ?: "não informado"}")
                                        Text("Ativa: ${campaign.active?.let { if (it) "sim" else "não" } ?: "não informado"} • Autoexclusão: ${campaign.autoExclusion?.let { if (it) "sim" else "não informado"} }")
                                        val rules = campaign.productRules.count { it.matches(product) }
                                        if (rules > 0) {
                                            Text("Regras promocionais vinculadas ao produto: $rules", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                        detailWarning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
                }
            },
            confirmButton = { TextButton(onClick = { closeDetail() }) { Text("Fechar") } }
        )
    }

    barcodeDialogProduct?.let { barcodeProduct ->
        ProductBarcodeDialog(
            product = barcodeProduct,
            onDismiss = { barcodeDialogProduct = null }
        )
    }

    addToNrdProduct?.let { product ->
        val selectedCode = when (nrdIdentifier) {
            NrdIdentifier.BARCODE -> product.barcode
            NrdIdentifier.PRODUCT_CODE -> product.code
        }.trim()
        val orderedCategories = activeNrdCategories.filter { it in selectedNrdCategories }
        AlertDialog(
            onDismissRequest = { closeAddToNrd() },
            title = { Text("Adicionar ao NRD") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(ProductStandards.normalizeProductName(product.description), style = MaterialTheme.typography.titleMedium)
                    Text("Código do produto: ${product.code.ifBlank { "não informado" }}")
                    Text("Código de barras: ${product.barcode.ifBlank { "não informado" }}")
                    HorizontalDivider()
                    Text("Código que será usado no NRD", style = MaterialTheme.typography.titleSmall)
                    if (product.barcode.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = nrdIdentifier == NrdIdentifier.BARCODE,
                                onClick = { if (!nrdSaving) nrdIdentifier = NrdIdentifier.BARCODE },
                                enabled = !nrdSaving
                            )
                            Text("Código de barras • ${product.barcode}")
                        }
                    }
                    if (product.code.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = nrdIdentifier == NrdIdentifier.PRODUCT_CODE,
                                onClick = { if (!nrdSaving) nrdIdentifier = NrdIdentifier.PRODUCT_CODE },
                                enabled = !nrdSaving
                            )
                            Text("Código do produto • ${product.code}")
                        }
                    }

                    OutlinedCard(
                        onClick = { if (!nrdSaving) nrdCategoriesExpanded = !nrdCategoriesExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Categorias (${selectedNrdCategories.size})", style = MaterialTheme.typography.titleSmall)
                                Text(if (nrdCategoriesExpanded) "▲" else "▼")
                            }
                            if (selectedNrdCategories.isNotEmpty() && !nrdCategoriesExpanded) {
                                Text(orderedCategories.joinToString(), style = MaterialTheme.typography.bodySmall)
                            }
                            if (nrdCategoriesExpanded) {
                                if (activeNrdCategories.isEmpty()) {
                                    Text("Nenhuma categoria ativa disponível no NRD.", color = MaterialTheme.colorScheme.error)
                                } else {
                                    activeNrdCategories.forEach { categoryName ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(
                                                checked = categoryName in selectedNrdCategories,
                                                onCheckedChange = { checked ->
                                                    if (!nrdSaving) {
                                                        selectedNrdCategories = if (checked) {
                                                            selectedNrdCategories + categoryName
                                                        } else {
                                                            selectedNrdCategories - categoryName
                                                        }
                                                    }
                                                },
                                                enabled = !nrdSaving
                                            )
                                            Text(categoryName)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (orderedCategories.isNotEmpty()) {
                        Text("O produto aparecerá em: ${orderedCategories.joinToString()}.", style = MaterialTheme.typography.bodySmall)
                    }
                    nrdError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (nrdSaving) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !nrdSaving && selectedCode.isNotBlank() && orderedCategories.isNotEmpty(),
                    onClick = {
                        nrdSaving = true
                        nrdError = null
                        scope.launch {
                            try {
                                val result = NrdProductImportService.addProduct(
                                    name = product.description,
                                    code = selectedCode,
                                    categories = orderedCategories
                                )
                                if (result.success) {
                                    nrdActionMessage = "Produto adicionado ao NRD em ${orderedCategories.size} categoria(s)."
                                    addToNrdProduct = null
                                    selectedNrdCategories = emptySet()
                                    nrdCategoriesExpanded = false
                                } else {
                                    nrdError = result.message ?: "Não foi possível adicionar o produto ao NRD."
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                nrdError = "Não foi possível adicionar o produto ao NRD."
                            } finally {
                                nrdSaving = false
                            }
                        }
                    }
                ) { Text(if (nrdSaving) "Salvando…" else "Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { closeAddToNrd() }, enabled = !nrdSaving) { Text("Cancelar") }
            }
        )
    }
}


internal suspend fun copyProductCardToClipboard(
    context: android.content.Context,
    layer: androidx.compose.ui.graphics.layer.GraphicsLayer,
    productName: String,
    backgroundColor: Int? = null
): Boolean = runCatching {
    val imageBitmap = layer.toImageBitmap()
    val bitmap = imageBitmap.asAndroidBitmap()
    val exportBitmap = if (backgroundColor == null) {
        bitmap
    } else {
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { flattened ->
            Canvas(flattened).apply {
                drawColor(backgroundColor)
                drawBitmap(bitmap, 0f, 0f, null)
            }
        }
    }
    val file = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        directory.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > 24 * 60 * 60 * 1000L) old.delete()
        }
        val safeName = productName
            .lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .ifBlank { "produto" }
        File(directory, "nrd-${safeName}-${System.currentTimeMillis()}.png").also { target ->
            FileOutputStream(target).use { output ->
                check(exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        }
    }
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, "Produto NRD", uri))
    true
}.getOrDefault(false)

@Composable
private fun AcpResultCodes(code: String, barcode: String, query: String) {
    val digits = com.example.data.storeProductLookupCode(query)
        .takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }
    val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    val identifiers = buildAnnotatedString {
        val fields = listOf("Código interno" to code, "EAN" to barcode).filter { it.second.isNotBlank() }
            .sortedByDescending { (_, number) -> digits != null && number.contains(digits) }
        for ((index, field) in fields.withIndex()) {
            if (index > 0) append(" • ")
            append(field.first)
            append(": ")
            val number = field.second
            val start = if (digits == null) -1 else number.indexOf(digits)
            if (start < 0 || digits == null) append(number)
            else {
                append(number.substring(0, start))
                withStyle(highlight) { append(digits) }
                append(number.substring(start + digits.length))
            }
        }
        if (fields.isEmpty()) append("Código interno não informado")
    }
    Text(identifiers, style = MaterialTheme.typography.bodySmall)
}

private suspend fun AcpApi.searchProductsUnifiedFresh(
    query: String,
    pageIndex: Int,
    store: AcpSecureStore,
    forceDescriptionRefresh: Boolean = true,
    discountOrder: AcpSearchDiscountOrder = AcpSearchDiscountOrder.DEFAULT,
    validity: Map<String, AcpOfferValidity> = emptyMap()
): AcpProductPage {
    val clean = com.example.data.storeProductLookupCode(query)
    require(clean.isNotBlank() && clean.length <= 200 && pageIndex >= 0)
    if (forceDescriptionRefresh) campaignSnapshot = null
    if (!clean.all { it in '0'..'9' }) {
        val result = searchProducts(AcpSearchField.DESCRIPTION, clean, null, pageIndex, forceFresh = forceDescriptionRefresh)
        if (discountOrder == AcpSearchDiscountOrder.DEFAULT) return result
        val snapshot = descriptionSearchSnapshot?.takeIf { it.query == clean && it.categoryId == null }
            ?: throw AcpFailure("Faça a pesquisa novamente para ordenar todos os resultados.")
        val sorted = sortDiscountMatches(snapshot.items, discountOrder, validity)
        return snapshot.copy(items = sorted).page(pageIndex)
    }

    // Numeric consultation always asks both fields. Invalidate only these two visible queries.
    for (field in listOf(AcpSearchField.BARCODE, AcpSearchField.CODE)) {
        val parameters = listOf("pageSize" to "20", "pageIndex" to pageIndex.toString(), field.parameter to clean)
        store.clear(acpResponseCacheName("Product/all", parameters))
    }
    if (discountOrder == AcpSearchDiscountOrder.DEFAULT) return searchConsultationCodes(clean, pageIndex)
    val first = searchConsultationCodes(clean, 0)
    if (first.totalPages > 10) throw AcpFailure("Refine o código para ordenar todos os descontos sem uma consulta muito longa.")
    val all = first.items.toMutableList()
    for (i in 1 until first.totalPages) {
        val next = searchConsultationCodes(clean, i)
        if (next.totalPages != first.totalPages || next.items.isEmpty()) throw AcpFailure("Os resultados mudaram. Atualize a pesquisa.")
        all += next.items
    }
    val ordered = sortDiscountMatches(all.distinctBy { it.code to it.barcode }, discountOrder, validity)
    val count = ordered.size
    val pages = (count + 19) / 20
    val target = pageIndex.coerceIn(0,(pages-1).coerceAtLeast(0))
    return AcpProductPage(ordered.drop(target*20).take(20),target,pages,count,first.queriedAtMillis,first.codeHints)
}

private suspend fun AcpApi.sortDiscountMatches(
    matches: List<AcpProduct>, order: AcpSearchDiscountOrder, validity: Map<String,AcpOfferValidity>
): List<AcpProduct> {
    // At most the already-bounded, filtered search snapshot (no catalog scan).
    // Supplemental offers are loaded once for the matches, and verified direct
    // prices still work if supplemental campaigns are temporarily unavailable.
    val additional = try { withContext(Dispatchers.Default) { campaignOffersFor(matches) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (unauthorized: AcpUnauthorized) { throw unauthorized }
        catch (_: Exception) { emptyMap() }
    return withContext(Dispatchers.Default) {
        matches.orderedByDiscount(order,additional,{ product,family -> validity[AcpOfferValidityStore.keyFor(product.description,family)] })
    }
}

private suspend fun AcpApi.refreshProductFreshForUi(selected: AcpProduct, store: AcpSecureStore): AcpProduct {
    val filters = buildList {
        if (selected.code.isNotBlank()) add("code" to selected.code)
        if (selected.barcode.isNotBlank()) add("barCode" to selected.barcode)
    }
    if (filters.isEmpty()) throw AcpFailure("Produto sem código para atualizar. Faça uma nova busca.")
    val matches = mutableListOf<AcpProduct>()
    for (index in 0 until 10) {
        val page = AcpProductParser.page(
            getFreshForUi(store, "Product/all", filters + listOf("pageIndex" to index.toString(), "pageSize" to "50")),
            index
        )
        matches.addAll(page.items.filter { candidate ->
            (selected.code.isBlank() || candidate.code == selected.code) &&
                (selected.barcode.isBlank() || candidate.barcode == selected.barcode)
        })
        if (matches.size > 1) {
            throw AcpFailure("A consulta retornou mais de um cadastro com esses códigos. Confira o produto no sistema.")
        }
        if (page.items.isEmpty() || index + 1 >= page.totalPages) {
            return matches.singleOrNull()
                ?: throw AcpFailure("Produto não encontrado na atualização. Faça uma nova busca.")
        }
    }
    throw AcpFailure("Não foi possível confirmar o produto entre os resultados. Refine a busca.")
}

private suspend fun AcpApi.getFreshForUi(
    store: AcpSecureStore,
    path: String,
    parameters: List<Pair<String, String>>
): org.json.JSONObject {
    store.clear(acpResponseCacheName(path, parameters))
    return get(path, parameters)
}

private fun acpResponseCacheName(path: String, parameters: List<Pair<String, String>>): String {
    val rawKey = buildString {
        append(path)
        parameters.sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second }).forEach { (key, value) ->
            append('|').append(key).append('=').append(value)
        }
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(rawKey.toByteArray(Charsets.UTF_8))
    val hex = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return "response_cache_$hex"
}

private fun acpQueryTime(value: Long): String =
    SimpleDateFormat("dd/MM HH:mm:ss", Locale("pt", "BR")).format(Date(value))

@Composable
private fun AcpFeaturedOffers(
    offers: List<AcpFeaturedOffer>,
    loading: Boolean,
    expanded: Boolean,
    sort: AcpFeaturedSort,
    intervalSeconds: Int,
    serverPage: Int,
    hasMore: Boolean,
    appearance: AppearanceSettings,
    validityByOffer: Map<String, AcpOfferValidity>,
    onToggleExpanded: () -> Unit,
    onHide: () -> Unit,
    onSortChanged: (AcpFeaturedSort) -> Unit,
    onLoadNextServerPage: () -> Unit,
    onOpen: (AcpFeaturedOffer) -> Unit
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val compactScreen = screenWidthDp < 420
    val featuredCardWidth = (screenWidthDp - 48).coerceIn(220, 280).dp
    val orderedOffers = remember(offers, sort, validityByOffer) {
        val comparator = when (sort) {
            AcpFeaturedSort.MAIOR_DESCONTO -> compareByDescending<AcpFeaturedOffer> { it.discountAmount() }
            AcpFeaturedSort.MENOS_DESCONTO -> compareBy<AcpFeaturedOffer> { it.discountAmount() }
            AcpFeaturedSort.NOME -> compareBy<AcpFeaturedOffer> { it.product.description.lowercase() }
            AcpFeaturedSort.MENOR_PRECO -> compareBy<AcpFeaturedOffer> { it.offer.price }
            AcpFeaturedSort.MAIOR_PRECO -> compareByDescending<AcpFeaturedOffer> { it.offer.price }
        }
        offers
            .filter { item ->
                val saved = validityByOffer[AcpOfferValidityStore.keyFor(item.product.description, item.offer.family)]
                item.product.isWithinOfferValidity(saved)
            }
            .sortedWith(comparator.thenBy { it.product.description })
    }
    var filterMenuExpanded by remember { mutableStateOf(false) }
    var expandedPage by rememberSaveable { mutableIntStateOf(0) }
    val pages = remember(orderedOffers) { orderedOffers.chunked(30) }
    val displayPage = expandedPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val carouselOffers = orderedOffers.take(20)
    val carouselState = rememberLazyListState()

    LaunchedEffect(carouselOffers, intervalSeconds, expanded) {
        if (expanded || carouselOffers.size < 2) return@LaunchedEffect
        while (true) {
            delay(intervalSeconds * 1000L)
            val next = (carouselState.firstVisibleItemIndex + 1) % carouselOffers.size
            carouselState.animateScrollToItem(next)
        }
    }

    LaunchedEffect(serverPage) {
        if (serverPage == 0) expandedPage = 0
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (compactScreen) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Ofertas em destaque", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Condições promocionais informadas pelo Sistema", style = MaterialTheme.typography.bodySmall)
            }
            if (offers.isNotEmpty()) {
                AcpFeaturedOfferActions(
                    sort = sort,
                    expanded = expanded,
                    onSortChanged = onSortChanged,
                    onHide = onHide,
                    onToggleExpanded = onToggleExpanded,
                    filterMenuExpanded = filterMenuExpanded,
                    onFilterMenuExpandedChange = { filterMenuExpanded = it }
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Ofertas em destaque", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Condições promocionais informadas pelo Sistema", style = MaterialTheme.typography.bodySmall)
                }
                if (offers.isNotEmpty()) {
                    AcpFeaturedOfferActions(
                        modifier = Modifier.widthIn(max = 240.dp),
                        sort = sort,
                        expanded = expanded,
                        onSortChanged = onSortChanged,
                        onHide = onHide,
                        onToggleExpanded = onToggleExpanded,
                        filterMenuExpanded = filterMenuExpanded,
                        onFilterMenuExpandedChange = { filterMenuExpanded = it }
                    )
                }
            }
        }
        if (loading && offers.isEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.getOrNull(displayPage).orEmpty().forEach { item ->
                    AcpFeaturedOfferCard(
                        item,
                        appearance,
                        item.product.offerValidityOr(validityByOffer[AcpOfferValidityStore.keyFor(item.product.description, item.offer.family)]),
                        onOpen
                    )
                }
                if (pages.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(displayPage, pages.size, hasMore, loading) {
                                var handled = false
                                detectHorizontalDragGestures { _, dragAmount ->
                                    if (!handled && dragAmount < -80f) {
                                        if (displayPage < pages.lastIndex) expandedPage++
                                        else if (hasMore && !loading) onLoadNextServerPage()
                                        handled = true
                                    }
                                    if (!handled && dragAmount > 80f && displayPage > 0) {
                                        expandedPage--
                                        handled = true
                                    }
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = { expandedPage-- },
                            enabled = displayPage > 0 && !loading
                        ) { Text("Anterior") }
                        Text("Página ${displayPage + 1}/${pages.size}", style = MaterialTheme.typography.labelMedium)
                        TextButton(
                            onClick = {
                                if (displayPage < pages.lastIndex) expandedPage++ else onLoadNextServerPage()
                            },
                            enabled = !loading && (displayPage < pages.lastIndex || hasMore)
                        ) { Text(if (displayPage < pages.lastIndex) "Próxima" else "Mais ofertas") }
                    }
                }
            }
        } else {
            LazyRow(
                state = carouselState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(carouselOffers, key = { "${it.product.id}:${it.offer.family}" }) { item ->
                    Box(modifier = Modifier.width(featuredCardWidth)) {
                        AcpFeaturedOfferCard(
                            item,
                            appearance,
                            item.product.offerValidityOr(validityByOffer[AcpOfferValidityStore.keyFor(item.product.description, item.offer.family)]),
                            onOpen
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AcpFeaturedOfferActions(
    modifier: Modifier = Modifier,
    sort: AcpFeaturedSort,
    expanded: Boolean,
    onSortChanged: (AcpFeaturedSort) -> Unit,
    onHide: () -> Unit,
    onToggleExpanded: () -> Unit,
    filterMenuExpanded: Boolean,
    onFilterMenuExpandedChange: (Boolean) -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            TextButton(
                onClick = { onFilterMenuExpandedChange(true) },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) { Text("Filtro") }
            DropdownMenu(
                expanded = filterMenuExpanded,
                onDismissRequest = { onFilterMenuExpandedChange(false) }
            ) {
                AcpFeaturedSort.values().forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onSortChanged(option)
                            onFilterMenuExpandedChange(false)
                        },
                        trailingIcon = if (option == sort) ({ Text("✓") }) else null
                    )
                }
            }
        }
        TextButton(
            onClick = onHide,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) { Text("Ocultar") }
        TextButton(
            onClick = onToggleExpanded,
            modifier = Modifier.weight(1.2f),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) { Text(if (expanded) "Ver menos" else "Ver todos") }
    }
}

private fun AcpFeaturedOffer.discountAmount(): java.math.BigDecimal {
    val reference = offer.referencePrice ?: return java.math.BigDecimal.ZERO
    val price = offer.price ?: return java.math.BigDecimal.ZERO
    return reference.subtract(price)
}

@Composable
private fun AcpFeaturedOfferCard(
    item: AcpFeaturedOffer,
    appearance: AppearanceSettings,
    validity: AcpOfferValidity?,
    onOpen: (AcpFeaturedOffer) -> Unit
) {
    val expressive = LocalExpressiveStyle.current.enabled
    val glassStyle = LocalGlassSoftStyle.current
    val profile = rememberNrdScreenProfile()
    val cardShape = if (expressive) {
        RoundedCornerShape(
            when {
                profile.veryCompact -> 20.dp
                profile.compact -> 22.dp
                else -> 28.dp
            }
        )
    } else {
        MaterialTheme.shapes.medium
    }
    OutlinedCard(
        onClick = { onOpen(item) },
        modifier = Modifier
            .fillMaxWidth()
            .glassSoftShadow(cardShape, if (expressive) 3.dp else 0.dp)
            .expressiveShadow(cardShape, 6.dp),
        shape = cardShape,
        colors = CardDefaults.outlinedCardColors(
            containerColor = when {
                glassStyle.enabled -> MaterialTheme.colorScheme.surface
                expressive -> MaterialTheme.colorScheme.surfaceContainerLow
                else -> MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (expressive) {
                        if (profile.compact) 13.dp else 15.dp
                    } else {
                        10.dp
                    },
                    vertical = if (expressive) {
                        if (profile.compact) 12.dp else 14.dp
                    } else {
                        10.dp
                    }
                ),
            verticalArrangement = Arrangement.spacedBy(if (expressive) 7.dp else 5.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AutomaticProductThumbnail(item.product.code, item.product.description, item.product.barcode, item.product.imageUrl, Modifier.size(48.dp))
                Text(
                    ProductStandards.formatProductName(item.product.description),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (expressive) FontWeight.ExtraBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f).heightIn(min = if (expressive) 44.dp else 40.dp)
                )
            }
            Text(
                "Código: ${item.product.code.ifBlank { "não informado" }}" +
                    item.product.barcode.takeIf { it.isNotBlank() }?.let { " • EAN: $it" }.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 20.dp)
            )
            AcpOfferPoster(
                offer = item.offer,
                compact = true,
                productName = item.product.description,
                banner = appearance.activeOfferBanner(item.offer.bannerKey),
                validityOverride = validity
            )
            Text("Toque para ver todas as condições", style = MaterialTheme.typography.labelSmall)
        }
    }
}
