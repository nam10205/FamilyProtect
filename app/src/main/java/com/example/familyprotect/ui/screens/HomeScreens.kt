package com.example.familyprotect.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType

private fun AppState.tab(t: Tab) = go(
    when (t) { Tab.Home -> Screen.Home; Tab.Activity -> Screen.Activity; Tab.Family -> Screen.Family; Tab.Settings -> Screen.Settings }
)

@Composable
private fun TabPage(state: AppState, tab: Tab, bar: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        bar()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            content()
            Spacer(Modifier.height(24.dp))
        }
        BottomNav(tab) { state.tab(it) }
    }
}

/* ======================= HOME ======================= */

private data class Ev(val time: String, val icon: ImageVector, val tone: TileTone, val title: String, val sub: String, val target: Screen? = null)

@Composable
private fun todayEvents() = listOf(
    Ev("09:12", FpIcons.Unlink, TileTone.Brand,
        tr("Chặn trang web giả mạo VNeID", "Blocked a fake VNeID website"),
        tr("vneid-gov.com, mở từ tin nhắn Zalo", "vneid-gov.com, opened from a Zalo message"), Screen.Link),
    Ev("08:47", FpIcons.Unlink, TileTone.Brand,
        tr("Chặn đường link phạt nguội giả", "Blocked a fake traffic fine link"),
        tr("bit.ly dẫn tới trang giả mạo Cục CSGT", "bit.ly link to a fake traffic police page"), Screen.Link),
    Ev("08:05", FpIcons.PhoneOff, TileTone.Warn,
        tr("Từ chối cuộc gọi 0899 123 456", "Declined a call from 0899 123 456"),
        tr("Số nằm trong danh sách lừa đảo", "Number is on the scam list")),
    Ev("07:30", FpIcons.Phone, TileTone.Ok,
        tr("4 cuộc gọi từ số lạ", "4 calls from unknown numbers"),
        tr("Không phát hiện dấu hiệu lừa đảo", "No signs of fraud")),
)

@Composable
private fun EventRow(e: Ev, state: AppState, last: Boolean) {
    ListRow(
        e.title, "${e.time} · ${e.sub}", e.icon, e.tone,
        onClick = e.target?.let { { state.go(it) } }, divider = !last,
    )
}

@Composable
fun HomeScreen(state: AppState) = TabPage(state, Tab.Home, bar = { HomeBar(state) }) {
    Box {
        Box(Modifier.fillMaxWidth().height(96.dp).background(Fp.Brand))
        Column {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp)) {
                Text(tr("Xin chào,", "Welcome,"), style = FpType.Label, color = Fp.White.copy(alpha = .85f))
                Text("Nguyễn Thị Hoa", style = FpType.Headline.copy(fontSize = 24.sp, lineHeight = 30.sp), color = Fp.White)
            }
            StatusCard()
        }
    }

    // Emergency call: the one action that must be found without reading.
    Row(
        Modifier
            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(Fp.Brand)
            .clickable(role = Role.Button) { state.call(CallSource.Home) }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(52.dp).background(Fp.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(tr("Gọi người thân", "Call family"), style = FpType.Title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = Fp.White)
            Text(tr("Minh (con trai) · 0912 345 678", "Minh (son) · 0912 345 678"), style = FpType.Label, color = Fp.White.copy(alpha = .9f))
        }
        Icon(FpIcons.Chevron, null, tint = Fp.White, modifier = Modifier.size(24.dp))
    }

    SectionHeader(tr("Tiện ích", "Services"))
    ServiceGrid(state)

    SectionHeader(tr("Hoạt động hôm nay", "Today's activity"), tr("Xem tất cả", "View all")) { state.go(Screen.Activity) }
    FpCard(padding = 0.dp) {
        val ev = todayEvents().take(3)
        ev.forEachIndexed { i, e -> EventRow(e, state, i == ev.lastIndex) }
    }
    PartnerStrip(Modifier.padding(top = 28.dp))
}

