package com.example.familyprotect.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.R
import com.example.familyprotect.call.CallMonitor
import com.example.familyprotect.core.BankHotlines
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.core.verification.VerificationSource
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

private fun mmss(s: Int) = "%02d:%02d".format(s / 60, s % 60)

/* ======================= REUSABLE EMERGENCY HERO ======================= */

@Composable
internal fun EmergencyHero(
    kicker: String,
    headline: String,
    why: String,
    icon: ImageVector = FpIcons.Alert,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Fp.Danger)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = Fp.White.copy(alpha = 0.92f), modifier = Modifier.size(18.dp))
            Text(kicker.uppercase(), style = FpType.Eyebrow, color = Fp.White.copy(alpha = 0.92f))
        }
        Text(
            headline,
            style = FpType.Hero,
            color = Fp.White,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            why,
            style = FpType.Body,
            color = Fp.White.copy(alpha = 0.94f),
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/* ======================= CALL OVERLAYS & REAL CALL ALERTS ======================= */

@Composable
internal fun NightCall(small: String, title: String, sub: String, titleSize: Int = 32, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Fp.Night)) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 44.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(small, style = FpType.Label, color = Fp.NightSub)
            Text(title, style = FpType.Headline.copy(fontSize = titleSize.sp, lineHeight = (titleSize + 6).sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"), color = Fp.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.NightSub, modifier = Modifier.padding(top = 6.dp))
        }
        content()
    }
}

@Composable
internal fun BoxScope.Sheet(level: String, content: @Composable ColumnScope.() -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it }) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(24.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(Fp.Paper, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 22.dp),
        ) {
            PanelHead(level)
            content()
        }
    }
}

@Composable
internal fun PanelHead(level: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppMark(26.dp)
        Text("FamilyProtect", style = FpType.Label.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
        Text(
            level,
            style = FpType.Small.copy(fontWeight = FontWeight.Bold),
            color = Fp.Danger,
            modifier = Modifier.background(Fp.DangerTint, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun PanelTitle(text: String) = Text(text, style = FpType.Headline, modifier = Modifier.padding(top = 14.dp))

@Composable
internal fun PanelBody(text: String, color: Color = Fp.Ink2) =
    Text(text, style = FpType.Body, color = color, modifier = Modifier.padding(top = 6.dp))

@Composable
internal fun Stack(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
internal fun Sent(text: String) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(FpIcons.Send, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
        Text(text, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
    }
}

@Composable
fun IncomingScreen(state: AppState) {
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() }

    if (!state.demoMode) {
        val displayPhone = phone ?: tr("Số ẩn", "Unknown number")
        Column(Modifier.fillMaxSize().background(Fp.Bg)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                EmergencyHero(
                    kicker = tr("Số chưa lưu trong danh bạ", "Number not in contacts"),
                    headline = tr("Cuộc gọi từ $displayPhone", "Call from $displayPhone"),
                    why = tr(
                        "Công an, ngân hàng và người thân thật không bao giờ yêu cầu chuyển tiền hay đọc mã OTP qua cuộc gọi lạ.",
                        "Police, banks and real family never ask for transfers or OTP codes over unknown calls.",
                    ),
                    icon = FpIcons.PhoneOff,
                )
                Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    Text(tr("VIỆC NÊN LÀM", "NEXT STEPS"), style = FpType.Eyebrow, color = Fp.Danger)
                    StepLine(1, tr("Nếu người gọi tự xưng cơ quan chức năng hoặc hỏi tiền gấp, hãy kết thúc cuộc gọi trên màn hình điện thoại.", "End the call using your phone's red button if pressured."))
                    StepLine(2, tr("Mở Xác minh người thân để gọi lại theo số bạn đã lưu sẵn.", "Use Verify family to call back a saved number."))
                }
            }
            Foot {
                FpButton(
                    tr("Kiểm tra ngay", "Check now"),
                    onClick = {
                        Services.call.rejectRinging()
                        state.openAdaptiveVerify(
                            rawInput = "Cuộc gọi lạ từ $displayPhone",
                            scenarioOverride = VerificationScenario.GENERAL_SUSPICIOUS,
                            source = VerificationSource.CALL_ALERT,
                        )
                    },
                    tone = Tone.Danger,
                    icon = FpIcons.ShieldOk,
                    big = true,
                )
                FpButton(tr("Tôi quen người này (Đóng)", "I know this caller (Close)"), { state.go(Screen.Home) }, tone = Tone.DangerOutline)
            }
        }
        return
    }

    val answered = tr("Nút hỗ trợ hiển thị trong suốt cuộc gọi", "The help button stays on screen during the call")
    NightCall(tr("Cuộc gọi đến", "Incoming call"), phone ?: "0283 456 7890", tr("Không có trong danh bạ", "Not in contacts")) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 200.dp, start = 60.dp, end = 60.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SysCircle(FpIcons.PhoneOff, Fp.CallRed)
            SysCircle(FpIcons.Phone, Fp.CallGreen)
        }
        Sheet(tr("Số lạ", "Unknown")) {
            PanelTitle(tr("Cuộc gọi từ số chưa xác minh", "Call from an unverified number"))
            PanelBody(tr("Nếu người gọi tự xưng là công an, ngân hàng hoặc yêu cầu chuyển tiền, hãy từ chối và gọi cho người thân.",
                "If the caller claims to be police or a bank, or asks for money, decline and call family."))
            Stack {
                FpButton(tr("Từ chối và gọi người thân", "Decline and call family"), { state.call(CallSource.Call) }, tone = Tone.Danger, big = true, icon = FpIcons.PhoneOff)
                FpButton(tr("Nghe máy (Mô phỏng)", "Answer (Demo)"), { state.go(Screen.InCall); state.say(answered) }, tone = Tone.Outline)
            }
        }
    }
}

@Composable
internal fun SysCircle(icon: ImageVector, color: Color, size: Dp = 64.dp, alpha: Float = .5f) {
    Box(Modifier.size(size).alpha(alpha).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Fp.White, modifier = Modifier.size(size * .42f))
    }
}

