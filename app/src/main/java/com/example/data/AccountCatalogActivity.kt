package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

/** Product catalogue stays shared. Personal favorites/history are projected by UID, never written into another account's Room rows. */
internal class AccountCatalogActivity(private val context: Context) {
    data class Snapshot(val owner: String, val favorites: Set<String>, val history: Map<String, Long>)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val versions = mutableMapOf<String, Long>()
    private val markers = context.getSharedPreferences("personal_activity_import", Context.MODE_PRIVATE)
    private fun validCode(field: String): Boolean = field.matches(Regex("[a-f0-9]{2,128}")) && field.length % 2 == 0
    private fun encode(code: String) = code.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 255) }
    private fun decode(field: String) = runCatching { field.chunked(2).map { it.toInt(16).toByte() }.toByteArray().toString(Charsets.UTF_8) }.getOrDefault("")
    private fun favorites(uid: String) = PersonalProfileSync(context, uid, "favorites") { field, value -> validCode(field) && value in setOf("true", "false") }
    private fun history(uid: String) = PersonalProfileSync(context, uid, "history") { field, value ->
        (field == "clear" || validCode(field)) && value.toLongOrNull()?.let { it >= 0 } == true
    }
    fun snapshot(): Snapshot? {
        val owner = personalProfileAccountUid() ?: return null
        val favorites = favorites(owner).fields().filterValues { it.value == "true" }.keys.map(::decode).toSet()
        val fields = history(owner).fields()
        val clear = fields["clear"]?.value?.toLongOrNull() ?: 0L
        val recent = fields.mapNotNull { (field, value) ->
            val time = value.value.toLongOrNull() ?: return@mapNotNull null
            if (field == "clear" || time <= clear) null else decode(field) to time
        }.toMap()
        return Snapshot(owner, favorites, recent)
    }
    val snapshots = callbackFlow<Snapshot?> {
        val preferences = context.getSharedPreferences("personal_profile_sync_v1", Context.MODE_PRIVATE)
        val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
        val authListener = FirebaseAuth.AuthStateListener { trySend(snapshot()) }
        val localListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(snapshot()) }
        preferences.registerOnSharedPreferenceChangeListener(localListener)
        auth?.addAuthStateListener(authListener)
        trySend(snapshot())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(localListener); auth?.removeAuthStateListener(authListener) }
    }.distinctUntilChanged().shareIn(scope, SharingStarted.WhileSubscribed(0, 0), replay = 1)
    fun project(products: List<Product>, candidate: Snapshot?): List<Product> {
        val current = personalProfileAccountUid() ?: return products
        val own = candidate?.takeIf { it.owner == current }
        return products.map { product ->
            product.copy(isFavorite = own?.favorites?.contains(product.code) == true, lastSearchedAt = own?.history?.get(product.code) ?: 0L)
        }
    }
    fun toggle(uid: String, code: String) {
        if (personalProfileAccountUid() != uid) return
        val key = encode(code)
        if (!validCode(key)) return
        val section = favorites(uid)
        section.write(key, (section.value(key) != "true").toString())
        enqueue(uid, "favorites")
    }
    fun record(uid: String, code: String) {
        if (personalProfileAccountUid() != uid) return
        val key = encode(code)
        if (!validCode(key)) return
        history(uid).write(key, System.currentTimeMillis().toString())
        enqueue(uid, "history")
    }
    fun clear(uid: String) {
        if (personalProfileAccountUid() != uid) return
        history(uid).write("clear", System.currentTimeMillis().toString())
        enqueue(uid, "history")
    }
    fun canImport(uid: String): Boolean = !markers.getBoolean(uid, false)
    fun importLocal(uid: String, products: List<Product>) {
        if (personalProfileAccountUid() != uid) return
        favorites(uid).seedAll(products.filter { it.isFavorite }.associate { encode(it.code) to "true" })
        history(uid).seedAll(products.filter { it.lastSearchedAt > 0 }.associate { encode(it.code) to it.lastSearchedAt.toString() })
        markers.edit().putBoolean(uid, true).apply()
        enqueue(uid, "favorites"); enqueue(uid, "history")
    }
    suspend fun sync(uid: String) {
        if (personalProfileAccountUid() != uid) return
        favorites(uid).sync()
        history(uid).sync()
    }
    private fun enqueue(uid: String, section: String) {
        val key = "$uid:$section"
        val generation = synchronized(versions) { ((versions[key] ?: 0L) + 1L).also { versions[key] = it } }
        scope.launch {
            delay(750)
            if (synchronized(versions) { versions[key] != generation } || personalProfileAccountUid() != uid) return@launch
            if (section == "favorites") favorites(uid).sync() else history(uid).sync()
        }
    }
}
