package com.example.familyprotect.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

private fun mmss(s: Int) = "%02d:%02d".format(s / 60, s % 60)

/* ======================= CONSENT ======================= */

@Composable
fun ConsentScreen(state: AppState) {
    val thanks = tr("Đã kích hoạt bảo vệ", "Protection is on")
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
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
                tr("Ứng dụng do Minh (con trai) cài đặt cho chủ thiết bị Nguyễn Thị Hoa. Dữ liệu được xử lý theo Luật Bảo vệ dữ liệu cá nhân. Chủ thiết bị có thể tắt bảo vệ bất cứ lúc nào trong Cài đặt.",
                    "Installed by Minh (son) for the phone owner, Nguyễn Thị Hoa. Data is processed under Vietnam's Personal Data Protection Law. The owner can turn protection off at any time in Settings."),
            )
            PartnerStrip(Modifier.padding(top = 24.dp, bottom = 20.dp))
        }
        Foot {
            FpButton(tr("Đồng ý và kích hoạt", "Agree and turn on"), { state.agree(); state.say(thanks) }, big = true)
            FpButton(tr("Xem phạm vi chia sẻ", "See what is shared"), { state.agree(); state.go(Screen.Family) }, tone = Tone.Outline)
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
internal fun PanelBody(text: String) = Text(text, style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 6.dp))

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
private fun BoxScope.Bubble(label: String, icon: ImageVector, top: Dp, onClick: () -> Unit) {
    Column(
        Modifier
            .align(Alignment.TopEnd)
            .statusBarsPadding()
            .padding(top = top, end = 12.dp)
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
        Bubble(endLabel, FpIcons.PhoneOff, top = 190.dp) { state.call(CallSource.Call) }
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

@Composable
fun ZaloScreen(state: AppState) {
    var secs by remember { mutableIntStateOf(130) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    val callLabel = tr("Gọi người thân", "Call family")
    val caller = state.args["caller"]?.takeIf { it.isNotBlank() } ?: tr("Đại úy Nguyễn Văn T.", "Captain Nguyễn Văn T.")
    val contacts by FamilyStore.contacts.collectAsState()
    val childName = if (state.args["caller"] != null) {
        contacts.firstOrNull()?.name ?: tr("người thân", "family")
    } else {
        "Minh"
    }
    NightCall(tr("Cuộc gọi video · Zalo", "Video call · Zalo"), caller, mmss(secs), titleSize = 26) {
        Bubble(callLabel, FpIcons.Phone, top = 160.dp) { state.call(CallSource.Zalo) }
        Sheet(tr("Nguy cơ cao", "High risk")) {
            PanelTitle(tr("Cuộc gọi video từ người lạ", "Video call from a stranger"))
            PanelBody(tr("Đã gửi cảnh báo cho $childName. Ứng dụng không thể tự ngắt cuộc gọi Zalo, vui lòng thực hiện:",
                "$childName has been alerted. The app cannot end Zalo calls by itself. Please:"))
            StepLine(1, tr("Bấm nút đỏ trên màn hình Zalo để kết thúc cuộc gọi.", "Press the red button on the Zalo screen to end the call."))
            StepLine(2, tr("Gọi người thân để xác minh. Công an không làm việc qua cuộc gọi video.", "Call your family to check. Police do not work over video calls."))
            Stack { FpButton(callLabel, { state.call(CallSource.Zalo) }, big = true, icon = FpIcons.Phone) }
        }
    }
}

/* ======================= CALLING FAMILY ======================= */

private data class Kid(val name: String, val initial: String, val phone: String, val relation: String)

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
    val callerPhone = state.args["phone"]?.takeIf { it.isNotBlank() } ?: "0283 456 7890"
    val done = when (state.callSource) {
        CallSource.Call -> listOf(
            tr("Đã ngắt cuộc gọi từ số lạ", "The unknown call was ended"),
            tr("Đã gửi cho $firstName: số $callerPhone, thời lượng 6 phút", "Sent to $firstName: $callerPhone, 6-minute call"),
            tr("Đã chặn số này trong 24 giờ", "This number is blocked for 24 hours"),
        )
        CallSource.Ble -> listOf(tr("Đã gửi cho $firstName: tín hiệu từ nút SOS", "Sent to $firstName: SOS button pressed"))
        else -> emptyList()
    }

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
                    tr("Tự động gọi $nextName sau $left giây nếu không nghe máy", "Calling $nextName in $left seconds if no answer")
                } else {
                    tr("${kid.name} chưa nghe máy. Gọi lại sau $left giây", "${kid.name} has not answered. Retrying in $left seconds")
                }
                // Always laid out, only hidden once connected, so the block does not jump when picking up.
                Text(
                    retryMsg,
                    style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.White.copy(alpha = .85f), textAlign = TextAlign.Center,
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
private fun ResultHead(icon: ImageVector, tone: TileTone, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, tone, 72.dp)
        Text(title, style = FpType.Display, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
        Text(body, style = FpType.Body, color = Fp.Ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun DontPayScreen(state: AppState) {
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() }
    val contacts by FamilyStore.contacts.collectAsState()
    val subtitle = if (phone != null) {
        val childName = contacts.firstOrNull()?.name ?: tr("Người thân", "Family")
        tr("$childName sẽ gọi lại ngay. Số $phone đã bị chặn trong 24 giờ.", "$childName will call back shortly. $phone is blocked for 24 hours.")
    } else {
        tr("Minh sẽ gọi lại ngay. Số 0283 456 7890 đã bị chặn trong 24 giờ.", "Minh will call back shortly. 0283 456 7890 is blocked for 24 hours.")
    }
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
            FpButton(tr("Tôi đã chuyển tiền", "I already sent money"), { state.go(Screen.Lost) }, tone = Tone.Outline)
        }
    }
}

@Composable
fun LinkBlockedScreen(state: AppState) {
    val domain = state.args["domain"]?.takeIf { it.isNotBlank() }
    val contacts by FamilyStore.contacts.collectAsState()
    val childName = contacts.firstOrNull()?.name ?: tr("người thân", "family")
    val urlText = domain ?: "vneid-gov.com/xac-thuc"
    val bodyText = if (domain != null) {
        tr("Trang $domain bị chặn vì nằm trong danh sách lừa đảo hoặc giả mạo để đánh cắp thông tin.",
            "$domain was blocked because it is on the scam list or impersonates a trusted site to steal information.")
    } else {
        tr("Trang này giả mạo VNeID để đánh cắp mật khẩu và mã OTP.", "This page impersonates VNeID to steal passwords and OTP codes.")
    }
    val notifiedText = if (domain != null) {
        tr("Đã gửi thông báo cho $childName", "$childName has been notified")
    } else {
        tr("Đã gửi thông báo cho Minh lúc 09:12", "Minh was notified at 09:12")
    }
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
                ListRow(notifiedText, icon = FpIcons.Send, tone = TileTone.Info, divider = false)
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

@Composable
fun ApkScreen(state: AppState) {
    val appName = state.args["name"]?.takeIf { it.isNotBlank() }
    val pkg = state.args["pkg"]?.takeIf { it.isNotBlank() }
    val contacts by FamilyStore.contacts.collectAsState()
    val childName = if (appName != null || pkg != null) {
        contacts.firstOrNull()?.name ?: tr("người thân", "family")
    } else {
        "Minh"
    }
    val displayTitle = appName ?: pkg ?: tr("VNeID Cập nhật", "VNeID Update")
    val displaySub = when {
        appName != null && pkg != null -> "$pkg · ${tr("Không phải CH Play", "Not Google Play")}"
        appName != null || pkg != null -> tr("Nguồn: cài từ ngoài CH Play", "Source: installed outside Google Play")
        else -> tr("Nguồn: tin nhắn Zalo, không phải CH Play", "Source: a Zalo message, not Google Play")
    }
    val permRows = remember(state.args["reasons"]) {
        selectApkPermissionRows(state.args["reasons"])
    }
    val removed = tr("Đã gỡ ứng dụng và thông báo cho $childName", "App removed and $childName notified")
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Cảnh báo ứng dụng", "App warning"), onBack = { state.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(16.dp))
            FpCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconTile(FpIcons.Package, TileTone.Gray, 56.dp)
                    Column(Modifier.weight(1f)) {
                        Text(displayTitle, style = FpType.Title.copy(fontWeight = FontWeight.Bold))
                        Text(displaySub, style = FpType.Label, color = Fp.Ink2)
                    }
                }
                Box(Modifier.padding(top = 12.dp)) { StatusPill(tr("Nguy cơ cao: giả mạo ứng dụng", "High risk: impersonating app"), TileTone.Brand) }
            }
            SectionHeader(tr("Quyền ứng dụng yêu cầu", "Permissions requested"))
            FpCard(padding = 0.dp) {
                permRows.forEachIndexed { index, row ->
                    ListRow(
                        title = tr(row.titleVi, row.titleEn),
                        sub = tr(row.subVi, row.subEn),
                        icon = apkPermissionIcon(row.reason),
                        divider = index < permRows.lastIndex,
                    )
                }
            }
            Note(tr("Đã gửi cảnh báo cho $childName. Không mở ứng dụng này trước khi gỡ cài đặt.", "$childName has been alerted. Do not open this app before removing it."))
        }
        Foot {
            FpButton(tr("Gỡ cài đặt", "Uninstall"), { state.go(Screen.Home); state.say(removed) }, big = true)
            FpButton(tr("Hỏi ý kiến người thân", "Ask family first"), { state.call(CallSource.Home) }, tone = Tone.Outline, icon = FpIcons.Phone)
        }
    }
}

