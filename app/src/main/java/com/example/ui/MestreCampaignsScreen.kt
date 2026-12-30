package com.example.ui

import com.example.data.acp.systemDisplayText

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.RestrictedAccessRepository
import com.example.data.acp.AcpGatewayClient
import com.example.data.acp.campaignPricePresentation
import com.example.data.acp.campaignPageAfterSwipe
import com.example.data.acp.campaignProductPage
import com.example.data.acp.AcpUnauthorized
import com.example.data.acp.MasterCampaign
import com.example.data.acp.MasterCampaignItem
import com.example.data.acp.MasterCampaignPeriod
import com.example.data.acp.MasterCampaignSort
import com.example.data.acp.MasterCampaignSnapshot
import com.example.data.acp.compareCampaignDates
import com.example.data.acp.campaignSearchTerms
import com.example.data.acp.campaignTitleDateMismatch
import com.example.data.acp.exactMasterCampaignUid
import com.example.data.acp.natalCampaignDate
import com.example.data.acp.natalCampaignZone
import com.example.data.acp.sortCampaignProductsByName
import com.example.data.acp.verifiedCampaignDate
import com.example.data.promotions.strictImageEan
import com.example.util.CampaignNotifications
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

private fun liveMasterUid(auth: FirebaseAuth) =
    auth.currentUser?.let { exactMasterCampaignUid(it.email, it.uid) }

