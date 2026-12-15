package com.example.familyprotect.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.BuildConfig
import com.example.familyprotect.core.AccountProfile
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.AuthMethod
import com.example.familyprotect.core.AuthStatus
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.FontScaleTier
import com.example.familyprotect.core.GuardService
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.UsageFocus
import com.example.familyprotect.core.event
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface AccountStage {
    data object Hub : AccountStage
    data object EditProfile : AccountStage
    data object AuthFlow : AccountStage
    data object DeviceManagement : AccountStage
    data object ConsentPrivacy : AccountStage
    data object HelpSupport : AccountStage
    data object AboutApp : AccountStage
}

private fun accountNetworkOnline(ctx: Context): Boolean = runCatching {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(true)

private fun usageFocusLabel(focus: UsageFocus, vi: Boolean): String = when (focus) {
    UsageFocus.SELF -> if (vi) "Bảo vệ bản thân" else "Personal protection"
    UsageFocus.FAMILY_SUPPORT -> if (vi) "Hỗ trợ người thân" else "Family support"
    UsageFocus.BOTH -> if (vi) "Bảo vệ bản thân & gia đình" else "Self & family protection"
}

private fun fontScaleLabel(tier: FontScaleTier, vi: Boolean): String = when (tier) {
    FontScaleTier.NORMAL -> if (vi) "Vừa" else "Standard"
    FontScaleTier.LARGE -> if (vi) "Lớn" else "Large"
    FontScaleTier.EXTRA_LARGE -> if (vi) "Rất lớn" else "XL"
}

private fun formatVerifiedDate(millis: Long?, vi: Boolean): String {
    if (millis == null) return ""
    val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    val d = fmt.format(Date(millis))
    return if (vi) "Xác thực ngày $d" else "Verified $d"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppState) {
    val ctx = LocalContext.current
    val vi = LocalLang.current == Lang.VI

    val ownerName by FamilyStore.ownerNameFlow.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val childName by FamilyStore.childNameFlow.collectAsState()
    val revoked by FamilyStore.connectionRevokedFlow.collectAsState()
    val shareAlerts by FamilyStore.shareAlertsEnabledFlow.collectAsState()
    val shareHelp by FamilyStore.shareHelpRequestsEnabledFlow.collectAsState()

    val historyEnabled by SupportRequestStore.historyEnabledFlow.collectAsState()
    val requests by SupportRequestStore.requests.collectAsState()
    val activities by SupportRequestStore.activities.collectAsState()
    val events by EventBus.events.collectAsState()

    val profile by AccountStore.profileFlow.collectAsState()
    val scope = rememberCoroutineScope()

    val initialStage = remember(state.args["sub"]) {
        when (state.args["sub"]) {
            "auth" -> AccountStage.AuthFlow
            "profile" -> AccountStage.EditProfile
            "devices" -> AccountStage.DeviceManagement
            "consent" -> AccountStage.ConsentPrivacy
            "help" -> AccountStage.HelpSupport
            "about" -> AccountStage.AboutApp
            else -> AccountStage.Hub
        }
    }
    var stage by remember(initialStage) { mutableStateOf(initialStage) }
    var langOpen by remember { mutableStateOf(false) }
    var identitySheetOpen by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }

    val online = remember(stage) { accountNetworkOnline(ctx) }
    val permStates by produceState(lastPermStates, ctx, stage) {
        value = withContext(Dispatchers.Default) { Perm.entries.associateWith { it.granted(ctx) } }
        lastPermStates = value
    }
    val notifOn = permStates[Perm.NOTIFICATIONS] == true

    BackHandler(enabled = stage != AccountStage.Hub) { stage = AccountStage.Hub }

    val effectiveOwnerName = if (state.demoMode && ownerName.isBlank()) "Mẹ Hoa" else ownerName

    when (stage) {
        AccountStage.Hub -> AccountHubView(
            ownerName = effectiveOwnerName,
            profile = profile,
            paired = paired,
            childName = childName,
            connectionRevoked = revoked,
            online = online,
            notifOn = notifOn,
            historyEnabled = historyEnabled,
            lang = state.lang,
            demoMode = state.demoMode,
            vi = vi,
            onBack = { state.back() },
            onOpenEditProfile = { stage = AccountStage.EditProfile },
            onOpenAuth = { stage = AccountStage.AuthFlow },
            onOpenIdentityExplain = { identitySheetOpen = true },
            onOpenPair = { state.go(Screen.Pair) },
            onOpenHelperPreview = { state.go(Screen.HelperPreview) },
            onOpenDevices = { stage = AccountStage.DeviceManagement },
            onOpenHardening = { state.go(Screen.Hardening) },
            onSelectFontScale = { AccountStore.setFontScale(it) },
            onToggleReadAloud = { AccountStore.setReadAloudAuto(it) },
            onTestVoice = {
                var tts: TextToSpeech? = null
                val okMsg = if (vi) "Đã phát thử giọng đọc tiếng Việt" else "Played voice sample"
                val failMsg = if (vi) "Thiết bị chưa bật giọng đọc tiếng Việt" else "Vietnamese voice unavailable"
                tts = TextToSpeech(ctx.applicationContext) { status ->
                    val ok = status == TextToSpeech.SUCCESS &&
                        tts?.setLanguage(Locale("vi", "VN")).let { it != TextToSpeech.LANG_MISSING_DATA && it != TextToSpeech.LANG_NOT_SUPPORTED }
                    if (ok) {
                        tts?.speak(if (vi) "Xin chào, đây là giọng đọc FamilyProtect." else "FamilyProtect voice test.", TextToSpeech.QUEUE_FLUSH, null, "test")
                        state.say(okMsg)
                    } else {
                        state.say(failMsg)
                    }
                }
            },
            onOpenLang = { langOpen = true },
            onToggleHistory = { SupportRequestStore.setHistoryEnabled(it) },
            onOpenConsentPrivacy = { stage = AccountStage.ConsentPrivacy },
            onOpenPermManager = { state.go(Screen.PermManager) },
            onRequestClearHistory = { confirmClearHistory = true },
            onRequestUnpair = { confirmUnpair = true },
            onRequestSignOut = { confirmSignOut = true },
            onRequestDeleteAccount = { confirmDeleteAccount = true },
            onOpenGuide = { state.go(Screen.Guide) },
            onOpenOnboarding = {
                state.args = mapOf("skipSplash" to "1")
                state.go(Screen.Consent)
            },
            onOpenHelp = { stage = AccountStage.HelpSupport },
            onOpenAbout = { stage = AccountStage.AboutApp },
        )

        AccountStage.EditProfile -> EditProfileView(
            initialName = effectiveOwnerName,
            usageFocus = profile.usageFocus,
            authStatus = profile.authStatus,
            verifiedIdentifier = profile.verifiedIdentifier,
            demoMode = state.demoMode,
            vi = vi,
            onSave = { newName, newFocus ->
                if (!state.demoMode || ownerName.isNotBlank()) {
                    FamilyStore.ownerName = newName.trim()
                }
                AccountStore.setUsageFocus(newFocus)
                state.say(if (vi) "Đã cập nhật hồ sơ cá nhân" else "Profile updated")
                stage = AccountStage.Hub
            },
            onBack = { stage = AccountStage.Hub },
        )

        AccountStage.AuthFlow -> AuthFlowView(
            profile = profile,
            online = online,
            vi = vi,
            onBack = { stage = AccountStage.Hub },
            onSignOutRequest = { confirmSignOut = true },
            onDeleteAccountRequest = { confirmDeleteAccount = true },
            onSuccessToast = { msg -> state.say(msg) },
        )

        AccountStage.DeviceManagement -> DeviceManagementView(
            deviceId = FamilyStore.deviceId,
            paired = paired,
            childName = childName,
            revoked = revoked,
            online = online,
            vi = vi,
            onManagePair = { state.go(Screen.Pair) },
            onRequestUnpair = { confirmUnpair = true },
            onBack = { stage = AccountStage.Hub },
        )

        AccountStage.ConsentPrivacy -> ConsentPrivacyView(
            paired = paired,
            childName = childName,
            shareAlerts = shareAlerts,
            shareHelp = shareHelp,
            aiAssistEnabled = profile.aiAssistEnabled,
            onToggleShareAlerts = {
                FamilyStore.shareAlertsEnabled = it
                if (paired) scope.launch { Backend.syncConsent() }
            },
            onToggleShareHelp = {
                FamilyStore.shareHelpRequestsEnabled = it
                if (paired) scope.launch { Backend.syncConsent() }
            },
            onToggleAiAssist = { AccountStore.setAiAssistEnabled(it) },
            onOpenPrivacyDoc = { state.go(Screen.Privacy) },
            onRequestUnpair = { confirmUnpair = true },
            onBack = { stage = AccountStage.Hub },
        )

        AccountStage.HelpSupport -> HelpSupportView(
            onOpenGuide = { state.go(Screen.Guide) },
            onOpenIncident = { state.go(Screen.Lost) },
            onOpenIdentityExplain = { identitySheetOpen = true },
            onOpenOnboarding = {
                state.args = mapOf("skipSplash" to "1")
                state.go(Screen.Consent)
            },
            onBack = { stage = AccountStage.Hub },
        )

        AccountStage.AboutApp -> AboutAppView(
            state = state,
            vi = vi,
            onBack = { stage = AccountStage.Hub },
        )
    }

    if (langOpen) {
        LanguageDialog(
            current = state.lang,
            onPick = {
                state.changeLang(it)
                langOpen = false
            },
            onDismiss = { langOpen = false },
        )
    }

    if (identitySheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { identitySheetOpen = false },
            sheetState = sheetState,
            containerColor = Fp.Bg,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 26.dp),
            ) {
                Text(tr("5 lớp danh tính trong FamilyProtect", "5 identity layers in FamilyProtect"), style = FpType.Headline, color = Fp.Ink)
                Text(
                    tr("Ứng dụng tách bạch từng loại thông tin để không gây nhầm lẫn quyền truy cập.", "Separated clearly so saving a phone never grants account access."),
                    style = FpType.Small,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
                )
                EditorialRow(
                    title = tr("1. Hồ sơ trên máy", "1. Local profile"),
                    sub = tr("Tên hiển thị, cỡ chữ, nhu cầu sử dụng — dùng ngay không cần đăng nhập.", "Display name, text size, usage focus — works without signing in."),
                    icon = FpIcons.User,
                )
                EditorialRow(
                    title = tr("2. Danh tính đã xác thực", "2. Verified identity"),
                    sub = tr("Số điện thoại xác nhận OTP để khôi phục quyền tài khoản khi đổi máy.", "OTP-verified phone number for optional account binding."),
                    icon = FpIcons.UserCheck,
                )
                EditorialRow(
                    title = tr("3. Thiết bị hiện tại", "3. This device"),
                    sub = tr("Mã thiết bị nội bộ (ID: ${FamilyStore.deviceId.take(6).uppercase()}) phục vụ ghép cặp và nhận cảnh báo nền.", "Internal device identifier used for background guard & pairing."),
                    icon = FpIcons.Smartphone,
                )
                EditorialRow(
                    title = tr("4. Số điện thoại tin cậy", "4. Trusted phone contacts"),
                    sub = tr("Chỉ dùng để gọi quay số Android — KHÔNG cấp quyền đăng nhập hay xem dữ liệu.", "Used only for verification dialer — grants no account access."),
                    icon = FpIcons.Phone,
                )
                EditorialRow(
                    title = tr("5. Người hỗ trợ đã liên kết", "5. Linked supporter"),
                    sub = tr("Tài khoản Telegram đã xác nhận mã ghép cặp 2 chiều; không tự gộp với danh bạ khi chưa xác nhận.", "Two-way confirmed Telegram link; never auto-merged with phone contacts."),
                    icon = FpIcons.Send,
                    divider = false,
                )
            }
        }
    }

    if (confirmClearHistory) {
        val totalCount = requests.size + activities.size + events.size
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Xóa toàn bộ lịch sử?", "Clear all local history?"), style = FpType.Headline) },
            text = {
                Text(
                    tr("Thao tác sẽ xóa $totalCount mục cảnh báo, kiểm tra và thẻ nhờ xem trên máy này. Hồ sơ và danh bạ người thân vẫn giữ nguyên.", "Removes $totalCount local alerts, checks, and requests. Profile and saved relatives stay intact."),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        SupportRequestStore.clearLocalHistory()
                        EventBus.clearAll()
                        confirmClearHistory = false
                        state.say(if (vi) "Đã xóa toàn bộ lịch sử cục bộ" else "Cleared local history")
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Xóa tất cả", "Clear all"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Giữ lại", "Cancel"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }

    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Hủy liên kết người hỗ trợ?", "Disconnect supporter?"), style = FpType.Headline) },
            text = {
                Text(
                    tr("Người hỗ trợ sẽ ngừng nhận cảnh báo và thẻ nhờ xem qua Telegram. Các tính năng bảo vệ trên máy vẫn tiếp tục hoạt động.", "Supporter stops receiving Telegram alerts and requests. On-device protections remain active."),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                val revokedOkMsg = tr("Đã hủy liên kết trên máy và máy chủ", "Disconnected locally and on server")
                val revokedPendingMsg = tr("Đã ngừng gửi trên máy; chờ mạng để thu hồi trên máy chủ", "Stopped locally; server revoke will complete when online")
                TextButton(
                    onClick = {
                        confirmUnpair = false
                        scope.launch {
                            val ok = FamilyStore.revokeWithServer()
                            state.say(if (ok) revokedOkMsg else revokedPendingMsg)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Hủy liên kết", "Disconnect"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnpair = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Giữ nguyên", "Keep"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Đăng xuất tài khoản?", "Sign out of account?"), style = FpType.Headline) },
            text = {
                Text(
                    tr("Kiểm tra tin nhắn, gọi số người thân tin cậy và các lớp bảo vệ trên máy vẫn hoạt động bình thường sau khi đăng xuất.", "Local scam checks, trusted relative calling, and on-device shields keep working when signed out."),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        scope.launch {
                            Backend.revokeDeviceTokens()
                        }
                        FamilyStore.clearAuthToken()
                        AccountStore.signOut()
                        state.say(if (vi) "Đã đăng xuất — bảo vệ cục bộ vẫn bật" else "Signed out — local protections active")
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Đăng xuất", "Sign out"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Hủy", "Cancel"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }

    if (confirmDeleteAccount) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAccount = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Xóa thông tin tài khoản?", "Delete account binding?"), style = FpType.Headline) },
            text = {
                Text(
                    tr("Thao tác sẽ gỡ xác thực số điện thoại và xóa lịch sử kiểm tra đã lưu trên máy. Bạn vẫn có thể tiếp tục dùng ứng dụng ở chế độ cục bộ.", "Removes phone authentication and stored check history. You can keep using local protections."),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AccountStore.deleteAccount(clearLocalHistory = true)
                        confirmDeleteAccount = false
                        stage = AccountStage.Hub
                        state.say(if (vi) "Đã xóa thông tin tài khoản" else "Account removed")
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Xóa tài khoản", "Delete account"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAccount = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Giữ lại", "Cancel"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }
}

/* ======================= ACCOUNT HUB MAIN VIEW ======================= */

@Composable
private fun AccountHubView(
    ownerName: String,
    profile: AccountProfile,
    paired: Boolean,
    childName: String,
    connectionRevoked: Boolean,
    online: Boolean,
    notifOn: Boolean,
    historyEnabled: Boolean,
    lang: Lang,
    demoMode: Boolean,
    vi: Boolean,
    onBack: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenIdentityExplain: () -> Unit,
    onOpenPair: () -> Unit,
    onOpenHelperPreview: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenHardening: () -> Unit,
    onSelectFontScale: (FontScaleTier) -> Unit,
    onToggleReadAloud: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onOpenLang: () -> Unit,
    onToggleHistory: (Boolean) -> Unit,
    onOpenConsentPrivacy: () -> Unit,
    onOpenPermManager: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onRequestUnpair: () -> Unit,
    onRequestSignOut: () -> Unit,
    onRequestDeleteAccount: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val isSignedIn = profile.authStatus == AuthStatus.SIGNED_IN
    val displayName = ownerName.ifBlank { tr("Hồ sơ cục bộ", "Local profile") }
    val authSummary = when (profile.authStatus) {
        AuthStatus.SIGNED_IN -> "${tr("Đã xác thực", "Verified")} · ${profile.verifiedIdentifier}"
        AuthStatus.FAILED -> tr("Xác thực chưa hoàn tất — bấm để thử lại", "Verification incomplete — tap to retry")
        AuthStatus.SIGNED_OUT -> tr("Chưa đăng nhập · Đang dùng chế độ cục bộ", "Signed out · Local protection active")
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Tài khoản", "Account"), onBack = onBack)

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            if (!online) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.WarnTint)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(18.dp))
                    Text(
                        tr("Đang ngoại tuyến — hồ sơ và bảo vệ cục bộ vẫn hoạt động bình thường.", "Offline — local profile and on-device tools keep working."),
                        style = FpType.Small,
                        color = Fp.Warn,
                    )
                }
            }

            // Personalized open profile header (not a rigid box card)
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .warmPress(onClick = onOpenEditProfile)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    FamilyPortrait(name = displayName, relation = "", size = 64.dp)
                    if (isSignedIn) {
                        Box(
                            Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Fp.Bg)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(Fp.Brand),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(FpIcons.Check, null, tint = Fp.White, modifier = Modifier.size(11.dp))
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(displayName, style = FpType.Display.copy(fontSize = 24.sp), color = Fp.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        usageFocusLabel(profile.usageFocus, vi),
                        style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                        color = Fp.Brand,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        authSummary,
                        style = FpType.Small,
                        color = if (profile.authStatus == AuthStatus.FAILED) Fp.Warn else Fp.Ink2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Icon(FpIcons.Edit, contentDescription = tr("Sửa hồ sơ", "Edit profile"), tint = Fp.Ink3, modifier = Modifier.size(20.dp))
            }

            if (!isSignedIn) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Fp.SageSoft)
                        .warmPress(onClick = onOpenAuth)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Đăng nhập hoặc xác thực danh tính", "Sign in or verify identity"), style = FpType.Title.copy(fontWeight = FontWeight.SemiBold), color = Fp.BrandDark)
                        Text(
                            tr("Tùy chọn — bảo vệ tại máy vẫn hoạt động khi chưa đăng nhập", "Optional — local checks always work without signing in"),
                            style = FpType.Small,
                            color = Fp.Ink2,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Icon(FpIcons.Chevron, null, tint = Fp.BrandDark, modifier = Modifier.size(18.dp))
                }
            }

            // 1. HỒ SƠ
            AccountSectionHeader(tr("Hồ sơ", "Profile"))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Tên hiển thị & Nhu cầu sử dụng", "Display name & usage focus"),
                    sub = "$displayName · ${usageFocusLabel(profile.usageFocus, vi)}",
                    icon = FpIcons.User,
                    onClick = onOpenEditProfile,
                )
                EditorialRow(
                    title = tr("Tài khoản & Phương thức đăng nhập", "Account & sign-in method"),
                    sub = when (profile.authMethod) {
                        AuthMethod.DEVICE_KEY -> tr("Khóa thiết bị bảo mật (${profile.verifiedIdentifier})", "Device Key (${profile.verifiedIdentifier})")
                        AuthMethod.PHONE_OTP -> tr("Số điện thoại OTP (${profile.verifiedIdentifier})", "Phone OTP (${profile.verifiedIdentifier})")
                        AuthMethod.GOOGLE -> "Google (${profile.verifiedIdentifier})"
                        AuthMethod.NONE -> tr("Chưa đăng nhập — bấm để xác thực", "Signed out — tap to sign in")
                    },
                    icon = FpIcons.UserCheck,
                    divider = false,
                    onClick = onOpenAuth,
                )
            }

            // 2. GIA ĐÌNH VÀ BẢO VỆ
            AccountSectionHeader(tr("Gia đình và bảo vệ", "Family & protection"))
            val pairSub = when {
                !online -> tr("Đang mất kết nối mạng — không thể kiểm tra đồng bộ", "Offline — cannot sync status")
                paired -> if (childName.isNotBlank()) tr("Đã liên kết hỗ trợ với $childName", "Connected to $childName") else tr("Đã liên kết người hỗ trợ", "Supporter connected")
                connectionRevoked -> tr("Liên kết trước đó đã hủy — có thể mời lại", "Previous link disconnected — tap to relink")
                else -> tr("Chưa liên kết người hỗ trợ", "No supporter linked yet")
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Liên kết người hỗ trợ", "Supporter link"),
                    sub = pairSub,
                    icon = FpIcons.Users,
                    onClick = onOpenPair,
                )
                EditorialRow(
                    title = tr("Chế độ người hỗ trợ", "Supporter mode"),
                    sub = tr("Nhận và phản hồi yêu cầu hỗ trợ từ bố mẹ ngay trong app", "Receive and reply to parent help requests inside the app"),
                    icon = FpIcons.Send,
                    onClick = onOpenHelperPreview,
                )
                EditorialRow(
                    title = tr("Quản lý thiết bị", "Device management"),
                    sub = tr("Thiết bị này · Mã ${FamilyStore.deviceId.take(6).uppercase()}", "This device · ID ${FamilyStore.deviceId.take(6).uppercase()}"),
                    icon = FpIcons.Smartphone,
                    onClick = onOpenDevices,
                )
                EditorialRow(
                    title = tr("Thiết lập bảo vệ điện thoại", "Protection setup"),
                    sub = tr("Cuộc gọi, đường dẫn, ứng dụng ngân hàng và cảnh báo APK", "Calls, links, banking guard, and sideloaded APKs"),
                    icon = FpIcons.ShieldOk,
                    divider = false,
                    onClick = onOpenHardening,
                )
            }

            // 3. TÙY CHỈNH
            AccountSectionHeader(tr("Tùy chỉnh", "Preferences"))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Thông báo cảnh báo", "Alert notifications"),
                    sub = if (notifOn || demoMode) tr("Đang bật — nhận cảnh báo kịp thời", "On — alerts enabled") else tr("Đang tắt — bấm để bật lại", "Off — tap to enable"),
                    icon = FpIcons.Bell,
                    iconTint = if (notifOn || demoMode) Fp.Brand else Fp.Warn,
                    onClick = onOpenHardening,
                )
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(FpIcons.TextSize, null, tint = Fp.Brand, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Cỡ chữ hiển thị", "Text size"), style = FpType.Title, color = Fp.Ink)
                            Text(tr("Tăng kích thước chữ toàn ứng dụng cho dễ đọc", "Scale text across the app for easier reading"), style = FpType.Small, color = Fp.Ink2)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FontScaleTier.entries.forEach { tier ->
                            val selected = profile.fontScale == tier
                            Box(
                                Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) Fp.Brand else Fp.Bg)
                                    .warmPress(onClick = { onSelectFontScale(tier) })
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    fontScaleLabel(tier, vi),
                                    style = FpType.Small.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) Fp.White else Fp.Ink,
                                )
                            }
                        }
                    }
                }
                Divider(start = 36.dp)
                EditorialRow(
                    title = tr("Tự động đọc to kết quả", "Auto read results aloud"),
                    sub = tr("Ưu tiên hỗ trợ giọng đọc ở màn kiểm tra rủi ro", "Read warnings aloud on check results"),
                    icon = FpIcons.Speaker,
                    onClick = { onToggleReadAloud(!profile.readAloudAuto) },
                ) {
                    Switch(
                        checked = profile.readAloudAuto,
                        onCheckedChange = onToggleReadAloud,
                        colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White),
                    )
                }
                EditorialRow(
                    title = tr("Kiểm tra giọng đọc tiếng Việt", "Test Vietnamese voice"),
                    icon = FpIcons.Play,
                    onClick = onTestVoice,
                )
                EditorialRow(
                    title = tr("Ngôn ngữ", "Language"),
                    sub = if (lang == Lang.VI) "Tiếng Việt" else "English",
                    icon = FpIcons.Globe,
                    divider = false,
                    onClick = onOpenLang,
                )
            }

            // 4. QUYỀN RIÊNG TƯ
            AccountSectionHeader(tr("Quyền riêng tư", "Privacy"))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Lưu lịch sử trên thiết bị", "Save history on device"),
                    sub = tr("Lưu tóm tắt cảnh báo & lượt kiểm tra ngay tại máy", "Keep summaries locally without raw SMS or OTPs"),
                    icon = FpIcons.Clock,
                    onClick = { onToggleHistory(!historyEnabled) },
                ) {
                    Switch(
                        checked = historyEnabled,
                        onCheckedChange = onToggleHistory,
                        colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White),
                    )
                }
                EditorialRow(
                    title = tr("Quyền riêng tư", "Privacy controls"),
                    sub = tr("Kiểm soát chính xác nội dung chia sẻ và trợ lý AI", "Control what gets shared and AI assistance"),
                    icon = FpIcons.EyeOff,
                    onClick = onOpenConsentPrivacy,
                )
                EditorialRow(
                    title = tr("Quyền truy cập Android", "Android permissions"),
                    icon = FpIcons.Lock,
                    onClick = onOpenPermManager,
                )
                EditorialRow(
                    title = tr("Xóa lịch sử trên thiết bị", "Clear local history"),
                    icon = FpIcons.Trash,
                    iconTint = Fp.Danger,
                    titleColor = Fp.Danger,
                    divider = paired || isSignedIn,
                    onClick = onRequestClearHistory,
                )
                if (paired && !demoMode) {
                    EditorialRow(
                        title = tr("Hủy liên kết người hỗ trợ", "Disconnect supporter"),
                        icon = FpIcons.Unlink,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = isSignedIn,
                        onClick = onRequestUnpair,
                    )
                }
                if (isSignedIn) {
                    EditorialRow(
                        title = tr("Đăng xuất tài khoản", "Sign out"),
                        sub = tr("Bảo vệ cục bộ và danh bạ tin cậy vẫn hoạt động", "Local protections and contacts stay active"),
                        icon = FpIcons.LogOut,
                        onClick = onRequestSignOut,
                    )
                    EditorialRow(
                        title = tr("Quản lý & xóa tài khoản", "Manage & delete account"),
                        icon = FpIcons.Trash,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = false,
                        onClick = onRequestDeleteAccount,
                    )
                }
            }

            // 5. TRỢ GIÚP
            AccountSectionHeader(tr("Trợ giúp", "Help"))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Hướng dẫn sử dụng & nhận diện lừa đảo", "User guide & scam handbook"),
                    icon = FpIcons.Book,
                    onClick = onOpenGuide,
                )
                EditorialRow(
                    title = tr("Xem lại phần giới thiệu ban đầu", "Replay onboarding walkthrough"),
                    icon = FpIcons.RefreshCw,
                    onClick = onOpenOnboarding,
                )
                EditorialRow(
                    title = tr("Liên hệ hỗ trợ & xử lý sự cố", "Contact support & incident help"),
                    icon = FpIcons.HelpCircle,
                    onClick = onOpenHelp,
                )
                EditorialRow(
                    title = tr("Giới thiệu ứng dụng", "About FamilyProtect"),
                    sub = tr("Phiên bản ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"),
                    icon = FpIcons.Info,
                    divider = false,
                    onClick = onOpenAbout,
                )
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun AccountSectionHeader(title: String) {
    Text(
        title,
        style = FpType.Section,
        color = Fp.Ink,
        modifier = Modifier.padding(top = 24.dp, bottom = 10.dp),
    )
}

