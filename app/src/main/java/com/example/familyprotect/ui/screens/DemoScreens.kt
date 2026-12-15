package com.example.familyprotect.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.risk.RiskSessionManager
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.core.verification.VerificationSource
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

/*
 * Illustration screens for the demo video. They stand in for other apps
 * (a chat app, the browser, a banking app) so the video can show the moment
 * FamilyProtect steps in. None of them is a real app.
 */

private val ChatBlue = Color(0xFF1677FF)
private val ChatBg = Color(0xFFE4EAF1)
private val BankNavy = Color(0xFF14365C)

/* ======================= CHAT (illustration) ======================= */

private sealed interface Msg {
    data class Text(val text: String) : Msg
    data class Link(val text: String, val url: String) : Msg
    data class File(val name: String, val size: String) : Msg
}

@Composable
fun ChatScreen(state: AppState) {
    val flow = state.chatFlow
    val intro = listOf(
        Msg.Text(tr("Chào bà Hoa. Tôi là Đại úy Nguyễn Văn T., Công an quận Hoàn Kiếm.", "Hello Mrs Hoa. I am Captain Nguyễn Văn T., Hoàn Kiếm District Police.")),
        Msg.Text(tr("Tài khoản ngân hàng của bà đang liên quan đến một vụ án rửa tiền.", "Your bank account is linked to a money laundering case.")),
    )
    val last: List<Msg> = when (flow) {
        ChatFlow.Call -> listOf(Msg.Text(tr("Tôi sẽ gọi video để làm việc trực tiếp. Bà không được báo cho người nhà.", "I will video call you now. Do not tell your family.")))
        ChatFlow.Link -> listOf(
            Msg.Text(tr("Bà cần xác thực lại định danh điện tử trước 17:00 hôm nay, nếu không tài khoản sẽ bị khóa.", "You must re-verify your digital ID before 17:00 today or the account will be locked.")),
            Msg.Link(tr("Xác thực tại đây:", "Verify here:"), "https://vneid-gov.com/xac-thuc"),
        )
        ChatFlow.Apk -> listOf(
            Msg.Text(tr("Bà cài bản VNeID cập nhật này để cơ quan điều tra xác minh.", "Install this VNeID update so investigators can verify you.")),
            Msg.File("VNeID_CapNhat.apk", "12,4 MB"),
        )
    }
    val all = intro + last
    var shown by remember(flow) { mutableIntStateOf(1) }
    var typing by remember(flow) { mutableStateOf(false) }
    var installAsk by remember(flow) { mutableStateOf(false) }
    var ringing by remember(flow) { mutableStateOf(false) }

    LaunchedEffect(flow) {
        while (shown < all.size) {
            delay(700); typing = true
            delay(1300); typing = false; shown++
        }
        if (flow == ChatFlow.Call) { delay(1800); ringing = true; delay(2600); state.go(Screen.Zalo) }
    }

    Box(Modifier.fillMaxSize().background(ChatBg)) {
        Column(Modifier.fillMaxSize()) {
            // Header
            Row(
                Modifier.fillMaxWidth().background(ChatBlue).statusBarsPadding().height(60.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(FpIcons.Back, null, tint = Fp.White, modifier = Modifier.padding(8.dp).size(26.dp))
                Box(Modifier.size(40.dp).background(Color(0xFF6C8EBF), CircleShape), contentAlignment = Alignment.Center) {
                    Text("T", style = FpType.Title, color = Fp.White)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(tr("Nguyễn Văn T.", "Nguyễn Văn T."), style = FpType.Title, color = Fp.White, maxLines = 1)
                    Text(tr("Người lạ · Vừa truy cập", "Stranger · Active now"), style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.White.copy(alpha = .85f))
                }
                Icon(FpIcons.Phone, null, tint = Fp.White, modifier = Modifier.padding(10.dp).size(24.dp))
                Icon(FpIcons.Video, null, tint = Fp.White, modifier = Modifier.padding(10.dp).size(26.dp))
            }
            // Stranger banner, as chat apps show for non-friends
            Text(
                tr("Người này không có trong danh bạ của bạn", "This person is not in your contacts"),
                style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2,
                modifier = Modifier.fillMaxWidth().background(Fp.White).padding(horizontal = 16.dp, vertical = 10.dp),
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("09:12", style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.Ink3,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 4.dp))
                all.take(shown).forEach { m -> Bubble(m) { installAsk = true; if (m is Msg.Link) state.go(Screen.Browser) } }
                if (typing) Text(tr("Đang soạn tin…", "Typing…"), style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.Ink3, modifier = Modifier.padding(start = 4.dp))
            }
            // Composer
            Row(
                Modifier.fillMaxWidth().background(Fp.White).navigationBarsPadding().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("Tin nhắn", "Message"), style = FpType.Body, color = Fp.Ink3, modifier = Modifier.weight(1f))
                Icon(FpIcons.Send, null, tint = ChatBlue, modifier = Modifier.size(24.dp))
            }
        }
        if (ringing) IncomingVideo()
        if (installAsk && flow == ChatFlow.Apk) InstallDialog(onCancel = { installAsk = false }, onInstall = { state.go(Screen.Apk) })
    }
}

