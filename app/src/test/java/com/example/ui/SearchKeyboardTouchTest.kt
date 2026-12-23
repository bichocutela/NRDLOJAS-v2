package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SearchKeyboardTouchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun touchingFieldKeepsKeyboardAndOutsideProductTapStillRuns() {
        val state = SearchKeyboardState()
        var hides = 0
        var opens = 0
        state.bind { hides++ }
        compose.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxWidth().dismissSearchKeyboardOnOutsideTap(state)) {
                    Box(Modifier.fillMaxWidth().height(55.dp).searchKeyboardField(state).testTag("field"))
                    Button(onClick = { opens++ }, modifier = Modifier.testTag("product")) {
                        Text("Ver produto")
                    }
                    Box(Modifier.fillMaxWidth().height(70.dp).testTag("blank"))
                }
            }
        }
        compose.runOnIdle { state.focusChanged(true) }
        compose.onNodeWithTag("field").performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, hides) }
        compose.onNodeWithTag("product").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, opens)
            assertEquals(1, hides)
            assertFalse(state.hasInputFocus)
            state.focusChanged(true)
        }
        compose.onNodeWithTag("blank").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(2, hides)
            assertEquals(1, opens)
        }
    }
}
