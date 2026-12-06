package com.example.familyprotect.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val Scheme = lightColorScheme(
    primary = Fp.Brand,
    onPrimary = Fp.White,
    secondary = Fp.BrandDark,
    background = Fp.Bg,
    onBackground = Fp.Ink,
    surface = Fp.White,
    onSurface = Fp.Ink,
    surfaceContainerHigh = Fp.White,
    error = Fp.Brand,
)

@Composable
fun FamilyProtectTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography, content = content)
}
