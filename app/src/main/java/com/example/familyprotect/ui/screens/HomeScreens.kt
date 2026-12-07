package com.example.familyprotect.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.GuardService
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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

private fun formatTimeHHmm(time: Long): String {
    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = TimeZone.getDefault() }
    return fmt.format(Date(time))
}

private fun formatDdMm(time: Long): String {
    val fmt = SimpleDateFormat("dd/MM", Locale.getDefault()).apply { timeZone = TimeZone.getDefault() }
    return fmt.format(Date(time))
}

private fun viDayName(dayOfWeek: Int): String = when (dayOfWeek) {
    Calendar.MONDAY -> "Thứ Hai"
    Calendar.TUESDAY -> "Thứ Ba"
    Calendar.WEDNESDAY -> "Thứ Tư"
    Calendar.THURSDAY -> "Thứ Năm"
    Calendar.FRIDAY -> "Thứ Sáu"
    Calendar.SATURDAY -> "Thứ Bảy"
    else -> "Chủ nhật"
}

private fun formatStatusUpdated(time: Long, vi: Boolean): String {
    val tz = TimeZone.getDefault()
    val cal = Calendar.getInstance(tz).apply { timeInMillis = time }
    val dayName = if (vi) viDayName(cal.get(Calendar.DAY_OF_WEEK))
    else SimpleDateFormat("EEE", Locale.ENGLISH).apply { timeZone = tz }.format(Date(time))
    val hm = formatTimeHHmm(time)
    val dmy = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).apply { timeZone = tz }.format(Date(time))
    return if (vi) "Cập nhật $hm, $dayName $dmy" else "Updated $hm, $dayName $dmy"
}

private fun formatDayTitle(dayStart: Long, todayStart: Long, vi: Boolean): String {
    val tz = TimeZone.getDefault()
    val cal = Calendar.getInstance(tz).apply { timeInMillis = todayStart; add(Calendar.DAY_OF_MONTH, -1) }
    val yesterdayStart = cal.timeInMillis
    val ddMm = formatDdMm(dayStart)
    return when (dayStart) {
        todayStart -> if (vi) "Hôm nay, $ddMm" else "Today, $ddMm"
        yesterdayStart -> if (vi) "Hôm qua, $ddMm" else "Yesterday, $ddMm"
        else -> {
            val dayCal = Calendar.getInstance(tz).apply { timeInMillis = dayStart }
            val dayName = if (vi) viDayName(dayCal.get(Calendar.DAY_OF_WEEK))
            else SimpleDateFormat("EEEE", Locale.ENGLISH).apply { timeZone = tz }.format(Date(dayStart))
            "$dayName, $ddMm"
        }
    }
}

private fun extractDomain(url: String): String = runCatching {
    val normalized = if ("://" in url) url else "https://$url"
    URI(normalized).host?.removePrefix("www.")?.takeIf { it.isNotBlank() }
}.getOrNull() ?: url

private fun eventIcon(type: EventType): ImageVector = when (type) {
    EventType.LINK_BLOCKED -> FpIcons.Unlink
    EventType.CALL_BLOCKED, EventType.CALL_BURST -> FpIcons.PhoneOff
    EventType.CALL_SOS -> FpIcons.Phone
    EventType.COMBO_RISK -> FpIcons.Bank
    EventType.MSG_SCAM -> FpIcons.Message
    EventType.APK_RISK -> FpIcons.Package
    EventType.A11Y_ENABLED -> FpIcons.Hand
    EventType.HEARTBEAT_LOST -> FpIcons.Pulse
    EventType.TEST -> FpIcons.Bell
}

private fun eventTone(severity: Severity): TileTone = when (severity) {
    Severity.DANGER -> TileTone.Brand
    Severity.WARN -> TileTone.Warn
    Severity.INFO -> TileTone.Info
}

