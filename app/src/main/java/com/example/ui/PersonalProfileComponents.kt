package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.Product
import com.example.data.displayName
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalGlassSoftStyle
import kotlinx.coroutines.launch

@Composable
internal fun PersonalProfileHeader(name: String, label: String, avatarId: Int, onChooseAvatar: () -> Unit, onLogin: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ProfileAvatarCircle(avatarId = avatarId, size = 72.dp, onClick = onChooseAvatar)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text(label, Modifier.padding(horizontal = 12.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
            }
            TextButton(onClick = onChooseAvatar, contentPadding = PaddingValues(0.dp)) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Trocar avatar")
            }
        }
    }
    if (onLogin != null) Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sua conta NRD", fontWeight = FontWeight.Bold)
            Text("Entre para recuperar suas preferências e recursos da conta.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = onLogin) { Text("Entrar") }
        }
    }
}

@Composable
internal fun PersonalProfileSummary(nextDayOff: String?, balance: String, onDaysOff: () -> Unit, onPoint: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(Modifier.weight(1f).clickable(onClick = onDaysOff), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.CalendarToday, null, tint = MaterialTheme.colorScheme.primary)
                Text("Próxima folga", style = MaterialTheme.typography.labelMedium)
                Text(nextDayOff ?: "Consultar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        Card(Modifier.weight(1f).clickable(onClick = onPoint), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.AccessTime, null, tint = MaterialTheme.colorScheme.primary)
                Text("Banco de horas", style = MaterialTheme.typography.labelMedium)
                Text(balance, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun ProfileSectionTitle(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold)
}

@Composable
private fun ProfileShortcut(label: String, icon: ImageVector, expressiveColor: Color, onClick: () -> Unit) {
    val expressive = LocalExpressiveStyle.current.enabled
    val tint = if (expressive) expressiveColor else MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).background(tint.copy(alpha = 0.12f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PersonalProfileShortcutGroups(linked: Boolean, canUseOffers: Boolean, action: (String) -> Unit) {
    ProfileSectionTitle("MINHA ATIVIDADE")
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column {
            ProfileShortcut("Produtos favoritos", Icons.Default.Favorite, Color(0xFFE5A000)) { action("favorites") }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            ProfileShortcut("Histórico de pesquisas", Icons.Default.History, Color(0xFFCF426C)) { action("history") }
            if (canUseOffers) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                ProfileShortcut("Loja de ofertas favorita", Icons.Default.LocalOffer, Color(0xFF6A56C8)) { action("offers") }
            }
        }
    }
    ProfileSectionTitle("PREFERÊNCIAS")
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column {
            ProfileShortcut("Aparência", Icons.Default.Palette, Color(0xFF1688BE)) { action("appearance") }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            ProfileShortcut("Notificações", Icons.Default.Notifications, Color(0xFFC63D67)) { action("notifications") }
            if (linked) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                ProfileShortcut("Sincronizar preferências e atividade", Icons.Default.Sync, Color(0xFF008D6C)) { action("sync") }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                ProfileShortcut("Importar preferências locais", Icons.Default.CloudUpload, Color(0xFF1688BE)) { action("import_preferences") }
            }
        }
    }
    if (!linked) Text("Preferências e atividade salvas neste aparelho.", Modifier.padding(top=6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalPersonalProfileScreen(name: String, label: String, linked: Boolean, avatarId: Int,
    canUseOffers: Boolean, onChooseAvatar: () -> Unit, onLogin: (() -> Unit)?, onBack: () -> Unit, onAction: (String) -> Unit) {
    val translucent = LocalExpressiveStyle.current.enabled || LocalGlassSoftStyle.current.enabled
    Scaffold(containerColor = if (translucent) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = { TopAppBar(title = { Text("Meu Perfil") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { PersonalProfileHeader(name, label, avatarId, onChooseAvatar, onLogin) }
            item { PersonalProfileShortcutGroups(linked, canUseOffers, onAction) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileActivityScreen(kind: String, viewModel: MainViewModel, onBack: () -> Unit, onProduct: (String) -> Unit) {
    val favorites by viewModel.favorites.collectAsState()
    val history by viewModel.history.collectAsState()
    val isFavorite = kind == "favorites"
    val products: List<Product> = if (isFavorite) favorites else history
    val scope = rememberCoroutineScope()
    val owner = com.example.data.personalProfileAccountUid()
    var canImport by remember(owner) { mutableStateOf(false) }
    var confirmImport by remember(owner) { mutableStateOf(false) }
    var confirmClear by remember(owner) { mutableStateOf(false) }
    LaunchedEffect(owner) { canImport = owner?.let { viewModel.hasLocalActivityToImport(it) } == true }
    Scaffold(containerColor = if (LocalExpressiveStyle.current.enabled || LocalGlassSoftStyle.current.enabled) Color.Transparent else MaterialTheme.colorScheme.background, topBar = { TopAppBar(title = { Text(if (isFavorite) "Produtos favoritos" else "Histórico de pesquisas") },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") } },
        actions = { if (!isFavorite && products.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Default.DeleteOutline, "Limpar histórico") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (canImport) item { OutlinedButton(onClick = { confirmImport = true }, modifier = Modifier.fillMaxWidth()) { Text("Importar favoritos e histórico deste aparelho") } }
            if (products.isEmpty()) item { Text(if (isFavorite) "Você ainda não marcou produtos como favoritos." else "Nenhuma pesquisa recente.", style = MaterialTheme.typography.bodyMedium) }
            items(products, key = { it.code }) { product ->
                Card(Modifier.fillMaxWidth().clickable { onProduct(product.code) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(product.displayName, fontWeight = FontWeight.Medium); Text(product.code, style = MaterialTheme.typography.bodySmall) }
                        IconButton(onClick = { viewModel.toggleFavorite(product) }) { Icon(if (product.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorito") }
                    }
                }
            }
        }
    }
    if (confirmImport && owner != null) AlertDialog(onDismissRequest = { confirmImport = false }, title = { Text("Importar atividade local?") },
        text = { Text("Confirme que os favoritos e o histórico locais são seus. Serão copiados sem apagar os originais nem substituir escolhas já sincronizadas.") },
        confirmButton = { TextButton(onClick = { confirmImport = false; scope.launch { viewModel.importLocalActivity(owner); canImport = false } }) { Text("Importar") } },
        dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Cancelar") } })
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Limpar histórico?") },
        text = { Text("Os registros recentes deste perfil serão removidos.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; viewModel.clearHistory() }) { Text("Limpar") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } })
}
