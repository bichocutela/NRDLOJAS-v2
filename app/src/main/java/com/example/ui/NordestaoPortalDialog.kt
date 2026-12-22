package com.example.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.NordestaoPortalLinks
import com.example.data.NordestaoPortalSession
import com.example.data.isNordestaoProfile
import com.google.firebase.auth.FirebaseAuth

/** The official site renders inside NRD. There is no JavaScript bridge,
 * form interception, token extraction or shared/default WebView profile. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NordestaoPortalDialog(initialUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val auth = remember { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
    val originalUid = remember { auth?.currentUser?.uid }
    val persistentUid = remember { auth?.currentUser?.takeUnless { it.isAnonymous }?.uid }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val supported = remember {
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    }
    val profile = remember {
        if (supported && NordestaoPortalLinks.isTrusted(initialUrl))
            runCatching { NordestaoPortalSession.profile(context, persistentUid) }.getOrNull()
        else null
    }
    var failure by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val web = remember(profile, initialUrl) {
        if (profile == null) null else {
            var candidate: WebView? = null
            try {
                // Old names are never reused. Profiles loaded by a previous WebView may
                // need to be deleted after the next fresh process; do not touch other profiles.
                val store = ProfileStore.getInstance()
                store.getAllProfileNames().filter { isNordestaoProfile(it) && it != profile }.forEach {
                    runCatching { store.deleteProfile(it) }
                }
                val view = WebView(context)
                candidate = view
                WebViewCompat.setProfile(view, profile) // before navigation/settings
                check(WebViewCompat.getProfile(view).name == profile)
                view.settings.apply {
                    javaScriptEnabled = true // the official Angular portal needs JavaScript
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    @Suppress("DEPRECATION")
                    savePassword = false
                }
                view.webViewClient = object : WebViewClient() {
                    private fun block(url: String): Boolean {
                        if (NordestaoPortalLinks.isTrusted(url)) return false
                        failure = "O portal tentou abrir outro endereço. Por segurança, a navegação foi interrompida."
                        loading = false
                        return true
                    }
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.isForMainFrame && block(request.url.toString())
                    @Suppress("DEPRECATION")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = block(url)
                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        if (block(url)) { view.stopLoading(); return }
                        loading = true
                    }
                    override fun onPageFinished(view: WebView, url: String) { loading = false }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) { failure = "Não foi possível abrir o portal oficial. Tente novamente."; loading = false }
                    }
                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                        if (request.isForMainFrame) { failure = "O Nordestão não respondeu à consulta. Tente novamente."; loading = false }
                    }
                    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                        handler.cancel()
                        failure = "Não foi possível verificar a conexão segura com o Nordestão."
                        loading = false
                    }
                }
                view.loadUrl(initialUrl)
                view
            } catch (_: Exception) {
                candidate?.destroy()
                null
            }
        }
    }
    DisposableEffect(auth, web) {
        val listener = FirebaseAuth.AuthStateListener { state ->
            if (state.currentUser?.uid != originalUid) {
                web?.stopLoading()
                latestDismiss()
            }
        }
        auth?.addAuthStateListener(listener)
        onDispose {
            auth?.removeAuthStateListener(listener)
            web?.let { view ->
                view.stopLoading()
                if (persistentUid == null || auth?.currentUser?.uid != originalUid) {
                    runCatching {
                        val scoped = WebViewCompat.getProfile(view)
                        // Clear only this specific dedicated profile, never the default WebView.
                        if (scoped.name == profile) {
                            scoped.cookieManager.removeAllCookies(null)
                            scoped.webStorage.deleteAllData()
                        }
                    }
                }
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            }
            if (persistentUid == null && profile != null && supported) {
                runCatching { ProfileStore.getInstance().deleteProfile(profile) }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("Voltar") }
                    Text("Nordestão Pra Você", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (web != null) TextButton(onClick = { failure = null; web.loadUrl(NordestaoPortalLinks.showcase) }) { Text("Ofertas") }
                }
                Text("pravoce.nordestao.com.br · Portal oficial", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium)
                Text(if (persistentUid != null) "Conta pessoal · confira o titular e a loja." else "Sessão de visitante: entre novamente ao reabrir.",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (web == null) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("O login interno precisa de uma versão atualizada do Android System WebView com sessões separadas. Atualize esse componente e tente novamente.")
                        OutlinedButton(onClick = { openNordestaoPortalInBrowser(context, initialUrl) }) { Text("Abrir no navegador (alternativa)") }
                    }
                } else {
                    val error = failure
                    if (error != null) {
                        Column(Modifier.padding(16.dp)) {
                            Text(error, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { failure = null; web.loadUrl(initialUrl) }) { Text("Tentar novamente") }
                        }
                    } else {
                        AndroidView(factory = { web }, modifier = Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}
