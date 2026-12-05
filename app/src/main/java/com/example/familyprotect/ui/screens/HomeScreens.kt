package com.example.familyprotect.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.ui.AppState
import com.example.familyprotect.ui.BottomNav
import com.example.familyprotect.ui.BowlCallButton
import com.example.familyprotect.ui.CallSource
import com.example.familyprotect.ui.DotTone
import com.example.familyprotect.ui.FpButton
import com.example.familyprotect.ui.FpIcons
import com.example.familyprotect.ui.HRule
import com.example.familyprotect.ui.IconDot
import com.example.familyprotect.ui.LangSwitch
import com.example.familyprotect.ui.QuickButton
import com.example.familyprotect.ui.RimHeader
import com.example.familyprotect.ui.RingButton
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.Section
import com.example.familyprotect.ui.SectionTitle
import com.example.familyprotect.ui.Tab
import com.example.familyprotect.ui.Tone
import com.example.familyprotect.ui.rich
import com.example.familyprotect.ui.tr
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType

private fun AppState.tab(t: Tab) = go(
    when (t) { Tab.Today -> Screen.Today; Tab.Week -> Screen.Week; Tab.Family -> Screen.Family }
)

@Composable
private fun TabPage(state: AppState, tab: Tab, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Fp.Glaze)) {
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { content() }
            // Keeps scrolled content from running under the status bar icons.
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Fp.Lam))
        }
        BottomNav(tab) { state.tab(it) }
    }
}

/* ======================= TODAY ======================= */

@Composable
fun TodayScreen(state: AppState) = TabPage(state, Tab.Today) {
    val callingLan = tr("Đang gọi Lan…", "Calling Lan…")
    RimHeader {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("Chào bác Hoa · Thứ Bảy, 5/12", "Hello, Mrs. Hoa · Sat, Dec 5"),
                style = FpType.Body, color = Fp.LamSoft, modifier = Modifier.weight(1f),
            )
            LangSwitch(state.lang, state::changeLang)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Box(Modifier.size(22.dp).background(Fp.OkDot.copy(alpha = .25f), CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(14.dp).background(Fp.OkDot, CircleShape))
            }
            Spacer(Modifier.width(10.dp))
            Text(tr("Đang bảo vệ", "Protected"), style = FpType.Headline.copy(fontSize = 24.sp), color = Fp.White)
        }
    }

    Section(top = 22.dp) {
        Text(rich(tr("**Hôm nay yên ổn.** Bác không cần làm gì thêm.", "**A quiet day.** Nothing for you to do.")), style = FpType.BodyLarge)
        Spacer(Modifier.height(12.dp))
        Figures(
            listOf(
                Triple("2", tr("trang lừa đảo đã chặn", "scam pages blocked"), false),
                Triple("5", tr("cuộc gọi lạ đã lọc", "unknown calls screened"), false),
                Triple("0", tr("ứng dụng nguy hiểm", "dangerous apps"), true),
            )
        )
    }

    Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
        BowlCallButton(tr("Minh · con trai", "Minh · son"), onClick = { state.call(CallSource.Home) })
    }
    Text(
        tr("Bấm khi có người lạ bảo chuyển tiền.", "Press if a stranger asks you for money."),
        style = FpType.Body, color = Fp.Ink2, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(start = 30.dp, end = 30.dp, top = 14.dp),
    )
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickButton(tr("Gọi Lan", "Call Lan"), FpIcons.Phone, { state.say(callingLan) }, Modifier.weight(1f))
        QuickButton(tr("Báo mất tiền", "I lost money"), FpIcons.Siren, { state.go(Screen.Lost) }, Modifier.weight(1f), son = true)
    }

    Section {
        SectionTitle(tr("Việc đã làm hôm nay", "What we did today"))
        Spacer(Modifier.height(4.dp))
        TimelineEvent("09:12", FpIcons.Unlink, DotTone.Son,
            tr("Chặn trang giả VNeID", "Blocked a fake VNeID page"),
            tr("vneid-gov.com · mở từ tin nhắn Zalo. Đã báo con Minh.", "vneid-gov.com · opened from a Zalo message. Minh was told."),
        ) { state.go(Screen.Link) }
        TimelineEvent("08:47", FpIcons.Unlink, DotTone.Son,
            tr("Chặn link “phạt nguội”", "Blocked a “traffic fine” link"),
            tr("Link rút gọn bit.ly dẫn tới trang giả Cục CSGT.", "A bit.ly short link leading to a fake traffic police page."),
        ) { state.go(Screen.Link) }
        TimelineEvent("08:05", FpIcons.PhoneOff, DotTone.Lam,
            tr("Tự từ chối số 0899 123 456", "Auto-declined 0899 123 456"),
            tr("Số này nằm trong danh sách lừa đảo. Máy không đổ chuông.", "This number is on the scam list. Your phone never rang."),
        )
        TimelineEvent("07:30", FpIcons.Check, DotTone.Ok,
            tr("4 cuộc gọi lạ khác", "4 other unknown calls"),
            tr("Bác tự nghe máy. Không có dấu hiệu lừa đảo.", "You answered them. No signs of a scam."),
        )
    }

    Row(
        Modifier
            .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 28.dp)
            .fillMaxWidth()
            .background(Fp.Glaze2, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FpIcons.Pulse, null, tint = Fp.Ok, modifier = Modifier.size(24.dp))
        Text(
            tr("Bảo vệ đang chạy ngầm, cập nhật 9:40. Nút SOS cầm tay đã kết nối, pin 80%.",
                "Protection is running in the background, updated 9:40. Handheld SOS button connected, battery 80%."),
            style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2,
        )
    }
}

