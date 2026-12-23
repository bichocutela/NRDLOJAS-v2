package com.example.ui

import org.junit.Assert.*
import org.junit.Test

class SearchKeyboardStateTest {
    @Test fun firstDismissClearsFocusWithoutDismissingAndSecondCanClose() {
        val state = SearchKeyboardState()
        var hides = 0
        state.bind { hides++ }
        state.focusChanged(true)
        assertFalse(state.permitDismissal())
        assertEquals(1, hides)
        assertTrue(state.permitDismissal())
    }

    @Test fun visibleImeRemainsProtectedUntilSystemReportsHidden() {
        val state = SearchKeyboardState()
        var hides = 0
        state.bind { hides++ }
        state.focusChanged(true)
        state.reportIme(true)
        assertFalse(state.permitDismissal())
        assertTrue(state.imeVisible)
        state.reportIme(false)
        assertFalse(state.hasInputFocus)
        assertTrue(state.permitDismissal())
        assertEquals(2, hides)
    }

    @Test fun nativeImeHidingDoesNotLeaveStaleFocus() {
        val state = SearchKeyboardState()
        state.focusChanged(true)
        state.reportIme(true)
        state.reportIme(false)
        assertTrue(state.permitDismissal())
        state.focusChanged(true)
        assertFalse(state.permitDismissal())
    }
}
