package com.example.ui

import com.example.util.timeClockFailureMessage

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.timeclock.*
import java.util.UUID

@Composable
internal fun CompanyClockAdjustments(
    repository: TimeClockRepository, date: String, closingDay: Int,
    entries: List<ClockAdjustment>, onDismiss: () -> Unit, onChanged: () -> Unit
) {
    val account = remember { repository.accountKey() }
    var editing by remember { mutableStateOf<ClockAdjustment?>(null) }
    var remove by remember { mutableStateOf<ClockAdjustment?>(null) }
    var entryDate by remember { mutableStateOf(date) }
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var debit by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val period = TimeClock.periodDates(TimeClock.competence(entryDate, closingDay), closingDay)
    val ledger = entries.filter { it.company && it.date in period }.sortedByDescending { it.date }
    fun reset() { editing = null; amount = ""; reason = ""; debit = false; error = null }

    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ajustes do ponto da empresa") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Lance somente horas que ainda não entraram no cálculo do NRD. Se estiver trazendo um saldo anterior, informe a diferença uma única vez.")
            PointDateField("Data de referência", entryDate) { entryDate = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!debit, { debit = false }, label = { Text("+ Crédito") })
                FilterChip(debit, { debit = true }, label = { Text("− Débito") })
            }
            OutlinedTextField(amount, { amount = it.take(7) }, label = { Text("Horas (ex.: 28:30)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(reason, { reason = it.take(200) }, label = { Text("Motivo (opcional)") }, modifier = Modifier.fillMaxWidth())
            Row {
                Button(onClick = {
                    runCatching {
                        val minutes = requireNotNull(TimeClock.parseDuration(amount)) { "Informe horas e minutos, por exemplo 02:30." }
                        repository.saveCompanyAdjustment(account, ClockAdjustment(editing?.id ?: UUID.randomUUID().toString(),
                            entryDate, if (debit) -minutes else minutes, reason.trim().ifBlank { "Ajuste do ponto da empresa" }, company = true), editing != null)
                    }.onSuccess { reset(); onChanged() }.onFailure { error = timeClockFailureMessage(it, "Não foi possível salvar.") }
                }) { Text(if (editing == null) "Lançar ajuste" else "Salvar edição") }
                if (editing != null) TextButton(onClick = { reset() }) { Text("Cancelar edição") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            HorizontalDivider()
            Text("Ajustes no período", fontWeight = FontWeight.Bold)
            Text("${TimeClock.displayDate(period.first())} a ${TimeClock.displayDate(period.last())}")
            if (ledger.isEmpty()) Text("Nenhum ajuste lançado.")
            ledger.forEach { item ->
                Text("${TimeClock.displayDate(item.date)} · ${TimeClock.duration(item.minutes, true)} · ${item.reason}")
                Row {
                    TextButton(onClick = {
                        editing = item; entryDate = item.date; amount = TimeClock.duration(kotlin.math.abs(item.minutes))
                        reason = item.reason; debit = item.minutes < 0; error = null
                    }) { Text("Editar") }
                    TextButton(onClick = { remove = item }) { Text("Remover") }
                }
            }
            Text("As batidas não mudam. Use o resultado como conferência com o espelho oficial.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } })
    remove?.let { item ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Remover ajuste?") },
            text = { Text("Retira ${TimeClock.duration(item.minutes, true)} de ${TimeClock.displayDate(item.date)} do cálculo do NRD.") },
            confirmButton = { TextButton(onClick = {
                runCatching {
                    require(repository.accountKey() == account) { "A conta mudou. Abra o ajuste novamente." }
                    repository.removeAdjustment(item.id)
                }.onSuccess { if (editing?.id == item.id) reset(); onChanged() }.onFailure { error = timeClockFailureMessage(it) }
                remove = null
            }) { Text("Remover") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Cancelar") } })
    }
}
