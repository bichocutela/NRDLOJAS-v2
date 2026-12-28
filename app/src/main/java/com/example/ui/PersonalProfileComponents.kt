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
private fun profileSurface(): Color {
    val expressive = LocalExpressiveStyle.current.enabled
    val glass = com.example.ui.theme.LocalExpressiveGlassStyle.current
    val soft = LocalGlassSoftStyle.current
    val colors = MaterialTheme.colorScheme
    return when {
        glass.enabled -> glass.surfaceBase.copy(alpha = if (glass.isDark) .86f else .83f)
        expressive && !com.example.ui.theme.LocalNrdDarkMode.current -> Color(0xFFF7FAFD)
        expressive -> colors.surfaceContainer
        soft.enabled -> colors.surface.copy(alpha = soft.surfaceAlpha)
        else -> colors.surface
    }
}

@Composable
private fun profileLinkColor(): Color = if (LocalExpressiveStyle.current.enabled && !com.example.ui.theme.LocalNrdDarkMode.current)
    Color(0xFF175A9C) else MaterialTheme.colorScheme.primary

@Composable
private fun ProfileIconTile(icon: ImageVector, color: Color, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val expressive = LocalExpressiveStyle.current.enabled
    val tint = if (expressive) color else MaterialTheme.colorScheme.primary
    Box(Modifier.size(size).background(tint.copy(alpha = if (expressive) .14f else .10f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp))
    }
}

