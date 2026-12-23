package com.example.entrypoints

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.AtomicFile
import android.view.View
import android.widget.RemoteViews
import com.example.BuildConfig
import com.example.R
import com.example.data.UpdatePolicyRepository
import com.example.data.Product
import com.example.data.ProductStandards
import com.example.data.displayName
import com.example.data.rankProductsByRelevance
import com.example.data.storeProductLookupCode
import org.json.JSONObject
import java.io.File

internal data class WidgetProduct(val name: String, val code: String)
internal enum class WidgetSearchStatus { IDLE, LOADING, MATCH, NO_MATCH, UNAVAILABLE }
internal data class WidgetSearchState(
    val query: String = "",
    val status: WidgetSearchStatus = WidgetSearchStatus.IDLE,
    val product: WidgetProduct? = null
)

/** Null means the catalog is unavailable, while an empty list means no match. */
internal fun widgetCatalogMatches(catalog: List<Product>, rawQuery: String): List<WidgetProduct>? {
    if (catalog.isEmpty()) return null
    val query = storeProductLookupCode(rawQuery)
    val ranked = if (query.isBlank()) catalog else rankProductsByRelevance(catalog, query)
    return ranked.asSequence()
        .filter { it.name.isNotBlank() && it.code.isNotBlank() }
        .take(5)
        .map { WidgetProduct(it.displayName, it.code) }
        .toList()
}

internal object NrdWidgetSearch {
    const val QUERY_LIMIT = 80
    private const val SEARCH = "com.example.quickaccess.WIDGET_SEARCH"
    internal const val SCAN = "com.example.quickaccess.WIDGET_LOCAL_SCAN"
    internal const val CLEAR = "com.example.quickaccess.WIDGET_LOCAL_CLEAR"

    private fun stateFile(context: Context, id: Int): AtomicFile =
        AtomicFile(File(context.noBackupFilesDir, "nrd_widget_search_$id.json"))

    fun isBlocked(context: Context): Boolean =
        UpdatePolicyRepository.cached(context).requiresUpdate(BuildConfig.VERSION_NAME)

