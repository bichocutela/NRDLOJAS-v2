package com.example.ui

import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.DaysOffCalendarSync
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DaysOffCalendarControls(
    year: Int,
    month: Int,
    enabled: Boolean,
    palette: ProfileThemePalette?
) {
    val context = LocalContext.current
    val service = remember(context) { DaysOffCalendarSync(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var owner by remember { mutableStateOf(service.owner()) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingOwner by remember { mutableStateOf<String?>(null) }
    var pendingChoose by remember { mutableStateOf(false) }
    var choices by remember { mutableStateOf<List<DaysOffCalendarSync.Choice>?>(null) }
    var selected by remember { mutableStateOf<DaysOffCalendarSync.Choice?>(null) }
    var pauseConfirm by remember { mutableStateOf(false) }
    val config = remember(owner, revision) { owner?.let(service::configuration) }

    DisposableEffect(service) {
        val auth = FirebaseAuth.getInstance()
        val listener = FirebaseAuth.AuthStateListener {
            val current = service.owner()
            if (owner != current) {
                owner = current; choices = null; selected = null; message = null
                pendingOwner = null; busy = false; pauseConfirm = false; revision++
            }
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    fun summary(result: DaysOffCalendarSync.Summary) =
        if (result.total == 0 && result.removed == 0) "Nenhuma folga cadastrada para sincronizar."
        else "Agenda atualizada: ${result.total} folga(s) • ${result.created} nova(s), ${result.updated} ajustada(s), ${result.removed} removida(s)."

    fun perform(key: String, choose: Boolean) {
        busy = true; message = null
        scope.launch {
            try {
                if (choose) {
                    val available = service.choices(key)
                    if (service.owner() == key) {
                        if (available.isEmpty()) message = "Nenhuma agenda visível com permissão de edição. Configure uma no seu aplicativo de calendário."
                        else {
                            choices = available
                            selected = available.firstOrNull { it.id == config?.calendarId && it.identity == config?.identity }
                        }
                    }
                } else {
                    val result = service.sync(key)
                    if (service.owner() == key) message = summary(result)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (service.owner() == key) message = "Não foi possível sincronizar. Confira a permissão e escolha uma agenda disponível."
            } finally {
                if (service.owner() == key) { busy = false; revision++ }
            }
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val key = pendingOwner
        val choose = pendingChoose
        pendingOwner = null
        if (key != null && service.owner() == key) {
            if (service.permitted()) perform(key, choose)
            else message = "Permita acesso à agenda para sincronizar. Suas folgas no NRD continuam salvas."
        }
    }

    fun start(choose: Boolean) {
        val key = service.owner()
        if (key == null) {
            message = "Entre na sua conta NRD para sincronizar suas folgas pessoais."
            return
        }
        if (service.permitted()) perform(key, choose)
        else {
            pendingOwner = key; pendingChoose = choose
            try { permissions.launch(DaysOffCalendarSync.PERMISSIONS) }
            catch (_: Exception) { pendingOwner = null; message = "Não foi possível solicitar a permissão da agenda." }
        }
    }

    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = { start(config == null) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled && !busy,
        colors = palette?.let { ButtonDefaults.outlinedButtonColors(contentColor = it.accent) }
            ?: ButtonDefaults.outlinedButtonColors()
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else {
            Icon(Icons.Default.CalendarToday, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (config == null) "Sincronizar com a agenda" else "Sincronizar agenda agora")
        }
    }
    if (config != null) {
        Text("Sincronização ativada para esta conta. Ao salvar ou receber alterações nas folgas, o NRD atualiza os próprios eventos.",
            style = MaterialTheme.typography.bodySmall, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { start(true) }, enabled = !busy && enabled, modifier = Modifier.weight(1f)) { Text("Trocar agenda") }
            TextButton(onClick = { pauseConfirm = true }, enabled = !busy && enabled, modifier = Modifier.weight(1f)) { Text("Pausar") }
            TextButton(onClick = {
                val date = java.util.GregorianCalendar(year, month - 1, 1).timeInMillis
                val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(date.toString()).build()
                try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                catch (_: Exception) { message = "Abra manualmente seu aplicativo de agenda." }
            }, modifier = Modifier.weight(1f)) { Text("Abrir agenda") }
        }
    }
    message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
    }

    choices?.let { available ->
        AlertDialog(
            onDismissRequest = { choices = null; selected = null },
            title = { Text("Escolher agenda") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("As folgas manuais serão eventos de dia inteiro, sem alertas, com o título Folga • NRD. Só eventos criados pelo NRD serão ajustados ou removidos.")
                    Text("A agenda escolhida pode sincronizar com sua conta ou ser compartilhada. Ao trocar, os eventos existentes na agenda anterior permanecem.",
                        style = MaterialTheme.typography.bodySmall)
                    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        available.forEach { choice ->
                            Row(
                                Modifier.fillMaxWidth().clickable { selected = choice }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected == choice, onClick = { selected = choice })
                                Column {
                                    Text(choice.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(choice.accountLabel, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { choices = null; selected = null }) { Text("Cancelar") } },
            confirmButton = {
                Button(enabled = selected != null && !busy, onClick = {
                    val key = owner ?: return@Button
                    val choice = selected ?: return@Button
                    choices = null; selected = null; busy = true
                    scope.launch {
                        try {
                            val result = service.enable(key, choice)
                            if (service.owner() == key) message = summary(result)
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) {
                            if (service.owner() == key) message = "Não foi possível concluir. Confira a agenda e tente sincronizar novamente."
                        } finally {
                            if (service.owner() == key) { busy = false; revision++ }
                        }
                    }
                }) { Text("Ativar sincronização") }
            }
        )
    }
    if (pauseConfirm) {
        AlertDialog(onDismissRequest = { pauseConfirm = false }, title = { Text("Pausar sincronização?") },
            text = { Text("As folgas já adicionadas permanecerão na agenda. O NRD não fará novas alterações até você ativar de novo.") },
            dismissButton = { TextButton(onClick = { pauseConfirm = false }) { Text("Cancelar") } },
            confirmButton = { TextButton(onClick = {
                pauseConfirm = false
                val key = owner ?: return@TextButton
                busy = true
                scope.launch {
                    try {
                        service.disable(key)
                        if (service.owner() == key) message = "Sincronização pausada. Os eventos existentes foram preservados."
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { if (service.owner() == key) message = "Não foi possível pausar." }
                    finally { if (service.owner() == key) { busy = false; revision++ } }
                }
            }) { Text("Pausar") } }
        )
    }
}
