package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.RestrictedAccessRepository
import com.example.data.acp.AcpGatewayClient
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
import com.example.data.acp.verifiedCampaignDate
import com.example.data.promotions.strictImageEan
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    modifier: Modifier = Modifier
) {
    if (allowedUid == null || !mayAccess()) {
        Text("Esta conta não tem acesso às campanhas.", modifier.padding(16.dp))
        return
    }
    key(allowedUid, showDiagnostics) {
        AuthorizedAcpCampaignsPage(allowedUid, mayAccess, showDiagnostics, modifier)
    }
}

@Composable
private fun AuthorizedAcpCampaignsPage(
    ownerUid: String,
    mayAccess: () -> Boolean,
    showDiagnostics: Boolean,
    modifier: Modifier
) {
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
    var selectedCampaign by remember { mutableStateOf<MasterCampaign?>(null) }
    var showChanges by remember { mutableStateOf(false) }
    val today by produceState(natalCampaignDate()) {
        while (true) {
            value = natalCampaignDate()
            delay(30_000)
        }
    }

    fun closeDetail() {
        selectedCampaign = null
        productQuery = ""
    }

    BackHandler(selectedCampaign != null) { closeDetail() }
    LaunchedEffect(client, request) {
        loading = true
        unavailable = false
        try {
            val raw = client.masterCampaignsSnapshot()
            val result = withContext(Dispatchers.Default) { MasterCampaignSnapshot.parse(raw) }
            if (!accessCheck() || auth.currentUser?.uid != ownerUid) throw AcpUnauthorized()
            data = result
            selectedCampaign = selectedCampaign?.let { previous ->
                result.campaigns.singleOrNull { previous.id != null && it.id == previous.id }
            }
            denied = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: AcpUnauthorized) {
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
    val visibleCampaigns = remember(countsAndGroups, filter, campaignQuery, order) {
        val terms = campaignSearchTerms(campaignQuery)
        val campaigns = countsAndGroups[filter].orEmpty().filter { it.matches(terms) }
        fun dateOf(row: MasterCampaign) = if (filter == MasterCampaignPeriod.CLOSED) row.endDate else row.startDate
        campaigns.sortedWith { a, b ->
            compareCampaignDates(dateOf(a), dateOf(b), order).takeIf { it != 0 }
                ?: a.name.compareTo(b.name, ignoreCase = true).takeIf { it != 0 }
                ?: a.id.orEmpty().compareTo(b.id.orEmpty())
        }
    }
    val visibleProducts = remember(campaign, productQuery) {
        val terms = campaignSearchTerms(productQuery)
        campaign?.items.orEmpty().filter { it.matches(terms) }
    }

    val campaignListState = rememberLazyListState()
    val productListState = key(campaign) { rememberLazyListState() }
    LazyColumn(
        modifier = modifier,
        state = if (campaign == null) campaignListState else productListState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ACPtech • Nordestão 12", style = MaterialTheme.typography.titleMedium)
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
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedButton(onClick = { request++ }, enabled = !loading) { Text("Recarregar") }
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
                    selectedCampaign = row
                }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(row.name, style = MaterialTheme.typography.titleMedium)
                        CampaignMetadata(row, today, showDiagnostics)
                        Text("${row.items.size} itens • Ver produtos", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (campaign != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = ::closeDetail) { Text("Voltar à lista de campanhas") }
                    Text(campaign.name, style = MaterialTheme.typography.titleLarge)
                    CampaignMetadata(campaign, today, showDiagnostics)
                    OutlinedTextField(
                        value = productQuery,
                        onValueChange = { productQuery = it },
                        label = { Text("Buscar produto, código ou EAN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("${visibleProducts.size} de ${campaign.items.size} itens", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (visibleProducts.isEmpty()) item { Text("Nenhum item encontrado.") }
            items(visibleProducts) { ProductOfferCard(it) }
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
            Text("As datas do título divergem do período registrado no ACP.", color = MaterialTheme.colorScheme.error)
        }
        if (period == MasterCampaignPeriod.REVIEW) {
            Text("Não trate esta campanha como uma oferta vigente.", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ProductOfferCard(offer: MasterCampaignItem) {
    val currency = NumberFormat.getCurrencyInstance(Locale("pt", "BR"))
    val number = NumberFormat.getNumberInstance(Locale("pt", "BR"))
    val identity = listOfNotNull(
        offer.code?.let { "Código: $it" }, offer.ean?.let { if (strictImageEan(it) != null) "EAN: $it" else "Barras no ACP: $it" }, offer.unit?.let { "Unidade: $it" }
    )
    val benefits = buildList {
        offer.positiveAmount("clubPrice")?.let { add("Clube: ${currency.format(it)}") }
        offer.positiveAmount("nordcardPrice")?.let { add("NordCard: ${currency.format(it)}") }
        offer.positiveAmount("wholesalePrice")?.let { price ->
            val quantity = offer.positiveAmount("wholesaleQuantity")?.let { " a partir de ${number.format(it)} un." }.orEmpty()
            add("Atacado: ${currency.format(price)}$quantity")
        }
        val take = offer.positiveAmount("quantityTake")
        val pay = offer.positiveAmount("quantityPay")
        if (take != null && pay != null) add("Leve ${number.format(take)}, pague ${number.format(pay)}")
        offer.positiveAmount("secondUnitDiscount")?.let { add("Desconto na segunda unidade: ${number.format(it)}%") }
        offer.positiveAmount("unitLimitPerCPF")?.let { add("Limite por CPF: ${number.format(it)} un.") }
        offer.positiveAmount("cashbackPercent")?.let { add("Cashback: ${number.format(it)}%") }
        offer.positiveAmount("cashbackValue")?.let { add("Crédito de cashback: ${currency.format(it)}") }
        offer.installments?.takeUnless { it == "0" }?.let { add("Parcelamento: $it") }
        offer.amount("stock")?.let { add("Estoque informado pelo ACP: ${number.format(it)}") }
        offer.condition?.let { add(it) }
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CampaignProductPhoto(ean = offer.ean)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(offer.name, style = MaterialTheme.typography.titleSmall)
                    if (identity.isNotEmpty()) Text(identity.joinToString(" • "), style = MaterialTheme.typography.bodySmall)
                    offer.characteristic?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            offer.price?.let { Text("Preço nesta campanha: ${currency.format(it)}", fontWeight = FontWeight.SemiBold) }
            offer.previousPrice?.let { Text("Preço anterior: ${currency.format(it)}", style = MaterialTheme.typography.bodySmall) }
            if (offer.startDate != null || offer.endDate != null) {
                Text("Data do item: ${formatCampaignPeriod(offer.startDate, offer.endDate)}", style = MaterialTheme.typography.bodySmall)
            }
            benefits.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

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
