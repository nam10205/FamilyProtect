package com.example.familyprotect.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.familyprotect.ui.AppState
import com.example.familyprotect.ui.BackLink
import com.example.familyprotect.ui.CallSource
import com.example.familyprotect.ui.DotTone
import com.example.familyprotect.ui.Foot
import com.example.familyprotect.ui.FpButton
import com.example.familyprotect.ui.FpIcons
import com.example.familyprotect.ui.HRule
import com.example.familyprotect.ui.IconDot
import com.example.familyprotect.ui.LangSwitch
import com.example.familyprotect.ui.RimHeader
import com.example.familyprotect.ui.RingButton
import com.example.familyprotect.ui.RuleRow
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.Tone
import com.example.familyprotect.ui.tr
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

private fun mmss(s: Int) = "%02d:%02d".format(s / 60, s % 60)

/** Brand mark: concentric glaze rims around a filled disc with a check. */
@Composable
fun BrandMark(size: Dp, color: Color = Fp.Lam) {
    Box(Modifier.size(size).border(size * .06f, color, CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size * .7f).border(size * .035f, color, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size * .5f).background(color, CircleShape), contentAlignment = Alignment.Center) {
                Icon(FpIcons.Check, null, tint = if (color == Fp.Lam) Fp.White else Fp.Lam, modifier = Modifier.size(size * .32f))
            }
        }
    }
}

/* ======================= CONSENT ======================= */

@Composable
fun ConsentScreen(state: AppState) {
    val thanks = tr("Đã bật bảo vệ. Cảm ơn bác.", "Protection is on. Thank you.")
    Column(Modifier.fillMaxSize().background(Fp.Glaze)) {
        RimHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(26.dp, Fp.White)
                Spacer(Modifier.width(8.dp))
                Text("FamilyProtect", style = FpType.Body.copy(fontWeight = FontWeight.Bold), color = Fp.LamSoft, modifier = Modifier.weight(1f))
                LangSwitch(state.lang, state::changeLang)
            }
            Text(tr("Chào bác Hoa", "Hello, Mrs. Hoa"), style = FpType.Headline, color = Fp.White)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 22.dp)) {
                Lead(tr("Con Minh đã cài ứng dụng này để bảo vệ bác khỏi lừa đảo qua điện thoại. Ứng dụng sẽ:",
                    "Minh installed this app to protect you from phone scams. It will:"))
                Rules {
                    RuleRow(FpIcons.Unlink, DotTone.Son, tr("Chặn trang web và tin nhắn lừa đảo", "Block scam websites and messages"))
                    RuleRow(FpIcons.PhoneOff, DotTone.Lam, tr("Cảnh báo khi số lạ gọi đến", "Warn you when an unknown number calls"))
                    RuleRow(FpIcons.Phone, DotTone.Lam, tr("Gọi con chỉ bằng một nút", "Call your child with one button"))
                    RuleRow(FpIcons.EyeOff, DotTone.Lam, tr("Con chỉ thấy cảnh báo, không đọc tin nhắn của bác", "Your children only see alerts, never your messages"))
                }
                Text(
                    tr("Theo Luật Bảo vệ dữ liệu cá nhân, bác là người quyết định. Bác có thể tắt bất cứ lúc nào.",
                        "Under Vietnam's Personal Data Protection Law, the decision is yours. You can turn it off at any time."),
                    style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                )
            }
        }
        Foot {
            FpButton(tr("Tôi đồng ý", "I agree"), { state.agree(); state.say(thanks) }, big = true)
            FpButton(tr("Xem con thấy được gì", "See what my children can see"), { state.agree(); state.go(Screen.Family) }, tone = Tone.Line)
        }
    }
}

@Composable
private fun Lead(text: String, modifier: Modifier = Modifier) =
    Text(text, style = FpType.BodyLarge, color = Fp.Ink2, modifier = modifier.padding(top = 14.dp))

@Composable
private fun Rules(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 20.dp)) { HRule(Fp.Line2); content() }
}

/* ======================= NIGHT CALL SCREENS ======================= */
// These stand in for the phone's own call screen, with FamilyProtect drawn on top.

