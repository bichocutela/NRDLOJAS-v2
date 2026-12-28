package com.example.ui

import android.content.Context
import com.example.data.PersonalProfileSync

/** A local cosmetic preference, never a replacement for the employee's official photo. */
internal class ProfileAvatarStore(context: Context) {
    private val appContext = context.applicationContext
    private fun syncStore(uid: String) = PersonalProfileSync(appContext, uid, "avatar") { field, value ->
        field == "avatar" && value.toIntOrNull()?.let { it in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT } == true
    }
    private val preferences = context.applicationContext.getSharedPreferences(
        "nrd_profile_avatars_v1", Context.MODE_PRIVATE
    )

    fun get(ownerUid: String?): Int {
        val key = key(ownerUid) ?: return DEFAULT_AVATAR
        syncStore(ownerUid!!).value("avatar")?.toIntOrNull()?.let { return it }
        return runCatching { preferences.getInt(key, DEFAULT_AVATAR) }
            .getOrDefault(DEFAULT_AVATAR)
            .takeIf { it in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT } ?: DEFAULT_AVATAR
    }

    fun save(ownerUid: String?, avatarId: Int): Boolean {
        val key = key(ownerUid) ?: return false
        if (avatarId !in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT) return false
        syncStore(ownerUid!!).write("avatar", avatarId.toString())
        preferences.edit().apply {
            if (avatarId == DEFAULT_AVATAR) remove(key) else putInt(key, avatarId)
        }.apply()
        return true
    }

    fun getGuest(): Int = runCatching { preferences.getInt("avatar_guest", DEFAULT_AVATAR) }
        .getOrDefault(DEFAULT_AVATAR).takeIf { it in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT } ?: DEFAULT_AVATAR

    fun saveGuest(avatarId: Int): Boolean {
        if (avatarId !in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT) return false
        preferences.edit().putInt("avatar_guest", avatarId).apply()
        return true
    }

    suspend fun syncAccount(ownerUid: String): Boolean {
        val cloud = syncStore(ownerUid)
        val oldKey = key(ownerUid) ?: return false
        if (preferences.contains(oldKey)) cloud.seed("avatar", get(ownerUid).toString())
        return cloud.sync()
    }

    private fun key(ownerUid: String?): String? =
        ownerUid?.takeIf { it.isNotBlank() }?.let { "avatar_uid_$it" }
}

internal const val DEFAULT_AVATAR = 0
internal const val PROFILE_AVATAR_COUNT = 9
