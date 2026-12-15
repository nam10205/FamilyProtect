package com.example.familyprotect

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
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
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        val alreadyHandled = intent.getBooleanExtra(EXTRA_SHARE_HANDLED, false)
        if (!fromHistory && !alreadyHandled) {
            if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (sharedText.isNotEmpty()) {
                    intent.putExtra(EXTRA_SHARE_HANDLED, true)
                    ScreenBus.target = Screen.Check to mapOf("mode" to "text", "prefill" to sharedText, "shared" to "1")
                    return
                }
            }
            if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
                val sharedUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (sharedUri != null) {
                    intent.putExtra(EXTRA_SHARE_HANDLED, true)
                    ScreenBus.target = Screen.Check to mapOf("mode" to "image", "imageUri" to sharedUri.toString(), "shared" to "1")
                    return
                }
            }
        }
        if (BuildConfig.ALLOW_DEMO_MODE) {
            intent.getStringExtra("demo")?.let { DemoBus.cmd = it }
        }
        val screenName = intent.getStringExtra(Screens.EXTRA_SCREEN) ?: return
        val screen = Screen.entries.firstOrNull { it.name == screenName } ?: return
        if (screen in URGENT_ALERT_SCREENS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        val bundle = intent.getBundleExtra(Screens.EXTRA_ARGS)
        val args = buildMap {
            bundle?.keySet()?.forEach { key ->
                bundle.getString(key)?.let { put(key, it) }
            }
        }
        ScreenBus.target = screen to args
    }

    private companion object {
        const val EXTRA_SHARE_HANDLED = "fp_share_handled"
        val URGENT_ALERT_SCREENS = setOf(
            Screen.Incoming,
            Screen.Bank,
            Screen.Link,
            Screen.Apk,
            Screen.Zalo,
        )
    }
}
