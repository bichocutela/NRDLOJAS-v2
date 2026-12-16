package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.UserPreferences
import com.example.data.acp.MasterCampaignSnapshot
import com.example.util.CampaignNotifications
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CampaignNotificationBell(
    ownerUid: String,
    snapshot: MasterCampaignSnapshot?,
    mayAccess: () -> Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checkAccess by rememberUpdatedState(mayAccess)
    var enabled by remember(ownerUid) { mutableStateOf(CampaignNotifications.enabled(context, ownerUid)) }
    var chosen by remember(ownerUid) { mutableStateOf(enabled) }
    var open by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var systemSettings by remember { mutableStateOf(false) }

    fun save() {
        scope.launch {
            saving = true
            error = null
            try {
                if (!checkAccess()) {
                    error = "Esta conta não tem acesso às campanhas."
                } else if (chosen && !UserPreferences(context).notificationsEnabled.first()) {
                    error = "Ative as notificações gerais nas Configurações do NRD."
                } else if (chosen && !CampaignNotifications.systemEnabled(context)) {
                    error = "As notificações estão bloqueadas no Android."
                    systemSettings = true
                } else {
                    withContext(Dispatchers.IO) { CampaignNotifications.setEnabled(context, ownerUid, chosen, snapshot) }
                    enabled = chosen
                    open = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Não foi possível salvar. Tente novamente."
            } finally {
                saving = false
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save()
        else {
            error = "Permita notificações do NRD para receber os avisos."
            systemSettings = true
        }
    }

    IconButton(onClick = {
        enabled = CampaignNotifications.enabled(context, ownerUid)
        chosen = enabled
        systemSettings = false
        error = null
        open = true
    }) {
        Icon(
            if (enabled) Icons.Default.Notifications else Icons.Default.NotificationsNone,
            contentDescription = if (enabled) "Notificações de campanhas ativadas" else "Notificações de campanhas desativadas"
        )
    }
    if (open) AlertDialog(
        onDismissRequest = { if (!saving) open = false },
        title = { Text("Notificações de campanhas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Avisos detalhados", Modifier.weight(1f))
                    Switch(
                        checked = chosen, enabled = !saving, onCheckedChange = { chosen = it },
                        modifier = Modifier.semantics { contentDescription = "Avisos detalhados de campanhas" }
                    )
                }
                Text("Receba nome, início e fim quando uma campanha entrar em vigor. Os avisos podem chegar depois, conforme o Android.")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (systemSettings) TextButton(onClick = {
                    context.startActivity(
                        if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                }) { Text("Permitir no Android") }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                if (chosen && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else save()
            }) { Text(if (saving) "Salvando…" else "Salvar") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { open = false }) { Text("Cancelar") } }
    )
}
