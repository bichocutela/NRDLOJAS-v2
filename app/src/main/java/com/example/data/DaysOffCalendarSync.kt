package com.example.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Device-only, one-way sync. The user explicitly chooses an Android calendar;
 * the calendar app's own sync adapter handles any account/cloud sync. */
internal class DaysOffCalendarSync(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private fun uid() = FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }?.uid
    fun owner(): String? = uid()?.let { calendarHash("nrd-days-off-calendar:$it") }
    fun permitted() = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    data class Choice internal constructor(val id: Long, val identity: String, val name: String, val accountLabel: String)
    data class Configuration(val calendarId: Long, val identity: String)
    data class Summary(val total: Int, val created: Int, val updated: Int, val removed: Int)
    fun configuration(owner: String): Configuration? {
        val id = prefs.getLong("$owner.id", -1)
        val identity = prefs.getString("$owner.identity", null)
        return if (id >= 0 && !identity.isNullOrBlank()) Configuration(id, identity) else null
    }

    suspend fun choices(expectedOwner: String): List<Choice> = withContext(Dispatchers.IO) {
        check(owner() == expectedOwner && permitted())
        writableCalendars().also { check(owner() == expectedOwner) }
    }
    private fun writableCalendars(): List<Choice> {
        val columns = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE, Calendars.NAME, Calendars.OWNER_ACCOUNT)
        val cursor = resolver.query(Calendars.CONTENT_URI, columns,
            "${Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${Calendars.VISIBLE} = 1",
            arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), Calendars.CALENDAR_DISPLAY_NAME + " ASC")
            ?: error("Nenhuma agenda disponível")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val id = it.getLong(0)
                    val account = it.getString(2).orEmpty()
                    val type = it.getString(3).orEmpty()
                    val identity = calendarHash(listOf(id.toString(), account, type, it.getString(4).orEmpty(), it.getString(5).orEmpty()).joinToString("\u001f"))
                    add(Choice(id, identity, it.getString(1).orEmpty().ifBlank { "Agenda" },
                        if (type == CalendarContract.ACCOUNT_TYPE_LOCAL || account.isBlank()) "Agenda local" else account))
                }
            }
        }
    }

    suspend fun enable(expectedOwner: String, choice: Choice): Summary = withContext(Dispatchers.IO) {
        lock.withLock {
            check(owner() == expectedOwner && permitted())
            check(writableCalendars().any { it.id == choice.id && it.identity == choice.identity })
            check(prefs.edit().putLong("$expectedOwner.id", choice.id)
                .putString("$expectedOwner.identity", choice.identity).commit())
            reconcile(expectedOwner)
        }
    }
    suspend fun disable(expectedOwner: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(owner() == expectedOwner)
            check(prefs.edit().remove("$expectedOwner.id").remove("$expectedOwner.identity").commit())
        }
        // Existing events stay in the chosen agenda; no deletion on disconnect.
        WorkManager.getInstance(context).cancelUniqueWork(workName(expectedOwner))
    }
    suspend fun sync(expectedOwner: String): Summary = withContext(Dispatchers.IO) {
        lock.withLock { reconcile(expectedOwner) }
    }

    private fun reconcile(expectedOwner: String): Summary {
        val activeUid = uid() ?: error("Conta necessária")
        check(owner() == expectedOwner && permitted())
        val config = configuration(expectedOwner) ?: error("Agenda não configurada")
        check(writableCalendars().any { it.id == config.calendarId && it.identity == config.identity }) {
            "Agenda indisponível"
        }
        val desired = desiredCalendarDays(ManualDaysOffRepository(context).schedulesForActiveAccount(activeUid))
        check(owner() == expectedOwner && configuration(expectedOwner) == config)
        if (desired.knownMonths.isEmpty()) return Summary(0, 0, 0, 0)
        val projection = arrayOf(Events._ID, Events.DESCRIPTION, Events.TITLE, Events.DTSTART, Events.DTEND, Events.ALL_DAY)
        val rows = resolver.query(Events.CONTENT_URI, projection,
            "${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0 AND ${Events.DESCRIPTION} LIKE ?",
            arrayOf(config.calendarId.toString(), calendarDescriptionPrefix(expectedOwner) + "%"), null)
            ?: error("Agenda indisponível")
        val existing = rows.use {
            buildList {
                while (it.moveToNext()) add(ManagedCalendarEvent(it.getLong(0), it.getString(1),
                    it.getString(2), it.getLong(3), it.getLong(4), it.getInt(5) == 1))
            }
        }
        val changes = planCalendarChanges(expectedOwner, desired, existing)
        for (chunk in changes.chunked(100)) {
            // Never write after switching/logging out of the NRD account or changing calendar.
            check(owner() == expectedOwner && permitted() && configuration(expectedOwner) == config)
            val operations = ArrayList<ContentProviderOperation>()
            for (change in chunk) {
                when (change) {
                    is CalendarChange.Insert -> operations.add(ContentProviderOperation.newInsert(Events.CONTENT_URI)
                        .withValues(values(config.calendarId, expectedOwner, change.date)).build())
                    is CalendarChange.Update -> operations.add(ContentProviderOperation.newUpdate(Events.CONTENT_URI)
                        .withSelection(selection, selectionArgs(config, change.event))
                        .withValues(values(config.calendarId, expectedOwner, change.date)).withExpectedCount(1).build())
                    is CalendarChange.Remove -> operations.add(ContentProviderOperation.newDelete(Events.CONTENT_URI)
                        .withSelection(selection, selectionArgs(config, change.event)).withExpectedCount(1).build())
                }
            }
            resolver.applyBatch(CalendarContract.AUTHORITY, operations)
        }
        return Summary(desired.dates.size, changes.count { it is CalendarChange.Insert },
            changes.count { it is CalendarChange.Update }, changes.count { it is CalendarChange.Remove })
    }

    private val selection = "${Events._ID} = ? AND ${Events.CALENDAR_ID} = ? AND ${Events.DESCRIPTION} = ? AND ${Events.DELETED} = 0"
    private fun selectionArgs(config: Configuration, event: ManagedCalendarEvent) =
        arrayOf(event.id.toString(), config.calendarId.toString(), requireNotNull(event.description))
    private fun values(id: Long, owner: String, date: CalendarDay) = ContentValues().apply {
        put(Events.CALENDAR_ID, id); put(Events.TITLE, DAYS_OFF_EVENT_TITLE)
        put(Events.DESCRIPTION, calendarDescription(owner, date))
        put(Events.DTSTART, date.start); put(Events.DTEND, date.end)
        put(Events.ALL_DAY, 1); put(Events.EVENT_TIMEZONE, "UTC"); put(Events.EVENT_END_TIMEZONE, "UTC")
        put(Events.AVAILABILITY, Events.AVAILABILITY_FREE); put(Events.ACCESS_LEVEL, Events.ACCESS_PRIVATE)
    }
    companion object {
        internal const val PREFS = "nrd_days_off_calendar"
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        private val lock = Mutex()
        private fun workName(owner: String) = "nrd_days_off_calendar_$owner"
        fun scheduleIfEnabled(context: Context) {
            // Existing manual save/merge callbacks call this; no calendar access without consent.
            val service = DaysOffCalendarSync(context.applicationContext)
            val owner = service.owner() ?: return
            if (service.configuration(owner) == null || !service.permitted()) return
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                workName(owner), ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<DaysOffCalendarWorker>()
                    .setInputData(workDataOf("owner" to owner)).build()
            )
        }
    }
}

class DaysOffCalendarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val key = inputData.getString("owner") ?: return Result.success()
        val service = DaysOffCalendarSync(applicationContext)
        if (service.owner() != key || !service.permitted() || service.configuration(key) == null) return Result.success()
        return try {
            service.sync(key)
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Calendar may have disappeared; no repeated writes or privacy surprise.
            Result.failure()
        }
    }
}