@Composable
private fun HomeBar(state: AppState) {
    val none = tr("Không có thông báo mới", "No new notifications")
    Row(
        Modifier.fillMaxWidth().background(Fp.Brand).statusBarsPadding().height(60.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppMark(34.dp, onRed = true)
        Text("FamilyProtect", style = FpType.Title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = Fp.White, modifier = Modifier.weight(1f))
        IconBtn(FpIcons.Bell, tr("Thông báo", "Notifications"), { state.say(none) })
    }
}

@Composable
private fun StatusCard() {
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(FpIcons.ShieldOk, TileTone.Ok, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(tr("Đang được bảo vệ", "Protection is on"), style = FpType.Title.copy(fontWeight = FontWeight.Bold), color = Fp.Ok)
                Text(tr("Cập nhật 09:40, Thứ Bảy 05/12/2026", "Updated 09:40, Sat 05/12/2026"), style = FpType.Label, color = Fp.Ink2)
            }
        }
        Spacer(Modifier.height(14.dp))
        Divider()
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(IntrinsicSize.Min)) {
            listOf(
                "2" to tr("Trang lừa đảo đã chặn", "Scam sites blocked"),
                "5" to tr("Cuộc gọi lạ đã lọc", "Unknown calls screened"),
                "0" to tr("Ứng dụng nguy hiểm", "Harmful apps"),
            ).forEachIndexed { i, (n, label) ->
                if (i > 0) Box(Modifier.padding(horizontal = 10.dp).width(1.dp).fillMaxHeight().background(Fp.Line))
                Column(Modifier.weight(1f)) {
                    Text(n, style = FpType.Figure, color = if (n == "0") Fp.Ink2 else Fp.Ink)
                    Text(label, style = FpType.Label, color = Fp.Ink2, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun ServiceGrid(state: AppState) {
    val items = listOf(
        Triple(FpIcons.Siren, tr("Báo mất tiền", "Report fraud")) { state.go(Screen.Lost) },
        Triple(FpIcons.Clock, tr("Nhật ký cảnh báo", "Alert log")) { state.go(Screen.Activity) },
        Triple(FpIcons.Chart, tr("Báo cáo tuần", "Weekly report")) { state.go(Screen.Activity) },
        Triple(FpIcons.Users, tr("Người thân", "Family")) { state.go(Screen.Family) },
        Triple(FpIcons.Bluetooth, tr("Nút SOS", "SOS button")) { state.call(CallSource.Ble) },
        Triple(FpIcons.Book, tr("Cẩm nang", "Safety guide")) { state.go(Screen.Guide) },
    )
    FpCard(padding = 8.dp) {
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (icon, label, go) ->
                    Column(
                        Modifier.weight(1f).clip(CardShape).clickable(role = Role.Button, onClick = go).padding(vertical = 14.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IconTile(icon, TileTone.Brand, 52.dp)
                        Text(label, style = FpType.Label.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

/* ======================= ACTIVITY ======================= */

private val week = listOf(3, 5, 4, 9, 3, 7, null)
private const val TODAY = 5

@Composable
fun ActivityScreen(state: AppState) = TabPage(state, Tab.Activity, bar = { AppBar(tr("Hoạt động", "Activity")) }) {
    SectionHeader(tr("Tuần 30/11 – 06/12", "Week of 30/11 – 06/12"))
    FpCard {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("31", style = FpType.Figure.copy(fontSize = 34.sp, lineHeight = 38.sp))
            Text(tr("lượt can thiệp", "interventions"), style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(bottom = 4.dp))
        }
        Text(
            tr("Không phát sinh giao dịch mất tiền. 1 lần gọi người thân khẩn cấp.", "No money lost. 1 emergency call to family."),
            style = FpType.Label, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp),
        )
        WeekChart()
    }

    SectionHeader(tr("Phân loại", "By type"))
    FpCard(padding = 0.dp) {
        CountRow(FpIcons.Unlink, TileTone.Brand, tr("Trang web lừa đảo", "Scam websites"), 9)
        CountRow(FpIcons.PhoneOff, TileTone.Warn, tr("Cuộc gọi lạ đã lọc", "Unknown calls screened"), 18)
        CountRow(FpIcons.Message, TileTone.Info, tr("Tin nhắn chứa link độc hại", "Messages with harmful links"), 3)
        CountRow(FpIcons.Package, TileTone.Brand, tr("Ứng dụng nguy hiểm đã gỡ", "Harmful apps removed"), 1, last = true)
    }

    SectionHeader(tr("Nhật ký", "Log"))
    DayLabel(tr("Hôm nay, 05/12", "Today, 05/12"))
    FpCard(padding = 0.dp) {
        val ev = todayEvents()
        ev.forEachIndexed { i, e -> EventRow(e, state, i == ev.lastIndex) }
    }
    DayLabel(tr("Thứ Năm, 03/12", "Thursday, 03/12"))
    FpCard(padding = 0.dp) {
        ListRow(
            tr("Mở ứng dụng ngân hàng trong cuộc gọi lạ", "Banking app opened during an unknown call"),
            tr("15:20 · 0283 456 7890 tự xưng công an, gọi 6 phút. Đã ngắt cuộc gọi và gọi cho Minh.",
                "15:20 · 0283 456 7890 claimed to be police, 6-minute call. Call ended and Minh was called."),
            FpIcons.Alert, TileTone.Brand, divider = false,
        )
    }
    Note(tr("Báo cáo tuần được gửi cho Minh và Lan qua Zalo lúc 20:00 Chủ nhật.", "The weekly report is sent to Minh and Lan on Zalo at 20:00 every Sunday."))
}

@Composable
private fun DayLabel(text: String) =
    Text(text, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp))

@Composable
private fun CountRow(icon: ImageVector, tone: TileTone, label: String, n: Int, last: Boolean = false) {
    ListRow(label, icon = icon, tone = tone, divider = !last) {
        Text("$n", style = FpType.Title.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun WeekChart() {
    val days = listOf(tr("T2", "Mon"), tr("T3", "Tue"), tr("T4", "Wed"), tr("T5", "Thu"), tr("T6", "Fri"), tr("T7", "Sat"), tr("CN", "Sun"))
    val full = listOf(
        tr("Thứ Hai 30/11", "Monday 30/11"), tr("Thứ Ba 01/12", "Tuesday 01/12"), tr("Thứ Tư 02/12", "Wednesday 02/12"),
        tr("Thứ Năm 03/12", "Thursday 03/12"), tr("Thứ Sáu 04/12", "Friday 04/12"), tr("Hôm nay", "Today"), tr("Chủ nhật 06/12", "Sunday 06/12"),
    )
    val timesFmt = tr("%d lượt", "%d times")
    val notYet = tr("chưa có dữ liệu", "no data yet")
    var picked by remember { mutableIntStateOf(TODAY) }
    var grown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grown = true }
    val grow by animateFloatAsState(if (grown) 1f else 0f, tween(600), label = "grow")

    Text(
        "${full[picked]}: ${week[picked]?.let { timesFmt.format(it) } ?: notYet}",
        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(top = 16.dp),
    )
    Row(
        Modifier.fillMaxWidth().height(150.dp).padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        week.forEachIndexed { i, v ->
            val label = "${full[i]}: ${v?.let { timesFmt.format(it) } ?: notYet}"
            Box(
                Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label }.clickable(role = Role.Button) { picked = i },
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (v == null) Box(Modifier.width(24.dp).height(2.dp).background(Fp.Line))
                else Box(
                    Modifier.width(24.dp).height((110 * v / 10f * grow).dp)
                        .background(if (i == picked) Fp.Brand else Fp.Bar, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                )
            }
        }
    }
    Divider()
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEachIndexed { i, d ->
            Text(
                d, style = FpType.Small.copy(fontWeight = if (i == picked) FontWeight.Bold else FontWeight.Medium),
                color = if (i == picked) Fp.Brand else Fp.Ink2, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f),
            )
        }
    }
}

/* ======================= FAMILY ======================= */

@Composable
fun FamilyScreen(state: AppState) {
    val callingLan = tr("Đang gọi Lan…", "Calling Lan…")
    val soon = tr("Mời người thân bằng mã QR sẽ có trong bản chính thức", "Inviting family by QR code comes in the full release")
    TabPage(state, Tab.Family, bar = {
        AppBar(tr("Người thân", "Family")) { IconBtn(FpIcons.Plus, tr("Thêm người thân", "Add family member"), { state.say(soon) }) }
    }) {
        SectionHeader(tr("Thứ tự gọi khẩn cấp", "Emergency call order"))
        FpCard(padding = 0.dp) {
            Person("M", 1, tr("Minh", "Minh"), tr("Con trai · 0912 345 678", "Son · 0912 345 678")) {
                CallButton(tr("Gọi Minh", "Call Minh"), { state.call(CallSource.Home) })
            }
            Person("L", 2, tr("Lan", "Lan"), tr("Con gái · 0987 654 321", "Daughter · 0987 654 321"), last = true) {
                CallButton(tr("Gọi Lan", "Call Lan"), { state.say(callingLan) })
            }
        }
        Note(tr("Nếu Minh không nghe máy sau 20 giây, hệ thống tự động gọi Lan.", "If Minh does not answer within 20 seconds, Lan is called automatically."))

        SectionHeader(tr("Danh bạ tin cậy", "Trusted contacts"))
        FpCard(padding = 0.dp) {
            listOf(tr("Ông Tư", "Mr. Tư") to "0913 220 118", tr("Cô Hạnh", "Ms. Hạnh") to "0978 410 562", tr("Bác sĩ Phúc", "Dr. Phúc") to "0904 771 309")
                .forEachIndexed { i, (n, p) -> ListRow(n, p, FpIcons.User, TileTone.Gray, divider = i < 2) }
        }
        Note(tr("Cuộc gọi từ danh bạ tin cậy không bị cảnh báo.", "Calls from trusted contacts are never flagged."))

        SectionHeader(tr("Phạm vi chia sẻ", "What is shared"))
        FpCard(padding = 0.dp) {
            ListRow(
                tr("Người thân được xem", "Family can see"),
                tr("Cảnh báo lừa đảo, số lạ và thời lượng cuộc gọi khi gọi khẩn cấp, báo cáo tuần",
                    "Scam alerts, the unknown number and call length during an emergency call, the weekly report"),
                FpIcons.Eye, TileTone.Ok,
            )
            ListRow(
                tr("Không chia sẻ", "Never shared"),
                tr("Nội dung tin nhắn, ảnh, danh bạ, mật khẩu và số dư tài khoản", "Message content, photos, contacts, passwords and account balances"),
                FpIcons.EyeOff, TileTone.Gray, divider = false,
            )
        }
        Note(tr("Chủ thiết bị có thể thay đổi hoặc tắt chia sẻ trong Cài đặt.", "The phone owner can change or turn off sharing in Settings."))
    }
}

@Composable
private fun Person(initial: String, order: Int, name: String, sub: String, last: Boolean = false, trailing: @Composable () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(48.dp).background(Fp.BrandTint, CircleShape), contentAlignment = Alignment.Center) {
                Text(initial, style = FpType.Title.copy(fontWeight = FontWeight.Bold), color = Fp.Brand)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, style = FpType.Body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text(
                        tr("Ưu tiên $order", "Priority $order"), style = FpType.Small, color = Fp.Ink2,
                        modifier = Modifier.background(Fp.Bg, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
            }
            trailing()
        }
        if (!last) Divider(start = 78.dp)
    }
}

/* ======================= SETTINGS ======================= */

@Composable
fun SettingsScreen(state: AppState) {
    var langOpen by remember { mutableStateOf(false) }
    TabPage(state, Tab.Settings, bar = { AppBar(tr("Cài đặt", "Settings")) }) {
        Spacer(Modifier.height(16.dp))
        FpCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).background(Fp.Brand, CircleShape), contentAlignment = Alignment.Center) {
                    Text("H", style = FpType.Headline, color = Fp.White)
                }
                Column(Modifier.weight(1f)) {
                    Text("Nguyễn Thị Hoa", style = FpType.Title.copy(fontWeight = FontWeight.Bold))
                    Text("0903 *** 218", style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
                    Box(Modifier.padding(top = 6.dp)) { StatusPill(tr("Đang được bảo vệ", "Protected")) }
                }
            }
        }

        SectionHeader(tr("Bảo vệ", "Protection"))
        FpCard(padding = 0.dp) {
            ToggleRow(FpIcons.PhoneOff, tr("Lọc cuộc gọi lạ", "Screen unknown calls"), tr("Cảnh báo và từ chối số lừa đảo", "Warn about and decline scam numbers"))
            ToggleRow(FpIcons.Unlink, tr("Chặn trang web lừa đảo", "Block scam websites"), tr("Áp dụng cho trình duyệt và tin nhắn", "In the browser and in messages"))
            ToggleRow(FpIcons.Bank, tr("Giám sát ứng dụng ngân hàng", "Banking app guard"), tr("Cảnh báo khi mở ngân hàng trong cuộc gọi lạ", "Warn when banking is opened during an unknown call"))
            ToggleRow(FpIcons.Package, tr("Kiểm tra ứng dụng mới", "Check new apps"), tr("Cảnh báo ứng dụng ngoài CH Play", "Warn about apps from outside Google Play"), last = true)
        }

        SectionHeader(tr("Thiết bị", "Devices"))
        FpCard(padding = 0.dp) {
            ListRow(tr("Nút SOS cầm tay", "Handheld SOS button"), tr("Đã kết nối · Pin 80%", "Connected · Battery 80%"), FpIcons.Bluetooth, TileTone.Info,
                onClick = { state.call(CallSource.Ble) }, divider = false)
        }

        SectionHeader(tr("Chung", "General"))
        FpCard(padding = 0.dp) {
            ListRow(tr("Ngôn ngữ", "Language"), icon = FpIcons.Globe, tone = TileTone.Gray, onClick = { langOpen = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (state.lang == Lang.VI) "Tiếng Việt" else "English", style = FpType.Label, color = Fp.Ink2)
                    Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.size(22.dp))
                }
            }
            ListRow(tr("Quyền riêng tư và điều khoản", "Privacy and terms"), icon = FpIcons.Lock, tone = TileTone.Gray, onClick = { state.go(Screen.Consent) })
            ListRow(tr("Cẩm nang phòng chống lừa đảo", "Scam prevention guide"), icon = FpIcons.Book, tone = TileTone.Gray, onClick = { state.go(Screen.Guide) }, divider = false)
        }

        SectionHeader(tr("Chế độ trình diễn", "Demo mode"))
        FpCard(padding = 0.dp) {
            val demos = listOf(
                Triple(FpIcons.PhoneOff, tr("Chặn số lừa đảo", "Scam number blocked")) { state.go(Screen.Blocked) },
                Triple(FpIcons.Phone, tr("Cuộc gọi từ số lạ", "Unknown caller")) { state.go(Screen.Incoming) },
                Triple(FpIcons.Bank, tr("Mở ngân hàng khi đang gọi", "Banking during a call")) { state.go(Screen.InCall) },
                Triple(FpIcons.Video, tr("Cuộc gọi video Zalo", "Zalo video call")) { state.chat(ChatFlow.Call) },
                Triple(FpIcons.Unlink, tr("Truy cập trang lừa đảo", "Scam website")) { state.chat(ChatFlow.Link) },
                Triple(FpIcons.Package, tr("Cài ứng dụng nguy hiểm", "Harmful app install")) { state.chat(ChatFlow.Apk) },
            )
            demos.forEachIndexed { i, (icon, label, go) -> ListRow(label, icon = icon, tone = TileTone.Gray, onClick = go, divider = i < demos.lastIndex) }
        }

        SectionHeader(tr("Giới thiệu", "About"))
        FpCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppMark(48.dp)
                Column(Modifier.weight(1f)) {
                    Text("FamilyProtect", style = FpType.Title.copy(fontWeight = FontWeight.Bold))
                    Text(tr("Phiên bản 1.0.0", "Version 1.0.0"), style = FpType.Label, color = Fp.Ink2)
                }
            }
            Spacer(Modifier.height(14.dp))
            Divider()
            Spacer(Modifier.height(16.dp))
            PartnerRows()
        }
    }

    if (langOpen) LanguageDialog(state.lang, onPick = { state.changeLang(it); langOpen = false }, onDismiss = { langOpen = false })
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, sub: String, last: Boolean = false) {
    var on by remember { mutableStateOf(true) }
    ListRow(title, sub, icon, TileTone.Brand, onClick = { on = !on }, divider = !last) {
        Switch(
            checked = on, onCheckedChange = { on = it },
            colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White, uncheckedTrackColor = Fp.Line, uncheckedBorderColor = Fp.Bar),
        )
    }
}

