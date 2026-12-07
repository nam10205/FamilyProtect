package com.example.familyprotect.core

import android.util.Log

object Services {
    lateinit var call: CallController
    lateinit var blocklist: Blocklist

    init {
        call = LogCallController
        blocklist = EmptyBlocklist
    }
}

private object LogCallController : CallController {
    private const val TAG = "LogCallController"

    override fun rejectRinging(): Boolean {
        logInfo("rejectRinging() called on stub CallController")
        return false
    }

    override fun endActive(): Boolean {
        logInfo("endActive() called on stub CallController")
        return false
    }

    override fun callFamily(reason: String, phone: String?) {
        logInfo("callFamily(reason=$reason, phone=$phone) called on stub CallController")
    }

    private fun logInfo(msg: String) {
        try {
            Log.i(TAG, msg)
        } catch (_: RuntimeException) {
            println("$TAG: $msg")
        }
    }
}

private object EmptyBlocklist : Blocklist {
    override val version: Int = 0

    override fun isBlocked(domain: String): Boolean = false

    override fun isPhoneBlocked(phone: String): Boolean = false

    override fun apply(delta: BlocklistDelta) = Unit

    override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
}
