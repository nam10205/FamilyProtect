package com.example.familyprotect.shield

import android.content.Context
import com.example.familyprotect.core.Services

object ShieldModule {
    fun install(ctx: Context) {
        val appCtx = ctx.applicationContext ?: ctx
        Services.blocklist = BlocklistImpl.load(appCtx)
    }
}