@Composable
private fun LanguageDialog(current: Lang, onPick: (Lang) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Fp.White,
        title = { Text(tr("Ngôn ngữ", "Language"), style = FpType.Headline) },
        text = {
            Column {
                listOf(Lang.VI to "Tiếng Việt", Lang.EN to "English").forEach { (l, name) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(CardShape).clickable(role = Role.RadioButton) { onPick(l) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = l == current, onClick = { onPick(l) }, colors = RadioButtonDefaults.colors(selectedColor = Fp.Brand))
                        Text(name, style = FpType.Body)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Đóng", "Close"), style = FpType.Button, color = Fp.Brand) } },
    )
}

/* ======================= GUIDE ======================= */

@Composable
fun GuideScreen(state: AppState) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Cẩm nang phòng chống lừa đảo", "Scam prevention guide"), onBack = { state.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(top = 8.dp, bottom = 24.dp)) {
            listOf(
                tr("Công an không làm việc qua điện thoại", "Police do not handle cases by phone") to
                    tr("Cơ quan công an không yêu cầu chuyển tiền, đọc mã OTP hay cài ứng dụng qua cuộc gọi thoại hoặc video.",
                        "Police never ask you to transfer money, read out an OTP or install an app during a voice or video call."),
                tr("Không cung cấp mã OTP", "Never share your OTP") to
                    tr("Ngân hàng không bao giờ hỏi mã OTP. Mã OTP chỉ dùng khi chính chủ tài khoản thực hiện giao dịch.",
                        "Banks never ask for your OTP. It is only for transactions the account owner makes."),
                tr("Chỉ cài ứng dụng từ CH Play", "Install apps only from Google Play") to
                    tr("Ứng dụng giả mạo VNeID, ngân hàng hay cơ quan thuế thường được gửi qua Zalo hoặc tin nhắn SMS.",
                        "Fake VNeID, bank and tax apps usually arrive through Zalo or SMS links."),
                tr("Xác minh với người thân", "Check with family first") to
                    tr("Khi có người yêu cầu chuyển tiền gấp, hãy gọi cho người thân trước khi làm theo.",
                        "When someone asks for money urgently, call your family before doing anything."),
                tr("Lỡ chuyển tiền: hành động ngay", "Sent money: act at once") to
                    tr("Gọi tổng đài ngân hàng để khóa tài khoản, sau đó trình báo cơ quan công an gần nhất.",
                        "Call your bank's hotline to lock the account, then report to the nearest police station."),
            ).forEachIndexed { i, (title, body) ->
                FpCard(Modifier.padding(top = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(30.dp).background(Fp.Brand, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = FpType.Label.copy(fontWeight = FontWeight.Bold), color = Fp.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = FpType.Title.copy(fontWeight = FontWeight.Bold))
                            Text(body, style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
