package com.example.entrypoints

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Simulates Android framework versions; does not impersonate manufacturer ROMs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 36], application = Application::class)
class NrdPlatformCompatibilityTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun launcherBarsRetainDistinctControlsAtBothApiExtremes() {
        val inflater = LayoutInflater.from(context)
        val price = inflater.inflate(R.layout.nrd_price_widget, null)
        assertNotNull(price.findViewById<View>(R.id.nrd_widget_price_search))
        assertNotNull(price.findViewById<View>(R.id.nrd_widget_price_scan))
        val code = inflater.inflate(R.layout.nrd_product_search_widget, null)
        assertNotNull(code.findViewById<View>(R.id.nrd_widget_price_search))
        assertNotNull(code.findViewById<View>(R.id.nrd_widget_price_scan))
        assertNotNull(code.findViewById<View>(R.id.nrd_widget_bar_clear))
    }

    @Test fun legacyLauncherUsesManualPickerAndPrivateActivitiesRemainPrivate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            assertFalse(NrdQuickAccess.pinWidget(context, NrdPriceWidget::class.java))
        }
        val price = priceWidgetIntent(context, NrdPriceWidget.SEARCH)
        val code = NrdWidgetSearch.inputIntent(context, AppWidgetManager.INVALID_APPWIDGET_ID + 1)
        for (intent in listOf(price, code)) {
            val info = context.packageManager.getActivityInfo(requireNotNull(intent.component), 0)
            assertFalse(info.exported)
        }
        assertTrue(price.component != code.component)
    }
}
