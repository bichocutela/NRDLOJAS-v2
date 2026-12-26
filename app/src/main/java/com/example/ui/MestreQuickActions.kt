package com.example.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalExpressiveStyle

internal enum class MestreShortcut(val label: String) {
    APPEARANCE("Aparência e agendamentos"),
    ACCESS("Usuários e permissões"),
    CATALOG("Produtos e categorias"),
    CAMPAIGNS("Campanhas e encartes"),
    NOTIFICATIONS("Notificações"),
    CONTENT("Abas e treinamentos")
}

/** Persist stable identifiers, never translated text; malformed or old values fall back safely. */
internal data class MestreShortcutLayout(
    val order: List<MestreShortcut> = MestreShortcut.entries,
    val pinned: Set<MestreShortcut> = emptySet()
) {
    fun visibleOrder(): List<MestreShortcut> {
        val complete = (order + MestreShortcut.entries).distinct()
        return complete.filter { it in pinned } + complete.filterNot { it in pinned }
    }

    fun togglePin(action: MestreShortcut): MestreShortcutLayout =
        copy(order = visibleOrder(), pinned = if (action in pinned) pinned - action else pinned + action)

    fun canMove(action: MestreShortcut, delta: Int): Boolean {
        if (delta != -1 && delta != 1) return false
        val current = visibleOrder()
        val position = current.indexOf(action)
        val target = current.getOrNull(position + delta) ?: return false
        return (action in pinned) == (target in pinned)
    }

    fun move(action: MestreShortcut, delta: Int): MestreShortcutLayout {
        if (!canMove(action, delta)) return this
        val current = visibleOrder().toMutableList()
        val position = current.indexOf(action)
        val neighbor = current[position + delta]
        current[position + delta] = action
        current[position] = neighbor
        return copy(order = current)
    }

    companion object {
        private fun decode(value: String?): List<MestreShortcut> = value.orEmpty().split(',')
            .mapNotNull { name -> MestreShortcut.entries.firstOrNull { it.name == name } }
        fun fromStored(order: String?, pinned: String?): MestreShortcutLayout =
            MestreShortcutLayout(decode(order), decode(pinned).toSet())
    }
}

internal class MestreShortcutPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mestre_shortcuts_v1", Context.MODE_PRIVATE)
    fun read(ownerUid: String?): MestreShortcutLayout {
        if (ownerUid.isNullOrBlank()) return MestreShortcutLayout()
        return runCatching {
            MestreShortcutLayout.fromStored(
                prefs.getString("${ownerUid}_order", null), prefs.getString("${ownerUid}_pinned", null)
            )
        }.getOrDefault(MestreShortcutLayout())
    }

    fun save(ownerUid: String?, layout: MestreShortcutLayout) {
        if (ownerUid.isNullOrBlank()) return
        prefs.edit()
            .putString("${ownerUid}_order", layout.visibleOrder().joinToString(",") { it.name })
            .putString("${ownerUid}_pinned", layout.pinned.joinToString(",") { it.name })
            .apply()
    }
}

internal data class MestreShortcutDestination(
    val label: String, val onClick: (() -> Unit)?
)

private fun MestreShortcut.icon(): ImageVector = when (this) {
    MestreShortcut.APPEARANCE -> Icons.Default.Palette
    MestreShortcut.ACCESS -> Icons.Default.Group
    MestreShortcut.CATALOG -> Icons.Default.Inventory
    MestreShortcut.CAMPAIGNS -> Icons.Default.Campaign
    MestreShortcut.NOTIFICATIONS -> Icons.Default.Notifications
    MestreShortcut.CONTENT -> Icons.Default.Layers
}

@Composable
internal fun MestreQuickActions(
    ownerUid: String?,
    destinations: Map<MestreShortcut, List<MestreShortcutDestination>>
) {
    val context = LocalContext.current
    val preferences = remember(context) { MestreShortcutPreferences(context) }
    var layout by remember(ownerUid) { mutableStateOf(preferences.read(ownerUid)) }
    var showOrganizer by remember(ownerUid) { mutableStateOf(false) }
    var chooser by remember(ownerUid) { mutableStateOf<MestreShortcut?>(null) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Acesso rápido", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = { showOrganizer = true }) { Text("Organizar") }
    }
    Spacer(Modifier.height(4.dp))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        layout.visibleOrder().chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { action ->
                    val routes = destinations[action].orEmpty()
                    MestreShortcutCard(
                        shortcut = action, pinned = action in layout.pinned,
                        modifier = Modifier.weight(1f),
                        enabled = routes.any { it.onClick != null },
                        onClick = {
                            if (routes.size == 1) routes.first().onClick?.invoke()
                            else chooser = action
                        }
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    if (showOrganizer) {
        MestreShortcutOrganizer(
            initial = layout, onDismiss = { showOrganizer = false },
            onSave = {
                preferences.save(ownerUid, it)
                layout = it
                showOrganizer = false
            }
        )
    }
    chooser?.let { action ->
        val routes = destinations[action].orEmpty()
        AlertDialog(
            onDismissRequest = { chooser = null },
            title = { Text(action.label) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    routes.forEach { route ->
                        OutlinedButton(
                            onClick = { chooser = null; route.onClick?.invoke() },
                            enabled = route.onClick != null,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text(route.label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chooser = null }) { Text("Fechar") } }
        )
    }
}

@Composable
private fun MestreShortcutCard(
    shortcut: MestreShortcut, pinned: Boolean, modifier: Modifier,
    enabled: Boolean, onClick: () -> Unit
) {
    val expressive = LocalExpressiveStyle.current.enabled
    OutlinedCard(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 68.dp),
        shape = RoundedCornerShape(if (expressive) 22.dp else 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(shortcut.icon(), null, modifier = Modifier.size(26.dp),
                tint = if (expressive) expressiveFunctionIconColor(shortcut.label) else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(shortcut.label, modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (pinned) Icon(Icons.Default.PushPin, "Favorito fixado",
                modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MestreShortcutOrganizer(
    initial: MestreShortcutLayout,
    onDismiss: () -> Unit,
    onSave: (MestreShortcutLayout) -> Unit
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Organizar acesso rápido") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Fixe os seus favoritos no início e use as setas para ajustar a ordem.",
                    style = MaterialTheme.typography.bodySmall)
                draft.visibleOrder().forEach { action ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(action.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        val pinDescription = if (action in draft.pinned) "Desafixar ${action.label}" else "Fixar ${action.label}"
                        IconButton(
                            onClick = { draft = draft.togglePin(action) },
                            modifier = Modifier.testTag("mestre-pin-${action.name}")
                                .semantics { contentDescription = pinDescription }
                        ) {
                            Icon(Icons.Default.PushPin, null,
                                tint = if (action in draft.pinned) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { draft = draft.move(action, -1) }, enabled = draft.canMove(action, -1)) {
                            Icon(Icons.Default.ArrowUpward, "Subir ${action.label}")
                        }
                        IconButton(onClick = { draft = draft.move(action, 1) }, enabled = draft.canMove(action, 1)) {
                            Icon(Icons.Default.ArrowDownward, "Descer ${action.label}")
                        }
                    }
                    HorizontalDivider()
                }
                TextButton(onClick = { draft = MestreShortcutLayout() }) { Text("Restaurar padrão") }
            }
        },
        confirmButton = { Button(onClick = { onSave(draft) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
