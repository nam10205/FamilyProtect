package com.example.familyprotect.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.BankHotlines
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

private fun mmss(s: Int) = "%02d:%02d".format(s / 60, s % 60)

/* ======================= CONSENT ======================= */

@Composable
fun ConsentScreen(state: AppState) {
    val thanks = tr("Đã kích hoạt bảo vệ", "Protection is on")
    val savedOwner by FamilyStore.ownerNameFlow.collectAsState()
    var ownerInput by remember(savedOwner) { mutableStateOf(savedOwner) }
    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()) {
            Column(Modifier.fillMaxWidth().padding(top = 36.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppMark(72.dp)
                Text("FamilyProtect", style = FpType.Headline.copy(fontSize = 26.sp, lineHeight = 32.sp), modifier = Modifier.padding(top = 14.dp))
                Text(
                    tr("Phòng chống lừa đảo qua điện thoại cho người cao tuổi", "Phone scam protection for older adults"),
                    style = FpType.Body, color = Fp.Ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
                )
            }
            SectionHeader(tr("Ứng dụng sẽ", "This app will"))
            FpCard(padding = 0.dp) {
                ListRow(tr("Chặn trang web và tin nhắn lừa đảo", "Block scam websites and messages"), icon = FpIcons.Unlink)
                ListRow(tr("Cảnh báo cuộc gọi từ số lạ", "Warn about calls from unknown numbers"), icon = FpIcons.PhoneOff)
                ListRow(tr("Gọi người thân bằng một nút bấm", "Call family with one button"), icon = FpIcons.Phone)
                ListRow(tr("Chỉ chia sẻ cảnh báo, không chia sẻ tin nhắn", "Share alerts only, never messages"), icon = FpIcons.EyeOff, divider = false)
            }
            Note(
                tr("Ứng dụng được người thân cài đặt cho chủ thiết bị. Dữ liệu được xử lý theo Luật Bảo vệ dữ liệu cá nhân. Chủ thiết bị có thể tắt bảo vệ bất cứ lúc nào trong Cài đặt.",
                    "Installed by family for the phone owner. Data is processed under Vietnam's Personal Data Protection Law. The owner can turn protection off at any time in Settings."),
            )
            PartnerStrip(Modifier.padding(top = 24.dp, bottom = 20.dp))
        }
        Foot {
            OutlinedTextField(
                value = ownerInput,
                onValueChange = { ownerInput = it },
                singleLine = true,
                textStyle = FpType.Body,
                placeholder = {
                    Text(
                        tr("Tên của bố/mẹ (không bắt buộc)", "Owner's name (optional)"),
                        style = FpType.Body,
                        color = Fp.Ink3,
                    )
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            FpButton(
                tr("Đồng ý và kích hoạt", "Agree and turn on"),
                {
                    FamilyStore.ownerName = ownerInput
                    state.agree()
                    state.say(thanks)
                },
                big = true,
            )
            FpButton(
                tr("Xem phạm vi chia sẻ", "See what is shared"),
                {
                    FamilyStore.ownerName = ownerInput
                    state.agree()
                    state.go(Screen.Family)
                },
                tone = Tone.Outline,
            )
        }
    }
}

/* ======================= CALL OVERLAYS ======================= */
// These stand in for the phone's own call screen, with the FamilyProtect panel drawn on top.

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
                .shadow(24.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Fp.White, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp),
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
            level, style = FpType.Small.copy(fontWeight = FontWeight.Bold), color = Fp.Brand,
            modifier = Modifier.background(Fp.BrandTint, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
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
        Icon(FpIcons.Send, null, tint = Fp.Ok, modifier = Modifier.size(18.dp))
        Text(text, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ok)
    }
}