@Composable
internal fun MestreCampaignsScreen(modifier: Modifier = Modifier) {
    val auth = remember { FirebaseAuth.getInstance() }
    var owner by remember(auth) { mutableStateOf(liveMasterUid(auth)) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { owner = liveMasterUid(it) }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    AcpCampaignsPage(
        allowedUid = owner,
        mayAccess = { owner != null && liveMasterUid(auth) == owner },
        showDiagnostics = true,
        modifier = modifier
    )
}

@Composable
internal fun AcpCampaignsPage(
    allowedUid: String?,
    mayAccess: () -> Boolean,
    showDiagnostics: Boolean,
    modifier: Modifier = Modifier,
    requestedCampaignId: String? = null,
    onRequestedCampaignConsumed: () -> Unit = {}
) {
    if (allowedUid == null || !mayAccess()) {
        Text("Esta conta não tem acesso às campanhas.", modifier.padding(16.dp))
        return
    }
    key(allowedUid, showDiagnostics) {
        AuthorizedAcpCampaignsPage(allowedUid, mayAccess, showDiagnostics, modifier, requestedCampaignId, onRequestedCampaignConsumed)
    }
}

@Composable
private fun AuthorizedAcpCampaignsPage(
    ownerUid: String,
    mayAccess: () -> Boolean,
    showDiagnostics: Boolean,
    modifier: Modifier,
    requestedCampaignId: String?,
    onRequestedCampaignConsumed: () -> Unit
) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    val accessCheck by rememberUpdatedState(mayAccess)
    val client = remember(auth, ownerUid) {
        AcpGatewayClient(
            tokenProvider = {
                auth.currentUser?.takeIf { it.uid == ownerUid && accessCheck() }
                    ?.getIdToken(false)?.await()?.token ?: throw AcpUnauthorized()
            },
            deviceTokenProvider = {
                if (auth.currentUser?.uid != ownerUid || !accessCheck()) throw AcpUnauthorized()
                RestrictedAccessRepository.deviceSessionHeader()
            }
        )
    }
    var request by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var unavailable by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<MasterCampaignSnapshot?>(null) }
    var filter by remember { mutableStateOf(MasterCampaignPeriod.CURRENT) }
    var order by remember { mutableStateOf(MasterCampaignSort.RECENT) }
    var orderMenu by remember { mutableStateOf(false) }
    var campaignQuery by remember { mutableStateOf("") }
    var productQuery by remember { mutableStateOf("") }
    var productPageIndex by remember { mutableIntStateOf(0) }
    var selectedCampaign by remember { mutableStateOf<MasterCampaign?>(null) }
    var selectedOffer by remember { mutableStateOf<MasterCampaignItem?>(null) }
    var unavailableNotice by remember { mutableStateOf(false) }
    var showChanges by remember { mutableStateOf(false) }
    val today by produceState(natalCampaignDate()) {
        while (true) {
            value = natalCampaignDate()
            delay(30_000)
        }
    }

    fun closeDetail() {
        selectedOffer = null
        selectedCampaign = null
        productQuery = ""
        productPageIndex = 0
    }

    BackHandler(selectedCampaign != null) { closeDetail() }
    val latestRequestedCampaignId by rememberUpdatedState(requestedCampaignId)
    LaunchedEffect(requestedCampaignId) {
        if (requestedCampaignId != null && !loading) request++
    }
    LaunchedEffect(client, request) {
        loading = true
        unavailable = false
        try {
            val raw = client.masterCampaignsSnapshot()
            val result = withContext(Dispatchers.Default) { MasterCampaignSnapshot.parse(raw) }
            if (!accessCheck() || auth.currentUser?.uid != ownerUid) throw AcpUnauthorized()
            data = result
            selectedOffer = null
            val target = latestRequestedCampaignId
            if (target != null) {
                val destination = result.campaigns.singleOrNull {
                    it.id == target && it.period(natalCampaignDate()) == MasterCampaignPeriod.CURRENT
                }.takeUnless { result.stale }
                selectedCampaign = destination
                productQuery = ""
                productPageIndex = 0
                filter = MasterCampaignPeriod.CURRENT
                unavailableNotice = destination == null
                onRequestedCampaignConsumed()
            } else {
                selectedCampaign = selectedCampaign?.let { previous ->
                    result.campaigns.singleOrNull { previous.id != null && it.id == previous.id }
                }
            }
            denied = false
            try {
                CampaignNotifications.consumeSnapshot(context, ownerUid, result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* The campaign view stays usable if local notifications fail. */ }
        } catch (e: CancellationException) {
            throw e
        } catch (_: AcpUnauthorized) {
            runCatching { CampaignNotifications.revoke(context, ownerUid) }
            if (latestRequestedCampaignId != null) onRequestedCampaignConsumed()
            data = null
            closeDetail()
            denied = true
        } catch (_: Exception) {
            if (accessCheck() && auth.currentUser?.uid == ownerUid) {
                unavailable = true
            } else {
                data = null
                closeDetail()
                denied = true
            }
        } finally {
            loading = false
        }
    }

    val snapshot = data
    val campaign = selectedCampaign
    val countsAndGroups = remember(snapshot, today) {
        snapshot?.campaigns.orEmpty().groupBy { it.period(today) }
    }
    val visibleCampaigns = remember(countsAndGroups, filter, campaignQuery, order, showDiagnostics) {
        val terms = campaignSearchTerms(campaignQuery)
        val campaigns = countsAndGroups[filter].orEmpty().filter { it.matches(terms, includePublicName = !showDiagnostics) }
        fun dateOf(row: MasterCampaign) = if (filter == MasterCampaignPeriod.CLOSED) row.endDate else row.startDate
        campaigns.sortedWith { a, b ->
            compareCampaignDates(dateOf(a), dateOf(b), order).takeIf { it != 0 }
                ?: a.name.compareTo(b.name, ignoreCase = true).takeIf { it != 0 }
                ?: a.id.orEmpty().compareTo(b.id.orEmpty())
        }
    }
    val visibleProducts = remember(campaign, productQuery) {
        val terms = campaignSearchTerms(productQuery)
        sortCampaignProductsByName(campaign?.items.orEmpty().filter { it.matches(terms) }, MasterCampaignItem::displayName)
    }

    val productPage = remember(visibleProducts, productPageIndex) {
        campaignProductPage(visibleProducts, productPageIndex)
    }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val campaignListState = rememberLazyListState()
    val productListState = key(campaign) { rememberLazyListState() }
    LaunchedEffect(campaign, productPage.index, productQuery) {
        if (productPageIndex != productPage.index) productPageIndex = productPage.index
        if (campaign != null) productListState.scrollToItem(0)
    }
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    val swipeModifier = if (campaign != null && productPage.pageCount > 1) {
        Modifier.pointerInput(campaign, productPage.index, productPage.pageCount, swipeThresholdPx) {
            var horizontalPx = 0f
            detectHorizontalDragGestures(
                onDragStart = { horizontalPx = 0f },
                onDragEnd = {
                    productPageIndex = campaignPageAfterSwipe(
                        productPage.index, productPage.pageCount, horizontalPx, swipeThresholdPx
                    )
                }
            ) { change, dx ->
                change.consume()
                horizontalPx += dx
            }
        }
    } else Modifier
    LazyColumn(
        modifier = modifier.then(swipeModifier),
        state = if (campaign == null) campaignListState else productListState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Nordestão 12", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Consulta sem edição. Verificação diária às 4h, horário de Natal.",
                    style = MaterialTheme.typography.bodySmall
                )
                snapshot?.checkedAt?.let { stamp ->
                    Text("Última conferência: ${formatCampaignCheckedAt(stamp)}", style = MaterialTheme.typography.bodySmall)
                }
                if (unavailable || snapshot?.stale == true) {
                    Text(
                        if (snapshot == null) "Não foi possível carregar as campanhas agora."
                        else "Exibindo a última conferência. A atualização da fonte está indisponível.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (denied) Text("Acesso não confirmado. Entre novamente ou confira a permissão com o Mestre.")
                if (unavailableNotice) Text(
                    "A campanha deste aviso não está mais vigente ou não pôde ser confirmada.",
                    color = MaterialTheme.colorScheme.error
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { request++ }, enabled = !loading) { Text("Recarregar") }
                    if (!denied) CampaignNotificationBell(ownerUid, snapshot, mayAccess)
                }
            }
        }
        if (snapshot != null && campaign == null && showDiagnostics) {
            item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Mudanças na última conferência", fontWeight = FontWeight.SemiBold)
                        Text("${snapshot.added} adicionados • ${snapshot.removed} retirados • ${snapshot.updated} alterados")
                        if (snapshot.changes.isNotEmpty()) TextButton(onClick = { showChanges = !showChanges }) {
                            Text(if (showChanges) "Ocultar mudanças" else "Ver mudanças")
                        }
                    }
                }
            }
            if (showChanges) items(snapshot.changes) { change ->
                Text(
                    "${change.kind}: ${change.name}" +
                        (change.code?.let { " • cód. $it" } ?: "") +
                        (change.campaignId?.let { " • campanha $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (snapshot != null && campaign == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val periods = MasterCampaignPeriod.entries.filter {
                            it != MasterCampaignPeriod.REVIEW || showDiagnostics || !countsAndGroups[it].isNullOrEmpty()
                        }
                        periods.forEach { period ->
                            FilterChip(
                                selected = filter == period,
                                onClick = {
                                    filter = period
                                    if (period == MasterCampaignPeriod.UPCOMING) order = MasterCampaignSort.FUTURE
                                    else if (order == MasterCampaignSort.FUTURE) order = MasterCampaignSort.RECENT
                                },
                                label = { Text("${period.label} (${countsAndGroups[period]?.size ?: 0})") }
                            )
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { orderMenu = true }) { Text("Ordem: ${order.label}") }
                        DropdownMenu(expanded = orderMenu, onDismissRequest = { orderMenu = false }) {
                            MasterCampaignSort.entries.forEach { choice ->
                                DropdownMenuItem(
                                    text = { Text(choice.label) },
                                    onClick = {
                                        order = choice
                                        if (choice == MasterCampaignSort.FUTURE) filter = MasterCampaignPeriod.UPCOMING
                                        orderMenu = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = campaignQuery,
                        onValueChange = { campaignQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Buscar campanha, produto, código ou EAN") }
                    )
                }
            }
            if (visibleCampaigns.isEmpty()) item { Text("Nenhuma campanha nesta lista.") }
            items(visibleCampaigns) { row ->
                OutlinedCard(Modifier.fillMaxWidth().clickable {
                    productQuery = ""
                    productPageIndex = 0
                    selectedCampaign = row
                }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(systemDisplayText(row.name, showDiagnostics), style = MaterialTheme.typography.titleMedium)
                                CampaignMetadata(row, today, showDiagnostics)
                            }
                        }
                        Text("${row.items.size} itens • Ver produtos", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (campaign != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = ::closeDetail) { Text("Voltar à lista de campanhas") }
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(systemDisplayText(campaign.name, showDiagnostics), style = MaterialTheme.typography.titleLarge)
                            CampaignMetadata(campaign, today, showDiagnostics)
                        }
                    }
                    OutlinedTextField(
                        value = productQuery,
                        onValueChange = { productQuery = it; productPageIndex = 0 },
                        label = { Text("Buscar produto, código ou EAN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("${productPage.total} de ${campaign.items.size} itens • A a Z", style = MaterialTheme.typography.bodySmall)
                    if (productPage.total > 0) {
                        Text(
                            "Página ${productPage.index + 1} de ${productPage.pageCount} • ${productPage.first} a ${productPage.last} de ${productPage.total}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (productPage.pageCount > 1) Text(
                            "Deslize para o lado ou use os botões no fim da página.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (visibleProducts.isEmpty()) item { Text("Nenhum item encontrado.") }
            items(productPage.rows) { offer ->
                ProductOfferCard(offer, showDiagnostics, onOpen = {
                    focus.clearFocus()
                    selectedOffer = offer
                })
            }
            if (productPage.total > 0) item {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (productPage.pageCount > 1) {
                        Text("Página ${productPage.index + 1} de ${productPage.pageCount}", style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { productPageIndex = productPage.index - 1 },
                                enabled = productPage.index > 0,
                                modifier = Modifier.weight(1f)
                            ) { Text("Anterior") }
                            OutlinedButton(
                                onClick = { productPageIndex = productPage.index + 1 },
                                enabled = productPage.index + 1 < productPage.pageCount,
                                modifier = Modifier.weight(1f)
                            ) { Text("Próxima") }
                        }
                    }
                    TextButton(onClick = { scope.launch { productListState.animateScrollToItem(0) } }) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
                        Text("Voltar ao topo")
                    }
                }
            }
        }
    }
    if (campaign != null) {
        selectedOffer?.let { offer ->
            CampaignOfferDetails(offer, campaign, showDiagnostics, onClose = { selectedOffer = null })
        }
    }
}

@Composable
private fun CampaignMetadata(campaign: MasterCampaign, today: String, showDiagnostics: Boolean) {
    val period = campaign.period(today)
    Text(
        "${period.label} • ${formatCampaignPeriod(campaign.startDate, campaign.endDate)}",
        style = MaterialTheme.typography.bodyMedium
    )
    campaign.sourceCode?.let { Text("Código: $it", style = MaterialTheme.typography.bodySmall) }
    if (showDiagnostics) {
        campaign.status?.let { Text("Situação na fonte: $it", style = MaterialTheme.typography.bodySmall) }
        if (campaign.dateWarning || campaignTitleDateMismatch(campaign.name, campaign.startDate, campaign.endDate)) {
            Text("As datas do título divergem do período registrado na fonte.", color = MaterialTheme.colorScheme.error)
        }
        if (period == MasterCampaignPeriod.REVIEW) {
            Text("Não trate esta campanha como uma oferta vigente.", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ProductOfferCard(offer: MasterCampaignItem, showDiagnostics: Boolean, onOpen: () -> Unit) {
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CampaignProductPhoto(ean = offer.ean, internalCode = offer.code)
            SelectionContainer(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(offer.displayName, style = MaterialTheme.typography.titleMedium)
                    offer.packagingLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    val reference = offer.code?.let { "Código: $it" } ?: offer.ean?.let(::formatCampaignBarcode)
                    if (reference != null) Text(reference, style = MaterialTheme.typography.bodySmall)
                    CampaignPriceSummary(offer, showDiagnostics)
                }
            }
        }
    }
}

/** Same hierarchy and conditions in the product list and in the details dialog. */
@Composable
private fun CampaignPriceSummary(offer: MasterCampaignItem, showDiagnostics: Boolean, detailed: Boolean = false) {
    val currency = remember { NumberFormat.getCurrencyInstance(brazil) }
    val presentation = remember(offer) { campaignPricePresentation(offer) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(presentation.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            if (presentation.previousPrice != null) {
                Text("De ${currency.format(presentation.previousPrice)}", style = MaterialTheme.typography.bodySmall,
                    textDecoration = TextDecoration.LineThrough)
            }
            val price = presentation.price
            if (price != null) {
                Text(
                    (if (presentation.previousPrice != null) "Por " else "") + currency.format(price) + presentation.unitSuffix,
                    style = if (detailed) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
            } else Text("Preço não informado", style = MaterialTheme.typography.bodySmall)
            presentation.benefits.forEach {
                Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            presentation.condition?.let { Text("Condição: ${systemDisplayText(it, showDiagnostics)}", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun CampaignOfferDetails(
    offer: MasterCampaignItem,
    campaign: MasterCampaign,
    showDiagnostics: Boolean,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose) {
        Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Detalhes do produto",
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge
                    )
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar detalhes do produto")
                    }
                }
                SelectionContainer(Modifier.weight(1f, fill = false)) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CampaignProductPhoto(
                            ean = offer.ean,
                            internalCode = offer.code,
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(184.dp)
                        )
                        Text(offer.displayName, style = MaterialTheme.typography.headlineSmall)
                        offer.packagingLabel?.let { Text(it) }
                        offer.code?.let { Text("Código: $it", style = MaterialTheme.typography.bodySmall) }
                        offer.ean?.let { Text(formatCampaignBarcode(it), style = MaterialTheme.typography.bodySmall) }
                        offer.unit?.let { Text("Unidade: $it", style = MaterialTheme.typography.bodySmall) }
                        HorizontalDivider()
                        CampaignPriceSummary(offer, showDiagnostics, detailed = true)
                        Text("Vigência da campanha: ${formatCampaignPeriod(campaign.startDate, campaign.endDate)}")
                        if (offer.startDate != null || offer.endDate != null) {
                            Text("Data do item: ${formatCampaignPeriod(offer.startDate, offer.endDate)}")
                        }
                        offer.installments?.takeUnless { it == "0" }?.let { Text("Parcelamento: $it") }
                        offer.reportedStock?.let { Text("Estoque informado: $it") }
                    }
                }
            }
        }
    }
}

private fun formatCampaignBarcode(value: String): String =
    if (strictImageEan(value) != null) "EAN: $value" else "Código de barras: $value"

private fun formatCampaignDate(value: String?) =
    verifiedCampaignDate(value)?.split("-")?.asReversed()?.joinToString("/")

private fun formatCampaignPeriod(start: String?, end: String?): String {
    val from = formatCampaignDate(start)
    val to = formatCampaignDate(end)
    return when {
        from != null && to != null -> "$from a $to"
        from != null -> "Início: $from • fim não confirmado"
        to != null -> "Fim: $to • início não confirmado"
        else -> "Validade não confirmada"
    }
}

private val brazil = Locale("pt", "BR")
private val timestampFraction = Regex("""\.[0-9]+(?=Z|[+\-][0-9]{2}:[0-9]{2}$)""")

private fun formatCampaignCheckedAt(value: String): String {
    val instant = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT).apply {
            isLenient = false
        }.parse(value.replace(timestampFraction, ""))
    }.getOrNull() ?: return "Horário não confirmado"
    return SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", brazil).apply { timeZone = natalCampaignZone }.format(instant)
}
