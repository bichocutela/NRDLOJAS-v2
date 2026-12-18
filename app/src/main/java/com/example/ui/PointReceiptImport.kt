package com.example.ui

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.timeclock.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale

@Composable
internal fun PointReceiptImport(
    repository: TimeClockRepository, days: List<Workday>, folgas: Set<String>, accent: androidx.compose.ui.graphics.Color,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = repository.accountKey()
    val folder = remember(context) { File(context.cacheDir, "point_receipts") }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var owner by rememberSaveable { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var proposal by remember(account) { mutableStateOf<PunchReceipt?>(null) }
    var error by remember(account) { mutableStateOf<String?>(null) }
    fun uri(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pending?.takeIf { Regex("point-[0-9a-f-]{36}\\.jpg").matches(it) }?.let { File(folder, it) }
        val requestedBy = owner
        pending = null
        owner = null
        if (file != null) {
            if (!taken || requestedBy != repository.accountKey()) file.delete()
            else {
                reading = true
                scope.launch {
                    try {
                        val input = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri(file)) }
                        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        val parsed = try { PunchReceiptReader.parse(recognizer.process(input).await().text) }
                            finally { recognizer.close() }
                        if (requestedBy == repository.accountKey()) {
                            if (parsed == null) error = "Não consegui ler uma data e hora completas. Fotografe um comprovante inteiro, de frente, ou registre manualmente."
                            else proposal = parsed
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (requestedBy == repository.accountKey()) error = "Não foi possível ler a foto. Tente novamente ou registre manualmente."
                    } finally {
                        file.delete()
                        reading = false
                    }
                }
            }
        }
    }
    fun launchCamera() {
        if (pending != null || reading) return
        error = null
        var file: File? = null
        try {
            folder.mkdirs()
            folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }
            val photo = File(folder, "point-${java.util.UUID.randomUUID()}.jpg").apply { check(createNewFile()) }
            file = photo
            pending = photo.name
            owner = repository.accountKey()
            camera.launch(uri(photo))
        } catch (_: Exception) {
            file?.delete()
            pending = null
            owner = null
            error = "Não foi possível abrir a câmera. Você ainda pode registrar manualmente."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else error = "Permita o acesso à câmera para fotografar o comprovante."
    }
    OutlinedButton(
        enabled = pending == null && !reading, modifier = Modifier.fillMaxWidth(),
        onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
            else permission.launch(Manifest.permission.CAMERA)
        }
    ) { Text(if (reading) "Lendo comprovante…" else "Fotografar comprovante de ponto", color = accent) }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    proposal?.let { receipt ->
        ReviewPointReceipt(receipt, days, onDismiss = { proposal = null }) { shift, verified, index ->
            repository.recordReceipt(account, shift, verified, index, shift in folgas)
            proposal = null
            onSaved(shift)
        }
    }
}

@Composable
internal fun PointDateField(label: String, date: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        val cal = TimeClock.calendar(if (date > TimeClock.today()) TimeClock.today() else date)
        DatePickerDialog(context, { _, y, m, d -> onChange(String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, d)) },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            .apply { datePicker.maxDate = System.currentTimeMillis(); show() }
    }, modifier = Modifier.fillMaxWidth()) { Text("$label · ${TimeClock.displayDate(date)}") }
}

@Composable
private fun ReviewPointReceipt(
    receipt: PunchReceipt, days: List<Workday>, onDismiss: () -> Unit, onSave: (String, PunchReceipt, Int) -> Unit
) {
    var date by remember { mutableStateOf(receipt.date) }
    var time by remember { mutableStateOf(String.format(Locale.ROOT, "%02d:%02d", receipt.minute / 60, receipt.minute % 60)) }
    var overnight by remember(date) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val previous = TimeClock.calendar(date).apply { add(Calendar.DAY_OF_MONTH, -1) }
        .let { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(it.time) }
    val previousDay = days.firstOrNull { it.date == previous && it.punches.first() != null && !it.complete && ClockJourney.isOvernight(it) }
    val shift = if (overnight && previousDay != null) previous else date
    val index = remember(shift) { days.firstOrNull { it.date == shift }?.punches?.indexOfFirst { it == null } ?: 0 }
    val unavailable = index < 0 || date > TimeClock.today() || days.any { it.date == shift && it.absent }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Conferir comprovante") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("O papel não diz se foi entrada, almoço ou saída. O NRD sugere a próxima batida da jornada selecionada.")
            PointDateField("Data no papel", date) { date = it; error = null }
            OutlinedTextField(time, { time = it.take(5); error = null }, label = { Text("Horário no papel (HH:mm)") }, singleLine = true)
            if (previousDay != null) FilterChip(overnight, { overnight = !overnight; error = null },
                label = { Text("Usar jornada de ${TimeClock.displayDate(previous)}") })
            receipt.reference?.let { Text("NSR: ${it.nsr}" + (it.cnpj?.let { cnpj -> " · CNPJ: $cnpj" } ?: "")) }
            Text(when {
                date > TimeClock.today() -> "A data lida está no futuro. Confira o comprovante."
                unavailable -> "Não há batida disponível nessa jornada. Use Corrigir dia para revisar o que já consta."
                else -> "Salvar em: ${TimeClock.labels[index]} · ${TimeClock.displayDate(shift)}"
            })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton(enabled = !unavailable, onClick = {
            runCatching {
                val minutes = requireNotNull(TimeClock.parseTime(time)) { "Confira a hora no formato HH:mm." }
                onSave(shift, receipt.copy(date = date, minute = minutes), index)
            }.onFailure { error = it.message ?: "Não foi possível salvar a batida." }
        }) { Text("Salvar batida") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