@Composable
private fun NightCall(small: String, title: String, sub: String, titleSize: Int = 34, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Fp.Night)) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 48.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(small, style = FpType.Label, color = Fp.NightSub)
            Text(title, style = FpType.Headline.copy(fontSize = titleSize.sp, lineHeight = (titleSize + 6).sp, fontFeatureSettings = "tnum"), color = Fp.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.NightSub, modifier = Modifier.padding(top = 6.dp))
        }
        content()
    }
}

@Composable
private fun BoxScope.Sheet(content: @Composable ColumnScope.() -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(tween(450, easing = FastOutSlowInEasing)) { it }) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(30.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Fp.Glaze, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrandMark(24.dp)
                Text("FamilyProtect", style = FpType.Label.copy(fontWeight = FontWeight.Bold), color = Fp.Lam)
            }
            content()
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text, style = FpType.Headline.copy(fontWeight = FontWeight.ExtraBold), modifier = Modifier.padding(top = 12.dp))

@Composable
private fun SheetBody(text: String) = Text(text, style = FpType.Body.copy(fontSize = 18.sp, lineHeight = 27.sp), color = Fp.Ink2, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun ColumnScope.Stack(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
fun IncomingScreen(state: AppState) {
    val answered = tr("Bác đang nghe máy. Nút TẮT & GỌI CON luôn ở bên phải.", "You are on the call. END & CALL MY CHILD stays on the right.")
    NightCall(tr("Cuộc gọi đến", "Incoming call"), "0283 456 7890", tr("Không có trong danh bạ", "Not in your contacts")) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 210.dp, start = 60.dp, end = 60.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SysCircle(FpIcons.PhoneOff, Color(0xFFC0392B))
            SysCircle(FpIcons.Phone, Color(0xFF2E9E5B))
        }
        Sheet {
            SheetTitle(tr("Số lạ đang gọi bác", "An unknown number is calling"))
            SheetBody(tr("Nếu người này xưng công an, ngân hàng, hoặc bảo chuyển tiền, hãy bấm nút đỏ.",
                "If they say they are the police or your bank, or ask you to send money, press the red button."))
            Stack {
                FpButton(tr("TỪ CHỐI & GỌI CON", "DECLINE & CALL MY CHILD"), { state.call(CallSource.Call) }, tone = Tone.Son, big = true, icon = FpIcons.PhoneOff)
                FpButton(tr("Nghe máy bình thường", "Answer as usual"), { state.go(Screen.InCall); state.say(answered) }, tone = Tone.Line)
            }
            Text(tr("Người nhà gọi thì không hiện cảnh báo này.", "Calls from family never show this warning."),
                style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink3, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp))
        }
    }
}

@Composable
private fun SysCircle(icon: ImageVector, color: Color, size: Dp = 64.dp, alpha: Float = .55f) {
    Box(Modifier.size(size).alpha(alpha).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Fp.White, modifier = Modifier.size(size * .42f))
    }
}

