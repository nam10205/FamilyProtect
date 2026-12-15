package com.example.familyprotect.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.familyprotect.R

val BeVietnam = FontFamily(
    Font(R.font.bevietnampro_regular, FontWeight.Normal),
    Font(R.font.bevietnampro_medium, FontWeight.Medium),
    Font(R.font.bevietnampro_semibold, FontWeight.SemiBold),
    Font(R.font.bevietnampro_bold, FontWeight.Bold),
    Font(R.font.bevietnampro_extrabold, FontWeight.ExtraBold),
)

private val base = TextStyle(fontFamily = BeVietnam, color = Fp.Ink)

// Warm Guardian editorial typography tuned for effortless Vietnamese legibility without Bold overuse.
object FpType {
    val Hero = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.35).sp)
    val Display = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp)
    val Figure = base.copy(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val Headline = base.copy(fontSize = 17.5.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp)
    val Title = base.copy(fontSize = 15.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val Section = base.copy(fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val Body = base.copy(fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal)
    val Label = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
    val Small = base.copy(fontSize = 12.sp, lineHeight = 16.5.sp, fontWeight = FontWeight.Normal)
    val Eyebrow = base.copy(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.45.sp)
    val Nav = base.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
    val Button = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
}

val Typography = Typography(
    bodyLarge = FpType.Body,
    bodyMedium = FpType.Body,
    titleLarge = FpType.Headline,
    labelLarge = FpType.Button,
)