@Composable
private fun BoxScope.Bubble(
    label: String,
    icon: ImageVector,
    top: Dp,
    align: Alignment = Alignment.TopEnd,
    onClick: () -> Unit,
) {
    val sidePadding = if (align == Alignment.TopStart) Modifier.padding(top = top, start = 12.dp) else Modifier.padding(top = top, end = 12.dp)
    Column(
        Modifier
            .align(align)
            .statusBarsPadding()
            .then(sidePadding)
            .width(120.dp)
            .semantics { contentDescription = label }
            .warmPress(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(72.dp).shadow(10.dp, CircleShape).background(Fp.Danger, CircleShape).border(3.dp, Fp.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Fp.White, modifier = Modifier.size(30.dp))
        }
        Text(
            label, style = FpType.Small.copy(fontWeight = FontWeight.Bold), color = Fp.Ink, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).background(Fp.White, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun InCallScreen(state: AppState) {
    if (!state.demoMode) {
        val callState by CallMonitor.state.collectAsState()
        val phone = state.args["phone"]?.takeIf { it.isNotBlank() } ?: callState?.phone ?: tr("Số lạ", "Unknown number")
        Column(Modifier.fillMaxSize().background(Fp.Bg)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                EmergencyHero(
                    kicker = tr("Đang nghe số lạ", "Unknown call active"),
                    headline = tr("Đang gọi với số $phone", "On call with $phone"),
                    why = tr(
                        "Không đọc mã OTP, không cài ứng dụng lạ và không chuyển tiền trong khi nghe máy.",
                        "Never share OTP codes, install unknown apps, or transfer money during this call.",
                    ),
                    icon = FpIcons.Phone,
                )
                Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    Text(tr("VIỆC NÊN LÀM", "NEXT STEPS"), style = FpType.Eyebrow, color = Fp.Danger)
                    StepLine(1, tr("Tắt cuộc gọi hiện tại trên màn hình điện thoại nếu thấy bị thúc ép.", "End the current call if you feel pressured."))
                    StepLine(2, tr("Gọi lại cho người thân theo số đã lưu để xác minh.", "Call back your saved family contact to confirm."))
                }
            }
            Foot {
                FpButton(
                    tr("Tắt cuộc gọi & kiểm tra ngay", "End call & check now"),
                    onClick = {
                        Services.call.endActive()
                        state.openAdaptiveVerify(
                            rawInput = "Đang nghe cuộc gọi từ số lạ $phone",
                            scenarioOverride = VerificationScenario.GENERAL_SUSPICIOUS,
                            source = VerificationSource.CALL_ALERT,
                        )
                    },
                    tone = Tone.Danger,
                    icon = FpIcons.ShieldOk,
                    big = true,
                )
                FpButton(tr("Đóng cảnh báo", "Dismiss alert"), { state.go(Screen.Home) }, tone = Tone.DangerOutline)
            }
        }
        return
    }

    var secs by remember { mutableIntStateOf(345) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++; if (secs == 349) state.go(Screen.Bank) } }
    val endLabel = tr("Ngắt máy và gọi người thân", "Hang up and call family")
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() } ?: "0283 456 7890"
    NightCall(tr("Đang gọi · số lạ", "On a call · unknown number"), phone, mmss(secs)) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 196.dp, start = 30.dp, end = 30.dp)) {
            val ctrls = listOf(
                FpIcons.Speaker to tr("Loa ngoài", "Speaker"), FpIcons.MicOff to tr("Tắt tiếng", "Mute"), FpIcons.Keypad to tr("Bàn phím", "Keypad"),
                FpIcons.Pause to tr("Giữ máy", "Hold"), FpIcons.Plus to tr("Thêm", "Add"), FpIcons.Video to "Video",
            )
            ctrls.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
                    row.forEach { (icon, label) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            SysCircle(icon, Fp.Night2, 60.dp, 1f)
                            Text(label, style = FpType.Small, color = Fp.NightSub, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = 18.dp), contentAlignment = Alignment.Center) { SysCircle(FpIcons.PhoneOff, Fp.CallRed, 72.dp, 1f) }
        }
        Bubble(endLabel, FpIcons.PhoneOff, top = 110.dp, align = Alignment.TopStart) { state.call(CallSource.Call) }
    }
}

@Composable
internal fun BoxScope.BankRiskCard(state: AppState, visible: Boolean, onDismiss: () -> Unit) {
    val endLabel = tr("Ngắt máy và gọi người thân", "Hang up and call family")
    AnimatedVisibility(visible, Modifier.matchParentSize(), enter = fadeIn(tween(300))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f)))
    }
    AnimatedVisibility(visible, Modifier.align(Alignment.TopCenter), enter = fadeIn() + slideInVertically(tween(450)) { -it }) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                .shadow(20.dp, RoundedCornerShape(18.dp))
                .background(Fp.Paper, RoundedCornerShape(18.dp))
                .padding(20.dp),
        ) {
            PanelHead(tr("Nguy cơ cao", "High risk"))
            PanelTitle(tr("Mở ứng dụng ngân hàng trong cuộc gọi với số lạ", "Banking app opened during a call with an unknown number"))
            PanelBody(tr("Cuộc gọi đã kéo dài gần 6 phút. Đối tượng lừa đảo thường yêu cầu nạn nhân mở ứng dụng ngân hàng để chuyển tiền.",
                "The call has lasted almost 6 minutes. Scammers often tell victims to open banking apps to transfer money."))
            Sent(tr("Đã gửi — chưa xác nhận xem cho Minh", "Sent — awaiting Minh's confirmation"))
            Stack {
                FpButton(endLabel, { state.call(CallSource.Call) }, tone = Tone.Danger, big = true, icon = FpIcons.PhoneOff)
                FpButton(tr("Tôi quen người này", "I know this caller"), onDismiss, tone = Tone.DangerOutline)
            }
        }
    }
}