@Composable
private fun Bubble(m: Msg, onTap: () -> Unit) {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { on = true }
    AnimatedVisibility(on, enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { it / 3 }) {
        Box(Modifier.fillMaxWidth(.84f)) {
            Column(
                Modifier.background(Fp.White, RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp))
                    .then(if (m !is Msg.Text) Modifier.clickable(onClick = onTap) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                when (m) {
                    is Msg.Text -> Text(m.text, style = FpType.Body, color = Fp.Ink)
                    is Msg.Link -> {
                        Text(m.text, style = FpType.Body, color = Fp.Ink)
                        Text(m.url, style = FpType.Body.copy(textDecoration = TextDecoration.Underline), color = ChatBlue)
                    }
                    is Msg.File -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(48.dp).background(Color(0xFF3DDC84), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            Icon(FpIcons.Package, null, tint = Fp.White, modifier = Modifier.size(26.dp))
                        }
                        Column {
                            Text(m.name, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                            Text(m.size + tr(" · Nhấn để tải", " · Tap to download"), style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2)
                        }
                    }
                }
            }
        }
    }
}

/** The chat app's incoming video call, shown full screen for a moment. */
@Composable
private fun IncomingVideo() {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0E2A52)).statusBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tr("Cuộc gọi video đến", "Incoming video call"), style = FpType.Label, color = Fp.White.copy(alpha = .8f), modifier = Modifier.padding(top = 60.dp))
        Box(Modifier.padding(top = 36.dp).size(112.dp).background(Color(0xFF6C8EBF), CircleShape), contentAlignment = Alignment.Center) {
            Text("T", style = FpType.Display.copy(fontSize = 44.sp, lineHeight = 48.sp), color = Fp.White)
        }
        Text(tr("Nguyễn Văn T.", "Nguyễn Văn T."), style = FpType.Headline.copy(fontSize = 28.sp, lineHeight = 34.sp), color = Fp.White, modifier = Modifier.padding(top = 20.dp))
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(start = 60.dp, end = 60.dp, bottom = 60.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SysCircle(FpIcons.PhoneOff, Fp.CallRed, 72.dp, 1f)
            SysCircle(FpIcons.Video, Fp.CallGreen, 72.dp, 1f)
        }
    }
}

/** Android's package installer prompt, as it looks before FamilyProtect steps in. */
@Composable
private fun InstallDialog(onCancel: () -> Unit, onInstall: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
        AnimatedVisibility(true, enter = scaleIn(initialScale = .9f) + fadeIn()) {
            Column(
                Modifier.padding(horizontal = 28.dp).fillMaxWidth().background(Color(0xFFF3F1F6), RoundedCornerShape(28.dp))
                    .clickable(enabled = false) {}.padding(24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).background(Color(0xFFD7263D), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        Icon(FpIcons.Shield, null, tint = Fp.White, modifier = Modifier.size(24.dp))
                    }
                    Text(tr("VNeID Cập nhật", "VNeID Update"), style = FpType.Title)
                }
                Text(tr("Bạn có muốn cài đặt ứng dụng này không?", "Do you want to install this app?"), style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 16.dp))
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.End) {
                    Text(tr("Hủy", "Cancel"), style = FpType.Button, color = Color(0xFF5B4BA0), modifier = Modifier.clip(CircleShape).clickable(onClick = onCancel).padding(horizontal = 16.dp, vertical = 10.dp))
                    Text(tr("Cài đặt", "Install"), style = FpType.Button, color = Color(0xFF5B4BA0), modifier = Modifier.clip(CircleShape).clickable(onClick = onInstall).padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
        }
    }
}

