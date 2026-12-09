package com.example.familyprotect.call

import android.content.Context

object CallModule {
    val burstRule = BurstRule()

    fun install(ctx: Context) {}

    internal fun onScreeningServiceCalled(ctx: Context) {
        CallMonitor.start(ctx)
    }
}
