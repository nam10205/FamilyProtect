package com.example.familyprotect.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.R
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType

/**
 * Rounded rectangle with continuous corners for containers.
 */
class SmoothShape(private val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }
        val p = minOf(r * 1.28f, size.width / 2f, size.height / 2f)
        val c = p * .32f
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(p, 0f)
            lineTo(w - p, 0f)
            cubicTo(w - c, 0f, w, c, w, p)
            lineTo(w, h - p)
            cubicTo(w, h - c, w - c, h, w - p, h)
            lineTo(p, h)
            cubicTo(c, h, 0f, h - c, 0f, h - p)
            lineTo(0f, p)
            cubicTo(0f, c, c, 0f, p, 0f)
            close()
        }
        return Outline.Generic(path)
    }
}

val CardShape = SmoothShape(20.dp)
val PanelShape = SmoothShape(22.dp)
val SmallShape = SmoothShape(14.dp)

fun Modifier.lift(shape: Shape = CardShape, elevation: Dp = 6.dp): Modifier =
    shadow(elevation, shape, ambientColor = Color(0x0D193F36), spotColor = Color(0x14193F36))

/* ---------- Brand ---------- */

@Composable
fun AppMark(size: Dp, onBrand: Boolean = false) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * .24f))
            .background(if (onBrand) Fp.Paper else Fp.Bg),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.fp_logo_mark),
            contentDescription = "FamilyProtect",
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size * .82f),
        )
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
    Column(Modifier.fillMaxWidth().background(Fp.Bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 52.dp)
                .padding(start = if (onBack != null) 8.dp else 20.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                ChipBtn(FpIcons.Back, tr("Quay lại", "Back"), onBack)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                title,
                style = FpType.Headline.copy(fontSize = 18.5.sp, fontWeight = FontWeight.SemiBold),
                color = Fp.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
        Divider()
    }
}

@Composable
fun ChipBtn(icon: ImageVector, label: String, onClick: () -> Unit, badge: Boolean = false) {
    Box(
        Modifier
            .size(48.dp)
            .semantics { contentDescription = label }
            .warmPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).background(Fp.BgDeep, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Fp.Brand, modifier = Modifier.size(21.dp))
        }
        if (badge) Box(Modifier.offset(11.dp, (-11).dp).size(9.dp).background(Fp.Terracotta, CircleShape))
    }
}

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Fp.Brand, badge: Boolean = false) {
    Box(
        Modifier
            .size(48.dp)
            .semantics { contentDescription = label }
            .warmPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp))
        if (badge) Box(Modifier.offset(9.dp, (-9).dp).size(9.dp).background(Fp.Terracotta, CircleShape))
    }
}

enum class Tab { Home, Check, Family, Activity }

