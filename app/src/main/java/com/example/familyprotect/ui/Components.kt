package com.example.familyprotect.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.R
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType

val CardShape = RoundedCornerShape(12.dp)

/* ---------- Brand ---------- */

/** App mark: white shield with a check on a red rounded square (or the reverse on red). */
@Composable
fun AppMark(size: Dp, onRed: Boolean = false) {
    Box(
        Modifier.size(size).background(if (onRed) Fp.White else Fp.Brand, RoundedCornerShape(size * .24f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(FpIcons.ShieldFill, null, tint = if (onRed) Fp.Brand else Fp.White, modifier = Modifier.size(size * .66f))
        Icon(FpIcons.Check, null, tint = if (onRed) Fp.White else Fp.Brand, modifier = Modifier.size(size * .3f).offset(y = -(size * .01f)))
    }
}

@Composable
fun PtitLogo(size: Dp) {
    Image(
        painterResource(R.drawable.logo_ptit),
        contentDescription = tr("Logo Học viện Công nghệ Bưu chính Viễn thông", "PTIT logo"),
        modifier = Modifier.size(size).clip(RoundedCornerShape(6.dp)),
    )
}

/* ---------- Bars ---------- */

@Composable
fun AppBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(Fp.Brand).statusBarsPadding().height(60.dp).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconBtn(FpIcons.Back, tr("Quay lại", "Back"), onBack) else Spacer(Modifier.width(16.dp))
        Text(
            title, style = FpType.Headline.copy(fontSize = 20.sp), color = Fp.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Fp.White, badge: Boolean = false) {
    Box(
        Modifier.size(56.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        if (badge) Box(Modifier.offset(9.dp, (-9).dp).size(10.dp).background(Color(0xFFFFC53D), CircleShape))
    }
}

enum class Tab { Home, Activity, Family, Settings }

@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Fp.White)) {
        Divider()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp)) {
            listOf(
                Triple(Tab.Home, FpIcons.Home, tr("Trang chủ", "Home")),
                Triple(Tab.Activity, FpIcons.Clock, tr("Hoạt động", "Activity")),
                Triple(Tab.Family, FpIcons.Users, tr("Người thân", "Family")),
                Triple(Tab.Settings, FpIcons.Gear, tr("Cài đặt", "Settings")),
            ).forEach { (tab, icon, label) ->
                val on = tab == current
                val c = if (on) Fp.Brand else Fp.Ink2
                Column(
                    Modifier.weight(1f).fillMaxHeight().semantics { selected = on }.clickable(role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, null, tint = c, modifier = Modifier.size(25.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(label, style = FpType.Small.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), color = c, maxLines = 1)
                }
            }
        }
    }
}

/* ---------- Buttons ---------- */

enum class Tone { Primary, Outline, Neutral, OnRed }

@Composable
fun FpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Primary,
    icon: ImageVector? = null,
    big: Boolean = false,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val (bg, fg, border) = when (tone) {
        Tone.Primary -> Triple(if (pressed) Fp.BrandDark else Fp.Brand, Fp.White, null)
        Tone.Outline -> Triple(if (pressed) Fp.BrandTint else Fp.White, Fp.Brand, Fp.Brand)
        Tone.Neutral -> Triple(if (pressed) Fp.Line else Fp.Bg, Fp.Ink, null)
        Tone.OnRed -> Triple(if (pressed) Fp.BrandTint else Fp.White, Fp.Brand, null)
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (big) 60.dp else 56.dp)
            .clip(CardShape)
            .background(bg)
            .then(if (border != null) Modifier.border(BorderStroke(1.dp, border), CardShape) else Modifier)
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Text(text, style = if (big) FpType.Button.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold) else FpType.Button, color = fg, textAlign = TextAlign.Center)
    }
}

/** Round call button, 48dp disc inside a 56dp touch box. */
@Composable
fun CallButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(48.dp).background(Fp.Brand, CircleShape), contentAlignment = Alignment.Center) {
            Icon(FpIcons.Phone, null, tint = Fp.White, modifier = Modifier.size(22.dp))
        }
    }
}

/* ---------- Surfaces and rows ---------- */

@Composable
fun FpCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CardShape).background(Fp.White).padding(padding),
        content = content,
    )
}

@Composable
fun SectionHeader(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 22.dp, bottom = 6.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = FpType.Title.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand,
                modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 12.dp, vertical = 13.dp),
            )
        }
    }
}

enum class TileTone { Brand, Ok, Warn, Info, Gray }