@Composable
private fun Figures(items: List<Triple<String, String, Boolean>>) {
    Column {
        HRule(Fp.Line2)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            items.forEachIndexed { i, (n, label, zero) ->
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Fp.Line))
                Column(Modifier.weight(1f).padding(start = if (i == 0) 0.dp else 12.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)) {
                    Text(n, style = FpType.Figure, color = if (zero) Fp.Ink3 else Fp.Lam)
                    Spacer(Modifier.height(4.dp))
                    Text(label, style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2)
                }
            }
        }
        HRule(Fp.Line2)
    }
}

@Composable
private fun TimelineEvent(time: String, icon: ImageVector, tone: DotTone, title: String, sub: String, onClick: (() -> Unit)? = null) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(time, style = FpType.Label.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), color = Fp.Ink2, modifier = Modifier.width(50.dp).padding(top = 9.dp))
            IconDot(icon, tone)
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold))
                Text(sub, style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2, modifier = Modifier.padding(top = 3.dp))
            }
            if (onClick != null) Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.padding(top = 10.dp).size(22.dp))
        }
        HRule()
    }
}

/* ======================= WEEK ======================= */

private val week = listOf(3, 5, 4, 9, 3, 7, null)
private const val TODAY = 5

@Composable
fun WeekScreen(state: AppState) = TabPage(state, Tab.Week) {
    RimHeader {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("30/11 – 6/12", "Nov 30 – Dec 6"), style = FpType.Body, color = Fp.LamSoft, modifier = Modifier.weight(1f))
            LangSwitch(state.lang, state::changeLang)
        }
        Text(tr("Tuần này của bác", "Your week"), style = FpType.Headline, color = Fp.White)
    }

    Section {
        Text(
            rich(tr("FamilyProtect đã ra tay **31 lần** tuần này. Bác bấm gọi con **1 lần**, và không mất đồng nào.",
                "FamilyProtect stepped in **31 times** this week. You called your child **once**, and no money was lost.")),
            style = FpType.BodyLarge,
        )
        WeekChart()
    }

    Section {
        SectionTitle(tr("Đã chặn những gì", "What was blocked"))
        Spacer(Modifier.height(12.dp))
        HRule(Fp.Line2)
        CountRow(FpIcons.Unlink, DotTone.Son, tr("Trang lừa đảo", "Scam pages"), 9)
        CountRow(FpIcons.PhoneOff, DotTone.Lam, tr("Cuộc gọi lạ đã lọc", "Unknown calls screened"), 18)
        CountRow(FpIcons.Message, DotTone.Amber, tr("Tin nhắn có link nguy hiểm", "Messages with dangerous links"), 3)
        CountRow(FpIcons.Package, DotTone.Son, tr("Ứng dụng nguy hiểm đã gỡ", "Dangerous apps removed"), 1)
    }

    Section {
        SectionTitle(tr("Lần đáng nhớ nhất", "The one that mattered"))
        Column(
            Modifier
                .padding(top = 14.dp)
                .fillMaxWidth()
                .background(Fp.White, RoundedCornerShape(16.dp))
                .border(1.dp, Fp.Line, RoundedCornerShape(16.dp))
                .padding(18.dp),
        ) {
            Text(tr("Thứ Năm 3/12 · 15:20", "Thursday Dec 3 · 3:20 PM"), style = FpType.Label.copy(fontWeight = FontWeight.Bold), color = Fp.Son)
            Text(
                tr("Số 0283 456 7890 xưng là công an, nói chuyện với bác 6 phút rồi bảo bác mở ứng dụng ngân hàng.",
                    "0283 456 7890 claimed to be the police, talked to you for 6 minutes, then told you to open your banking app."),
                style = FpType.Body, modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            listOf(
                tr("FamilyProtect cảnh báo ngay khi bác mở ứng dụng ngân hàng", "FamilyProtect warned you the moment the banking app opened"),
                tr("Bác bấm TẮT & GỌI CON, cuộc gọi bị ngắt", "You pressed END & CALL MY CHILD and the call was cut"),
                tr("Minh nghe máy sau 12 giây. Số kia bị chặn 24 giờ", "Minh answered in 12 seconds. The number is blocked for 24 hours"),
            ).forEachIndexed { i, s -> StepLine(i + 1, s) }
        }
    }

    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FpIcons.Send, null, tint = Fp.Lam, modifier = Modifier.size(24.dp))
        Text(
            tr("Minh và Lan cũng nhận bản tổng kết này qua Zalo vào tối Chủ nhật.", "Minh and Lan get this summary on Zalo every Sunday evening."),
            style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2,
        )
    }
}

