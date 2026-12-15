package com.example.familyprotect.ui.screens

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.SupportRequest
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.TrustedContactDialUseCase
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.launch

internal enum class MemberLinkStatus {
    LINKED,
    PENDING,
    REVOKED,
    TRUSTED_PHONE_ONLY,
}

internal data class UnifiedFamilyMember(
    val contactIndex: Int?,
    val name: String,
    val phone: String,
    val relation: String,
    val isPriority: Boolean,
    val linkStatus: MemberLinkStatus,
    val contactId: String? = null,
    val contactVersion: Long = 1L,
)

/**
 * Unifies saved trusted phone contacts with the linked/pending/revoked supporter so one
 * person is never duplicated across separate "contacts" and "Telegram" lists.
 */
internal fun resolveUnifiedMembers(
    contacts: List<FamilyContact>,
    paired: Boolean,
    pairCode: String?,
    childName: String,
    linkedContactPhone: String,
    connectionRevoked: Boolean,
): List<UnifiedFamilyMember> {
    val cleanLinkedPhone = Phones.normalize(linkedContactPhone)
    val cleanChildName = childName.trim()

    val matchedIdx = when {
        cleanLinkedPhone.isNotEmpty() -> contacts.indexOfFirst { Phones.normalize(it.phone) == cleanLinkedPhone }
        cleanChildName.isNotEmpty() -> contacts.indexOfFirst { it.name.trim().equals(cleanChildName, ignoreCase = true) }
        paired && contacts.isNotEmpty() -> 0
        !paired && !pairCode.isNullOrBlank() && contacts.isNotEmpty() -> 0
        else -> -1
    }

    val linkStateForMatched = when {
        paired -> MemberLinkStatus.LINKED
        !pairCode.isNullOrBlank() -> MemberLinkStatus.PENDING
        connectionRevoked -> MemberLinkStatus.REVOKED
        else -> MemberLinkStatus.TRUSTED_PHONE_ONLY
    }

    val list = contacts.mapIndexed { idx, c ->
        UnifiedFamilyMember(
            contactIndex = idx,
            name = c.name,
            phone = c.phone,
            relation = c.relation,
            isPriority = idx == 0,
            linkStatus = if (idx == matchedIdx && linkStateForMatched != MemberLinkStatus.REVOKED) {
                linkStateForMatched
            } else {
                MemberLinkStatus.TRUSTED_PHONE_ONLY
            },
            contactId = c.id,
            contactVersion = c.version,
        )
    }.toMutableList()

    // If supporter is linked/pending under a separate name not present in phone contacts, represent once.
    if (matchedIdx < 0 && (paired || !pairCode.isNullOrBlank())) {
        val status = if (paired) MemberLinkStatus.LINKED else MemberLinkStatus.PENDING
        list += UnifiedFamilyMember(
            contactIndex = null,
            name = cleanChildName.ifBlank { "Người hỗ trợ" },
            phone = "",
            relation = "",
            isPriority = list.isEmpty(),
            linkStatus = status,
        )
    }

    return list
}

