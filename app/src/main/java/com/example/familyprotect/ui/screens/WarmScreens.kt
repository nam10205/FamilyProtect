package com.example.familyprotect.ui.screens

import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.ActivityKind
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.SupportRequestRepository
import com.example.familyprotect.core.SupportRequestStateMachine
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.SupporterLinkDto
import com.example.familyprotect.core.TrustedContactDialUseCase
import com.example.familyprotect.core.ai.VerificationAiClient
import com.example.familyprotect.core.event
import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.EvidenceStatus
import com.example.familyprotect.core.verification.PlannedActionType
import com.example.familyprotect.core.verification.PlannerContext
import com.example.familyprotect.core.verification.TrustedDirectory
import com.example.familyprotect.core.verification.TrustedDirectoryEntry
import com.example.familyprotect.core.verification.VerificationCase
import com.example.familyprotect.core.verification.VerificationCaseState
import com.example.familyprotect.core.verification.VerificationCaseStore
import com.example.familyprotect.core.verification.VerificationDimension
import com.example.familyprotect.core.verification.VerificationPlanner
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.core.verification.VerificationSource
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatDateTime(ts: Long): String {
    val fmt = SimpleDateFormat("HH:mm, dd/MM", Locale.getDefault())
    return fmt.format(Date(ts))
}

internal fun requestStatusLabel(status: RequestStatus, vi: Boolean): String = when (status) {
    RequestStatus.DRAFT -> if (vi) "Bản nháp" else "Draft"
    RequestStatus.QUEUED -> if (vi) "Chờ gửi — đang xếp hàng" else "Queued — waiting to send"
    RequestStatus.ACCEPTED -> if (vi) "Máy chủ đã tiếp nhận" else "Accepted by server"
    RequestStatus.SENDING -> if (vi) "Đang gửi tới Telegram…" else "Sending to Telegram…"
    RequestStatus.SENT -> if (vi) "Đã gửi — chưa xác nhận xem" else "Sent — awaiting view confirmation"
    RequestStatus.ACKNOWLEDGED -> if (vi) "Đã xác nhận xem" else "Confirmed viewed"
    RequestStatus.RETRYABLE_FAILED -> if (vi) "Lỗi gửi tạm thời — có thể thử lại" else "Temporary send failure — retryable"
    RequestStatus.DELIVERY_UNKNOWN -> if (vi) "Chưa rõ kết quả giao tin (timeout)" else "Delivery unknown (timed out)"
    RequestStatus.FAILED -> if (vi) "Không gửi được" else "Failed to send"
    RequestStatus.CANCEL_PENDING -> if (vi) "Đang chờ đồng bộ hủy" else "Cancellation pending sync"
    RequestStatus.EXPIRED -> if (vi) "Hết hạn phản hồi" else "Expired"
    RequestStatus.CANCELLED -> if (vi) "Đã hủy yêu cầu" else "Cancelled"
}

internal fun requestStatusTone(status: RequestStatus): TileTone = when (status) {
    RequestStatus.ACKNOWLEDGED -> TileTone.Ok
    RequestStatus.DRAFT,
    RequestStatus.QUEUED,
    RequestStatus.ACCEPTED,
    RequestStatus.SENDING,
    RequestStatus.SENT,
    RequestStatus.DELIVERY_UNKNOWN,
    RequestStatus.CANCEL_PENDING -> TileTone.Warn
    RequestStatus.FAILED, RequestStatus.RETRYABLE_FAILED -> TileTone.Danger
    RequestStatus.EXPIRED, RequestStatus.CANCELLED -> TileTone.Gray
}

internal fun verificationDimensionLabel(dim: String, vi: Boolean): String = when (dim.trim().uppercase()) {
    "IDENTITY" -> if (vi) "Danh tính người yêu cầu" else "Caller/sender identity"
    "INTENT" -> if (vi) "Mục đích & lý do yêu cầu" else "Request intent & reason"
    "RECIPIENT" -> if (vi) "Tài khoản / người nhận tiền" else "Recipient / beneficiary"
    "OFFICIAL_CHANNEL" -> if (vi) "Kênh chính thức độc lập" else "Official organization channel"
    "CROSS_VERIFICATION" -> if (vi) "Hỏi chéo thêm người thân" else "Family cross-verification"
    else -> dim
}

internal fun supporterResponseLabel(code: String?, vi: Boolean): String? = when (code?.trim()?.uppercase()) {
    CollaborativeVerification.RESP_HOLD_CALLING_NOW ->
        if (vi) "Báo dừng lại — con sẽ gọi lại ngay" else "Hold — calling you back now"
    CollaborativeVerification.RESP_CONFIRMED_FAKE ->
        if (vi) "Xác nhận GIẢ MẠO (không có yêu cầu này)" else "Confirmed FAKE (no such request)"
    CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT ->
        if (vi) "Chưa kiểm chứng được — giữ tạm dừng" else "Could not verify — keep waiting"
    CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL ->
        if (vi) "Khuyên gọi tổng đài chính thức / ra quầy" else "Advise calling official hotline / branch"
    else -> null
}

internal fun supporterResponseGuidance(code: String?, vi: Boolean): String? = when (code?.trim()?.uppercase()) {
    CollaborativeVerification.RESP_HOLD_CALLING_NOW ->
        if (vi) "Hãy giữ nguyên trạng thái tạm dừng và chờ cuộc gọi xác nhận trực tiếp từ người thân."
        else "Keep actions paused and wait for your supporter's direct callback."
    CollaborativeVerification.RESP_CONFIRMED_FAKE ->
        if (vi) "Người thân đã kiểm chứng đây là giả mạo. Tuyệt đối KHÔNG chuyển tiền, KHÔNG đọc OTP."
        else "Your supporter confirmed this is fake. Stop all transfers and never share OTPs."
    CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT ->
        if (vi) "Người hỗ trợ chưa liên hệ xác minh được. Bạn có thể hỏi chéo thêm một người thân khác bên dưới."
        else "Could not verify yet. Keep waiting or escalate to a backup supporter below."
    CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL ->
        if (vi) "Hãy mở ứng dụng ngân hàng chính thức hoặc gọi tổng đài niêm yết trong Danh mục chính thức."
        else "Open the official app directly or dial the verified hotline in Official Directory."
    else -> null
}

internal fun supporterResponseTone(code: String?): TileTone = when (code?.trim()?.uppercase()) {
    CollaborativeVerification.RESP_CONFIRMED_FAKE -> TileTone.Danger
    CollaborativeVerification.RESP_HOLD_CALLING_NOW -> TileTone.Brand
    CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL -> TileTone.Ok
    CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT -> TileTone.Warn
    else -> TileTone.Gray
}

internal fun buildConciseHandoffSummary(
    ownerName: String,
    situation: String,
    reasons: List<String>,
    vi: Boolean,
): String {
    val cleanOwner = ownerName.trim().ifBlank { if (vi) "Bố mẹ" else "Family member" }
    val cleanSit = situation.trim().trimEnd('.', '!', '?')
    val topReason = reasons.firstOrNull { r ->
        val trimmed = r.trim()
        trimmed.isNotBlank() && !cleanSit.contains(trimmed, ignoreCase = true)
    }?.trim()?.trimEnd('.')
    return if (vi) {
        buildString {
            append("$cleanOwner: $cleanSit.")
            if (topReason != null) {
                append(" $topReason.")
            }
        }
    } else {
        buildString {
            append("$cleanOwner: $cleanSit.")
            if (topReason != null) {
                append(" $topReason.")
            }
        }
    }
}

/* ======================= S05: ADAPTIVE FAMILY VERIFICATION FLOW ======================= */

private fun scenarioLabel(scenario: VerificationScenario, vi: Boolean): String = when (scenario) {
    VerificationScenario.FAMILY_IMPERSONATION -> if (vi) "Giả danh người thân" else "Family impersonation"
    VerificationScenario.MONEY_OR_VIETQR -> if (vi) "Chuyển tiền / VietQR" else "Transfer / VietQR"
    VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL -> if (vi) "Ngân hàng / Sinh trắc" else "Bank / Biometrics"
    VerificationScenario.AUTHORITY_PRESSURE -> if (vi) "Tự xưng Công an / Thuế" else "Authority pressure"
    VerificationScenario.EXTERNAL_APP_INSTALL -> if (vi) "Yêu cầu cài app / APK" else "App / APK install"
    VerificationScenario.GENERAL_SUSPICIOUS -> if (vi) "Yêu cầu đáng ngờ" else "Suspicious request"
}

