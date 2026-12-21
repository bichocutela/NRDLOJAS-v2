package com.example.entrypoints

import android.app.AlertDialog
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.util.AtomicFile
import android.view.View
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import com.example.MainActivity
import com.example.R
import com.example.data.ManualDaysOffRepository
import com.example.data.WorkSchedule
import com.example.util.ProfileNotificationRouting
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale

class NrdDaysOffWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { NrdDaysOffWidgets.render(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        NrdDaysOffWidgets.render(context, manager, id, options)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { NrdDaysOffWidgets.removeConsent(context, it) }
    }

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
        (oldIds + newIds).forEach { NrdDaysOffWidgets.removeConsent(context, it) }
        onUpdate(context, AppWidgetManager.getInstance(context), newIds)
    }
}

internal object NrdDaysOffWidgets {
    private const val ACTION_CONSENT = "com.example.quickaccess.SHOW_DAYS_OFF_WIDGET"
    private val locale = Locale.forLanguageTag("pt-BR")
    // SharedPreferences holds listeners weakly; retain this while the process is active.
    private var localListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun component(context: Context) = ComponentName(context, NrdDaysOffWidget::class.java)
    fun activeAccount(): String? = runCatching {
        FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }?.uid
    }.getOrNull()

    fun monitor(context: Context) {
        if (localListener != null) return
        val app = context.applicationContext
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == activeAccount()) refresh(app)
        }
        ManualDaysOffRepository(app).addLocalChangeListener(listener)
        localListener = listener
        FirebaseAuth.getInstance().addAuthStateListener { refresh(app) }
    }

    private fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        manager.getAppWidgetIds(component(context)).forEach { id ->
            runCatching { render(context, manager, id) }.onFailure {
                // A launcher that disappears mid-refresh must not interrupt a profile save.
                runCatching { manager.updateAppWidget(id, RemoteViews(context.packageName, R.layout.nrd_days_widget)) }
            }
        }
    }

    private fun consentFile(context: Context, id: Int) =
        AtomicFile(File(context.noBackupFilesDir, "nrd_days_widget_owner_$id"))

    fun removeConsent(context: Context, id: Int) {
        if (id > AppWidgetManager.INVALID_APPWIDGET_ID) consentFile(context, id).delete()
    }

    fun validWidget(context: Context, manager: AppWidgetManager, id: Int): Boolean =
        id > AppWidgetManager.INVALID_APPWIDGET_ID && manager.getAppWidgetInfo(id)?.provider == component(context)

    fun grantConsent(context: Context, id: Int, owner: String): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (owner != activeAccount() || !validWidget(context, manager, id)) return false
        val file = consentFile(context, id)
        return runCatching {
            val stream = file.startWrite()
            try {
                stream.write(owner.encodeToByteArray())
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
            render(context, manager, id)
            true
        }.getOrDefault(false)
    }

    fun render(context: Context, manager: AppWidgetManager, id: Int, options: Bundle = manager.getAppWidgetOptions(id)) {
        if (!validWidget(context, manager, id)) return
        val active = activeAccount()
        val owner = runCatching { consentFile(context, id).readFully().decodeToString() }.getOrNull()
        if (owner != null && owner != active) removeConsent(context, id)
        val schedules = if (!active.isNullOrBlank() && owner == active) {
            ManualDaysOffRepository(context).schedulesForActiveAccount(active)
        } else emptyList()
        val allowed = mayShowDaysOff(owner, activeAccount())
        if (!allowed && owner != null) removeConsent(context, id)
        val orientation = context.resources.configuration.orientation
        // Android gives the narrow portrait width and shorter landscape height in these options.
        val heightKey = if (orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        val maxRows = widgetDaysOffRowLimit(options.getInt(heightKey))
        val days = if (allowed) upcomingManualDaysOff(schedules, Calendar.getInstance(), maxRows) else emptyList()
        val views = RemoteViews(context.packageName, R.layout.nrd_days_widget)
        views.removeAllViews(R.id.nrd_days_widget_rows)
        views.setViewVisibility(R.id.nrd_days_widget_message, if (days.isEmpty()) View.VISIBLE else View.GONE)
        val message = when {
            activeAccount() == null -> R.string.nrd_days_widget_sign_in
            !allowed -> R.string.nrd_days_widget_configure
            else -> R.string.nrd_days_widget_no_dates
        }
        views.setTextViewText(R.id.nrd_days_widget_message, context.getString(message))
        val weekday = SimpleDateFormat("EEEE", locale)
        val monthAndYear = SimpleDateFormat("MMMM 'de' yyyy", locale)
        val dayNumber = SimpleDateFormat("dd", locale)
        for ((index, date) in days.withIndex()) {
            val row = RemoteViews(context.packageName, R.layout.nrd_days_widget_row)
            row.setInt(
                R.id.nrd_days_widget_row,
                "setBackgroundResource",
                if (index % 2 == 0) R.drawable.nrd_days_widget_row_blue else R.drawable.nrd_days_widget_row_green
            )
            row.setTextViewText(R.id.nrd_days_widget_day, dayNumber.format(date))
            row.setTextViewText(R.id.nrd_days_widget_weekday, weekday.format(date).replaceFirstChar { it.titlecase(locale) })
            row.setTextViewText(R.id.nrd_days_widget_month, monthAndYear.format(date))
            views.addView(R.id.nrd_days_widget_rows, row)
        }
        val intent = if (!allowed && activeAccount() != null) {
            Intent(context, NrdDaysOffWidgetConsentActivity::class.java)
                .setAction(ACTION_CONSENT)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        } else {
            Intent(context, MainActivity::class.java).setAction("com.example.quickaccess.OPEN_MANUAL_DAYS_OFF")
                .putExtra(MainActivity.EXTRA_OPEN_PROFILE_SECTION, ProfileNotificationRouting.SECTION_DAYS_OFF)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        views.setOnClickPendingIntent(
            R.id.nrd_days_widget_root,
            PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        )
        if (allowed && !mayShowDaysOff(owner, activeAccount())) {
            removeConsent(context, id)
            // Prefer a neutral card to publishing a batch built during an account change.
            manager.updateAppWidget(id, RemoteViews(context.packageName, R.layout.nrd_days_widget))
        } else {
            manager.updateAppWidget(id, views)
        }
    }
}

internal fun mayShowDaysOff(owner: String?, current: String?): Boolean =
    !owner.isNullOrBlank() && owner == current

internal fun widgetDaysOffRowLimit(heightDp: Int): Int =
    if (heightDp <= 0) 2 else ((heightDp - 46) / 42).coerceIn(1, 4)

internal fun upcomingManualDaysOff(schedules: List<WorkSchedule>, today: Calendar, maxRows: Int): List<Date> {
    val midnight = today.clone() as Calendar
    midnight.set(Calendar.HOUR_OF_DAY, 0)
    midnight.set(Calendar.MINUTE, 0)
    midnight.set(Calendar.SECOND, 0)
    midnight.set(Calendar.MILLISECOND, 0)
    return schedules.asSequence()
        .filter { it.year in 2000..2100 && it.month in 1..12 }
        // The manual repository always models exactly one current-user record ("1").
        .flatMap { schedule ->
            schedule.employees.singleOrNull()?.takeIf { it.registration == "1" }
                ?.daysOff.orEmpty().asSequence().mapNotNull { day ->
                    runCatching {
                        GregorianCalendar(today.timeZone).apply {
                            clear()
                            isLenient = false
                            set(schedule.year, schedule.month - 1, day)
                        }.time
                    }.getOrNull()
                }
        }
        .filter { !it.before(midnight.time) }
        .distinct().sorted().take(maxRows.coerceIn(0, 4)).toList()
}

class NrdDaysOffWidgetConsentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val owner = NrdDaysOffWidgets.activeAccount()
        if (owner == null || !NrdDaysOffWidgets.validWidget(this, AppWidgetManager.getInstance(this), id)) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.nrd_days_widget_title)
            .setMessage(R.string.nrd_days_widget_disclosure)
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setPositiveButton(R.string.nrd_days_widget_allow) { _, _ ->
                NrdDaysOffWidgets.grantConsent(this, id, owner)
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