/** Floating bubble that FamilyProtect keeps on top of any call. */
@Composable
private fun BoxScope.Bubble(label: String, icon: ImageVector, son: Boolean, top: Dp, onClick: () -> Unit) {
    Column(
        Modifier
            .align(Alignment.TopEnd)
            .statusBarsPadding()
            .padding(top = top, end = 14.dp)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(96.dp).border(2.dp, Fp.LamSoft.copy(alpha = .6f), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(80.dp).shadow(12.dp, CircleShape).background(if (son) Fp.Son else Fp.Lam, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Fp.White, modifier = Modifier.size(34.dp))
            }
        }
        Text(
            label, style = FpType.Label.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp), color = if (son) Fp.Son else Fp.Lam,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).width(118.dp).background(Fp.White, RoundedCornerShape(14.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun InCallScreen(state: AppState) {
    var secs by remember { mutableIntStateOf(348) }
    var rule by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++; if (secs == 350) rule = true } }
    val endLabel = tr("TẮT & GỌI CON", "END & CALL MY CHILD")
    NightCall(tr("Đang gọi · số lạ", "On a call · unknown number"), "0283 456 7890", mmss(secs)) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 200.dp, start = 30.dp, end = 30.dp)) {
            val ctrls = listOf(
                FpIcons.Speaker to tr("Loa ngoài", "Speaker"), FpIcons.MicOff to tr("Tắt tiếng", "Mute"), FpIcons.Keypad to tr("Bàn phím", "Keypad"),
                FpIcons.Pause to tr("Giữ máy", "Hold"), FpIcons.Plus to tr("Thêm", "Add"), FpIcons.Video to "Video",
            )
            ctrls.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
                    row.forEach { (icon, label) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            SysCircle(icon, Fp.Night2, 60.dp, 1f)
                            Text(label, style = FpType.Label.copy(fontSize = 14.sp), color = Color(0xFFC8D0DE), modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = 18.dp), contentAlignment = Alignment.Center) { SysCircle(FpIcons.PhoneOff, Color(0xFFC0392B), 72.dp, 1f) }
        }
        Bubble(endLabel, FpIcons.PhoneOff, son = true, top = 196.dp) { state.call(CallSource.Call) }

        AnimatedVisibility(rule, Modifier.align(Alignment.TopCenter), enter = fadeIn() + slideInVertically(tween(500)) { -it }) {
            Column(
                Modifier
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                    .shadow(24.dp, RoundedCornerShape(22.dp))
                    .background(Fp.White, RoundedCornerShape(22.dp))
                    .padding(18.dp),
            ) {
                Row(
                    Modifier.background(Fp.SonTint, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Son, modifier = Modifier.size(18.dp))
                    Text(tr("Dấu hiệu lừa đảo", "Scam warning"), style = FpType.Label.copy(fontWeight = FontWeight.ExtraBold), color = Fp.Son)
                }
                Text(tr("Bác vừa mở ứng dụng ngân hàng khi đang gọi với số lạ", "You opened your banking app during a call with an unknown number"),
                    style = FpType.Title.copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold), modifier = Modifier.padding(top = 10.dp))
                Text(tr("Cuộc gọi đã hơn 5 phút. Kẻ gian hay bảo nạn nhân mở ngân hàng để chuyển tiền.",
                    "The call has lasted over 5 minutes. Scammers often tell victims to open their bank to send money."),
                    style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FpIcons.Send, null, tint = Fp.Ok, modifier = Modifier.size(20.dp))
                    Text(tr("Đã báo khẩn cho con Minh", "Minh has been alerted"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ok)
                }
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FpButton(endLabel, { state.call(CallSource.Call) }, tone = Tone.Son, big = true, icon = FpIcons.PhoneOff)
                    FpButton(tr("Tôi biết người này", "I know this person"), { rule = false }, tone = Tone.Line)
                }
            }
        }
    }
}

