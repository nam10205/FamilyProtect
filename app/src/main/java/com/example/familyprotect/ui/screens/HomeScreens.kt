package com.example.familyprotect.ui.screens

import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
private fun TabPage(bar: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.fillMaxSize()) {
            bar()
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                content()
                Spacer(Modifier.navigationBarsPadding().height(BottomNavSpace))
            }
        }
        // Red strip under the status bar so scrolled content never runs into the clock and icons.
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Fp.Brand))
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

internal fun formatLatestAlert(
    latestEventTime: Long?,
    vi: Boolean,
    tz: TimeZone = TimeZone.getDefault(),
): String {
    if (latestEventTime == null) {
        return if (vi) "Chưa có cảnh báo nào" else "No alerts yet"
    }
    val cal = Calendar.getInstance(tz).apply { timeInMillis = latestEventTime }
    val dayName = if (vi) viDayName(cal.get(Calendar.DAY_OF_WEEK))
    else SimpleDateFormat("EEE", Locale.ENGLISH).apply { timeZone = tz }.format(Date(latestEventTime))
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = tz }.format(Date(latestEventTime))
    val ddMm = SimpleDateFormat("dd/MM", Locale.getDefault()).apply { timeZone = tz }.format(Date(latestEventTime))
    return if (vi) "Cảnh báo gần nhất: $hm, $dayName $ddMm" else "Latest alert: $hm, $dayName $ddMm"
}

internal data class ProtectionBannerState(
    val allOn: Boolean,
    val titleVi: String,
    val titleEn: String,
    val tone: TileTone,
)

internal fun protectionStatus(
    callFilter: Boolean,
    webBlock: Boolean,
    bankGuard: Boolean,
    apkCheck: Boolean,
): ProtectionBannerState = if (callFilter && webBlock && bankGuard && apkCheck) {
    ProtectionBannerState(
        allOn = true,
        titleVi = "Đang được bảo vệ",
        titleEn = "Protection is on",
        tone = TileTone.Ok,
    )
} else {
    ProtectionBannerState(
        allOn = false,
        titleVi = "Đang tắt một phần bảo vệ",
        titleEn = "Protection partially off",
        tone = TileTone.Warn,
    )
}

internal fun ownerAvatarInitial(name: String): String? {
    val lastWord = name.trim().split(Regex("\\s+")).lastOrNull { it.isNotEmpty() } ?: return null
    return lastWord.firstOrNull()?.uppercase()
}

