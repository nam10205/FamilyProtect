package com.example.familyprotect.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType

/* ---------- Header band with the double glaze rim ---------- */

@Composable
fun RimHeader(
    modifier: Modifier = Modifier,
    color: Color = Fp.Lam,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(color)
            .drawBehind {
                val y1 = size.height - 13.dp.toPx()
                val y2 = size.height - 8.dp.toPx()
                drawLine(Fp.Rim.copy(alpha = .55f), Offset(0f, y1), Offset(size.width, y1), 1.dp.toPx())
                drawLine(Fp.Rim, Offset(0f, y2), Offset(size.width, y2), 1.5.dp.toPx())
            }
            .statusBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 30.dp),
        content = content,
    )
}

/** VI / EN pill. The pill is 44dp tall but the touch box is 56dp. */
@Composable
fun LangSwitch(lang: Lang, onChange: (Lang) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(44.dp)
            .border(1.5.dp, Fp.Rim, CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lang.entries.forEach { l ->
            val on = l == lang
            Box(
                Modifier
                    .height(56.dp)
                    .width(56.dp)
                    .semantics { selected = on; contentDescription = if (l == Lang.VI) "Tiếng Việt" else "English" }
                    .clickable(role = Role.Tab) { onChange(l) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .height(44.dp)
                        .width(56.dp)
                        .background(if (on) Fp.White else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (l == Lang.VI) "VI" else "EN",
                        style = FpType.Label.copy(fontWeight = FontWeight.Bold),
                        color = if (on) Fp.Lam else Fp.LamSoft,
                    )
                }
            }
        }
    }
}

@Composable
fun BackLink(onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 56.dp)
            .padding(end = 12.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(FpIcons.Back, null, tint = Fp.LamSoft, modifier = Modifier.size(26.dp))
        Text(tr("Quay lại", "Back"), style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = Fp.LamSoft)
    }
}

/* ---------- Buttons ---------- */

enum class Tone { Lam, Son, Line, LineSon }

@Composable
fun FpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Lam,
    big: Boolean = false,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val (bg, fg, border) = when (tone) {
        Tone.Lam -> Triple(if (pressed) Fp.LamPress else Fp.Lam, Fp.White, null)
        Tone.Son -> Triple(if (pressed) Fp.SonPress else Fp.Son, Fp.White, null)
        Tone.Line -> Triple(if (pressed) Fp.LamTint else Fp.White, Fp.Lam, Fp.Lam)
        Tone.LineSon -> Triple(if (pressed) Fp.SonTint else Fp.White, Fp.Son, Fp.Son)
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (big) 76.dp else 60.dp)
            .scale(if (pressed) .98f else 1f)
            .background(bg, shape)
            .then(if (border != null) Modifier.border(BorderStroke(1.5.dp, border), shape) else Modifier)
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(if (big) 26.dp else 24.dp))
        Text(
            text,
            style = if (big) FpType.ButtonBig else if (compact) FpType.Button.copy(fontSize = 17.sp) else FpType.Button,
            color = fg, textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun QuickButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, son: Boolean = false) {
    FpButton(text, onClick, modifier.heightIn(min = 64.dp), tone = if (son) Tone.LineSon else Tone.Line, icon = icon, compact = true)
}

/** Round lam (or son) phone button, 56dp. */
@Composable
fun RingButton(label: String, onClick: () -> Unit, son: Boolean = false) {
    Box(
        Modifier
            .size(56.dp)
            .background(if (son) Fp.Son else Fp.Lam, CircleShape)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(FpIcons.Phone, null, tint = Fp.White, modifier = Modifier.size(24.dp)) }
}

/* ---------- The bowl: GỌI CON seen from above ---------- */

@Composable
fun BowlCallButton(name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val en = LocalLang.current == Lang.EN
    Box(
        modifier
            .size(236.dp)
            .border(2.dp, Fp.Lam, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(216.dp).border(1.dp, Fp.Lam, CircleShape), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .size(190.dp)
                    .scale(if (pressed) .96f else 1f)
                    .shadow(18.dp, CircleShape, ambientColor = Fp.LamDeep, spotColor = Fp.LamDeep)
                    .background(if (pressed) Fp.LamPress else Fp.Lam, CircleShape)
                    .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(FpIcons.Phone, null, tint = Fp.White, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("GỌI CON", "CALL MY\nCHILD"),
                    style = FpType.ButtonBig.copy(fontSize = if (en) 23.sp else 28.sp, lineHeight = if (en) 26.sp else 32.sp),
                    color = Fp.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(name, style = FpType.Label, color = Fp.LamSoft)
            }
        }
    }
}

/* ---------- Small parts ---------- */

enum class DotTone { Lam, Son, Amber, Ok }

@Composable
fun IconDot(icon: ImageVector, tone: DotTone = DotTone.Lam, size: Dp = 40.dp) {
    val (bg, fg) = when (tone) {
        DotTone.Lam -> Fp.LamTint to Fp.Lam
        DotTone.Son -> Fp.SonTint to Fp.Son
        DotTone.Amber -> Fp.AmberTint to Fp.Amber
        DotTone.Ok -> Fp.OkTint to Fp.Ok
    }
    Box(Modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(size / 2))
    }
}

@Composable
fun HRule(color: Color = Fp.Line) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = FpType.Title, modifier = modifier)
}

@Composable
fun Section(modifier: Modifier = Modifier, top: Dp = 34.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = top), content = content)
}

/** A ruled list row: icon, text, trailing content. */
@Composable
fun RuleRow(icon: ImageVector, tone: DotTone, text: String, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconDot(icon, tone)
            Text(text, style = FpType.Body, modifier = Modifier.weight(1f))
            trailing?.invoke(this)
        }
        HRule()
    }
}

/** Fixed footer for full-page alerts. */
@Composable
fun Foot(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/* ---------- Bottom nav ---------- */

enum class Tab { Today, Week, Family }

@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Fp.White)) {
        HRule()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(80.dp)) {
            listOf(
                Triple(Tab.Today, FpIcons.Home, tr("Hôm nay", "Today")),
                Triple(Tab.Week, FpIcons.Chart, tr("Tuần này", "This week")),
                Triple(Tab.Family, FpIcons.Users, tr("Gia đình", "Family")),
            ).forEach { (tab, icon, label) ->
                val on = tab == current
                Column(
                    Modifier
                        .weight(1f)
                        .height(80.dp)
                        .semantics { selected = on }
                        .clickable(role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(width = 64.dp, height = 34.dp).background(if (on) Fp.LamTint else Color.Transparent, RoundedCornerShape(17.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, null, tint = if (on) Fp.Lam else Fp.Ink2, modifier = Modifier.size(24.dp)) }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        label,
                        style = FpType.Label.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        color = if (on) Fp.Lam else Fp.Ink2,
                    )
                }
            }
        }
    }
}