@Composable
fun BlockedCallScreen(state: AppState) {
    var blocked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(1600); blocked = true }
    NightCall(
        if (blocked) tr("Cuộc gọi đã bị chặn", "Call blocked") else tr("Cuộc gọi đến", "Incoming call"),
        "0243 999 1234",
        if (blocked) tr("Số đã bị báo cáo lừa đảo", "Reported scam number") else tr("Không có trong danh bạ", "Not in contacts"),
    ) {
        if (!blocked) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 200.dp, start = 60.dp, end = 60.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                SysCircle(FpIcons.PhoneOff, Fp.CallRed, alpha = 1f)
                SysCircle(FpIcons.Phone, Fp.CallGreen, alpha = 1f)
            }
        } else {
            Sheet(tr("Đã chặn", "Blocked")) {
                PanelTitle(tr("Đã tự động chặn cuộc gọi lừa đảo", "Scam call blocked automatically"))
                PanelBody(tr("Số 0243 999 1234 nằm trong danh sách số bị báo cáo giả danh ngân hàng. Cuộc gọi đã được ngắt.",
                    "0243 999 1234 is flagged for bank impersonation. The call was ended."))
                Sent(tr("Đã ghi vào nhật ký và gửi tóm tắt cho Minh", "Logged and summary sent to Minh"))
                Stack {
                    FpButton(tr("Đã hiểu", "OK"), { state.go(Screen.Home) }, big = true)
                    FpButton(tr("Xem nhật ký", "View log"), { state.go(Screen.Activity) }, tone = Tone.Outline)
                }
            }
        }
    }
}

internal fun zaloAlertBody(
    isReal: Boolean,
    paired: Boolean,
    childName: String,
    vi: Boolean,
): String = when {
    !isReal -> if (vi) {
        "Đã gửi cảnh báo cho Minh. Ứng dụng không thể tự ngắt cuộc gọi Zalo, vui lòng thực hiện:"
    } else {
        "Minh has been alerted. The app cannot end Zalo calls by itself. Please:"
    }
    paired -> if (vi) {
        "Đã báo cho $childName qua Telegram. Ứng dụng không thể tự ngắt cuộc gọi Zalo, vui lòng thực hiện:"
    } else {
        "Notified $childName on Telegram. The app cannot end Zalo calls by itself. Please:"
    }
    else -> if (vi) {
        "Chưa kết nối với người thân nên chưa gửi được cảnh báo. Ứng dụng không thể tự ngắt cuộc gọi Zalo, vui lòng thực hiện:"
    } else {
        "Not connected to family, so the alert was not sent. The app cannot end Zalo calls by itself. Please:"
    }
}

@Composable
fun ZaloScreen(state: AppState) {
    val callLabel = tr("Gọi người thân", "Call family")
    val callerArg = state.args["caller"]?.takeIf { it.isNotBlank() }
    val isReal = callerArg != null && !state.demoMode
    val caller = callerArg ?: tr("Đại úy Nguyễn Văn T.", "Captain Nguyễn Văn T.")
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val childName = if (isReal) contacts.firstOrNull()?.name ?: tr("người thân", "family") else "Minh"

    if (isReal) {
        Column(Modifier.fillMaxSize().background(Fp.Bg)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                EmergencyHero(
                    kicker = tr("Cuộc gọi Zalo từ người lạ", "Stranger video call"),
                    headline = caller,
                    why = zaloAlertBody(isReal = true, paired = paired, childName = childName, vi = vi),
                    icon = FpIcons.Video,
                )
                Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    StepLine(1, tr("Bấm nút đỏ trên màn hình Zalo để kết thúc cuộc gọi.", "Press the red button on Zalo to end the call."), tone = TileTone.Danger)
                    StepLine(2, tr("Công an và ngân hàng KHÔNG làm việc qua gọi video.", "Police and banks NEVER conduct business over video calls."), tone = TileTone.Danger)
                }
            }
            Foot {
                FpButton(
                    tr("Kiểm tra ngay", "Check now"),
                    onClick = {
                        state.openAdaptiveVerify(
                            rawInput = "Cuộc gọi video Zalo từ $caller",
                            scenarioOverride = VerificationScenario.AUTHORITY_PRESSURE,
                            source = VerificationSource.CALL_ALERT,
                        )
                    },
                    tone = Tone.Danger,
                    big = true,
                    icon = FpIcons.ShieldOk,
                )
                FpButton(tr("Tôi quen người này (Đóng)", "I know this caller (Close)"), { state.go(Screen.Home) }, tone = Tone.DangerOutline)
            }
        }
        return
    }

    var secs by remember { mutableIntStateOf(130) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    NightCall(tr("Cuộc gọi video · Zalo", "Video call · Zalo"), caller, mmss(secs), titleSize = 26) {
        Bubble(callLabel, FpIcons.Phone, top = 160.dp) { state.call(CallSource.Zalo) }
        Sheet(tr("Nguy cơ cao", "High risk")) {
            PanelTitle(tr("Cuộc gọi video từ người lạ", "Video call from a stranger"))
            PanelBody(zaloAlertBody(isReal = false, paired = paired, childName = childName, vi = vi), color = Fp.Ink2)
            StepLine(1, tr("Bấm nút đỏ trên màn hình Zalo để kết thúc cuộc gọi.", "Press the red button on Zalo to end the call."))
            StepLine(2, tr("Gọi người thân để xác minh. Công an không làm việc qua gọi video.", "Call family to verify. Police do not use video calls."))
            Stack { FpButton(callLabel, { state.call(CallSource.Zalo) }, tone = Tone.Danger, big = true, icon = FpIcons.Phone) }
        }
    }
}

/* ======================= CALLING FAMILY ======================= */

private data class Kid(val name: String, val phone: String, val relation: String)

internal fun callingDoneLines(
    demoMode: Boolean,
    callSource: CallSource,
    paired: Boolean,
    firstName: String,
    callerPhoneArg: String?,
    vi: Boolean,
): List<String> {
    if (demoMode) {
        val callerPhone = callerPhoneArg?.takeIf { it.isNotBlank() } ?: "0283 456 7890"
        return when (callSource) {
            CallSource.Call -> listOf(
                if (vi) "Đã ngắt cuộc gọi từ số lạ" else "The unknown call was ended",
                if (vi) "Đã gửi cho $firstName: số $callerPhone, thời lượng 6 phút" else "Sent to $firstName: $callerPhone, 6-minute call",
                if (vi) "Đã chặn số này trong 24 giờ" else "This number is blocked for 24 hours",
            )
            CallSource.Ble -> listOf(
                if (vi) "Đã gửi cho $firstName: tín hiệu từ nút SOS" else "Sent to $firstName: SOS button pressed",
            )
            else -> emptyList()
        }
    }
    val notPairedMsg = if (vi) "Chưa kết nối với người thân nên chưa gửi được cảnh báo"
    else "Not connected to family, so the alert was not sent"
    return when (callSource) {
        CallSource.Call -> listOf(
            if (vi) "Đã ngắt cuộc gọi từ số lạ" else "The unknown call was ended",
            if (paired) {
                val phone = callerPhoneArg?.takeIf { it.isNotBlank() }
                if (phone != null) {
                    if (vi) "Đã báo cho $firstName qua Telegram: số $phone" else "Notified $firstName on Telegram: $phone"
                } else {
                    if (vi) "Đã báo cho $firstName qua Telegram" else "Notified $firstName on Telegram"
                }
            } else {
                notPairedMsg
            },
            if (vi) "Đã chặn số này trong 24 giờ" else "This number is blocked for 24 hours",
        )
        CallSource.Ble -> listOf(
            if (paired) {
                if (vi) "Đã báo cho $firstName qua Telegram: tín hiệu từ nút SOS" else "Notified $firstName on Telegram: SOS button pressed"
            } else {
                notPairedMsg
            },
        )
        else -> emptyList()
    }
}

