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

// Older readers: body text 17sp, nothing a user must read below 16sp.
object FpType {
    val Display = base.copy(fontSize = 26.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold)
    val Figure = base.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    val Headline = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    val Title = base.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val Body = base.copy(fontSize = 17.sp, lineHeight = 25.sp)
    val Label = base.copy(fontSize = 16.sp, lineHeight = 22.sp)
    val Small = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val Button = base.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
}

val Typography = Typography(
    bodyLarge = FpType.Body,
    bodyMedium = FpType.Body,
    titleLarge = FpType.Headline,
    labelLarge = FpType.Button,
)