    fun widgetComponent(context: Context, manager: AppWidgetManager, id: Int): ComponentName? {
        if (id <= AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val provider = manager.getAppWidgetInfo(id)?.provider
        return provider?.takeIf {
            it == ComponentName(context, NrdQuickWidget::class.java) ||
                it == ComponentName(context, NrdProductSearchWidget::class.java)
        }
    }

    fun inputIntent(context: Context, id: Int, action: String = SEARCH): Intent =
        Intent(context, NrdWidgetSearchActivity::class.java)
            .setAction(action)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

    fun read(context: Context, id: Int): WidgetSearchState = runCatching {
        val value = JSONObject(stateFile(context, id).readFully().decodeToString())
        val product = value.optString("name").takeIf { it.isNotBlank() }?.let { name ->
            WidgetProduct(name, value.optString("code"))
        }
        WidgetSearchState(
            value.optString("query").take(QUERY_LIMIT),
            WidgetSearchStatus.valueOf(value.optString("status")).let {
                if (it == WidgetSearchStatus.LOADING) WidgetSearchStatus.IDLE else it
            },
            product
        )
    }.getOrDefault(WidgetSearchState())

    fun publish(context: Context, id: Int, state: WidgetSearchState) {
        val manager = AppWidgetManager.getInstance(context)
        val provider = widgetComponent(context, manager, id) ?: return
        writeState(context, id, state)
        render(context, manager, id, provider.className == NrdQuickWidget::class.java.name, state)
    }

    internal fun writeState(context: Context, id: Int, state: WidgetSearchState) {
        if (id <= AppWidgetManager.INVALID_APPWIDGET_ID) return
        val file = stateFile(context, id)
        if (state.query.isBlank()) file.delete()
        else runCatching {
            val stream = file.startWrite()
            try {
                val value = JSONObject()
                    .put("query", state.query.take(QUERY_LIMIT))
                    .put("status", state.status.name)
                    .put("name", state.product?.name.orEmpty().take(250))
                    .put("code", state.product?.code.orEmpty().take(90))
                stream.write(value.toString().encodeToByteArray())
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
        }
    }

    fun delete(context: Context, ids: IntArray) {
        ids.filter { it > AppWidgetManager.INVALID_APPWIDGET_ID }.forEach { stateFile(context, it).delete() }
    }

    fun render(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        quick: Boolean,
        state: WidgetSearchState = read(context, id)
    ) {
        if (!quick) {
            renderLocalBar(context, manager, id, state)
            return
        }
        val views = RemoteViews(context.packageName, R.layout.nrd_quick_widget)
        val clickable = PendingIntent.getActivity(context, id, inputIntent(context, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val blocked = isBlocked(context)
        val shown = if (blocked) WidgetSearchState() else state
        views.setOnClickPendingIntent(R.id.nrd_quick_search_button, clickable)
        views.setTextViewText(R.id.nrd_quick_search_button, shown.query.ifBlank { context.getString(R.string.nrd_widget_search_hint) })
        val match = shown.product.takeIf { shown.status == WidgetSearchStatus.MATCH }
        val resultTitle = when {
            blocked -> context.getString(R.string.nrd_widget_search_update)
            match != null -> ProductStandards.formatProductName(match.name)
            shown.status == WidgetSearchStatus.LOADING -> context.getString(R.string.nrd_widget_search_wait)
            shown.status == WidgetSearchStatus.NO_MATCH -> context.getString(R.string.nrd_widget_search_not_found)
            shown.status == WidgetSearchStatus.UNAVAILABLE -> context.getString(R.string.nrd_widget_search_unavailable)
            else -> context.getString(R.string.nrd_widget_search_empty)
        }
        views.setTextViewText(R.id.nrd_widget_result_title, resultTitle)
        views.setTextViewText(R.id.nrd_widget_result_code, match?.let { context.getString(R.string.nrd_widget_search_code, it.code) }.orEmpty())
        views.setViewVisibility(R.id.nrd_widget_result_code, if (match == null) View.GONE else View.VISIBLE)
        views.setOnClickPendingIntent(R.id.nrd_quick_scan_button, NrdQuickAction.SCAN.pendingIntent(context))
        views.setOnClickPendingIntent(R.id.nrd_quick_flyers_button, NrdQuickAction.FLYERS.pendingIntent(context))
        manager.updateAppWidget(id, views)
    }

    private fun renderLocalBar(context: Context, manager: AppWidgetManager, id: Int, state: WidgetSearchState) {
        val views = RemoteViews(context.packageName, R.layout.nrd_product_search_widget)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val input = PendingIntent.getActivity(context, id, inputIntent(context, id), flags)
        val scan = PendingIntent.getActivity(context, id, inputIntent(context, id, SCAN), flags)
        val clear = PendingIntent.getBroadcast(
            context, id,
            Intent(context, NrdProductSearchWidget::class.java).setAction(CLEAR)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), flags
        )
        val shown = if (isBlocked(context)) WidgetSearchState() else state
        val label = when {
            shown.status == WidgetSearchStatus.MATCH && shown.product != null ->
                "${shown.product.code} · ${ProductStandards.formatProductName(shown.product.name)}"
            shown.query.isNotBlank() -> shown.query
            else -> context.getString(R.string.nrd_widget_product_title)
        }
        views.setTextViewText(R.id.nrd_widget_price_search, label)
        views.setContentDescription(R.id.nrd_widget_price_logo, context.getString(R.string.nrd_widget_product_title))
        views.setViewVisibility(R.id.nrd_widget_bar_clear, if (shown.query.isNotBlank()) View.VISIBLE else View.GONE)
        views.setOnClickPendingIntent(R.id.nrd_widget_price_logo, input)
        views.setOnClickPendingIntent(R.id.nrd_widget_price_search, input)
        views.setOnClickPendingIntent(R.id.nrd_widget_price_scan, scan)
        views.setOnClickPendingIntent(R.id.nrd_widget_bar_clear, clear)
        manager.updateAppWidget(id, views)
    }
}

class NrdProductSearchWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == NrdWidgetSearch.CLEAR) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            val manager = AppWidgetManager.getInstance(context)
            if (NrdWidgetSearch.widgetComponent(context, manager, id) == ComponentName(context, NrdProductSearchWidget::class.java)) {
                NrdWidgetSearch.publish(context, id, WidgetSearchState())
            }
        } else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { NrdWidgetSearch.render(context, manager, it, quick = false) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) = NrdWidgetSearch.delete(context, appWidgetIds)

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) =
        NrdWidgetSearch.delete(context, oldIds + newIds)
}