@Composable
fun CallingScreen(state: AppState) {
    val contacts by FamilyStore.contacts.collectAsState()
    val realCallState by CallMonitor.state.collectAsState()

    val kids = remember(contacts, state.demoMode) {
        when {
            state.demoMode -> listOf(
                Kid("Minh", "0912 345 678", "Con trai"),
                Kid("Lan", "0987 654 321", "Con gái"),
            )
            else -> contacts.map { Kid(name = it.name, phone = it.phone, relation = it.relation) }
        }
    }
    var who by remember { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(20) }
    var talking by remember { mutableStateOf(false) }
    var talk by remember { mutableIntStateOf(0) }

    LaunchedEffect(kids.size, state.demoMode) {
        if (kids.isEmpty()) return@LaunchedEffect
        who = 0; left = 20; talking = false; talk = 0
        while (true) {
            delay(1000)
            if (state.demoMode) {
                if (talking) { talk++; continue }
                left--
                if (left <= 0) {
                    if (who + 1 < kids.size) { who++; left = 20 } else { state.go(Screen.DontPay); return@LaunchedEffect }
                }
                if (who == 0 && left == 14) talking = true
            } else {
                val activeNow = realCallState?.active == true
                if (activeNow) { talking = true; talk++ }
                else if (left > 0) left--
                else if (who + 1 < kids.size) { who++; left = 20 }
            }
        }
    }

    val firstName = kids.firstOrNull()?.name ?: tr("người thân", "family")
    val callerArg = state.args["phone"]?.takeIf { it.isNotBlank() }
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val done = callingDoneLines(state.demoMode, state.callSource, paired, firstName, callerArg, vi)

    val bgColor = if (state.callSource == CallSource.Home) Fp.Brand else Fp.Danger
    val cardColor = if (state.callSource == CallSource.Home) Fp.BrandDark else Fp.DangerDark

    Column(Modifier.fillMaxSize().background(bgColor).statusBarsPadding().navigationBarsPadding()) {
        Text(
            if (state.callSource == CallSource.Home) tr("Gọi xác minh người thân", "Family verification call")
            else tr("Cuộc gọi hỗ trợ khẩn cấp", "Emergency support call"),
            style = FpType.Eyebrow,
            color = Fp.White.copy(alpha = .85f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (kids.isEmpty()) {
                    PulsePortrait(name = "", relation = "", animate = false)
                    Text(tr("Chưa có số người thân", "No family contact"), style = FpType.Display, color = Fp.White, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp))
                } else {
                    val idx = who.coerceIn(0, kids.lastIndex)
                    val kid = kids[idx]
                    val role = if (state.demoMode) (if (idx == 0) tr("Con trai", "Son") else tr("Con gái", "Daughter"))
                    else kid.relation.ifBlank { tr("Người thân", "Family") }
                    PulsePortrait(name = kid.name, relation = role, animate = !talking)
                    Text(
                        if (talking) tr("Đã kết nối với ${kid.name}", "Connected to ${kid.name}") else tr("Đang gọi ${kid.name}", "Calling ${kid.name}"),
                        style = FpType.Display,
                        color = Fp.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
                    )
                    Text(
                        if (talking) mmss(talk) else "$role · ${formatPhoneDigits(kid.phone)}",
                        style = FpType.Body.copy(fontFeatureSettings = "tnum"),
                        color = Fp.White.copy(alpha = .88f),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    val nextName = kids.getOrNull(idx + 1)?.name
                    val retryMsg = if (nextName != null) tr("Tự động gọi $nextName sau $left\u00A0giây nếu không nghe máy", "Calling $nextName in $left seconds if no answer")
                    else tr("Đang kết nối tới ${kid.name}…", "Connecting to ${kid.name}…")
                    Text(
                        retryMsg,
                        style = FpType.Label.copy(fontFeatureSettings = "tnum", lineBreak = LineBreak.Heading),
                        color = Fp.White.copy(alpha = .85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp).alpha(if (talking) 0f else 1f),
                    )
                }
                if (done.isNotEmpty()) {
                    Column(
                        Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp).fillMaxWidth().background(cardColor, RoundedCornerShape(16.dp)).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        done.forEach { line ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(FpIcons.Check, null, tint = Fp.White, modifier = Modifier.padding(top = 2.dp).size(19.dp))
                                Text(line, style = FpType.Label, color = Fp.White)
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp, top = 12.dp)) {
            if (kids.isEmpty()) {
                FpButton(tr("Thêm người thân ngay", "Add family contact"), { state.go(Screen.Family) }, tone = Tone.OnRed, icon = FpIcons.Plus, big = true)
            } else {
                FpButton(
                    if (talking) tr("Kết thúc", "End call") else tr("Dừng gọi", "Stop calling"),
                    {
                        if (state.demoMode) state.go(if (talking) Screen.Home else Screen.DontPay) else state.cancelCall()
                    },
                    tone = Tone.OnRed,
                    icon = FpIcons.PhoneOff,
                    big = true,
                )
            }
        }
    }
}

@Composable
private fun PulsePortrait(name: String, relation: String, animate: Boolean, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "pulse")
    val p by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "p")
    Box(modifier.size(164.dp), contentAlignment = Alignment.Center) {
        if (animate) Box(Modifier.size(112.dp).scale(1f + .42f * p).alpha(.35f * (1f - p)).background(Fp.White, CircleShape))
        FamilyPortrait(name = name, relation = relation, size = 112.dp, onDark = true)
    }
}

