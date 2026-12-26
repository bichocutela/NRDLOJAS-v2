package com.example.ui

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProfileAvatarStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun owner() = UUID.randomUUID().toString()

    @Test fun selectionPersistsAndIsIsolatedPerOwner() {
        val a = owner()
        val b = owner()
        val store = ProfileAvatarStore(context)
        assertEquals(DEFAULT_AVATAR, store.get(a))
        assertTrue(store.save(a, 4))
        assertTrue(store.save(b, 9))
        val reopened = ProfileAvatarStore(context)
        assertEquals(4, reopened.get(a))
        assertEquals(9, reopened.get(b))
        assertEquals(DEFAULT_AVATAR, reopened.get(owner()))
    }

    @Test fun allNineChoicesAndDefaultAreSupported() {
        val uid = owner()
        val store = ProfileAvatarStore(context)
        for (id in 1..PROFILE_AVATAR_COUNT) {
            assertTrue(store.save(uid, id))
            assertEquals(id, store.get(uid))
        }
        assertTrue(store.save(uid, DEFAULT_AVATAR))
        assertEquals(DEFAULT_AVATAR, ProfileAvatarStore(context).get(uid))
    }

    @Test fun guestsAndOutOfRangeValuesCannotOverwriteChoices() {
        val uid = owner()
        val store = ProfileAvatarStore(context)
        assertTrue(store.save(uid, 5))
        assertFalse(store.save(null, 1))
        assertFalse(store.save("", 1))
        assertFalse(store.save(uid, -1))
        assertFalse(store.save(uid, PROFILE_AVATAR_COUNT + 1))
        assertEquals(DEFAULT_AVATAR, store.get(null))
        assertEquals(DEFAULT_AVATAR, store.get(""))
        assertEquals(5, store.get(uid))
    }

    @Test fun corruptOrRetiredSelectionFallsBackToDefault() {
        val uid = owner()
        val prefs = context.getSharedPreferences("nrd_profile_avatars_v1", Context.MODE_PRIVATE)
        val store = ProfileAvatarStore(context)
        prefs.edit().putInt("avatar_uid_$uid", 999).commit()
        assertEquals(DEFAULT_AVATAR, store.get(uid))
        prefs.edit().putString("avatar_uid_$uid", "broken").commit()
        assertEquals(DEFAULT_AVATAR, store.get(uid))
    }
}