/* ======================= BROWSER (illustration) ======================= */

@Composable
fun BrowserScreen(state: AppState) {
    var go by remember { mutableStateOf(false) }
    val p by animateFloatAsState(if (go) .8f else .05f, tween(1500, easing = LinearEasing), label = "load")
    LaunchedEffect(Unit) { go = true; delay(1700); state.go(Screen.Link) }
    Column(Modifier.fillMaxSize().background(Fp.White).statusBarsPadding()) {
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp).fillMaxWidth().height(48.dp)
                .background(Color(0xFFEFF1F4), CircleShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(FpIcons.Info, null, tint = Fp.Ink2, modifier = Modifier.size(20.dp))
            Text("vneid-gov.com/xac-thuc", style = FpType.Label, color = Fp.Ink, maxLines = 1)
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).background(Fp.Line)) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(Color(0xFF1A73E8)))
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color(0xFF1A73E8), strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
        }
    }
}

/* ======================= BANKING APP (illustration) ======================= */

@Composable
fun BankScreen(state: AppState) {
    if (state.args["real"] == "1" && !state.demoMode) {
        RealBankRiskScreen(state)
        return
    }
    var secs by remember { mutableIntStateOf(349) }
    var amount by remember { mutableStateOf("") }
    var risk by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    LaunchedEffect(Unit) {
        delay(900)
        for (c in "50000000") { amount += c; delay(140) }
        delay(500); risk = true
    }
    val shownAmount = if (amount.isEmpty()) "" else "%,d".format(amount.toLong()).replace(',', '.') + " đ"

    Box(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(BankNavy).statusBarsPadding()) {
                // Ongoing call chip, as Android shows it over any app
                Row(
                    Modifier.padding(start = 16.dp, top = 6.dp).background(Fp.CallGreen, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Phone, null, tint = Fp.White, modifier = Modifier.size(15.dp))
                    Text("0283 456 7890 · " + "%02d:%02d".format(secs / 60, secs % 60), style = FpType.Small.copy(fontFeatureSettings = "tnum"), color = Fp.White)
                }
                Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(FpIcons.Back, null, tint = Fp.White, modifier = Modifier.padding(8.dp).size(26.dp))
                    Text(tr("Chuyển tiền", "Transfer"), style = FpType.Title, color = Fp.White, modifier = Modifier.weight(1f))
                    Icon(FpIcons.Bank, null, tint = Fp.White, modifier = Modifier.padding(10.dp).size(24.dp))
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.fillMaxWidth().background(Fp.White, CardShape).padding(16.dp)) {
                    Text(tr("Tài khoản nguồn", "From account"), style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2)
                    Text("1500 2050 12345", style = FpType.Title.copy(fontFeatureSettings = "tnum"), modifier = Modifier.padding(top = 2.dp))
                    Text(tr("Số dư: 186.450.000 đ", "Balance: 186,450,000 VND"), style = FpType.Label, color = Fp.Ink2, modifier = Modifier.padding(top = 2.dp))
                }
                Column(Modifier.fillMaxWidth().background(Fp.White, CardShape)) {
                    BankField(tr("Ngân hàng nhận", "Recipient bank"), tr("Ngân hàng TMCP Á Châu", "Asia Commercial Bank"))
                    BankField(tr("Số tài khoản nhận", "Recipient account"), "0451 0003 98765")
                    BankField(tr("Tên người nhận", "Recipient name"), "NGUYEN VAN T")
                    BankField(tr("Số tiền", "Amount"), shownAmount, strong = true)
                    BankField(tr("Nội dung", "Message"), "Xac minh tai khoan", last = true)
                }
                Box(Modifier.fillMaxWidth().height(56.dp).background(BankNavy, CardShape), contentAlignment = Alignment.Center) {
                    Text(tr("Tiếp tục", "Continue"), style = FpType.Button, color = Fp.White)
                }
            }
        }
        BankRiskCard(state, risk) { risk = false }
    }
}