/** Calm editorial bottom navigation with 4 Warm Guardian destinations and animated active bar. */
@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val items = listOf(
        Triple(Tab.Home, FpIcons.Home, tr("Trang chủ", "Home")),
        Triple(Tab.Check, FpIcons.Search, tr("Kiểm tra", "Check")),
        Triple(Tab.Family, FpIcons.Users, tr("Gia đình", "Family")),
        Triple(Tab.Activity, FpIcons.Clock, tr("Hoạt động", "Activity")),
    )
    Column(modifier.fillMaxWidth().background(Fp.Paper).navigationBarsPadding()) {
        Divider()
        Row(
            Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (tab, icon, label) ->
                val on = tab == current
                val ink by animateColorAsState(if (on) Fp.Brand else Fp.Ink3, tween(220), label = "tabInk")
                val pillW by animateDpAsState(if (on) 52.dp else 0.dp, tween(240, easing = WarmEase), label = "tabPillW")
                val pillBg by animateColorAsState(if (on) Fp.SageSoft else Color.Transparent, tween(220), label = "tabPillBg")
                val iconScale by animateFloatAsState(
                    targetValue = if (on) 1.06f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "tabScale",
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .semantics { selected = on }
                        .warmPress(onClick = { onSelect(tab) }, role = Role.Tab, pressedScale = 0.95f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .width(pillW.coerceAtLeast(36.dp))
                            .height(29.dp)
                            .clip(CircleShape)
                            .background(pillBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon,
                            null,
                            tint = ink,
                            modifier = Modifier
                                .size(21.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        label,
                        style = FpType.Nav.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

val BottomNavSpace = 72.dp

/* ---------- Buttons ---------- */

enum class Tone { Primary, Outline, Neutral, OnRed, Danger, DangerOutline }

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
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "btnScale",
    )
    val (targetBg, fg, border) = when (tone) {
        Tone.Primary -> Triple(if (pressed) Fp.BrandDark else Fp.Brand, Fp.White, null)
        Tone.Outline -> Triple(if (pressed) Fp.SageSoft else Color.Transparent, Fp.Brand, Fp.Brand)
        Tone.Neutral -> Triple(if (pressed) Fp.BgDeep else Fp.Paper, Fp.Ink, Fp.LineStrong)
        Tone.OnRed -> Triple(if (pressed) Fp.DangerTint else Fp.White, Fp.Danger, null)
        Tone.Danger -> Triple(if (pressed) Fp.DangerDark else Fp.Danger, Fp.White, null)
        Tone.DangerOutline -> Triple(if (pressed) Fp.DangerTint else Color.Transparent, Fp.Ink, Fp.Ink)
    }
    val bg by animateColorAsState(targetBg, tween(140), label = "btnBg")
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = if (big) 50.dp else 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(if (border != null) Modifier.border(BorderStroke(1.5.dp, border), RoundedCornerShape(14.dp)) else Modifier)
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Text(
            text,
            style = if (big) FpType.Button.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold) else FpType.Button,
            color = fg,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun CallButton(label: String, onClick: () -> Unit, danger: Boolean = false) {
    Box(
        Modifier
            .size(48.dp)
            .semantics { contentDescription = label }
            .warmPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(if (danger) Fp.Danger else Fp.BrandTint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(FpIcons.Phone, null, tint = if (danger) Fp.White else Fp.Brand, modifier = Modifier.size(19.dp))
        }
    }
}

/* ---------- Surfaces and rows ---------- */

@Composable
fun FpCard(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    borderColor: Color = Fp.Line,
    bgColor: Color = Fp.Paper,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(bgColor)
            .border(1.dp, borderColor, CardShape)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionHeader(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 12.dp, top = 24.dp, bottom = 8.dp)
            .heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            style = FpType.Eyebrow,
            color = Fp.Ink2,
            modifier = Modifier.weight(1f),
        )
        if (action != null) {
            Text(
                action,
                style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                color = Fp.Brand,
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .warmPress(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            )
        }
    }
}

enum class TileTone { Brand, Danger, Ok, Warn, Info, Violet, Gray }

internal fun toneColors(tone: TileTone): Pair<Color, Color> = when (tone) {
    TileTone.Brand -> Fp.BrandTint to Fp.Brand
    TileTone.Danger -> Fp.DangerTint to Fp.Danger
    TileTone.Ok -> Fp.OkTint to Fp.Ok
    TileTone.Warn -> Fp.WarnTint to Fp.Warn
    TileTone.Info -> Fp.InfoTint to Fp.Info
    TileTone.Violet -> Fp.VioletTint to Fp.Violet
    TileTone.Gray -> Fp.BgDeep to Fp.Ink2
}

/** Monochrome rounded vector icon directly on subtle tint or canvas when needed. */
@Composable
fun IconTile(icon: ImageVector, tone: TileTone = TileTone.Brand, size: Dp = 36.dp, soft: Boolean = true) {
    val (_, strong) = toneColors(tone)
    val ink = if (tone == TileTone.Gray) Fp.Ink2 else strong
    if (soft) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(size * .62f))
        }
    } else {
        Box(
            Modifier.size(size).background(strong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Fp.White, modifier = Modifier.size(size * .54f))
        }
    }
}

@Composable
fun Spot(icon: ImageVector, tone: TileTone = TileTone.Brand, size: Dp = 104.dp) {
    val (tint, strong) = toneColors(tone)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().background(tint.copy(alpha = .5f), CircleShape))
        Box(Modifier.fillMaxSize(.74f).background(tint, CircleShape))
        Box(Modifier.fillMaxSize(.52f).background(strong, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Fp.White, modifier = Modifier.size(size * .26f))
        }
    }
}

@Composable
fun Divider(start: Dp = 0.dp) {
    Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(Fp.Line))
}

