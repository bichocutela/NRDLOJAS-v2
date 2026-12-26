package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.glassSoftShadow
import com.example.ui.theme.expressiveShadow

internal enum class MestreSettingsEntry(val label: String, val detail: String) {
    APPEARANCE("Aparência global", "Tema, modo visual e fundos programados"),
    HOME("Tela Home", "Seções, quantidade de produtos e carrossel"),
    ICONS("Ícones", "Visualizar artes e programar o ícone para todos os usuários"),
    CARD("Aparência Cartão", "Fundo do cartão-convênio por tema"),
    CONSULTATION("Aparência Consultar Produtos", "Fundos e enquadramento exclusivos da consulta"),
    BUBBLES("Movimentos das Bolhas", "Velocidade e trajetos do Glass Expressivo"),
    PHOTOS("Fotos dos produtos", "Fontes e prioridade de imagens"),
    SCHEDULE("Inserir Escala", "Ler foto, conferir matrículas na Área Restrita e publicar folgas"),
    STORES("Habilitar lojas", "Habilitar lojas e publicar documentos Visual Mix de promoções"),
    TRAINING("Aba Treinamento", "Gerenciar treinamento"),
    NOTIFICATIONS("Notificações globais", "Políticas aplicadas aos aparelhos dos usuários"),
    NOVELTY("Inserir Novidade", "Crie avisos visuais por versão do aplicativo"),
    ACCESS("Cadastros e Acessos", "Criar login e escolher as abas permitidas"),
    LOGINS("Logins", "Testar e trocar os acessos de Ofertas, Sistema e Sistema Tech"),
    UPDATE("Atualização do aplicativo", "Escolher a versão mínima permitida"),
    PWA("PWA", "Mostrar ou ocultar Promoções e Consultar Preços na versão web")
}

internal enum class MestreSettingsGroup(val label: String, val detail: String, val entries: List<MestreSettingsEntry>) {
    APPEARANCE("Aparência e interface", "Visual, organização e elementos da tela", listOf(
        MestreSettingsEntry.APPEARANCE, MestreSettingsEntry.HOME, MestreSettingsEntry.ICONS,
        MestreSettingsEntry.CARD, MestreSettingsEntry.CONSULTATION, MestreSettingsEntry.BUBBLES
    )),
    OPERATIONS("Conteúdo e operação", "Fotos, escalas, lojas e treinamento", listOf(
        MestreSettingsEntry.PHOTOS, MestreSettingsEntry.SCHEDULE, MestreSettingsEntry.STORES, MestreSettingsEntry.TRAINING
    )),
    COMMUNICATION("Comunicação", "Notificações globais e novidades", listOf(
        MestreSettingsEntry.NOTIFICATIONS, MestreSettingsEntry.NOVELTY
    )),
    SYSTEM("Administração e sistema", "Cadastros, acessos, logins, atualização e PWA", listOf(
        MestreSettingsEntry.ACCESS, MestreSettingsEntry.LOGINS, MestreSettingsEntry.UPDATE, MestreSettingsEntry.PWA
    ))
}

@Composable
internal fun MestreGroupedSettingsHub(
    onOpenHome: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenCardAppearance: () -> Unit,
    onOpenBubbles: () -> Unit,
    onOpenConsultationAppearance: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenLauncherIcons: () -> Unit,
    onOpenNovelties: () -> Unit,
    onOpenWorkSchedule: () -> Unit,
    onOpenAccess: () -> Unit,
    onOpenLogins: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenPwa: () -> Unit,
    onOpenPromotionStores: () -> Unit,
    onOpenTraining: () -> Unit
) {
    MestreGroupedSettingsContent(
        onOpen = { entry ->
            when (entry) {
                MestreSettingsEntry.APPEARANCE -> onOpenAppearance()
                MestreSettingsEntry.HOME -> onOpenHome()
                MestreSettingsEntry.ICONS -> onOpenLauncherIcons()
                MestreSettingsEntry.CARD -> onOpenCardAppearance()
                MestreSettingsEntry.CONSULTATION -> onOpenConsultationAppearance()
                MestreSettingsEntry.BUBBLES -> onOpenBubbles()
                MestreSettingsEntry.SCHEDULE -> onOpenWorkSchedule()
                MestreSettingsEntry.STORES -> onOpenPromotionStores()
                MestreSettingsEntry.TRAINING -> onOpenTraining()
                MestreSettingsEntry.NOTIFICATIONS -> onOpenNotifications()
                MestreSettingsEntry.NOVELTY -> onOpenNovelties()
                MestreSettingsEntry.ACCESS -> onOpenAccess()
                MestreSettingsEntry.LOGINS -> onOpenLogins()
                MestreSettingsEntry.UPDATE -> onOpenUpdates()
                MestreSettingsEntry.PWA -> onOpenPwa()
                // Photos retains its existing expandable settings editor, rather than a new route.
                MestreSettingsEntry.PHOTOS -> Unit
            }
        },
        photoSettings = { visible -> MestreProductImageSources(visible = visible) }
    )
}

