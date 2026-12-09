package com.example.familyprotect.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persisted user toggles for each protection feature, all enabled by default. */
object ProtectionPrefs {
    private const val PREFS_NAME = "protection_prefs"
    internal const val KEY_CALL_FILTER = "callFilter"
    internal const val KEY_WEB_BLOCK = "webBlock"
    internal const val KEY_BANK_GUARD = "bankGuard"
    internal const val KEY_APK_CHECK = "apkCheck"

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val _callFilter = MutableStateFlow(true)
    val callFilter: StateFlow<Boolean> = _callFilter.asStateFlow()

    private val _webBlock = MutableStateFlow(true)
    val webBlock: StateFlow<Boolean> = _webBlock.asStateFlow()

    private val _bankGuard = MutableStateFlow(true)
    val bankGuard: StateFlow<Boolean> = _bankGuard.asStateFlow()

    private val _apkCheck = MutableStateFlow(true)
    val apkCheck: StateFlow<Boolean> = _apkCheck.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        init(ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
    }

    fun init(prefs: SharedPreferences) {
        synchronized(lock) {
            this.prefs = prefs
            _callFilter.value = prefs.getBoolean(KEY_CALL_FILTER, true)
            _webBlock.value = prefs.getBoolean(KEY_WEB_BLOCK, true)
            _bankGuard.value = prefs.getBoolean(KEY_BANK_GUARD, true)
            _apkCheck.value = prefs.getBoolean(KEY_APK_CHECK, true)
        }
    }

    internal fun reset() {
        synchronized(lock) {
            prefs = null
            _callFilter.value = true
            _webBlock.value = true
            _bankGuard.value = true
            _apkCheck.value = true
        }
    }

    fun setCallFilter(enabled: Boolean) = update(KEY_CALL_FILTER, _callFilter, enabled)

    fun setWebBlock(enabled: Boolean) = update(KEY_WEB_BLOCK, _webBlock, enabled)

    fun setBankGuard(enabled: Boolean) = update(KEY_BANK_GUARD, _bankGuard, enabled)

    fun setApkCheck(enabled: Boolean) = update(KEY_APK_CHECK, _apkCheck, enabled)

    private fun update(key: String, flow: MutableStateFlow<Boolean>, enabled: Boolean) {
        synchronized(lock) {
            flow.value = enabled
            prefs?.edit()?.putBoolean(key, enabled)?.apply()
        }
    }
}