@Composable
fun ListRow(
    title: String,
    sub: String? = null,
    icon: ImageVector? = null,
    tone: TileTone = TileTone.Brand,
    onClick: (() -> Unit)? = null,
    divider: Boolean = true,
    subMaxLines: Int = Int.MAX_VALUE,
    soft: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .then(if (onClick != null) Modifier.warmPress(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) IconTile(icon, tone, 28.dp, soft = soft)
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                if (sub != null) {
                    Text(
                        sub,
                        style = FpType.Label.copy(fontWeight = FontWeight.Normal),
                        color = Fp.Ink2,
                        maxLines = subMaxLines,
                        overflow = if (subMaxLines < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            when {
                trailing != null -> trailing()
                onClick != null -> Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.size(18.dp))
            }
        }
        if (divider) Divider(start = if (icon != null) 56.dp else 16.dp)
    }
}

@Composable
fun StatusPill(text: String, tone: TileTone = TileTone.Ok) {
    val (bg, fg) = toneColors(tone)
    Row(
        Modifier.background(bg, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }
}

@Composable
fun StepLine(n: Int, text: String, tone: TileTone = TileTone.Brand) {
    val (_, strong) = toneColors(tone)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Text(
            "$n.",
            style = FpType.Body.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = strong,
            modifier = Modifier.widthIn(min = 20.dp),
        )
        Text(text, style = FpType.Body, color = Fp.Ink, modifier = Modifier.weight(1f))
    }
}

/** Progressive disclosure container for optional reasons, cues, or technical context. */
@Composable
fun CollapsibleDisclosure(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .warmPress(onClick = onToggle, role = Role.Button)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                color = Fp.Brand,
                modifier = Modifier.weight(1f),
            )
            Icon(
                FpIcons.Chevron,
                contentDescription = null,
                tint = Fp.Brand,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = if (expanded) 90f else 0f },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220)),
            exit = shrinkVertically(tween(180)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = Fp.Ink2) {
    Text(text, style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = color, modifier = modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp))
}

/** Offline family cross-verification block (UC2). Stores only the prompt question, never the answer. */
@Composable
fun CrossVerifyCard(
    question: String,
    modifier: Modifier = Modifier,
    onAction: (() -> Unit)? = null,
) {
    val hasQuestion = question.isNotBlank()
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Fp.BrandTint)
            .then(if (onAction != null) Modifier.warmPress(onClick = onAction) else Modifier)
            .padding(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                tr("CÂU HỎI RIÊNG CỦA GIA ĐÌNH", "FAMILY VERIFICATION QUESTION"),
                style = FpType.Eyebrow,
                color = Fp.Brand,
            )
            if (onAction != null) {
                Icon(FpIcons.Chevron, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            if (hasQuestion) "“$question”" else tr("Chưa đặt câu hỏi bí mật — chạm để cài đặt ngay", "Not set yet — tap to set up"),
            style = FpType.Headline.copy(fontSize = 19.sp, lineHeight = 26.sp),
            color = Fp.Ink,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            tr(
                "Câu hỏi lưu ngay trên máy này. Đáp án chỉ hai người biết, không lưu trong ứng dụng và không gửi qua mạng.",
                "Saved locally on this phone. Only you and your family know the answer — never stored or sent online.",
            ),
            style = FpType.Small.copy(fontWeight = FontWeight.Normal),
            color = Fp.Brand,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
fun Foot(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Fp.Bg)
            .navigationBarsPadding(),
    ) {
        Divider()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
fun CtsLogo(size: Dp) {
    Image(painterResource(R.drawable.logo_cts), contentDescription = "CTS Lab", modifier = Modifier.height(size).aspectRatio(348f / 240f))
}

@Composable
fun PartnerStrip(modifier: Modifier = Modifier, inset: Dp = 20.dp) {
    Row(modifier.fillMaxWidth().padding(horizontal = inset).height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
        Partner({ CtsLogo(48.dp) }, tr("Đơn vị tài trợ", "Sponsor"), "CTS Lab", Modifier.weight(1f))
        Box(Modifier.padding(vertical = 8.dp).width(1.dp).fillMaxHeight().background(Fp.Line))
        Partner({ PtitLogo(48.dp) }, tr("Đơn vị phát triển", "Developer"), tr("Học viện Công nghệ Bưu chính Viễn thông", "Posts and Telecoms Institute of Technology"), Modifier.weight(1f))
    }
}

@Composable
private fun Partner(logo: @Composable () -> Unit, role: String, name: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) { logo() }
        Text(role, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 8.dp))
        Text(name, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
    }
}

@Composable
fun PartnerRows() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        listOf<Triple<@Composable () -> Unit, String, String>>(
            Triple({ CtsLogo(44.dp) }, tr("Đơn vị tài trợ", "Sponsor"), "CTS Lab"),
            Triple({ PtitLogo(44.dp) }, tr("Đơn vị phát triển", "Developer"), tr("Học viện Công nghệ\nBưu chính Viễn thông", "Posts and Telecoms Institute of Technology")),
        ).forEach { (logo, role, name) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.width(60.dp), contentAlignment = Alignment.Center) { logo() }
                Column(Modifier.weight(1f)) {
                    Text(role, style = FpType.Small, color = Fp.Ink2)
                    Text(name, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
    }
}
