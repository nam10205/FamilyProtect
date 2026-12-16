package com.example.familyprotect.ui

import android.content.SharedPreferences
import com.example.familyprotect.core.CallController
import com.example.familyprotect.core.Services
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppStateTest {
    private lateinit var originalCall: CallController
    private var lastReason: String? = null
    private var lastPhone: String? = null

    @Before
    fun setUp() {
        originalCall = Services.call
        lastReason = null
        lastPhone = null
        Services.call = object : CallController {
            override fun rejectRinging() = false
            override fun endActive() = false
            override fun callFamily(reason: String, phone: String?) {
                lastReason = reason
                lastPhone = phone
            }
        }
    }

    @After
    fun tearDown() {
        Services.call = originalCall
    }

    @Test
    fun callFromHomeOmitsAlertPhoneEvenWhenArgsHasPhone() {
        val state = AppState(FakePrefs())
        state.args = mapOf("phone" to "02834567890")

        state.call(CallSource.Home)

        assertEquals("Bố/mẹ bấm gọi con", lastReason)
        assertNull(lastPhone)
        assertEquals(Screen.Calling, state.screen)
    }

    @Test
    fun callFromAlertPassesAlertPhone() {
        val state = AppState(FakePrefs())
        state.args = mapOf("phone" to "02834567890")

        state.call(CallSource.Call)

        assertEquals("Từ chối cuộc gọi lạ", lastReason)
        assertEquals("02834567890", lastPhone)
    }

    @Test
    fun goingHomeClearsArgs() {
        val state = AppState(FakePrefs())
        state.args = mapOf("phone" to "02834567890", "domain" to "evil.com")
        state.go(Screen.DontPay)

        state.go(Screen.Home)

        assertTrue(state.args.isEmpty())
    }

    @Test
    fun backToHomeClearsArgs() {
        val state = AppState(FakePrefs())
        state.args = mapOf("domain" to "evil.com")
        state.go(Screen.Link)

        state.back()

        assertEquals(Screen.Home, state.screen)
        assertTrue(state.args.isEmpty())
    }

    @Test
    fun alreadyConsentedStartsAtHomeAndOnlyAgreeGoesToPermissions() {
        val freshState = AppState(FakePrefs())
        assertEquals(Screen.Consent, freshState.screen)

        freshState.agree()
        assertEquals(Screen.Permissions, freshState.screen)

        val existingPrefs = FakePrefs().apply {
            edit().putBoolean("consented", true).apply()
        }
        val returningState = AppState(existingPrefs)
        assertEquals(Screen.Home, returningState.screen)
    }

    @Test
    fun backFromPairReturnsToSettingsWhenOpenedFromSettings() {
        val state = AppState(FakePrefs().apply { edit().putBoolean("consented", true).apply() })
        state.go(Screen.Settings)
        state.go(Screen.Pair)

        state.back()

        assertEquals(Screen.Settings, state.screen)
    }

    @Test
    fun demoFakeFriendOpensFakeFriendScreenWithDemoArgs() {
        val state = AppState(FakePrefs())

        state.demo("fake_friend")

        assertTrue(state.demoMode)
        assertEquals(Screen.FakeFriend, state.screen)
        assertEquals("Minh Nguyễn", state.args["name"])
        assertEquals("Minh", state.args["contact"])
    }

    @Test
    fun demoQrCommandsOpenQrScanAndQrResultScreens() {
        val state = AppState(FakePrefs())

        state.demo("qr_scan")
        assertTrue(state.demoMode)
        assertEquals(Screen.QrScan, state.screen)

        state.demo("qr_zalo")
        assertTrue(state.demoMode)
        assertEquals(Screen.QrResult, state.screen)
        assertTrue(state.args["raw"]?.contains("zalo.me") == true)
    }

    private class FakePrefs : SharedPreferences {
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
