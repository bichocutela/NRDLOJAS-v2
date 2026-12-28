package com.example.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

internal data class PersonalProfileField(val value: String, val editedAt: Long, val revision: String)

/** Per-field merge: distinct edits survive; zero/empty values are explicit deletions or resets. */
internal fun mergePersonalProfileFields(
    first: Map<String, PersonalProfileField>,
    second: Map<String, PersonalProfileField>
): Map<String, PersonalProfileField> = (first.keys + second.keys).associateWith { key ->
    val a = first[key]
    val b = second[key]
    when {
        a == null -> b!!
        b == null -> a
        a.editedAt != b.editedAt -> if (a.editedAt > b.editedAt) a else b
        else -> if (a.revision >= b.revision) a else b
    }
}

internal fun personalProfileAccountUid(): String? =
    runCatching { FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }?.uid }.getOrNull()

/**
 * A lightweight, owner-scoped local cache plus server transaction. Local edits work offline.
 * The section namespace is never shared with the visitor or another UID.
 * No background polling, credentials, official photo, or device permission data.
 */
internal class PersonalProfileSync(
    context: Context,
    val ownerUid: String,
    private val section: String,
    private val validate: (String, String) -> Boolean
) {
    init { require(ownerUid.isNotBlank() && section in setOf("avatar", "research", "preferences", "favorites", "history")) }
    private val prefs = context.applicationContext.getSharedPreferences("personal_profile_sync_v1", Context.MODE_PRIVATE)
    private val storageKey = "$ownerUid:$section"
    private fun decode(payload: String): Map<String, PersonalProfileField> {
        if (payload.length > MAX_PAYLOAD) return emptyMap()
        val json = JSONObject(payload)
        return json.keys().asSequence().mapNotNull { field ->
            val row = json.optJSONObject(field) ?: return@mapNotNull null
            val value = row.optString("value")
            val at = row.optLong("editedAt", -1)
            val revision = row.optString("revision")
            if (!validate(field, value) || at < 0 || revision.isBlank() || revision.length > 64) null
            else field to PersonalProfileField(value, at, revision)
        }.toMap()
    }
    private fun encode(fields: Map<String, PersonalProfileField>): String = JSONObject().apply {
        fields.toSortedMap().forEach { (key, row) ->
            put(key, JSONObject().put("value", row.value).put("editedAt", row.editedAt).put("revision", row.revision))
        }
    }.toString()
    private fun readLocked(): Map<String, PersonalProfileField> =
        runCatching { decode(prefs.getString(storageKey, "{}") ?: "{}") }.getOrDefault(emptyMap())
    fun fields(): Map<String, PersonalProfileField> = synchronized(localLock) { readLocked() }
    fun value(key: String): String? = fields()[key]?.value
    fun write(key: String, value: String) {
        require(validate(key, value))
        synchronized(localLock) {
            val records = readLocked().toMutableMap()
            val previous = records[key]
            if (previous?.value == value) return
            records[key] = PersonalProfileField(value, maxOf(System.currentTimeMillis(), (previous?.editedAt ?: 0L) + 1), UUID.randomUUID().toString())
            val payload = encode(records)
            require(payload.length <= MAX_PAYLOAD) { "O limite de registros deste perfil foi atingido." }
            prefs.edit().putString(storageKey, payload).apply()
        }
    }
    /** Legacy owner-tagged data may seed a missing server field, but never override a remote edit. */
    fun seed(key: String, value: String) {
        if (!validate(key, value)) return
        synchronized(localLock) {
            val records = readLocked().toMutableMap()
            if (key in records) return
            records[key] = PersonalProfileField(value, 0, "legacy")
            val payload = encode(records)
            if (payload.length <= MAX_PAYLOAD) prefs.edit().putString(storageKey, payload).apply()
        }
    }
    fun seedAll(values: Map<String, String>) {
        synchronized(localLock) {
            val records = readLocked().toMutableMap()
            values.forEach { (key, value) ->
                if (key !in records && validate(key, value)) records[key] = PersonalProfileField(value, 0, "legacy")
            }
            val payload = encode(records)
            if (payload.length <= MAX_PAYLOAD) prefs.edit().putString(storageKey, payload).apply()
        }
    }
    suspend fun sync(): Boolean = withContext(Dispatchers.IO) {
        syncLock.withLock {
            if (personalProfileAccountUid() != ownerUid) return@withLock false
            val snapshot = fields()
            val ref = FirebaseFirestore.getInstance().collection("personal_profile_sync")
                .document(ownerUid).collection("sections").document(section)
            try {
                val merged = ref.firestore.runTransaction { transaction ->
                    val remoteDoc = transaction.get(ref)
                    val remote = decode(remoteDoc.getString("payload") ?: "{}")
                    val result = mergePersonalProfileFields(remote, snapshot)
                    if (result != remote) {
                        val payload = encode(result)
                        check(payload.length <= MAX_PAYLOAD)
                        transaction.set(ref, mapOf("payload" to payload, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                    result
                }.await()
                if (personalProfileAccountUid() != ownerUid) return@withLock false
                synchronized(localLock) {
                    // A click during the request must survive its response.
                    val combined = mergePersonalProfileFields(merged, readLocked())
                    val payload = encode(combined)
                    if (payload.length > MAX_PAYLOAD) return@synchronized
                    prefs.edit().putString(storageKey, payload).apply()
                }
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                false // Local edits will be retried at the next login/profile refresh.
            }
        }
    }
    companion object {
        private const val MAX_PAYLOAD = 350000
        private val localLock = Any()
        private val syncLock = Mutex()
    }
}
