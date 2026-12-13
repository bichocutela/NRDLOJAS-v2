package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.avaria.*
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private data class AvariaEntryForm(
    val code: String = "",
    val name: String = "",
    val expiry: String = "",
    val unit: String = "kg",
    val amount: String = "",
    val fromCatalog: Boolean = false,
    val sourceNote: String? = null,
    val editIndex: Int? = null,
    val manufactured: String = "",
    val lot: String = ""
) {
    fun item(): AvariaEntry? {
        val measure = parseAvariaAmount(amount, unit) ?: return null
        if (!code.trim().matches(Regex("[0-9]{1,14}")) || name.isBlank() ||
            expiry.isNotBlank() && !validAvariaDate(expiry.trim()) ||
            manufactured.isNotBlank() && !validAvariaDate(manufactured.trim())) return null
        return AvariaEntry(code.trim(), name.trim(), expiry.trim().ifEmpty { null }, unit, measure, !fromCatalog,
            manufactured.trim().ifEmpty { null }, lot.trim().ifEmpty { null })
    }
}

private val entrySaver = listSaver<AvariaEntryForm?, Any>(
    save = { it?.let { form ->
        listOf(form.code, form.name, form.expiry, form.unit, form.amount,
            form.fromCatalog, form.sourceNote.orEmpty(), form.editIndex ?: -1, form.manufactured, form.lot)
    }.orEmpty() },
    restore = { parts -> if (parts.isEmpty()) null else AvariaEntryForm(
        code = parts[0] as String, name = parts[1] as String, expiry = parts[2] as String,
        unit = parts[3] as String, amount = parts[4] as String, fromCatalog = parts[5] as Boolean,
        sourceNote = (parts[6] as String).ifEmpty { null },
        editIndex = (parts[7] as Int).takeIf { it >= 0 },
        manufactured = parts.getOrNull(8) as? String ?: "",
        lot = parts.getOrNull(9) as? String ?: ""
    ) }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvariaCftScreen(
    ownerUid: String,
    mayAccess: () -> Boolean,
    findLocal: suspend (String) -> com.example.data.Product?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(ownerUid) { AvariaStore(context.applicationContext, ownerUid, mayAccess) }
    val catalog = remember(ownerUid) { AvariaCatalog(findLocal) }
    val snackbar = remember { SnackbarHostState() }
    var reports by remember { mutableStateOf<List<AvariaReport>?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askingNew by rememberSaveable { mutableStateOf(false) }
    var askingFinalize by rememberSaveable { mutableStateOf(false) }
    var editingHeader by rememberSaveable { mutableStateOf(false) }
    var askingCorrection by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var scanner by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = entrySaver) { mutableStateOf<AvariaEntryForm?>(null) }
    var removingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val report = reports?.firstOrNull { it.id == selectedId }
    val corrections = reports.orEmpty().mapNotNull { saved -> saved.replacesId?.let { it to saved } }.toMap()
    val nextRevision = selectedId?.let(corrections::get)
    val currentCorrection = latestFinalizedAvariaCorrection(selectedId, corrections)
    val isSuperseded = currentCorrection != null

    fun task(failureMessage: String, action: suspend () -> Unit) {
        if (busy || !mayAccess()) return
        busy = true
        error = null
        scope.launch {
            try { action() }
            catch (failure: CancellationException) { throw failure }
            catch (_: Exception) {
                error = failureMessage
                launch { snackbar.showSnackbar(failureMessage) }
            } finally { busy = false }
        }
    }

    LaunchedEffect(ownerUid, refresh) {
        try { reports = withContext(Dispatchers.IO) { store.list() }; error = null }
        catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { error = "Não foi possível carregar os relatórios deste aparelho." }
    }

    fun persist(changed: AvariaReport, after: () -> Unit = {}) {
        task("Não foi possível salvar. Tente novamente.") {
            withContext(Dispatchers.IO) { store.save(changed) }
            reports = (listOf(changed) + reports.orEmpty().filterNot { it.id == changed.id })
                .sortedByDescending { it.id }
            after()
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val id = pendingExport
        pendingExport = null
        if (id != null && uri != null) {
            task("Não foi possível exportar o PDF. Tente outro local.") {
                withContext(Dispatchers.IO) {
                    val saved = store.list().firstOrNull { it.id == id && it.finalized }
                        ?: throw IOException("Relatório indisponível.")
                    check(mayAccess())
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IOException("Arquivo indisponível.")
                    output.use { AvariaPdf.write(saved, it) }
                }
                scope.launch { snackbar.showSnackbar("PDF salvo no local escolhido.") }
            }
        }
    }

    fun goBack() {
        if (busy) return
        when {
            reviewing && report?.finalized == false -> reviewing = false
            selectedId != null -> { selectedId = null; reviewing = false }
            history -> history = false
            else -> onBack()
        }
    }

    fun resolve(raw: String, format: Int?, existing: AvariaEntryForm? = null, label: AvariaLabelText? = null) {
        val scale = parseAvariaScaleLabel(raw, format == Barcode.FORMAT_CODE_128)
        val query = scale?.productCode ?: raw
        val differentExpiry = scale?.expiry != null && label?.expiry != null && scale.expiry != label.expiry
        val printedExpiry = if (differentExpiry) "" else scale?.expiry ?: label?.expiry.orEmpty()
        val suggestedWeight = label?.weightGrams
        val fallback = existing ?: AvariaEntryForm(
            code = scale?.productCode.orEmpty(),
            expiry = printedExpiry,
            amount = suggestedWeight?.let { formatAvariaAmount(it, "kg").substringBefore(' ') }.orEmpty(),
            manufactured = label?.manufactured.orEmpty(),
            lot = label?.lot.orEmpty()
        )
        val note = when {
            differentExpiry -> "A validade no texto difere da validade do código. Confira a etiqueta e digite a correta."
            suggestedWeight != null -> "Peso sugerido pela leitura da etiqueta. Compare com o peso líquido impresso e corrija se necessário."
            label != null -> "Não consegui confirmar o peso líquido pela imagem. Digite o peso que aparece no campo PESO."
            scale != null -> "Confira o produto e a validade na etiqueta. Informe o peso líquido."
            format != null && raw.length > 14 -> "Etiqueta não reconhecida. Digite o código interno e confira a etiqueta."
            format != null -> "Código lido: $raw"
            else -> null
        }
        task("Não foi possível consultar o catálogo.") {
            val product = try { catalog.exact(query, scanAsBarcode = format != null && scale == null) }
            catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { null }
            form = if (product == null) fallback.copy(
                name = if (fallback.fromCatalog) "" else fallback.name,
                fromCatalog = false,
                sourceNote = listOfNotNull(note, "Sem correspondência exata disponível. Confira e preencha os dados manualmente.").joinToString(" ")
            ) else fallback.copy(
                code = product.code, name = product.name,
                expiry = fallback.expiry,
                unit = if (scale != null || suggestedWeight != null) "kg" else existing?.unit ?: product.unit,
                fromCatalog = true, sourceNote = note ?: fallback.sourceNote
            )
        }
    }

    BackHandler(enabled = busy || reviewing || history || selectedId != null) { goBack() }
    if (scanner && report?.finalized == false) {
        AcpTrayLabelScanner(
            onResult = { code, format, labelText ->
                scanner = false
                resolve(code, format ?: Barcode.FORMAT_UNKNOWN, label = parseAvariaLabelText(labelText.orEmpty()))
            },
            onDismiss = { scanner = false }
        )
    }
    if (askingNew) {
        AvariaHeaderDialog(
            title = "Fazer avaria?", submit = "Sim, abrir câmera", dismiss = "Não",
            initialDay = avariaToday(), initialStore = reports?.firstOrNull()?.store.orEmpty(),
            initialSector = "Cafeteria", busy = busy, error = error,
            onDismiss = { askingNew = false },
            onSave = { day, storeName, sector ->
                val new = AvariaReport(newAvariaId(), day, storeName, sector)
                persist(new) {
                    selectedId = new.id
                    askingNew = false
                    scanner = true
                }
            }
        )
    }
    if (editingHeader && report?.finalized == false) {
        key(report.id) {
            AvariaHeaderDialog(
                title = "Editar dados da avaria", submit = "Salvar dados", dismiss = "Cancelar",
                initialDay = report.day, initialStore = report.store, initialSector = report.sector,
                busy = busy, error = error, onDismiss = { editingHeader = false },
                onSave = { day, storeName, sector ->
                    persist(report.copy(day = day, store = storeName, sector = sector)) {
                        editingHeader = false
                    }
                }
            )
        }
    }
    if (askingCorrection && report?.finalized == true && nextRevision == null) {
        AlertDialog(
            onDismissRequest = { if (!busy) askingCorrection = false },
            title = { Text("Criar cópia corrigida?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("O original fica intacto. A cópia começa como rascunho e só substitui o relatório quando for finalizada.")
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val correction = report.correctedDraft(newAvariaId())
                    persist(correction) {
                        selectedId = correction.id
                        askingCorrection = false
                        reviewing = false
                    }
                }) { Text("Criar cópia") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { askingCorrection = false }) { Text("Cancelar") } }
        )
    }
    val current = form
    if (current != null && report?.finalized == false) {
        AlertDialog(
            onDismissRequest = { if (!busy) form = null },
            title = { Text(when {
                current.editIndex != null -> "Editar lançamento"
                current.fromCatalog -> "Confirmar produto"
                else -> "Lançar produto"
            }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Avaria de ${report.day}")
                    current.sourceNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    OutlinedTextField(current.code, { form = current.copy(code = it.filter { digit -> digit in '0'..'9' }.take(14),
                        name = "", fromCatalog = false, sourceNote = null) },
                        label = { Text("Código interno") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !busy)
                    TextButton(onClick = { resolve(current.code.trim(), null, current) },
                        enabled = !busy && current.code.isNotBlank()) { Text("Buscar código exato") }
                    if (current.fromCatalog) Text(current.name, style = MaterialTheme.typography.titleMedium)
                    else OutlinedTextField(current.name, { form = current.copy(name = it.take(160)) },
                        label = { Text("Descrição") }, enabled = !busy, singleLine = true)
                    OutlinedTextField(current.expiry, { form = current.copy(expiry = it.take(10)) },
                        label = { Text("Validade (DD/MM/AAAA)") }, supportingText = { Text("Deixe em branco se não informada.") },
                        singleLine = true, enabled = !busy)
                    if (current.manufactured.isNotBlank() || current.lot.isNotBlank()) {
                        OutlinedTextField(current.manufactured, { form = current.copy(manufactured = it.take(10)) },
                            label = { Text("Fabricação (DD/MM/AAAA)") }, singleLine = true, enabled = !busy)
                        OutlinedTextField(current.lot, { form = current.copy(lot = it.take(40)) },
                            label = { Text("Lote") }, singleLine = true, enabled = !busy)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        avariaUnits.forEach { unit ->
                            FilterChip(selected = unit == current.unit, enabled = !busy,
                                onClick = { form = current.copy(unit = unit, amount = if (unit == current.unit) current.amount else "") },
                                label = { Text(if (unit == "kg") "Por peso" else "Por unidade") })
                        }
                    }
                    OutlinedTextField(current.amount, { form = current.copy(amount = it.take(12)) },
                        label = { Text(if (current.unit == "kg") "Peso líquido (kg)" else "Quantidade (un)") },
                        placeholder = { Text(if (current.unit == "kg") "0,108" else "2") },
                        keyboardOptions = KeyboardOptions(keyboardType = if (current.unit == "kg") KeyboardType.Decimal else KeyboardType.Number),
                        singleLine = true, enabled = !busy)
                    val currentGroup = AvariaGroupKey(current.code.trim(), current.expiry.trim().ifEmpty { null }, current.unit)
                    val subtotal = report.lines().firstOrNull { it.key == currentGroup }
                    if (subtotal != null) Text("Já lançado: ${formatAvariaAmount(subtotal.total, current.unit)}")
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                val entry = current.item()
                TextButton(enabled = !busy && entry != null, onClick = {
                    if (entry != null) {
                        val edit = current.editIndex
                        if (edit == null) persist(report.copy(entries = report.entries + entry)) {
                            form = current.copy(amount = "", manufactured = "", lot = "", sourceNote = null)
                        } else if (edit in report.entries.indices) {
                            val replaced = report.entries.toMutableList().apply { set(edit, entry) }
                            persist(report.copy(entries = replaced)) { form = null }
                        }
                    }
                }) {
                    if (current.editIndex == null) Icon(Icons.Default.Add, contentDescription = null)
                    Text(when {
                        current.editIndex != null -> "Salvar ajuste"
                        current.unit == "kg" -> "Adicionar peso"
                        else -> "Adicionar unidades"
                    })
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { form = null }) { Text("Fechar") } }
        )
    }

    val toRemove = removingIndex
    if (toRemove != null && report?.finalized == false) {
        report.entries.getOrNull(toRemove)?.let { entry ->
            AlertDialog(
                onDismissRequest = { if (!busy) removingIndex = null },
                title = { Text("Remover lançamento?") },
                text = { Text("${entry.name} • ${formatAvariaAmount(entry.amount, entry.unit)}") },
                confirmButton = {
                    TextButton(enabled = !busy, onClick = {
                        persist(report.copy(entries = report.entries.filterIndexed { i, _ -> i != toRemove })) {
                            removingIndex = null
                        }
                    }) { Text("Remover") }
                },
                dismissButton = { TextButton(enabled = !busy, onClick = { removingIndex = null }) { Text("Cancelar") } }
            )
        }
    }
    if (askingFinalize && report?.finalized == false) {
        AlertDialog(
            onDismissRequest = { if (!busy) askingFinalize = false },
            title = { Text("Finalizar relatório?") },
            text = { Text("O relatório ficará salvo neste aparelho e pronto para exportar. Nenhuma baixa será feita no estoque.") },
            confirmButton = {
                TextButton(enabled = !busy && report.entries.isNotEmpty(), onClick = {
                    persist(report.copy(finalized = true)) { askingFinalize = false; reviewing = true }
                }) { Text("Finalizar") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { askingFinalize = false }) { Text("Voltar") } }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(title = { Text(if (history && report == null) "Conferir relatórios" else "Avaria CFT") },
                navigationIcon = {
                    IconButton(enabled = !busy, onClick = ::goBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                })
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            when {
                reports == null -> item {
                    if (error == null) CircularProgressIndicator()
                    else Column {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { refresh++ }) { Text("Tentar novamente") }
                    }
                }
                report == null && !history -> item {
                    Text("Registre a avaria e gere o PDF para conferência.", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { error = null; askingNew = true }, modifier = Modifier.fillMaxWidth()) { Text("Nova avaria") }
                    reports?.firstOrNull { !it.finalized }?.let { draft ->
                        OutlinedButton(onClick = { selectedId = draft.id }, modifier = Modifier.fillMaxWidth()) {
                            Text("Continuar rascunho • ${draft.day}")
                        }
                    }
                    OutlinedButton(onClick = { history = true }, modifier = Modifier.fillMaxWidth()) { Text("Conferir relatórios") }
                    Text("O histórico fica neste aparelho. Se desinstalar o NRD, ele pode ser perdido. Exporte o PDF para guardar uma cópia de consulta fora do app; ele não restaura o histórico.")
                }
                report == null -> {
                    if (reports.orEmpty().isEmpty()) item { Text("Nenhum relatório neste aparelho.") }
                    items(reports.orEmpty(), key = { it.id }) { saved ->
                        OutlinedCard(onClick = { selectedId = saved.id; reviewing = saved.finalized }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${saved.day} • ${saved.sector}", style = MaterialTheme.typography.titleMedium)
                                val status = when {
                                    corrections[saved.id]?.finalized == true -> "Substituído"
                                    saved.finalized -> "Finalizado"
                                    else -> "Rascunho"
                                }
                                Text("${saved.store} • $status • ${saved.entries.size} lançamento(s)")
                                saved.replacementLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
                else -> {
                    item {
                        Text("${report.store} • ${report.sector}", style = MaterialTheme.typography.titleLarge)
                        val status = when {
                            isSuperseded -> "Substituído"
                            report.finalized -> "Finalizado"
                            else -> "Rascunho salvo neste aparelho"
                        }
                        Text("${report.day} • $status")
                        Text("Controle: ${report.control}", style = MaterialTheme.typography.bodySmall)
                        report.replacementLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (isSuperseded) {
                            Text("Use a versão corrigida para conferência. Este relatório foi preservado no histórico.",
                                color = MaterialTheme.colorScheme.primary)
                        }
                        if (!report.finalized) {
                            TextButton(enabled = !busy, onClick = { error = null; editingHeader = true }) {
                                Text("Editar data, loja e setor")
                            }
                        }
                    }
                    if (!report.finalized && !reviewing) item {
                        Button(enabled = !busy, onClick = { scanner = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Ler etiqueta da bandeja")
                        }
                        OutlinedButton(enabled = !busy, onClick = { form = AvariaEntryForm() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Digitar código")
                        }
                    }
                    if (report.finalized) item {
                        val targetCorrection = currentCorrection ?: nextRevision
                        if (targetCorrection != null) {
                            Button(enabled = !busy, onClick = {
                                selectedId = targetCorrection.id
                                reviewing = targetCorrection.finalized
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (targetCorrection.finalized) "Abrir versão corrigida" else "Continuar correção")
                            }
                        } else {
                            OutlinedButton(enabled = !busy, onClick = { error = null; askingCorrection = true },
                                modifier = Modifier.fillMaxWidth()) { Text("Criar cópia corrigida") }
                        }
                        Button(enabled = !busy && pendingExport == null, onClick = {
                            if (mayAccess()) {
                                pendingExport = report.id
                                try {
                                    val suffix = if (report.revision == 1) "" else "-rev-${report.revision}"
                                    export.launch("Avaria-CFT-${report.day.replace('/', '-')}${suffix}-${report.id.takeLast(8)}.pdf")
                                }
                                catch (_: Exception) {
                                    pendingExport = null
                                    scope.launch { snackbar.showSnackbar("Não foi possível abrir o seletor para salvar o PDF.") }
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (isSuperseded) "Exportar PDF anterior" else "Exportar PDF") }
                    }
                    item { Text("Totais por produto e validade", style = MaterialTheme.typography.titleMedium) }
                    if (report.entries.isEmpty()) item { Text("Nenhum lançamento ainda.") }
                    items(report.lines()) { row ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(row.name, style = MaterialTheme.typography.titleSmall)
                                Text("${row.key.code} • Validade: ${row.key.expiry ?: "não informada"}")
                                Text(formatAvariaAmount(row.total, row.key.unit), style = MaterialTheme.typography.titleMedium)
                                if (row.manual) Text("Lançado manualmente", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (!report.finalized) {
                        if (report.entries.isNotEmpty()) item {
                            Button(enabled = !busy, onClick = {
                                if (reviewing) askingFinalize = true else reviewing = true
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (reviewing) "Finalizar relatório" else "Revisar relatório") }
                            Text("Lançamentos individuais", style = MaterialTheme.typography.titleMedium)
                        }
                        itemsIndexed(report.entries) { index, entry ->
                            ListItem(headlineContent = { Text(entry.name) },
                                supportingContent = {
                                    Text(listOfNotNull(
                                        formatAvariaAmount(entry.amount, entry.unit),
                                        entry.expiry ?: "Sem validade informada",
                                        entry.manufactured?.let { "Fabricação: $it" }, entry.lot?.let { "Lote: $it" }
                                    ).joinToString(" • "))
                                },
                                trailingContent = {
                                    Column {
                                        TextButton(enabled = !busy, onClick = {
                                            form = AvariaEntryForm(
                                                code = entry.code, name = entry.name, expiry = entry.expiry.orEmpty(),
                                                unit = entry.unit, amount = formatAvariaAmount(entry.amount, entry.unit).substringBefore(' '),
                                                fromCatalog = !entry.manual, editIndex = index,
                                                manufactured = entry.manufactured.orEmpty(), lot = entry.lot.orEmpty()
                                            )
                                        }) { Text("Editar") }
                                        TextButton(enabled = !busy, onClick = { removingIndex = index }) { Text("Remover") }
                                    }
                                })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AvariaHeaderDialog(
    title: String,
    submit: String,
    dismiss: String,
    initialDay: String,
    initialStore: String,
    initialSector: String,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (day: String, store: String, sector: String) -> Unit
) {
    var day by rememberSaveable { mutableStateOf(initialDay) }
    var store by rememberSaveable { mutableStateOf(initialStore) }
    var sector by rememberSaveable { mutableStateOf(initialSector) }
    val validDate = validAvariaDate(day.trim())
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(day, { day = it.take(10) }, label = { Text("Data da avaria (DD/MM/AAAA)") },
                    isError = day.length == 10 && !validDate, singleLine = true, enabled = !busy)
                OutlinedTextField(store, { store = it.take(70) }, label = { Text("Loja") }, singleLine = true, enabled = !busy)
                OutlinedTextField(sector, { sector = it.take(70) }, label = { Text("Setor") }, singleLine = true, enabled = !busy)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && validDate && store.isNotBlank() && sector.isNotBlank(),
                onClick = { onSave(day.trim(), store.trim(), sector.trim()) }) { Text(submit) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(dismiss) } }
    )
}
