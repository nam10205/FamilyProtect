package com.example.familyprotect.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.familyprotect.core.DeviceSafetyCheckup
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.HardeningReminderScheduler
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.ReminderCadence
import com.example.familyprotect.shield.DnsVpnService
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HardeningScreen(state: AppState) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findComponentActivity() }
    val prefs = remember(ctx) { ctx.getSharedPreferences("fp_hardening", Context.MODE_PRIVATE) }
    var playProtectDone by remember { mutableStateOf(prefs.getBoolean("play_protect", false)) }
    var chromeSafeDone by remember { mutableStateOf(prefs.getBoolean("chrome_safe", false)) }
    var unknownSourcesDone by remember { mutableStateOf(prefs.getBoolean("unknown_sources", false)) }
    var playProtectDate by remember { mutableStateOf(prefs.getString("play_protect_date", null)) }
    var chromeSafeDate by remember { mutableStateOf(prefs.getString("chrome_safe_date", null)) }
    var unknownSourcesDate by remember { mutableStateOf(prefs.getString("unknown_sources_date", null)) }

    var refreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle
        if (lifecycle == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) refreshTick++
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    val permStates by produceState(lastPermStates, refreshTick, ctx) {
        value = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
        lastPermStates = value
    }
    val notifEnabled = permStates[Perm.NOTIFICATIONS] == true

    val callFilter by ProtectionPrefs.callFilter.collectAsState()
    val webBlock by ProtectionPrefs.webBlock.collectAsState()
    val bankGuard by ProtectionPrefs.bankGuard.collectAsState()
    val apkCheck by ProtectionPrefs.apkCheck.collectAsState()

    val safetyReport = remember(refreshTick, notifEnabled, playProtectDone, chromeSafeDone, unknownSourcesDone) {
        DeviceSafetyCheckup.evaluateDeviceSafety(ctx, prefs)
    }
    val (verifiedOkCount, verifiedTotalCount) = remember(safetyReport) {
        DeviceSafetyCheckup.summarizeCheckup(safetyReport)
    }
    var reminderCadence by remember { mutableStateOf(HardeningReminderScheduler.getCadence(ctx)) }
    val reminderSavedMsg = tr("Đã lưu lịch nhắc kiểm tra an toàn", "Saved checkup reminder")
    val reminderOffMsg = tr("Đã tắt nhắc kiểm tra định kỳ", "Turned off checkup reminders")

    var pendingPermPrompt by remember { mutableStateOf<Pair<String, Perm>?>(null) }

    fun saveManualCheck(key: String, checked: Boolean, setChecked: (Boolean) -> Unit, setDate: (String?) -> Unit) {
        val dateStr = if (checked) SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date()) else null
        setChecked(checked)
        setDate(dateStr)
        prefs.edit().putBoolean(key, checked).apply {
            if (dateStr != null) putString("${key}_date", dateStr) else remove("${key}_date")
        }.apply()
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Thiết lập bảo vệ", "Protection setup"), onBack = { state.back() })
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            // 1. Việc cần làm (chỉ hiện các mục thực sự bị tắt/cần xử lý)
            if (!notifEnabled) {
                Text(tr("VIỆC CẦN LÀM", "ACTION NEEDED"), style = FpType.Eyebrow, color = Fp.Warn)
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Fp.WarnTint)
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                        Text(tr("Thông báo cảnh báo đang tắt", "Alert notifications are off"), style = FpType.Title, color = Fp.Warn)
                    }
                    Text(
                        tr(
                            "Bạn sẽ không thấy thông báo khi có cảnh báo cuộc gọi hoặc tin nhắn. Tính năng kiểm tra nội dung và gọi số đã lưu vẫn hoạt động.",
                            "Alerts won't appear when triggered. Manual checks and saved verification calls still work.",
                        ),
                        style = FpType.Label.copy(fontWeight = FontWeight.Normal),
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    FpButton(
                        text = tr("Mở cài đặt thông báo", "Open notification settings"),
                        onClick = { activity?.let { openAppNotificationSettings(it) } },
                        tone = Tone.Danger,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            // 1B. Kiểm tra an toàn thiết bị (chỉ dựa trên tín hiệu Android xác minh được trực tiếp)
            Text(tr("KIỂM TRA AN TOÀN THIẾT BỊ", "DEVICE SAFETY CHECKUP"), style = FpType.Eyebrow, color = Fp.Ink2)
            Text(
                tr(
                    "Đạt $verifiedOkCount/$verifiedTotalCount hạng mục máy cho phép kiểm tra trực tiếp.",
                    "$verifiedOkCount/$verifiedTotalCount directly verifiable checks active.",
                ),
                style = FpType.Small,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 3.dp, bottom = 8.dp),
            )
            Divider()
            EditorialRow(
                title = tr("Khóa màn hình thiết bị", "Device screen lock"),
                sub = if (safetyReport.screenLockEnabled) {
                    tr("Đã bật PIN, hình vẽ hoặc sinh trắc học", "PIN, pattern, or biometrics enabled")
                } else {
                    tr("Chưa bật — người khác dễ mở điện thoại", "Not enabled — add a PIN or screen lock")
                },
                icon = FpIcons.Lock,
                iconTint = if (safetyReport.screenLockEnabled) Fp.Brand else Fp.Warn,
                trailing = {
                    StatusPill(
                        if (safetyReport.screenLockEnabled) tr("Đã bật", "On") else tr("Cần bật", "Set lock"),
                        if (safetyReport.screenLockEnabled) TileTone.Ok else TileTone.Warn,
                    )
                },
                onClick = if (safetyReport.screenLockEnabled) null else {
                    { runCatching { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                },
            )
            EditorialRow(
                title = tr("Chế độ Gỡ lỗi USB (ADB)", "USB Debugging (ADB)"),
                sub = if (!safetyReport.usbDebuggingEnabled) {
                    tr("Đang tắt (an toàn hơn khi cắm sạc lạ)", "Disabled (recommended)")
                } else {
                    tr("Đang bật — hãy tắt nếu không dùng lập trình", "Currently enabled — turn off unless developing")
                },
                icon = FpIcons.Alert,
                iconTint = if (!safetyReport.usbDebuggingEnabled) Fp.Brand else Fp.Danger,
                trailing = {
                    StatusPill(
                        if (!safetyReport.usbDebuggingEnabled) tr("Đang tắt", "Off") else tr("Đang bật", "On"),
                        if (!safetyReport.usbDebuggingEnabled) TileTone.Ok else TileTone.Danger,
                    )
                },
                onClick = if (!safetyReport.usbDebuggingEnabled) null else {
                    {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    }
                },
            )
            EditorialRow(
                title = tr("Số người thân tin cậy", "Trusted family contacts"),
                sub = if (safetyReport.trustedContactsCount > 0) {
                    tr("Đã lưu ${safetyReport.trustedContactsCount} liên hệ để gọi xác minh", "${safetyReport.trustedContactsCount} saved contact(s) ready")
                } else {
                    tr("Chưa lưu — nên thêm ít nhất 1 người thân", "None saved yet — add at least 1 relative")
                },
                icon = FpIcons.Users,
                iconTint = if (safetyReport.trustedContactsCount > 0) Fp.Brand else Fp.Warn,
                divider = false,
                trailing = {
                    StatusPill(
                        if (safetyReport.trustedContactsCount > 0) tr("Đã có", "Ready") else tr("Chưa có", "Empty"),
                        if (safetyReport.trustedContactsCount > 0) TileTone.Ok else TileTone.Warn,
                    )
                },
                onClick = { state.go(Screen.Family) },
            )
            Spacer(Modifier.height(22.dp))

            // 2. Cần tự kiểm tra (FamilyProtect không đọc được cài đặt của Chrome / Play Protect — ghi nhận trung thực)
            val uncheckedSelfItems = listOf(!playProtectDone, !chromeSafeDone, !unknownSourcesDone).any { it }
            if (uncheckedSelfItems) {
                Text(tr("CẦN TỰ KIỂM TRA", "NEEDS MANUAL CHECK"), style = FpType.Eyebrow, color = Fp.Ink2)
                Text(
                    tr("Ứng dụng không đọc được cài đặt của ứng dụng khác — hãy mở kiểm tra rồi đánh dấu bên dưới.", "FamilyProtect cannot read other apps' settings — check and mark when done."),
                    style = FpType.Small.copy(fontWeight = FontWeight.Normal),
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 3.dp, bottom = 8.dp),
                )
                Divider()
                if (!playProtectDone) {
                    ManualHardeningRow(
                        icon = FpIcons.ShieldOk,
                        title = tr("Google Play Protect", "Google Play Protect"),
                        statusText = tr("Cần tự kiểm tra", "Needs check"),
                        steps = listOf(
                            tr("Mở CH Play → chạm ảnh đại diện → Play Protect → Cài đặt → bật quét ứng dụng.", "Open Play Store → Profile → Play Protect → Settings → enable scanning."),
                        ),
                        checked = false,
                        onCheckedChange = { saveManualCheck("play_protect", it, { v -> playProtectDone = v }, { d -> playProtectDate = d }) },
                        actionLabel = tr("Mở CH Play", "Open Play Store"),
                        onAction = {
                            val ok = runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps")).apply { setPackage("com.android.vending"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                            }.isSuccess
                            if (!ok) runCatching { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                    )
                }
                if (!chromeSafeDone) {
                    ManualHardeningRow(
                        icon = FpIcons.Globe,
                        title = tr("Duyệt web an toàn nâng cao (Chrome)", "Chrome Enhanced Safe Browsing"),
                        statusText = tr("Cần tự kiểm tra", "Needs check"),
                        steps = listOf(
                            tr("Mở Chrome → dấu 3 chấm (⋮) → Cài đặt → Quyền riêng tư và bảo mật → Duyệt web an toàn → Bảo vệ nâng cao.", "Open Chrome → Settings → Privacy & security → Safe Browsing → Enhanced protection."),
                        ),
                        checked = false,
                        onCheckedChange = { saveManualCheck("chrome_safe", it, { v -> chromeSafeDone = v }, { d -> chromeSafeDate = d }) },
                        actionLabel = tr("Mở Chrome", "Open Chrome"),
                        onAction = {
                            val chrome = ctx.packageManager.getLaunchIntentForPackage("com.android.chrome")
                            if (chrome != null) runCatching { ctx.startActivity(chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            else runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/safe-browsing")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                    )
                }
                if (!unknownSourcesDone) {
                    ManualHardeningRow(
                        icon = FpIcons.Package,
                        title = tr("Chặn cài ứng dụng từ ngoài CH Play", "Block unknown APK installs"),
                        statusText = tr("Cần tự kiểm tra", "Needs check"),
                        steps = listOf(
                            tr("Cài đặt → Ứng dụng → Quyền truy cập đặc biệt → Cài đặt ứng dụng không xác định (tắt ở Zalo, Chrome).", "Settings → Apps → Special access → Install unknown apps (disable for Zalo, Chrome)."),
                        ),
                        checked = false,
                        onCheckedChange = { saveManualCheck("unknown_sources", it, { v -> unknownSourcesDone = v }, { d -> unknownSourcesDate = d }) },
                        actionLabel = tr("Mở cài đặt ứng dụng", "Open App settings"),
                        onAction = {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                        },
                    )
                }
                Spacer(Modifier.height(22.dp))
            }

            // 3. Tính năng tự động trong FamilyProtect (chỉ switch cho phần app thực sự điều khiển, xin quyền khi bật)
            val unknownCallLabel = tr("Cảnh báo cuộc gọi lạ", "Screen unknown calls")
            val domainFilterLabel = tr("Lọc tên miền đáng ngờ", "Filter suspicious domains")
            val bankGuardLabel = tr("Cảnh báo mở ngân hàng", "Banking guard")
            Text(tr("TÍNH NĂNG TRÊN FAMILYPROTECT", "IN-APP PROTECTION FEATURES"), style = FpType.Eyebrow, color = Fp.Ink2)
            Spacer(Modifier.height(8.dp))
            Divider()
            AppShieldSwitchRow(
                icon = FpIcons.PhoneOff,
                title = tr("Cảnh báo cuộc gọi từ số ngoài danh bạ", "Screen calls from unknown numbers"),
                sub = if (permStates[Perm.CALL_SCREENING] == true) tr("Đã cấp quyền sàng lọc cuộc gọi", "Call screening permission granted")
                else tr("Cần cấp quyền khi bật", "Will ask for call permission when turned on"),
                checked = callFilter,
                onToggle = { next ->
                    ProtectionPrefs.setCallFilter(next)
                    if (!next) EventBus.report(protectionOffEvent("Cảnh báo cuộc gọi lạ"))
                    else if (permStates[Perm.CALL_SCREENING] != true) pendingPermPrompt = unknownCallLabel to Perm.CALL_SCREENING
                },
            )
            AppShieldSwitchRow(
                icon = FpIcons.Unlink,
                title = tr("Lọc tên miền đáng ngờ", "Filter suspicious domains"),
                sub = if (permStates[Perm.VPN] == true) tr("Đang dùng bộ lọc cục bộ trên máy", "Local on-device DNS filter ready")
                else tr("Cần bật VPN cục bộ khi kích hoạt", "Will ask for local VPN permission when turned on"),
                checked = webBlock,
                onToggle = { next ->
                    ProtectionPrefs.setWebBlock(next)
                    if (next) {
                        if (permStates[Perm.VPN] != true) pendingPermPrompt = domainFilterLabel to Perm.VPN
                        else DnsVpnService.start(ctx)
                    } else {
                        DnsVpnService.stop(ctx)
                        EventBus.report(protectionOffEvent("Lọc tên miền đáng ngờ"))
                    }
                },
            )
            AppShieldSwitchRow(
                icon = FpIcons.Bank,
                title = tr("Cảnh báo mở ngân hàng khi nghe số lạ", "Banking guard during unknown calls"),
                sub = tr("Chỉ kiểm tra khi đang có cuộc gọi từ số lạ để tiết kiệm pin", "Runs only during unknown calls to save battery"),
                checked = bankGuard,
                onToggle = { next ->
                    ProtectionPrefs.setBankGuard(next)
                    if (!next) EventBus.report(protectionOffEvent("Cảnh báo mở ngân hàng"))
                    else if (permStates[Perm.USAGE] != true) pendingPermPrompt = bankGuardLabel to Perm.USAGE
                },
            )
            AppShieldSwitchRow(
                icon = FpIcons.Package,
                title = tr("Cảnh báo cài ứng dụng ngoài CH Play", "Warn on sideloaded APKs"),
                sub = tr("Kiểm tra các quyền nhạy cảm khi có file APK cài mới", "Checks sensitive permissions when a sideloaded app is installed"),
                checked = apkCheck,
                onToggle = { next ->
                    ProtectionPrefs.setApkCheck(next)
                    if (!next) EventBus.report(protectionOffEvent("Cảnh báo app ngoài CH Play"))
                },
            )

            // 4. Đã hoàn tất
            val completedAny = notifEnabled || playProtectDone || chromeSafeDone || unknownSourcesDone
            if (completedAny) {
                Spacer(Modifier.height(22.dp))
                Text(tr("ĐÃ HOÀN TẤT", "COMPLETED"), style = FpType.Eyebrow, color = Fp.Ink2)
                Spacer(Modifier.height(8.dp))
                Divider()
                if (notifEnabled) {
                    EditorialRow(
                        title = tr("Thông báo cảnh báo", "Alert notifications"),
                        sub = tr("Đang bật trên cài đặt Android", "Enabled in Android settings"),
                        icon = FpIcons.Check,
                        trailing = { StatusPill(tr("Đang bật", "On"), TileTone.Ok) },
                    )
                }
                if (playProtectDone) {
                    DoneSelfCheckRow(tr("Google Play Protect", "Google Play Protect"), playProtectDate) {
                        saveManualCheck("play_protect", false, { playProtectDone = it }, { playProtectDate = it })
                    }
                }
                if (chromeSafeDone) {
                    DoneSelfCheckRow(tr("Duyệt web an toàn nâng cao (Chrome)", "Chrome Safe Browsing"), chromeSafeDate) {
                        saveManualCheck("chrome_safe", false, { chromeSafeDone = it }, { chromeSafeDate = it })
                    }
                }
                if (unknownSourcesDone) {
                    DoneSelfCheckRow(tr("Chặn cài app từ ngoài CH Play", "Block unknown APKs"), unknownSourcesDate) {
                        saveManualCheck("unknown_sources", false, { unknownSourcesDone = it }, { unknownSourcesDate = it })
                    }
                }
            }
            // 4B. Nhắc gia cố định kỳ do người dùng tự chọn
            Spacer(Modifier.height(22.dp))
            Text(tr("NHẮC KIỂM TRA ĐỊNH KỲ (TÙY CHỌN)", "SCHEDULED CHECKUP REMINDER"), style = FpType.Eyebrow, color = Fp.Ink2)
            Text(
                tr("Nhắc nhẹ trên máy để gia đình kiểm tra lại Play Protect và liên hệ tin cậy.", "Gentle local reminder to revisit Play Protect and trusted contacts."),
                style = FpType.Small,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ReminderCadence.OFF to tr("Tắt", "Off"),
                    ReminderCadence.EVERY_14_DAYS to tr("14 ngày", "14 days"),
                    ReminderCadence.EVERY_30_DAYS to tr("30 ngày", "30 days"),
                ).forEach { (option, label) ->
                    val picked = reminderCadence == option
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (picked) Fp.Brand else Fp.Paper)
                            .warmPress(onClick = {
                                reminderCadence = option
                                HardeningReminderScheduler.setCadence(ctx, option)
                                state.say(if (option == ReminderCadence.OFF) reminderOffMsg else reminderSavedMsg)
                            })
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                            color = if (picked) Fp.White else Fp.Ink,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    pendingPermPrompt?.let { (featureTitle, perm) ->
        AlertDialog(
            onDismissRequest = { pendingPermPrompt = null },
            containerColor = Fp.Paper,
            title = { Text(tr("Cấp quyền cho \"$featureTitle\"", "Enable \"$featureTitle\""), style = FpType.Headline) },
            text = { Text(tr(perm.vi, perm.en), style = FpType.Body) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingPermPrompt = null
                        activity?.let { perm.request(it) { refreshTick++ } }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(tr("Cấp quyền", "Grant permission"), style = FpType.Button, color = Fp.Brand) }
            },
            dismissButton = {
                TextButton(onClick = { pendingPermPrompt = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Để sau", "Later"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }
}

@Composable
private fun ManualHardeningRow(
    icon: ImageVector,
    title: String,
    statusText: String,
    steps: List<String>,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = Fp.Ink2, modifier = Modifier.size(21.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                Text(statusText, style = FpType.Small, color = Fp.Warn)
            }
            Checkbox(checked = checked, onCheckedChange = onCheckedChange, colors = CheckboxDefaults.colors(checkedColor = Fp.Brand))
        }
        steps.forEachIndexed { idx, step -> StepLine(idx + 1, step) }
        Spacer(Modifier.height(12.dp))
        FpButton(text = actionLabel, onClick = onAction, tone = Tone.Outline, icon = FpIcons.ExternalLink)
    }
    Divider()
}

@Composable
private fun DoneSelfCheckRow(title: String, date: String?, onUncheck: () -> Unit) {
    val sub = if (date != null) tr("Đã tự kiểm tra · $date", "Marked checked · $date") else tr("Đã tự kiểm tra", "Marked checked")
    EditorialRow(
        title = title,
        sub = sub,
        icon = FpIcons.Check,
        trailing = {
            TextButton(onClick = onUncheck) {
                Text(tr("Bỏ đánh dấu", "Unmark"), style = FpType.Small, color = Fp.Ink2)
            }
        },
    )
}

@Composable
private fun AppShieldSwitchRow(
    icon: ImageVector,
    title: String,
    sub: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    EditorialRow(
        title = title,
        sub = sub,
        icon = icon,
        iconTint = if (checked) Fp.Brand else Fp.Ink3,
        onClick = { onToggle(!checked) },
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White, uncheckedTrackColor = Fp.BgDeep, uncheckedBorderColor = Fp.Bar),
        )
    }
}

@Composable
fun PermissionManagerScreen(state: AppState) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findComponentActivity() }
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle
        if (lifecycle == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) refreshTick++
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    val permStates by produceState(emptyMap<Perm, Boolean>(), refreshTick, ctx) {
        value = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
    }

    val groups = listOf(
        tr("CUỘC GỌI & XÁC MINH NGƯỜI THÂN", "CALLS & VERIFICATION") to listOf(
            Perm.CALL_SCREENING, Perm.PHONE, Perm.CALL_PHONE, Perm.CONTACTS, Perm.OVERLAY,
        ),
        tr("CHẶN WEB & TIN NHẮN LỪA ĐẢO", "WEB & MESSAGE SHIELD") to listOf(
            Perm.VPN, Perm.NOTIF_LISTENER, Perm.NOTIFICATIONS,
        ),
        tr("BẢO VỆ NGÂN HÀNG & CHẠY NỀN", "BANKING GUARD & RELIABILITY") to listOf(
            Perm.USAGE, Perm.BATTERY, Perm.LOCAL_NETWORK,
        ),
    )

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Quyền hệ thống", "System permissions"), onBack = { state.back() })
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            val grantedCount = permStates.values.count { it }
            Text(
                tr("Đã bật $grantedCount/${Perm.entries.size} quyền. Thiếu quyền nào chỉ ảnh hưởng tính năng nền tương ứng, không khóa chức năng kiểm tra thủ công.", "$grantedCount/${Perm.entries.size} permissions enabled. Manual checks remain available without permissions."),
                style = FpType.Body,
                color = Fp.Ink2,
            )
            groups.forEach { (groupTitle, perms) ->
                Spacer(Modifier.height(20.dp))
                Text(groupTitle, style = FpType.Eyebrow, color = Fp.Ink2)
                Spacer(Modifier.height(8.dp))
                Divider()
                perms.forEachIndexed { idx, perm ->
                    val granted = permStates[perm] == true
                    PermissionRowItem(
                        perm = perm,
                        granted = granted,
                        last = idx == perms.lastIndex,
                        onEnable = { activity?.let { act -> perm.request(act) { refreshTick++ } } },
                    )
                }
                Divider()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun PermissionRowItem(
    perm: Perm,
    granted: Boolean,
    last: Boolean,
    onEnable: () -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr(perm.vi, perm.en), style = FpType.Body, color = Fp.Ink, modifier = Modifier.weight(1f))
            if (granted) {
                StatusPill(tr("Đã bật", "On"), tone = TileTone.Ok)
            } else {
                Box(
                    Modifier
                        .heightIn(min = 42.dp)
                        .defaultMinSize(minWidth = 68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Fp.Brand)
                        .warmPress(onClick = onEnable)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tr("Bật", "Enable"), style = FpType.Small.copy(fontWeight = FontWeight.Bold), color = Fp.White)
                }
            }
        }
        if (!last) Divider()
    }
}
