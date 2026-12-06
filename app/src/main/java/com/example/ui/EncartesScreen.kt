package com.example.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.example.data.EncartesCache
import com.example.data.EncartesRepository
import com.example.data.EncartesSnapshot
import com.example.entrypoints.NrdLeafletWidgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal fun encartePdfDownloadName(name: String): String {
    val clean = name.replace(Regex("[^\\p{L}\\p{M}\\p{N} _-]+"), " ")
        .replace(Regex("\\s+"), " ").trim().take(100).trimEnd()
    return "${clean.ifBlank { "Encarte" }}.pdf"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EncartesScreen(onNavigateBack: () -> Unit) {
    var snapshot by remember { mutableStateOf(EncartesSnapshot()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val encartes = remember(snapshot, now) { snapshot.activeAt(now) }
    var loading by remember { mutableStateOf(true) }
    var cacheLoaded by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = encartes.firstOrNull { it.id == selectedId }
    var readyPdf by remember(selected?.pdf) { mutableStateOf<File?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingPdfPath by rememberSaveable { mutableStateOf<String?>(null) }
    var savingPdf by remember { mutableStateOf(false) }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destination ->
        val path = pendingPdfPath
        pendingPdfPath = null
        if (destination != null && path != null) {
            savingPdf = true
            scope.launch {
                val message = try {
                    withContext(Dispatchers.IO) {
                        val pdf = File(path)
                        if (!pdf.isFile) throw IOException("Cached PDF unavailable")
                        val output = context.contentResolver.openOutputStream(destination)
                            ?: throw IOException("Destination unavailable")
                        output.use { stream -> pdf.inputStream().use { it.copyTo(stream) } }
                    }
                    "PDF do encarte salvo."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    "Não foi possível baixar o PDF. Tente novamente."
                } finally {
                    savingPdf = false
                }
                snackbar.showSnackbar(message)
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Expiry must not depend on how long an in-flight network request takes.
    LaunchedEffect(lifecycle, snapshot) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(snapshot.millisUntilNextExpiry(now)?.coerceIn(1, 60_000) ?: 60_000)
            }
        }
    }
    LaunchedEffect(lifecycle, refreshKey) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!cacheLoaded) {
                val cached = withContext(Dispatchers.IO) { EncartesCache.read(context.cacheDir) }
                snapshot = snapshot.fromCache(cached)
                now = System.currentTimeMillis()
                cacheLoaded = true
            }
            while (true) {
                loading = true
                val fresh = try {
                    EncartesRepository.load()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                // Even a successful empty response replaces both memory and the offline cache.
                snapshot = if (fresh != null) snapshot.onSuccess(fresh) else snapshot.onFailure()
                now = System.currentTimeMillis()
                if (snapshot.activeAt(now).none { it.id == selectedId }) selectedId = null
                loading = false
                if (fresh != null) withContext(Dispatchers.IO) {
                    EncartesCache.write(context.cacheDir, fresh)
                    NrdLeafletWidgets.onCatalogChanged(context, fresh)
                }
                delay(60_000)
            }
        }
    }
    LaunchedEffect(cacheLoaded, loading, encartes, selectedId) {
        if (cacheLoaded && !loading && selectedId != null &&
            encartes.none { it.id == selectedId }) selectedId = null
    }
    val goBack = { if (selectedId != null) selectedId = null else onNavigateBack() }
    BackHandler(onBack = goBack)
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), snackbarHost = { SnackbarHost(snackbar) }, topBar = {
        TopAppBar(windowInsets = WindowInsets(0, 0, 0, 0), title = { Text(if (selected != null) selected.name else "Encartes") },
            navigationIcon = { IconButton(onClick = goBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
            actions = {
                if (selected != null) {
                    IconButton(
                        enabled = readyPdf != null && pendingPdfPath == null && !savingPdf,
                        onClick = {
                            val pdf = readyPdf ?: return@IconButton
                            pendingPdfPath = pdf.absolutePath
                            try {
                                savePdf.launch(encartePdfDownloadName(selected.name))
                            } catch (_: ActivityNotFoundException) {
                                pendingPdfPath = null
                                scope.launch { snackbar.showSnackbar("Não foi possível abrir o seletor de arquivos.") }
                            }
                        },
                    ) {
                        if (savingPdf) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.FileDownload, "Baixar PDF completo do encarte")
                    }
                }
                IconButton(onClick = { refreshKey++ }, enabled = !loading) { Icon(Icons.Default.Refresh, "Atualizar encartes") }
                if (selected == null) EncarteNotificationBell()
            })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (snapshot.isStale && encartes.isNotEmpty()) {
                Text(
                    if (loading) "Mostrando a lista salva enquanto atualiza."
                    else "Não foi possível atualizar. Mostrando os encartes vigentes salvos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (selected != null) {
                Text("Natal e região • ${selected.validity}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                EncartePdfReader(url = selected.pdf, modifier = Modifier.weight(1f).fillMaxWidth(),
                    onPdfReady = { readyPdf = it })
            } else {
                Text("Natal e região", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
                when {
                    snapshot.isStale && encartes.isEmpty() && !loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Não foi possível atualizar os encartes. Tente novamente.")
                            Button(onClick = { refreshKey++ }) { Text("Tentar novamente") }
                        }
                    }
                    encartes.isEmpty() && !loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Nenhum encarte disponível para Natal no momento.", modifier = Modifier.padding(24.dp))
                    }
                    else -> LazyVerticalGrid(columns = GridCells.Adaptive(150.dp),
                        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(encartes, key = { it.id }) { encarte ->
                            Card(onClick = { selectedId = encarte.id }) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(encarte.name, style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(8.dp))
                                    AsyncImage(model = encarte.image, contentDescription = "Capa de ${encarte.name}",
                                        modifier = Modifier.fillMaxWidth().height(190.dp), contentScale = ContentScale.Fit)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Validade: ${encarte.validity}", style = MaterialTheme.typography.bodySmall)
                                    Text("Abrir encarte", color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