@Composable
private fun RealBankRiskScreen(state: AppState) {
    val bank = state.args["bank"]?.takeIf { it.isNotBlank() } ?: tr("ứng dụng ngân hàng", "a banking app")
    val phone = state.args["phone"]?.takeIf { it.isNotBlank() } ?: tr("Số lạ", "Unknown number")
    val sessionId = state.args["sessionId"]
    val sessionReasons = state.args["reasons"]
        ?.split("\n")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()
    val secretQuestion by FamilyStore.secretQuestionFlow.collectAsState()
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val childName = contacts.firstOrNull()?.name ?: tr("người thân", "family")
    var whyExpanded by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            EmergencyHero(
                kicker = tr("Tạm dừng để kiểm tra", "Pause and check"),
                headline = tr("Bạn đang nghe số lạ và mở $bank", "Unknown call active while opening $bank"),
                why = tr(
                    "Đừng chuyển tiền hay đọc OTP lúc này. Hãy nhờ người thân kiểm tra cùng bạn trước.",
                    "Do not transfer money or share OTPs right now. Ask family to help you check first.",
                ),
                icon = FpIcons.Bank,
            )

            Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                val mainActionLabel = if (paired || state.demoMode) {
                    tr("Nhờ $childName giúp ngay", "Ask $childName for help")
                } else {
                    tr("Kiểm tra ngay", "Check now")
                }
                val helpTitle = tr("Đang mở $bank khi nghe cuộc gọi số lạ $phone.", "Opened $bank during call with unknown number $phone.")
                val helpReasons = sessionReasons.ifEmpty {
                    listOf(tr("Cần gọi kiểm tra trước khi chuyển tiền", "Check before sending money"))
                }

                FpButton(
                    text = mainActionLabel,
                    onClick = {
                        if (paired || state.demoMode) {
                            state.openSupportPreview(helpTitle, helpReasons)
                        } else {
                            state.openAdaptiveVerify(
                                rawInput = "$helpTitle ${sessionReasons.joinToString(". ")}",
                                scenarioOverride = VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
                                source = VerificationSource.BANK_SESSION_ALERT,
                            )
                        }
                    },
                    tone = Tone.Danger,
                    icon = if (paired || state.demoMode) FpIcons.Send else FpIcons.ShieldOk,
                    big = true,
                )
                Spacer(Modifier.height(10.dp))
                FpButton(
                    text = tr("Tôi muốn tự kiểm tra", "I'll check it myself"),
                    onClick = {
                        state.openAdaptiveVerify(
                            rawInput = "$helpTitle ${sessionReasons.joinToString(". ")}",
                            scenarioOverride = VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
                            source = VerificationSource.BANK_SESSION_ALERT,
                        )
                    },
                    tone = Tone.Outline,
                    icon = FpIcons.Phone,
                )

                Spacer(Modifier.height(18.dp))
                Divider()
                CollapsibleDisclosure(
                    title = tr("Vì sao có cảnh báo này?", "Why am I seeing this warning?"),
                    expanded = whyExpanded,
                    onToggle = { whyExpanded = !whyExpanded },
                ) {
                    Text(
                        tr(
                            "Số $phone đang gọi không nằm trong danh bạ. Kẻ lừa đảo thường thúc ép mở app ngân hàng và thao tác ngay trong cuộc gọi.",
                            "Number $phone is not in your contacts. Scammers often push victims to open banking apps during a call.",
                        ),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                    sessionReasons.take(3).forEach { reason ->
                        Text("• $reason", style = FpType.Small, color = Fp.Ink)
                    }
                    if (secretQuestion.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        CrossVerifyCard(question = secretQuestion)
                    }
                    Text(
                        tr(
                            "Cảnh báo chỉ chạy trên máy của bạn và chỉ gửi tóm tắt khi bạn chủ động bấm Nhờ giúp.",
                            "Alerts run locally on this device and only share a summary if you tap Ask for help.",
                        ),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                }
            }
        }
        Foot {
            FpButton(
                tr("Tôi biết người gọi (Đóng)", "I know this caller (Dismiss)"),
                onClick = {
                    RiskSessionManager.dismissSession(sessionId)
                    state.go(Screen.Home)
                },
                tone = Tone.Neutral,
            )
        }
    }
}

@Composable
private fun BankField(label: String, value: String, strong: Boolean = false, last: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(label, style = FpType.Small.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2)
        Text(
            value.ifEmpty { " " },
            style = (if (strong) FpType.Headline else FpType.Body).copy(fontFeatureSettings = "tnum"),
            color = if (strong) BankNavy else Fp.Ink, modifier = Modifier.padding(top = 2.dp),
        )
    }
    if (!last) Divider(16.dp)
}
