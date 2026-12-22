package com.example.entrypoints

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.LayoutInflater
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class NrdPriceWidgetTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun searchAndCameraUseAnIsolatedPrivateActivityNotTheCodeWidget() {
        val actions = listOf(NrdPriceWidget.SEARCH, NrdPriceWidget.SCAN)
        val intents = actions.map { priceWidgetIntent(context, it) }
        assertEquals(actions, intents.map { it.action })
        assertFalse(intents.first().filterEquals(intents.last()))
        for (intent in intents) {
            val info = context.packageManager.getActivityInfo(requireNotNull(intent.component), 0)
            assertEquals(NrdPriceWidgetActivity::class.java.name, info.name)
            assertFalse(info.exported)
            assertTrue(info.taskAffinity.isNullOrEmpty())
            assertTrue(intent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS != 0)
        }
    }

    @Test
    fun widgetLogoUsesBoundedDrawableRatherThanFullSizeArtwork() {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, R.drawable.nrd_widget_logo_multicolor, bounds)
        assertEquals(300, bounds.outWidth)
        assertEquals(169, bounds.outHeight)
    }

    @Test
    fun widgetProvidesSeparateLogoSearchAndCameraControls() {
        val view = LayoutInflater.from(context).inflate(R.layout.nrd_price_widget, null)
        for (id in listOf(R.id.nrd_widget_price_logo, R.id.nrd_widget_price_search, R.id.nrd_widget_price_scan)) {
            assertNotNull(view.findViewById<android.view.View>(id))
        }
    }
}
