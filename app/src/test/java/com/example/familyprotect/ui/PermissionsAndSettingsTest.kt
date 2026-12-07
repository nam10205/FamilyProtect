package com.example.familyprotect.ui

import com.example.familyprotect.ui.screens.parseValidComboMinSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionsAndSettingsTest {
    @Test
    fun permOrderPlacesLocalNetworkRightAfterNotifications() {
        assertEquals(
            listOf(
                Perm.CALL_SCREENING,
                Perm.PHONE,
                Perm.CALL_PHONE,
                Perm.CONTACTS,
                Perm.NOTIFICATIONS,
                Perm.LOCAL_NETWORK,
                Perm.OVERLAY,
                Perm.NOTIF_LISTENER,
                Perm.VPN,
                Perm.USAGE,
                Perm.BATTERY,
            ),
            Perm.entries,
        )
        Perm.entries.forEach { perm ->
            assertTrue("${perm.name} vi must not be blank", perm.vi.isNotBlank())
            assertTrue("${perm.name} en must not be blank", perm.en.isNotBlank())
        }
    }

    @Test
    fun comboMinSecondsAcceptsOnly30To600() {
        assertNull(parseValidComboMinSeconds(""))
        assertNull(parseValidComboMinSeconds("abc"))
        assertNull(parseValidComboMinSeconds("-30"))
        assertNull(parseValidComboMinSeconds("29"))
        assertEquals(30, parseValidComboMinSeconds("30"))
        assertEquals(300, parseValidComboMinSeconds("300"))
        assertEquals(600, parseValidComboMinSeconds("600"))
        assertNull(parseValidComboMinSeconds("601"))
        assertNull(parseValidComboMinSeconds("999999999999"))
    }

    @Test
    fun tapVersionUnlocksDemoControlsAfterFiveTaps() {
        val state = AppState(FakeSharedPreferences())
        repeat(4) {
            assertFalse(state.tapVersion())
            assertFalse(state.demoControlsUnlocked)
        }
        assertTrue(state.tapVersion())
        assertTrue(state.demoControlsUnlocked)
        assertFalse(state.tapVersion())
        assertTrue(state.demoControlsUnlocked)
    }

    private class FakeSharedPreferences : android.content.SharedPreferences {
        private val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map
        override fun getString(key: String?, defValue: String?) = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long) = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float) = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean) = map[key] as? Boolean ?: defValue
        override fun contains(key: String?) = map.containsKey(key)
        override fun edit(): android.content.SharedPreferences.Editor = object : android.content.SharedPreferences.Editor {
            override fun putString(key: String?, value: String?) = apply { if (key != null) map[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = this
            override fun putInt(key: String?, value: Int) = apply { if (key != null) map[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) map[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) map[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) map[key] = value }
            override fun remove(key: String?) = apply { map.remove(key) }
            override fun clear() = apply { map.clear() }
            override fun commit() = true
            override fun apply() {}
        }
        override fun registerOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
