package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal val personalThemeOptions = listOf(
    "multicolor" to "Multicolorido", "red" to "Vermelho", "gold" to "Dourado",
    "green" to "Verde", "blue" to "Azul", "orange" to "Laranja",
    "glass" to "Glass Soft", "expressive" to "Expressivo", "foco" to "Foco (Fosco)"
)

internal fun personalThemeLabel(theme: String): String =
    personalThemeOptions.firstOrNull { it.first == theme }?.second ?: "Multicolorido"

internal fun personalAppearanceModeLabel(mode: String): String = when (mode) {
    "light" -> "Claro"
    "dark" -> "Escuro"
    else -> "Padrão do aparelho"
}

/** Presentation only. Expansion is independent from the settings' values and callbacks. */
@Composable
internal fun PersonalSettingsSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SettingsSectionHeader(title, summary, expanded, onToggle)
        if (expanded) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                content()
            }
        }
    }
}
