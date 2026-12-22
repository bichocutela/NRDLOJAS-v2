package com.example.entrypoints

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.AppearanceSettings
import com.example.data.RestrictedAccess
import com.example.data.RestrictedAccessRepository
import com.example.data.UpdatePolicyRepository
import com.example.data.acp.AcpApi
import com.example.ui.AcpProductsPanel
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException

/** A floating consultation over the Home screen, independent of the main NRD activity. */
class NrdPriceWidgetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action !in setOf(NrdPriceWidget.ENTRY, NrdPriceWidget.SEARCH, NrdPriceWidget.SCAN)) {
            finish()
            return
        }
        setFinishOnTouchOutside(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val configuration = LocalConfiguration.current
            val maximumHeight = (configuration.screenHeightDp * 0.76f).coerceIn(220f, 560f).dp
            MyApplicationTheme {
                Surface(shape = MaterialTheme.shapes.extraLarge) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = maximumHeight).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painterResource(R.drawable.nrd_widget_logo_multicolor),
                                contentDescription = null, modifier = Modifier.size(52.dp, 36.dp)
                            )
                            Text("Consultar Preços", Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, "Fechar consulta") }
                        }
                        if (intent.action == NrdPriceWidget.ENTRY) {
                            TextButton(onClick = {
                                if (!NrdQuickAccess.pinWidget(this@NrdPriceWidgetActivity, NrdPriceWidget::class.java)) {
                                    Toast.makeText(this@NrdPriceWidgetActivity, "Na tela inicial, procure Consultar Preços em Widgets.", Toast.LENGTH_LONG).show()
                                }
                            }) { Text("Adicionar widget à tela inicial") }
                        }
                        val context = this@NrdPriceWidgetActivity
                        val updatePolicy by remember { UpdatePolicyRepository.observe(context) }
                            .collectAsStateWithLifecycle(initialValue = UpdatePolicyRepository.cached(context))
                        if (updatePolicy.requiresUpdate(BuildConfig.VERSION_NAME)) {
                            Text("Atualize o NRD para consultar preços.")
                        } else {
                            val auth = remember { FirebaseAuth.getInstance() }
                            var uid by remember { mutableStateOf(auth.currentUser?.uid) }
                            DisposableEffect(auth) {
                                val listener = FirebaseAuth.AuthStateListener { uid = it.currentUser?.uid }
                                auth.addAuthStateListener(listener)
                                onDispose { auth.removeAuthStateListener(listener) }
                            }
                            key(uid) {
                                val access by remember { RestrictedAccessRepository.observe() }
                                    .collectAsStateWithLifecycle(initialValue = RestrictedAccess(loading = true))
                                when {
                                    access.loading -> CircularProgressIndicator(Modifier.size(22.dp))
                                    !access.prices -> Text("Acesso não confirmado. Confira sua conexão ou permissão em Consultar Preços no NRD.")
                                    else -> Box(Modifier.weight(1f, fill = false)) {
                                        PricePanel(intent.action == NrdPriceWidget.SCAN)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PricePanel(openCamera: Boolean) {
        val api = remember { AcpApi(applicationContext) }
        DisposableEffect(api) { onDispose { api.close() } }
        var checked by remember { mutableStateOf(false) }
        var allowed by remember { mutableStateOf(false) }
        LaunchedEffect(api) {
            try {
                api.confirmAccess()
                allowed = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                allowed = false
            } finally {
                checked = true
            }
        }
        when {
            !checked -> CircularProgressIndicator(Modifier.size(22.dp))
            !allowed -> Text("Não foi possível liberar a consulta. Verifique a conexão e o acesso no NRD.")
            else -> AcpProductsPanel(
                searchPlaceholder = "Nome, código ou EAN",
                api = api,
                canAddToNrd = false,
                appearance = AppearanceSettings(),
                historyExportBusy = false,
                historyExportMessage = null,
                onExportHistory = { _, _ -> },
                compactWidget = true,
                startWithScanner = openCamera,
                onSessionExpired = { allowed = false }
            )
        }
    }
}
