package com.example.entrypoints

import android.app.Application
import android.appwidget.AppWidgetManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NrdWidgetSearchTest {
    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @After
    fun clearTestState() = NrdWidgetSearch.delete(context, intArrayOf(10, 20))

    @Test
    fun widgetInstancesKeepSeparateResultsAndClearOnlyTheirOwnState() {
        val milk = WidgetSearchState("leite", WidgetSearchStatus.MATCH, WidgetProduct("Leite integral", "100"))
        val rice = WidgetSearchState("arroz", WidgetSearchStatus.MATCH, WidgetProduct("Arroz", "200"))
        NrdWidgetSearch.writeState(context, 10, milk)
        NrdWidgetSearch.writeState(context, 20, rice)
        assertEquals(milk, NrdWidgetSearch.read(context, 10))
        assertEquals(rice, NrdWidgetSearch.read(context, 20))
        NrdWidgetSearch.writeState(context, 10, WidgetSearchState())
        assertEquals(WidgetSearchState(), NrdWidgetSearch.read(context, 10))
        assertEquals(rice, NrdWidgetSearch.read(context, 20))
        NrdWidgetSearch.delete(context, intArrayOf(20))
        assertEquals(WidgetSearchState(), NrdWidgetSearch.read(context, 20))
    }

    @Test
    fun widgetInputTargetsThePrivateFloatingActivityWithItsOwnId() {
        val intent = NrdWidgetSearch.inputIntent(context, 20)
        assertEquals(NrdWidgetSearchActivity::class.java.name, intent.component?.className)
        assertFalse(intent.component?.className == com.example.MainActivity::class.java.name)
        assertEquals(20, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        val localScanner = NrdWidgetSearch.inputIntent(context, 20, NrdWidgetSearch.SCAN)
        assertEquals(NrdWidgetSearchActivity::class.java.name, localScanner.component?.className)
        assertEquals(20, localScanner.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        assertNotEquals(intent.action, localScanner.action)
        assertNull(NrdWidgetSearch.widgetComponent(context, AppWidgetManager.getInstance(context), -1))
    }
}
