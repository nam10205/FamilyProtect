package com.example.familyprotect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.Intent
import com.example.familyprotect.ui.DemoBus
import com.example.familyprotect.ui.FamilyProtectApp
import com.example.familyprotect.ui.theme.FamilyProtectTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DemoBus.cmd = intent.getStringExtra("demo")
        setContent {
            FamilyProtectTheme { FamilyProtectApp() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("demo")?.let { DemoBus.cmd = it }
    }
}
