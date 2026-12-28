package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Deliberately allowlists portable choices, not installation IDs, notification logs, sessions or local file paths. */
internal object AccountPreferenceBridge {
    private enum class Kind { TEXT, BOOLEAN, FLOAT, INT }
    private data class Field(val key: Preferences.Key<*>, val kind: Kind) {
        fun parse(value: String): Any? = if (value == RESET) null else when (kind) {
            Kind.TEXT -> value
            Kind.BOOLEAN -> value.toBooleanStrictOrNull()
            Kind.FLOAT -> value.toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..2f }
            Kind.INT -> value.toIntOrNull()?.takeIf { it in 0..100 }
        }
        fun valid(value: String) = value == RESET || (value.length <= 80 && parse(value) != null &&
            (key != UserPreferences.FAVORITE_STORE_CODE || value.length <= 12))
        @Suppress("UNCHECKED_CAST")
        fun assign(prefs: MutablePreferences, value: String?) {
            val typed = key as Preferences.Key<Any>
            val parsed = value?.takeIf(::valid)?.let(::parse)
            if (parsed == null) prefs.remove(typed) else prefs[typed] = parsed
        }
        @Suppress("UNCHECKED_CAST")
        fun read(prefs: Preferences): String = prefs[key as Preferences.Key<Any>]?.toString() ?: RESET
    }
    private const val RESET = "__NRD_RESET__"
    private val fields by lazy {
        with(UserPreferences.Companion) {
            listOf(
                Field(APP_THEME, Kind.TEXT), Field(APPEARANCE_MODE, Kind.TEXT), Field(FAVORITE_STORE_CODE, Kind.TEXT),
                Field(GLASS_ACCENT_COLOR, Kind.TEXT), Field(GLASS_TYPE, Kind.TEXT), Field(EXPRESSIVE_STYLE, Kind.TEXT),
                Field(EXPRESSIVE_GLASS_ACCENT_COLOR, Kind.TEXT), Field(EXPRESSIVE_GLASS_FINISH, Kind.TEXT), Field(EXPRESSIVE_GLASS_WATER, Kind.TEXT),
                Field(GLASS_TRANSPARENCY, Kind.FLOAT), Field(EXPRESSIVE_GLASS_TRANSPARENCY, Kind.FLOAT),
                Field(EXPRESSIVE_GLASS_FLUIDITY, Kind.FLOAT), Field(EXPRESSIVE_GLASS_TONE, Kind.FLOAT),
                Field(EXPRESSIVE_GLASS_LAYER_OPACITY, Kind.FLOAT), Field(EXPRESSIVE_WATER_OPACITY, Kind.FLOAT),
                Field(EXPRESSIVE_REFLECTION_OPACITY, Kind.FLOAT), Field(FONT_SCALE, Kind.FLOAT),
                Field(BARCODE_NUMBER_SCALE, Kind.FLOAT), Field(BARCODE_TITLE_SCALE, Kind.FLOAT),
                Field(VIBRATE_ON_CLICK, Kind.BOOLEAN), Field(VIBRATE_ON_FOUND, Kind.BOOLEAN),
                Field(LARGE_TEXT, Kind.BOOLEAN), Field(BOLD_OUTLINE, Kind.BOOLEAN), Field(UPPERCASE_BOLD, Kind.BOOLEAN),
                Field(NOTIFICATIONS_ENABLED, Kind.BOOLEAN), Field(NOTIFICATIONS_PRODUCT_ADDED_ENABLED, Kind.BOOLEAN),
                Field(NOTIFICATIONS_CODE_CHANGED_ENABLED, Kind.BOOLEAN), Field(PROMOTION_NEW_OFFERS_NOTIFICATIONS_ENABLED, Kind.BOOLEAN),
                Field(MASTER_INSTALLATION_NOTIFICATIONS_ENABLED, Kind.BOOLEAN), Field(MASTER_MAIL_DOCUMENT_NOTIFICATIONS_ENABLED, Kind.BOOLEAN),
                Field(MOST_USED_LIMIT, Kind.INT), Field(CAROUSEL_INTERVAL_SECONDS, Kind.INT)
            )
        }
    }
    private fun store(context: Context, owner: String) = PersonalProfileSync(context, owner, "preferences") { key, value ->
        fields.firstOrNull { it.key.name == key }?.valid(value) == true
    }
    internal data class Snapshot(val owner: String, val values: Map<String, String>)
    @Volatile private var snapshots: SharedFlow<Snapshot?>? = null
    fun observe(context: Context): SharedFlow<Snapshot?> = snapshots ?: synchronized(this) {
        snapshots ?: snapshotFlow(context.applicationContext).shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), replay = 1).also { snapshots = it }
    }
    private fun snapshotFlow(context: Context) = callbackFlow<Snapshot?> {
        val prefs = context.applicationContext.getSharedPreferences("personal_profile_sync_v1", Context.MODE_PRIVATE)
        fun emitCurrent() {
            val owner = personalProfileAccountUid()
            trySend(owner?.let { Snapshot(it, store(context, it).fields().mapValues { row -> row.value.value }) })
        }
        val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
        val authListener = FirebaseAuth.AuthStateListener { emitCurrent() }
        val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> emitCurrent() }
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        auth?.addAuthStateListener(authListener)
        emitCurrent()
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener); auth?.removeAuthStateListener(authListener) }
    }.distinctUntilChanged()

    fun overlay(local: Preferences, snapshot: Snapshot?): Preferences {
        val current = personalProfileAccountUid()
        if (current == null) return local
        val own = snapshot?.takeIf { it.owner == current }?.values.orEmpty()
        return local.toMutablePreferences().apply { fields.forEach { it.assign(this, own[it.key.name]) } }
    }

    fun update(context: Context, owner: String, block: (MutablePreferences) -> Unit) {
        if (personalProfileAccountUid() != owner) return
        val store = store(context, owner)
        synchronized(editLock) {
            val current = store.fields().mapValues { it.value.value }
            val changed = mutablePreferencesOf()
            fields.forEach { it.assign(changed, current[it.key.name]) }
            val before = fields.associate { it.key.name to it.read(changed) }
            block(changed)
            fields.forEach { field ->
                val next = field.read(changed)
                if (next != before[field.key.name] && field.valid(next)) store.write(field.key.name, next)
            }
        }
        enqueue(context.applicationContext, owner)
    }

    fun clearFavorite(context: Context, owner: String) {
        if (personalProfileAccountUid() != owner) return
        store(context, owner).write("favorite_store_code", RESET)
        enqueue(context.applicationContext, owner)
    }

    suspend fun importLocalChoices(context: Context, owner: String): Boolean {
        if (personalProfileAccountUid() != owner) return false
        val local = context.dataStore.data.first()
        if (personalProfileAccountUid() != owner) return false
        val target = store(context, owner)
        target.seedAll(fields.mapNotNull { field ->
            val value = field.read(local)
            if (value != RESET && field.valid(value)) field.key.name to value else null
        }.toMap())
        return sync(context, owner)
    }

    // Legacy cloud fields are already bound to the same UID. They are a seed, never an override.
    suspend fun sync(context: Context, owner: String): Boolean {
        if (personalProfileAccountUid() != owner) return false
        val store = store(context, owner)
        val missingLegacy = listOf("app_theme", "favorite_store_code", "notifications_enabled").any { store.value(it) == null }
        if (missingLegacy) {
            try {
                val legacy = FirebaseFirestore.getInstance().collection("user_preferences").document(owner).get().await()
                if (personalProfileAccountUid() != owner) return false
                legacy.getString("appTheme")?.let { store.seed("app_theme", it) }
                legacy.getString("favoriteStoreCode")?.let { store.seed("favorite_store_code", if (it.isEmpty()) RESET else it) }
                legacy.getBoolean("notificationsEnabled")?.let { store.seed("notifications_enabled", it.toString()) }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { /* offline: preserve local edits */ }
        }
        return store.sync()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val editLock = Any()
    private val versions = mutableMapOf<String, Long>()
    private fun enqueue(context: Context, owner: String) {
        val generation = synchronized(versions) { ((versions[owner] ?: 0L) + 1).also { versions[owner] = it } }
        scope.launch {
            delay(750)
            if (synchronized(versions) { versions[owner] != generation }) return@launch
            sync(context, owner)
        }
    }
}
