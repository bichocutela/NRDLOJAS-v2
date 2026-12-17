package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DaysOffWalletClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DaysOffWalletButton() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try { ready = DaysOffWalletClient.available() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { ready = false }
    }
    if (!ready) return
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Image(painterResource(R.drawable.nrd_wallet_days_off_hero), null,
            Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
        Image(painterResource(R.drawable.nrd_google_wallet_add_pt), "Adicionar à Carteira do Google",
            Modifier.fillMaxWidth().padding(8.dp).heightIn(min = 48.dp)
                .clickable(enabled = !busy, role = Role.Button) { confirm = true },
            contentScale = ContentScale.Fit)
        TextButton(enabled = !busy, onClick = {
            busy = true
            message = null
            scope.launch {
                try { message = DaysOffWalletClient.refreshSavedCard() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { message = "Não foi possível confirmar a atualização do cartão." }
                finally { busy = false }
            }
        }) { Text("Sincronizar agora") }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Adicionar Minhas Folgas?") },
        text = { Text("Somente suas próximas folgas lançadas manualmente serão enviadas à Carteira do Google. O cartão salvo será atualizado conforme você editar as datas no NRD.") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        confirmButton = { TextButton(onClick = {
            confirm = false
            busy = true
            message = null
            scope.launch {
                try {
                    val save = DaysOffWalletClient.createSaveLink()
                    if (save == null) message = "Nenhuma próxima folga cadastrada e sincronizada. Salve uma data e tente de novo."
                    else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(save)))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { message = "Não foi possível abrir a Carteira agora. Tente novamente." }
                finally { busy = false }
            }
        }) { Text("Continuar") } }
    )
}