@Composable
fun ZaloScreen(state: AppState) {
    var secs by remember { mutableIntStateOf(130) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    val callLabel = tr("GỌI CON", "CALL MY CHILD")
    NightCall(tr("Cuộc gọi video · Zalo", "Video call · Zalo"), tr("Đại úy Nguyễn Văn T.", "Captain Nguyễn Văn T."), mmss(secs), titleSize = 27) {
        Bubble(callLabel, FpIcons.Phone, son = false, top = 170.dp) { state.call(CallSource.Zalo) }
        Sheet {
            SheetTitle(tr("Người lạ gọi video qua Zalo", "A stranger is video calling you on Zalo"))
            SheetBody(tr("Đã báo khẩn cho con Minh. Ứng dụng không tự tắt được cuộc gọi Zalo, bác làm theo 2 bước:",
                "Minh has been alerted. The app cannot end Zalo calls by itself, so please do these 2 steps:"))
            Column(Modifier.padding(top = 6.dp)) {
                StepLine(1, tr("Bấm nút tròn màu đỏ ở cuối màn hình Zalo để tắt máy.", "Press the round red button at the bottom of the Zalo screen to hang up."))
                StepLine(2, tr("Bấm GỌI CON. Công an không bao giờ gọi video bắt chuyển tiền.", "Press CALL MY CHILD. Police never video call to ask for money."))
            }
            Stack { FpButton(callLabel, { state.call(CallSource.Zalo) }, big = true, icon = FpIcons.Phone) }
        }
    }
}

/* ======================= CALLING THE CHILD ======================= */

private data class Kid(val name: String, val initial: String, val phone: String)

@Composable
fun CallingScreen(state: AppState) {
    val kids = listOf(Kid("Minh", "M", "0912 345 678"), Kid("Lan", "L", "0987 654 321"))
    var who by remember { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(20) }
    var talking by remember { mutableStateOf(false) }
    var talk by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (talking) { talk++; continue }
            left--
            if (left <= 0) {
                if (who == 0) { who = 1; left = 20 } else { state.go(Screen.DontPay); return@LaunchedEffect }
            }
            // Demo: Minh picks up after 6 seconds.
            if (who == 0 && left == 14) talking = true
        }
    }

    val kid = kids[who]
    val role = if (who == 0) tr("Con trai", "Son") else tr("Con gái", "Daughter")
    val done = when (state.callSource) {
        CallSource.Call -> listOf(
            tr("Đã tắt cuộc gọi lạ", "The unknown call was ended"),
            tr("Đã báo cho Minh: số 0283 456 7890, gọi 6 phút", "Minh was told: 0283 456 7890, 6-minute call"),
            tr("Đã chặn số này trong 24 giờ", "This number is blocked for 24 hours"),
        )
        CallSource.Ble -> listOf(tr("Đã báo cho Minh: bác vừa bấm nút SOS", "Minh was told: you pressed the SOS button"))
        else -> emptyList()
    }

    Column(Modifier.fillMaxSize().background(Fp.Lam).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Ripple(kid.initial, animate = !talking, modifier = Modifier.padding(top = 56.dp))
            Text(
                if (talking) tr("Đang nói với ${kid.name}", "Talking with ${kid.name}") else tr("Đang gọi ${kid.name}", "Calling ${kid.name}"),
                style = FpType.Headline.copy(fontSize = 30.sp, lineHeight = 36.sp), color = Fp.White, modifier = Modifier.padding(top = 26.dp),
            )
            Text(
                if (talking) mmss(talk) else "$role · ${kid.phone}",
                style = FpType.Body.copy(fontFeatureSettings = "tnum"), color = Fp.LamSoft, modifier = Modifier.padding(top = 4.dp),
            )
            if (!talking) {
                Text(
                    if (who == 0) tr("Chưa nghe máy? Sau $left giây sẽ gọi Lan", "No answer? Calling Lan in $left seconds")
                    else tr("Lan chưa nghe. Thử lại sau $left giây", "Lan has not answered. Retrying in $left seconds"),
                    style = FpType.Label.copy(fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum"), color = Fp.LamSoft,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (done.isNotEmpty()) {
                Column(
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp).fillMaxWidth()
                        .background(Fp.LamDeep, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    done.forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(FpIcons.Check, null, tint = Fp.OkDot, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                            Text(line, style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Color(0xFFE3EAF8))
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp, top = 12.dp)) {
            FpButton(
                if (talking) tr("Kết thúc", "End call") else tr("Dừng gọi", "Stop calling"),
                { state.go(if (talking) Screen.Today else Screen.DontPay) },
                tone = Tone.Son, icon = FpIcons.PhoneOff,
            )
        }
    }
}

/** The bowl rims ripple outward while the phone rings the child. */
@Composable
private fun Ripple(initial: String, animate: Boolean, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "rims")
    val waves = (0..2).map { i ->
        inf.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart, StartOffset(i * 800)),
            label = "rim$i",
        )
    }
    Box(modifier.size(250.dp), contentAlignment = Alignment.Center) {
        if (animate) {
            waves.forEach { w ->
                val p = w.value
                val a = if (p < .25f) p / .25f * .9f else (1f - p) / .75f * .9f
                Box(Modifier.size(250.dp).scale(.55f + .57f * p).alpha(a).border(1.5.dp, Fp.Rim, CircleShape))
            }
        } else {
            Box(Modifier.size(250.dp).border(1.5.dp, Fp.Rim, CircleShape))
            Box(Modifier.size(206.dp).alpha(.5f).border(1.5.dp, Fp.Rim, CircleShape))
            Box(Modifier.size(162.dp).alpha(.8f).border(1.5.dp, Fp.Rim, CircleShape))
        }
        Box(Modifier.size(140.dp).background(Fp.White, CircleShape), contentAlignment = Alignment.Center) {
            Text(initial, style = FpType.Display.copy(fontSize = 58.sp, lineHeight = 60.sp), color = Fp.Lam)
        }
    }
}

