package com.example.familyprotect.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val Scheme = lightColorScheme(
    primary = Fp.Brand,
    onPrimary = Fp.White,
    secondary = Fp.BrandDark,
    secondaryContainer = Fp.BrandTint,
    onSecondaryContainer = Fp.BrandDark,
    background = Fp.Bg,
    onBackground = Fp.Ink,
    surface = Fp.Paper,
    onSurface = Fp.Ink,
    surfaceContainerHigh = Fp.BgDeep,
    outline = Fp.LineStrong,
    error = Fp.Danger,
    onError = Fp.White,
)

@Composable
fun FamilyProtectTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography, content = content)
}