@Composable
fun LostMoneyScreen(state: AppState) {
    val calling = tr("Đang gọi…", "Calling…")
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Hỗ trợ khi bị lừa chuyển tiền", "Help after a scam transfer"), onBack = { state.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Text(
                tr("Thực hiện ngay các bước sau. Báo càng sớm, khả năng thu hồi tiền càng cao.", "Do these steps now. The sooner you report, the better the chance of recovery."),
                style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            FpCard(Modifier.padding(top = 12.dp), padding = 0.dp) {
                Step(1, tr("Khóa tài khoản ngân hàng", "Lock your bank account"), "Agribank · 1900 558 818") { state.say(calling) }
                Step(2, tr("Báo cho người thân", "Tell your family"), "Minh · 0912 345 678") { state.call(CallSource.Home) }
                Step(3, tr("Trình báo công an", "Report to the police"), tr("Gọi 113 hoặc đến cơ quan công an gần nhất", "Call 113 or go to the nearest station"), last = true) { state.say(calling) }
            }
            Note(tr("Giữ lại tin nhắn, số điện thoại và biên lai chuyển khoản làm bằng chứng. Minh đã nhận được thông báo.",
                "Keep the messages, phone numbers and transfer receipts as evidence. Minh has been notified."), Modifier.padding(bottom = 24.dp))
        }
    }
}

@Composable
private fun Step(n: Int, title: String, sub: String, last: Boolean = false, onCall: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(36.dp).background(Fp.Brand, CircleShape), contentAlignment = Alignment.Center) {
                Text("$n", style = FpType.Body.copy(fontWeight = FontWeight.Bold), color = Fp.White)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
            }
            CallButton(title, onCall)
        }
        if (!last) Divider(start = 66.dp)
    }
}
