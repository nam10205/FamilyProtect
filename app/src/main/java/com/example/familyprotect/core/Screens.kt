package com.example.familyprotect.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.example.familyprotect.MainActivity
import com.example.familyprotect.ui.Screen

object Screens {
    const val EXTRA_SCREEN = "screen"
    const val EXTRA_ARGS = "args"

    fun open(context: Context, screen: Screen, args: Map<String, String> = emptyMap()) {
        val bundle = Bundle().apply {
            args.forEach { (key, value) -> putString(key, value) }
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SCREEN, screen.name)
            putExtra(EXTRA_ARGS, bundle)
        }
        context.startActivity(intent)
    }
}
