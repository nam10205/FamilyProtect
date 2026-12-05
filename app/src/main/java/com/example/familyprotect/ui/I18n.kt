package com.example.familyprotect.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.example.familyprotect.ui.theme.Fp

enum class Lang { VI, EN }

val LocalLang = staticCompositionLocalOf { Lang.VI }

/** Pick the string for the current language. Both copies sit side by side so they stay in step. */
@Composable
@ReadOnlyComposable
fun tr(vi: String, en: String): String = if (LocalLang.current == Lang.VI) vi else en

/** Turns **bold** markers into bold lam spans, for verdict sentences. */
fun rich(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Fp.Lam)) { append(part) }
        else append(part)
    }
}