@Composable
fun IncomingScreen(state: AppState) {
    val answered = tr("Nút ngắt máy khẩn cấp hiển thị trong suốt cuộc gọi", "The emergency hang-up button stays on screen during the call")
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() } ?: "0283 456 7890"
    NightCall(tr("Cuộc gọi đến", "Incoming call"), phone, tr("Không có trong danh bạ", "Not in contacts")) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 200.dp, start = 60.dp, end = 60.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SysCircle(FpIcons.PhoneOff, Fp.CallRed)
            SysCircle(FpIcons.Phone, Fp.CallGreen)
        }
        Sheet(tr("Số lạ", "Unknown")) {
            PanelTitle(tr("Cuộc gọi từ số chưa xác minh", "Call from an unverified number"))
            PanelBody(tr("Nếu người gọi tự xưng là công an, ngân hàng hoặc yêu cầu chuyển tiền, hãy từ chối và gọi cho người thân.",
                "If the caller claims to be the police or a bank, or asks for money, decline and call your family."))
            Stack {
                FpButton(tr("Từ chối và gọi người thân", "Decline and call family"), { state.call(CallSource.Call) }, big = true, icon = FpIcons.PhoneOff)
                FpButton(tr("Nghe máy", "Answer"), { state.go(Screen.InCall); state.say(answered) }, tone = Tone.Outline)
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

/** Floating button FamilyProtect keeps on top of any call. */
@Composable
private fun BoxScope.Bubble(
    label: String,
    icon: ImageVector,
    top: Dp,
    align: Alignment = Alignment.TopEnd,
    onClick: () -> Unit,
) {
    val sidePadding = if (align == Alignment.TopStart) {
        Modifier.padding(top = top, start = 12.dp)
    } else {
        Modifier.padding(top = top, end = 12.dp)
    }
    Column(
        Modifier
            .align(align)
            .statusBarsPadding()
            .then(sidePadding)
            .width(120.dp)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(76.dp).shadow(10.dp, CircleShape).background(Fp.Brand, CircleShape).border(3.dp, Fp.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Fp.White, modifier = Modifier.size(32.dp))
        }
        Text(
            label, style = FpType.Small.copy(fontWeight = FontWeight.Bold), color = Fp.Ink, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).background(Fp.White, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun InCallScreen(state: AppState) {
    var secs by remember { mutableIntStateOf(345) }
    // Demo: after a few seconds the caller talks the user into opening the banking app.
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

/** High-risk card FamilyProtect drops over the banking app during an unknown call. */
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
                .shadow(20.dp, RoundedCornerShape(16.dp))
                .background(Fp.White, RoundedCornerShape(16.dp))
                .padding(18.dp),
        ) {
            PanelHead(tr("Nguy cơ cao", "High risk"))
            PanelTitle(tr("Mở ứng dụng ngân hàng trong cuộc gọi với số lạ", "Banking app opened during a call with an unknown number"))
            PanelBody(tr("Cuộc gọi đã kéo dài gần 6 phút. Đối tượng lừa đảo thường yêu cầu nạn nhân mở ứng dụng ngân hàng để chuyển tiền.",
                "The call has lasted almost 6 minutes. Scammers often tell victims to open their banking app to transfer money."))
            Sent(tr("Đã gửi cảnh báo khẩn cho Minh", "Urgent alert sent to Minh"))
            Stack {
                FpButton(endLabel, { state.call(CallSource.Call) }, big = true, icon = FpIcons.PhoneOff)
                FpButton(tr("Tôi quen người này", "I know this caller"), onDismiss, tone = Tone.Outline)
            }
        }
    }
}

/** A number already reported as a scam: the call is cut before the phone rings for long. */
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
                PanelBody(tr("Số 0243 999 1234 đã bị 127 người dùng báo cáo giả danh nhân viên ngân hàng. Cuộc gọi đã được ngắt, không cần làm gì thêm.",
                    "0243 999 1234 was reported by 127 users for posing as bank staff. The call was ended. Nothing else to do."))
                Sent(tr("Đã ghi vào nhật ký và báo cho Minh", "Logged and Minh informed"))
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
    var secs by remember { mutableIntStateOf(130) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    val callLabel = tr("Gọi người thân", "Call family")
    val callerArg = state.args["caller"]?.takeIf { it.isNotBlank() }
    val isReal = callerArg != null && !state.demoMode
    val caller = callerArg ?: tr("Đại úy Nguyễn Văn T.", "Captain Nguyễn Văn T.")
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val childName = if (isReal) {
        contacts.firstOrNull()?.name ?: tr("người thân", "family")
    } else {
        "Minh"
    }
    NightCall(tr("Cuộc gọi video · Zalo", "Video call · Zalo"), caller, mmss(secs), titleSize = 26) {
        Bubble(callLabel, FpIcons.Phone, top = 160.dp) { state.call(CallSource.Zalo) }
        Sheet(tr("Nguy cơ cao", "High risk")) {
            PanelTitle(tr("Cuộc gọi video từ người lạ", "Video call from a stranger"))
            PanelBody(
                zaloAlertBody(isReal = isReal, paired = paired, childName = childName, vi = vi),
                color = if (isReal && !paired) Fp.Warn else Fp.Ink2,
            )
            StepLine(1, tr("Bấm nút đỏ trên màn hình Zalo để kết thúc cuộc gọi.", "Press the red button on the Zalo screen to end the call."))
            StepLine(2, tr("Gọi người thân để xác minh. Công an không làm việc qua cuộc gọi video.", "Call your family to check. Police do not work over video calls."))
            Stack { FpButton(callLabel, { state.call(CallSource.Zalo) }, big = true, icon = FpIcons.Phone) }
        }
    }
}

/* ======================= CALLING FAMILY ======================= */

private data class Kid(val name: String, val initial: String, val phone: String, val relation: String)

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
    val notPairedMsg = if (vi) {
        "Chưa kết nối với người thân nên chưa gửi được cảnh báo"
    } else {
        "Not connected to family, so the alert was not sent"
    }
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
    val kids = remember(contacts, state.demoMode) {
        when {
            state.demoMode -> listOf(
                Kid("Minh", "M", "0912 345 678", "Con trai"),
                Kid("Lan", "L", "0987 654 321", "Con gái"),
            )
            else -> contacts.map {
                Kid(
                    name = it.name,
                    initial = it.name.trim().firstOrNull()?.uppercase() ?: "?",
                    phone = it.phone,
                    relation = it.relation,
                )
            }
        }
    }
    var who by remember { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(20) }
    var talking by remember { mutableStateOf(false) }
    var talk by remember { mutableIntStateOf(0) }

    LaunchedEffect(kids.size, state.demoMode) {
        if (kids.isEmpty()) return@LaunchedEffect
        who = 0
        left = 20
        talking = false
        talk = 0
        while (true) {
            delay(1000)
            if (talking) { talk++; continue }
            left--
            if (left <= 0) {
                if (who + 1 < kids.size) { who++; left = 20 } else { state.go(Screen.DontPay); return@LaunchedEffect }
            }
            // Demo: Minh picks up after 6 seconds.
            if (state.demoMode && who == 0 && left == 14) talking = true
        }
    }

    val firstName = kids.firstOrNull()?.name ?: tr("người thân", "family")
    val callerArg = state.args["phone"]?.takeIf { it.isNotBlank() }
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val done = callingDoneLines(
        demoMode = state.demoMode,
        callSource = state.callSource,
        paired = paired,
        firstName = firstName,
        callerPhoneArg = callerArg,
        vi = vi,
    )

    Column(Modifier.fillMaxSize().background(Fp.Brand).statusBarsPadding().navigationBarsPadding()) {
        Text(
            tr("Cuộc gọi khẩn cấp", "Emergency call"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.White.copy(alpha = .85f),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        )
        // Center the call block in the space between header and button, so it does not crowd the top.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            if (kids.isEmpty()) {
                Pulse("?", animate = false)
                Text(
                    tr("Chưa có số người thân", "No family contact"),
                    style = FpType.Headline.copy(fontSize = 28.sp, lineHeight = 34.sp), color = Fp.White, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
                )
                Text(
                    tr("Vui lòng thêm người thân trong mục Người thân", "Please add a contact in Family"),
                    style = FpType.Body, color = Fp.White.copy(alpha = .85f), textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp),
                )
            } else {
                val idx = who.coerceIn(0, kids.lastIndex)
                val kid = kids[idx]
                val role = if (state.demoMode) {
                    if (idx == 0) tr("Con trai", "Son") else tr("Con gái", "Daughter")
                } else {
                    kid.relation.ifBlank { tr("Người thân", "Family") }
                }
                Pulse(kid.initial, animate = !talking)
                Text(
                    if (talking) tr("Đã kết nối với ${kid.name}", "Connected to ${kid.name}") else tr("Đang gọi ${kid.name}", "Calling ${kid.name}"),
                    style = FpType.Headline.copy(fontSize = 28.sp, lineHeight = 34.sp), color = Fp.White, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
                )
                Text(
                    if (talking) mmss(talk) else "$role · ${kid.phone}",
                    style = FpType.Body.copy(fontFeatureSettings = "tnum"), color = Fp.White.copy(alpha = .85f), modifier = Modifier.padding(top = 4.dp),
                )
                val nextName = kids.getOrNull(idx + 1)?.name
                val retryMsg = if (nextName != null) {
                    tr("Tự động gọi $nextName sau $left\u00A0giây nếu không nghe máy", "Calling $nextName in $left seconds if no answer")
                } else {
                    tr("${kid.name} chưa nghe máy. Gọi lại sau $left\u00A0giây", "${kid.name} has not answered. Retrying in $left seconds")
                }
                // Always laid out, only hidden once connected, so the block does not jump when picking up.
                Text(
                    retryMsg,
                    style = FpType.Label.copy(fontFeatureSettings = "tnum", lineBreak = LineBreak.Heading), color = Fp.White.copy(alpha = .85f), textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).alpha(if (talking) 0f else 1f),
                )
            }
            if (done.isNotEmpty()) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp).fillMaxWidth()
                        .background(Fp.BrandDark, RoundedCornerShape(12.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    done.forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(FpIcons.Check, null, tint = Fp.White, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                            Text(line, style = FpType.Label, color = Fp.White)
                        }
                    }
                }
            }
        }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 12.dp)) {
            if (kids.isEmpty()) {
                FpButton(
                    tr("Về trang chủ", "Back to home"),
                    { state.go(Screen.Home) },
                    tone = Tone.OnRed, icon = FpIcons.Home, big = true,
                )
            } else {
                FpButton(
                    if (talking) tr("Kết thúc", "End call") else tr("Dừng gọi", "Stop calling"),
                    { state.go(if (talking) Screen.Home else Screen.DontPay) },
                    tone = Tone.OnRed, icon = FpIcons.PhoneOff, big = true,
                )
            }
        }
    }
}