private fun caseStateLabel(state: VerificationCaseState, vi: Boolean): String = when (state) {
    VerificationCaseState.OPEN -> if (vi) "Mới mở — chưa đủ bằng chứng xác minh" else "Open — verification incomplete"
    VerificationCaseState.DIRECT_CHECK -> if (vi) "Đang kiểm chứng trực tiếp" else "Direct verification in progress"
    VerificationCaseState.CROSS_VERIFY -> if (vi) "Cần kiểm tra chéo với người thân khác" else "Cross-verification recommended"
    VerificationCaseState.RESOLVED_LIKELY_SCAM -> if (vi) "Phát hiện mâu thuẫn — nghi ngờ lừa đảo cao" else "Contradiction found — likely scam"
    VerificationCaseState.RESOLVED_USER_CONFIRMED_STOP -> if (vi) "Đã chọn tạm dừng — không làm theo yêu cầu" else "Paused — stopped following request"
    VerificationCaseState.RESOLVED_USER_PROCEEDING_AFTER_CHECK -> if (vi) "Đã đối chiếu đủ các bước bắt buộc" else "Required checks confirmed"
    VerificationCaseState.UNRESOLVED_HOLD_ACTION -> if (vi) "Chưa đủ bằng chứng — giữ trạng thái tạm dừng" else "Unresolved — keep action paused"
    VerificationCaseState.INCIDENT_ESCALATED -> if (vi) "Đã chuyển sang xử lý sự cố" else "Escalated to incident response"
}