private fun eventTarget(e: Event): Pair<Screen, Map<String, String>>? = when (e.type) {
    EventType.LINK_BLOCKED -> Screen.Link to (e.url?.let { mapOf("domain" to extractDomain(it)) } ?: emptyMap())
    EventType.APK_RISK -> Screen.Apk to buildMap { e.pkg?.let { put("pkg", it) } }
    EventType.CALL_SOS, EventType.COMBO_RISK -> Screen.DontPay to buildMap { e.phone?.let { put("phone", it) } }
    else -> null
}

@Composable
private fun RealEventRow(e: Event, state: AppState, last: Boolean) {
    val timeStr = formatTimeHHmm(e.time)
    val extra = e.detail.ifBlank { e.url ?: e.phone ?: e.pkg ?: "" }
    val sub = if (extra.isNotBlank()) "$timeStr · $extra" else timeStr
    val nav = eventTarget(e)
    ListRow(
        title = e.title,
        sub = sub,
        icon = eventIcon(e.type),
        tone = eventTone(e.severity),
        onClick = nav?.let { (targetScreen, targetArgs) ->
            {
                state.args = targetArgs
                state.go(targetScreen)
            }
        },
        divider = !last,
    )
}

@Composable
private fun EventRow(e: Ev, state: AppState, last: Boolean) {
    ListRow(
        e.title, "${e.time} · ${e.sub}", e.icon, e.tone,
        onClick = e.target?.let { { state.go(it) } }, divider = !last,
    )
}