@Composable
internal fun PersonalProfileHeader(name: String, label: String, avatarId: Int, onChooseAvatar: () -> Unit, onLogin: (() -> Unit)? = null) {
    val linked = label != "Perfil local"
    val expressive = LocalExpressiveStyle.current.enabled
    val light = !com.example.ui.theme.LocalNrdDarkMode.current
    val chipColor = when {
        expressive && linked && light -> Color(0xFFCFF6E7)
        expressive && linked -> Color(0xFF174A3C)
        expressive && light -> Color(0xFFD6E7F4)
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val chipText = when {
        expressive && linked && light -> Color(0xFF006B46)
        expressive && linked -> Color(0xFFADF2D5)
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ProfileAvatarCircle(avatarId = avatarId, size = 88.dp, onClick = onChooseAvatar)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Surface(shape = RoundedCornerShape(30.dp), color = chipColor, contentColor = chipText) {
                Row(Modifier.padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(if (linked) Icons.Default.CheckCircle else Icons.Default.PersonOutline, null, modifier = Modifier.size(15.dp))
                    Text(label, style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(Modifier.clickable(onClick = onChooseAvatar).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Default.Edit, null, tint = profileLinkColor(), modifier = Modifier.size(17.dp))
                Text("Trocar avatar", color = profileLinkColor(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
    }
    if (onLogin != null) Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = profileSurface())) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileIconTile(Icons.Default.PersonOutline, Color(0xFF1976D2), 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Sua conta NRD", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text("Entre com sua conta para acessar seus recursos.", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onLogin, colors = ButtonDefaults.buttonColors(containerColor = profileLinkColor())) { Text("Entrar") }
        }
    }
}

@Composable
private fun ProfileSummaryCard(label: String, value: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = profileSurface())) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 9.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileIconTile(icon, tint, 35.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Default.ChevronRight, null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PersonalProfileSummary(nextDayOff: String?, balance: String, onDaysOff: () -> Unit, onPoint: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProfileSummaryCard("Próxima folga", nextDayOff ?: "Consultar", Icons.Default.CalendarToday, Color(0xFF744BCE), Modifier.weight(1f), onDaysOff)
        ProfileSummaryCard("Banco de horas", balance, Icons.Default.AccessTime, Color(0xFF176BCD), Modifier.weight(1f), onPoint)
    }
}

@Composable
internal fun ProfileSectionTitle(text: String) {
    Text(text, Modifier.padding(start = 6.dp, top = 9.dp, bottom = 5.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold)
}

internal data class PersonalProfileRow(val key: String, val label: String, val icon: ImageVector, val color: Color)

@Composable
private fun ProfileRowGroup(rows: List<PersonalProfileRow>, action: (String) -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = profileSurface())) {
        Column {
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 54.dp, end = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .50f))
                Row(Modifier.fillMaxWidth().clickable { action(row.key) }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    ProfileIconTile(row.icon, row.color, 34.dp)
                    Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
internal fun PersonalProfileRoutineGroup(action: (String) -> Unit) {
    ProfileSectionTitle("MINHA ROTINA")
    ProfileRowGroup(listOf(
        PersonalProfileRow("days_off", "Minhas folgas", Icons.Default.CalendarToday, Color(0xFF009D70)),
        PersonalProfileRow("research", "Pesquisas", Icons.Default.Assignment, Color(0xFF1688BE)),
        PersonalProfileRow("point", "Meu ponto e banco de horas", Icons.Default.AccessTime, Color(0xFF176BCD)),
        PersonalProfileRow("reports", "Relatórios pessoais", Icons.Default.BarChart, Color(0xFF7455CF))
    ), action)
}

@Composable
internal fun PersonalProfileShortcutGroups(linked: Boolean, canUseOffers: Boolean, action: (String) -> Unit) {
    ProfileSectionTitle("MINHA ATIVIDADE")
    ProfileRowGroup(buildList {
        add(PersonalProfileRow("favorites", "Produtos favoritos", Icons.Default.StarBorder, Color(0xFFD89B00)))
        add(PersonalProfileRow("history", "Histórico de pesquisas", Icons.Default.Search, Color(0xFFCF426C)))
        if (canUseOffers) add(PersonalProfileRow("offers", "Loja de ofertas favorita", Icons.Default.LocalOffer, Color(0xFF6A56C8)))
    }, action)
    ProfileSectionTitle("PREFERÊNCIAS")
    ProfileRowGroup(buildList {
        add(PersonalProfileRow("appearance", "Aparência", Icons.Default.Palette, Color(0xFF1688BE)))
        add(PersonalProfileRow("notifications", "Notificações", Icons.Default.Notifications, Color(0xFFC63D67)))
        if (linked) add(PersonalProfileRow("sync_options", "Sincronização de dados", Icons.Default.Sync, Color(0xFF008D6C)))
    }, action)
    if (!linked) Row(Modifier.padding(top = 10.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(Icons.Default.InfoOutline, null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Preferências e atividade salvas neste aparelho.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PersonalProfileOverviewContent(name: String, label: String, linked: Boolean, avatarId: Int,
    canUseRoutine: Boolean, canUseOffers: Boolean, nextDayOff: String?, balance: String,
    onChooseAvatar: () -> Unit, onLogin: (() -> Unit)?, onRoutine: (String) -> Unit, onAction: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        PersonalProfileHeader(name, label, avatarId, onChooseAvatar, onLogin)
        if (canUseRoutine) {
            PersonalProfileSummary(nextDayOff, balance, { onRoutine("days_off") }, { onRoutine("point") })
            PersonalProfileRoutineGroup(onRoutine)
        }
        PersonalProfileShortcutGroups(linked, canUseOffers, onAction)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalPersonalProfileScreen(name: String, label: String, linked: Boolean, avatarId: Int,
    canUseOffers: Boolean, onChooseAvatar: () -> Unit, onLogin: (() -> Unit)?, onBack: () -> Unit, onAction: (String) -> Unit) {
    val translucent = LocalExpressiveStyle.current.enabled || LocalGlassSoftStyle.current.enabled
    Scaffold(containerColor = if (translucent) Color.Transparent else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(title = { Text("Meu Perfil", fontWeight = FontWeight.Bold) },
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = if (translucent) Color.Transparent else MaterialTheme.colorScheme.surface),
                actions = {
                    if (linked) IconButton(onClick = { onAction("sync") }) { Icon(Icons.Default.Refresh, "Atualizar") }
                    IconButton(onClick = { onAction("appearance") }) { Icon(Icons.Default.Settings, "Configurações") }
                })
        }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            item { PersonalProfileOverviewContent(name, label, linked, avatarId, false, canUseOffers, null, "", onChooseAvatar, onLogin, {}, onAction) }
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