@Composable
fun IconTile(icon: ImageVector, tone: TileTone = TileTone.Brand, size: Dp = 44.dp) {
    val (bg, fg) = when (tone) {
        TileTone.Brand -> Fp.BrandTint to Fp.Brand
        TileTone.Ok -> Fp.OkTint to Fp.Ok
        TileTone.Warn -> Fp.WarnTint to Fp.Warn
        TileTone.Info -> Fp.InfoTint to Fp.Info
        TileTone.Gray -> Fp.Bg to Fp.Ink2
    }
    Box(Modifier.size(size).background(bg, RoundedCornerShape(size * .26f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(size * .52f))
    }
}

@Composable
fun Divider(start: Dp = 0.dp) {
    Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(Fp.Line))
}

/** Standard list row inside a card. A row with onClick and no trailing content gets a chevron. */
@Composable
fun ListRow(
    title: String,
    sub: String? = null,
    icon: ImageVector? = null,
    tone: TileTone = TileTone.Brand,
    onClick: (() -> Unit)? = null,
    divider: Boolean = true,
    subMaxLines: Int = Int.MAX_VALUE,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) IconTile(icon, tone)
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold))
                if (sub != null) {
                    Text(
                        sub,
                        style = FpType.Label,
                        color = Fp.Ink2,
                        maxLines = subMaxLines,
                        overflow = if (subMaxLines < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            when {
                trailing != null -> trailing()
                onClick != null -> Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.size(22.dp))
            }
        }
        if (divider) Divider(start = if (icon != null) 74.dp else 16.dp)
    }
}

@Composable
fun StatusPill(text: String, tone: TileTone = TileTone.Ok) {
    val (bg, fg) = when (tone) {
        TileTone.Ok -> Fp.OkTint to Fp.Ok
        TileTone.Warn -> Fp.WarnTint to Fp.Warn
        TileTone.Info -> Fp.InfoTint to Fp.Info
        TileTone.Gray -> Fp.Bg to Fp.Ink2
        TileTone.Brand -> Fp.BrandTint to Fp.Brand
    }
    Row(
        Modifier.background(bg, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).background(fg, CircleShape))
        Text(text, style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }
}

/** Numbered step, used where order matters. */
@Composable
fun StepLine(n: Int, text: String) {
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(26.dp).background(Fp.Brand, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", style = FpType.Small.copy(fontWeight = FontWeight.Bold), color = Fp.White)
        }
        Text(text, style = FpType.Body, color = Fp.Ink, modifier = Modifier.weight(1f))
    }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = Fp.Ink2) {
    Text(text, style = FpType.Label, color = color, modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))
}

/** Fixed footer for full-page alerts. */
@Composable
fun Foot(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Fp.White).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun CtsLogo(size: Dp) {
    // The CTS Lab mark is wider than tall, so it keeps its own ratio.
    Image(painterResource(R.drawable.logo_cts), contentDescription = "CTS Lab", modifier = Modifier.height(size).aspectRatio(348f / 240f))
}

/** Sponsor and developer, side by side. */
@Composable
fun PartnerStrip(modifier: Modifier = Modifier, inset: Dp = 16.dp) {
    Row(modifier.fillMaxWidth().padding(horizontal = inset).height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
        Partner({ CtsLogo(52.dp) }, tr("Đơn vị tài trợ", "Sponsor"), "CTS Lab", Modifier.weight(1f))
        Box(Modifier.padding(vertical = 8.dp).width(1.dp).fillMaxHeight().background(Fp.Line))
        Partner({ PtitLogo(52.dp) }, tr("Đơn vị phát triển", "Developer"), tr("Học viện Công nghệ Bưu chính Viễn thông", "Posts and Telecoms Institute of Technology"), Modifier.weight(1f))
    }
}

@Composable
private fun Partner(logo: @Composable () -> Unit, role: String, name: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) { logo() }
        Text(role, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 8.dp))
        Text(name, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
    }
}

/** Sponsor and developer as two rows, for narrow cards. */
@Composable
fun PartnerRows() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        listOf<Triple<@Composable () -> Unit, String, String>>(
            Triple({ CtsLogo(48.dp) }, tr("Đơn vị tài trợ", "Sponsor"), "CTS Lab"),
            Triple({ PtitLogo(48.dp) }, tr("Đơn vị phát triển", "Developer"), tr("Học viện Công nghệ\nBưu chính Viễn thông", "Posts and Telecoms Institute of Technology")),
        ).forEach { (logo, role, name) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.width(64.dp), contentAlignment = Alignment.Center) { logo() }
                Column(Modifier.weight(1f)) {
                    Text(role, style = FpType.Small, color = Fp.Ink2)
                    Text(name, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
    }
}
