package com.example.familyprotect

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.familyprotect.core.Screens
import com.example.familyprotect.ui.DemoBus
import com.example.familyprotect.ui.FamilyProtectApp
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.ScreenBus
import com.example.familyprotect.ui.theme.FamilyProtectTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            FamilyProtectTheme { FamilyProtectApp() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra("demo")?.let { DemoBus.cmd = it }
        val screenName = intent.getStringExtra(Screens.EXTRA_SCREEN) ?: return
        val screen = Screen.entries.firstOrNull { it.name == screenName } ?: return
        val bundle = intent.getBundleExtra(Screens.EXTRA_ARGS)
        val args = buildMap {
            bundle?.keySet()?.forEach { key ->
                bundle.getString(key)?.let { put(key, it) }
            }
        }
        ScreenBus.target = screen to args
    }
}