internal fun weeklySummary(
    weekTotal: Int,
    sosCount: Int,
    moneyLostCount: Int,
    vi: Boolean,
): String {
    if (weekTotal == 0) {
        return if (vi) "Chưa có cảnh báo nào trong tuần này." else "No alerts recorded this week."
    }
    val sosPart = if (vi) {
        if (sosCount == 0) "Chưa có cuộc gọi khẩn cấp."
        else "$sosCount lần gọi người thân khẩn cấp."
    } else {
        when (sosCount) {
            0 -> "No emergency calls."
            1 -> "1 emergency call to family."
            else -> "$sosCount emergency calls to family."
        }
    }
    val moneyPart = if (vi) {
        if (moneyLostCount == 0) "Chưa có lần nào báo lỡ chuyển tiền."
        else "$moneyLostCount lần báo lỡ chuyển tiền."
    } else {
        when (moneyLostCount) {
            0 -> "No scam transfers reported."
            1 -> "1 scam transfer reported."
            else -> "$moneyLostCount scam transfers reported."
        }
    }
    return "$sosPart $moneyPart"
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

private fun eventIcon(type: EventType): ImageVector = when (type) {
    EventType.LINK_BLOCKED -> FpIcons.Unlink
    EventType.QR_RISK -> FpIcons.Alert
    EventType.CALL_BLOCKED, EventType.CALL_BURST -> FpIcons.PhoneOff
    EventType.CALL_SOS -> FpIcons.Phone
    EventType.COMBO_RISK -> FpIcons.Bank
    EventType.MSG_SCAM -> FpIcons.Message
    EventType.FAKE_FRIEND -> FpIcons.Users
    EventType.APK_RISK -> FpIcons.Package
    EventType.A11Y_ENABLED -> FpIcons.Hand
    EventType.HEARTBEAT_LOST -> FpIcons.Pulse
    EventType.MONEY_LOST -> FpIcons.Siren
    EventType.PROTECTION_OFF -> FpIcons.Alert
    EventType.TEST -> FpIcons.Bell
}

private fun eventTone(severity: Severity): TileTone = when (severity) {
    Severity.DANGER -> TileTone.Brand
    Severity.WARN -> TileTone.Warn
    Severity.INFO -> TileTone.Info
}

@Composable
private fun RealEventRow(e: Event, state: AppState, last: Boolean) {
    val vi = LocalLang.current == Lang.VI
    val timeStr = formatTimeHHmm(e.time)
    val (title, subject) = eventDisplay(e, vi)
    val sub = if (subject.isNotBlank()) "$timeStr · $subject" else timeStr
    val nav = eventTarget(e)
    ListRow(
        title = title,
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
        subMaxLines = 1,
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
fun HomeScreen(state: AppState) = TabPage(bar = {}) {
    val events by EventBus.events.collectAsState()
    val contacts by FamilyStore.contacts.collectAsState()
    val ownerName by FamilyStore.ownerNameFlow.collectAsState()
    val callFilter by ProtectionPrefs.callFilter.collectAsState()
    val webBlock by ProtectionPrefs.webBlock.collectAsState()
    val bankGuard by ProtectionPrefs.bankGuard.collectAsState()
    val apkCheck by ProtectionPrefs.apkCheck.collectAsState()
    val now = remember(events) { System.currentTimeMillis() }
    val weekStart = remember(now) { startOfWeek(now) }
    val vi = LocalLang.current == Lang.VI
    val stats = remember(events, weekStart, state.demoMode) {
        if (state.demoMode) Stats(linksBlocked = 9, callsFiltered = 18, harmfulApps = 1, messagesFlagged = 3) else statsOf(events, weekStart)
    }
    val stories = remember(events, now, vi, state.demoMode) {
        if (state.demoMode) demoHomeStories(vi) else homeStories(events, now, vi)
    }
    val greetingName = if (state.demoMode) "Nguyễn Thị Hoa" else ownerName.trim()
    val bannerStatus = if (state.demoMode) {
        protectionStatus(callFilter = true, webBlock = true, bankGuard = true, apkCheck = true)
    } else {
        protectionStatus(callFilter = callFilter, webBlock = webBlock, bankGuard = bankGuard, apkCheck = apkCheck)
    }
    val latest = if (state.demoMode) tr("Cảnh báo gần nhất: 09:40, Thứ Bảy 05/12", "Latest alert: 09:40, Sat 05/12")
    else formatLatestAlert(events.firstOrNull()?.time, vi)

    HomeHeader(state, greetingName, bannerStatus, latest)

    val primary = contacts.firstOrNull()
    val callWho = when {
        state.demoMode -> tr("Minh (con trai)", "Minh (son)")
        primary != null -> primary.name
        else -> tr("Chưa thêm số", "No number yet")
    }

    // Bento: the call tile is the biggest thing on the page, the two help tiles stack beside it.
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth().height(232.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier
                .weight(1.1f)
                .fillMaxHeight()
                .lift(PanelShape, 14.dp)
                .clip(PanelShape)
                .background(Fp.Brand)
                .clickable(role = Role.Button) { state.call(CallSource.Home) }
                .padding(18.dp),
        ) {
            Box(Modifier.size(64.dp).background(Fp.White, CircleShape), contentAlignment = Alignment.Center) {
                Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(
                tr("Gọi\nngười thân", "Call\nfamily"),
                style = FpType.Headline.copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold),
                color = Fp.White,
            )
            Text(callWho, style = FpType.Label, color = Fp.White.copy(alpha = .88f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BentoTile(
                icon = FpIcons.Siren,
                tone = TileTone.Brand,
                title = tr("Lỡ chuyển tiền?", "Sent money?"),
                outlined = true,
                modifier = Modifier.weight(1f),
            ) { state.go(Screen.Lost) }
            BentoTile(
                icon = FpIcons.Book,
                tone = TileTone.Info,
                title = tr("Cẩm nang", "Guide"),
                modifier = Modifier.weight(1f),
            ) { state.go(Screen.Guide) }
        }
    }

    Spacer(Modifier.height(12.dp))
    FpCard(padding = 0.dp) {
        ListRow(
            title = tr("Quét mã QR an toàn", "Scan a QR code safely"),
            icon = FpIcons.QrCode,
            tone = TileTone.Info,
            onClick = { state.go(Screen.QrScan) },
            divider = false,
        )
    }

    SectionHeader(tr("Tuần này đã chặn", "Blocked this week"), tr("Xem tất cả", "View all")) { state.go(Screen.Activity) }
    val summary = weekSummary(stats, vi) ?: tr("Tuần này chưa chặn gì", "Nothing blocked this week")
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = summary },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatTile(FpIcons.Unlink, TileTone.Brand, stats.scamLinks, tr("Link lừa đảo", "Scam links"), Modifier.weight(1f)) { state.go(Screen.Activity) }
        StatTile(FpIcons.PhoneOff, TileTone.Warn, stats.callsFiltered, tr("Cuộc gọi", "Calls"), Modifier.weight(1f)) { state.go(Screen.Activity) }
        StatTile(FpIcons.Package, TileTone.Info, stats.harmfulApps, tr("Ứng dụng", "Apps"), Modifier.weight(1f)) { state.go(Screen.Activity) }
    }

    Spacer(Modifier.height(12.dp))
    if (stories.isEmpty()) {
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CardShape).background(Fp.White).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconTile(FpIcons.ShieldOk, TileTone.Ok, 40.dp)
            Text(tr("Chưa có gì đáng lo", "Nothing to worry about"), style = FpType.Body.copy(fontWeight = FontWeight.SemiBold))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            stories.forEach { story ->
                HomeStoryCard(story) {
                    story.target?.let { (targetScreen, targetArgs) ->
                        state.args = targetArgs
                        state.go(targetScreen)
                    }
                }
            }
        }
    }

    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp).fillMaxWidth().clip(CardShape).background(Fp.White).padding(vertical = 18.dp),
    ) {
        PartnerStrip(inset = 8.dp)
    }
}