/* ======================= FULL-PAGE ALERTS ======================= */

@Composable
private fun Huge(text: String, son: Boolean = false) =
    Text(text, style = FpType.Display, color = if (son) Fp.SonInk else Fp.LamDeep, modifier = Modifier.padding(top = 28.dp))

@Composable
fun DontPayScreen(state: AppState) {
    Column(Modifier.fillMaxSize().background(Fp.Glaze)) {
        RimHeader {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(FpIcons.Shield, null, tint = Fp.White, modifier = Modifier.size(28.dp))
                Text(tr("Bác đã an toàn", "You are safe"), style = FpType.Headline.copy(fontSize = 24.sp), color = Fp.White)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            Huge(tr("Đừng chuyển tiền.", "Don't send any money."))
            Lead(tr("Con Minh đang gọi lại cho bác ngay. Số vừa gọi đã bị chặn 24 giờ.", "Minh is calling you back now. The number that called you is blocked for 24 hours."))
            Rules {
                RuleRow(FpIcons.Bank, DotTone.Lam, tr("Công an và ngân hàng không bao giờ bảo chuyển tiền qua điện thoại.", "Police and banks never ask you to send money over the phone."))
                RuleRow(FpIcons.Key, DotTone.Lam, tr("Không đọc mã OTP cho bất kỳ ai.", "Never read your OTP code to anyone."))
                RuleRow(FpIcons.Package, DotTone.Lam, tr("Không cài ứng dụng theo lời người lạ.", "Never install an app because a stranger told you to."))
            }
        }
        Foot {
            FpButton(tr("Về màn hình chính", "Back to home"), { state.go(Screen.Today) }, big = true)
            FpButton(tr("Tôi đã lỡ chuyển tiền", "I already sent money"), { state.go(Screen.Lost) }, tone = Tone.LineSon)
        }
    }
}

@Composable
fun LinkBlockedScreen(state: AppState) {
    Column(Modifier.fillMaxSize().background(Fp.Glaze).statusBarsPadding()) {
        Row(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp).fillMaxWidth().height(52.dp)
                .background(Fp.White, CircleShape).border(1.dp, Fp.Line, CircleShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(FpIcons.Alert, null, tint = Fp.Son, modifier = Modifier.size(22.dp))
            Text("vneid-gov.com/xac-thuc", style = FpType.Body.copy(textDecoration = TextDecoration.LineThrough), color = Fp.Son, maxLines = 1)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            Box(Modifier.padding(top = 34.dp)) { IconDot(FpIcons.Unlink, DotTone.Son, 84.dp) }
            Huge(tr("Trang này là lừa đảo.", "This page is a scam."), son = true)
            Lead(tr("Đây là trang giả VNeID để lấy mật khẩu và mã OTP của bác. FamilyProtect đã chặn trang này.",
                "This is a fake VNeID page made to steal your password and OTP code. FamilyProtect blocked it."))
            Rules {
                RuleRow(FpIcons.Shield, DotTone.Ok, tr("Bác chưa nhập gì, thông tin vẫn an toàn.", "You did not type anything. Your information is safe."))
                RuleRow(FpIcons.Send, DotTone.Lam, tr("Đã báo cho con Minh lúc 9:12.", "Minh was told at 9:12."))
            }
        }
        Foot { FpButton(tr("Quay lại an toàn", "Go back to safety"), { state.go(Screen.Today) }, big = true) }
    }
}

