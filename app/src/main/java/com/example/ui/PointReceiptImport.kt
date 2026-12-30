package com.example.ui

import com.example.util.timeClockFailureMessage

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.timeclock.*
import java.util.Calendar
import java.util.Locale

@Composable
internal fun PointReceiptImport(
    repository: TimeClockRepository, days: List<Workday>, folgas: Set<String>, accent: androidx.compose.ui.graphics.Color,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val account = repository.accountKey()
    var cameraOpen by remember(account) { mutableStateOf(false) }
    var proposal by remember(account) { mutableStateOf<PunchReceipt?>(null) }
    var error by remember(account) { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && repository.accountKey() == account) cameraOpen = true
        else if (!granted) error = "Permita o acesso à câmera para fotografar o comprovante."
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        error = null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraOpen = true
        } else permission.launch(Manifest.permission.CAMERA)
    }) { Text("Fotografar comprovante de ponto", color = accent) }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (cameraOpen) key(account) {
        PointReceiptCamera(onDismiss = { cameraOpen = false }) { receipt ->
            cameraOpen = false
            if (account == repository.accountKey()) proposal = receipt
        }
    }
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
            }.onFailure { error = timeClockFailureMessage(it, "Não foi possível salvar a batida.") }
        }) { Text("Salvar batida") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
