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
import java.util.UUID

private data class AvariaEntryForm(
    val code: String = "",
    val name: String = "",
    val expiry: String = "",
    val unit: String = "kg",
    val amount: String = "",
    val fromCatalog: Boolean = false,
    val sourceNote: String? = null,
    val editIndex: Int? = null
) {
    fun item(): AvariaEntry? {
        val measure = parseAvariaAmount(amount, unit) ?: return null
        if (!code.trim().matches(Regex("[0-9]{1,14}")) || name.isBlank() ||
            expiry.isNotBlank() && !validAvariaDate(expiry.trim())) return null
        return AvariaEntry(code.trim(), name.trim(), expiry.trim().ifEmpty { null }, unit, measure, !fromCatalog)
    }
}

private val entrySaver = listSaver<AvariaEntryForm?, Any>(
    save = { it?.let { form ->
        listOf(form.code, form.name, form.expiry, form.unit, form.amount,
            form.fromCatalog, form.sourceNote.orEmpty(), form.editIndex ?: -1)
    }.orEmpty() },
    restore = { parts -> if (parts.isEmpty()) null else AvariaEntryForm(
        code = parts[0] as String, name = parts[1] as String, expiry = parts[2] as String,
        unit = parts[3] as String, amount = parts[4] as String, fromCatalog = parts[5] as Boolean,
        sourceNote = (parts[6] as String).ifEmpty { null },
        editIndex = (parts[7] as Int).takeIf { it >= 0 }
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
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var scanner by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = entrySaver) { mutableStateOf<AvariaEntryForm?>(null) }
    var removingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val report = reports?.firstOrNull { it.id == selectedId }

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

    fun resolve(raw: String, format: Int?, existing: AvariaEntryForm? = null) {
        val scale = parseAvariaScaleLabel(raw, format == Barcode.FORMAT_CODE_128)
        val query = scale?.productCode ?: raw
        val fallback = existing ?: AvariaEntryForm(code = scale?.productCode.orEmpty())
        val note = when {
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
                expiry = scale?.expiry ?: fallback.expiry, unit = if (scale != null) "kg" else product.unit,
                fromCatalog = true, sourceNote = note
            )
        }
    }

    BackHandler(enabled = busy || reviewing || history || selectedId != null) { goBack() }
    if (scanner && report?.finalized == false) {
        AcpBarcodeScannerWithFormat(
            onResult = { code, format -> scanner = false; resolve(code, format ?: Barcode.FORMAT_UNKNOWN) },
            onDismiss = { scanner = false }
        )
    }
    if (askingNew) {
        var day by rememberSaveable { mutableStateOf(avariaToday()) }
        var sector by rememberSaveable { mutableStateOf("Cafeteria") }
        var storeName by rememberSaveable { mutableStateOf(reports?.firstOrNull()?.store.orEmpty()) }
        AlertDialog(
            onDismissRequest = { if (!busy) askingNew = false },
            title = { Text("Fazer avaria?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(day, { day = it.take(10) }, label = { Text("Data da avaria (DD/MM/AAAA)") }, singleLine = true)
                    OutlinedTextField(storeName, { storeName = it.take(70) }, label = { Text("Loja") }, singleLine = true)
                    OutlinedTextField(sector, { sector = it.take(70) }, label = { Text("Setor") }, singleLine = true)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && validAvariaDate(day) && storeName.isNotBlank() && sector.isNotBlank(), onClick = {
                    val new = AvariaReport("${System.currentTimeMillis()}-${UUID.randomUUID()}", day, storeName.trim(), sector.trim())
                    persist(new) {
                        selectedId = new.id
                        askingNew = false
                        scanner = true
                    }
                }) { Text("Sim, abrir câmera") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { askingNew = false }) { Text("Não") } }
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
                            form = current.copy(amount = "")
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
                    Button(onClick = { askingNew = true }, modifier = Modifier.fillMaxWidth()) { Text("Nova avaria") }
                    reports?.firstOrNull { !it.finalized }?.let { draft ->
                        OutlinedButton(onClick = { selectedId = draft.id }, modifier = Modifier.fillMaxWidth()) {
                            Text("Continuar rascunho • ${draft.day}")
                        }
                    }
                    OutlinedButton(onClick = { history = true }, modifier = Modifier.fillMaxWidth()) { Text("Conferir relatórios") }
                    Text("Histórico local. Exporte os relatórios para guardar cópias fora do app.")
                }
                report == null -> {
                    if (reports.orEmpty().isEmpty()) item { Text("Nenhum relatório neste aparelho.") }
                    items(reports.orEmpty(), key = { it.id }) { saved ->
                        OutlinedCard(onClick = { selectedId = saved.id; reviewing = saved.finalized }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${saved.day} • ${saved.sector}", style = MaterialTheme.typography.titleMedium)
                                Text("${saved.store} • ${if (saved.finalized) "Finalizado" else "Rascunho"} • ${saved.entries.size} lançamento(s)")
                            }
                        }
                    }
                }
                else -> {
                    item {
                        Text("${report.store} • ${report.sector}", style = MaterialTheme.typography.titleLarge)
                        Text("${report.day} • ${if (report.finalized) "Finalizado" else "Rascunho salvo neste aparelho"}")
                    }
                    if (!report.finalized && !reviewing) item {
                        Button(enabled = !busy, onClick = { scanner = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Ler código de barras")
                        }
                        OutlinedButton(enabled = !busy, onClick = { form = AvariaEntryForm() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Digitar código")
                        }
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
                                supportingContent = { Text("${formatAvariaAmount(entry.amount, entry.unit)} • ${entry.expiry ?: "Sem validade informada"}") },
                                trailingContent = {
                                    Column {
                                        TextButton(enabled = !busy, onClick = {
                                            form = AvariaEntryForm(
                                                code = entry.code, name = entry.name, expiry = entry.expiry.orEmpty(),
                                                unit = entry.unit, amount = formatAvariaAmount(entry.amount, entry.unit).substringBefore(' '),
                                                fromCatalog = !entry.manual, editIndex = index
                                            )
                                        }) { Text("Editar") }
                                        TextButton(enabled = !busy, onClick = { removingIndex = index }) { Text("Remover") }
                                    }
                                })
                        }
                    } else item {
                        Button(enabled = !busy && pendingExport == null, onClick = {
                            if (mayAccess()) {
                                pendingExport = report.id
                                try { export.launch("Avaria-CFT-${report.day.replace('/', '-')}-${report.id.takeLast(8)}.pdf") }
                                catch (_: Exception) {
                                    pendingExport = null
                                    scope.launch { snackbar.showSnackbar("Não foi possível abrir o seletor para salvar o PDF.") }
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Exportar PDF") }
                    }
                }
            }
        }
    }
}
