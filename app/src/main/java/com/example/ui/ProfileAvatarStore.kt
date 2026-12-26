package com.example.ui

import android.content.Context

/** A local cosmetic preference, never a replacement for the employee's official photo. */
internal class ProfileAvatarStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "nrd_profile_avatars_v1", Context.MODE_PRIVATE
    )

    fun get(ownerUid: String?): Int {
        val key = key(ownerUid) ?: return DEFAULT_AVATAR
        return runCatching { preferences.getInt(key, DEFAULT_AVATAR) }
            .getOrDefault(DEFAULT_AVATAR)
            .takeIf { it in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT } ?: DEFAULT_AVATAR
    }

    fun save(ownerUid: String?, avatarId: Int): Boolean {
        val key = key(ownerUid) ?: return false
        if (avatarId !in DEFAULT_AVATAR..PROFILE_AVATAR_COUNT) return false
        preferences.edit().apply {
            if (avatarId == DEFAULT_AVATAR) remove(key) else putInt(key, avatarId)
        }.apply()
        return true
    }

    private fun key(ownerUid: String?): String? =
        ownerUid?.takeIf { it.isNotBlank() }?.let { "avatar_uid_$it" }
}

internal const val DEFAULT_AVATAR = 0
internal const val PROFILE_AVATAR_COUNT = 9