@Composable
fun HomeScreen(state: AppState) = TabPage(state, Tab.Home, bar = { HomeBar(state) }) {
    val events by EventBus.events.collectAsState()
    val contacts by FamilyStore.contacts.collectAsState()
    val now = remember(events) { System.currentTimeMillis() }
    val todayStart = remember(now) { startOfToday(now) }
    val todayStats = remember(events, todayStart) { statsOf(events, todayStart) }
    val todayList = remember(events, todayStart) { events.filter { it.time >= todayStart } }
    val vi = LocalLang.current == Lang.VI

    Box {
        Box(Modifier.fillMaxWidth().height(96.dp).background(Fp.Brand))
        Column {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp)) {
                Text(tr("Xin chào,", "Welcome,"), style = FpType.Label, color = Fp.White.copy(alpha = .85f))
                Text("Nguyễn Thị Hoa", style = FpType.Headline.copy(fontSize = 24.sp, lineHeight = 30.sp), color = Fp.White)
            }
            if (state.demoMode) {
                StatusCard(
                    stats = Stats(linksBlocked = 2, callsFiltered = 5, harmfulApps = 0, messagesFlagged = 0),
                    updatedText = tr("Cập nhật 09:40, Thứ Bảy 05/12/2026", "Updated 09:40, Sat 05/12/2026"),
                )
            } else {
                StatusCard(
                    stats = todayStats,
                    updatedText = formatStatusUpdated(events.firstOrNull()?.time ?: now, vi),
                )
            }
        }
    }

    val primary = contacts.firstOrNull()
    val callSub = when {
        state.demoMode -> tr("Minh (con trai) · 0912 345 678", "Minh (son) · 0912 345 678")
        primary != null -> if (primary.relation.isNotBlank()) "${primary.name} (${primary.relation}) · ${primary.phone}" else "${primary.name} · ${primary.phone}"
        else -> tr("Chưa thêm số người thân", "No family number added")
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
            Text(callSub, style = FpType.Label, color = Fp.White.copy(alpha = .9f))
        }
        Icon(FpIcons.Chevron, null, tint = Fp.White, modifier = Modifier.size(24.dp))
    }

    SectionHeader(tr("Tiện ích", "Services"))
    ServiceGrid(state)

    SectionHeader(tr("Hoạt động hôm nay", "Today's activity"), tr("Xem tất cả", "View all")) { state.go(Screen.Activity) }
    FpCard(padding = 0.dp) {
        if (state.demoMode) {
            val ev = todayEvents().take(3)
            ev.forEachIndexed { i, e -> EventRow(e, state, i == ev.lastIndex) }
        } else if (todayList.isEmpty()) {
            ListRow(tr("Hôm nay chưa có gì đáng lo", "Nothing concerning today"), icon = FpIcons.ShieldOk, tone = TileTone.Ok, divider = false)
        } else {
            val ev = todayList.take(3)
            ev.forEachIndexed { i, e -> RealEventRow(e, state, i == ev.lastIndex) }
        }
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
private fun StatusCard(stats: Stats, updatedText: String) {
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(FpIcons.ShieldOk, TileTone.Ok, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(tr("Đang được bảo vệ", "Protection is on"), style = FpType.Title.copy(fontWeight = FontWeight.Bold), color = Fp.Ok)
                Text(updatedText, style = FpType.Label, color = Fp.Ink2)
            }
        }
        Spacer(Modifier.height(14.dp))
        Divider()
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(IntrinsicSize.Min)) {
            listOf(
                "${stats.linksBlocked}" to tr("Trang lừa đảo đã chặn", "Scam sites blocked"),
                "${stats.callsFiltered}" to tr("Cuộc gọi lạ đã lọc", "Unknown calls screened"),
                "${stats.harmfulApps}" to tr("Ứng dụng nguy hiểm", "Harmful apps"),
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

private val demoWeek = listOf(3, 5, 4, 9, 3, 7, null)
private const val DEMO_TODAY = 5

@Composable
fun ActivityScreen(state: AppState) = TabPage(state, Tab.Activity, bar = { AppBar(tr("Hoạt động", "Activity")) }) {
    if (state.demoMode) {
        val demoFull = listOf(
            tr("Thứ Hai 30/11", "Monday 30/11"), tr("Thứ Ba 01/12", "Tuesday 01/12"), tr("Thứ Tư 02/12", "Wednesday 02/12"),
            tr("Thứ Năm 03/12", "Thursday 03/12"), tr("Thứ Sáu 04/12", "Friday 04/12"), tr("Hôm nay", "Today"), tr("Chủ nhật 06/12", "Sunday 06/12"),
        )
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
            WeekChart(demoWeek, DEMO_TODAY, demoFull)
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
        return@TabPage
    }

    val events by EventBus.events.collectAsState()
    val vi = LocalLang.current == Lang.VI
    val now = remember(events) { System.currentTimeMillis() }
    val todayStart = remember(now) { startOfToday(now) }
    val weekStart = remember(now) { startOfWeek(now) }
    val todayIdx = remember(now) { dayIndexInWeek(now) }
    val dayCounts = remember(events, weekStart) { perDay(events, weekStart) }
    val weekStats = remember(events, weekStart) { statsOf(events, weekStart) }
    val weekTotal = remember(dayCounts) { dayCounts.sum() }
    val sosCount = remember(events, weekStart) { events.count { it.time >= weekStart && it.type == EventType.CALL_SOS } }

    val tz = TimeZone.getDefault()
    val sundayTime = remember(weekStart) {
        Calendar.getInstance(tz).apply { timeInMillis = weekStart; add(Calendar.DAY_OF_MONTH, 6) }.timeInMillis
    }
    val weekRangeText = tr("Tuần ${formatDdMm(weekStart)} – ${formatDdMm(sundayTime)}", "Week of ${formatDdMm(weekStart)} – ${formatDdMm(sundayTime)}")
    val fullLabels = remember(weekStart, todayIdx, vi) {
        val cal = Calendar.getInstance(tz).apply { timeInMillis = weekStart }
        List(7) { i ->
            val t = cal.timeInMillis
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            if (i == todayIdx) {
                if (vi) "Hôm nay" else "Today"
            } else {
                val ddMm = formatDdMm(t)
                val dayName = if (vi) viDayName(dow)
                else SimpleDateFormat("EEEE", Locale.ENGLISH).apply { timeZone = tz }.format(Date(t))
                "$dayName $ddMm"
            }
        }
    }

    SectionHeader(weekRangeText)
    FpCard {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$weekTotal", style = FpType.Figure.copy(fontSize = 34.sp, lineHeight = 38.sp))
            Text(tr("lượt can thiệp", "interventions"), style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(bottom = 4.dp))
        }
        val summaryText = when {
            weekTotal == 0 -> tr("Chưa có cảnh báo nào trong tuần này.", "No alerts recorded this week.")
            sosCount > 0 -> tr("Không phát sinh giao dịch mất tiền. $sosCount lần gọi người thân khẩn cấp.", "No money lost. $sosCount emergency calls to family.")
            else -> tr("Không phát sinh giao dịch mất tiền. Chưa có cuộc gọi khẩn cấp.", "No money lost. No emergency calls.")
        }
        Text(summaryText, style = FpType.Label, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp))
        WeekChart(dayCounts.mapIndexed { i, c -> if (i <= todayIdx) c else null }, todayIdx, fullLabels)
    }

    SectionHeader(tr("Phân loại", "By type"))
    FpCard(padding = 0.dp) {
        CountRow(FpIcons.Unlink, TileTone.Brand, tr("Trang web lừa đảo", "Scam websites"), weekStats.linksBlocked)
        CountRow(FpIcons.PhoneOff, TileTone.Warn, tr("Cuộc gọi lạ đã lọc", "Unknown calls screened"), weekStats.callsFiltered)
        CountRow(FpIcons.Message, TileTone.Info, tr("Tin nhắn chứa link độc hại", "Messages with harmful links"), weekStats.messagesFlagged)
        CountRow(FpIcons.Package, TileTone.Brand, tr("Ứng dụng nguy hiểm", "Harmful apps"), weekStats.harmfulApps, last = true)
    }

    SectionHeader(tr("Nhật ký", "Log"))
    val grouped = remember(events) { events.groupBy { dayStartFor(it.time) } }
    if (grouped.isEmpty()) {
        DayLabel(formatDayTitle(todayStart, todayStart, vi))
        FpCard(padding = 0.dp) {
            ListRow(tr("Hôm nay chưa có gì đáng lo", "Nothing concerning today"), icon = FpIcons.ShieldOk, tone = TileTone.Ok, divider = false)
        }
    } else {
        grouped.forEach { (dayStart, dayEvents) ->
            DayLabel(formatDayTitle(dayStart, todayStart, vi))
            FpCard(padding = 0.dp) {
                dayEvents.forEachIndexed { i, e -> RealEventRow(e, state, i == dayEvents.lastIndex) }
            }
        }
    }
    Note(tr("Báo cáo tuần được gửi cho người thân qua Telegram.", "The weekly report is sent to your family on Telegram."))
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
private fun WeekChart(week: List<Int?>, todayIdx: Int, full: List<String>) {
    val days = listOf(tr("T2", "Mon"), tr("T3", "Tue"), tr("T4", "Wed"), tr("T5", "Thu"), tr("T6", "Fri"), tr("T7", "Sat"), tr("CN", "Sun"))
    val timesFmt = tr("%d lượt", "%d times")
    val notYet = tr("chưa có dữ liệu", "no data yet")
    var picked by remember(todayIdx) { mutableIntStateOf(todayIdx) }
    var grown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grown = true }
    val grow by animateFloatAsState(if (grown) 1f else 0f, tween(600), label = "grow")
    val maxVal = maxOf(10, week.filterNotNull().maxOrNull() ?: 0).toFloat()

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
                if (v == null || v == 0) {
                    Box(Modifier.width(24.dp).height(2.dp).background(if (i == picked) Fp.Brand else Fp.Line))
                } else {
                    Box(
                        Modifier.width(24.dp).height((110 * v / maxVal * grow).dp)
                            .background(if (i == picked) Fp.Brand else Fp.Bar, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                    )
                }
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
    val contacts by FamilyStore.contacts.collectAsState()
    var editorOpen by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var deletingIndex by remember { mutableStateOf<Int?>(null) }

    TabPage(state, Tab.Family, bar = {
        AppBar(tr("Người thân", "Family")) {
            IconBtn(
                FpIcons.Plus,
                tr("Thêm người thân", "Add family member"),
                {
                    if (state.demoMode) state.say(soon)
                    else {
                        editingIndex = null
                        editorOpen = true
                    }
                },
            )
        }
    }) {
        if (state.demoMode) {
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
        } else {
            SectionHeader(tr("Thứ tự gọi khẩn cấp", "Emergency call order"))
            FpCard(padding = 0.dp) {
                if (contacts.isEmpty()) {
                    ListRow(
                        tr("Chưa có người thân nào", "No family contacts yet"),
                        tr("Nhấn \"Thêm người thân\" để thêm số con hoặc người thân.", "Tap \"Add family member\" to add a family contact."),
                        FpIcons.Users,
                        TileTone.Brand,
                        divider = false,
                    )
                } else {
                    contacts.forEachIndexed { i, contact ->
                        RealPerson(
                            index = i,
                            contact = contact,
                            last = i == contacts.lastIndex,
                            onMoveUp = { FamilyStore.setContacts(moveContactUp(contacts, i)) },
                            onEdit = { editingIndex = i; editorOpen = true },
                            onDelete = { deletingIndex = i },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.padding(horizontal = 16.dp)) {
                FpButton(
                    tr("Thêm người thân", "Add family member"),
                    onClick = { editingIndex = null; editorOpen = true },
                    icon = FpIcons.Plus,
                )
            }
            val orderNote = if (contacts.size >= 2) {
                val firstName = contacts[0].name
                val secondName = contacts[1].name
                tr(
                    "Nếu $firstName không nghe máy sau 20 giây, hệ thống tự động gọi $secondName. Cuộc gọi từ danh sách người thân không bị cảnh báo.",
                    "If $firstName does not answer within 20 seconds, $secondName is called automatically. Calls from family contacts are never flagged.",
                )
            } else {
                tr(
                    "Khi có sự cố, hệ thống sẽ gọi người đứng đầu danh sách. Cuộc gọi từ danh sách người thân không bị cảnh báo.",
                    "In an emergency, the app calls the first person on this list. Calls from family contacts are never flagged.",
                )
            }
            Note(orderNote)
        }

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

    if (editorOpen && !state.demoMode) {
        val currentIdx = editingIndex
        ContactEditorDialog(
            initial = currentIdx?.let { contacts.getOrNull(it) },
            existing = contacts,
            editingIndex = currentIdx,
            onSave = { saved ->
                FamilyStore.setContacts(upsertContact(contacts, saved, currentIdx))
                editorOpen = false
                editingIndex = null
            },
            onDismiss = {
                editorOpen = false
                editingIndex = null
            },
        )
    }

    val deleteIdx = deletingIndex
    val deleteTarget = if (!state.demoMode && deleteIdx != null) contacts.getOrNull(deleteIdx) else null
    if (deleteTarget != null && deleteIdx != null) {
        AlertDialog(
            onDismissRequest = { deletingIndex = null },
            containerColor = Fp.White,
            title = { Text(tr("Xóa người thân?", "Remove contact?"), style = FpType.Headline) },
            text = {
                Text(
                    tr(
                        "Bạn có chắc muốn xóa ${deleteTarget.name} (${deleteTarget.phone}) khỏi danh sách người thân?",
                        "Are you sure you want to remove ${deleteTarget.name} (${deleteTarget.phone}) from your family list?",
                    ),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        FamilyStore.setContacts(removeContactAt(contacts, deleteIdx))
                        deletingIndex = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Xóa", "Remove"), style = FpType.Button, color = Fp.Brand)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deletingIndex = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Hủy", "Cancel"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RealPerson(
    index: Int,
    contact: FamilyContact,
    last: Boolean,
    onMoveUp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val initial = contact.name.trim().firstOrNull()?.uppercase() ?: "?"
    val priorityLabel = when (index) {
        0 -> tr("Gọi đầu tiên", "Call first")
        1 -> tr("Gọi thứ hai", "Call second")
        else -> tr("Ưu tiên ${index + 1}", "Priority ${index + 1}")
    }
    val sub = if (contact.relation.isNotBlank()) "${contact.relation} · ${contact.phone}" else contact.phone

    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(48.dp).background(Fp.BrandTint, CircleShape), contentAlignment = Alignment.Center) {
                Text(initial, style = FpType.Title.copy(fontWeight = FontWeight.Bold), color = Fp.Brand)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(contact.name, style = FpType.Body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text(
                        priorityLabel,
                        style = FpType.Small,
                        color = if (index == 0) Fp.Brand else Fp.Ink2,
                        modifier = Modifier
                            .background(if (index == 0) Fp.BrandTint else Fp.Bg, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2, modifier = Modifier.padding(top = 2.dp))
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 78.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (index > 0) {
                ContactActionButton(FpIcons.ArrowUp, tr("Đưa lên", "Move up"), onClick = onMoveUp)
            }
            ContactActionButton(FpIcons.Edit, tr("Sửa", "Edit"), onClick = onEdit)
            ContactActionButton(FpIcons.Trash, tr("Xóa", "Delete"), danger = true, onClick = onDelete)
        }
        if (!last) Divider(start = 78.dp)
    }
}

@Composable
private fun ContactActionButton(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = if (danger) Fp.BrandTint else Fp.Bg
    val fg = if (danger) Fp.Brand else Fp.Ink
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Text(label, style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = fg)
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

internal const val COMBO_MIN_SECONDS_MIN = 30
internal const val COMBO_MIN_SECONDS_MAX = 600

internal fun parseValidComboMinSeconds(input: String): Int? {
    val parsed = input.toIntOrNull() ?: return null
    return parsed.takeIf { it in COMBO_MIN_SECONDS_MIN..COMBO_MIN_SECONDS_MAX }
}

@Composable
fun SettingsScreen(state: AppState) {
    var langOpen by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findComponentActivity() }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle
        if (lifecycle == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    permRefreshTick++
                }
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    val permStates = remember(permRefreshTick, ctx) {
        Perm.entries.associateWith { it.granted(ctx) }
    }
    val paired by FamilyStore.pairedFlow.collectAsState()
    var comboText by remember { mutableStateOf(FamilyStore.comboMinSeconds.toString()) }
    val comboInvalid = parseValidComboMinSeconds(comboText) == null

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

        SectionHeader(tr("Quyền của ứng dụng", "App permissions"))
        FpCard(padding = 0.dp) {
            Perm.entries.forEachIndexed { index, perm ->
                val granted = permStates[perm] == true
                PermissionRow(
                    perm = perm,
                    granted = granted,
                    last = index == Perm.entries.lastIndex,
                    onEnable = {
                        activity?.let { act ->
                            perm.request(act) { permRefreshTick++ }
                        }
                    },
                )
            }
        }

        SectionHeader(tr("Thiết bị", "Devices"))
        FpCard(padding = 0.dp) {
            ListRow(tr("Nút SOS cầm tay", "Handheld SOS button"), tr("Đã kết nối · Pin 80%", "Connected · Battery 80%"), FpIcons.Bluetooth, TileTone.Info,
                onClick = { state.call(CallSource.Ble) }, divider = false)
        }

        SectionHeader(tr("Chung", "General"))
        FpCard(padding = 0.dp) {
            ListRow(
                tr("Kết nối với con", "Connect with family"),
                sub = if (paired) tr("Đã kết nối qua Telegram", "Connected via Telegram") else tr("Chưa kết nối · Nhấn để ghép mã", "Not connected · Tap to pair"),
                icon = FpIcons.Send,
                tone = if (paired) TileTone.Ok else TileTone.Brand,
                onClick = { state.go(Screen.Pair) },
            )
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
                    val unlockedMsg = tr("Đã mở chế độ demo", "Demo controls unlocked")
                    Text(
                        tr("Phiên bản 1.0.0", "Version 1.0.0"),
                        style = FpType.Label,
                        color = Fp.Ink2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                if (state.tapVersion()) state.say(unlockedMsg)
                            }
                            .padding(vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Divider()
            Spacer(Modifier.height(16.dp))
            PartnerRows()
        }

        if (state.demoControlsUnlocked) {
            val testSentMsg = tr("Đã gửi sự kiện thử", "Test event sent")
            val pairedMsg = tr("Đã đánh dấu đã ghép cặp", "Marked as paired")
            SectionHeader(tr("Chế độ demo", "Demo controls"))
            FpCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            tr("Thời gian gọi cảnh báo ngân hàng (giây)", "Combo rule min seconds (30–600)"),
                            style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                            color = Fp.Ink,
                        )
                        OutlinedTextField(
                            value = comboText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }
                                comboText = digits
                                parseValidComboMinSeconds(digits)?.let { valid ->
                                    FamilyStore.comboMinSeconds = valid
                                }
                            },
                            singleLine = true,
                            textStyle = FpType.Body.copy(fontFeatureSettings = "tnum"),
                            placeholder = { Text("300", style = FpType.Body, color = Fp.Ink3) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            isError = comboInvalid,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Fp.Brand,
                                unfocusedBorderColor = Fp.Line,
                                errorBorderColor = Fp.Brand,
                                focusedTextColor = Fp.Ink,
                                unfocusedTextColor = Fp.Ink,
                                cursorColor = Fp.Brand,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (comboInvalid) {
                            Text(
                                tr("Chỉ nhận số từ 30 đến 600 giây (chưa lưu)", "Enter a number between 30 and 600 (not saved)"),
                                style = FpType.Small,
                                color = Fp.Brand,
                            )
                        }
                    }

                    Divider()

                    FpButton(
                        text = tr("Gửi sự kiện thử", "Send test event"),
                        onClick = {
                            EventBus.report(
                                event(
                                    type = EventType.TEST,
                                    severity = Severity.INFO,
                                    title = "Sự kiện thử từ FamilyProtect",
                                ),
                            )
                            state.say(testSentMsg)
                        },
                        tone = Tone.Outline,
                        icon = FpIcons.Send,
                    )

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(tr("Trạng thái ghép cặp", "Pairing status"), style = FpType.Label, color = Fp.Ink2)
                        StatusPill(
                            text = if (paired) tr("Đã ghép cặp", "Paired") else tr("Chưa ghép cặp", "Not paired"),
                            tone = if (paired) TileTone.Ok else TileTone.Gray,
                        )
                    }

                    FpButton(
                        text = tr("Đánh dấu đã ghép cặp", "Mark as paired"),
                        onClick = {
                            FamilyStore.paired = true
                            GuardService.start(ctx)
                            state.say(pairedMsg)
                        },
                        tone = Tone.Primary,
                        icon = FpIcons.Check,
                    )
                }
            }
        }
    }

    if (langOpen) LanguageDialog(state.lang, onPick = { state.changeLang(it); langOpen = false }, onDismiss = { langOpen = false })
}

@Composable
private fun PermissionRow(
    perm: Perm,
    granted: Boolean,
    last: Boolean,
    onEnable: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr(perm.vi, perm.en), style = FpType.Body.copy(fontWeight = FontWeight.SemiBold))
                StatusPill(
                    text = if (granted) tr("Đã bật", "Enabled") else tr("Chưa bật", "Not enabled"),
                    tone = if (granted) TileTone.Ok else TileTone.Brand,
                )
            }
            if (!granted) {
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .defaultMinSize(minWidth = 72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Fp.Brand)
                        .clickable(role = Role.Button, onClick = onEnable)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tr("Bật", "Enable"), style = FpType.Button, color = Fp.White)
                }
            }
        }
        if (!last) Divider(start = 16.dp)
    }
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
