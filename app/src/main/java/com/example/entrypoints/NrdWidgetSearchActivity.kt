package com.example.entrypoints

import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.text.InputFilter
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.data.AppDatabase
import com.example.data.ProductRepository
import com.example.data.storeProductLookupCode
import com.example.ui.AcpBarcodeScanner
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A small floating editor. App-widget RemoteViews cannot host an editable text field. */
class NrdWidgetSearchActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var lookupJob: Job? = null
    private lateinit var queryField: EditText
    private lateinit var status: TextView
    private lateinit var matches: LinearLayout
    private var lastMatch: WidgetProduct? = null
    private var settledQuery: String = ""
    private var scannerOpen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (NrdWidgetSearch.widgetComponent(this, AppWidgetManager.getInstance(this), widgetId) == null) {
            finish()
            return
        }
        setContentView(R.layout.nrd_widget_search_dialog)
        scannerOpen = savedInstanceState?.getBoolean("scannerOpen") ?: (intent.action == NrdWidgetSearch.SCAN)
        if (scannerOpen) window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        )
        queryField = findViewById(R.id.nrd_widget_search_query)
        status = findViewById(R.id.nrd_widget_search_status)
        matches = findViewById(R.id.nrd_widget_search_matches)
        findViewById<Button>(R.id.nrd_widget_search_close).setOnClickListener {
            val query = queryField.text.toString().trim()
            if (queryField.isEnabled && query.isNotBlank() && query != settledQuery)
                lookup(query, immediate = true, closeWhenDone = true)
            else finish()
        }
        if (NrdWidgetSearch.isBlocked(this)) {
            queryField.isEnabled = false
            findViewById<ImageButton>(R.id.nrd_widget_search_clear).isEnabled = false
            findViewById<ImageButton>(R.id.nrd_widget_search_camera).isEnabled = false
            status.setText(R.string.nrd_widget_search_update)
            NrdWidgetSearch.render(this, AppWidgetManager.getInstance(this), widgetId, quick =
                AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className == NrdQuickWidget::class.java.name)
            return
        }
        val previous = NrdWidgetSearch.read(this, widgetId)
        settledQuery = previous.query
        queryField.filters = arrayOf(InputFilter.LengthFilter(NrdWidgetSearch.QUERY_LIMIT))
        queryField.setText(previous.query)
        queryField.setSelection(queryField.length())
        queryField.doAfterTextChanged { value -> lookup(value?.toString().orEmpty()) }
        queryField.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) false
            else {
                val query = queryField.text.toString()
                val existing = lastMatch
                if (existing != null) choose(query.trim(), existing)
                else lookup(query, immediate = true)
                true
            }
        }
        findViewById<ImageButton>(R.id.nrd_widget_search_clear).setOnClickListener {
            if (queryField.length() == 0) lookup("") else queryField.text.clear()
            queryField.requestFocus()
            WindowCompat.getInsetsController(window, queryField).show(WindowInsetsCompat.Type.ime())
        }
        findViewById<ComposeView>(R.id.nrd_widget_local_scanner).setContent {
            if (scannerOpen) MyApplicationTheme {
                AcpBarcodeScanner(onDismiss = { scannerOpen = false }, onResult = { code ->
                    scannerOpen = false
                    queryField.setText(code)
                    queryField.setSelection(queryField.length())
                })
            }
        }
        findViewById<ImageButton>(R.id.nrd_widget_search_camera).setOnClickListener {
            WindowCompat.getInsetsController(window, queryField).hide(WindowInsetsCompat.Type.ime())
            scannerOpen = true
        }
        if (!scannerOpen) {
            queryField.requestFocus()
            queryField.post {
                if (!isFinishing && !scannerOpen) WindowCompat.getInsetsController(window, queryField).show(WindowInsetsCompat.Type.ime())
            }
            if (previous.query.isNotBlank()) lookup(previous.query, publishChanges = false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("scannerOpen", scannerOpen)
        super.onSaveInstanceState(outState)
    }

    private fun lookup(
        rawQuery: String,
        immediate: Boolean = false,
        publishChanges: Boolean = true,
        closeWhenDone: Boolean = false
    ) {
        lookupJob?.cancel()
        lastMatch = null
        matches.removeAllViews()
        val query = rawQuery.trim().take(NrdWidgetSearch.QUERY_LIMIT)
        if (query.isBlank()) {
            settledQuery = ""
            status.setText(R.string.nrd_widget_search_empty)
            NrdWidgetSearch.publish(this, widgetId, WidgetSearchState())
            return
        }
        status.setText(R.string.nrd_widget_search_wait)
        lookupJob = lifecycleScope.launch {
            if (!immediate) delay(240L)
            if (NrdWidgetSearch.isBlocked(this@NrdWidgetSearchActivity)) {
                status.setText(R.string.nrd_widget_search_update)
                if (closeWhenDone) finish()
                return@launch
            }
            val products = try {
                localProducts(query)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            val state = if (products == null) WidgetSearchState(query, WidgetSearchStatus.UNAVAILABLE)
                else products.firstOrNull()?.let { WidgetSearchState(query, WidgetSearchStatus.MATCH, it) }
                    ?: WidgetSearchState(query, WidgetSearchStatus.NO_MATCH)
            if (publishChanges) {
                NrdWidgetSearch.publish(this@NrdWidgetSearchActivity, widgetId, state)
                settledQuery = query
            }
            if (closeWhenDone) {
                finish()
                return@launch
            }
            lastMatch = state.product
            when (state.status) {
                WidgetSearchStatus.UNAVAILABLE -> status.setText(R.string.nrd_widget_search_unavailable)
                WidgetSearchStatus.NO_MATCH -> status.setText(R.string.nrd_widget_search_not_found)
                WidgetSearchStatus.MATCH -> {
                    if (immediate) {
                        choose(query, state.product!!)
                        return@launch
                    }
                    status.setText(R.string.nrd_widget_search_choose)
                    products.orEmpty().forEach { product ->
                        matches.addView(Button(this@NrdWidgetSearchActivity).apply {
                            isAllCaps = false
                            text = "${product.name}\n${getString(R.string.nrd_widget_search_code, product.code)}"
                            setOnClickListener { choose(query, product) }
                        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                    }
                }
                else -> Unit
            }
        }
    }

    private fun choose(query: String, product: WidgetProduct) {
        NrdWidgetSearch.publish(this, widgetId, WidgetSearchState(query, WidgetSearchStatus.MATCH, product))
        finish()
    }

    private suspend fun localProducts(query: String): List<WidgetProduct>? = withContext(Dispatchers.IO) {
        if (!getDatabasePath("products.db").isFile) return@withContext null
        val database = AppDatabase.open(this@NrdWidgetSearchActivity)
        try {
            val repository = ProductRepository(database.productDao())
            val ranked = repository.searchProductsSync(storeProductLookupCode(query))
            if (ranked.isEmpty() && repository.getAllProductsSync().isEmpty()) return@withContext null
            ranked.asSequence()
                .filter { it.name.isNotBlank() && it.code.isNotBlank() }
                .take(5)
                .map { WidgetProduct(it.name, it.code) }
                .toList()
        } finally {
            database.close()
        }
    }
}