/* ======================= SUB-SCREEN: EDIT PROFILE & ROLE ======================= */

@Composable
private fun EditProfileView(
    initialName: String,
    usageFocus: UsageFocus,
    authStatus: AuthStatus,
    verifiedIdentifier: String,
    demoMode: Boolean,
    vi: Boolean,
    onSave: (String, UsageFocus) -> Unit,
    onBack: () -> Unit,
) {
    var nameInput by remember(initialName) { mutableStateOf(initialName) }
    var focus by remember(usageFocus) { mutableStateOf(usageFocus) }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Hồ sơ cá nhân", "Edit profile"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FamilyPortrait(name = nameInput, relation = "", size = 64.dp)
                Column(Modifier.weight(1f)) {
                    Text(nameInput.trim().ifBlank { tr("Hồ sơ cục bộ", "Local profile") }, style = FpType.Headline, color = Fp.Ink)
                    Text(
                        if (authStatus == AuthStatus.SIGNED_IN) "${tr("Đã xác thực", "Verified")} · $verifiedIdentifier"
                        else tr("Hồ sơ lưu trên máy — sửa tự do khi chưa đăng nhập", "Stored locally — editable anytime"),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("Tên hiển thị", "Display name"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                enabled = !demoMode || initialName.isNotBlank(),
                textStyle = FpType.Body,
                shape = RoundedCornerShape(14.dp),
                placeholder = { Text(tr("Ví dụ: Mẹ Hoa, Bác An", "e.g. Mom, Dad"), style = FpType.Body, color = Fp.Ink3) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.LineStrong,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(22.dp))
            Text(tr("Nhu cầu sử dụng ưu tiên", "Primary usage focus"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
            Text(tr("Không khóa cứng vai trò — bạn luôn đổi được bất cứ lúc nào.", "Not locked — switch freely anytime."), style = FpType.Small, color = Fp.Ink2)
            Spacer(Modifier.height(10.dp))

            val focusOptions = listOf(
                UsageFocus.SELF to tr("Bảo vệ bản thân", "Protect myself"),
                UsageFocus.FAMILY_SUPPORT to tr("Hỗ trợ bảo vệ người thân", "Help protect family"),
                UsageFocus.BOTH to tr("Cả hai nhu cầu", "Both"),
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                focusOptions.forEach { (item, label) ->
                    val on = focus == item
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (on) Fp.SageSoft else Fp.Paper)
                            .border(if (on) 1.5.dp else 1.dp, if (on) Fp.Brand else Fp.Line, RoundedCornerShape(16.dp))
                            .warmPress(onClick = { focus = item }, role = Role.RadioButton)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(label, style = FpType.Body.copy(fontWeight = FontWeight.Medium), color = Fp.Ink)
                        if (on) Icon(FpIcons.Check, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Foot {
            FpButton(text = tr("Lưu thay đổi", "Save changes"), onClick = { onSave(nameInput, focus) }, big = true)
        }
    }
}

/* ======================= SUB-SCREEN: PROGRESSIVE AUTH FLOW ======================= */

@Composable
private fun AuthFlowView(
    profile: AccountProfile,
    online: Boolean,
    vi: Boolean,
    onBack: () -> Unit,
    onSignOutRequest: () -> Unit,
    onDeleteAccountRequest: () -> Unit,
    onSuccessToast: (String) -> Unit,
) {
    var phoneInput by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var pendingPreviewCode by remember { mutableStateOf<String?>(null) }
    var pendingNormalizedPhone by remember { mutableStateOf<String?>(null) }
    var recoveryMode by remember { mutableStateOf(false) }
    var deviceAuthBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val errorMessage = when (profile.lastError) {
        "INVALID_PHONE" -> tr("Vui lòng nhập số điện thoại hợp lệ gồm 9–11 chữ số.", "Please enter a valid 9–11 digit phone number.")
        "OTP_NOT_REQUESTED" -> tr("Hãy yêu cầu mã xác nhận trước.", "Request a verification code first.")
        "OTP_EXPIRED" -> tr("Mã xác nhận đã hết hạn sau 5 phút. Hãy lấy mã mới.", "Verification code expired. Request a new code.")
        "OTP_MISMATCH" -> tr("Mã 6 số chưa khớp. Vui lòng kiểm tra lại.", "6-digit code doesn't match.")
        "REAL_OTP_PROVIDER_REQUIRED" -> tr("Bản dựng này chưa gắn cổng SMS nhà mạng — hãy dùng Xác thực khóa thiết bị phía trên.", "SMS carrier OTP is not active in this build — use Device Key authentication above.")
        "DEVICE_AUTH_UNAVAILABLE" -> tr("Chưa kết nối được máy chủ xác thực. Hãy kiểm tra mạng và thử lại.", "Could not reach auth server. Check network and retry.")
        null -> null
        else -> profile.lastError
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Tài khoản & Xác thực", "Account & Sign-in"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            if (!online) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.WarnTint)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(18.dp))
                    Text(
                        tr("Đang mất mạng — xác thực trực tuyến tạm gián đoạn nhưng các tính năng cục bộ vẫn dùng bình thường.", "Offline — remote verification pauses while local checks remain active."),
                        style = FpType.Small,
                        color = Fp.Warn,
                    )
                }
                Spacer(Modifier.height(14.dp))
            }

            if (profile.authStatus == AuthStatus.SIGNED_IN) {
                // SIGNED IN STATE
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Fp.SageSoft)
                        .padding(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(FpIcons.UserCheck, null, tint = Fp.Brand, modifier = Modifier.size(22.dp))
                        Text(tr("Đã xác thực danh tính", "Identity verified"), style = FpType.Title.copy(fontWeight = FontWeight.SemiBold), color = Fp.BrandDark)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        profile.verifiedIdentifier,
                        style = FpType.Headline.copy(fontFeatureSettings = "tnum"),
                        color = Fp.Ink,
                    )
                    val verifiedWhen = formatVerifiedDate(profile.verifiedAt, vi)
                    if (verifiedWhen.isNotBlank()) {
                        val methodLabel = when (profile.authMethod) {
                            AuthMethod.DEVICE_KEY -> tr("Xác thực khóa thiết bị Bearer", "Cryptographic Device Key")
                            AuthMethod.PHONE_OTP -> tr("Xác thực số điện thoại OTP", "Phone OTP")
                            AuthMethod.GOOGLE -> "Google"
                            AuthMethod.NONE -> ""
                        }
                        Text(
                            "$verifiedWhen · $methodLabel",
                            style = FpType.Small,
                            color = Fp.Ink2,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                    EditorialRow(
                        title = tr("Cập nhật hoặc đổi số xác thực", "Change or recover verified phone"),
                        sub = tr("Xác nhận lại bằng mã OTP mới mà không mất danh bạ.", "Verify a new phone via OTP without losing contacts."),
                        icon = FpIcons.RefreshCw,
                        onClick = {
                            AccountStore.signOut()
                            recoveryMode = true
                        },
                    )
                    EditorialRow(
                        title = tr("Đăng xuất khỏi tài khoản", "Sign out"),
                        sub = tr("Kiểm tra lừa đảo, gọi số lưu và bảo vệ máy vẫn tiếp tục chạy.", "Local checks and trusted calling keep working."),
                        icon = FpIcons.LogOut,
                        onClick = onSignOutRequest,
                    )
                    EditorialRow(
                        title = tr("Xóa thông tin tài khoản", "Delete account binding"),
                        icon = FpIcons.Trash,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = false,
                        onClick = onDeleteAccountRequest,
                    )
                }
            } else {
                // SIGNED OUT / FAILED / RECOVERY FLOW
                val deviceAuthOkMsg = tr("Đã xác thực khóa thiết bị với máy chủ", "Device key session verified with server")
                Text(
                    if (recoveryMode) tr("Khôi phục quyền truy cập", "Recover account access")
                    else tr("Xác thực không cần mật khẩu", "Passwordless authentication"),
                    style = FpType.Display,
                    color = Fp.Ink,
                )
                Text(
                    tr("Không cần ghi nhớ mật khẩu phức tạp. Chỉ dùng khi bạn muốn gắn danh tính thiết bị hoặc đồng bộ kết nối gia đình.", "No complex password needed. Optional — local anti-scam features work without signing in."),
                    style = FpType.Body,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 8.dp),
                )

                Spacer(Modifier.height(14.dp))
                FpButton(
                    text = if (deviceAuthBusy) tr("Đang xác thực khóa thiết bị…", "Verifying device key…")
                    else tr("Xác thực nhanh bằng khóa thiết bị", "Sign in with cryptographic Device Key"),
                    onClick = {
                        if (deviceAuthBusy) return@FpButton
                        deviceAuthBusy = true
                        AccountStore.clearAuthError()
                        scope.launch {
                            val reg = Backend.registerDeviceAuth()
                            val session = if (reg != null) Backend.verifyAuthSession() else null
                            deviceAuthBusy = false
                            if (reg != null && session != null) {
                                AccountStore.signInWithDeviceKey(session.deviceId, session.tokenVersion)
                                recoveryMode = false
                                onSuccessToast(deviceAuthOkMsg)
                            } else {
                                AccountStore.failAuth("DEVICE_AUTH_UNAVAILABLE")
                            }
                        }
                    },
                    icon = FpIcons.Key,
                    big = true,
                )

                if (errorMessage != null) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Fp.DangerTint)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(FpIcons.Alert, null, tint = Fp.Danger, modifier = Modifier.size(18.dp))
                        Text(errorMessage, style = FpType.Small, color = Fp.Danger)
                    }
                }

                if (BuildConfig.ALLOW_SIMULATED_OTP) {
                    Spacer(Modifier.height(18.dp))
                    Text(tr("Hoặc thử nghiệm OTP cục bộ (chỉ bản Debug)", "Or test with Phone OTP (Debug build only)"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink2)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it; AccountStore.clearAuthError() },
                        singleLine = true,
                        textStyle = FpType.Body.copy(fontFeatureSettings = "tnum"),
                        shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("0912 345 678", style = FpType.Body, color = Fp.Ink3) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Fp.Paper,
                            unfocusedContainerColor = Fp.Paper,
                            focusedBorderColor = Fp.Brand,
                            unfocusedBorderColor = Fp.LineStrong,
                            focusedTextColor = Fp.Ink,
                            unfocusedTextColor = Fp.Ink,
                            cursorColor = Fp.Brand,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    FpButton(
                        text = if (pendingNormalizedPhone == null) tr("Nhận mã xác nhận 6 số", "Get 6-digit verification code")
                        else tr("Gửi lại mã mới", "Request a new code"),
                        onClick = {
                            val issued = AccountStore.requestPhoneOtp(phoneInput)
                            if (issued.ok) {
                                pendingNormalizedPhone = issued.normalizedPhone
                                pendingPreviewCode = issued.devPreviewCode
                                otpInput = ""
                            }
                        },
                        tone = Tone.Outline,
                        icon = FpIcons.Key,
                    )
                }

                if (pendingNormalizedPhone != null) {
                    Spacer(Modifier.height(18.dp))
                    if (pendingPreviewCode != null) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Fp.BrandTint)
                                .padding(14.dp),
                        ) {
                            Text(
                                tr("Mã xác nhận dùng thử cục bộ (chưa gắn cổng SMS nhà mạng)", "Local MVP verification code (no SMS carrier connected)"),
                                style = FpType.Small,
                                color = Fp.BrandDark,
                            )
                            Text(
                                pendingPreviewCode.orEmpty(),
                                style = FpType.Headline.copy(fontSize = 24.sp, letterSpacing = 4.sp, fontFeatureSettings = "tnum"),
                                color = Fp.BrandDark,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    Text(tr("Nhập mã xác nhận 6 số", "Enter 6-digit code"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = otpInput,
                        onValueChange = { raw -> otpInput = raw.filter { it.isDigit() }.take(6); AccountStore.clearAuthError() },
                        singleLine = true,
                        textStyle = FpType.Body.copy(letterSpacing = 3.sp, fontFeatureSettings = "tnum"),
                        shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("123456", style = FpType.Body, color = Fp.Ink3) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Fp.Paper,
                            unfocusedContainerColor = Fp.Paper,
                            focusedBorderColor = Fp.Brand,
                            unfocusedBorderColor = Fp.LineStrong,
                            focusedTextColor = Fp.Ink,
                            unfocusedTextColor = Fp.Ink,
                            cursorColor = Fp.Brand,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    FpButton(
                        text = tr("Xác nhận đăng nhập", "Verify & sign in"),
                        onClick = {
                            if (AccountStore.verifyPhoneOtp(otpInput)) {
                                pendingNormalizedPhone = null
                                pendingPreviewCode = null
                                otpInput = ""
                                recoveryMode = false
                                onSuccessToast(if (vi) "Xác thực tài khoản thành công" else "Account verified")
                            }
                        },
                        big = true,
                    )
                }

                Spacer(Modifier.height(24.dp))
                Divider()
                EditorialRow(
                    title = tr("Phương thức Google Sign-In", "Google Sign-In option"),
                    sub = tr("Bản hiện tại không yêu cầu Google Play Services Auth; dùng Số điện thoại OTP để đơn giản cho người lớn tuổi.", "Not active in this standalone build — use Phone OTP for simplicity."),
                    icon = FpIcons.Globe,
                    onClick = {
                        AccountStore.failAuth(
                            if (vi) "Google Sign-In chưa bật trên bản dựng cục bộ này. Vui lòng dùng Số điện thoại OTP phía trên."
                            else "Google Sign-In is not configured in this build. Please use Phone OTP above.",
                        )
                    },
                )
                EditorialRow(
                    title = tr("Khôi phục quyền truy cập nếu đổi máy", "Recover access on a new phone"),
                    sub = tr("Xác nhận lại bằng đúng số điện thoại đã đăng ký để cấp lại phiên.", "Verify with your phone number to restore session binding."),
                    icon = FpIcons.RefreshCw,
                    divider = false,
                    onClick = { recoveryMode = true },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN: DEVICE MANAGEMENT ======================= */

@Composable
private fun DeviceManagementView(
    deviceId: String,
    paired: Boolean,
    childName: String,
    revoked: Boolean,
    online: Boolean,
    vi: Boolean,
    onManagePair: () -> Unit,
    onRequestUnpair: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Quản lý thiết bị", "Device management"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(18.dp)) {
                StatusPill(
                    text = if (online) tr("Thiết bị đang hoạt động", "Device active") else tr("Đang ngoại tuyến", "Offline"),
                    tone = if (online) TileTone.Ok else TileTone.Warn,
                )
                Spacer(Modifier.height(10.dp))
                Text(tr("Điện thoại hiện tại", "Current phone"), style = FpType.Headline, color = Fp.Ink)
                Text(
                    tr("Mã định danh thiết bị: ${deviceId.take(12).uppercase()}", "Device ID: ${deviceId.take(12).uppercase()}"),
                    style = FpType.Label.copy(fontFeatureSettings = "tnum"),
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    tr("Kiểm tra văn bản, OCR ảnh chụp và gọi số tin cậy luôn chạy ngay trên máy này mà không phụ thuộc máy chủ.", "Text check, screenshot OCR, and trusted dialing always run locally on this phone."),
                    style = FpType.Small,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("KẾT NỐI ĐỒNG BỘ HAI THIẾT BỊ", "TWO-DEVICE LINK"), style = FpType.Eyebrow, color = Fp.Ink2)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = when {
                        paired -> if (childName.isNotBlank()) tr("Đã ghép cặp với $childName (Telegram)", "Paired with $childName (Telegram)") else tr("Đã ghép cặp qua Telegram", "Paired via Telegram")
                        revoked -> tr("Liên kết trước đó đã hủy", "Previous link disconnected")
                        else -> tr("Chưa ghép cặp thiết bị hỗ trợ", "No supporter channel paired")
                    },
                    sub = tr("Phía người hỗ trợ sử dụng bot Telegram, không bắt buộc cài thêm app.", "Supporter side uses Telegram — no separate supporter app assumed."),
                    icon = FpIcons.Send,
                    divider = paired,
                    onClick = onManagePair,
                )
                if (paired) {
                    EditorialRow(
                        title = tr("Hủy ghép cặp thiết bị này", "Disconnect this device"),
                        icon = FpIcons.Unlink,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = false,
                        onClick = onRequestUnpair,
                    )
                }
            }
        }
    }
}

/* ======================= SUB-SCREEN: TWO-WAY CONSENT & PRIVACY ======================= */

@Composable
private fun ConsentPrivacyView(
    paired: Boolean,
    childName: String,
    shareAlerts: Boolean,
    shareHelp: Boolean,
    aiAssistEnabled: Boolean = false,
    onToggleShareAlerts: (Boolean) -> Unit,
    onToggleShareHelp: (Boolean) -> Unit,
    onToggleAiAssist: (Boolean) -> Unit = {},
    onOpenPrivacyDoc: () -> Unit,
    onRequestUnpair: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Quyền riêng tư", "Privacy"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(tr("Nguyên tắc đồng thuận hai bên", "Two-way transparency rules"), style = FpType.Display, color = Fp.Ink)
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Kết nối với ai", "Who you connect with"),
                    sub = if (paired && childName.isNotBlank()) tr("Đang liên kết với: $childName qua Telegram", "Linked with: $childName on Telegram")
                    else tr("Chỉ kết nối khi cả hai bên xác nhận mã ghép cặp 6 số.", "Only after mutual confirmation via 6-digit invite code."),
                    icon = FpIcons.Users,
                )
                EditorialRow(
                    title = tr("Dữ liệu được chia sẻ", "What gets shared"),
                    sub = tr("Tên tình huống, thời điểm và tối đa 3 lý do ngắn — không gửi nguyên văn tin nhắn, OTP, mật khẩu hay GPS.", "Situation summary, timestamp, and up to 3 reasons — never raw SMS, OTPs, or GPS."),
                    icon = FpIcons.EyeOff,
                )
                EditorialRow(
                    title = tr("Khi nào gửi & quyền người hỗ trợ", "When sent & supporter role"),
                    sub = tr("Chỉ gửi khi bạn bấm Nhờ xem hoặc khi có cảnh báo nguy hiểm được phép chia sẻ. Người hỗ trợ chỉ xem và gọi lại xác minh.", "Sent on your request or permitted high-risk alert. Supporters only view & call back."),
                    icon = FpIcons.Send,
                    divider = false,
                )
            }

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Chia sẻ cảnh báo khẩn cấp", "Share urgent risk alerts"),
                    sub = tr("Thông báo cho người hỗ trợ khi có nguy cơ cao", "Notify linked supporter on urgent risk"),
                    icon = FpIcons.Alert,
                    onClick = { onToggleShareAlerts(!shareAlerts) },
                ) {
                    Switch(checked = shareAlerts, onCheckedChange = onToggleShareAlerts, colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White))
                }
                EditorialRow(
                    title = tr("Cho phép gửi thẻ nhờ xem", "Allow sending help review cards"),
                    sub = tr("Gửi tóm tắt từ màn Kết quả kiểm tra hoặc Gia đình", "Send summaries from Check Results or Family"),
                    icon = FpIcons.UserCheck,
                    onClick = { onToggleShareHelp(!shareHelp) },
                ) {
                    Switch(checked = shareHelp, onCheckedChange = onToggleShareHelp, colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White))
                }
                EditorialRow(
                    title = tr("Hỗ trợ tóm tắt tình huống bằng AI", "AI situational summary assist"),
                    sub = tr("Mặc định tắt. Khi bật, chỉ gửi chữ đã ẩn OTP/STK để tóm tắt ngắn cho bạn — không lưu trên máy chủ.", "Off by default. When turned on, sends redacted text only for short summaries — never stored on server."),
                    icon = FpIcons.ShieldOk,
                    divider = paired,
                    onClick = { onToggleAiAssist(!aiAssistEnabled) },
                ) {
                    Switch(checked = aiAssistEnabled, onCheckedChange = onToggleAiAssist, colors = SwitchDefaults.colors(checkedTrackColor = Fp.Brand, checkedThumbColor = Fp.White))
                }
                if (paired) {
                    EditorialRow(
                        title = tr("Ngừng chia sẻ & hủy liên kết ngay", "Stop sharing & disconnect"),
                        icon = FpIcons.Unlink,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = false,
                        onClick = onRequestUnpair,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            FpButton(text = tr("Xem cam kết quyền riêng tư đầy đủ", "Read full privacy details"), onClick = onOpenPrivacyDoc, tone = Tone.Outline)
        }
    }
}

