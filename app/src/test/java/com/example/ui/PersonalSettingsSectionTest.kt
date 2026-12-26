package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PersonalSettingsSectionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun summaryPreservesAllNineThemesAndAppearanceModes() {
        assertEquals(9, personalThemeOptions.size)
        assertEquals(9, personalThemeOptions.map { it.first }.toSet().size)
        assertEquals(setOf("multicolor", "red", "gold", "green", "blue", "orange", "glass", "expressive", "foco"), personalThemeOptions.map { it.first }.toSet())
        personalThemeOptions.forEach { (key, label) -> assertEquals(label, personalThemeLabel(key)) }
        assertEquals("Multicolorido", personalThemeLabel("unknown"))
        assertEquals("Claro", personalAppearanceModeLabel("light"))
        assertEquals("Escuro", personalAppearanceModeLabel("dark"))
        assertEquals("Padrão do aparelho", personalAppearanceModeLabel("system"))
    }

    @Test fun advancedControlsExpandSeparatelyAndReopenWithoutChangingValues() {
        var setting = false
        compose.setContent {
            MaterialTheme {
                var expanded by remember { mutableStateOf(false) }
                var advanced by remember { mutableStateOf(false) }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PersonalSettingsSection("Texto e acessibilidade", "Escala e letras", expanded, { expanded = !expanded }) {
                        Text("Escala da interface")
                        PersonalSettingsSection("Ajustes avançados de texto", "Código e título", advanced, { advanced = !advanced }) {
                            androidx.compose.material3.TextButton(onClick = { setting = true }) { Text("Ajustar código") }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Escala da interface").assertDoesNotExist()
        compose.onNodeWithText("Texto e acessibilidade").performClick()
        compose.onNodeWithText("Escala da interface").assertExists()
        compose.onNodeWithText("Ajustar código").assertDoesNotExist()
        compose.onNodeWithText("Ajustes avançados de texto").performClick()
        compose.onNodeWithText("Ajustar código").performClick()
        compose.runOnIdle { assertTrue(setting) }
        compose.onNodeWithText("Texto e acessibilidade").performClick()
        compose.onNodeWithText("Ajustar código").assertDoesNotExist()
        compose.onNodeWithText("Texto e acessibilidade").performClick()
        compose.onNodeWithText("Ajustar código").assertExists()
        compose.runOnIdle { assertTrue(setting) }
    }

    @Test fun widgetsKeepEveryExistingEntryAndGroupByPurpose() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { NrdQuickAccessSettings() }
            }
        }
        compose.onNodeWithText("Widgets", substring = false).assertDoesNotExist()
        compose.onNodeWithText("Atalhos e widgets").performClick()
        listOf("Widgets", "Adicionar widget NRD Rápido", "Adicionar widget Consultar Código",
            "Adicionar widget Consultar Preços", "Adicionar widget Minhas Folgas", "Adicionar widget Encarte Natal/RN",
            "Atalhos da tela inicial", "Painel rápido do Android").forEach {
            compose.onNodeWithText(it).performScrollTo().assertExists()
        }
        compose.onNodeWithText("Atalhos e widgets").performScrollTo().performClick()
        compose.onNodeWithText("Adicionar widget NRD Rápido").assertDoesNotExist()
    }
}