/** Numbered step in lam, used where a sequence matters. Green stays for live status only. */
@Composable
fun StepLine(n: Int, text: String, onDark: Boolean = false) {
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(28.dp).background(if (onDark) Fp.White else Fp.Lam, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = FpType.Label.copy(fontWeight = FontWeight.Bold), color = if (onDark) Fp.Lam else Fp.White) }
        Text(text, style = FpType.Body, color = if (onDark) Fp.White else Fp.Ink2, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun CountRow(icon: ImageVector, tone: DotTone, label: String, n: Int) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconDot(icon, tone)
            Text(label, style = FpType.Body, modifier = Modifier.weight(1f))
            Text("$n", style = FpType.Title.copy(fontSize = 22.sp, fontFeatureSettings = "tnum"), color = Fp.Lam)
        }
        HRule()
    }
}

@Composable
private fun WeekChart() {
    val days = listOf(tr("T2", "Mon"), tr("T3", "Tue"), tr("T4", "Wed"), tr("T5", "Thu"), tr("T6", "Fri"), tr("T7", "Sat"), tr("CN", "Sun"))
    val full = listOf(
        tr("Thứ Hai 30/11", "Monday Nov 30"), tr("Thứ Ba 1/12", "Tuesday Dec 1"), tr("Thứ Tư 2/12", "Wednesday Dec 2"),
        tr("Thứ Năm 3/12", "Thursday Dec 3"), tr("Thứ Sáu 4/12", "Friday Dec 4"), tr("Hôm nay", "Today"), tr("Chủ nhật 6/12", "Sunday Dec 6"),
    )
    val timesFmt = tr("%d lần", "%d times")
    val notYet = tr("chưa tới", "not yet")
    val peak = week.indices.maxBy { week[it] ?: -1 }
    var picked by remember { mutableIntStateOf(peak) }
    var grown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grown = true }
    val grow by animateFloatAsState(if (grown) 1f else 0f, tween(700), label = "grow")

    // Picked-day readout replaces a hover tooltip: tap any bar.
    Text(
        "${full[picked]} · ${week[picked]?.let { timesFmt.format(it) } ?: notYet}",
        style = FpType.Label.copy(fontWeight = FontWeight.Bold),
        color = Fp.Ink,
        modifier = Modifier.padding(top = 18.dp),
    )
    Row(
        Modifier.fillMaxWidth().height(170.dp).padding(top = 26.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        week.forEachIndexed { i, v ->
            val label = "${full[i]}: ${v?.let { timesFmt.format(it) } ?: notYet}"
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { contentDescription = label }
                    .clickable(role = Role.Button) { picked = i },
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (v == null) {
                    Box(Modifier.width(28.dp).height(2.dp).background(Fp.Line2))
                } else {
                    val frac = v / 10f * grow
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (i == peak || i == TODAY || i == picked) {
                            Text("$v", style = FpType.Label.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
                            Spacer(Modifier.height(4.dp))
                        }
                        Box(
                            Modifier
                                .width(28.dp)
                                .height((120 * frac).dp)
                                .background(if (i == picked) Fp.LamDeep else Fp.Lam, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                        )
                    }
                }
            }
        }
    }
    HRule(Fp.Line2)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEachIndexed { i, d ->
            Text(
                d,
                style = FpType.Label.copy(fontWeight = if (i == TODAY) FontWeight.ExtraBold else FontWeight.Normal),
                color = if (i == TODAY) Fp.Lam else Fp.Ink2,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/* ======================= FAMILY ======================= */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyScreen(state: AppState) = TabPage(state, Tab.Family) {
    val callingLan = tr("Đang gọi Lan…", "Calling Lan…")
    RimHeader {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Những người bác tin", "People you trust"), style = FpType.Body, color = Fp.LamSoft, modifier = Modifier.weight(1f))
            LangSwitch(state.lang, state::changeLang)
        }
        Text(tr("Gia đình", "Family"), style = FpType.Headline, color = Fp.White)
    }

    Section {
        SectionTitle(tr("Khi bấm GỌI CON", "When you press CALL MY CHILD"))
        Person("M", 1, tr("Minh · con trai", "Minh · son"), "0912 345 678") {
            RingButton(tr("Gọi Minh", "Call Minh"), { state.call(CallSource.Home) })
        }
        Person("L", 2, tr("Lan · con gái", "Lan · daughter"), "0987 654 321") {
            RingButton(tr("Gọi Lan", "Call Lan"), { state.say(callingLan) })
        }
        Hint(tr("Nếu Minh không nghe sau 20 giây, máy tự gọi Lan.", "If Minh does not answer within 20 seconds, the phone calls Lan."))
    }

    Section {
        SectionTitle(tr("Người nhà, không bao giờ bị cảnh báo", "Family, never flagged"))
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Minh", "Lan", tr("Ông Tư", "Uncle Tư"), tr("Cô Hạnh", "Aunt Hạnh"), tr("Bác sĩ Phúc", "Dr. Phúc")).forEach {
                Text(
                    it, style = FpType.Label,
                    modifier = Modifier
                        .background(Fp.White, CircleShape)
                        .border(1.dp, Fp.Line2, CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }

    Section {
        SectionTitle(tr("Con thấy được gì?", "What can your children see?"))
        Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SeeCard(Modifier.weight(1f), FpIcons.Eye, tr("Con thấy", "They see"), true,
                listOf(tr("Cảnh báo lừa đảo", "Scam alerts"), tr("Số lạ và thời gian gọi khi bác bấm GỌI CON", "The unknown number and call length when you press CALL MY CHILD"), tr("Tổng kết tuần", "The weekly summary")))
            SeeCard(Modifier.weight(1f), FpIcons.EyeOff, tr("Con không thấy", "They never see"), false,
                listOf(tr("Nội dung tin nhắn", "Your messages"), tr("Ảnh, danh bạ", "Photos, contacts"), tr("Mật khẩu, số dư ngân hàng", "Passwords, bank balance")))
        }
        Hint(tr("Bác là người đồng ý, và bác có thể tắt bất cứ lúc nào.", "You are the one who consents, and you can turn it off at any time."))
    }

    Section {
        SectionTitle(tr("Nút SOS cầm tay", "Handheld SOS button"))
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconDot(FpIcons.Bluetooth, DotTone.Lam, 52.dp)
            Column(Modifier.weight(1f)) {
                Text(tr("Đã kết nối", "Connected"), style = FpType.Body.copy(fontWeight = FontWeight.Bold))
                Text(tr("Pin 80% · bấm 1 lần là gọi con", "Battery 80% · one press calls your child"), style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2)
            }
        }
        FpButton(tr("Bấm thử nút", "Test the button"), { state.call(CallSource.Ble) }, tone = Tone.Line)
    }

    Section {
        SectionTitle(tr("Lỡ chuyển tiền?", "Sent money by mistake?"))
        Hint(tr("Mở ngay số khóa tài khoản của ngân hàng bác đang dùng.", "Get your bank's account-lock hotline right away."))
        Spacer(Modifier.height(14.dp))
        FpButton(tr("Báo mất tiền", "I lost money"), { state.go(Screen.Lost) }, tone = Tone.LineSon, icon = FpIcons.Siren)
    }

    DemoPanel(state)
}

@Composable
private fun Person(initial: String, order: Int, name: String, phone: String, trailing: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(52.dp).background(Fp.LamTint, CircleShape), contentAlignment = Alignment.Center) {
                Text(initial, style = FpType.Title.copy(fontWeight = FontWeight.ExtraBold), color = Fp.Lam)
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(26.dp).background(Fp.Glaze, CircleShape).padding(2.dp).background(Fp.Lam, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("$order", style = FpType.Label.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp), color = Fp.White) }
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = FpType.Body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Text(phone, style = FpType.Label.copy(fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum"), color = Fp.Ink2)
            }
            trailing()
        }
        HRule()
    }
}