/* ======================= SUB-SCREEN: HELP & ABOUT ======================= */

@Composable
private fun HelpSupportView(
    onOpenGuide: () -> Unit,
    onOpenIncident: () -> Unit,
    onOpenIdentityExplain: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Liên hệ & Trợ giúp", "Support & Help"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Fp.Paper).padding(horizontal = 16.dp)) {
                EditorialRow(
                    title = tr("Xử lý sự cố ngay (lỡ chuyển tiền / cài app lạ)", "Urgent incident response"),
                    sub = tr("Mở danh sách tổng đài ngân hàng và 3 bước hành động khẩn cấp", "Bank hotlines and 3 immediate offline action steps"),
                    icon = FpIcons.Alert,
                    iconTint = Fp.Danger,
                    onClick = onOpenIncident,
                )
                EditorialRow(
                    title = tr("Cẩm nang nhận diện lừa đảo", "Scam prevention handbook"),
                    icon = FpIcons.Book,
                    onClick = onOpenGuide,
                )
                EditorialRow(
                    title = tr("Cách phân biệt thông tin gia đình", "How family roles work"),
                    sub = tr("Số tin cậy, hồ sơ máy và tài khoản hỗ trợ tách biệt", "Trusted phone contacts, local profile & supporter links"),
                    icon = FpIcons.Info,
                    onClick = onOpenIdentityExplain,
                )
                EditorialRow(
                    title = tr("Xem lại hướng dẫn bắt đầu", "Replay onboarding walkthrough"),
                    icon = FpIcons.RefreshCw,
                    divider = false,
                    onClick = onOpenOnboarding,
                )
            }
        }
    }
}