@Composable
fun ApkScreen(state: AppState) {
    val removed = tr("Đã gỡ ứng dụng. Đã báo cho Minh.", "App removed. Minh has been told.")
    Column(Modifier.fillMaxSize().background(Fp.Glaze)) {
        RimHeader(color = Fp.Son) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(FpIcons.Alert, null, tint = Fp.White, modifier = Modifier.size(28.dp))
                Text(tr("Ứng dụng nguy hiểm", "Dangerous app"), style = FpType.Headline.copy(fontSize = 23.sp), color = Fp.White)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            Row(
                Modifier.padding(top = 22.dp).fillMaxWidth().background(Fp.White, RoundedCornerShape(16.dp))
                    .border(1.dp, Fp.Line, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(56.dp).background(Fp.Glaze2, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(FpIcons.Package, null, tint = Fp.Ink2, modifier = Modifier.size(28.dp))
                }
                Column {
                    Text(tr("VNeID Cập nhật", "VNeID Update"), style = FpType.Body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text(tr("Cài từ tin nhắn Zalo, không phải CH Play", "Installed from a Zalo message, not from Google Play"),
                        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Son, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Text(tr("Ứng dụng này xin quyền:", "This app asks to:"), style = FpType.Body.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 20.dp))
            Column(Modifier.padding(top = 4.dp)) {
                RuleRow(FpIcons.Message, DotTone.Son, tr("Đọc tin nhắn của bác", "Read your messages"))
                RuleRow(FpIcons.Layers, DotTone.Son, tr("Hiện đè lên ứng dụng khác", "Draw over other apps"))
                RuleRow(FpIcons.Hand, DotTone.Son, tr("Điều khiển điện thoại (Trợ năng)", "Control your phone (Accessibility)"))
            }
            Text(tr("Kẻ gian dùng các quyền này để đọc mã OTP và rút tiền. Đã báo cho con Minh.",
                "Scammers use these permissions to read OTP codes and take money. Minh has been told."),
                style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        }
        Foot {
            FpButton(tr("Gỡ ứng dụng này", "Remove this app"), { state.go(Screen.Today); state.say(removed) }, tone = Tone.Son, big = true)
            FpButton(tr("Gọi con hỏi trước", "Ask my child first"), { state.call(CallSource.Home) }, tone = Tone.Line, icon = FpIcons.Phone)
        }
    }
}

@Composable
fun LostMoneyScreen(state: AppState) {
    val calling = tr("Đang gọi…", "Calling…")
    Column(Modifier.fillMaxSize().background(Fp.Glaze)) {
        RimHeader {
            BackLink { state.back() }
            Text(tr("Bác đã lỡ chuyển tiền?", "Did you send money by mistake?"), style = FpType.Headline, color = Fp.White)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 22.dp)) {
            Lead(tr("Làm ngay 3 việc này. Càng sớm càng dễ lấy lại tiền.", "Do these 3 things now. The sooner, the better the chance to get it back."))
            Spacer(Modifier.height(8.dp))
            NumberedCall(1, tr("Gọi ngân hàng khóa tài khoản", "Call your bank to lock the account"), "Agribank · 1900 558 818", son = true) { state.say(calling) }
            NumberedCall(2, tr("Gọi con Minh", "Call Minh"), "0912 345 678") { state.call(CallSource.Home) }
            NumberedCall(3, tr("Báo công an", "Report to the police"), "113") { state.say(calling) }
            Text(tr("Giữ lại tin nhắn và số điện thoại của kẻ gian, đừng xóa. Minh đã nhận được thông báo.",
                "Keep the scammer's messages and phone number, do not delete them. Minh has been notified."),
                style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 18.dp, bottom = 30.dp))
        }
    }
}

@Composable
private fun NumberedCall(n: Int, title: String, sub: String, son: Boolean = false, onCall: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(38.dp).border(2.dp, Fp.Lam, CircleShape), contentAlignment = Alignment.Center) {
                Text("$n", style = FpType.Body.copy(fontWeight = FontWeight.ExtraBold), color = Fp.Lam)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Text(sub, style = FpType.Label.copy(fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum"), color = Fp.Ink2)
            }
            RingButton(title, onCall, son = son)
        }
        HRule()
    }
}
