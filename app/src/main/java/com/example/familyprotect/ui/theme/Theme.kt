package com.example.familyprotect.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val Scheme = lightColorScheme(
    primary = Fp.Lam,
    onPrimary = Fp.White,
    secondary = Fp.LamDeep,
    background = Fp.Glaze,
    onBackground = Fp.Ink,
    surface = Fp.White,
    onSurface = Fp.Ink,
    error = Fp.Son,
)

// Light only, no dynamic color: the glaze palette is the brand.
@Composable
fun FamilyProtectTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography, content = content)
}