@Composable
private fun Pulse(initial: String, animate: Boolean, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "pulse")
    val p by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "p")
    Box(modifier.size(180.dp), contentAlignment = Alignment.Center) {
        if (animate) Box(Modifier.size(120.dp).scale(1f + .45f * p).alpha(.35f * (1f - p)).background(Fp.White, CircleShape))
        Box(Modifier.size(120.dp).background(Fp.White, CircleShape), contentAlignment = Alignment.Center) {
            Text(initial, style = FpType.Display.copy(fontSize = 48.sp, lineHeight = 52.sp), color = Fp.Brand)
        }
    }
}

/* ======================= FULL-PAGE RESULTS ======================= */

@Composable
internal fun ResultHead(icon: ImageVector, tone: TileTone, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spot(icon, tone, 128.dp)
        Text(title, style = FpType.Display, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
        Text(body, style = FpType.Body, color = Fp.Ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

internal fun dontPaySubtitle(
    phone: String?,
    firstContactName: String?,
    vi: Boolean,
): String {
    if (phone == null) {
        return if (vi) {
            "Minh sẽ gọi lại ngay. Số 0283 456 7890 đã bị chặn trong 24 giờ."
        } else {
            "Minh will call back shortly. 0283 456 7890 is blocked for 24 hours."
        }
    }
    val contact = firstContactName?.trim()?.takeIf { it.isNotEmpty() }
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
    val subtitle = dontPaySubtitle(
        phone = phone,
        firstContactName = contacts.firstOrNull()?.name,
        vi = vi,
    )
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()) {
            ResultHead(
                FpIcons.ShieldOk, TileTone.Ok,
                tr("Không chuyển tiền", "Do not send money"),
                subtitle,
            )
            SectionHeader(tr("Cần ghi nhớ", "Remember"))
            FpCard(padding = 0.dp) {
                ListRow(tr("Công an và ngân hàng không yêu cầu chuyển tiền qua điện thoại", "Police and banks never ask for transfers by phone"), icon = FpIcons.Bank)
                ListRow(tr("Không cung cấp mã OTP cho bất kỳ ai", "Never give your OTP to anyone"), icon = FpIcons.Key)
                ListRow(tr("Không cài ứng dụng theo hướng dẫn của người lạ", "Never install apps a stranger tells you to"), icon = FpIcons.Package, divider = false)
            }
        }
        Foot {
            FpButton(tr("Về trang chủ", "Back to home"), { state.go(Screen.Home) }, big = true)
            FpButton(
                tr("Tôi đã chuyển tiền", "I already sent money"),
                {
                    state.args = mapOf("reported" to "1")
                    state.go(Screen.Lost)
                },
                tone = Tone.Outline,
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
        tone = TileTone.Info,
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
    val domain = state.args["domain"]?.takeIf { it.isNotBlank() }
    val isReal = domain != null && !state.demoMode
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val childName = contacts.firstOrNull()?.name ?: tr("người thân", "family")
    val urlText = domain ?: "vneid-gov.com/xac-thuc"
    val bodyText = if (domain != null) {
        tr("Trang $domain bị chặn vì nằm trong danh sách lừa đảo hoặc giả mạo để đánh cắp thông tin.",
            "$domain was blocked because it is on the scam list or impersonates a trusted site to steal information.")
    } else {
        tr("Trang này giả mạo VNeID để đánh cắp mật khẩu và mã OTP.", "This page impersonates VNeID to steal passwords and OTP codes.")
    }
    val rowState = linkBlockedRowState(isReal = isReal, paired = paired, childName = childName, vi = vi)
    Column(Modifier.fillMaxSize().background(Fp.Bg).statusBarsPadding()) {
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp).fillMaxWidth().height(48.dp)
                .background(Fp.White, CircleShape).border(1.dp, Fp.Line, CircleShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(FpIcons.Alert, null, tint = Fp.Brand, modifier = Modifier.size(20.dp))
            Text(urlText, style = FpType.Label.copy(textDecoration = TextDecoration.LineThrough), color = Fp.Brand, maxLines = 1)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ResultHead(
                FpIcons.Unlink, TileTone.Brand,
                tr("Đã chặn trang web lừa đảo", "Scam website blocked"),
                bodyText,
            )
            Spacer(Modifier.height(20.dp))
            FpCard(padding = 0.dp) {
                ListRow(tr("Chưa có thông tin nào được nhập", "Nothing was entered"), icon = FpIcons.ShieldOk, tone = TileTone.Ok)
                ListRow(rowState.text, icon = rowState.icon, tone = rowState.tone, divider = false)
            }
        }
        Foot { FpButton(tr("Quay lại trang chủ", "Back to home"), { state.go(Screen.Home) }, big = true) }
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
    ApkPermissionRow(
        reason = "SMS",
        titleVi = "Đọc tin nhắn SMS",
        titleEn = "Read SMS messages",
        subVi = "Có thể đọc mã OTP",
        subEn = "Can read OTP codes",
    ),
    ApkPermissionRow(
        reason = "hiển thị đè",
        titleVi = "Hiển thị trên ứng dụng khác",
        titleEn = "Display over other apps",
        subVi = "Có thể che màn hình ngân hàng",
        subEn = "Can cover banking screens",
    ),
    ApkPermissionRow(
        reason = "trợ năng",
        titleVi = "Trợ năng",
        titleEn = "Accessibility",
        subVi = "Có thể điều khiển điện thoại",
        subEn = "Can control the phone",
    ),
    ApkPermissionRow(
        reason = "quản trị thiết bị",
        titleVi = "Quản trị thiết bị",
        titleEn = "Device admin",
        subVi = "Có thể khoá máy, khó gỡ cài đặt",
        subEn = "Can lock the phone, hard to uninstall",
    ),
)

private val APK_PERMISSION_ROWS_BY_REASON = APK_PERMISSION_ROWS.associateBy { it.reason }
private val DEFAULT_APK_PERMISSION_ROWS = APK_PERMISSION_ROWS.take(3)

internal fun selectApkPermissionRows(reasonsArg: String?): List<ApkPermissionRow> {
    if (reasonsArg.isNullOrBlank()) return DEFAULT_APK_PERMISSION_ROWS
    val matched = reasonsArg
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .mapNotNull { APK_PERMISSION_ROWS_BY_REASON[it] }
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
    !isReal -> if (vi) {
        "Đã gửi cảnh báo cho Minh. Không mở ứng dụng này trước khi gỡ cài đặt."
    } else {
        "Minh has been alerted. Do not open this app before removing it."
    }
    paired -> if (vi) {
        "Đã báo cho $childName qua Telegram. Không mở ứng dụng này trước khi gỡ cài đặt."
    } else {
        "Notified $childName on Telegram. Do not open this app before removing it."
    }
    else -> if (vi) {
        "Chưa kết nối với người thân nên chưa gửi được cảnh báo. Không mở ứng dụng này trước khi gỡ cài đặt."
    } else {
        "Not connected to family, so the alert was not sent. Do not open this app before removing it."
    }
}

internal fun apkScreenHeader(
    appName: String?,
    pkg: String?,
    fake: String?,
    vi: Boolean,
): Pair<String, String> {
    val headTitle = when {
        fake != null -> if (vi) "Ứng dụng giả mạo $fake" else "Fake $fake app"
        vi -> "Ứng dụng nguy hiểm"
        else -> "Harmful app"
    }
    val displayTitle = appName ?: pkg ?: fake ?: if (vi) "VNeID Cập nhật" else "VNeID Update"
    val displaySub = when {
        fake != null -> if (vi) "Không phải bản chính thức của $fake" else "Not the official $fake app"
        appName != null && pkg != null -> if (vi) "$pkg · Không phải CH Play" else "$pkg · Not Google Play"
        appName != null || pkg != null -> if (vi) "Nguồn: cài từ ngoài CH Play" else "Source: installed outside Google Play"
        else -> if (vi) "Nguồn: tin nhắn Zalo, không phải CH Play" else "Source: a Zalo message, not Google Play"
    }
    return headTitle to "$displayTitle\n$displaySub"
}

@Composable
fun ApkScreen(state: AppState) {
    val appName = state.args["name"]?.takeIf { it.isNotBlank() }
    val pkg = state.args["pkg"]?.takeIf { it.isNotBlank() }
    val fake = state.args["fake"]?.takeIf { it.isNotBlank() }
    val isReal = (appName != null || pkg != null || fake != null) && !state.demoMode
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val childName = if (isReal) {
        contacts.firstOrNull()?.name ?: tr("người thân", "family")
    } else {
        "Minh"
    }
    val (headTitle, headBody) = apkScreenHeader(appName = appName, pkg = pkg, fake = fake, vi = vi)
    val permRows = remember(state.args["reasons"]) {
        selectApkPermissionRows(state.args["reasons"])
    }
    val removed = tr("Đã gỡ ứng dụng và thông báo cho $childName", "App removed and $childName notified")
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()) {
            ResultHead(
                FpIcons.Package,
                TileTone.Warn,
                headTitle,
                headBody,
            )
            SectionHeader(tr("Quyền ứng dụng yêu cầu", "Permissions requested"))
            FpCard(padding = 0.dp) {
                permRows.forEachIndexed { index, row ->
                    ListRow(
                        title = tr(row.titleVi, row.titleEn),
                        sub = tr(row.subVi, row.subEn),
                        icon = apkPermissionIcon(row.reason),
                        divider = index < permRows.lastIndex,
                        soft = true,
                    )
                }
            }
            Note(
                apkAlertNote(isReal = isReal, paired = paired, childName = childName, vi = vi),
                color = if (isReal && !paired) Fp.Warn else Fp.Ink2,
            )
        }
        Foot {
            FpButton(tr("Gỡ cài đặt", "Uninstall"), { state.go(Screen.Home); state.say(removed) }, big = true)
            FpButton(tr("Hỏi ý kiến người thân", "Ask family first"), { state.call(CallSource.Home) }, tone = Tone.Outline, icon = FpIcons.Phone)
        }
    }
}

internal fun fakeFriendBody(
    name: String?,
    contact: String,
    vi: Boolean,
): String = if (name != null) {
    if (vi) {
        "Tài khoản tên $name vừa gửi lời mời kết bạn trên Zalo. Tên này giống $contact trong danh bạ người thân. Kẻ gian hay lập tài khoản mới trùng tên người nhà để hỏi vay tiền."
    } else {
        "An account named $name just sent you a friend request on Zalo. This name looks like $contact in your family contacts. Scammers often make new accounts with a relative's name to ask for money."
    }
} else {
    if (vi) {
        "Có tài khoản vừa gửi lời mời kết bạn trên Zalo với tên giống $contact trong danh bạ người thân. Kẻ gian hay lập tài khoản mới trùng tên người nhà để hỏi vay tiền."
    } else {
        "An account just sent you a friend request on Zalo with a name similar to $contact in your family contacts. Scammers often make new accounts with a relative's name to ask for money."
    }
}

@Composable
fun FakeFriendScreen(state: AppState) {
    val ctx = LocalContext.current
    val contacts by FamilyStore.contacts.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val contact = state.args["contact"]?.takeIf { it.isNotBlank() }
        ?: if (state.demoMode) "Minh" else contacts.firstOrNull()?.name ?: tr("người thân", "your family")
    val name = state.args["name"]?.takeIf { it.isNotBlank() }
        ?: if (state.demoMode) "Minh Nguyễn" else null
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() }
        ?: if (state.demoMode) {
            "0912345678"
        } else {
            contacts.firstOrNull { it.name == contact }?.phone?.takeIf { it.isNotBlank() }
        }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()) {
            ResultHead(
                FpIcons.Users,
                TileTone.Warn,
                tr("Cẩn thận lời mời kết bạn này", "Careful with this friend request"),
                fakeFriendBody(name = name, contact = contact, vi = vi),
            )
        }
        Foot {
            if (phone != null) {
                FpButton(
                    tr("Gọi $contact để hỏi", "Call $contact to check"),
                    {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                        }
                    },
                    big = true,
                    icon = FpIcons.Phone,
                )
            }
            FpButton(
                tr("Đóng", "Close"),
                { state.go(Screen.Home) },
                tone = if (phone != null) Tone.Outline else Tone.Primary,
                big = phone == null,
            )
        }
    }
}

