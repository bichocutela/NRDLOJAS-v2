package com.example.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal const val NORDESTAO_PROFILE_PREFIX = "nrd_nordestao_"
internal data class PortalProfileBinding(val owner: String, val profile: String)
internal fun portalOwnerKey(uid: String): String = MessageDigest.getInstance("SHA-256")
    .digest(uid.toByteArray(Charsets.UTF_8)).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
internal fun isNordestaoProfile(name: String) = name.matches(Regex("nrd_nordestao_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))

/** Session profile names are random and are never restored from Android backup. */
internal fun choosePortalBinding(owner: String?, current: PortalProfileBinding?, fresh: () -> String): PortalProfileBinding? {
    if (owner == null) return null
    return current?.takeIf { it.owner == owner && isNordestaoProfile(it.profile) }
        ?: PortalProfileBinding(owner, fresh())
}

internal object NordestaoPortalSession {
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "nrd_nordestao_portal_owner"))
    private fun newProfile() = NORDESTAO_PROFILE_PREFIX + UUID.randomUUID().toString()

    private fun read(file: AtomicFile): PortalProfileBinding? = runCatching {
        val parts = file.readFully().decodeToString().split('\n')
        if (parts.size != 2 || !isNordestaoProfile(parts[1])) null else PortalProfileBinding(parts[0], parts[1])
    }.getOrNull()

    /** A different UID never gets the previous portal profile, even if deleting old WebView data fails. */
    @Synchronized
    fun profile(context: Context, uid: String?): String {
        val owner = uid?.let(::portalOwnerKey) ?: return newProfile()
        val storage = file(context)
        val previous = read(storage)
        val next = requireNotNull(choosePortalBinding(owner, previous, ::newProfile))
        if (next != previous) {
            val stream = storage.startWrite()
            try {
                stream.write("${next.owner}\n${next.profile}".toByteArray(Charsets.UTF_8))
                storage.finishWrite(stream)
            } catch (e: Exception) {
                storage.failWrite(stream)
                throw e
            }
        }
        return next.profile
    }

    @Synchronized
    fun onAuthChanged(context: Context, currentUid: String?) {
        runCatching {
            val storage = file(context)
            val binding = read(storage) ?: return@runCatching
            if (currentUid == null || binding.owner != portalOwnerKey(currentUid)) storage.delete()
        }
    }
}