@Composable
private fun HomeHeader(state: AppState, name: String, status: ProtectionBannerState, latest: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            .background(Fp.Brand),
    ) {
        // Picture: a large shield inside soft rings, drawn behind the greeting on the right.
        Box(Modifier.align(Alignment.BottomEnd).offset(x = 46.dp, y = 40.dp).size(230.dp).background(Fp.White.copy(alpha = .06f), CircleShape))
        Box(Modifier.align(Alignment.BottomEnd).offset(x = 18.dp, y = 12.dp).size(170.dp).background(Fp.White.copy(alpha = .08f), CircleShape))
        Icon(
            FpIcons.ShieldFill, null, tint = Fp.White.copy(alpha = .16f),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 26.dp).size(112.dp),
        )
        Column(Modifier.statusBarsPadding().padding(bottom = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppMark(34.dp, onRed = true)
                Text("FamilyProtect", style = FpType.Title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = Fp.White, modifier = Modifier.weight(1f))
                ChipBtn(FpIcons.Bell, tr("Thông báo", "Notifications"), { state.go(Screen.Activity) })
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp)) {
                if (name.isNotEmpty()) {
                    Text(tr("Xin chào,", "Welcome,"), style = FpType.Body, color = Fp.White.copy(alpha = .85f))
                    Text(name, style = FpType.Display.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold), color = Fp.White)
                } else {
                    Text(tr("Xin chào", "Welcome"), style = FpType.Display.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold), color = Fp.White)
                }
                Row(
                    Modifier.padding(top = 16.dp).background(Fp.White, CircleShape).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.size(28.dp).background(if (status.allOn) Fp.Ok else Fp.Warn, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (status.allOn) FpIcons.Check else FpIcons.Alert, null, tint = Fp.White, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        tr(status.titleVi, status.titleEn),
                        style = FpType.Label.copy(fontWeight = FontWeight.Bold),
                        color = if (status.allOn) Fp.Ok else Fp.Warn,
                    )
                }
                Text(latest, style = FpType.Small, color = Fp.White.copy(alpha = .85f), modifier = Modifier.padding(top = 10.dp, start = 4.dp))
            }
        }
    }
}

