package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalMaterial3Api::class)
class PersonalProfileFidelityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun PreviewTheme(content: @Composable () -> Unit) {
        MyApplicationTheme(appTheme = "expressive", appearanceMode = "light", expressiveStyle = "glass", expressiveGlassAccentColor = "blue") {
            // The preview exercises the approved glass state irrespective of emulated RAM.
            CompositionLocalProvider(
                LocalExpressiveStyle provides ExpressiveStyle(enabled = true, variant = "glass"),
                LocalExpressiveGlassStyle provides ExpressiveGlassStyle(enabled = true, accentName = "blue", accent = Color(0xFF1769AA), isDark = false, bubbleShape = "ring", toneIntensity = .7f)
            ) { NrdAppBackground(Modifier.fillMaxSize(), content) }
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val result = File("build/profile-preview", "$name.jpg")
        result.parentFile?.mkdirs()
        // Robolectric Native renders the actual activity view to a bitmap without
        // PixelCopy's asynchronous wait for a hardware compositor.
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            check(view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            result.outputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream))
            }
            bitmap.recycle()
        }
    }

    @Test fun linkedOverviewRendersGroupedRoutineAndAllNavigation() {
        var routine = ""
        var action = ""
        // Freeze the continuous glass animation for deterministic UI assertions and captures.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PreviewTheme {
                Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0,0,0,0),
                    topBar = { TopAppBar(title = { Text("Meu Perfil", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                        windowInsets = WindowInsets(0,0,0,0), colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                        navigationIcon = { IconButton(onClick = {}) { Icon(Icons.Default.ArrowBack, "Voltar") } },
                        actions = { IconButton(onClick = {}) { Icon(Icons.Default.Refresh, "Atualizar") }; IconButton(onClick = {}) { Icon(Icons.Default.Settings, "Configurações") } }) }) { padding ->
                    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                        item { PersonalProfileOverviewContent("Usuário", "Conta vinculada", true, DEFAULT_AVATAR, true, true,
                            "29/12/2026", "00:00", {}, null, { routine = it }, { action = it }) }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(128)
        compose.onNodeWithText("MINHA ROTINA").assertExists()
        compose.onNodeWithText("Minhas folgas").assertExists()
        compose.onNodeWithText("Pesquisas").assertExists()
        compose.onNodeWithText("Meu ponto e banco de horas").assertExists()
        compose.onNodeWithText("Relatórios pessoais").assertExists()
        compose.onNodeWithText("Sincronização de dados").assertExists()
        capture("perfil-conta")
        compose.onNodeWithText("Pesquisas").performClick()
        compose.runOnIdle { assertEquals("research", routine) }
        compose.onNodeWithText("Relatórios pessoais").performClick()
        compose.runOnIdle { assertEquals("reports", routine) }
        compose.onNodeWithText("Sincronização de dados").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("sync_options", action) }
    }

    @Test fun visitorOverviewRetainsLocalActionsAndHidesRestrictedRoutine() {
        var login = false
        // Freeze the continuous glass animation for deterministic UI assertions and captures.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PreviewTheme {
                LocalPersonalProfileScreen("Visitante", "Perfil local", false, DEFAULT_AVATAR, true,
                    {}, { login = true }, {}, {})
            }
        }
        compose.mainClock.advanceTimeBy(128)
        compose.onNodeWithText("Sua conta NRD").assertExists()
        compose.onNodeWithText("MINHA ROTINA").assertDoesNotExist()
        compose.onNodeWithText("Sincronização de dados").assertDoesNotExist()
        compose.onNodeWithText("Produtos favoritos").assertExists()
        capture("perfil-visitante")
        compose.onNodeWithText("Entrar").performClick()
        compose.runOnIdle { assertEquals(true, login) }
    }
}