/* ======================= FULL-PAGE RESULTS ======================= */

internal fun dontPaySubtitle(
    phone: String?,
    firstContactName: String?,
    vi: Boolean,
    demoMode: Boolean = false,
): String {
    val contact = firstContactName?.trim()?.takeIf { it.isNotEmpty() }
    if (phone == null) {
        if (demoMode) {
            return if (vi) "Minh sẽ gọi lại ngay. Số 0283 456 7890 đã bị chặn trong 24 giờ."
            else "Minh will call back shortly. 0283 456 7890 is blocked for 24 hours."
        }
        return if (contact != null) {
            if (vi) "Đã gọi cho $contact. Luôn kiểm tra kỹ với người thân trước khi chuyển tiền."
            else "Called $contact. Always confirm with family before transferring money."
        } else {
            if (vi) "Luôn kiểm tra kỹ với người thân trước khi chuyển tiền."
            else "Always confirm with family before transferring money."
        }
    }
    return if (contact != null) {
        if (vi) "Đã gọi cho $contact. Số $phone đã bị chặn trong 24 giờ."
        else "Called $contact. $phone is blocked for 24 hours."
    } else {
        if (vi) "Số $phone đã bị chặn trong 24 giờ."
        else "$phone is blocked for 24 hours."
    }
}

@Composable
fun DontPayScreen(state: AppState) {
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() }
    val contacts by FamilyStore.contacts.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val subtitle = dontPaySubtitle(phone, contacts.firstOrNull()?.name, vi, state.demoMode)
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(22.dp))
            Text(tr("AN TOÀN TÀI CHÍNH", "STAY SAFE"), style = FpType.Eyebrow, color = Fp.Brand)
            Text(tr("Không chuyển tiền", "Do not send money"), style = FpType.Hero, color = Fp.Ink, modifier = Modifier.padding(top = 6.dp))
            Text(subtitle, style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 8.dp))

            Spacer(Modifier.height(24.dp))
            Text(tr("CẦN GHI NHỚ", "REMEMBER"), style = FpType.Eyebrow, color = Fp.Ink2)
            Spacer(Modifier.height(8.dp))
            Divider()
            EditorialRow(tr("Công an và ngân hàng không yêu cầu chuyển tiền qua điện thoại", "Police and banks never ask for transfers by phone"), icon = FpIcons.Bank)
            EditorialRow(tr("Không cung cấp mã OTP cho bất kỳ ai", "Never give your OTP to anyone"), icon = FpIcons.Key)
            EditorialRow(tr("Không cài ứng dụng theo hướng dẫn của người lạ", "Never install apps a stranger tells you to"), icon = FpIcons.Package, divider = false)
            Spacer(Modifier.height(20.dp))
        }
        Foot {
            FpButton(tr("Về trang chủ", "Back to home"), { state.go(Screen.Home) }, big = true)
            FpButton(
                tr("Tôi đã chuyển tiền", "I already sent money"),
                {
                    state.args = mapOf("reported" to "1")
                    state.go(Screen.Lost)
                },
                tone = Tone.DangerOutline,
            )
        }
    }
}

internal data class AlertNotificationRow(
    val text: String,
    val tone: TileTone,
    val icon: ImageVector,
)

internal fun linkBlockedRowState(
    isReal: Boolean,
    paired: Boolean,
    childName: String,
    vi: Boolean,
): AlertNotificationRow = when {
    !isReal -> AlertNotificationRow(
        text = if (vi) "Đã gửi thông báo cho Minh lúc 09:12" else "Minh was notified at 09:12",
        tone = TileTone.Info,
        icon = FpIcons.Send,
    )
    paired -> AlertNotificationRow(
        text = if (vi) "Đã báo cho $childName qua Telegram" else "Notified $childName on Telegram",
        tone = TileTone.Ok,
        icon = FpIcons.Send,
    )
    else -> AlertNotificationRow(
        text = if (vi) "Chưa kết nối với người thân nên chưa gửi được cảnh báo" else "Not connected to family, so the alert was not sent",
        tone = TileTone.Warn,
        icon = FpIcons.Alert,
    )
}

@Composable
fun LinkBlockedScreen(state: AppState) {
    val isMsgScam = state.args["kind"] == "msg"
    val appName = state.args["app"]?.takeIf { it.isNotBlank() }
    val domain = state.args["domain"]?.takeIf { it.isNotBlank() }
    val urlArg = state.args["url"]?.takeIf { it.isNotBlank() }
    val reasonsArg = state.args["reasons"]?.takeIf { it.isNotBlank() }
    val isReal = (domain != null || isMsgScam) && !state.demoMode
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val childName = contacts.firstOrNull()?.name ?: tr("người thân", "family")
    val urlText = urlArg ?: domain ?: "vneid-gov.com/xac-thuc"

    val headlineText = if (isMsgScam) tr("Tin nhắn có dấu hiệu rủi ro", "Message shows scam signs")
    else tr("Đã chặn trang web nghi giả mạo", "Blocked suspicious website")
    val whyText = when {
        isMsgScam && appName != null -> tr(
            "Tin nhắn trong $appName có dấu hiệu giả danh để lấy mật khẩu hoặc mã OTP. Không bấm vào đường dẫn.",
            "A message in $appName shows phishing signs. Do not open any links.",
        )
        isMsgScam -> tr("Đường dẫn này giả danh để đánh cắp mật khẩu hoặc mã OTP. Tuyệt đối không bấm vào.", "Disguised link to steal passwords or OTP.")
        domain != null -> tr("Trang $domain bị chặn vì nằm trong danh sách cảnh báo giả mạo.", "$domain was blocked because it is on the scam list.")
        else -> tr("Trang này giả mạo VNeID để đánh cắp mật khẩu và mã OTP.", "Impersonates VNeID to steal passwords and OTP.")
    }
    val reasonLabels = remember(reasonsArg, vi) {
        reasonsArg?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct()?.take(3)?.map { scamReasonLabel(it, vi) }.orEmpty()
    }
    val rowState = linkBlockedRowState(isReal = isReal, paired = paired, childName = childName, vi = vi)

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            EmergencyHero(
                kicker = tr("Cần dừng lại kiểm tra", "Stop and verify"),
                headline = headlineText,
                why = whyText,
                icon = if (isMsgScam) FpIcons.Message else FpIcons.Unlink,
            )

            Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                if (urlArg != null || domain != null || state.demoMode) {
                    Text(urlText, style = FpType.Label.copy(textDecoration = TextDecoration.LineThrough), color = Fp.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(14.dp))
                }
                if (reasonLabels.isNotEmpty()) {
                    Text(tr("DẤU HIỆU PHÁT HIỆN", "SIGNS DETECTED"), style = FpType.Eyebrow, color = Fp.Ink2)
                    Spacer(Modifier.height(8.dp))
                    Divider()
                    reasonLabels.forEachIndexed { idx, reason -> StepLine(idx + 1, reason, tone = TileTone.Danger) }
                    Spacer(Modifier.height(18.dp))
                }
                Text(tr("VIỆC NÊN LÀM", "WHAT TO DO NOW"), style = FpType.Eyebrow, color = Fp.Danger)
                Text(
                    tr("Không bấm vào đường dẫn và không cung cấp thông tin cá nhân. Hãy gọi cho người thân bằng số đã lưu.", "Do not open any links. Call a saved family contact."),
                    style = FpType.Body,
                    color = Fp.Ink,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(16.dp))
                Divider()
                EditorialRow(
                    title = rowState.text,
                    icon = rowState.icon,
                    iconTint = if (rowState.tone == TileTone.Ok || rowState.tone == TileTone.Info) Fp.Brand else Fp.Warn,
                    divider = false,
                )
            }
        }
        Foot {
            FpButton(
                tr("Kiểm tra ngay", "Check now"),
                onClick = {
                    state.openAdaptiveVerify(
                        rawInput = "$headlineText: $urlText ${reasonLabels.joinToString(" ")}",
                        source = VerificationSource.URL_CHECK,
                    )
                },
                tone = Tone.Danger,
                icon = FpIcons.ShieldOk,
                big = true,
            )
            FpButton(tr("Đóng cảnh báo", "Dismiss alert"), { state.go(Screen.Home) }, tone = Tone.DangerOutline)
        }
    }
}