private fun evidenceStatusLabel(status: EvidenceStatus, vi: Boolean): String = when (status) {
    EvidenceStatus.UNVERIFIED -> if (vi) "Chưa kiểm tra" else "Unverified"
    EvidenceStatus.USER_REPORTED_CONTACTED -> if (vi) "Đã mở gọi — chờ xác nhận" else "Dialed — awaiting outcome"
    EvidenceStatus.INDEPENDENTLY_CONFIRMED -> if (vi) "Đã kiểm chứng" else "Confirmed"
    EvidenceStatus.CONTRADICTED -> if (vi) "Mâu thuẫn" else "Contradicted"
    EvidenceStatus.UNREACHABLE -> if (vi) "Không liên hệ được" else "Unreachable"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerifyScreen(state: AppState) {
    val ctx = LocalContext.current
    val contacts by FamilyStore.contacts.collectAsState()
    val secretQuestion by FamilyStore.secretQuestionFlow.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val storedCases by VerificationCaseStore.casesFlow.collectAsState()
    val aiAssistEnabled by AccountStore.aiAssistEnabledFlow.collectAsState()
    val isVi = LocalLang.current == Lang.VI

    var ttsReady by remember { mutableStateOf(false) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(ctx) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = engine?.setLanguage(Locale("vi", "VN"))
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            } else {
                ttsReady = false
            }
        }
        ttsEngine = engine
        onDispose {
            engine.stop()
            engine.shutdown()
            ttsEngine = null
        }
    }

    val effectiveContacts = remember(contacts, state.demoMode) {
        if (state.demoMode && contacts.isEmpty()) {
            listOf(
                FamilyContact("Minh", "0912 345 678", "Con trai"),
                FamilyContact("Lan", "0987 654 321", "Con gái"),
            )
        } else {
            contacts
        }
    }

    var selectedId by remember { mutableStateOf<String?>(null) }
    val requestedContactId = state.args["contactId"]
    val requestedIndex = state.args["contactIndex"]?.toIntOrNull()
    val requestedCaseId = state.args["caseId"]

    var activeCase by remember(requestedCaseId) {
        mutableStateOf(
            requestedCaseId?.let { VerificationCaseStore.findById(it) }
                ?: AdaptiveVerificationEngine.createCase(
                    scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
                    claimedPersonName = effectiveContacts.firstOrNull()?.name ?: "",
                    source = VerificationSource.MANUAL,
                    matchedContactId = requestedContactId ?: effectiveContacts.firstOrNull()?.id,
                ),
        )
    }

    LaunchedEffect(storedCases, activeCase.caseId) {
        if (!state.demoMode) {
            val latest = storedCases.firstOrNull { it.caseId == activeCase.caseId }
            if (latest != null && latest.updatedAt > activeCase.updatedAt) {
                activeCase = latest
            }
        }
    }

    LaunchedEffect(requestedContactId, requestedIndex, activeCase.matchedContactId, effectiveContacts) {
        val byArgId = requestedContactId?.let { id -> effectiveContacts.firstOrNull { it.id == id } }
        val byCaseId = activeCase.matchedContactId?.let { id -> effectiveContacts.firstOrNull { it.id == id } }
        when {
            byArgId != null -> selectedId = byArgId.id
            selectedId != null && effectiveContacts.any { it.id == selectedId } -> Unit
            byCaseId != null -> selectedId = byCaseId.id
            requestedIndex != null && requestedIndex in effectiveContacts.indices -> {
                selectedId = effectiveContacts[requestedIndex].id
            }
            else -> selectedId = effectiveContacts.firstOrNull()?.id
        }
    }

    val current = effectiveContacts.firstOrNull { it.id == selectedId } ?: effectiveContacts.firstOrNull()
    val alternative = effectiveContacts.firstOrNull { it.id != current?.id }

    fun persistCase(next: VerificationCase) {
        activeCase = next
        if (!state.demoMode) {
            VerificationCaseStore.upsert(next)
        }
    }

    var whyExpanded by remember { mutableStateOf(false) }
    var dialOutcomeExpanded by remember(selectedId) { mutableStateOf(false) }
    var staleChangePrompt by remember { mutableStateOf<Pair<FamilyContact, FamilyContact?>?>(null) }
    var aiLoading by remember(activeCase.caseId) { mutableStateOf(false) }
    val rawInputArg = state.args["rawInput"]

    LaunchedEffect(activeCase.caseId, state.demoMode, aiAssistEnabled) {
        if (activeCase.aiBrief != null) return@LaunchedEffect
        if (state.demoMode) {
            activeCase = AdaptiveVerificationEngine.applyAiBrief(
                current = activeCase,
                brief = VerificationAiClient.demoBriefForCase(activeCase, isVi),
                contacts = effectiveContacts,
            )
            return@LaunchedEffect
        }
        val seedInput = rawInputArg?.takeIf { it.isNotBlank() } ?: activeCase.summary
        if (!aiAssistEnabled || seedInput.isBlank()) return@LaunchedEffect
        aiLoading = true
        val brief = VerificationAiClient.analyzeText(
            rawInput = seedInput,
            contacts = effectiveContacts,
            language = if (isVi) "vi" else "en",
            aiEnabled = true,
        )
        aiLoading = false
        if (brief != null) {
            val enriched = AdaptiveVerificationEngine.applyAiBrief(
                current = activeCase,
                brief = brief,
                contacts = effectiveContacts,
            )
            persistCase(enriched)
            if (selectedId == null && !enriched.matchedContactId.isNullOrBlank()) {
                selectedId = enriched.matchedContactId
            }
        }
    }

    val shownQuestion = if (state.demoMode && secretQuestion.isBlank()) {
        tr("Tên chú chó nhà mình nuôi hồi nhỏ là gì?", "What was our childhood dog's name?")
    } else {
        secretQuestion
    }
    val dialErrMsg = tr("Không mở được trình quay số", "Could not open dialer")
    val stopRecordedMsg = tr(
        "Đã ghi nhận tạm dừng — giữ an toàn, chưa thực hiện yêu cầu.",
        "Recorded pause — do not proceed until independently verified.",
    )
    val verifiedDoneMsg = tr(
        "Đã hoàn tất các bước kiểm chứng độc lập.",
        "Independent verification steps completed.",
    )

    val directoryEntries: List<TrustedDirectoryEntry> = remember(activeCase) {
        val fromIds = activeCase.recommendedDirectoryIds.mapNotNull { TrustedDirectory.findById(it) }
        if (fromIds.isNotEmpty() || activeCase.scenario == VerificationScenario.FAMILY_IMPERSONATION) {
            fromIds
        } else {
            TrustedDirectory.matchRelevantEntries("", activeCase.scenario)
        }.take(2)
    }

    val plannerCtx = remember(current, alternative, paired, state.demoMode, shownQuestion, directoryEntries) {
        PlannerContext(
            hasSavedContact = current != null,
            hasAlternativeContact = alternative != null,
            hasActiveSupporter = paired || state.demoMode,
            hasSecretClue = shownQuestion.isNotBlank(),
            hasOfficialDirectoryMatch = directoryEntries.isNotEmpty(),
        )
    }
    val plan = remember(activeCase, plannerCtx) {
        VerificationPlanner.planNext(activeCase, plannerCtx)
    }
    val unverifiedRequired = remember(activeCase) {
        AdaptiveVerificationEngine.unverifiedRequiredDimensions(activeCase)
    }

    fun dialWithSnapshotCheck(shown: FamilyContact) {
        if (state.demoMode) {
            state.call(CallSource.Home)
            dialOutcomeExpanded = true
            persistCase(AdaptiveVerificationEngine.recordDialInitiated(activeCase))
            return
        }
        when (val check = TrustedContactDialUseCase.prepareDial(shown)) {
            is TrustedContactDialUseCase.DialCheckResult.Ready -> {
                if (TrustedContactDialUseCase.executeDial(ctx, check, isVi)) {
                    dialOutcomeExpanded = true
                    persistCase(AdaptiveVerificationEngine.recordDialInitiated(activeCase))
                } else {
                    state.say(dialErrMsg)
                }
            }
            is TrustedContactDialUseCase.DialCheckResult.Changed -> staleChangePrompt = check.shown to check.latest
            is TrustedContactDialUseCase.DialCheckResult.Missing -> staleChangePrompt = check.shown to null
            is TrustedContactDialUseCase.DialCheckResult.InvalidPhone -> state.say(dialErrMsg)
        }
    }

    staleChangePrompt?.let { (shown, latest) ->
        AlertDialog(
            onDismissRequest = { staleChangePrompt = null },
            containerColor = Fp.Paper,
            title = {
                Text(
                    if (latest == null) {
                        tr("Liên hệ vừa bị xóa", "Contact was removed")
                    } else {
                        tr("Số liên hệ vừa thay đổi", "Contact details changed")
                    },
                    style = FpType.Title,
                    color = Fp.Ink,
                )
            },
            text = {
                Text(
                    if (latest == null) {
                        tr(
                            "${shown.name} vừa bị xóa khỏi danh sách tin cậy nên không thể gọi theo thông tin cũ.",
                            "${shown.name} was removed from trusted contacts.",
                        )
                    } else {
                        tr(
                            "Số hiển thị ban đầu (${formatPhoneDigits(shown.phone)}) đã được cập nhật thành ${latest.name} — ${formatPhoneDigits(latest.phone)}. Bạn có muốn gọi số mới này?",
                            "Displayed info (${formatPhoneDigits(shown.phone)}) changed to ${latest.name} — ${formatPhoneDigits(latest.phone)}. Call the updated number?",
                        )
                    },
                    style = FpType.Body,
                    color = Fp.Ink2,
                )
            },
            confirmButton = {
                if (latest != null) {
                    TextButton(onClick = {
                        staleChangePrompt = null
                        val nextReady = TrustedContactDialUseCase.validateForDial(latest)
                        if (nextReady is TrustedContactDialUseCase.DialCheckResult.Ready) {
                            if (TrustedContactDialUseCase.executeDial(ctx, nextReady, isVi)) {
                                dialOutcomeExpanded = true
                                persistCase(AdaptiveVerificationEngine.recordDialInitiated(activeCase))
                            } else {
                                state.say(dialErrMsg)
                            }
                        } else {
                            state.say(dialErrMsg)
                        }
                    }) {
                        Text(tr("Gọi số mới", "Call updated"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = { staleChangePrompt = null }) {
                        Text(tr("Đóng", "Close"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                if (latest != null) {
                    TextButton(onClick = { staleChangePrompt = null }) {
                        Text(tr("Hủy", "Cancel"), color = Fp.Ink2)
                    }
                }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(
            title = tr("Kiểm tra yêu cầu", "Check request"),
            onBack = { state.back() },
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            // Live Supporter Feedback Attribution Banner (only shown when supporter actually replied)
            val supporterCode = activeCase.lastSupporterResponseCode
            val supporterLabel = supporterResponseLabel(supporterCode, isVi)
            if (supporterCode != null && supporterLabel != null) {
                val supporterName = activeCase.lastSupporterName?.takeIf { it.isNotBlank() } ?: tr("Người thân", "Supporter")
                val isFake = supporterCode == CollaborativeVerification.RESP_CONFIRMED_FAKE
                val bannerBg = if (isFake) Fp.DangerTint else Fp.SageSoft
                val bannerAccent = if (isFake) Fp.Danger else Fp.BrandDark
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(bannerBg)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        tr("$supporterName vừa phản hồi", "$supporterName replied"),
                        style = FpType.Small.copy(fontWeight = FontWeight.SemiBold),
                        color = bannerAccent,
                    )
                    Text(supporterLabel, style = FpType.Title, color = Fp.Ink)
                    activeCase.lastSupporterNote?.takeIf { it.isNotBlank() }?.let { note ->
                        Text("“$note”", style = FpType.Body, color = Fp.Ink2)
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            // 1 Decision Per Screen — Calm Minimal Flow
            AnimatedContent(
                targetState = Pair(plan.primaryAction, plan.targetDimension),
                transitionSpec = {
                    (slideInHorizontally(tween(260, easing = WarmEase)) { it / 6 } + fadeIn(tween(220))) togetherWith
                        fadeOut(tween(140))
                },
                label = "verifyStep",
            ) { (action, targetDim) ->
                Column(Modifier.fillMaxWidth()) {
                    when (action) {
                        PlannedActionType.CALL_SAVED_CONTACT -> {
                            val aiSummary = activeCase.aiBrief?.plainSummaryForSenior?.takeIf { it.isNotBlank() }
                            val isMoneyContext = activeCase.scenario == VerificationScenario.MONEY_OR_VIETQR ||
                                activeCase.asksThirdPartyRecipient ||
                                !activeCase.requestedAmountHint.isNullOrBlank()
                            val stepHeadline = when {
                                isMoneyContext -> tr("Chưa nên chuyển tiền", "Hold before sending money")
                                current != null -> tr("Gọi lại cho ${current.name} trước", "Call ${current.name} first")
                                else -> tr("Kiểm tra với người thân", "Check with family")
                            }
                            val stepDesc = aiSummary ?: if (current != null) {
                                tr(
                                    "Có người yêu cầu liên hệ hoặc chuyển tiền. Hãy gọi lại theo số ${current.name} bạn đã lưu trong danh bạ.",
                                    "Someone asked for action or money. Call ${current.name} back using the number saved on your phone.",
                                )
                            } else {
                                tr(
                                    "Hãy thêm số người thân tin cậy hoặc nhờ người hỗ trợ kiểm tra cùng trước khi làm theo.",
                                    "Add a trusted relative's number or ask a supporter before following the request.",
                                )
                            }

                            Text(stepHeadline, style = FpType.Hero, color = Fp.Ink)
                            Text(
                                stepDesc,
                                style = FpType.Body,
                                color = Fp.Ink2,
                                modifier = Modifier.padding(top = 8.dp),
                            )

                            if (effectiveContacts.size > 1) {
                                Spacer(Modifier.height(14.dp))
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    effectiveContacts.forEach { c ->
                                        val picked = c.id == current?.id
                                        val last4 = c.phone.filter(Char::isDigit).takeLast(4)
                                        val disambig = if (effectiveContacts.count { it.name == c.name } > 1 && last4.isNotEmpty()) {
                                            "${c.name} (${c.relation.ifBlank { "••$last4" }})"
                                        } else {
                                            c.name
                                        }
                                        Box(
                                            Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(CircleShape)
                                                .background(if (picked) Fp.Brand else Fp.Paper)
                                                .warmPress(onClick = { selectedId = c.id }, role = Role.RadioButton)
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                disambig,
                                                style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (picked) Fp.White else Fp.Ink,
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(20.dp))
                            if (current != null) {
                                val identityStatus = activeCase.checks.firstOrNull { it.dimension == VerificationDimension.IDENTITY }?.status
                                val postDialPrompt = dialOutcomeExpanded || identityStatus == EvidenceStatus.USER_REPORTED_CONTACTED

                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Fp.Paper)
                                        .padding(horizontal = 20.dp, vertical = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        FamilyPortrait(name = current.name, relation = current.relation, size = 56.dp)
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                tr("Người thân tin cậy", "Trusted relative"),
                                                style = FpType.Small,
                                                color = Fp.Ink2,
                                            )
                                            Text(
                                                if (current.relation.isNotBlank()) "${current.name} · ${current.relation}" else current.name,
                                                style = FpType.Headline,
                                                color = Fp.Ink,
                                            )
                                            Text(
                                                formatPhoneDigits(current.phone),
                                                style = FpType.Figure.copy(fontSize = 22.sp),
                                                color = Fp.Brand,
                                                modifier = Modifier.padding(top = 4.dp),
                                            )
                                        }
                                    }

                                    if (!postDialPrompt) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            FpButton(
                                                text = tr("Gọi lại cho ${current.name}", "Call ${current.name} back"),
                                                onClick = { dialWithSnapshotCheck(current) },
                                                icon = FpIcons.Phone,
                                                big = true,
                                            )
                                            FpButton(
                                                text = tr("Nhờ người thân khác", "Ask another relative"),
                                                onClick = {
                                                    persistCase(
                                                        AdaptiveVerificationEngine.updateDimension(
                                                            current = activeCase,
                                                            dimension = VerificationDimension.IDENTITY,
                                                            status = EvidenceStatus.UNREACHABLE,
                                                        ),
                                                    )
                                                },
                                                tone = Tone.Outline,
                                                icon = FpIcons.Users,
                                            )
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                tr("Sau cuộc gọi với ${current.name}:", "After calling ${current.name}:"),
                                                style = FpType.Title,
                                                color = Fp.Ink,
                                            )
                                            FpButton(
                                                text = tr("Đã nghe đúng giọng ${current.name}", "Spoke directly with ${current.name}"),
                                                onClick = {
                                                    persistCase(
                                                        AdaptiveVerificationEngine.updateDimension(
                                                            current = activeCase,
                                                            dimension = VerificationDimension.IDENTITY,
                                                            status = EvidenceStatus.INDEPENDENTLY_CONFIRMED,
                                                        ),
                                                    )
                                                    if (!state.demoMode) {
                                                        SupportRequestStore.recordActivity(
                                                            kind = ActivityKind.FAMILY_VERIFY,
                                                            title = if (isVi) "Đã gọi xác nhận với ${current.name}" else "Called ${current.name} to confirm",
                                                            statusLabel = if (isVi) "Đã xác nhận đúng người thân" else "Identity verified",
                                                        )
                                                    }
                                                },
                                                icon = FpIcons.Check,
                                                big = true,
                                            )
                                            FpButton(
                                                text = tr("Không nghe máy / Nhờ người khác", "No answer / Ask someone else"),
                                                onClick = {
                                                    persistCase(
                                                        AdaptiveVerificationEngine.updateDimension(
                                                            current = activeCase,
                                                            dimension = VerificationDimension.IDENTITY,
                                                            status = EvidenceStatus.UNREACHABLE,
                                                        ),
                                                    )
                                                },
                                                tone = Tone.Outline,
                                            )
                                            FpButton(
                                                text = tr("Phát hiện giả danh / Không phải ${current.name}", "Not ${current.name} / Suspected scam"),
                                                onClick = {
                                                    persistCase(
                                                        AdaptiveVerificationEngine.updateDimension(
                                                            current = activeCase,
                                                            dimension = VerificationDimension.IDENTITY,
                                                            status = EvidenceStatus.CONTRADICTED,
                                                        ),
                                                    )
                                                },
                                                tone = Tone.DangerOutline,
                                                icon = FpIcons.Alert,
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Fp.Paper)
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(tr("Chưa lưu số người thân tin cậy", "No trusted contact saved yet"), style = FpType.Title, color = Fp.Ink)
                                    FpButton(
                                        text = tr("Thêm người thân để gọi lại", "Add trusted contact"),
                                        onClick = { state.go(Screen.Family) },
                                        icon = FpIcons.Plus,
                                        big = true,
                                    )
                                    FpButton(
                                        text = tr("Nhờ người hỗ trợ kiểm tra giúp", "Ask a supporter to check"),
                                        onClick = {
                                            persistCase(
                                                AdaptiveVerificationEngine.updateDimension(
                                                    current = activeCase,
                                                    dimension = VerificationDimension.IDENTITY,
                                                    status = EvidenceStatus.UNREACHABLE,
                                                ),
                                            )
                                        },
                                        tone = Tone.Outline,
                                    )
                                }
                            }
                        }

                        PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT -> {
                            val isRecipientStep = targetDim == VerificationDimension.RECIPIENT
                            val dimToUpdate = if (isRecipientStep) VerificationDimension.RECIPIENT else VerificationDimension.INTENT
                            val who = current?.name ?: tr("Người thân", "They")
                            val stepTitle = if (isRecipientStep) {
                                tr("Đúng người nhận tiền chưa?", "Is this the true recipient?")
                            } else {
                                tr("$who có thực sự nhờ việc này không?", "Did $who truly ask for this?")
                            }
                            val stepDesc = if (isRecipientStep) {
                                tr(
                                    "Dù đúng người quen gọi, vẫn cần đối chiếu tên chủ tài khoản nhận. Không chuyển vào tài khoản lạ.",
                                    "Even if a relative contacted you, check the exact recipient name before sending money.",
                                )
                            } else {
                                tr(
                                    "Hãy xác nhận lại mục đích và số tiền trực tiếp với $who — tránh trường hợp chính người thân bị lợi dụng.",
                                    "Confirm the exact reason and amount directly with $who before acting.",
                                )
                            }

                            Text(stepTitle, style = FpType.Hero, color = Fp.Ink)
                            Text(stepDesc, style = FpType.Body, color = Fp.Ink2, modifier = Modifier.padding(top = 8.dp))

                            Spacer(Modifier.height(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                FpButton(
                                    text = if (isRecipientStep) {
                                        tr("Đúng tên người nhận", "Recipient matches")
                                    } else {
                                        tr("Đúng — đã hỏi rõ lý do", "Yes — confirmed directly")
                                    },
                                    onClick = {
                                        persistCase(
                                            AdaptiveVerificationEngine.updateDimension(
                                                current = activeCase,
                                                dimension = dimToUpdate,
                                                status = EvidenceStatus.INDEPENDENTLY_CONFIRMED,
                                            ),
                                        )
                                    },
                                    big = true,
                                    icon = FpIcons.Check,
                                )
                                FpButton(
                                    text = tr("Khác thông tin / Chưa chắc chắn", "Mismatch / Still unsure"),
                                    onClick = {
                                        persistCase(
                                            AdaptiveVerificationEngine.updateDimension(
                                                current = activeCase,
                                                dimension = dimToUpdate,
                                                status = EvidenceStatus.CONTRADICTED,
                                            ),
                                        )
                                    },
                                    tone = Tone.DangerOutline,
                                    icon = FpIcons.Alert,
                                )
                            }
                        }

                        PlannedActionType.CHECK_OFFICIAL_CHANNEL -> {
                            Text(
                                if (isVi) plan.titleVi else plan.titleEn,
                                style = FpType.Hero,
                                color = Fp.Ink,
                            )
                            Text(
                                if (isVi) plan.subtitleVi else plan.subtitleEn,
                                style = FpType.Body,
                                color = Fp.Ink2,
                                modifier = Modifier.padding(top = 6.dp),
                            )

                            if (directoryEntries.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Fp.Paper)
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    directoryEntries.forEachIndexed { idx, entry ->
                                        if (idx > 0) Divider()
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(entry.displayName, style = FpType.Title, color = Fp.Ink)
                                            Text(
                                                if (isVi) entry.verificationRuleVi else entry.verificationRuleEn,
                                                style = FpType.Small,
                                                color = Fp.Ink2,
                                            )
                                            Text(
                                                tr(
                                                    "Nguồn chuẩn: ${entry.officialDomains.joinToString(", ")} (${entry.lastVerifiedIsoDate})",
                                                    "Verified domains: ${entry.officialDomains.joinToString(", ")} (${entry.lastVerifiedIsoDate})",
                                                ),
                                                style = FpType.Small,
                                                color = Fp.Brand,
                                            )
                                            FpButton(
                                                text = tr("Gọi tổng đài ${entry.officialHotline}", "Dial hotline ${entry.officialHotline}"),
                                                onClick = {
                                                    runCatching {
                                                        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(entry.dialUri)))
                                                    }.onFailure { state.say(dialErrMsg) }
                                                },
                                                icon = FpIcons.Phone,
                                                tone = Tone.Outline,
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(16.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                FpButton(
                                    text = tr("Kênh chính thức xác nhận KHÔNG có yêu cầu này", "Official channel says NO such request"),
                                    onClick = {
                                        persistCase(
                                            AdaptiveVerificationEngine.updateDimension(
                                                current = activeCase,
                                                dimension = VerificationDimension.OFFICIAL_CHANNEL,
                                                status = EvidenceStatus.CONTRADICTED,
                                            ),
                                        )
                                    },
                                    tone = Tone.DangerOutline,
                                    icon = FpIcons.Alert,
                                    big = true,
                                )
                                FpButton(
                                    text = tr("Đã tự đối chiếu đúng trên kênh chính thức", "Verified on official channel"),
                                    onClick = {
                                        persistCase(
                                            AdaptiveVerificationEngine.updateDimension(
                                                current = activeCase,
                                                dimension = VerificationDimension.OFFICIAL_CHANNEL,
                                                status = EvidenceStatus.INDEPENDENTLY_CONFIRMED,
                                            ),
                                        )
                                    },
                                    tone = Tone.Primary,
                                    icon = FpIcons.Check,
                                )
                                FpButton(
                                    text = tr("Chưa rõ — nhờ người thân xem giúp", "Unsure — ask family to check"),
                                    onClick = {
                                        persistCase(
                                            AdaptiveVerificationEngine.updateDimension(
                                                current = activeCase,
                                                dimension = VerificationDimension.OFFICIAL_CHANNEL,
                                                status = EvidenceStatus.UNREACHABLE,
                                            ),
                                        )
                                    },
                                    tone = Tone.Neutral,
                                    icon = FpIcons.Send,
                                )
                            }
                        }

                        PlannedActionType.CROSS_VERIFY_FAMILY -> {
                            val altName = alternative?.name ?: tr("người thân khác", "another relative")
                            val handoffSummary = activeCase.aiBrief?.supporterBrief?.takeIf { it.isNotBlank() }
                                ?: activeCase.summary.ifBlank {
                                    tr("Yêu cầu đáng ngờ cần kiểm tra giúp", "Suspicious request needs checking")
                                }
                            val reasons = unverifiedRequired.map { item ->
                                if (isVi) "Cần kiểm tra: ${item.titleVi}" else "Needs check: ${item.titleEn}"
                            }.ifEmpty {
                                listOf(tr("Chưa liên hệ được trực tiếp", "Could not verify directly"))
                            }

                            Text(tr("Nhờ $altName kiểm tra giúp", "Ask $altName to check"), style = FpType.Hero, color = Fp.Ink)
                            Text(
                                tr(
                                    "Khi chưa liên lạc được hoặc còn phân vân, hãy nhờ $altName xác nhận cùng trước khi làm theo.",
                                    "When unreachable or unsure, ask $altName to check with you before acting.",
                                ),
                                style = FpType.Body,
                                color = Fp.Ink2,
                                modifier = Modifier.padding(top = 8.dp),
                            )

                            if (alternative != null) {
                                Spacer(Modifier.height(18.dp))
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Fp.Paper)
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    FamilyPortrait(name = alternative.name, relation = alternative.relation, size = 48.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            if (alternative.relation.isNotBlank()) "${alternative.name} · ${alternative.relation}" else alternative.name,
                                            style = FpType.Title,
                                            color = Fp.Ink,
                                        )
                                        Text(
                                            formatPhoneDigits(alternative.phone),
                                            style = FpType.Body.copy(fontFeatureSettings = "tnum"),
                                            color = Fp.Brand,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(18.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (paired || state.demoMode) {
                                    FpButton(
                                        text = tr("Nhờ người thân giúp ngay", "Ask family for help"),
                                        onClick = {
                                            state.openSupportPreview(
                                                situation = handoffSummary,
                                                reasons = reasons,
                                                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                                                verificationDimensions = unverifiedRequired.map { it.dimension.name },
                                                caseId = activeCase.caseId,
                                            )
                                        },
                                        icon = FpIcons.Send,
                                        big = true,
                                    )
                                    if (alternative != null) {
                                        FpButton(
                                            text = tr("Gọi cho ${alternative.name}", "Call ${alternative.name}"),
                                            onClick = { dialWithSnapshotCheck(alternative) },
                                            tone = Tone.Outline,
                                            icon = FpIcons.Phone,
                                        )
                                    }
                                } else if (alternative != null) {
                                    FpButton(
                                        text = tr("Gọi cho ${alternative.name}", "Call ${alternative.name}"),
                                        onClick = { dialWithSnapshotCheck(alternative) },
                                        icon = FpIcons.Phone,
                                        big = true,
                                    )
                                    FpButton(
                                        text = tr("Tạm dừng — chưa làm theo", "Pause — wait until verified"),
                                        onClick = {
                                            persistCase(
                                                AdaptiveVerificationEngine.markUserDecision(
                                                    current = activeCase,
                                                    stoppedFollowingRequest = true,
                                                ),
                                            )
                                            state.say(stopRecordedMsg)
                                            state.go(Screen.Home)
                                        },
                                        tone = Tone.Outline,
                                    )
                                } else {
                                    FpButton(
                                        text = tr("Tạm dừng — chưa làm theo", "Pause — wait until verified"),
                                        onClick = {
                                            persistCase(
                                                AdaptiveVerificationEngine.markUserDecision(
                                                    current = activeCase,
                                                    stoppedFollowingRequest = true,
                                                ),
                                            )
                                            state.say(stopRecordedMsg)
                                            state.go(Screen.Home)
                                        },
                                        big = true,
                                    )
                                }
                            }
                        }

                        PlannedActionType.CONCLUDE_LIKELY_SCAM -> {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Fp.Danger)
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(FpIcons.Alert, null, tint = Fp.White, modifier = Modifier.size(22.dp))
                                    Text(tr("Cảnh báo mâu thuẫn", "Contradiction detected"), style = FpType.Eyebrow, color = Fp.White.copy(alpha = 0.9f))
                                }
                                Text(
                                    if (isVi) plan.titleVi else plan.titleEn,
                                    style = FpType.Hero,
                                    color = Fp.White,
                                )
                                Text(
                                    if (isVi) plan.subtitleVi else plan.subtitleEn,
                                    style = FpType.Body,
                                    color = Fp.White.copy(alpha = 0.94f),
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Fp.Paper)
                                    .padding(16.dp),
                            ) {
                                StepLine(1, tr("Không chuyển tiền và không quét lại mã QR.", "Do not transfer money or scan QR codes."), tone = TileTone.Danger)
                                StepLine(2, tr("Không đọc mã OTP hay chụp màn hình đăng nhập ngân hàng.", "Never share OTPs or bank login screens."), tone = TileTone.Danger)
                                StepLine(3, tr("Chặn liên hệ vừa nhắn tin / gọi điện đáng ngờ.", "Block the suspicious sender or caller."), tone = TileTone.Danger)
                            }
                            Spacer(Modifier.height(16.dp))
                            FpButton(
                                text = tr("Tôi sẽ dừng lại & kết thúc phiên", "I'll stop & close session"),
                                onClick = {
                                    persistCase(
                                        AdaptiveVerificationEngine.markUserDecision(
                                            current = activeCase,
                                            stoppedFollowingRequest = true,
                                        ),
                                    )
                                    state.say(stopRecordedMsg)
                                    state.go(Screen.Home)
                                },
                                big = true,
                                icon = FpIcons.Check,
                            )
                            Spacer(Modifier.height(10.dp))
                            FpButton(
                                text = tr("Tôi đã lỡ chuyển tiền hoặc cài app lạ", "I already paid or installed an app"),
                                onClick = {
                                    persistCase(
                                        AdaptiveVerificationEngine.markUserDecision(
                                            current = activeCase,
                                            stoppedFollowingRequest = false,
                                            escalatedToIncident = true,
                                        ),
                                    )
                                    state.go(Screen.Lost)
                                },
                                tone = Tone.DangerOutline,
                                icon = FpIcons.Alert,
                            )
                        }

                        PlannedActionType.CONCLUDE_HOLD_ACTION -> {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Fp.WarnTint)
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    tr("Chưa xác nhận được", "Could not verify yet"),
                                    style = FpType.Hero,
                                    color = Fp.Warn,
                                )
                                Text(
                                    if (isVi) plan.subtitleVi else plan.subtitleEn,
                                    style = FpType.Body,
                                    color = Fp.Ink,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            if (paired || state.demoMode) {
                                val pausedFallbackSituation = tr("Đang tạm dừng chờ kiểm tra", "Paused awaiting check")
                                val pausedFallbackReason = tr("Chưa xác nhận được từ người liên hệ", "Could not confirm with contact")
                                FpButton(
                                    text = tr("Nhờ người thân giúp", "Ask family for help"),
                                    onClick = {
                                        state.openSupportPreview(
                                            situation = activeCase.summary.ifBlank { pausedFallbackSituation },
                                            reasons = unverifiedRequired.map { if (isVi) it.titleVi else it.titleEn }.ifEmpty {
                                                listOf(pausedFallbackReason)
                                            },
                                            requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                                            verificationDimensions = unverifiedRequired.map { it.dimension.name },
                                            caseId = activeCase.caseId,
                                        )
                                    },
                                    tone = Tone.Primary,
                                    icon = FpIcons.Send,
                                    big = true,
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            FpButton(
                                text = tr("Về Trang chủ", "Back to Home"),
                                onClick = { state.go(Screen.Home) },
                                tone = Tone.Outline,
                            )
                        }

                        PlannedActionType.CONCLUDE_VERIFIED -> {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Fp.SageSoft)
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    if (isVi) plan.titleVi else plan.titleEn,
                                    style = FpType.Hero.copy(fontSize = 23.sp, lineHeight = 30.sp),
                                    color = Fp.BrandDark,
                                )
                                Text(
                                    if (isVi) plan.subtitleVi else plan.subtitleEn,
                                    style = FpType.Body,
                                    color = Fp.Ink,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            FpButton(
                                text = tr("Hoàn tất & về Trang chủ", "Finish & return Home"),
                                onClick = {
                                    persistCase(
                                        AdaptiveVerificationEngine.markUserDecision(
                                            current = activeCase,
                                            stoppedFollowingRequest = false,
                                        ),
                                    )
                                    state.say(verifiedDoneMsg)
                                    state.go(Screen.Home)
                                },
                                big = true,
                                icon = FpIcons.Check,
                            )
                            Spacer(Modifier.height(10.dp))
                            FpButton(
                                text = tr("Tôi vẫn chọn tạm dừng cho chắc chắn", "Pause anyway to be extra safe"),
                                onClick = {
                                    persistCase(
                                        AdaptiveVerificationEngine.markUserDecision(
                                            current = activeCase,
                                            stoppedFollowingRequest = true,
                                        ),
                                    )
                                    state.say(stopRecordedMsg)
                                    state.go(Screen.Home)
                                },
                                tone = Tone.Outline,
                            )
                        }

                        PlannedActionType.ESCALATE_INCIDENT -> {
                            FpButton(
                                text = tr("Mở hướng dẫn xử lý sự cố ngay", "Open incident response now"),
                                onClick = { state.go(Screen.Lost) },
                                tone = Tone.Danger,
                                big = true,
                                icon = FpIcons.Alert,
                            )
                        }

                        PlannedActionType.REVIEW_SECRET_CLUE -> Unit
                    }
                }
            }

            // Progressive disclosure for detailed reasons, AI brief, TTS & manual situation controls
            Spacer(Modifier.height(16.dp))
            Divider()
            CollapsibleDisclosure(
                title = tr("Vì sao có cảnh báo này?", "Why am I seeing this?"),
                expanded = whyExpanded,
                onToggle = { whyExpanded = !whyExpanded },
            ) {
                if (aiLoading) {
                    Text(tr("Đang tóm tắt thêm ngữ cảnh…", "Summarizing context…"), style = FpType.Small, color = Fp.Ink2)
                }
                if (activeCase.summary.isNotBlank()) {
                    Text(activeCase.summary, style = FpType.Small, color = Fp.Ink)
                }
                activeCase.requestedAmountHint?.let { amt ->
                    Text(tr("Số tiền được nhắc đến: $amt", "Mentioned amount: $amt"), style = FpType.Small, color = Fp.Warn)
                }
                if (activeCase.asksThirdPartyRecipient) {
                    Text(tr("Có dấu hiệu yêu cầu chuyển vào tài khoản bên thứ ba / VietQR.", "Mentions a third-party account or VietQR."), style = FpType.Small, color = Fp.Warn)
                }
                val brief = activeCase.aiBrief
                if (brief != null) {
                    val cues = (brief.visualForgeryCues + brief.manipulationTactics).distinct().take(3)
                    if (cues.isNotEmpty()) {
                        Text(tr("Dấu hiệu nhận diện: ", "Detected cues: ") + cues.joinToString(" · "), style = FpType.Small, color = Fp.Warn)
                    }
                    if (brief.suggestedCallScript.isNotBlank()) {
                        Text(tr("Gợi ý câu hỏi: “${brief.suggestedCallScript}”", "Suggested question: “${brief.suggestedCallScript}”"), style = FpType.Small, color = Fp.BrandDark)
                    }
                    if (ttsReady && ttsEngine != null && brief.plainSummaryForSenior.isNotBlank()) {
                        FpButton(
                            text = tr("Nghe đọc tóm tắt", "Read summary aloud"),
                            onClick = { ttsEngine?.speak(brief.plainSummaryForSenior, TextToSpeech.QUEUE_FLUSH, null, "fp-why-tts") },
                            tone = Tone.Outline,
                            icon = FpIcons.Speaker,
                        )
                    }
                }
                if (shownQuestion.isNotBlank()) {
                    CrossVerifyCard(question = shownQuestion)
                }
                if (activeCase.checks.isNotEmpty()) {
                    activeCase.checks.forEach { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (isVi) item.titleVi else item.titleEn, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.weight(1f))
                            Text(evidenceStatusLabel(item.status, isVi), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= S08: SUPPORT REQUEST (PREVIEW & STATUS) ======================= */

@Composable
fun SupportRequestScreen(state: AppState) {
    val paired by FamilyStore.pairedFlow.collectAsState()
    val childName by FamilyStore.childNameFlow.collectAsState()
    val ownerName by FamilyStore.ownerNameFlow.collectAsState()
    val activeLinks by FamilyStore.activeLinksFlow.collectAsState()
    val contacts by FamilyStore.contacts.collectAsState()
    val shareHelpEnabled by FamilyStore.shareHelpRequestsEnabledFlow.collectAsState()
    val pendingRevoke by FamilyStore.pendingServerRevokeFlow.collectAsState()
    val requests by SupportRequestStore.requests.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val vi = LocalLang.current == Lang.VI

    val mode = state.args["mode"] ?: if (requests.isNotEmpty()) "detail" else "preview"
    var activeReqId by remember(state.args["requestId"]) { mutableStateOf(state.args["requestId"]) }
    var sending by remember { mutableStateOf(false) }
    var detailsExpanded by remember { mutableStateOf(false) }
    val activeReq = requests.firstOrNull { it.id == activeReqId } ?: requests.firstOrNull()

    val isPreview = mode == "preview" && activeReqId == null
    var selectedLinkId by remember(state.args["recipientLinkId"], activeLinks) {
        mutableStateOf(
            state.args["recipientLinkId"]?.takeIf { id -> activeLinks.any { it.linkId == id } }
                ?: activeLinks.singleOrNull()?.linkId
                ?: activeLinks.firstOrNull()?.linkId,
        )
    }
    val selectedLink = activeLinks.firstOrNull { it.linkId == selectedLinkId }
    val defaultRecipientName = when {
        selectedLink != null -> selectedLink.childName
        !state.args["recipientName"].isNullOrBlank() -> state.args["recipientName"].orEmpty()
        childName.isNotBlank() -> childName
        state.demoMode -> "Minh"
        contacts.isNotEmpty() -> contacts.first().name
        else -> tr("Người hỗ trợ", "Supporter")
    }
    val defaultRecipientRel = if (state.demoMode) tr("Con trai", "Son") else contacts.firstOrNull()?.relation.orEmpty()
    val parentCaseId = state.args["caseId"]?.takeIf { it.isNotBlank() }
    val situation = state.args["situation"]?.ifBlank { null } ?: tr("Yêu cầu kiểm tra dấu hiệu đáng ngờ", "Suspicious request needs checking")
    val requestKind = state.args["requestKind"] ?: CollaborativeVerification.KIND_ALERT_SUMMARY
    val verificationDimensions = remember(state.args) {
        CollaborativeVerification.sanitizeDimensions(
            state.args["dims"]?.split(",")?.map { it.trim() }.orEmpty(),
        )
    }
    var selectedFallbackLinkId by remember(selectedLinkId, activeLinks) {
        mutableStateOf(activeLinks.firstOrNull { it.linkId != selectedLinkId }?.linkId)
    }
    val rawPreviewReasons = remember(state.args) {
        listOfNotNull(state.args["r0"], state.args["r1"], state.args["r2"]).filter { it.isNotBlank() }.take(3)
    }
    val (cleanSituation, previewReasons) = remember(situation, rawPreviewReasons) {
        PrivacyPolicyEngine.sanitizeSupportPayload(situation, rawPreviewReasons)
    }
    val conciseSummary = remember(ownerName, cleanSituation, previewReasons, vi, state.demoMode) {
        val shownOwner = if (state.demoMode && ownerName.isBlank()) (if (vi) "Mẹ Hoa" else "Mom Hoa") else ownerName
        buildConciseHandoffSummary(shownOwner, cleanSituation, previewReasons, vi)
    }

    val isLinked = paired || state.demoMode
    val canSendHelp = state.demoMode || PrivacyPolicyEngine.canSendSupportRequest(paired, shareHelpEnabled, pendingRevoke)
    val needsExplicitLinkChoice = !state.demoMode && activeLinks.size > 1 && selectedLink == null

    // Silent background auto-poll while waiting for supporter reply (no manual "sync server" button)
    LaunchedEffect(isPreview, activeReq?.id, activeReq?.status, state.demoMode) {
        if (!isPreview && !state.demoMode && activeReq != null && !SupportRequestStateMachine.isTerminal(activeReq.status)) {
            while (true) {
                delay(5_000L)
                SupportRequestRepository.syncFromBackend()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(
            title = if (requestKind == CollaborativeVerification.KIND_CROSS_VERIFICATION) {
                tr("Nhờ người thân khác", "Ask another relative")
            } else {
                tr("Nhờ người thân giúp", "Ask family for help")
            },
            onBack = { state.back() },
        )

        if (isPreview) {
            val sentMsg = tr("Đã gửi nhờ $defaultRecipientName giúp", "Sent request to $defaultRecipientName")
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                if (!isLinked) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Fp.WarnTint)
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Chưa kết nối với người hỗ trợ", "Not yet connected to a supporter"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Warn)
                            Text(
                                tr("Bạn vẫn có thể gọi trực tiếp số tin cậy hoặc mời người thân trước.", "Call a saved relative directly or invite a supporter first."),
                                style = FpType.Small,
                                color = Fp.Ink2,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                } else if (!canSendHelp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Fp.WarnTint)
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(FpIcons.EyeOff, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Đang tắt chia sẻ yêu cầu hỗ trợ", "Help request sharing is off"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Warn)
                            Text(
                                tr("Bật lại trong mục Quyền riêng tư hoặc gọi trực tiếp số tin cậy.", "Enable in Privacy settings or call a trusted number directly."),
                                style = FpType.Small,
                                color = Fp.Ink2,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                Text(
                    tr("Sẽ gửi cho $defaultRecipientName", "Will notify $defaultRecipientName"),
                    style = FpType.Hero,
                    color = Fp.Ink,
                )
                Text(
                    tr("Người thân sẽ thấy tóm tắt gọn dưới đây và gọi lại giúp bạn.", "They will receive this short summary and call you back to help."),
                    style = FpType.Body,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )

                if (!state.demoMode && activeLinks.size > 1) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activeLinks.forEach { link ->
                            val picked = link.linkId == selectedLinkId
                            TextButton(
                                onClick = {
                                    selectedLinkId = link.linkId
                                    if (selectedFallbackLinkId == link.linkId) {
                                        selectedFallbackLinkId = activeLinks.firstOrNull { it.linkId != link.linkId }?.linkId
                                    }
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(100))
                                    .background(if (picked) Fp.Brand else Fp.Paper)
                                    .border(1.dp, if (picked) Fp.Brand else Fp.Line, RoundedCornerShape(100)),
                            ) {
                                Text(link.childName, style = FpType.Label, color = if (picked) Color.White else Fp.Ink)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Fp.Paper)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(tr("Nội dung gửi đi", "Summary to share"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                    Text(conciseSummary, style = FpType.Title, color = Fp.Ink)
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(FpIcons.Lock, null, tint = Fp.Brand, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                    Text(
                        tr(
                            "Không gửi tin nhắn gốc, câu hỏi bí mật gia đình, mã OTP hay số tài khoản.",
                            "Raw messages, family clues, OTP codes, and bank numbers are never shared.",
                        ),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                }
            }
            Foot {
                val queuedMsg = tr("Mất mạng — đã lưu để gửi ngay khi kết nối lại", "Offline — will send once reconnected")
                val retryLaterMsg = tr("Gửi bị gián đoạn — có thể bấm Thử lại hoặc gọi trực tiếp", "Delivery paused — retry or call directly")
                val timeoutMsg = tr("Đang chờ phản hồi — bạn có thể gọi trực tiếp nếu gấp", "Awaiting reply — call directly if urgent")
                val chooseErrMsg = tr("Hãy chọn 1 người nhận trước khi gửi", "Select 1 recipient before sending")
                if (canSendHelp) {
                    FpButton(
                        text = if (sending) tr("Đang gửi…", "Sending…") else tr("Gửi cho $defaultRecipientName ngay", "Notify $defaultRecipientName now"),
                        onClick = {
                            if (sending) return@FpButton
                            if (needsExplicitLinkChoice) {
                                state.say(chooseErrMsg)
                                return@FpButton
                            }
                            if (state.demoMode) {
                                val req = SupportRequestStore.createAndSend(
                                    recipientName = defaultRecipientName,
                                    recipientRelation = defaultRecipientRel,
                                    situation = cleanSituation,
                                    reasons = previewReasons,
                                    initialStatus = RequestStatus.SENT,
                                    requestKind = requestKind,
                                    verificationDimensions = verificationDimensions,
                                    fallbackLinkId = selectedFallbackLinkId,
                                    caseId = parentCaseId,
                                )
                                parentCaseId?.let { VerificationCaseStore.linkSupportRequest(it, req.id) }
                                activeReqId = req.id
                                state.args = mapOf("mode" to "detail", "requestId" to req.id)
                                state.say(sentMsg)
                            } else {
                                sending = true
                                scope.launch {
                                    val req = SupportRequestRepository.submit(
                                        context = ctx,
                                        recipientName = defaultRecipientName,
                                        recipientRelation = defaultRecipientRel,
                                        situation = cleanSituation,
                                        reasons = previewReasons,
                                        recipientLinkId = selectedLink?.linkId,
                                        requestKind = requestKind,
                                        verificationDimensions = verificationDimensions,
                                        fallbackLinkId = selectedFallbackLinkId,
                                        caseId = parentCaseId,
                                    )
                                    sending = false
                                    activeReqId = req.id
                                    state.args = mapOf("mode" to "detail", "requestId" to req.id)
                                    val feedback = when (req.status) {
                                        RequestStatus.SENT, RequestStatus.ACKNOWLEDGED -> sentMsg
                                        RequestStatus.RETRYABLE_FAILED -> retryLaterMsg
                                        RequestStatus.DELIVERY_UNKNOWN -> timeoutMsg
                                        else -> queuedMsg
                                    }
                                    state.say(feedback)
                                }
                            }
                        },
                        icon = FpIcons.Send,
                        big = true,
                    )
                } else if (!isLinked) {
                    FpButton(
                        text = tr("Kết nối với người thân", "Connect supporter"),
                        onClick = { state.go(Screen.Pair) },
                        big = true,
                    )
                    FpButton(
                        text = tr("Gọi số tin cậy", "Call trusted number"),
                        onClick = { state.go(Screen.Verify) },
                        tone = Tone.Outline,
                        icon = FpIcons.Phone,
                    )
                } else {
                    FpButton(
                        text = tr("Gọi số tin cậy ngay", "Call trusted number now"),
                        onClick = { state.go(Screen.Verify) },
                        icon = FpIcons.Phone,
                        big = true,
                    )
                }
                FpButton(tr("Hủy", "Cancel"), { state.back() }, tone = Tone.Neutral)
            }
        } else if (activeReq != null) {
            val respLabel = supporterResponseLabel(activeReq.supporterResponseCode, vi)
            val respGuidance = supporterResponseGuidance(activeReq.supporterResponseCode, vi)
            val alternativeLinks = activeLinks.filter {
                it.status == "ACTIVE" && it.linkId != activeReq.recipientLinkId
            }
            var chosenFallbackId by remember(activeReq.id, activeLinks) {
                mutableStateOf(
                    activeReq.fallbackLinkId?.takeIf { fid -> alternativeLinks.any { it.linkId == fid } }
                        ?: alternativeLinks.firstOrNull()?.linkId,
                )
            }
            val chosenFallback = alternativeLinks.firstOrNull { it.linkId == chosenFallbackId }
            val canEscalate = !state.demoMode &&
                chosenFallback != null &&
                CollaborativeVerification.canEscalateToFallback(activeReq, activeLinks)

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                StatusPill(requestStatusLabel(activeReq.status, vi), requestStatusTone(activeReq.status))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (respLabel != null) tr("${activeReq.acknowledgedByName ?: activeReq.recipientName} vừa phản hồi", "${activeReq.acknowledgedByName ?: activeReq.recipientName} replied")
                    else tr("Đang chờ ${activeReq.recipientName} phản hồi", "Waiting for ${activeReq.recipientName}"),
                    style = FpType.Hero,
                    color = Fp.Ink,
                )
                Text(
                    tr("Đã gửi lúc ${formatDateTime(activeReq.createdAt)} · tự động cập nhật khi có phản hồi", "Sent at ${formatDateTime(activeReq.createdAt)} · updates automatically"),
                    style = FpType.Small.copy(fontFeatureSettings = "tnum"),
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )

                if (respLabel != null) {
                    val isFake = activeReq.supporterResponseCode == CollaborativeVerification.RESP_CONFIRMED_FAKE
                    Spacer(Modifier.height(16.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isFake) Fp.DangerTint else Fp.SageSoft)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(respLabel, supporterResponseTone(activeReq.supporterResponseCode))
                        if (respGuidance != null) {
                            Text(respGuidance, style = FpType.Body, color = Fp.Ink)
                        }
                        if (!activeReq.supporterNote.isNullOrBlank()) {
                            Text("“${activeReq.supporterNote}”", style = FpType.Body.copy(fontWeight = FontWeight.Medium), color = Fp.Ink)
                        }
                        if (isFake) {
                            FpButton(
                                text = tr("Xem hướng dẫn dừng khẩn cấp", "Open incident steps"),
                                onClick = { state.go(Screen.Lost) },
                                tone = Tone.Danger,
                                icon = FpIcons.Alert,
                            )
                        }
                    }
                }

                if (canEscalate && chosenFallback != null) {
                    val escalateOkMsg = tr(
                        "Đã gửi nhờ ${chosenFallback.childName} kiểm tra giúp",
                        "Asked ${chosenFallback.childName} to help check",
                    )
                    val escalateFailMsg = tr(
                        "Chưa gửi được cho ${chosenFallback.childName} — đã xếp hàng thử lại",
                        "Queued request to ${chosenFallback.childName}",
                    )
                    Spacer(Modifier.height(18.dp))
                    FpButton(
                        text = tr("Nhờ ${chosenFallback.childName} kiểm tra thêm", "Ask ${chosenFallback.childName} too"),
                        onClick = {
                            if (sending) return@FpButton
                            sending = true
                            scope.launch {
                                val nextReq = SupportRequestRepository.escalateToFallback(
                                    context = ctx,
                                    original = activeReq,
                                    fallbackLink = chosenFallback,
                                )
                                sending = false
                                activeReqId = nextReq.id
                                state.args = mapOf("mode" to "detail", "requestId" to nextReq.id)
                                val ok = nextReq.status == RequestStatus.SENT || nextReq.status == RequestStatus.ACKNOWLEDGED
                                state.say(if (ok) escalateOkMsg else escalateFailMsg)
                            }
                        },
                        icon = FpIcons.Users,
                        tone = Tone.Outline,
                    )
                }

                Spacer(Modifier.height(18.dp))
                Divider()
                CollapsibleDisclosure(
                    title = tr("Xem tóm tắt đã gửi", "View sent summary"),
                    expanded = detailsExpanded,
                    onToggle = { detailsExpanded = !detailsExpanded },
                ) {
                    Text(activeReq.situation, style = FpType.Body, color = Fp.Ink)
                    activeReq.reasons.forEachIndexed { idx, r -> StepLine(idx + 1, r) }
                }
            }
            Foot {
                val retryOkMsg = tr("Đã gửi lại cho ${activeReq.recipientName}", "Re-sent to ${activeReq.recipientName}")
                val retryFailMsg = tr("Vẫn chưa gửi được — hãy gọi trực tiếp số tin cậy", "Still unable to send — call trusted number directly")
                val cancelledMsg = tr("Đã hủy yêu cầu hỗ trợ", "Support request cancelled")
                val cancelPendingMsg = tr("Đã xếp hàng hủy", "Cancellation queued")
                if (activeReq.status == RequestStatus.FAILED || activeReq.status == RequestStatus.RETRYABLE_FAILED || activeReq.status == RequestStatus.QUEUED) {
                    FpButton(
                        text = if (sending) tr("Đang thử gửi lại…", "Retrying…") else tr("Thử lại", "Retry"),
                        onClick = {
                            if (sending) return@FpButton
                            sending = true
                            scope.launch {
                                val updated = SupportRequestRepository.retry(ctx, activeReq)
                                sending = false
                                state.say(if (updated.status == RequestStatus.SENT || updated.status == RequestStatus.ACCEPTED) retryOkMsg else retryFailMsg)
                            }
                        },
                        big = true,
                    )
                }
                val linkedCaseId = activeReq.caseId
                if (linkedCaseId != null) {
                    FpButton(
                        text = tr("Quay lại kiểm tra", "Return to check"),
                        onClick = { state.openExistingVerifyCase(linkedCaseId) },
                        tone = if (activeReq.supporterResponseCode != null) Tone.Primary else Tone.Outline,
                        icon = FpIcons.ShieldOk,
                        big = activeReq.supporterResponseCode != null,
                    )
                }
                FpButton(
                    text = tr("Gọi cho ${activeReq.recipientName}", "Call ${activeReq.recipientName}"),
                    onClick = { state.go(Screen.Verify) },
                    tone = if (linkedCaseId == null) Tone.Primary else Tone.Outline,
                    icon = FpIcons.Phone,
                    big = linkedCaseId == null,
                )
                if (!SupportRequestStateMachine.isTerminal(activeReq.status) && activeReq.status != RequestStatus.CANCEL_PENDING && !state.demoMode) {
                    FpButton(
                        text = tr("Hủy yêu cầu", "Cancel request"),
                        onClick = {
                            scope.launch {
                                val updated = SupportRequestRepository.cancel(activeReq, context = ctx)
                                state.say(if (updated.status == RequestStatus.CANCEL_PENDING) cancelPendingMsg else cancelledMsg)
                            }
                        },
                        tone = Tone.Neutral,
                    )
                }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(tr("Chưa có yêu cầu hỗ trợ nào.", "No support requests yet."), style = FpType.Body, color = Fp.Ink2)
            }
        }
    }
}

/* ======================= S12 SUB: PRIVACY TRANSPARENCY ======================= */

@Composable
fun PrivacyScreen(state: AppState) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Dữ liệu & Quyền riêng tư", "Data & Privacy"), onBack = { state.back() })
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(tr("Minh bạch cách xử lý dữ liệu", "Transparent data handling"), style = FpType.Display, color = Fp.Ink)
            Text(
                tr(
                    "Ứng dụng phân tích nội dung bạn chủ động đưa vào ngay trên máy và chỉ chia sẻ tóm tắt cảnh báo khi bạn đồng ý.",
                    "Checks pasted content locally on this phone and only shares brief summaries with your permission.",
                ),
                style = FpType.Body,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(20.dp))
            Divider()
            EditorialRow(
                title = tr("Phân tích nội dung bạn tự đưa vào", "Analyzes only content you submit"),
                sub = tr("Văn bản dán vào mục Kiểm tra dùng để tìm dấu hiệu rủi ro; không lưu nguyên văn làm lịch sử chia sẻ.", "Checked text is not stored raw in shared history."),
                icon = FpIcons.Search,
            )
            EditorialRow(
                title = tr("Thẻ nhờ xem chỉ gửi bản tóm tắt", "Support cards share summaries only"),
                sub = tr("Chỉ gồm tên tình huống, thời điểm và tối đa 3 lý do ngắn — không kèm mã OTP, đường dẫn đầy đủ hay số tài khoản.", "Contains only situation, timestamp, and up to 3 short reasons."),
                icon = FpIcons.Send,
            )
            EditorialRow(
                title = tr("Không theo dõi vị trí GPS hay ghi âm", "No GPS location or call recording"),
                sub = tr("Cuộc gọi xác minh mở trực tiếp trình quay số Android trên máy.", "Verification calls launch the standard Android dialer."),
                icon = FpIcons.EyeOff,
                divider = false,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
