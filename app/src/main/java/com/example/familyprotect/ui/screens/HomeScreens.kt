package com.example.familyprotect.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.AuthStatus
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.GuardService
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.SupportRequest
import com.example.familyprotect.core.SupportRequestRepository
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.TrustedContactDialUseCase
import com.example.familyprotect.core.UsageFocus
import com.example.familyprotect.core.event
import com.example.familyprotect.core.risk.RiskSessionManager
import com.example.familyprotect.core.risk.RiskSessionState
import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.VerificationCase
import com.example.familyprotect.core.verification.VerificationCaseStore
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.core.verification.VerificationSource
import com.example.familyprotect.shield.DnsVpnService
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
                Spacer(Modifier.height(14.dp))
            }
            Spacer(Modifier.navigationBarsPadding().height(60.dp))
        }
    }
}

/* ======================= PURE HELPERS (TESTED) ======================= */

internal fun formatTimeHHmm(time: Long): String {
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
    ProtectionBannerState(allOn = true, titleVi = "Đang được bảo vệ", titleEn = "Protection is on", tone = TileTone.Ok)
} else {
    ProtectionBannerState(allOn = false, titleVi = "Đang tắt một phần bảo vệ", titleEn = "Protection partially off", tone = TileTone.Warn)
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
    if (weekTotal == 0) return if (vi) "Chưa có cảnh báo nào trong tuần này." else "No alerts recorded this week."
    val sosPart = if (vi) {
        if (sosCount == 0) "Chưa có cuộc gọi khẩn cấp." else "$sosCount lần gọi người thân khẩn cấp."
    } else {
        when (sosCount) {
            0 -> "No emergency calls."
            1 -> "1 emergency call to family."
            else -> "$sosCount emergency calls to family."
        }
    }
    val moneyPart = if (vi) {
        if (moneyLostCount == 0) "Chưa có lần nào báo lỡ chuyển tiền." else "$moneyLostCount lần báo lỡ chuyển tiền."
    } else {
        when (moneyLostCount) {
            0 -> "No scam transfers reported."
            1 -> "1 scam transfer reported."
            else -> "$moneyLostCount scam transfers reported."
        }
    }
    return "$sosPart $moneyPart"
}