internal data class ApkPermissionRow(
    val reason: String,
    val titleVi: String,
    val titleEn: String,
    val subVi: String,
    val subEn: String,
)

private val APK_PERMISSION_ROWS = listOf(
    ApkPermissionRow("SMS", "Đọc tin nhắn SMS", "Read SMS messages", "Có thể đọc mã OTP", "Can read OTP codes"),
    ApkPermissionRow("hiển thị đè", "Hiển thị trên ứng dụng khác", "Display over other apps", "Có thể che màn hình ngân hàng", "Can cover banking screens"),
    ApkPermissionRow("trợ năng", "Trợ năng", "Accessibility", "Có thể điều khiển điện thoại", "Can control the phone"),
    ApkPermissionRow("quản trị thiết bị", "Quản trị thiết bị", "Device admin", "Có thể khoá máy, khó gỡ cài đặt", "Can lock the phone, hard to uninstall"),
)

private val APK_PERMISSION_ROWS_BY_REASON = APK_PERMISSION_ROWS.associateBy { it.reason }
private val DEFAULT_APK_PERMISSION_ROWS = APK_PERMISSION_ROWS.take(3)

internal fun selectApkPermissionRows(reasonsArg: String?): List<ApkPermissionRow> {
    if (reasonsArg.isNullOrBlank()) return DEFAULT_APK_PERMISSION_ROWS
    val matched = reasonsArg.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().mapNotNull { APK_PERMISSION_ROWS_BY_REASON[it] }
    return matched.ifEmpty { DEFAULT_APK_PERMISSION_ROWS }
}

private fun apkPermissionIcon(reason: String): ImageVector = when (reason) {
    "SMS" -> FpIcons.Message
    "hiển thị đè" -> FpIcons.Layers
    "trợ năng" -> FpIcons.Hand
    "quản trị thiết bị" -> FpIcons.Lock
    else -> FpIcons.Alert
}

internal fun apkAlertNote(
    isReal: Boolean,
    paired: Boolean,
    childName: String,
    vi: Boolean,
): String = when {
    !isReal -> if (vi) "Đã gửi cảnh báo cho Minh. Không mở ứng dụng này trước khi gỡ cài đặt."
    else "Minh has been alerted. Do not open this app before removing it."
    paired -> if (vi) "Đã báo cho $childName qua Telegram. Không mở ứng dụng này trước khi gỡ cài đặt."
    else "Notified $childName on Telegram. Do not open this app before removing it."
    else -> if (vi) "Chưa kết nối với người thân nên chưa gửi được cảnh báo. Không mở ứng dụng này trước khi gỡ cài đặt."
    else "Not connected to family, so the alert was not sent. Do not open this app before removing it."
}

@Composable
fun ApkScreen(state: AppState) {
    val ctx = LocalContext.current
    val appName = state.args["name"]?.takeIf { it.isNotBlank() }
    val pkg = state.args["pkg"]?.takeIf { it.isNotBlank() }
    val isReal = (appName != null || pkg != null) && !state.demoMode
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val childName = if (isReal) contacts.firstOrNull()?.name ?: tr("người thân", "family") else "Minh"
    val displayTitle = appName ?: pkg ?: tr("VNeID Cập nhật", "VNeID Update")
    val displaySub = when {
        appName != null && pkg != null -> "$pkg · ${tr("Không phải CH Play", "Not Google Play")}"
        appName != null || pkg != null -> tr("Cài từ ngoài CH Play", "Installed outside Google Play")
        else -> tr("Nguồn: tin nhắn, không phải CH Play", "Source: messaging link, not Google Play")
    }
    val permRows = remember(state.args["reasons"]) { selectApkPermissionRows(state.args["reasons"]) }
    val removedDemo = tr("Đã mô phỏng gỡ ứng dụng", "Simulated uninstall")
    val uninstallFallbackMsg = tr("Mở danh sách ứng dụng để gỡ thủ công", "Open App info to uninstall manually")

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            EmergencyHero(
                kicker = tr("Ứng dụng nguy hiểm", "Harmful app"),
                headline = displayTitle,
                why = "$displaySub — ${apkAlertNote(isReal = isReal, paired = paired, childName = childName, vi = vi)}",
                icon = FpIcons.Package,
            )

            Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                Text(tr("QUYỀN ỨNG DỤNG ĐANG YÊU CẦU", "RISKY PERMISSIONS REQUESTED"), style = FpType.Eyebrow, color = Fp.Ink2)
                Spacer(Modifier.height(8.dp))
                Divider()
                permRows.forEachIndexed { index, row ->
                    EditorialRow(
                        title = tr(row.titleVi, row.titleEn),
                        sub = tr(row.subVi, row.subEn),
                        icon = apkPermissionIcon(row.reason),
                        iconTint = Fp.Danger,
                        divider = index < permRows.lastIndex,
                    )
                }
            }
        }
        Foot {
            FpButton(
                tr("Gỡ cài đặt ngay", "Uninstall now"),
                onClick = {
                    if (state.demoMode || pkg == null) {
                        state.go(Screen.Home); state.say(removedDemo)
                    } else {
                        val deleteIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        if (!runCatching { ctx.startActivity(deleteIntent) }.isSuccess) {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            state.say(uninstallFallbackMsg)
                        }
                    }
                },
                tone = Tone.Danger,
                icon = FpIcons.Trash,
                big = true,
            )
            FpButton(
                tr("Kiểm tra ngay", "Check now"),
                onClick = {
                    state.openAdaptiveVerify(
                        rawInput = "Yêu cầu cài ứng dụng lạ ngoài CH Play: $displayTitle ($displaySub)",
                        scenarioOverride = VerificationScenario.EXTERNAL_APP_INSTALL,
                        source = VerificationSource.APK_ALERT,
                    )
                },
                tone = Tone.DangerOutline,
                icon = FpIcons.ShieldOk,
            )
        }
    }
}