@Composable
private fun SeeCard(modifier: Modifier, icon: ImageVector, title: String, yes: Boolean, items: List<String>) {
    Column(
        modifier
            .fillMaxHeight()
            .background(Fp.White, RoundedCornerShape(14.dp))
            .border(1.dp, Fp.Line, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = if (yes) Fp.Lam else Fp.Ink2, modifier = Modifier.size(22.dp))
            Text(title, style = FpType.Body.copy(fontWeight = FontWeight.Bold), color = if (yes) Fp.Lam else Fp.Ink2)
        }
        items.forEach { Text(it, style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
fun Hint(text: String) {
    Text(text, style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink2, modifier = Modifier.padding(top = 10.dp))
}

/** Demo-only list of the alert screens. The real app shows these when a background feature fires. */
@Composable
private fun DemoPanel(state: AppState) {
    Column(
        Modifier
            .padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 32.dp)
            .fillMaxWidth()
            .background(Fp.Glaze2, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(tr("Xem thử cảnh báo (bản demo)", "Preview alerts (demo)"), style = FpType.Body.copy(fontWeight = FontWeight.Bold), color = Fp.Ink2)
        Text(
            tr("Ứng dụng thật chỉ hiện các màn này khi chức năng ngầm phát hiện nguy hiểm.", "The real app shows these only when a background feature finds danger."),
            style = FpType.Label.copy(fontWeight = FontWeight.Normal), color = Fp.Ink3, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
        listOf(
            Triple(FpIcons.Phone, tr("Số lạ gọi đến", "Unknown number calling")) { state.go(Screen.Incoming) },
            Triple(FpIcons.Alert, tr("Đang gọi lâu + mở app ngân hàng", "Long call + banking app opened")) { state.go(Screen.InCall) },
            Triple(FpIcons.Video, tr("Cuộc gọi Zalo đáng ngờ", "Suspicious Zalo call")) { state.go(Screen.Zalo) },
            Triple(FpIcons.Bluetooth, tr("Bấm nút SOS cầm tay", "Press the handheld SOS button")) { state.call(CallSource.Ble) },
            Triple(FpIcons.Unlink, tr("Mở trang lừa đảo", "Opening a scam page")) { state.go(Screen.Link) },
            Triple(FpIcons.Package, tr("Cài ứng dụng nguy hiểm", "Installing a dangerous app")) { state.go(Screen.Apk) },
            Triple(FpIcons.Shield, tr("Màn đồng ý lần đầu", "First-launch consent")) { state.go(Screen.Consent) },
        ).forEachIndexed { i, (icon, label, go) ->
            if (i > 0) HRule(Fp.Line2)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = go),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(icon, null, tint = Fp.Lam, modifier = Modifier.size(22.dp))
                Text(label, style = FpType.Body, modifier = Modifier.weight(1f))
                Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.size(20.dp))
            }
        }
    }
}