@Composable
internal fun MestreGroupedSettingsContent(
    onOpen: (MestreSettingsEntry) -> Unit,
    photoSettings: @Composable (Boolean) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(MestreSettingsGroup.APPEARANCE.name) }
    val expressive = LocalExpressiveStyle.current.enabled
    val profile = rememberNrdScreenProfile()
    val shape = if (expressive) RoundedCornerShape(if (profile.compact) 20.dp else 24.dp) else MaterialTheme.shapes.medium
    Text(
        "Alterações globais para todos os usuários",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
    )
    Text(
        "Cada alteração é publicada separadamente.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
    )
    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MestreSettingsGroup.entries.forEach { group ->
            key(group.name) {
                val isOpen = expanded == group.name
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth().glassSoftShadow(shape).expressiveShadow(shape, 5.dp),
                    shape = shape
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) {
                                expanded = if (isOpen) "" else group.name
                            }.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(groupIcon(group), null, tint = expressiveFunctionIconColor(group.label), modifier = Modifier.size(26.dp))
                            Column(Modifier.weight(1f)) {
                                Text(group.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(group.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(if (isOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isOpen) "Recolher" else "Expandir", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        group.entries.forEach { entry ->
                            key(entry.name) {
                                if (entry == MestreSettingsEntry.PHOTOS) {
                                    if (isOpen) HorizontalDivider()
                                    // Always compose this editor so collapsing a group does not cancel
                                    // its publication coroutine or discard an unsaved photo-source draft.
                                    photoSettings(isOpen)
                                } else if (isOpen) {
                                    HorizontalDivider()
                                    MestreGroupedSettingsRow(entry) { onOpen(entry) }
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
private fun MestreGroupedSettingsRow(entry: MestreSettingsEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(entryIcon(entry), null, tint = expressiveFunctionIconColor(entry.label), modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun groupIcon(group: MestreSettingsGroup): ImageVector = when (group) {
    MestreSettingsGroup.APPEARANCE -> Icons.Default.Palette
    MestreSettingsGroup.OPERATIONS -> Icons.Default.Inventory
    MestreSettingsGroup.COMMUNICATION -> Icons.Default.Notifications
    MestreSettingsGroup.SYSTEM -> Icons.Default.Settings
}

private fun entryIcon(entry: MestreSettingsEntry): ImageVector = when (entry) {
    MestreSettingsEntry.APPEARANCE, MestreSettingsEntry.ICONS, MestreSettingsEntry.CONSULTATION -> Icons.Default.Palette
    MestreSettingsEntry.HOME -> Icons.Default.Home
    MestreSettingsEntry.CARD -> Icons.Default.CreditCard
    MestreSettingsEntry.BUBBLES -> Icons.Default.Waves
    MestreSettingsEntry.PHOTOS -> Icons.Default.ImageSearch
    MestreSettingsEntry.SCHEDULE, MestreSettingsEntry.TRAINING -> Icons.Default.CalendarMonth
    MestreSettingsEntry.STORES -> Icons.Default.Storefront
    MestreSettingsEntry.NOTIFICATIONS -> Icons.Default.Notifications
    MestreSettingsEntry.NOVELTY -> Icons.Default.NewReleases
    MestreSettingsEntry.ACCESS -> Icons.Default.ManageAccounts
    MestreSettingsEntry.LOGINS -> Icons.Default.Key
    MestreSettingsEntry.UPDATE -> Icons.Default.SystemUpdate
    MestreSettingsEntry.PWA -> Icons.Default.Language
}
