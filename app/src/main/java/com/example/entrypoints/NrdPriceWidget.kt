package com.example.entrypoints

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.R

/** The launcher receives controls only, never price results or a search history. */
class NrdPriceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.nrd_price_widget)
            val search = open(context, id, SEARCH)
            views.setOnClickPendingIntent(R.id.nrd_widget_price_logo, search)
            views.setOnClickPendingIntent(R.id.nrd_widget_price_search, search)
            views.setOnClickPendingIntent(R.id.nrd_widget_price_scan, open(context, id, SCAN))
            manager.updateAppWidget(id, views)
        }
    }

    private fun open(context: Context, widgetId: Int, action: String): PendingIntent =
        PendingIntent.getActivity(
            context, widgetId, priceWidgetIntent(context, action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    internal companion object {
        const val ENTRY = "com.example.quickaccess.PRICING_WIDGET"
        const val SEARCH = "com.example.quickaccess.PRICING_WIDGET_SEARCH"
        const val SCAN = "com.example.quickaccess.PRICING_WIDGET_SCAN"
    }
}

internal fun priceWidgetIntent(context: Context, action: String) =
    Intent(context, NrdPriceWidgetActivity::class.java)
        .setAction(action)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
