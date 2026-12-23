package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** One owner per search sheet/window. It never changes a query, list or dialog. */
internal class SearchKeyboardState {
    var imeVisible by mutableStateOf(false)
        private set
    var fieldFocused by mutableStateOf(false)
        private set
    var sheetReady by mutableStateOf(false)
        private set
    fun markSheetReady() { sheetReady = true }
    var fieldBounds: Rect? = null
    private var hideKeyboard: (() -> Unit)? = null
    private var wasImeVisible = false

    val hasInputFocus: Boolean get() = imeVisible || fieldFocused
    fun bind(hide: () -> Unit) { hideKeyboard = hide }
    fun unbind() { hideKeyboard = null; fieldBounds = null }
    fun focusChanged(focused: Boolean) { fieldFocused = focused }
    fun reportIme(visible: Boolean) {
        if (wasImeVisible && !visible) {
            // After the system hides the IME, a second Back must close the sheet normally.
            fieldFocused = false
            hideKeyboard?.invoke()
        }
        wasImeVisible = visible
        imeVisible = visible
    }
    fun hide() {
        fieldFocused = false
        hideKeyboard?.invoke()
    }
    /** If the sheet receives a Back/dismiss transition before the IME has
     * handled it, keep the sheet in place and dismiss the keyboard first. */
    fun permitDismissal(): Boolean {
        if (!hasInputFocus) return true
        hide()
        return false
    }
}

internal val LocalSearchKeyboardState = compositionLocalOf<SearchKeyboardState?> { null }

/** Call inside the sheet's actual window, not on the underlying activity. */
@Composable
internal fun BindSearchKeyboard(state: SearchKeyboardState) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val visible = imeBottom > 0 ||
        ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    SideEffect {
        state.bind { focus.clearFocus(force = true); keyboard?.hide() }
        state.reportIme(visible)
    }
    DisposableEffect(state) { onDispose { state.unbind() } }
    BackHandler(enabled = state.imeVisible) { state.hide() }
}

internal fun Modifier.searchKeyboardField(state: SearchKeyboardState): Modifier =
    onGloballyPositioned { state.fieldBounds = it.boundsInRoot() }
        .onFocusChanged { state.focusChanged(it.hasFocus) }

/**
 * Observes a completed tap outside the text field, without consuming a pointer
 * event. Hiding on DOWN would resize the sheet before the card receives its tap.
 * Scrolling, drags, long presses and taps on the input do not dismiss the IME.
 */
@Composable
internal fun Modifier.dismissSearchKeyboardOnOutsideTap(state: SearchKeyboardState): Modifier {
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { coordinates[0] = it }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val layout = coordinates[0]
                val bounds = state.fieldBounds
                if (!state.hasInputFocus || layout == null || !layout.isAttached || bounds == null ||
                    bounds.contains(layout.localToRoot(down.position))) return@awaitEachGesture
                var tap = true
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.count { it.pressed } > 1 ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                        change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) tap = false
                    if (!change.pressed) {
                        // The child action runs on the Main pass; don't steal it.
                        awaitPointerEvent(PointerEventPass.Final)
                        if (tap) state.hide()
                        break
                    }
                }
            }
        }
}
