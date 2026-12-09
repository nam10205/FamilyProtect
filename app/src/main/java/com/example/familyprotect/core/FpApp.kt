package com.example.familyprotect.core

import android.app.Application
import com.example.familyprotect.call.CallModule
import com.example.familyprotect.shield.ShieldModule

class FpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FamilyStore.init(this)
        ProtectionPrefs.init(this)
        EventBus.init(this)
        CallModule.install(this)
        ShieldModule.install(this)
        GuardService.start(this)
        BlocklistSyncWorker.schedule(this)
    }
}
