package com.example.familyprotect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.familyprotect.ui.FamilyProtectApp
import com.example.familyprotect.ui.theme.FamilyProtectTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FamilyProtectTheme { FamilyProtectApp() }
        }
    }
}
