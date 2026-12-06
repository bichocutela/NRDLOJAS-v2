package com.example.entrypoints

import android.app.PendingIntent
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

enum class NrdQuickAction(val key: String, val label: Int, val glyph: Int) {
    SEARCH("SEARCH", R.string.nrd_quick_search, R.drawable.nrd_quick_search),
    SCAN("SCAN", R.string.nrd_quick_scan, R.drawable.nrd_quick_scan),
    FLYERS("FLYERS", R.string.nrd_quick_flyers, R.drawable.nrd_quick_flyers);

    val intentAction: String get() = "com.example.quickaccess.$key"
    val shortcutId: String get() = "nrd_quick_${key.lowercase(java.util.Locale.ROOT)}"

    fun intent(context: Context) = Intent(context, MainActivity::class.java)
        .setAction(intentAction)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(context, ordinal, intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        fun fromIntent(intent: Intent?): NrdQuickAction? =
            entries.firstOrNull { it.intentAction == intent?.action }
    }
}

class NrdQuickWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.nrd_quick_widget)
        views.setOnClickPendingIntent(R.id.nrd_quick_search_button, NrdQuickAction.SEARCH.pendingIntent(context))
        views.setOnClickPendingIntent(R.id.nrd_quick_scan_button, NrdQuickAction.SCAN.pendingIntent(context))
        views.setOnClickPendingIntent(R.id.nrd_quick_flyers_button, NrdQuickAction.FLYERS.pendingIntent(context))
        manager.updateAppWidget(widgetIds, views)
    }
}

class NrdScanTile : TileService() {
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { openScanner() } else openScanner()
    }

    @Suppress("DEPRECATION")
    private fun openScanner() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(NrdQuickAction.SCAN.pendingIntent(this))
        } else {
            startActivityAndCollapse(NrdQuickAction.SCAN.intent(this))
        }
    }
}

internal object NrdQuickAccess {
    fun pinWidget(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val manager = AppWidgetManager.getInstance(context)
        return runCatching {
            manager.isRequestPinAppWidgetSupported &&
                manager.requestPinAppWidget(ComponentName(context, NrdQuickWidget::class.java), null, null)
        }.getOrDefault(false)
    }

    fun pinShortcut(context: Context, action: NrdQuickAction): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        return runCatching {
            manager.isRequestPinShortcutSupported && manager.requestPinShortcut(
                ShortcutInfo.Builder(context, action.shortcutId)
                    .setShortLabel(context.getString(action.label))
                    .setIcon(Icon.createWithResource(context, action.glyph))
                    .setIntent(action.intent(context))
                    .build(),
                null
            )
        }.getOrDefault(false)
    }

    fun requestTile(context: Context, result: (Int?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            result(null)
            return
        }
        val manager = context.getSystemService(StatusBarManager::class.java)
        if (manager == null) {
            result(null)
            return
        }
        runCatching {
            manager.requestAddTileService(
                ComponentName(context, NrdScanTile::class.java),
                context.getString(R.string.nrd_quick_tile),
                Icon.createWithResource(context, R.drawable.nrd_quick_tile),
                context.mainExecutor
            ) { result(it) }
        }.onFailure { result(null) }
    }
}
