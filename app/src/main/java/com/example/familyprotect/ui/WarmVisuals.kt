package com.example.familyprotect.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.R
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

internal val WarmEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Tactile spring scale press modifier for buttons and interactive editorial rows.
 */
fun Modifier.warmPress(
    onClick: () -> Unit,
    role: Role = Role.Button,
    enabled: Boolean = true,
    pressedScale: Float = 0.975f,
): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "warmPress",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = src,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}

/**
 * Subtle staggered vertical glide + fade entrance without UI clutter.
 */
@Composable
fun WarmReveal(
    delayMillis: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var shown by remember { mutableStateOf(delayMillis == 0) }
    LaunchedEffect(delayMillis) {
        if (delayMillis > 0) {
            delay(delayMillis.toLong())
            shown = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = WarmEase),
        label = "warmReveal",
    )
    Box(
        modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 14f
        },
    ) {
        content()
    }
}

/**
 * Consistent dignified avatar placeholder (Section 10): avoids cartoon faces pretending to be real relatives.
 */
@Composable
fun FamilyPortrait(
    name: String,
    relation: String = "",
    size: Dp = 48.dp,
    onDark: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val initial = remember(name) {
        name.trim().split(Regex("\\s+")).lastOrNull { it.isNotEmpty() }?.firstOrNull()?.uppercase()
    }
    val bg = when {
        onDark -> Fp.Paper
        "gái" in relation.lowercase() || "mẹ" in relation.lowercase() -> Color(0xFFF2E5DC)
        else -> Fp.BrandTint
    }
    val fg = when {
        onDark -> Fp.BrandDark
        "gái" in relation.lowercase() || "mẹ" in relation.lowercase() -> Color(0xFF9A4B2E)
        else -> Fp.Brand
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(0.5.dp, fg.copy(alpha = 0.10f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (initial != null) {
            Text(
                initial,
                style = FpType.Title.copy(
                    fontSize = (size.value * 0.38f).sp,
                    lineHeight = (size.value * 0.44f).sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = fg,
            )
        } else {
            Icon(FpIcons.User, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.48f))
        }
    }
}

/**
 * Organic protective double-arc motif inspired by the FP monogram curves.
 */
@Composable
fun EmbraceMotif(modifier: Modifier = Modifier) {
    Canvas(modifier.alpha(0.60f)) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            moveTo(w * 0.16f, h * 0.84f)
            cubicTo(w * 0.18f, h * 0.34f, w * 0.54f, h * 0.12f, w * 0.94f, h * 0.20f)
        }
        drawPath(outer, color = Fp.BrandTint, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round))
        val inner = Path().apply {
            moveTo(w * 0.38f, h * 0.90f)
            cubicTo(w * 0.46f, h * 0.52f, w * 0.68f, h * 0.38f, w * 0.96f, h * 0.46f)
        }
        drawPath(inner, color = Fp.Terracotta.copy(alpha = 0.22f), style = Stroke(width = w * 0.075f, cap = StrokeCap.Round))
    }
}

/**
 * Interlocking protective double-arc motif for the Deep Forest Hero card, derived from the FP monogram.
 */
@Composable
fun FpHeroEmbraceMotif(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            moveTo(w * 0.12f, h * 0.88f)
            cubicTo(w * 0.16f, h * 0.30f, w * 0.54f, h * 0.10f, w * 0.94f, h * 0.20f)
        }
        drawPath(outer, color = Fp.BrandTint.copy(alpha = 0.15f), style = Stroke(width = w * 0.11f, cap = StrokeCap.Round))
        val inner = Path().apply {
            moveTo(w * 0.36f, h * 0.92f)
            cubicTo(w * 0.44f, h * 0.50f, w * 0.68f, h * 0.36f, w * 0.96f, h * 0.46f)
        }
        drawPath(inner, color = Fp.Terracotta.copy(alpha = 0.24f), style = Stroke(width = w * 0.075f, cap = StrokeCap.Round))
    }
}

/**
 * Seamless Home-only header (no hard divider): crisp horizontal brand logo + Notification bell & User Avatar entry.
 */
