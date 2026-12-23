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
import androidx.compose.runtime.DisposableEffect
import com.google.firebase.auth.FirebaseAuth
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
    val auth = remember { FirebaseAuth.getInstance() }
    var owner by remember { mutableStateOf(auth.currentUser?.takeUnless { it.isAnonymous }?.uid) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { owner = it.currentUser?.takeUnless { user -> user.isAnonymous }?.uid }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    var ready by remember(owner) { mutableStateOf(false) }
    var busy by remember(owner) { mutableStateOf(false) }
    var confirm by remember(owner) { mutableStateOf(false) }
    var message by remember(owner) { mutableStateOf<String?>(null) }
    LaunchedEffect(owner) {
        try { ready = owner?.let { DaysOffWalletClient.available(it) } == true }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { ready = false }
    }
    if (!ready) return
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Image(painterResource(R.drawable.nrd_google_wallet_add_pt), "Adicionar à Carteira do Google",
            Modifier.fillMaxWidth().padding(8.dp).heightIn(min = 48.dp)
                .clickable(enabled = !busy, role = Role.Button) { confirm = true },
            contentScale = ContentScale.Fit)
        TextButton(enabled = !busy, onClick = {
            busy = true
            message = null
            val expectedOwner = owner ?: return@TextButton
            scope.launch {
                try { message = DaysOffWalletClient.refreshSavedCard(expectedOwner) }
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
        text = { Text("Somente suas próximas folgas lançadas manualmente serão enviadas à Carteira do Google. Escolha sua própria conta Google; o cartão individual será atualizado quando você editar as datas no NRD. A Carteira pode levar alguns instantes para exibir as mudanças.") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        confirmButton = { TextButton(onClick = {
            confirm = false
            busy = true
            message = null
            val expectedOwner = owner ?: return@TextButton
            scope.launch {
                try {
                    val save = DaysOffWalletClient.createSaveLink(expectedOwner)
                    if (auth.currentUser?.uid != expectedOwner) return@launch
                    if (save.alreadySaved) message = "Seu cartão já está salvo e atualizado no servidor."
                    else if (save.link == null) message = "Nenhuma próxima folga cadastrada e sincronizada. Salve uma data e tente de novo."
                    else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(save.link)))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { message = "Não foi possível abrir a Carteira agora. Tente novamente." }
                finally { busy = false }
            }
        }) { Text("Continuar") } }
    )
}
