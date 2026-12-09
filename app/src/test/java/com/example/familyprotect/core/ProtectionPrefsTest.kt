package com.example.familyprotect.core

import android.content.SharedPreferences
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionPrefsTest {
    @After
    fun tearDown() {
        ProtectionPrefs.reset()
    }

    @Test
    fun defaultsAreAllTrue() {
        ProtectionPrefs.init(FakeSharedPreferences())
        assertTrue(ProtectionPrefs.callFilter.value)
        assertTrue(ProtectionPrefs.webBlock.value)
        assertTrue(ProtectionPrefs.bankGuard.value)
        assertTrue(ProtectionPrefs.apkCheck.value)
    }

    @Test
    fun togglesPersistAcrossInit() {
        val prefs = FakeSharedPreferences()
        ProtectionPrefs.init(prefs)

        ProtectionPrefs.setCallFilter(false)
        ProtectionPrefs.setWebBlock(false)
        ProtectionPrefs.setBankGuard(false)
        ProtectionPrefs.setApkCheck(false)

        assertFalse(ProtectionPrefs.callFilter.value)
        assertFalse(ProtectionPrefs.webBlock.value)
        assertFalse(ProtectionPrefs.bankGuard.value)
        assertFalse(ProtectionPrefs.apkCheck.value)

        // Reset in-memory state, then re-init from same SharedPreferences
        ProtectionPrefs.reset()
        ProtectionPrefs.init(prefs)

        assertFalse(ProtectionPrefs.callFilter.value)
        assertFalse(ProtectionPrefs.webBlock.value)
        assertFalse(ProtectionPrefs.bankGuard.value)
        assertFalse(ProtectionPrefs.apkCheck.value)

        ProtectionPrefs.setWebBlock(true)
        ProtectionPrefs.init(prefs)
        assertTrue(ProtectionPrefs.webBlock.value)
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map
        override fun getString(key: String?, defValue: String?) = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long) = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float) = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean) = map[key] as? Boolean ?: defValue
        override fun contains(key: String?) = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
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
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