internal fun lostMoneyNote(
    reported: Boolean,
    paired: Boolean,
    firstContactName: String?,
    vi: Boolean,
): String {
    val base = if (vi) {
        "Giữ lại tin nhắn, số điện thoại và biên lai chuyển khoản làm bằng chứng."
    } else {
        "Keep the messages, phone numbers and transfer receipts as evidence."
    }
    if (!reported) return base
    val extra = if (paired) {
        val name = firstContactName?.trim()?.takeIf { it.isNotEmpty() } ?: if (vi) "người thân" else "your family"
        if (vi) " Đã báo cho $name qua Telegram." else " Notified $name on Telegram."
    } else {
        if (vi) " Chưa kết nối với người thân nên chưa gửi được cảnh báo." else " Not connected to family, so the alert was not sent."
    }
    return base + extra
}

@Composable
fun LostMoneyScreen(state: AppState) {
    val ctx = LocalContext.current
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val reported = state.args["reported"] == "1"
    var bankDialogOpen by remember { mutableStateOf(false) }
    var sentEvent by remember { mutableStateOf(false) }

    LaunchedEffect(reported) {
        if (reported && !state.demoMode && !sentEvent) {
            sentEvent = true
            EventBus.report(
                event(
                    type = EventType.MONEY_LOST,
                    severity = Severity.DANGER,
                    title = "Bố/mẹ báo đã lỡ chuyển tiền",
                ),
            )
        }
    }

    fun openDialer(uri: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(uri)))
        }
    }

    val firstContact = contacts.firstOrNull()
    val familySub = if (firstContact != null) {
        "${firstContact.name} · ${firstContact.phone}"
    } else {
        tr("Chưa thêm số người thân", "No family number added")
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Lỡ chuyển tiền", "Sent money by mistake"), onBack = { state.back() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spot(FpIcons.Siren, TileTone.Brand, 120.dp)
                Text(
                    tr("Làm ngay 3 việc", "Do these 3 things now"),
                    style = FpType.Display, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp),
                )
                Text(
                    tr("Báo càng sớm, càng dễ lấy lại tiền.", "The sooner you report, the better."),
                    style = FpType.Body, color = Fp.Ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
                )
            }
            Step(
                n = 1,
                icon = FpIcons.Bank,
                title = tr("Khóa tài khoản", "Lock your account"),
                sub = tr("Chọn ngân hàng", "Pick your bank"),
                showCallButton = false,
                onCall = { bankDialogOpen = true },
            )
            Step(
                n = 2,
                icon = FpIcons.Users,
                title = tr("Báo người thân", "Tell your family"),
                sub = familySub,
                showCallButton = firstContact != null,
                onCall = {
                    if (firstContact != null) {
                        state.call(CallSource.Home)
                    } else {
                        state.go(Screen.Family)
                    }
                },
            )
            Step(
                n = 3,
                icon = FpIcons.Shield,
                title = tr("Báo công an", "Call the police"),
                sub = "113",
                onCall = { openDialer(BankHotlines.policeDialUri) },
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 24.dp).clip(CardShape).background(if (reported && !paired) Fp.WarnTint else Fp.White).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(FpIcons.Info, if (reported && !paired) TileTone.Warn else TileTone.Info, 32.dp, soft = true)
                Text(
                    lostMoneyNote(reported = reported, paired = paired, firstContactName = firstContact?.name, vi = vi),
                    style = FpType.Label,
                    color = if (reported && !paired) Fp.Warn else Fp.Ink2,
                    modifier = Modifier.weight(1f),
                )
            }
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
        containerColor = Fp.White,
        title = { Text(tr("Chọn ngân hàng của bạn", "Pick your bank"), style = FpType.Headline) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                BankHotlines.all.forEachIndexed { index, bank ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(CardShape)
                            .clickable(role = Role.Button) { onPick(bank) }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(bank.name, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold))
                            Text(bank.display, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
                        }
                        Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(22.dp))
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

@Composable
private fun Step(
    n: Int,
    icon: ImageVector,
    title: String,
    sub: String,
    showCallButton: Boolean = true,
    onCall: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(Fp.White)
            .clickable(role = Role.Button, onClick = onCall)
            .padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box {
            IconTile(icon, TileTone.Brand, 56.dp, soft = true)
            Box(
                Modifier.align(Alignment.TopStart).offset((-4).dp, (-4).dp).size(24.dp).background(Fp.Brand, CircleShape).border(2.dp, Fp.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$n", style = FpType.Small.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = Fp.White)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = FpType.Title.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold))
            Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showCallButton) {
            CallButton(title, onCall)
        } else {
            Icon(FpIcons.Chevron, null, tint = Fp.Bar, modifier = Modifier.padding(end = 8.dp).size(22.dp))
        }
    }
}