/* ======================= S09: INCIDENT STEPPER (WORKS OFFLINE) ======================= */

internal fun lostMoneyNote(
    reported: Boolean,
    paired: Boolean,
    firstContactName: String?,
    vi: Boolean,
): String {
    val base = if (vi) "Giữ lại tin nhắn, số điện thoại và biên lai chuyển khoản làm bằng chứng."
    else "Keep the messages, phone numbers and transfer receipts as evidence."
    if (!reported) return base
    val extra = if (paired) {
        val name = firstContactName?.trim()?.takeIf { it.isNotEmpty() } ?: if (vi) "người thân" else "your family"
        if (vi) " Đã báo cho $name qua Telegram." else " Notified $name on Telegram."
    } else {
        if (vi) " Chưa kết nối với người thân nên chưa gửi được cảnh báo." else " Not connected to family, so the alert was not sent."
    }
    return base + extra
}

private data class IncidentStepData(
    val titleVi: String,
    val titleEn: String,
    val bulletsVi: List<String>,
    val bulletsEn: List<String>,
    val actionLabelVi: String,
    val actionLabelEn: String,
    val onAction: () -> Unit,
)

@Composable
fun LostMoneyScreen(state: AppState) {
    val ctx = LocalContext.current
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val reported = state.args["reported"] == "1"
    var mode by remember { mutableIntStateOf(0) } // 0 = Đã chuyển tiền, 1 = Đã cài ứng dụng lạ
    var stepIndex by remember(mode) { mutableIntStateOf(0) }
    var bankDialogOpen by remember { mutableStateOf(false) }
    var sentEvent by remember { mutableStateOf(false) }

    LaunchedEffect(reported) {
        if (reported && !state.demoMode && !sentEvent) {
            sentEvent = true
            EventBus.report(event(type = EventType.MONEY_LOST, severity = Severity.DANGER, title = "Báo đã lỡ chuyển tiền"))
        }
    }

    fun openDialer(uri: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    val firstContact = contacts.firstOrNull()

    val moneySteps = listOf(
        IncidentStepData(
            titleVi = "Gọi tổng đài ngân hàng của bạn",
            titleEn = "Call your bank hotline",
            bulletsVi = listOf(
                "Chọn đúng ngân hàng của bạn để mở trình quay số tới tổng đài chính thức.",
                "Thông báo vừa có giao dịch nghi lừa đảo và làm theo hướng dẫn của nhân viên ngân hàng.",
                "Ứng dụng không tự khóa được tài khoản; bạn cần gọi trực tiếp cho ngân hàng.",
            ),
            bulletsEn = listOf(
                "Pick your bank to open its official hotline in your dialer.",
                "Report the suspected scam transfer to bank support immediately.",
                "FamilyProtect cannot freeze accounts itself — speak with your bank directly.",
            ),
            actionLabelVi = "Chọn ngân hàng để gọi",
            actionLabelEn = "Pick bank hotline",
            onAction = { bankDialogOpen = true },
        ),
        IncidentStepData(
            titleVi = "Gọi người thân tin cậy hỗ trợ cùng xử lý",
            titleEn = "Call a trusted relative for help",
            bulletsVi = listOf(
                "Kể lại rõ vừa chuyển tiền cho số tài khoản nào, lúc mấy giờ.",
                "Nhờ người thân cùng theo dõi và hỗ trợ đi trình báo nếu cần.",
            ),
            bulletsEn = listOf(
                "Share the recipient account number and time of transfer.",
                "Ask your relative to help monitor and accompany you to report.",
            ),
            actionLabelVi = if (firstContact != null) "Gọi cho ${firstContact.name}" else "Mở danh sách tin cậy",
            actionLabelEn = if (firstContact != null) "Call ${firstContact.name}" else "Open trusted list",
            onAction = { if (firstContact != null) state.go(Screen.Verify) else state.go(Screen.Family) },
        ),
        IncidentStepData(
            titleVi = "Giữ bằng chứng và trình báo công an / 113",
            titleEn = "Keep evidence and report to police / 113",
            bulletsVi = listOf(
                lostMoneyNote(reported = reported, paired = paired, firstContactName = firstContact?.name, vi = true),
                "Không xóa cuộc trò chuyện hay lịch sử cuộc gọi liên quan.",
            ),
            bulletsEn = listOf(
                lostMoneyNote(reported = reported, paired = paired, firstContactName = firstContact?.name, vi = false),
                "Do not delete related chat threads or call logs.",
            ),
            actionLabelVi = "Mở trình quay số 113",
            actionLabelEn = "Dial emergency 113",
            onAction = { openDialer(BankHotlines.policeDialUri) },
        ),
    )

    val appSteps = listOf(
        IncidentStepData(
            titleVi = "Tắt Wi-Fi và dữ liệu di động 4G/5G",
            titleEn = "Turn off Wi-Fi and 4G/5G data",
            bulletsVi = listOf(
                "Ngắt kết nối Internet để ngăn ứng dụng lạ thao tác từ xa.",
                "KHÔNG bật Chế độ máy bay để vẫn gọi được cho ngân hàng, người thân và 113.",
                "Nếu nghi máy đang bị điều khiển, hãy dùng một điện thoại khác đáng tin cậy để gọi hỗ trợ.",
            ),
            bulletsEn = listOf(
                "Cut Internet access so suspicious apps cannot act remotely.",
                "DO NOT turn on Airplane mode so voice calls to banks and 113 still work.",
                "If you suspect remote control, use another trusted phone to call for help.",
            ),
            actionLabelVi = "Mở cài đặt Wi-Fi / Mạng",
            actionLabelEn = "Open network settings",
            onAction = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
        ),
        IncidentStepData(
            titleVi = "Không mở ngân hàng — Gọi người thân hoặc ngân hàng",
            titleEn = "Do not open banking — Call family or bank",
            bulletsVi = listOf(
                "Tuyệt đối không mở ứng dụng ngân hàng hay nhập mật khẩu trên máy đang nghi nhiễm.",
                "Nếu đã lỡ lộ thông tin, gọi tổng đài ngân hàng hoặc dùng máy người thân để báo khóa dịch vụ.",
            ),
            bulletsEn = listOf(
                "Do not open banking apps or enter passwords on the suspected device.",
                "If credentials were exposed, call your bank from this voice line or a relative's phone.",
            ),
            actionLabelVi = "Chọn ngân hàng để gọi",
            actionLabelEn = "Pick bank hotline",
            onAction = { bankDialogOpen = true },
        ),
        IncidentStepData(
            titleVi = "Gỡ ứng dụng lạ và tắt quyền Trợ năng",
            titleEn = "Remove unknown app & Accessibility",
            bulletsVi = listOf(
                "Mở phần Ứng dụng trong Cài đặt để tìm và gỡ ứng dụng vừa cài từ ngoài CH Play.",
                "Nếu không tự gỡ được, gọi người thân hỗ trợ trực tiếp.",
            ),
            bulletsEn = listOf(
                "Open Android App settings to remove unfamiliar apps installed outside Google Play.",
                "If it refuses to uninstall, call family for direct assistance.",
            ),
            actionLabelVi = "Mở danh sách ứng dụng",
            actionLabelEn = "Open App settings",
            onAction = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
        ),
    )

    val steps = if (mode == 0) moneySteps else appSteps
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Tôi đã gặp sự cố", "Incident response"), onBack = { state.back() })
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(
                tr("Chọn tình huống đang gặp — phần hướng dẫn dùng được ngay cả khi mất Internet.", "Pick your situation — this guide works completely offline."),
                style = FpType.Label,
                color = Fp.Ink2,
            )

            // Situation Switcher
            Row(
                Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .background(Fp.BgDeep, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    tr("Đã chuyển tiền", "Sent money"),
                    tr("Đã cài ứng dụng lạ", "Installed strange app"),
                ).forEachIndexed { idx, label ->
                    val selected = mode == idx
                    val bg by animateColorAsState(if (selected) Fp.Paper else Color.Transparent, tween(180), label = "incBg")
                    val fg by animateColorAsState(if (selected) Fp.Brand else Fp.Ink2, tween(180), label = "incFg")
                    Box(
                        Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg)
                            .warmPress(onClick = { mode = idx }, role = Role.Tab)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = FpType.Label.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Focused current step (1 step at a time, max 3 short bullets)
            AnimatedContent(
                targetState = stepIndex,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "incStep",
            ) { idx ->
                val st = steps[idx.coerceIn(0, steps.lastIndex)]
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Fp.Paper)
                        .border(1.dp, Fp.Line, RoundedCornerShape(20.dp))
                        .padding(20.dp),
                ) {
                    Text(
                        tr("BƯỚC ${idx + 1} / ${steps.size}", "STEP ${idx + 1} OF ${steps.size}"),
                        style = FpType.Eyebrow.copy(fontFeatureSettings = "tnum"),
                        color = Fp.Danger,
                    )
                    Text(
                        tr(st.titleVi, st.titleEn),
                        style = FpType.Display.copy(fontSize = 22.sp, lineHeight = 29.sp),
                        color = Fp.Ink,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    val bullets = if (vi) st.bulletsVi else st.bulletsEn
                    bullets.take(3).forEachIndexed { bIdx, line ->
                        StepLine(bIdx + 1, line)
                    }
                    Spacer(Modifier.height(18.dp))
                    FpButton(
                        text = tr(st.actionLabelVi, st.actionLabelEn),
                        onClick = st.onAction,
                        tone = if (idx == 0 && mode == 0) Tone.Danger else Tone.Primary,
                        big = true,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (stepIndex > 0) {
                    Box(Modifier.weight(1f)) {
                        FpButton(tr("Bước trước", "Previous step"), { stepIndex-- }, tone = Tone.Neutral)
                    }
                }
                if (stepIndex < steps.lastIndex) {
                    Box(Modifier.weight(1f)) {
                        FpButton(tr("Bước tiếp theo", "Next step"), { stepIndex++ }, tone = Tone.Outline)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (bankDialogOpen) {
        BankHotlineDialog(
            onPick = { bank ->
                bankDialogOpen = false
                openDialer(bank.dialUri)
            },
            onDismiss = { bankDialogOpen = false },
        )
    }
}

@Composable
private fun BankHotlineDialog(
    onPick: (com.example.familyprotect.core.BankHotline) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Fp.Paper,
        title = { Text(tr("Chọn ngân hàng của bạn", "Pick your bank"), style = FpType.Headline) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                BankHotlines.all.forEachIndexed { index, bank ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(CardShape)
                            .warmPress(onClick = { onPick(bank) })
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(bank.name, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold))
                            Text(bank.display, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
                        }
                        Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(20.dp))
                    }
                    if (index < BankHotlines.all.lastIndex) Divider()
                }
                Text(
                    tr("Ngân hàng khác: gọi số in ở mặt sau thẻ ATM.", "Other banks: call the number printed on the back of your card."),
                    style = FpType.Label,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(tr("Đóng", "Close"), style = FpType.Button, color = Fp.Brand)
            }
        },
    )
}