@Composable
private fun BentoTile(
    icon: ImageVector,
    tone: TileTone,
    title: String,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .lift(PanelShape, 8.dp)
            .clip(PanelShape)
            .background(Fp.White)
            .then(if (outlined) Modifier.border(1.5.dp, Fp.Brand, PanelShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconTile(icon, tone, 44.dp)
            Spacer(Modifier.weight(1f))
            Icon(FpIcons.Chevron, null, tint = Fp.Bar, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = FpType.Title.copy(fontWeight = FontWeight.Bold), maxLines = 2)
    }
}

@Composable
private fun StatTile(icon: ImageVector, tone: TileTone, n: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(CardShape)
            .background(Fp.White)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        IconTile(icon, tone, 36.dp, soft = true)
        Text("$n", style = FpType.Figure.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold), modifier = Modifier.padding(top = 10.dp))
        Text(label, style = FpType.Small, color = Fp.Ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HomeStoryCard(story: HomeStory, onClick: (() -> Unit)?) {
    val clickAction = if (story.target != null) onClick else null
    when (story) {
        is LinkStory -> {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Fp.White)
                    .then(if (clickAction != null) Modifier.clickable(role = Role.Button, onClick = clickAction) else Modifier)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Fp.BrandTint, CircleShape)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Brand, modifier = Modifier.size(20.dp))
                    Text(
                        story.domain,
                        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.LineThrough),
                        color = Fp.Brand,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(story.timePhrase, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(start = 6.dp))
            }
        }
        is CallStory -> {
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Fp.Night)
                    .then(if (clickAction != null) Modifier.clickable(role = Role.Button, onClick = clickAction) else Modifier)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(44.dp).background(Fp.Night2, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(FpIcons.PhoneOff, null, tint = Fp.White, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        story.phone,
                        style = FpType.Title.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                        color = Fp.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val times = if (story.count > 1) " · " + tr("${story.count} lần", "${story.count} times") else ""
                    Text(story.timePhrase + times, style = FpType.Small, color = Fp.NightSub)
                }
                Text(
                    story.chip,
                    style = FpType.Small.copy(fontWeight = FontWeight.Bold),
                    color = Fp.White,
                    modifier = Modifier.background(Fp.Brand, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        is AppStory -> {
            FpCard(padding = 0.dp) {
                ListRow(
                    title = story.name,
                    sub = story.timePhrase,
                    icon = FpIcons.Package,
                    tone = TileTone.Warn,
                    onClick = clickAction,
                    divider = false,
                )
            }
        }
        is OtherStory -> {
            FpCard(padding = 0.dp) {
                ListRow(
                    title = story.title,
                    sub = story.timePhrase,
                    icon = eventIcon(story.type),
                    tone = eventTone(story.severity),
                    onClick = clickAction,
                    divider = false,
                )
            }
        }
    }
}

/* ======================= ACTIVITY ======================= */

private val demoWeek = listOf(3, 5, 4, 9, 3, 7, null)
private const val DEMO_TODAY = 5

@Composable
fun ActivityScreen(state: AppState) = TabPage(bar = { AppBar(tr("Hoạt động", "Activity")) }) {
    if (state.demoMode) {
        val demoFull = listOf(
            tr("Thứ Hai 30/11", "Monday 30/11"), tr("Thứ Ba 01/12", "Tuesday 01/12"), tr("Thứ Tư 02/12", "Wednesday 02/12"),
            tr("Thứ Năm 03/12", "Thursday 03/12"), tr("Thứ Sáu 04/12", "Friday 04/12"), tr("Hôm nay", "Today"), tr("Chủ nhật 06/12", "Sunday 06/12"),
        )
        SectionHeader(tr("Tuần 30/11 – 06/12", "Week of 30/11 – 06/12"))
        FpCard {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("31", style = FpType.Figure.copy(fontSize = 34.sp, lineHeight = 38.sp))
                Text(tr("lần đã chặn", "blocked"), style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(bottom = 4.dp))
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
            CountRow(FpIcons.Message, TileTone.Violet, tr("Tin nhắn chứa link lừa đảo", "Messages with scam links"), 3)
            CountRow(FpIcons.Package, TileTone.Info, tr("Ứng dụng nguy hiểm đã gỡ", "Harmful apps removed"), 1, last = true)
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
    val moneyLostCount = remember(events, weekStart) { events.count { it.time >= weekStart && it.type == EventType.MONEY_LOST } }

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
            Text("${weekStats.total}", style = FpType.Figure.copy(fontSize = 34.sp, lineHeight = 38.sp))
            Text(tr("lần đã chặn", "blocked"), style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(bottom = 4.dp))
        }
        val summaryText = weeklySummary(
            weekTotal = weekTotal,
            sosCount = sosCount,
            moneyLostCount = moneyLostCount,
            vi = vi,
        )
        Text(summaryText, style = FpType.Label, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp))
        if (shouldShowWeekChart(dayCounts)) {
            WeekChart(dayCounts.mapIndexed { i, c -> if (i <= todayIdx) c else null }, todayIdx, fullLabels)
        }
    }

    SectionHeader(tr("Phân loại", "By type"))
    FpCard(padding = 0.dp) {
        CountRow(FpIcons.Unlink, TileTone.Brand, tr("Trang web lừa đảo", "Scam websites"), weekStats.linksBlocked)
        CountRow(FpIcons.PhoneOff, TileTone.Warn, tr("Cuộc gọi lạ đã lọc", "Unknown calls screened"), weekStats.callsFiltered)
        CountRow(FpIcons.Message, TileTone.Violet, tr("Tin nhắn chứa link lừa đảo", "Messages with scam links"), weekStats.messagesFlagged)
        CountRow(FpIcons.Package, TileTone.Info, tr("Ứng dụng nguy hiểm", "Harmful apps"), weekStats.harmfulApps, last = true)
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
    ListRow(label, icon = icon, tone = tone, divider = !last, soft = true) {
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

    TabPage(bar = {
        AppBar(tr("Người thân", "Family")) {
            // Outside demo the big "Thêm người thân" button under the list is the one add action.
            if (state.demoMode) ChipBtn(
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

internal fun protectionOffEvent(featureTitleVi: String): Event = event(
    type = EventType.PROTECTION_OFF,
    severity = Severity.WARN,
    title = "Bố/mẹ đã tắt: $featureTitleVi",
)

private data class ProtectionToggleSpec(
    val titleVi: String,
    val titleEn: String,
    val shortVi: String,
    val shortEn: String,
    val setEnabled: (Boolean) -> Unit,
)

/** Last permission check, so revisiting Settings shows the right state on its first frame. */
@Volatile private var lastPermStates: Map<Perm, Boolean> = emptyMap()

/** Runs the permission checks in the background at app start so the Settings tab has them ready. */
suspend fun primePermissionStates(ctx: android.content.Context) {
    lastPermStates = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
}

@Composable
fun SettingsScreen(state: AppState) {
    var langOpen by remember { mutableStateOf(false) }
    var ownerEditOpen by remember { mutableStateOf(false) }
    var pendingDisable by remember { mutableStateOf<ProtectionToggleSpec?>(null) }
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

    // Each check is a call into the system, so run them off the UI thread; the tab would
    // otherwise stall on its first frame while sliding in. The last result shows meanwhile.
    val permStates by produceState(lastPermStates, permRefreshTick, ctx) {
        value = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
        lastPermStates = value
    }
    val paired by FamilyStore.pairedFlow.collectAsState()
    val ownerName by FamilyStore.ownerNameFlow.collectAsState()
    val callFilter by ProtectionPrefs.callFilter.collectAsState()
    val webBlock by ProtectionPrefs.webBlock.collectAsState()
    val bankGuard by ProtectionPrefs.bankGuard.collectAsState()
    val apkCheck by ProtectionPrefs.apkCheck.collectAsState()
    val protectionBanner = if (state.demoMode) {
        protectionStatus(callFilter = true, webBlock = true, bankGuard = true, apkCheck = true)
    } else {
        protectionStatus(callFilter = callFilter, webBlock = webBlock, bankGuard = bankGuard, apkCheck = apkCheck)
    }
    var comboText by remember { mutableStateOf(FamilyStore.comboMinSeconds.toString()) }
    val comboInvalid = parseValidComboMinSeconds(comboText) == null

    val callFilterSpec = ProtectionToggleSpec(
        titleVi = "Lọc cuộc gọi lạ",
        titleEn = "Screen unknown calls",
        shortVi = "cuộc gọi từ số lạ",
        shortEn = "calls from unknown numbers",
        setEnabled = ProtectionPrefs::setCallFilter,
    )
    val webBlockSpec = ProtectionToggleSpec(
        titleVi = "Chặn trang web lừa đảo",
        titleEn = "Block scam websites",
        shortVi = "trang web và tin nhắn lừa đảo",
        shortEn = "scam websites and messages",
        setEnabled = ProtectionPrefs::setWebBlock,
    )
    val bankGuardSpec = ProtectionToggleSpec(
        titleVi = "Giám sát ứng dụng ngân hàng",
        titleEn = "Banking app guard",
        shortVi = "việc mở ứng dụng ngân hàng khi đang gọi số lạ",
        shortEn = "opening banking apps during unknown calls",
        setEnabled = ProtectionPrefs::setBankGuard,
    )
    val apkCheckSpec = ProtectionToggleSpec(
        titleVi = "Kiểm tra ứng dụng mới",
        titleEn = "Check new apps",
        shortVi = "ứng dụng nguy hiểm cài từ ngoài CH Play",
        shortEn = "harmful apps installed outside Google Play",
        setEnabled = ProtectionPrefs::setApkCheck,
    )

    TabPage(bar = { AppBar(tr("Cài đặt", "Settings")) }) {
        Spacer(Modifier.height(16.dp))
        val displayOwnerName = if (state.demoMode) "Nguyễn Thị Hoa" else ownerName.ifBlank { tr("Chủ máy", "Phone owner") }
        val avatarInitial = if (state.demoMode) "H" else ownerAvatarInitial(ownerName)
        FpCard(padding = 0.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (!state.demoMode) Modifier.clickable(role = Role.Button) { ownerEditOpen = true } else Modifier)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(64.dp).background(Fp.Brand, CircleShape), contentAlignment = Alignment.Center) {
                    if (avatarInitial != null) {
                        Text(avatarInitial, style = FpType.Display, color = Fp.White)
                    } else {
                        Icon(FpIcons.User, null, tint = Fp.White, modifier = Modifier.size(28.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(displayOwnerName, style = FpType.Headline)
                    Box(Modifier.padding(top = 6.dp)) {
                        StatusPill(
                            text = if (protectionBanner.allOn) tr("Đang được bảo vệ", "Protected") else tr(protectionBanner.titleVi, protectionBanner.titleEn),
                            tone = protectionBanner.tone,
                        )
                    }
                }
                if (!state.demoMode) {
                    Icon(FpIcons.Edit, null, tint = Fp.Ink3, modifier = Modifier.size(20.dp))
                }
            }
        }

        SectionHeader(tr("Bảo vệ", "Protection"))
        FpCard(padding = 0.dp) {
            ToggleRow(
                icon = FpIcons.PhoneOff,
                title = tr(callFilterSpec.titleVi, callFilterSpec.titleEn),
                checked = callFilter,
                onToggle = { next -> if (next) callFilterSpec.setEnabled(true) else pendingDisable = callFilterSpec },
            )
            ToggleRow(
                icon = FpIcons.Unlink,
                title = tr(webBlockSpec.titleVi, webBlockSpec.titleEn),
                checked = webBlock,
                onToggle = { next -> if (next) webBlockSpec.setEnabled(true) else pendingDisable = webBlockSpec },
            )
            ToggleRow(
                icon = FpIcons.Bank,
                title = tr(bankGuardSpec.titleVi, bankGuardSpec.titleEn),
                checked = bankGuard,
                onToggle = { next -> if (next) bankGuardSpec.setEnabled(true) else pendingDisable = bankGuardSpec },
            )
            ToggleRow(
                icon = FpIcons.Package,
                title = tr(apkCheckSpec.titleVi, apkCheckSpec.titleEn),
                checked = apkCheck,
                onToggle = { next -> if (next) apkCheckSpec.setEnabled(true) else pendingDisable = apkCheckSpec },
                last = true,
            )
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
        val bleNotReadyMsg = tr(
            "Nút cầm tay chưa có trong bản thử nghiệm này",
            "The handheld button is not available in this test build",
        )
        FpCard(padding = 0.dp) {
            ListRow(
                title = tr("Nút SOS cầm tay", "Handheld SOS button"),
                sub = if (state.demoMode) tr("Đã kết nối · Pin 80%", "Connected · Battery 80%") else tr("Chưa kết nối", "Not connected"),
                icon = FpIcons.Bluetooth,
                tone = if (state.demoMode) TileTone.Info else TileTone.Gray,
                onClick = {
                    if (state.demoMode) state.call(CallSource.Ble) else state.say(bleNotReadyMsg)
                },
                divider = false,
            )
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
    if (ownerEditOpen) {
        OwnerNameDialog(
            initialName = ownerName,
            onSave = {
                FamilyStore.ownerName = it
                ownerEditOpen = false
            },
            onDismiss = { ownerEditOpen = false },
        )
    }
    pendingDisable?.let { spec ->
        val feature = tr(spec.titleVi, spec.titleEn)
        val shortThing = tr(spec.shortVi, spec.shortEn)
        AlertDialog(
            onDismissRequest = { pendingDisable = null },
            containerColor = Fp.White,
            title = { Text(tr("Tắt $feature?", "Turn off $feature?"), style = FpType.Headline) },
            text = {
                Text(
                    tr(
                        "Bố/mẹ sẽ không được cảnh báo về $shortThing cho tới khi bật lại.",
                        "You will not be warned about $shortThing until this is turned back on.",
                    ),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        spec.setEnabled(false)
                        if (!state.demoMode) {
                            EventBus.report(protectionOffEvent(spec.titleVi))
                        }
                        pendingDisable = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Tắt", "Turn off"), style = FpType.Button, color = Fp.Brand)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDisable = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Giữ bật", "Keep on"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }
}

@Composable
private fun OwnerNameDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Fp.White,
        title = { Text(tr("Tên chủ máy", "Owner's name"), style = FpType.Headline) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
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
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(tr("Lưu", "Save"), style = FpType.Button, color = Fp.Brand)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(tr("Hủy", "Cancel"), style = FpType.Button, color = Fp.Ink2)
            }
        },
    )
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
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr(perm.vi, perm.en), style = FpType.Body, modifier = Modifier.weight(1f))
            if (granted) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Đã bật", "On"), style = FpType.Label, color = Fp.Ok)
                    Box(Modifier.size(24.dp).background(Fp.Ok, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(FpIcons.Check, null, tint = Fp.White, modifier = Modifier.size(15.dp))
                    }
                }
            } else {
                Box(
                    Modifier
                        .heightIn(min = 44.dp)
                        .defaultMinSize(minWidth = 72.dp)
                        .clip(CircleShape)
                        .background(Fp.Brand)
                        .clickable(role = Role.Button, onClick = onEnable)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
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
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    last: Boolean = false,
) {
    ListRow(title, null, icon, if (checked) TileTone.Brand else TileTone.Gray, onClick = { onToggle(!checked) }, divider = !last, soft = true) {
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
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
    val tips = listOf(
        GuideTip(FpIcons.PhoneOff, TileTone.Brand,
            tr("Công an không gọi điện đòi tiền", "Police never call asking for money"),
            tr("Không chuyển tiền, không đọc OTP, không cài ứng dụng theo cuộc gọi.", "No transfers, no OTP, no app installs on a call.")),
        GuideTip(FpIcons.Key, TileTone.Warn,
            tr("Không đọc mã OTP cho ai", "Never read out your OTP"),
            tr("Ngân hàng không bao giờ hỏi mã OTP.", "Banks never ask for it.")),
        GuideTip(FpIcons.Package, TileTone.Info,
            tr("Chỉ cài ứng dụng từ CH Play", "Install apps only from Google Play"),
            tr("Ứng dụng gửi qua Zalo hay SMS thường là giả.", "Apps sent over Zalo or SMS are usually fake.")),
        GuideTip(FpIcons.Users, TileTone.Ok,
            tr("Hỏi người thân trước", "Ask family first"),
            tr("Ai giục chuyển tiền gấp, hãy gọi con trước.", "If someone rushes you to pay, call your child first.")),
        GuideTip(FpIcons.Bank, TileTone.Brand,
            tr("Lỡ chuyển tiền: gọi ngân hàng ngay", "Sent money: call the bank now"),
            tr("Khóa tài khoản, rồi báo công an 113.", "Lock the account, then call police on 113.")),
    )
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Cẩm nang", "Guide"), onBack = { state.back() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            tips.forEach { tip -> GuideCard(tip) }
        }
    }
}

private class GuideTip(val icon: ImageVector, val tone: TileTone, val title: String, val body: String)

@Composable
private fun GuideCard(tip: GuideTip) {
    val (tint, strong) = toneColors(tip.tone)
    Column(Modifier.fillMaxWidth().clip(PanelShape).background(Fp.White)) {
        // Picture panel: the tip's glyph as a solid badge, echoed large and faint off the right edge.
        Box(Modifier.fillMaxWidth().height(116.dp).background(tint).clipToBounds()) {
            Icon(
                tip.icon, null, tint = strong.copy(alpha = .13f),
                modifier = Modifier.align(Alignment.CenterEnd).offset(x = 28.dp, y = 10.dp).size(150.dp).rotate(-12f),
            )
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 20.dp).size(68.dp).background(strong, SmoothShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(tip.icon, null, tint = Fp.White, modifier = Modifier.size(34.dp))
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp)) {
            Text(tip.title, style = FpType.Title.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold))
            Text(tip.body, style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