@Composable
fun WarmHeader(
    onSettingsClick: () -> Unit,
    onNotificationClick: () -> Unit = onSettingsClick,
    showAlertDot: Boolean = false,
    profileName: String = "",
    isSignedIn: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Fp.Bg)
            .statusBarsPadding()
            .heightIn(min = 50.dp)
            .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Image(
            painter = painterResource(R.drawable.fp_logo_header),
            contentDescription = "FamilyProtect",
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(28.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HeaderRoundButton(
                icon = FpIcons.Bell,
                label = tr("Thông báo", "Notifications"),
                onClick = onNotificationClick,
                badge = showAlertDot,
            )
            HeaderAvatarButton(
                name = profileName,
                isSignedIn = isSignedIn,
                onClick = onSettingsClick,
            )
        }
    }
}

@Composable
private fun HeaderAvatarButton(
    name: String,
    isSignedIn: Boolean,
    onClick: () -> Unit,
) {
    val label = tr("Tài khoản", "Account")
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .warmPress(onClick = onClick, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .then(
                    if (isSignedIn) Modifier.border(1.5.dp, Fp.Brand, CircleShape)
                    else Modifier.border(1.dp, Fp.LineStrong, CircleShape),
                ),
            contentAlignment = Alignment.Center,
        ) {
            FamilyPortrait(
                name = name,
                relation = "",
                size = 38.dp,
                modifier = Modifier,
            )
        }
        if (isSignedIn) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-4).dp, y = (-4).dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Fp.Bg)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(Fp.Brand),
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .semantics { contentDescription = label },
        )
    }
}

@Composable
private fun HeaderRoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    badge: Boolean = false,
) {
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .warmPress(onClick = onClick, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Fp.BgDeep.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = Fp.Brand, modifier = Modifier.size(20.dp))
        }
        if (badge) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-7).dp, y = 7.dp)
                    .size(7.dp)
                    .background(Fp.Terracotta, CircleShape),
            )
        }
    }
}

/**
 * Seamless single-tier title header for root tabs (Check, Family, Activity) — never repeats the logo bar.
 */
@Composable
fun TabHeader(
    title: String,
    trailingLabel: String? = null,
    trailingIcon: ImageVector? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Fp.Bg)
            .statusBarsPadding()
            .heightIn(min = 50.dp)
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title,
            style = FpType.Display,
            color = Fp.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingLabel != null && onTrailingClick != null) {
            Row(
                Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(CircleShape)
                    .warmPress(onClick = onTrailingClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (trailingIcon != null) {
                    Icon(trailingIcon, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(19.dp))
                }
                Text(
                    trailingLabel,
                    style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                    color = Fp.Brand,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Sub-screen single-tier header: Back button + short screen title + at most 1 optional trailing action.
 */
@Composable
fun WarmBackHeader(
    title: String? = null,
    backLabel: String = tr("Quay lại", "Back"),
    onBack: () -> Unit,
    trailingLabel: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().background(Fp.Bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 50.dp)
                .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .warmPress(onClick = onBack)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(FpIcons.Back, contentDescription = backLabel, tint = Fp.Brand, modifier = Modifier.size(22.dp))
                if (title == null) {
                    Text(backLabel, style = FpType.Button, color = Fp.Brand)
                }
            }
            if (title != null) {
                Text(
                    title,
                    style = FpType.Headline,
                    color = Fp.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (trailingLabel != null && onTrailingClick != null) {
                Box(
                    Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .warmPress(onClick = onTrailingClick)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(trailingLabel, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
            }
        }
        Divider()
    }
}

/**
 * Open Warm Ivory list row: monochrome icon directly on the canvas + hairline divider.
 */
@Composable
fun EditorialRow(
    title: String,
    sub: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Fp.Brand,
    titleColor: Color = Fp.Ink,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (onClick != null) Modifier.warmPress(onClick = onClick) else Modifier)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = titleColor)
                if (!sub.isNullOrBlank()) {
                    Text(
                        sub,
                        style = FpType.Label.copy(fontWeight = FontWeight.Normal),
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            when {
                trailing != null -> trailing()
                onClick != null -> Icon(FpIcons.Chevron, contentDescription = null, tint = Fp.Ink3, modifier = Modifier.size(18.dp))
            }
        }
        if (divider) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Fp.Line))
        }
    }
}