@Composable
private fun AboutAppView(
    state: AppState,
    vi: Boolean,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var comboText by remember { mutableStateOf(FamilyStore.comboMinSeconds.toString()) }
    val comboInvalid = parseValidComboMinSeconds(comboText) == null

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Giới thiệu ứng dụng", "About FamilyProtect"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppMark(52.dp)
                Column(Modifier.weight(1f)) {
                    Text("FamilyProtect", style = FpType.Headline, color = Fp.Ink)
                    val unlockedMsg = tr("Đã mở chế độ Demo & Giám khảo", "Demo controls unlocked")
                    Text(
                        tr("Phiên bản ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"),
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
            Text(
                tr("Ứng dụng bảo vệ cá nhân & gia đình trước các nguy cơ lừa đảo trên môi trường số. Kiểm tra tại máy, xác minh qua số lưu và hỗ trợ gia đình tôn trọng quyền riêng tư.", "Personal and family digital safety assistant combining local scam checks, saved-number verification, and privacy-first supporter links."),
                style = FpType.Body,
                color = Fp.Ink2,
            )
            Spacer(Modifier.height(18.dp))
            PartnerRows()

            if (state.demoControlsUnlocked) {
                val testSentMsg = tr("Đã gửi sự kiện thử", "Test event sent")
                val pairedMsg = tr("Đã đánh dấu đã ghép cặp", "Marked as paired")
                Spacer(Modifier.height(24.dp))
                Text(tr("CHẾ ĐỘ DEMO & GIÁM KHẢO", "DEMO & JUDGE MODE"), style = FpType.Eyebrow, color = Fp.Ink2)
                Spacer(Modifier.height(8.dp))
                Divider()
                val demos = listOf(
                    Triple(FpIcons.PhoneOff, tr("Mô phỏng: Chặn số lừa đảo", "Sim: Scam number blocked")) { state.demo("blocked") },
                    Triple(FpIcons.Phone, tr("Mô phỏng: Cuộc gọi từ số lạ", "Sim: Unknown caller")) { state.demo("incoming") },
                    Triple(FpIcons.Bank, tr("Mô phỏng: Mở ngân hàng khi gọi", "Sim: Banking during call")) { state.demo("incall") },
                    Triple(FpIcons.Video, tr("Mô phỏng: Cuộc gọi video Zalo", "Sim: Zalo video call")) { state.demo("chat_call") },
                    Triple(FpIcons.Unlink, tr("Mô phỏng: Truy cập trang lừa đảo", "Sim: Scam website")) { state.demo("chat_link") },
                    Triple(FpIcons.Package, tr("Mô phỏng: Cài ứng dụng nguy hiểm", "Sim: Harmful app install")) { state.demo("chat_apk") },
                )
                demos.forEach { (icon, label, go) -> EditorialRow(title = label, icon = icon, onClick = go) }
                Spacer(Modifier.height(12.dp))
                Text(tr("Ngưỡng cảnh báo mở ngân hàng (giây, 30–600)", "Combo rule min seconds (30–600)"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = comboText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        comboText = digits
                        parseValidComboMinSeconds(digits)?.let { valid -> FamilyStore.comboMinSeconds = valid }
                    },
                    singleLine = true,
                    textStyle = FpType.Body.copy(fontFeatureSettings = "tnum"),
                    placeholder = { Text("300", style = FpType.Body, color = Fp.Ink3) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    isError = comboInvalid,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Fp.Brand,
                        unfocusedBorderColor = Fp.LineStrong,
                        errorBorderColor = Fp.Danger,
                        focusedTextColor = Fp.Ink,
                        unfocusedTextColor = Fp.Ink,
                        cursorColor = Fp.Brand,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                FpButton(
                    text = tr("Gửi sự kiện thử", "Send test event"),
                    onClick = {
                        EventBus.report(event(type = EventType.TEST, severity = Severity.INFO, title = "Sự kiện thử từ FamilyProtect"))
                        state.say(testSentMsg)
                    },
                    tone = Tone.Outline,
                    icon = FpIcons.Send,
                )
                Spacer(Modifier.height(10.dp))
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
            Spacer(Modifier.height(24.dp))
        }
    }
}