internal fun formatDayTitle(dayStart: Long, todayStart: Long, vi: Boolean): String {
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

internal enum class HomeUiMode {
    CALM_PROTECTED,
    INTERVENTION_NEEDED,
    WAITING_FOR_SUPPORTER,
    SUPPORTER_RESPONDED,
}

internal fun resolveHomeUiMode(
    activeRiskSessionHigh: Boolean,
    openCase: VerificationCase?,
    activeRequest: SupportRequest?,
    nowMs: Long = System.currentTimeMillis(),
): HomeUiMode {
    if (activeRiskSessionHigh) return HomeUiMode.INTERVENTION_NEEDED
    if (activeRequest != null) {
        val hasStructuredReply = activeRequest.status == RequestStatus.ACKNOWLEDGED &&
            !activeRequest.supporterResponseCode.isNullOrBlank()
        if (hasStructuredReply) {
            val replyAgeMs = nowMs - (activeRequest.supporterRespondedAt ?: activeRequest.createdAt)
            if (openCase != null || replyAgeMs in 0L..(30 * 60_000L)) {
                return HomeUiMode.SUPPORTER_RESPONDED
            }
        }
        val waiting = activeRequest.status in setOf(
            RequestStatus.SENT,
            RequestStatus.QUEUED,
            RequestStatus.ACCEPTED,
            RequestStatus.SENDING,
            RequestStatus.DELIVERY_UNKNOWN,
            RequestStatus.CANCEL_PENDING,
        )
        if (waiting) return HomeUiMode.WAITING_FOR_SUPPORTER
    }
    if (openCase != null) return HomeUiMode.INTERVENTION_NEEDED
    return HomeUiMode.CALM_PROTECTED
}

/* ======================= S02: STATE-DRIVEN HOME ======================= */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: AppState) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findComponentActivity() }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle
        if (lifecycle == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) permRefreshTick++
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    val permStates by produceState(lastPermStates, permRefreshTick, ctx) {
        value = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
        lastPermStates = value
    }

    val callFilter by ProtectionPrefs.callFilter.collectAsState()
    val webBlock by ProtectionPrefs.webBlock.collectAsState()
    val bankGuard by ProtectionPrefs.bankGuard.collectAsState()
    val apkCheck by ProtectionPrefs.apkCheck.collectAsState()
    val events by EventBus.events.collectAsState()
    val contacts by FamilyStore.contacts.collectAsState()
    val ownerName by FamilyStore.ownerNameFlow.collectAsState()
    val profile by AccountStore.profileFlow.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val requests by SupportRequestStore.requests.collectAsState()
    val verificationCases by VerificationCaseStore.casesFlow.collectAsState()
    val vi = LocalLang.current == Lang.VI

    val rawNotifEnabled = permStates[Perm.NOTIFICATIONS] ?: true
    val notifEnabled = if (state.demoMode) true else rawNotifEnabled
    val shields = remember(callFilter, webBlock, bankGuard, apkCheck, permStates) {
        evaluateShields(callFilter, webBlock, bankGuard, apkCheck, permStates)
    }
    val overall = remember(shields, notifEnabled, vi) {
        overallShieldState(shields, notifEnabled, vi)
    }
    val activeShieldCount = if (state.demoMode) 4 else overall.activeCount
    val totalShieldCount = overall.totalCount
    val allProtected = notifEnabled && activeShieldCount == totalShieldCount

    val displayContacts = if (state.demoMode && contacts.isEmpty()) {
        listOf(
            FamilyContact("Minh", "0912 345 678", "Con trai"),
            FamilyContact("Lan", "0987 654 321", "Con gái"),
        )
    } else {
        contacts
    }

    val latestRequest = requests.firstOrNull()
    val openVerificationCase = remember(verificationCases) {
        verificationCases.firstOrNull { AdaptiveVerificationEngine.isCaseOpen(it) }
    }
    val riskSnap = if (state.demoMode) null else RiskSessionManager.snapshot()
    val activeRiskHigh = riskSnap != null && (
        riskSnap.state == RiskSessionState.INTERVENED ||
            riskSnap.intervenedPackages.isNotEmpty() ||
            riskSnap.apkIntervenedPackages.isNotEmpty() ||
            riskSnap.notifIntervened
        )

    val uiMode = remember(activeRiskHigh, openVerificationCase, latestRequest) {
        resolveHomeUiMode(
            activeRiskSessionHigh = activeRiskHigh,
            openCase = openVerificationCase,
            activeRequest = latestRequest,
        )
    }

    LaunchedEffect(uiMode, state.demoMode) {
        if (!state.demoMode && uiMode == HomeUiMode.WAITING_FOR_SUPPORTER) {
            while (true) {
                SupportRequestRepository.syncFromBackend()
                delay(6_000L)
            }
        }
    }

    var dialPickerOpen by remember { mutableStateOf(false) }
    val dialErrMsg = tr("Không mở được trình quay số", "Could not open dialer")

    fun quickDial(contact: FamilyContact) {
        if (state.demoMode) {
            state.openVerifyContactById(contact.id)
            return
        }
        when (val check = TrustedContactDialUseCase.prepareDial(contact)) {
            is TrustedContactDialUseCase.DialCheckResult.Ready -> {
                if (!TrustedContactDialUseCase.executeDial(ctx, check, vi = vi)) {
                    state.say(dialErrMsg)
                }
            }
            else -> state.openVerifyContactById(contact.id)
        }
    }

    fun triggerCallFamily() {
        when (displayContacts.size) {
            0 -> state.go(Screen.Family)
            1 -> quickDial(displayContacts.first())
            else -> dialPickerOpen = true
        }
    }

    TabPage(bar = {
        WarmHeader(
            onSettingsClick = { state.go(Screen.Settings) },
            onNotificationClick = {
                if (!notifEnabled) state.go(Screen.Hardening) else state.go(Screen.Activity)
            },
            showAlertDot = !notifEnabled || uiMode != HomeUiMode.CALM_PROTECTED || events.any { it.severity == Severity.DANGER },
            profileName = if (state.demoMode) "Mẹ Hoa" else ownerName,
            isSignedIn = profile.authStatus == AuthStatus.SIGNED_IN,
        )
    }) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))

            if (profile.usageFocus == UsageFocus.FAMILY_SUPPORT && uiMode == HomeUiMode.CALM_PROTECTED) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.SageSoft)
                        .border(1.dp, Fp.Brand.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .warmPress(onClick = { state.go(Screen.SupporterHub) })
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(FpIcons.Users, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                    Text(
                        tr("Mở chế độ hỗ trợ người thân", "Open supporter mode"),
                        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                        color = Fp.BrandDark,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(FpIcons.Chevron, null, tint = Fp.Brand, modifier = Modifier.size(16.dp))
                }
            }

            when (uiMode) {
                HomeUiMode.CALM_PROTECTED -> {
                    val pillText = when {
                        !notifEnabled -> tr("Thông báo đang tắt · Bật lại", "Alerts off · Enable")
                        allProtected -> tr("Bảo vệ đang bật · $activeShieldCount/$totalShieldCount lớp", "Protection active · $activeShieldCount/$totalShieldCount")
                        else -> tr("Bảo vệ nền: $activeShieldCount/$totalShieldCount lớp · Bật thêm", "Background guard: $activeShieldCount/$totalShieldCount · Setup")
                    }
                    val heroHeadline = if (allProtected) {
                        tr("An tâm trước lừa đảo cùng gia đình", "Stay safe together against scams")
                    } else {
                        tr("Hoàn tất bật các lớp bảo vệ máy", "Finish turning on device protection")
                    }
                    val heroSub = if (allProtected) {
                        tr(
                            "Tự cảnh báo cuộc gọi lạ, kiểm tra tin nhắn và kết nối người thân kịp lúc.",
                            "Alerts on risky calls, checks messages, and connects family in time.",
                        )
                    } else {
                        tr(
                            "Bật đầy đủ quyền để tự động cảnh báo ngay cả khi bạn không mở ứng dụng.",
                            "Grant permissions so alerts warn you promptly in the background.",
                        )
                    }

                    WarmReveal(delayMillis = 0) {
                        if (allProtected) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Fp.Brand),
                            ) {
                                FpHeroEmbraceMotif(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 18.dp, y = (-16).dp)
                                        .size(120.dp),
                                )
                                Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                                    Row(
                                        Modifier
                                            .clip(CircleShape)
                                            .background(Fp.White.copy(alpha = 0.14f))
                                            .warmPress(onClick = { state.go(Screen.Hardening) })
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(Modifier.size(7.dp).clip(CircleShape).background(Fp.BrandTint))
                                        Text(
                                            pillText,
                                            style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                                            color = Fp.BrandTint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Icon(FpIcons.Chevron, null, tint = Fp.BrandTint, modifier = Modifier.size(14.dp))
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(heroHeadline, style = FpType.Hero, color = Fp.White)
                                    Text(
                                        heroSub,
                                        style = FpType.Small.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                                        color = Fp.White.copy(alpha = 0.86f),
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Fp.White)
                                                .warmPress(onClick = { state.go(Screen.Check) }, role = Role.Button)
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                        ) {
                                            Icon(FpIcons.Search, null, tint = Fp.BrandDark, modifier = Modifier.size(17.dp))
                                            Text(
                                                tr("Kiểm tra ngay", "Check now"),
                                                style = FpType.Button.copy(fontSize = 14.sp),
                                                color = Fp.BrandDark,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(
                                            Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Fp.White.copy(alpha = 0.16f))
                                                .warmPress(onClick = ::triggerCallFamily, role = Role.Button)
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                        ) {
                                            Icon(FpIcons.Phone, null, tint = Fp.White, modifier = Modifier.size(17.dp))
                                            Text(
                                                tr("Gọi người thân", "Call family"),
                                                style = FpType.Button.copy(fontSize = 14.sp),
                                                color = Fp.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Fp.WarnTint)
                                    .border(1.dp, Fp.Warn.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                            ) {
                                Row(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(Fp.Paper)
                                        .warmPress(onClick = { state.go(Screen.Hardening) })
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Fp.Warn))
                                    Text(
                                        pillText,
                                        style = FpType.Small.copy(fontWeight = FontWeight.SemiBold),
                                        color = Fp.Warn,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(FpIcons.Chevron, null, tint = Fp.Warn, modifier = Modifier.size(14.dp))
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(heroHeadline, style = FpType.Hero, color = Fp.Ink)
                                Text(heroSub, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp))
                                Spacer(Modifier.height(14.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FpButton(
                                        text = tr("Bật bảo vệ", "Setup shields"),
                                        onClick = { state.go(Screen.Hardening) },
                                        icon = FpIcons.ShieldOk,
                                        modifier = Modifier.weight(1f),
                                    )
                                    FpButton(
                                        text = tr("Kiểm tra ngay", "Check now"),
                                        onClick = { state.go(Screen.Check) },
                                        tone = Tone.Outline,
                                        icon = FpIcons.Search,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                HomeUiMode.INTERVENTION_NEEDED -> {
                    val isBankContext = activeRiskHigh
                    val heroBg = if (isBankContext) Fp.DangerTint else Fp.WarnTint
                    val heroAccent = if (isBankContext) Fp.Danger else Fp.Warn
                    val headline = if (isBankContext) {
                        tr("Bạn cần kiểm tra trước khi chuyển tiền", "Check before sending money")
                    } else {
                        tr("Chưa nên làm theo yêu cầu vừa rồi", "Hold before following that request")
                    }
                    val body = if (isBankContext) {
                        val pkgHint = riskSnap?.intervenedPackages?.firstOrNull()?.takeIf { it.isNotBlank() }
                        if (pkgHint != null) {
                            tr("Bạn vừa mở ứng dụng ngân hàng trong cuộc gọi số lạ. Hãy hỏi người thân trước.", "You opened a banking app during an unknown call. Check with family first.")
                        } else {
                            tr("Phát hiện dấu hiệu rủi ro khi đang nghe số lạ. Hãy gọi kiểm tra với người thân.", "Risk signals detected during an active call. Verify with trusted family.")
                        }
                    } else {
                        openVerificationCase?.summary?.takeIf { it.isNotBlank() }
                            ?: tr("Có yêu cầu cần đối chiếu lại qua người thân trước khi thực hiện.", "This request needs quick verification with family before you act.")
                    }

                    WarmReveal(delayMillis = 0) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(heroBg)
                                .border(1.dp, heroAccent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(FpIcons.Alert, null, tint = heroAccent, modifier = Modifier.size(20.dp))
                                Text(headline, style = FpType.Display, color = heroAccent)
                            }
                            Text(body, style = FpType.Body, color = Fp.Ink, modifier = Modifier.padding(top = 6.dp))
                            Spacer(Modifier.height(14.dp))
                            FpButton(
                                text = tr("Nhờ người thân giúp", "Ask family for help"),
                                onClick = {
                                    state.openSupportPreview(
                                        situation = body,
                                        reasons = if (isBankContext) {
                                            listOf(
                                                if (vi) "Đang mở ngân hàng trong cuộc gọi số lạ"
                                                else "Opened banking app during an unknown call",
                                            )
                                        } else {
                                            listOf(
                                                if (vi) "Cần người thân gọi lại kiểm tra cùng"
                                                else "Need relative to call back and verify",
                                            )
                                        },
                                        requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                                        caseId = openVerificationCase?.caseId,
                                    )
                                },
                                tone = if (isBankContext) Tone.Danger else Tone.Primary,
                                icon = FpIcons.Send,
                            )
                            Spacer(Modifier.height(8.dp))
                            FpButton(
                                text = tr("Tôi muốn tự kiểm tra", "I'll check it myself"),
                                onClick = {
                                    if (openVerificationCase != null) {
                                        state.openExistingVerifyCase(openVerificationCase.caseId)
                                    } else {
                                        state.openAdaptiveVerify(
                                            rawInput = body,
                                            scenarioOverride = VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
                                            source = VerificationSource.BANK_SESSION_ALERT,
                                        )
                                    }
                                },
                                tone = Tone.Outline,
                            )
                        }
                    }
                }

                HomeUiMode.WAITING_FOR_SUPPORTER -> {
                    val req = latestRequest!!
                    val matchingContact = displayContacts.firstOrNull {
                        it.name.equals(req.recipientName, ignoreCase = true)
                    } ?: displayContacts.firstOrNull()

                    WarmReveal(delayMillis = 0) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Fp.WarnTint)
                                .border(1.dp, Fp.Warn.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(FpIcons.Clock, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                                Text(
                                    tr("Đang chờ ${req.recipientName} phản hồi", "Waiting for ${req.recipientName}"),
                                    style = FpType.Display,
                                    color = Fp.Ink,
                                )
                            }
                            Text(
                                tr("Hãy tạm dừng thao tác chuyển tiền cho tới khi ${req.recipientName} gọi lại hoặc trả lời.", "Pause any transfer until ${req.recipientName} calls back or replies."),
                                style = FpType.Body,
                                color = Fp.Ink2,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            if (matchingContact != null) {
                                FpButton(
                                    text = tr("Gọi cho ${matchingContact.name}", "Call ${matchingContact.name}"),
                                    onClick = { quickDial(matchingContact) },
                                    icon = FpIcons.Phone,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            FpButton(
                                text = tr("Xem yêu cầu đã gửi", "View sent request"),
                                onClick = { state.openSupportDetail(req.id) },
                                tone = if (matchingContact != null) Tone.Outline else Tone.Primary,
                            )
                        }
                    }
                }

                HomeUiMode.SUPPORTER_RESPONDED -> {
                    val req = latestRequest!!
                    val responder = req.acknowledgedByName?.takeIf { it.isNotBlank() } ?: req.recipientName
                    val isFake = req.supporterResponseCode == CollaborativeVerification.RESP_CONFIRMED_FAKE
                    val heroBg = if (isFake) Fp.DangerTint else Fp.SageSoft
                    val accent = if (isFake) Fp.Danger else Fp.BrandDark
                    val respText = supporterResponseLabel(req.supporterResponseCode, vi) ?: tr("Đã xem yêu cầu của bạn", "Reviewed your request")
                    val matchingContact = displayContacts.firstOrNull {
                        it.name.equals(responder, ignoreCase = true)
                    } ?: displayContacts.firstOrNull()

                    WarmReveal(delayMillis = 0) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(heroBg)
                                .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(if (isFake) FpIcons.Alert else FpIcons.Check, null, tint = accent, modifier = Modifier.size(20.dp))
                                Text(tr("$responder vừa phản hồi", "$responder replied"), style = FpType.Display, color = accent)
                            }
                            Text(respText, style = FpType.Title, color = Fp.Ink, modifier = Modifier.padding(top = 6.dp))
                            if (!req.supporterNote.isNullOrBlank()) {
                                Text("“${req.supporterNote}”", style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 4.dp))
                            }
                            Spacer(Modifier.height(14.dp))
                            if (matchingContact != null) {
                                FpButton(
                                    text = tr("Gọi lại cho ${matchingContact.name}", "Call ${matchingContact.name} back"),
                                    onClick = { quickDial(matchingContact) },
                                    tone = if (isFake) Tone.Danger else Tone.Primary,
                                    icon = FpIcons.Phone,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            FpButton(
                                text = tr("Xem chi tiết", "View details"),
                                onClick = { state.openSupportDetail(req.id) },
                                tone = if (matchingContact != null) Tone.Outline else Tone.Primary,
                            )
                        }
                    }
                }
            }

            // 2. Tiện ích chính (2x2 clean grid — instant clarity on what the app does)
            Spacer(Modifier.height(16.dp))
            Text(
                tr("Tiện ích chính", "Main tools"),
                style = FpType.Section,
                color = Fp.Ink,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
            )
            WarmReveal(delayMillis = 35) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HomeUtilityTile(
                            icon = FpIcons.Search,
                            iconTint = Fp.Brand,
                            iconBg = Fp.SageSoft,
                            title = tr("Kiểm tra lừa đảo", "Scam check"),
                            sub = tr("Tin nhắn, ảnh, QR, link", "Text, photos, QR, links"),
                            onClick = { state.go(Screen.Check) },
                            modifier = Modifier.weight(1f),
                        )
                        HomeUtilityTile(
                            icon = FpIcons.UserCheck,
                            iconTint = Fp.Terracotta,
                            iconBg = Color(0xFFF6E7DF),
                            title = tr("Xác minh gia đình", "Family check"),
                            sub = tr("Gọi số lưu & hỏi chéo", "Saved dial & cross-check"),
                            onClick = { state.openAdaptiveVerify(scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HomeUtilityTile(
                            icon = FpIcons.Users,
                            iconTint = Fp.Info,
                            iconBg = Fp.InfoTint,
                            title = tr("Hỗ trợ người thân", "Helper mode"),
                            sub = tr("Nhận & trả lời giúp đỡ", "Help family in real time"),
                            onClick = { state.go(Screen.SupporterHub) },
                            modifier = Modifier.weight(1f),
                        )
                        HomeUtilityTile(
                            icon = FpIcons.ShieldOk,
                            iconTint = Fp.Brand,
                            iconBg = Fp.SageSoft,
                            title = tr("Bảo vệ máy", "Device shield"),
                            sub = tr("Cuộc gọi, ngân hàng, APK", "Calls, bank, APKs"),
                            onClick = { state.go(Screen.Hardening) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 3. Compact Người thân tin cậy strip
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, end = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(tr("Người thân tin cậy", "Trusted family"), style = FpType.Section, color = Fp.Ink)
                Text(
                    tr("Quản lý", "Manage"),
                    style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                    color = Fp.Brand,
                    modifier = Modifier
                        .clip(CircleShape)
                        .warmPress(onClick = { state.go(Screen.Family) })
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            if (displayContacts.isNotEmpty()) {
                val shownContacts = displayContacts.take(2)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Fp.Paper)
                        .border(1.dp, Fp.Line, RoundedCornerShape(16.dp)),
                ) {
                    shownContacts.forEachIndexed { idx, contact ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .warmPress(onClick = { quickDial(contact) })
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FamilyPortrait(name = contact.name, relation = contact.relation, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (contact.relation.isNotBlank()) "${contact.name} · ${contact.relation}" else contact.name,
                                    style = FpType.Title.copy(fontSize = 14.sp),
                                    color = Fp.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    formatPhoneDigits(contact.phone),
                                    style = FpType.Small.copy(fontFeatureSettings = "tnum"),
                                    color = Fp.Ink2,
                                )
                            }
                            Row(
                                Modifier
                                    .defaultMinSize(minHeight = 34.dp)
                                    .clip(CircleShape)
                                    .background(Fp.SageSoft)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(13.dp))
                                Text(tr("Gọi", "Call"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                            }
                        }
                        if (idx < shownContacts.lastIndex) Divider(start = 58.dp)
                    }
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Fp.Paper)
                        .border(1.dp, Fp.Line, RoundedCornerShape(16.dp))
                        .warmPress(onClick = { state.go(Screen.Family) })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Fp.SageSoft), contentAlignment = Alignment.Center) {
                        Icon(FpIcons.Users, null, tint = Fp.Brand, modifier = Modifier.size(17.dp))
                    }
                    Text(
                        tr("Thêm số người thân tin cậy", "Add a trusted relative"),
                        style = FpType.Title.copy(fontSize = 14.sp),
                        color = Fp.Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(tr("Thêm", "Add"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
            }

            // 4. Compact 2-column footer: Cẩm nang & Tôi gặp sự cố
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.Paper)
                        .border(1.dp, Fp.Line, RoundedCornerShape(14.dp))
                        .warmPress(onClick = { state.go(Screen.Guide) })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(FpIcons.Book, null, tint = Fp.Brand, modifier = Modifier.size(17.dp))
                    Text(
                        tr("Cẩm nang", "Safety guide"),
                        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                        color = Fp.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.DangerTint)
                        .border(1.dp, Fp.Danger.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                        .warmPress(onClick = { state.go(Screen.Lost) })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Danger, modifier = Modifier.size(17.dp))
                    Text(
                        tr("Tôi gặp sự cố", "Faced incident"),
                        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                        color = Fp.Danger,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (dialPickerOpen) {
        AlertDialog(
            onDismissRequest = { dialPickerOpen = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Chọn người thân để gọi", "Call a trusted relative"), style = FpType.Title, color = Fp.Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    displayContacts.forEach { contact ->
                        FpButton(
                            text = if (contact.relation.isNotBlank()) "${contact.name} (${contact.relation})" else contact.name,
                            onClick = {
                                dialPickerOpen = false
                                quickDial(contact)
                            },
                            tone = Tone.Outline,
                            icon = FpIcons.Phone,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { dialPickerOpen = false; state.go(Screen.Family) }) {
                    Text(tr("Quản lý", "Manage"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialPickerOpen = false }) {
                    Text(tr("Đóng", "Close"), color = Fp.Ink2)
                }
            },
        )
    }
}

@Composable
private fun HomeUtilityTile(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Fp.Paper)
            .border(1.dp, Fp.Line, RoundedCornerShape(16.dp))
            .warmPress(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = FpType.Title.copy(fontSize = 14.sp),
                color = Fp.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                sub,
                style = FpType.Small.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = Fp.Ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* ======================= S12: SETTINGS (4 CLEAN GROUPS) ======================= */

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

@Volatile internal var lastPermStates: Map<Perm, Boolean> = emptyMap()

suspend fun primePermissionStates(ctx: Context) {
    lastPermStates = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
}

@Composable
internal fun OwnerNameDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Fp.Paper,
        title = { Text(tr("Tên hiển thị", "Display name"), style = FpType.Headline) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = FpType.Body,
                placeholder = { Text(tr("Ví dụ: Cô Hoa (không bắt buộc)", "e.g. Hoa (optional)"), style = FpType.Body, color = Fp.Ink3) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.LineStrong,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(tr("Lưu", "Save"), style = FpType.Button, color = Fp.Brand)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(tr("Hủy", "Cancel"), style = FpType.Button, color = Fp.Ink2)
            }
        },
    )
}

@Composable
internal fun LanguageDialog(current: Lang, onPick: (Lang) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Fp.Paper,
        title = { Text(tr("Ngôn ngữ", "Language"), style = FpType.Headline) },
        text = {
            Column {
                listOf(Lang.VI to "Tiếng Việt", Lang.EN to "English").forEach { (l, name) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(CardShape).warmPress(onClick = { onPick(l) }, role = Role.RadioButton),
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
        Triple(FpIcons.PhoneOff,
            tr("Công an không gọi điện đòi tiền", "Police never call asking for money"),
            tr("Không chuyển tiền, không đọc OTP, không cài ứng dụng theo cuộc gọi.", "No transfers, no OTP, no app installs on a call.")),
        Triple(FpIcons.Key,
            tr("Kiểm tra lại khi có giọng giống người thân", "Verify if someone sounds like family"),
            tr("Hãy gọi lại đúng số đã lưu sẵn trong máy trước khi chuyển tiền.", "Call back using your saved phone number before transferring money.")),
        Triple(FpIcons.Package,
            tr("Chỉ cài ứng dụng từ CH Play", "Install apps only from Google Play"),
            tr("Ứng dụng gửi qua tin nhắn thường có rủi ro giả mạo.", "Apps sent via messaging links are often fraudulent.")),
        Triple(FpIcons.Bank,
            tr("Nghi bị cài app lạ: tắt Wi-Fi / 4G ngay", "Suspect unknown app: turn off Wi-Fi / 4G"),
            tr("Không bật Chế độ máy bay để vẫn gọi được tổng đài ngân hàng và 113.", "Do not enable Airplane mode so you can still call banks and 113.")),
    )
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Cẩm nang", "Safety guide"), onBack = { state.back() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Divider()
            tips.forEach { (icon, title, body) ->
                EditorialRow(title = title, sub = body, icon = icon)
            }
            Spacer(Modifier.height(20.dp))
            FpButton(
                text = tr("Mở thiết lập bảo vệ máy", "Open protection setup"),
                onClick = { state.go(Screen.Hardening) },
                tone = Tone.Outline,
                icon = FpIcons.ShieldOk,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