private fun isInternetAvailable(ctx: Context): Boolean = runCatching {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(true)

private sealed interface FamilyStage {
    data object Hub : FamilyStage
    data class MemberDetail(val memberIdx: Int) : FamilyStage
    data class AddEditMember(val editingIdx: Int?) : FamilyStage
    data object SupportConnection : FamilyStage
    data object VerificationSettings : FamilyStage
    data object SharingPermissions : FamilyStage
}

/* ======================= FAMILY HUB & 6 SUB-SCREENS ======================= */

@Composable
fun FamilyScreen(state: AppState) {
    val ctx = LocalContext.current
    val contacts by FamilyStore.contacts.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val pairCode by FamilyStore.pairCodeFlow.collectAsState()
    val childName by FamilyStore.childNameFlow.collectAsState()
    val linkedContactPhone by FamilyStore.linkedContactPhoneFlow.collectAsState()
    val connectionRevoked by FamilyStore.connectionRevokedFlow.collectAsState()
    val secretQuestion by FamilyStore.secretQuestionFlow.collectAsState()
    val shareAlertsEnabled by FamilyStore.shareAlertsEnabledFlow.collectAsState()
    val shareHelpEnabled by FamilyStore.shareHelpRequestsEnabledFlow.collectAsState()
    val requests by SupportRequestStore.requests.collectAsState()
    val scope = rememberCoroutineScope()
    val revokedOkMsg = tr("Đã hủy liên kết trên máy và máy chủ", "Disconnected locally and on server")
    val revokedPendingMsg = tr("Đã ngừng gửi trên máy; chờ mạng để thu hồi trên máy chủ", "Stopped locally; server revoke will complete when online")

    var stage by remember { mutableStateOf<FamilyStage>(FamilyStage.Hub) }

    val demoContacts = remember {
        listOf(
            FamilyContact("Minh", "0912 345 678", "Con trai"),
            FamilyContact("Lan", "0987 654 321", "Con gái"),
        )
    }
    val effectiveContacts = if (state.demoMode && contacts.isEmpty()) demoContacts else contacts
    val effectivePaired = if (state.demoMode && !paired) true else paired
    val effectiveChildName = if (state.demoMode && childName.isBlank()) "Minh" else childName
    val effectivePairCode = if (state.demoMode) null else pairCode
    val effectiveRevoked = if (state.demoMode) false else connectionRevoked
    val effectiveQuestion = if (state.demoMode && secretQuestion.isBlank()) "configured" else secretQuestion

    val members = remember(
        effectiveContacts,
        effectivePaired,
        effectivePairCode,
        effectiveChildName,
        linkedContactPhone,
        effectiveRevoked,
    ) {
        resolveUnifiedMembers(
            contacts = effectiveContacts,
            paired = effectivePaired,
            pairCode = effectivePairCode,
            childName = effectiveChildName,
            linkedContactPhone = linkedContactPhone,
            connectionRevoked = effectiveRevoked,
        )
    }

    val online = if (state.demoMode) true else remember(stage) { isInternetAvailable(ctx) }
    val failedRequest = requests.firstOrNull {
        it.status == RequestStatus.FAILED || it.status == RequestStatus.RETRYABLE_FAILED || it.status == RequestStatus.DELIVERY_UNKNOWN
    }

    LaunchedEffect(stage) {
        state.familySubFlowActive = stage != FamilyStage.Hub
    }
    DisposableEffect(Unit) {
        onDispose { state.familySubFlowActive = false }
    }

    BackHandler(enabled = stage != FamilyStage.Hub) {
        stage = FamilyStage.Hub
    }

    val dialErrMsg = tr("Không mở được trình quay số", "Could not open dialer")
    val isVi = LocalLang.current == Lang.VI
    var staleDialPrompt by remember { mutableStateOf<Pair<FamilyContact, FamilyContact?>?>(null) }

    fun dialMember(member: UnifiedFamilyMember) {
        if (state.demoMode) {
            val cid = member.contactId
            if (!cid.isNullOrBlank()) state.openVerifyContactById(cid)
            else if (member.contactIndex != null) state.openVerifyContact(member.contactIndex)
            else state.go(Screen.Verify)
            return
        }
        val cid = member.contactId
        if (cid.isNullOrBlank()) {
            state.go(Screen.Verify)
            return
        }
        val snapshot = FamilyContact(
            name = member.name,
            phone = member.phone,
            relation = member.relation,
            id = cid,
            version = member.contactVersion,
        )
        when (val check = TrustedContactDialUseCase.prepareDial(snapshot)) {
            is TrustedContactDialUseCase.DialCheckResult.Ready -> {
                if (!TrustedContactDialUseCase.executeDial(ctx, check, isVi)) {
                    state.say(dialErrMsg)
                }
            }
            is TrustedContactDialUseCase.DialCheckResult.Changed -> staleDialPrompt = check.shown to check.latest
            is TrustedContactDialUseCase.DialCheckResult.Missing -> staleDialPrompt = check.shown to null
            is TrustedContactDialUseCase.DialCheckResult.InvalidPhone -> state.say(dialErrMsg)
        }
    }

    staleDialPrompt?.let { (shown, latest) ->
        AlertDialog(
            onDismissRequest = { staleDialPrompt = null },
            containerColor = Fp.Paper,
            title = {
                Text(
                    if (latest == null) tr("Liên hệ vừa bị xóa", "Contact was removed")
                    else tr("Số liên hệ vừa thay đổi", "Contact details changed"),
                    style = FpType.Title,
                    color = Fp.Ink,
                )
            },
            text = {
                Text(
                    if (latest == null) {
                        tr("${shown.name} vừa bị xóa khỏi danh sách tin cậy nên không thể gọi theo số cũ.", "${shown.name} was removed from trusted contacts.")
                    } else {
                        tr(
                            "Số hiển thị trước đó (${formatPhoneDigits(shown.phone)}) đã đổi thành ${latest.name} — ${formatPhoneDigits(latest.phone)}. Bạn muốn gọi số mới?",
                            "Previous number (${formatPhoneDigits(shown.phone)}) updated to ${latest.name} — ${formatPhoneDigits(latest.phone)}. Call updated number?",
                        )
                    },
                    style = FpType.Body,
                    color = Fp.Ink2,
                )
            },
            confirmButton = {
                if (latest != null) {
                    TextButton(onClick = {
                        staleDialPrompt = null
                        val nextReady = TrustedContactDialUseCase.validateForDial(latest)
                        if (nextReady is TrustedContactDialUseCase.DialCheckResult.Ready) {
                            if (!TrustedContactDialUseCase.executeDial(ctx, nextReady, isVi)) {
                                state.say(dialErrMsg)
                            }
                        } else {
                            state.say(dialErrMsg)
                        }
                    }) {
                        Text(tr("Gọi số mới", "Call updated"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = { staleDialPrompt = null }) {
                        Text(tr("Đóng", "Close"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                if (latest != null) {
                    TextButton(onClick = { staleDialPrompt = null }) {
                        Text(tr("Hủy", "Cancel"), color = Fp.Ink2)
                    }
                }
            },
        )
    }

    Box(Modifier.fillMaxSize().background(Fp.Bg)) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                val forward = targetState != FamilyStage.Hub
                if (forward) {
                    (slideInHorizontally(tween(260, easing = WarmEase)) { it / 5 } + fadeIn(tween(220))) togetherWith
                        fadeOut(tween(140))
                } else {
                    fadeIn(tween(200)) togetherWith
                        (slideOutHorizontally(tween(220, easing = WarmEase)) { it / 5 } + fadeOut(tween(140)))
                }
            },
            label = "familyStage",
        ) { cur ->
            when (cur) {
                FamilyStage.Hub -> FamilyHubView(
                    members = members,
                    paired = effectivePaired,
                    pairCode = effectivePairCode,
                    connectionRevoked = effectiveRevoked,
                    verificationConfigured = effectiveQuestion.isNotBlank(),
                    shareAlertsEnabled = shareAlertsEnabled,
                    online = online,
                    failedRequest = failedRequest,
                    demoMode = state.demoMode,
                    onAddMember = { stage = FamilyStage.AddEditMember(null) },
                    onOpenMember = { idx -> stage = FamilyStage.MemberDetail(idx) },
                    onCallMember = { m -> dialMember(m) },
                    onStartVerify = {
                        state.openAdaptiveVerify(
                            scenarioOverride = com.example.familyprotect.core.verification.VerificationScenario.FAMILY_IMPERSONATION,
                        )
                    },
                    onOpenVerifySettings = { stage = FamilyStage.VerificationSettings },
                    onOpenSupportConnection = { stage = FamilyStage.SupportConnection },
                    onOpenSharingPermissions = { stage = FamilyStage.SharingPermissions },
                    onOpenSupporterHub = { state.go(Screen.SupporterHub) },
                    onOpenPrivacy = { state.go(Screen.Privacy) },
                    onOpenFailedRequest = { reqId -> state.openSupportDetail(reqId) },
                )

                is FamilyStage.MemberDetail -> {
                    val member = members.getOrNull(cur.memberIdx)
                    if (member == null) {
                        LaunchedEffect(Unit) { stage = FamilyStage.Hub }
                    } else {
                        val helpTitle = tr("Cần ${member.name} xem giúp một yêu cầu", "Ask ${member.name} to review a request")
                        val helpReason = tr("Gửi từ mục Gia đình", "Sent from Family Hub")
                        MemberDetailView(
                            member = member,
                            totalPhoneContacts = effectiveContacts.size,
                            verificationConfigured = effectiveQuestion.isNotBlank(),
                            demoMode = state.demoMode,
                            onCall = {
                                if (member.phone.isNotBlank()) dialMember(member)
                                else state.go(Screen.Verify)
                            },
                            onAskHelp = { state.openSupportPreview(helpTitle, listOf(helpReason)) },
                            onConnectSupport = { stage = FamilyStage.SupportConnection },
                            onMakePriority = {
                                val idx = member.contactIndex
                                if (!state.demoMode && idx != null && idx > 0) {
                                    FamilyStore.setContacts(moveContactUp(contacts, idx))
                                    stage = FamilyStage.MemberDetail(0)
                                }
                            },
                            onOpenVerifySettings = { stage = FamilyStage.VerificationSettings },
                            onOpenSharing = { stage = FamilyStage.SharingPermissions },
                            onEdit = {
                                if (member.contactIndex != null) stage = FamilyStage.AddEditMember(member.contactIndex)
                            },
                            onUnlink = {
                                if (!state.demoMode) {
                                    scope.launch {
                                        val ok = FamilyStore.revokeWithServer()
                                        state.say(if (ok) revokedOkMsg else revokedPendingMsg)
                                    }
                                }
                            },
                            onDelete = {
                                val idx = member.contactIndex
                                if (!state.demoMode && idx != null) {
                                    FamilyStore.setContacts(removeContactAt(contacts, idx))
                                    stage = FamilyStage.Hub
                                }
                            },
                            onBack = { stage = FamilyStage.Hub },
                        )
                    }
                }

                is FamilyStage.AddEditMember -> AddEditMemberView(
                    initial = cur.editingIdx?.let { contacts.getOrNull(it) },
                    existing = contacts,
                    editingIdx = cur.editingIdx,
                    demoMode = state.demoMode,
                    demoMsg = tr("Đang ở chế độ xem thử — mở chế độ thật để lưu danh bạ mới.", "Demo mode is active — exit demo mode to save changes."),
                    onNotify = state::say,
                    onSave = { saved ->
                        FamilyStore.setContacts(upsertContact(contacts, saved, cur.editingIdx))
                        stage = FamilyStage.Hub
                    },
                    onBack = { stage = FamilyStage.Hub },
                )

                FamilyStage.SupportConnection -> SupportConnectionView(
                    members = members,
                    paired = effectivePaired,
                    pairCode = effectivePairCode,
                    childName = effectiveChildName,
                    connectionRevoked = effectiveRevoked,
                    online = online,
                    demoMode = state.demoMode,
                    onLinkToMember = { m ->
                        if (!state.demoMode && m.phone.isNotBlank()) {
                            FamilyStore.linkedContactPhone = m.phone
                            if (FamilyStore.childName.isBlank()) FamilyStore.childName = m.name
                        }
                    },
                    onPair = { state.go(Screen.Pair) },
                    onPreviewHelper = { state.go(Screen.HelperPreview) },
                    onUnpair = {
                        if (!state.demoMode) {
                            scope.launch {
                                val ok = FamilyStore.revokeWithServer()
                                state.say(if (ok) revokedOkMsg else revokedPendingMsg)
                            }
                        }
                    },
                    onBack = { stage = FamilyStage.Hub },
                )

                FamilyStage.VerificationSettings -> VerificationSettingsView(
                    currentQuestion = secretQuestion,
                    demoMode = state.demoMode,
                    onNotify = state::say,
                    onSave = { q ->
                        if (!state.demoMode) FamilyStore.secretQuestion = q
                        stage = FamilyStage.Hub
                    },
                    onBack = { stage = FamilyStage.Hub },
                )

                FamilyStage.SharingPermissions -> SharingPermissionsView(
                    paired = effectivePaired,
                    shareAlerts = shareAlertsEnabled,
                    shareHelp = shareHelpEnabled,
                    demoMode = state.demoMode,
                    onToggleAlerts = {
                        if (!state.demoMode) {
                            FamilyStore.shareAlertsEnabled = it
                            if (FamilyStore.paired) {
                                scope.launch { Backend.syncConsent() }
                            }
                        }
                    },
                    onToggleHelp = {
                        if (!state.demoMode) {
                            FamilyStore.shareHelpRequestsEnabled = it
                            if (FamilyStore.paired) {
                                scope.launch { Backend.syncConsent() }
                            }
                        }
                    },
                    onOpenPrivacy = { state.go(Screen.Privacy) },
                    onOpenConnection = { stage = FamilyStage.SupportConnection },
                    onBack = { stage = FamilyStage.Hub },
                )
            }
        }
    }
}

/* ======================= SCREEN 1: FAMILY HUB ======================= */

@Composable
private fun FamilyHubView(
    members: List<UnifiedFamilyMember>,
    paired: Boolean,
    pairCode: String?,
    connectionRevoked: Boolean,
    verificationConfigured: Boolean,
    shareAlertsEnabled: Boolean,
    online: Boolean,
    failedRequest: SupportRequest?,
    demoMode: Boolean,
    onAddMember: () -> Unit,
    onOpenMember: (Int) -> Unit,
    onCallMember: (UnifiedFamilyMember) -> Unit,
    onStartVerify: () -> Unit,
    onOpenVerifySettings: () -> Unit,
    onOpenSupportConnection: () -> Unit,
    onOpenSharingPermissions: () -> Unit,
    onOpenSupporterHub: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenFailedRequest: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        TabHeader(
            title = tr("Gia đình", "Family"),
            trailingLabel = tr("Thêm", "Add"),
            trailingIcon = FpIcons.Plus,
            onTrailingClick = onAddMember,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(6.dp))
            Text(
                tr(
                    "Lưu số để gọi lại nhanh hoặc kết nối để hỗ trợ nhau khi cần.",
                    "Save trusted numbers for quick callbacks or connect to help each other.",
                ),
                style = FpType.Small,
                color = Fp.Ink2,
            )
            Spacer(Modifier.height(12.dp))

            // Honest situational banners (only displayed when real state requires attention)
            val statusNotice: Triple<String, String, () -> Unit>? = when {
                !online -> Triple(
                    tr("Đang mất kết nối Internet", "Offline right now"),
                    tr("Vẫn gọi điện bằng số đã lưu bình thường; tính năng gửi nhờ xem tạm thời không gửi được.", "Saved phone calls work offline; online support requests cannot be sent."),
                    onOpenSupportConnection,
                )
                failedRequest != null && !demoMode -> Triple(
                    tr("Không gửi được yêu cầu tới ${failedRequest.recipientName}", "Could not send request to ${failedRequest.recipientName}"),
                    tr("Chạm để xem chi tiết hoặc gọi trực tiếp cho người thân.", "Tap to view details or call directly."),
                    { onOpenFailedRequest(failedRequest.id) },
                )
                !paired && !pairCode.isNullOrBlank() -> Triple(
                    tr("Đang chờ người thân xác nhận liên kết", "Waiting for supporter to accept pairing"),
                    tr("Số tin cậy vẫn gọi được ngay. Chạm để kiểm tra mã liên kết.", "Saved calls work now. Tap to view pairing status."),
                    onOpenSupportConnection,
                )
                !paired && connectionRevoked -> Triple(
                    tr("Liên kết hỗ trợ trước đó đã bị hủy", "Previous support link was removed"),
                    tr("Chỉ còn gọi số điện thoại đã lưu cho tới khi bạn liên kết lại.", "Only phone calls remain active until you connect again."),
                    onOpenSupportConnection,
                )
                else -> null
            }
            if (statusNotice != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Fp.WarnTint)
                        .warmPress(onClick = statusNotice.third)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(19.dp))
                    Column(Modifier.weight(1f)) {
                        Text(statusNotice.first, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Warn)
                        Text(statusNotice.second, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 2.dp))
                    }
                    Icon(FpIcons.Chevron, null, tint = Fp.Warn, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.height(14.dp))
            }

            // 1. Unified Family Members
            if (members.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Fp.Paper)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(Fp.SageSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(FpIcons.Users, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Chưa có người thân nào", "No family contacts yet"), style = FpType.Title, color = Fp.Ink)
                    Text(
                        tr("Lưu số của người thân để gọi xác minh bất cứ lúc nào — không cần họ phải cài ứng dụng.", "Save a relative's phone number to call and verify anytime — no app needed on their phone."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    FpButton(
                        text = tr("Thêm người thân", "Add family member"),
                        onClick = onAddMember,
                        icon = FpIcons.Plus,
                        big = true,
                    )
                }
            } else {
                Text(
                    tr("Người thân của bạn", "Your family"),
                    style = FpType.Section,
                    color = Fp.Ink,
                    modifier = Modifier.padding(start = 2.dp, bottom = 10.dp),
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Fp.Paper),
                ) {
                    members.forEachIndexed { idx, member ->
                        val roleLabel = when {
                            member.linkStatus == MemberLinkStatus.LINKED && member.isPriority ->
                                tr("Đã kết nối hỗ trợ · Ưu tiên", "Connected · Primary")
                            member.linkStatus == MemberLinkStatus.LINKED ->
                                tr("Đã kết nối hỗ trợ", "Connected supporter")
                            member.isPriority ->
                                tr("Số tin cậy ưu tiên", "Primary trusted phone")
                            else ->
                                tr("Số tin cậy dự phòng", "Trusted phone")
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = { onOpenMember(idx) })
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FamilyPortrait(name = member.name, relation = member.relation, size = 48.dp)
                            Column(Modifier.weight(1f)) {
                                val title = if (member.relation.isNotBlank()) "${member.name} · ${member.relation}" else member.name
                                Text(
                                    title,
                                    style = FpType.Body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = Fp.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    Modifier.padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val dotColor = when (member.linkStatus) {
                                        MemberLinkStatus.LINKED -> Fp.Brand
                                        MemberLinkStatus.PENDING -> Fp.Warn
                                        MemberLinkStatus.REVOKED -> Fp.Danger
                                        MemberLinkStatus.TRUSTED_PHONE_ONLY -> Fp.Ink3
                                    }
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                    Text(
                                        roleLabel,
                                        style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                                        color = if (member.linkStatus == MemberLinkStatus.LINKED) Fp.Brand else Fp.Ink2,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (member.phone.isNotBlank()) {
                                Row(
                                    Modifier
                                        .defaultMinSize(minHeight = 40.dp)
                                        .clip(CircleShape)
                                        .background(Fp.SageSoft)
                                        .warmPress(onClick = { onCallMember(member) })
                                        .padding(horizontal = 13.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(14.dp))
                                    Text(tr("Gọi", "Call"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                                }
                            } else {
                                Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (idx < members.lastIndex) Divider(start = 74.dp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 2. Family Verification focal block (NEVER displays secret question text directly here)
            WarmReveal(delayMillis = 45) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Fp.Brand),
                ) {
                    FpHeroEmbraceMotif(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 20.dp, y = (-18).dp)
                            .size(120.dp),
                    )
                    Column(Modifier.padding(20.dp)) {
                        Text(
                            tr("Xác minh người thân", "Family verification"),
                            style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                            color = Fp.BrandTint,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("Nghi ngờ có người giả danh?", "Suspect someone is impersonating family?"),
                            style = FpType.Headline.copy(fontSize = 20.sp, lineHeight = 26.sp),
                            color = Fp.White,
                        )
                        Text(
                            if (verificationConfigured) {
                                tr("Đã thiết lập thông tin xác minh · Sẵn sàng kiểm tra chéo", "Verification clue set up · Ready to cross-check")
                            } else {
                                tr("Chưa thiết lập thông tin xác minh · Vẫn gọi xác nhận qua số đã lưu", "Verification clue not set up · Saved phone call always works")
                            },
                            style = FpType.Small,
                            color = Fp.White.copy(alpha = 0.80f),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Fp.Paper)
                                .warmPress(onClick = onStartVerify)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(FpIcons.UserCheck, null, tint = Fp.Brand, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                tr("Kiểm tra ngay", "Check now"),
                                style = FpType.Button,
                                color = Fp.Brand,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .warmPress(onClick = onOpenVerifySettings)
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                tr("Quản lý thông tin xác minh", "Manage verification clue"),
                                style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                                color = Fp.BrandTint,
                            )
                            Icon(FpIcons.Chevron, null, tint = Fp.BrandTint, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 3. Family Support & Privacy grouped list (no standalone Telegram section)
            Text(
                tr("Hỗ trợ & Quyền riêng tư", "Support & Privacy"),
                style = FpType.Section,
                color = Fp.Ink,
                modifier = Modifier.padding(start = 2.dp, bottom = 10.dp),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                val priorityMember = members.firstOrNull { it.isPriority }
                val prioritySub = if (priorityMember != null) {
                    val statusTag = if (priorityMember.linkStatus == MemberLinkStatus.LINKED) {
                        tr("Đã liên kết hỗ trợ", "Support linked")
                    } else {
                        tr("Số tin cậy", "Trusted phone")
                    }
                    "${priorityMember.name} · $statusTag"
                } else {
                    tr("Chưa có người ưu tiên", "Not set")
                }
                EditorialRow(
                    title = tr("Người hỗ trợ ưu tiên", "Priority supporter"),
                    sub = prioritySub,
                    icon = FpIcons.User,
                    onClick = {
                        if (priorityMember != null) onOpenMember(0) else onAddMember()
                    },
                )

                val connSub = when {
                    paired -> tr("Đã liên kết nhận thẻ hỗ trợ", "Connected for support cards")
                    !pairCode.isNullOrBlank() -> tr("Đang chờ xác nhận liên kết", "Waiting for confirmation")
                    connectionRevoked -> tr("Liên kết trước đã bị hủy", "Previous link disconnected")
                    else -> tr("Chưa liên kết kênh hỗ trợ", "Not linked yet")
                }
                EditorialRow(
                    title = tr("Quản lý kết nối hỗ trợ", "Support connections"),
                    sub = connSub,
                    icon = FpIcons.Send,
                    iconTint = if (paired) Fp.Brand else Fp.Warn,
                    onClick = onOpenSupportConnection,
                )

                EditorialRow(
                    title = tr("Quyền nhận cảnh báo", "Alert sharing permissions"),
                    sub = when {
                        !paired -> tr("Cần liên kết để chia sẻ thẻ cảnh báo", "Link a supporter to share alerts")
                        shareAlertsEnabled -> tr("Đang bật cho cảnh báo khẩn cấp", "Enabled for urgent alerts")
                        else -> tr("Chỉ gửi khi bạn tự bấm Nhờ hỗ trợ", "Manual help requests only")
                    },
                    icon = FpIcons.Bell,
                    onClick = onOpenSharingPermissions,
                )

                EditorialRow(
                    title = tr("Dữ liệu được chia sẻ", "What data is shared"),
                    sub = tr("Không gửi nguyên văn tin nhắn, OTP hay vị trí", "Never shares raw SMS, OTP, or location"),
                    icon = FpIcons.Lock,
                    onClick = onOpenPrivacy,
                )

                EditorialRow(
                    title = tr("Chế độ người hỗ trợ", "Supporter mode"),
                    sub = tr("Nhận và phản hồi yêu cầu giúp đỡ từ người thân trong ứng dụng", "Receive and answer family help requests inside the app"),
                    icon = FpIcons.Users,
                    divider = false,
                    onClick = onOpenSupporterHub,
                )
            }

            Spacer(Modifier.height(BottomNavSpace + 18.dp))
        }
    }
}

private fun memberSummaryStatus(member: UnifiedFamilyMember, vi: Boolean): String = when (member.linkStatus) {
    MemberLinkStatus.LINKED -> when {
        member.isPriority && vi -> "Hỗ trợ ưu tiên · Đã liên kết"
        member.isPriority -> "Priority · Support linked"
        vi -> "Đã liên kết nhận hỗ trợ"
        else -> "Support linked"
    }
    MemberLinkStatus.PENDING -> if (vi) "Đang chờ liên kết hỗ trợ" else "Pending support link"
    MemberLinkStatus.REVOKED -> if (vi) "Số tin cậy · Liên kết đã hủy" else "Trusted phone · Link removed"
    MemberLinkStatus.TRUSTED_PHONE_ONLY -> when {
        member.isPriority && vi -> "Ưu tiên · Gọi qua số đã lưu"
        member.isPriority -> "Priority · Saved phone"
        vi -> "Số tin cậy · Không cần cài app"
        else -> "Trusted phone · No app needed"
    }
}

/* ======================= SCREEN 2: MEMBER DETAIL ======================= */

@Composable
private fun MemberDetailView(
    member: UnifiedFamilyMember,
    totalPhoneContacts: Int,
    verificationConfigured: Boolean,
    demoMode: Boolean,
    onCall: () -> Unit,
    onAskHelp: () -> Unit,
    onConnectSupport: () -> Unit,
    onMakePriority: () -> Unit,
    onOpenVerifySettings: () -> Unit,
    onOpenSharing: () -> Unit,
    onEdit: () -> Unit,
    onUnlink: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmUnlink by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = member.name, onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            // Profile Hero
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Fp.Paper)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FamilyPortrait(name = member.name, relation = member.relation, size = 76.dp)
                Spacer(Modifier.height(12.dp))
                Text(member.name, style = FpType.Display.copy(fontSize = 23.sp), color = Fp.Ink)
                val subtitleParts = buildList {
                    if (member.relation.isNotBlank()) add(member.relation)
                    if (member.isPriority) add(tr("Người liên hệ ưu tiên", "Priority contact"))
                }.joinToString(" · ")
                if (subtitleParts.isNotBlank()) {
                    Text(subtitleParts, style = FpType.Label, color = Fp.Ink2, modifier = Modifier.padding(top = 2.dp))
                }
                if (member.phone.isNotBlank()) {
                    Text(
                        formatPhoneDigits(member.phone),
                        style = FpType.Figure.copy(fontSize = 22.sp),
                        color = Fp.Brand,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                if (member.phone.isNotBlank()) {
                    FpButton(
                        text = tr("Gọi điện", "Call saved number"),
                        onClick = onCall,
                        icon = FpIcons.Phone,
                        big = true,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                if (member.linkStatus == MemberLinkStatus.LINKED) {
                    FpButton(
                        text = tr("Nhờ hỗ trợ xem giúp", "Ask for help"),
                        onClick = onAskHelp,
                        tone = Tone.Outline,
                        icon = FpIcons.Send,
                    )
                } else {
                    FpButton(
                        text = tr("Liên kết nhận hỗ trợ", "Connect support channel"),
                        onClick = onConnectSupport,
                        tone = Tone.Outline,
                        icon = FpIcons.Send,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("Quản lý & Quyền hạn", "Settings & Role"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 10.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Trạng thái liên kết", "Connection status"),
                    sub = when (member.linkStatus) {
                        MemberLinkStatus.LINKED -> tr("Đã liên kết qua Telegram · Nhận tóm tắt khi bạn gửi", "Connected via Telegram · Receives summaries")
                        MemberLinkStatus.PENDING -> tr("Đang chờ xác nhận từ máy người thân", "Waiting for relative's confirmation")
                        MemberLinkStatus.REVOKED -> tr("Liên kết cũ đã hủy · Chỉ gọi điện thông thường", "Previous link removed · Calls only")
                        MemberLinkStatus.TRUSTED_PHONE_ONLY -> tr("Số tin cậy · Không cần người thân cài app", "Trusted phone · No app required")
                    },
                    icon = FpIcons.Send,
                    iconTint = if (member.linkStatus == MemberLinkStatus.LINKED) Fp.Brand else Fp.Ink2,
                    onClick = onConnectSupport,
                )

                if (!demoMode && member.contactIndex != null && member.contactIndex > 0 && totalPhoneContacts > 1) {
                    EditorialRow(
                        title = tr("Đặt làm người liên hệ ưu tiên", "Set as priority contact"),
                        sub = tr("Hiển thị đầu tiên ở Trang chủ khi cần gọi nhanh", "Shown first on Home quick call"),
                        icon = FpIcons.ArrowUp,
                        onClick = onMakePriority,
                    )
                }

                EditorialRow(
                    title = tr("Thông tin xác minh", "Verification clue"),
                    sub = if (verificationConfigured) tr("Đã thiết lập câu hỏi/từ gợi ý", "Configured") else tr("Chưa thiết lập", "Not set"),
                    icon = FpIcons.Key,
                    onClick = onOpenVerifySettings,
                )

                if (member.linkStatus == MemberLinkStatus.LINKED) {
                    EditorialRow(
                        title = tr("Quyền chia sẻ cảnh báo", "Sharing permissions"),
                        icon = FpIcons.Bell,
                        onClick = onOpenSharing,
                    )
                }

                if (!demoMode && member.contactIndex != null) {
                    EditorialRow(
                        title = tr("Chỉnh sửa tên & số điện thoại", "Edit name & number"),
                        icon = FpIcons.Edit,
                        divider = true,
                        onClick = onEdit,
                    )
                }

                if (!demoMode && member.linkStatus == MemberLinkStatus.LINKED) {
                    EditorialRow(
                        title = tr("Hủy liên kết hỗ trợ", "Disconnect support link"),
                        icon = FpIcons.Close,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = member.contactIndex != null,
                        onClick = { confirmUnlink = true },
                    )
                }

                if (!demoMode && member.contactIndex != null) {
                    EditorialRow(
                        title = tr("Xóa khỏi Gia đình", "Remove member"),
                        icon = FpIcons.Trash,
                        iconTint = Fp.Danger,
                        titleColor = Fp.Danger,
                        divider = false,
                        onClick = { confirmDelete = true },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmUnlink) {
        AlertDialog(
            onDismissRequest = { confirmUnlink = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Hủy liên kết hỗ trợ?", "Disconnect support link?"), style = FpType.Headline) },
            text = { Text(tr("Số điện thoại tin cậy vẫn được giữ nguyên để gọi, nhưng các thẻ nhờ xem qua Telegram sẽ ngừng gửi.", "Saved phone number stays active for calls, while Telegram help cards will stop."), style = FpType.Body) },
            confirmButton = {
                TextButton(onClick = { confirmUnlink = false; onUnlink() }) {
                    Text(tr("Hủy liên kết", "Disconnect"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnlink = false }) { Text(tr("Giữ nguyên", "Keep"), style = FpType.Button, color = Fp.Ink2) }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Xóa ${member.name}?", "Remove ${member.name}?"), style = FpType.Headline) },
            text = { Text(tr("Người này sẽ bị xóa khỏi danh sách tin cậy trên máy.", "This person will be removed from your trusted list."), style = FpType.Body) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(tr("Xóa", "Remove"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(tr("Hủy", "Cancel"), style = FpType.Button, color = Fp.Ink2) }
            },
        )
    }
}

/* ======================= SCREEN 3: ADD / EDIT MEMBER ======================= */

@Composable
private fun AddEditMemberView(
    initial: FamilyContact?,
    existing: List<FamilyContact>,
    editingIdx: Int?,
    demoMode: Boolean,
    demoMsg: String,
    onNotify: (String) -> Unit,
    onSave: (FamilyContact) -> Unit,
    onBack: () -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var phone by remember(initial) { mutableStateOf(initial?.phone.orEmpty()) }
    var relation by remember(initial) { mutableStateOf(initial?.relation.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var confirmStep by remember { mutableStateOf(false) }

    val quickRelations = listOf(
        tr("Con trai", "Son"),
        tr("Con gái", "Daughter"),
        tr("Vợ / Chồng", "Spouse"),
        tr("Anh / Chị", "Sibling"),
        tr("Cháu", "Grandchild"),
    )

    val errEmpty = tr("Hãy nhập tên người thân.", "Please enter their name.")
    val errShort = tr("Số điện thoại cần ít nhất 9 chữ số.", "Phone needs at least 9 digits.")
    val errDup = tr("Số này đã có trong danh sách Gia đình.", "This number is already saved.")

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding().navigationBarsPadding()) {
        WarmBackHeader(
            title = if (editingIdx != null) tr("Sửa thông tin", "Edit member") else tr("Thêm người thân", "Add family member"),
            onBack = onBack,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                tr("Số điện thoại dùng để gọi lại xác minh bất cứ lúc nào. Người thân không bắt buộc cài đặt ứng dụng.", "Saved phone numbers allow instant verification calls — no app needed on their side."),
                style = FpType.Small,
                color = Fp.Ink2,
            )
            Spacer(Modifier.height(14.dp))

            Text(tr("Tên gọi", "Name"), style = FpType.Section, color = Fp.Ink)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; errorMsg = null },
                singleLine = true,
                textStyle = FpType.Body,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                placeholder = { Text(tr("Ví dụ: Minh", "e.g., Minh"), color = Fp.Ink3) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            Text(tr("Số điện thoại", "Phone number"), style = FpType.Section, color = Fp.Ink)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it; errorMsg = null },
                singleLine = true,
                textStyle = FpType.Headline.copy(fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                placeholder = { Text("0912 345 678", color = Fp.Ink3) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            Text(tr("Quan hệ gia đình", "Relationship"), style = FpType.Section, color = Fp.Ink)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quickRelations.forEach { rel ->
                    val on = relation == rel
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (on) Fp.Brand else Fp.Paper)
                            .warmPress(onClick = { relation = rel })
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(rel, style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = if (on) Fp.White else Fp.Ink)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = relation,
                onValueChange = { relation = it },
                singleLine = true,
                textStyle = FpType.Body,
                placeholder = { Text(tr("Hoặc tự nhập (ví dụ: Cháu ruột)", "Or enter custom relationship"), color = Fp.Ink3) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (errorMsg != null) {
                Text(errorMsg!!, style = FpType.Small, color = Fp.Danger, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(Modifier.height(20.dp))
            if (confirmStep) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.SageSoft)
                        .padding(16.dp),
                ) {
                    Text(
                        tr("Xác nhận thông tin người thân trước khi lưu", "Confirm trusted contact details"),
                        style = FpType.Title.copy(fontWeight = FontWeight.SemiBold),
                        color = Fp.BrandDark,
                    )
                    Text(
                        "${name.trim()} · ${formatPhoneDigits(Phones.normalize(phone))}",
                        style = FpType.Headline.copy(fontFeatureSettings = "tnum"),
                        color = Fp.Ink,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                FpButton(
                    text = tr("Xác nhận lưu số tin cậy", "Confirm & save"),
                    onClick = {
                        onSave(
                            FamilyContact(
                                name = name.trim(),
                                phone = phone.trim(),
                                relation = relation.trim(),
                                id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                            ),
                        )
                    },
                    big = true,
                )
                Spacer(Modifier.height(8.dp))
                FpButton(
                    text = tr("Kiểm tra / sửa lại", "Edit details"),
                    onClick = { confirmStep = false },
                    tone = Tone.Outline,
                )
            } else {
                FpButton(
                    text = tr("Lưu thông tin", "Save member"),
                    onClick = {
                        if (demoMode) {
                            onNotify(demoMsg)
                            onBack()
                            return@FpButton
                        }
                        when (validateContact(name, phone, existing, editingIdx)) {
                            ContactValidationError.EMPTY_NAME -> errorMsg = errEmpty
                            ContactValidationError.PHONE_TOO_SHORT -> errorMsg = errShort
                            ContactValidationError.DUPLICATE_PHONE -> errorMsg = errDup
                            null -> if (editingIdx == null) {
                                confirmStep = true
                            } else {
                                onSave(
                                    FamilyContact(
                                        name = name.trim(),
                                        phone = phone.trim(),
                                        relation = relation.trim(),
                                        id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                                    ),
                                )
                            }
                        }
                    },
                    big = true,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SCREEN 4: SUPPORT CONNECTION ======================= */

@Composable
private fun SupportConnectionView(
    members: List<UnifiedFamilyMember>,
    paired: Boolean,
    pairCode: String?,
    childName: String,
    connectionRevoked: Boolean,
    online: Boolean,
    demoMode: Boolean,
    onLinkToMember: (UnifiedFamilyMember) -> Unit,
    onPair: () -> Unit,
    onPreviewHelper: () -> Unit,
    onUnpair: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Kết nối hỗ trợ", "Support connection"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            val statusBg = when {
                !online -> Fp.WarnTint
                paired -> Fp.SageSoft
                !pairCode.isNullOrBlank() -> Fp.WarnTint
                connectionRevoked -> Fp.DangerTint
                else -> Fp.Paper
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(statusBg)
                    .padding(18.dp),
            ) {
                Text(
                    when {
                        !online -> tr("Đang mất Internet", "No Internet connection")
                        paired -> tr("Đã liên kết nhận hỗ trợ", "Support connection active")
                        !pairCode.isNullOrBlank() -> tr("Đang chờ người thân xác nhận", "Waiting for supporter confirmation")
                        connectionRevoked -> tr("Liên kết hỗ trợ đã bị hủy", "Support link removed")
                        else -> tr("Chưa liên kết kênh hỗ trợ", "Not linked yet")
                    },
                    style = FpType.Headline,
                    color = Fp.Ink,
                )
                Text(
                    when {
                        !online -> tr("Cần có Internet để tạo mã ghép nối hoặc gửi thẻ nhờ xem qua Telegram.", "Internet is needed to pair or send help cards.")
                        paired -> tr("Kênh nhận tin: Telegram (${childName.ifBlank { "Người hỗ trợ" }}). Các số đã lưu vẫn gọi điện độc lập.", "Channel: Telegram (${childName.ifBlank { "Supporter" }}). Saved phone calls remain independent.")
                        !pairCode.isNullOrBlank() -> tr("Mã kết nối hiện tại: $pairCode. Gửi mã này cho con/cháu mở bot Telegram để hoàn tất.", "Current code: $pairCode. Share with family to complete linking.")
                        connectionRevoked -> tr("Không còn thẻ hỗ trợ hay cảnh báo nào được gửi cho người trước đó.", "No more cards or alerts are sent to the previous recipient.")
                        else -> tr("Bạn vẫn gọi điện xác minh bình thường mà không cần liên kết. Liên kết khi muốn gửi thẻ nhờ xem.", "Calls work without linking. Connect when you want to send help review cards.")
                    },
                    style = FpType.Body.copy(fontSize = 15.sp),
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Spacer(Modifier.height(16.dp))
                if (!demoMode) {
                    FpButton(
                        text = if (paired || !pairCode.isNullOrBlank()) tr("Mở màn hình ghép nối", "Manage pairing code") else tr("Tạo mã kết nối mới", "Create invite code"),
                        onClick = onPair,
                        icon = FpIcons.Send,
                    )
                    if (paired) {
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Hủy liên kết hỗ trợ", "Disconnect support link"),
                            onClick = onUnpair,
                            tone = Tone.DangerOutline,
                        )
                    }
                } else {
                    FpButton(
                        text = tr("Xem thẻ thông báo bên máy người thân", "Preview supporter screen"),
                        onClick = onPreviewHelper,
                        icon = FpIcons.Eye,
                    )
                }
            }

            val linkableContacts = members.filter { it.phone.isNotBlank() }
            if (paired && linkableContacts.isNotEmpty() && !demoMode) {
                Spacer(Modifier.height(22.dp))
                Text(tr("Gắn kết nối vào đúng thành viên", "Attach connection to family member"), style = FpType.Section, color = Fp.Ink)
                Text(
                    tr("Chọn để gộp kênh hỗ trợ và số điện thoại thành một người duy nhất.", "Combine support link and phone number under one person."),
                    style = FpType.Small,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.Paper)
                        .padding(horizontal = 16.dp),
                ) {
                    linkableContacts.forEachIndexed { i, m ->
                        EditorialRow(
                            title = m.name,
                            sub = if (m.linkStatus == MemberLinkStatus.LINKED) tr("Đang gắn kết nối hỗ trợ", "Currently linked here") else formatPhoneDigits(m.phone),
                            icon = if (m.linkStatus == MemberLinkStatus.LINKED) FpIcons.Check else FpIcons.User,
                            iconTint = if (m.linkStatus == MemberLinkStatus.LINKED) Fp.Brand else Fp.Ink2,
                            divider = i < linkableContacts.lastIndex,
                            onClick = { onLinkToMember(m) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SCREEN 6: VERIFICATION SETTINGS ======================= */

@Composable
private fun VerificationSettingsView(
    currentQuestion: String,
    demoMode: Boolean,
    onNotify: (String) -> Unit,
    onSave: (String) -> Unit,
    onBack: () -> Unit,
) {
    var draft by remember(currentQuestion) {
        mutableStateOf(
            if (demoMode && currentQuestion.isBlank()) "Tên chú chó nhà mình nuôi hồi nhỏ là gì?"
            else currentQuestion,
        )
    }
    val templates = listOf(
        tr("Tên chú chó nhà mình nuôi hồi nhỏ là gì?", "What was our childhood dog's name?"),
        tr("Món ăn Tết nào cả nhà mình năm nào cũng tự gói?", "What is our family's signature Tet dish?"),
        tr("Tên trường cấp 1 của con là gì?", "What was your elementary school's name?"),
    )
    val demoToast = tr("Đang ở chế độ xem thử", "Demo mode active")

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding().navigationBarsPadding()) {
        WarmBackHeader(title = tr("Thông tin xác minh", "Verification clue"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                tr("Câu hỏi hoặc từ gợi ý riêng", "Private verification prompt"),
                style = FpType.Title,
                color = Fp.Ink,
            )
            Text(
                tr("Chỉ lưu câu hỏi gợi ý trên máy này. Đáp án do bạn và người thân tự nhớ — không nhập đáp án vào điện thoại.", "Store only the prompt on this phone, never the answer. Even if someone answers right, never rush a money transfer."),
                style = FpType.Small,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                minLines = 2,
                maxLines = 4,
                textStyle = FpType.Body,
                placeholder = { Text(tr("Ví dụ: Tên cún nhà mình hồi nhỏ?", "e.g., Childhood pet name?"), color = Fp.Ink3) },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Text(tr("Gợi ý mẫu", "Sample prompts"), style = FpType.Section, color = Fp.Ink)
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper),
            ) {
                templates.forEachIndexed { i, tpl ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .warmPress(onClick = { draft = tpl })
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tpl, style = FpType.Body, color = Fp.Ink, modifier = Modifier.weight(1f))
                        Icon(FpIcons.Plus, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                    }
                    if (i < templates.lastIndex) Divider(start = 16.dp)
                }
            }
            Spacer(Modifier.height(18.dp))
            FpButton(
                text = tr("Lưu câu hỏi gợi ý", "Save prompt"),
                onClick = {
                    if (demoMode) onNotify(demoToast)
                    onSave(draft)
                },
                big = true,
            )
            if (draft.isNotBlank() && !demoMode) {
                Spacer(Modifier.height(10.dp))
                FpButton(
                    text = tr("Xóa thông tin xác minh", "Clear prompt"),
                    onClick = { onSave("") },
                    tone = Tone.Outline,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SCREEN 7: SHARING PERMISSIONS ======================= */

@Composable
private fun SharingPermissionsView(
    paired: Boolean,
    shareAlerts: Boolean,
    shareHelp: Boolean,
    demoMode: Boolean,
    onToggleAlerts: (Boolean) -> Unit,
    onToggleHelp: (Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenConnection: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Quyền chia sẻ gia đình", "Sharing permissions"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            if (!paired && !demoMode) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.WarnTint)
                        .padding(16.dp),
                ) {
                    Text(tr("Chưa liên kết người hỗ trợ", "No supporter linked yet"), style = FpType.Title, color = Fp.Warn)
                    Text(
                        tr("Hiện tại không có thông tin nào rời khỏi thiết bị này.", "Nothing is being shared off this device."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                    FpButton(
                        text = tr("Thiết lập kết nối", "Set up connection"),
                        onClick = onOpenConnection,
                        tone = Tone.Outline,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            Text(tr("Thông tin được phép gửi", "Allowed sharing"), style = FpType.Section, color = Fp.Ink)
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Cảnh báo rủi ro khẩn cấp", "Urgent risk alerts"), style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                        Text(tr("Báo tóm tắt khi có dấu hiệu mở ngân hàng lúc nghe số lạ hoặc cài APK rủi ro", "Summary only during risky call+banking or sideloaded APK"), style = FpType.Small, color = Fp.Ink2)
                    }
                    Switch(
                        checked = shareAlerts,
                        onCheckedChange = onToggleAlerts,
                        colors = SwitchDefaults.colors(checkedThumbColor = Fp.White, checkedTrackColor = Fp.Brand),
                    )
                }
                Divider(start = 16.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Thẻ nhờ người thân xem giúp", "Help review cards"), style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                        Text(tr("Chỉ gửi khi bạn tự bấm nút Gửi nhờ xem và đã duyệt trước nội dung", "Sent only after you preview and confirm"), style = FpType.Small, color = Fp.Ink2)
                    }
                    Switch(
                        checked = shareHelp,
                        onCheckedChange = onToggleHelp,
                        colors = SwitchDefaults.colors(checkedThumbColor = Fp.White, checkedTrackColor = Fp.Brand),
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            Text(tr("Không bao giờ chia sẻ", "Never shared"), style = FpType.Section, color = Fp.Ink)
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(title = tr("Nội dung tin nhắn SMS hoặc Zalo gốc", "Raw SMS or chat messages"), icon = FpIcons.EyeOff)
                EditorialRow(title = tr("Mã OTP, mật khẩu hay số tài khoản", "OTP codes, passwords, or bank numbers"), icon = FpIcons.Lock)
                EditorialRow(title = tr("Vị trí GPS hay ghi âm cuộc gọi", "GPS location or call recordings"), icon = FpIcons.PhoneOff, divider = false)
            }

            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Xem trang Quyền riêng tư đầy đủ", "Open full Privacy details"),
                    icon = FpIcons.Info,
                    divider = false,
                    onClick = onOpenPrivacy,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
