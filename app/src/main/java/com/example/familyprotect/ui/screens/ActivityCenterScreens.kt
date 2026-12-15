package com.example.familyprotect.ui.screens

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.ActivityKind
import com.example.familyprotect.core.ActivityRecord
import com.example.familyprotect.core.AlertSender
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.SupportOutbox
import com.example.familyprotect.core.SupportRequest
import com.example.familyprotect.core.SupportRequestRepository
import com.example.familyprotect.core.SupportRequestStateMachine
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.SupporterLinkDto
import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.VerificationCase
import com.example.familyprotect.core.verification.VerificationCaseState
import com.example.familyprotect.core.verification.VerificationCaseStore
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

internal enum class SafetyCategory {
    SCAM_ALERT,
    PROTECTION_ACTION,
    MANUAL_CHECK,
    FAMILY_VERIFICATION,
    SUPPORT_REQUEST,
    PROTECTION_SETTINGS,
}

internal data class IncidentStep(
    val time: Long,
    val label: String,
    val detail: String = "",
    val positive: Boolean = false,
)

internal data class SafetyTimelineItem(
    val id: String,
    val time: Long,
    val category: SafetyCategory,
    val title: String,
    val statusText: String,
    val isUrgent: Boolean,
    val isPositive: Boolean,
    val needsAttention: Boolean,
    val reasons: List<String> = emptyList(),
    val steps: List<IncidentStep> = emptyList(),
    val supportRequest: SupportRequest? = null,
    val sourceEvent: Event? = null,
    val sourceActivityId: String? = null,
)

internal data class PeriodSummary(
    val checks: Int,
    val alerts: Int,
    val supportRequests: Int,
    val familyReplies: Int,
    val protectionActions: Int,
    val dayCounts: List<Int>,
)

/**
 * Combines protection events, support requests, and manual check/verify records into a unified
 * Safety Timeline. Items are merged into one Incident Timeline entry ONLY when they explicitly share
 * a non-null [ActivityRecord.incidentGroupId].
 */
internal fun buildSafetyTimeline(
    events: List<Event>,
    requests: List<SupportRequest>,
    activities: List<ActivityRecord>,
    vi: Boolean,
): List<SafetyTimelineItem> {
    val result = mutableListOf<SafetyTimelineItem>()

    val groupedActivities = activities.filter { !it.incidentGroupId.isNullOrBlank() }
        .groupBy { it.incidentGroupId!! }
    val ungroupedActivities = activities.filter { it.incidentGroupId.isNullOrBlank() }

    groupedActivities.forEach { (groupId, groupItems) ->
        val sortedAsc = groupItems.sortedBy { it.time }
        val latest = sortedAsc.last()
        val hasHighRisk = sortedAsc.any { it.riskHigh }
        val steps = sortedAsc.map { rec ->
            IncidentStep(
                time = rec.time,
                label = rec.title,
                detail = rec.statusLabel,
                positive = !rec.riskHigh && rec.kind == ActivityKind.FAMILY_VERIFY,
            )
        }
        result += SafetyTimelineItem(
            id = "inc-$groupId",
            time = latest.time,
            category = if (hasHighRisk) SafetyCategory.SCAM_ALERT else SafetyCategory.MANUAL_CHECK,
            title = sortedAsc.first().title,
            statusText = latest.statusLabel,
            isUrgent = hasHighRisk,
            isPositive = !hasHighRisk,
            needsAttention = sortedAsc.any { it.needsAttention },
            reasons = sortedAsc.flatMap { it.reasons }.distinct().take(3),
            steps = steps,
        )
    }

    ungroupedActivities.forEach { rec ->
        val cat = when (rec.kind) {
            ActivityKind.MANUAL_CHECK -> SafetyCategory.MANUAL_CHECK
            ActivityKind.FAMILY_VERIFY -> SafetyCategory.FAMILY_VERIFICATION
            ActivityKind.PROTECTION_SETTING -> SafetyCategory.PROTECTION_SETTINGS
        }
        result += SafetyTimelineItem(
            id = "act-${rec.id}",
            time = rec.time,
            category = cat,
            title = rec.title,
            statusText = rec.statusLabel,
            isUrgent = rec.riskHigh,
            isPositive = rec.kind == ActivityKind.FAMILY_VERIFY,
            needsAttention = rec.needsAttention,
            reasons = rec.reasons.take(3),
            sourceActivityId = rec.id,
        )
    }

    requests.forEach { req ->
        val respLabel = supporterResponseLabel(req.supporterResponseCode, vi)
        val urgent = req.status == RequestStatus.FAILED ||
            req.status == RequestStatus.RETRYABLE_FAILED ||
            req.status == RequestStatus.DELIVERY_UNKNOWN ||
            req.status == RequestStatus.EXPIRED ||
            req.supporterResponseCode == CollaborativeVerification.RESP_CONFIRMED_FAKE
        val acked = req.status == RequestStatus.ACKNOWLEDGED &&
            req.supporterResponseCode != CollaborativeVerification.RESP_CONFIRMED_FAKE &&
            req.supporterResponseCode != CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT
        val statusText = if (respLabel != null) {
            "${req.acknowledgedByName ?: req.recipientName}: $respLabel"
        } else {
            requestStatusLabel(req.status, vi)
        }
        result += SafetyTimelineItem(
            id = "req-${req.id}",
            time = req.createdAt,
            category = SafetyCategory.SUPPORT_REQUEST,
            title = if (req.requestKind == CollaborativeVerification.KIND_CROSS_VERIFICATION) {
                if (vi) "Xác minh chéo với ${req.recipientName}" else "Cross-check with ${req.recipientName}"
            } else {
                if (vi) "Nhờ ${req.recipientName} xem" else "Asked ${req.recipientName}"
            },
            statusText = statusText,
            isUrgent = urgent,
            isPositive = acked,
            needsAttention = urgent,
            reasons = req.reasons.take(3),
            supportRequest = req,
        )
    }

    events.forEach { ev ->
        val (title, subject) = eventDisplay(ev, vi)
        val cat = when (ev.type) {
            EventType.PROTECTION_OFF, EventType.A11Y_ENABLED, EventType.HEARTBEAT_LOST -> SafetyCategory.PROTECTION_SETTINGS
            EventType.CALL_SOS -> SafetyCategory.FAMILY_VERIFICATION
            EventType.CALL_BLOCKED, EventType.LINK_BLOCKED -> SafetyCategory.PROTECTION_ACTION
            EventType.COMBO_RISK, EventType.CALL_BURST, EventType.APK_RISK, EventType.MSG_SCAM, EventType.MONEY_LOST -> SafetyCategory.SCAM_ALERT
            EventType.TEST -> SafetyCategory.MANUAL_CHECK
        }
        val urgent = ev.severity == Severity.DANGER
        val needsVerify = ev.type == EventType.COMBO_RISK || ev.type == EventType.APK_RISK || ev.type == EventType.PROTECTION_OFF
        val statusText = when {
            subject.isNotBlank() -> subject
            ev.type == EventType.LINK_BLOCKED -> if (vi) "Đã chặn truy cập" else "Blocked access"
            ev.type == EventType.CALL_BLOCKED -> if (vi) "Đã chặn cuộc gọi lạ" else "Blocked unknown call"
            else -> if (vi) "Đã ghi nhận trên máy" else "Recorded locally"
        }
        result += SafetyTimelineItem(
            id = "ev-${ev.id}",
            time = ev.time,
            category = cat,
            title = title,
            statusText = statusText,
            isUrgent = urgent,
            isPositive = cat == SafetyCategory.PROTECTION_ACTION || cat == SafetyCategory.FAMILY_VERIFICATION,
            needsAttention = needsVerify,
            reasons = listOfNotNull(subject.takeIf { it.isNotBlank() }),
            sourceEvent = ev,
        )
    }

    return result.sortedByDescending { it.time }
}

/**
 * Extracts ONLY unresolved items that truly require the user's follow-up.
 * Regular sent-but-unconfirmed support requests are NOT elevated as emergencies.
 */
internal fun extractAttentionItems(items: List<SafetyTimelineItem>): List<SafetyTimelineItem> =
    items.filter { item ->
        when {
            item.supportRequest != null -> item.supportRequest.status in setOf(
                RequestStatus.FAILED,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.EXPIRED,
                RequestStatus.QUEUED,
            )
            else -> item.needsAttention
        }
    }

/**
 * Computes honest activity totals over [sinceMillis] and 7-day counts starting from [weekStartMillis].
 */
internal fun computePeriodSummary(
    items: List<SafetyTimelineItem>,
    sinceMillis: Long,
    weekStartMillis: Long,
    tz: TimeZone = TimeZone.getDefault(),
): PeriodSummary {
    var checks = 0
    var alerts = 0
    var requests = 0
    var replies = 0
    var protections = 0

    for (item in items) {
        if (item.time < sinceMillis) continue
        when (item.category) {
            SafetyCategory.MANUAL_CHECK -> checks++
            SafetyCategory.SCAM_ALERT -> alerts++
            SafetyCategory.SUPPORT_REQUEST -> {
                requests++
                if (item.supportRequest?.status == RequestStatus.ACKNOWLEDGED) replies++
            }
            SafetyCategory.PROTECTION_ACTION, SafetyCategory.FAMILY_VERIFICATION -> protections++
            SafetyCategory.PROTECTION_SETTINGS -> Unit
        }
        if (item.category != SafetyCategory.SUPPORT_REQUEST && item.supportRequest != null) {
            requests++
            if (item.supportRequest.status == RequestStatus.ACKNOWLEDGED) replies++
        }
    }

    val boundaries = LongArray(8)
    val cal = Calendar.getInstance(tz).apply { timeInMillis = weekStartMillis }
    for (i in 0..7) {
        boundaries[i] = cal.timeInMillis
        cal.add(Calendar.DAY_OF_MONTH, 1)
    }
    val dayCounts = IntArray(7)
    val weekEnd = boundaries[7]
    for (item in items) {
        val t = item.time
        if (t < weekStartMillis || t >= weekEnd) continue
        for (d in 0..6) {
            if (t >= boundaries[d] && t < boundaries[d + 1]) {
                dayCounts[d]++
                break
            }
        }
    }

    return PeriodSummary(
        checks = checks,
        alerts = alerts,
        supportRequests = requests,
        familyReplies = replies,
        protectionActions = protections,
        dayCounts = dayCounts.toList(),
    )
}

internal data class SelectiveExportOptions(
    val includeSummary: Boolean = true,
    val includeAlerts: Boolean = true,
    val includeSupportRequests: Boolean = true,
    val includeManualChecks: Boolean = false,
)

/** Computes 4 consecutive 7-day buckets ending at [nowMillis] (`[now-28d..now-21d)` ... `[now-7d..now]`). */
internal fun computeFourWeekBuckets(
    items: List<SafetyTimelineItem>,
    nowMillis: Long,
): List<Int> {
    val weekMs = 7L * 86_400_000L
    val start28d = nowMillis - 4L * weekMs
    val buckets = IntArray(4)
    for (item in items) {
        if (item.time < start28d || item.time > nowMillis) continue
        val idx = ((item.time - start28d) / weekMs).toInt().coerceIn(0, 3)
        buckets[idx]++
    }
    return buckets.toList()
}

internal fun buildSelectiveExportText(
    summary: PeriodSummary,
    items: List<SafetyTimelineItem>,
    sinceMillis: Long,
    use30Days: Boolean,
    options: SelectiveExportOptions,
    vi: Boolean,
): String {
    val periodLabel = if (use30Days) (if (vi) "30 ngày qua" else "Last 30 days") else (if (vi) "Tuần này" else "This week")
    val inPeriod = items.filter { it.time >= sinceMillis }.sortedByDescending { it.time }
    val sb = StringBuilder()

    sb.append(
        if (vi) "Báo cáo FamilyProtect ($periodLabel):\n"
        else "FamilyProtect Activity Export ($periodLabel):\n",
    )

    if (options.includeSummary) {
        if (vi) {
            sb.append("- Lượt kiểm tra thủ công: ${summary.checks}\n")
            sb.append("- Cảnh báo rủi ro ghi nhận: ${summary.alerts}\n")
            sb.append("- Hành động bảo vệ trên máy: ${summary.protectionActions}\n")
            sb.append("- Yêu cầu nhờ hỗ trợ: ${summary.supportRequests} (Đã xác nhận xem: ${summary.familyReplies})\n")
        } else {
            sb.append("- Manual checks: ${summary.checks}\n")
            sb.append("- Risk alerts recorded: ${summary.alerts}\n")
            sb.append("- On-device protection actions: ${summary.protectionActions}\n")
            sb.append("- Help requests: ${summary.supportRequests} (Viewed: ${summary.familyReplies})\n")
        }
    }

    if (options.includeAlerts) {
        val alertItems = inPeriod.filter {
            it.category == SafetyCategory.SCAM_ALERT || it.category == SafetyCategory.PROTECTION_ACTION
        }.take(10)
        if (alertItems.isNotEmpty()) {
            sb.append(if (vi) "\n[Cảnh báo & bảo vệ]\n" else "\n[Alerts & protection]\n")
            alertItems.forEach { item ->
                val cleanTitle = PrivacyPolicyEngine.redactSensitiveText(item.title, maxLen = 90)
                val cleanStatus = PrivacyPolicyEngine.redactSensitiveText(item.statusText, maxLen = 70)
                sb.append("• $cleanTitle ($cleanStatus)\n")
            }
        }
    }

    if (options.includeSupportRequests) {
        val reqItems = inPeriod.filter {
            it.category == SafetyCategory.SUPPORT_REQUEST || it.supportRequest != null
        }.take(10)
        if (reqItems.isNotEmpty()) {
            sb.append(if (vi) "\n[Yêu cầu nhờ người thân]\n" else "\n[Family help requests]\n")
            reqItems.forEach { item ->
                val sr = item.supportRequest
                val cleanSit = PrivacyPolicyEngine.redactSensitiveText(sr?.situation ?: item.title, maxLen = 90)
                val statusName = sr?.status?.name ?: item.statusText
                sb.append("• $cleanSit [$statusName]\n")
            }
        }
    }

    if (options.includeManualChecks) {
        val checkItems = inPeriod.filter {
            it.category == SafetyCategory.MANUAL_CHECK || it.category == SafetyCategory.FAMILY_VERIFICATION
        }.take(10)
        if (checkItems.isNotEmpty()) {
            sb.append(if (vi) "\n[Kiểm tra & xác minh]\n" else "\n[Checks & verification]\n")
            checkItems.forEach { item ->
                val cleanTitle = PrivacyPolicyEngine.redactSensitiveText(item.title, maxLen = 90)
                sb.append("• $cleanTitle\n")
            }
        }
    }

    sb.append(
        if (vi) "\nLưu ý: Đã lược bỏ nguyên văn tin nhắn, OTP, mật khẩu, STK và đường dẫn đầy đủ. Số liệu không thay thế xác minh trực tiếp."
        else "\nNote: Raw texts, OTPs, passwords, bank accounts, and full URLs are excluded. Counts do not guarantee safety.",
    )
    return sb.toString().trim()
}

internal fun clearTemporaryData(ctx: Context, state: AppState) {
    state.checkDraft = ""
    state.clearPendingShare()
    runCatching {
        ctx.cacheDir?.listFiles()?.forEach { f -> f.deleteRecursively() }
    }
}

private enum class CenterFilter { ALL, ALERTS, REQUESTS, CHECKS }

private sealed interface ActivityStage {
    data object Center : ActivityStage
    data class AlertDetail(val item: SafetyTimelineItem) : ActivityStage
    data class SupportDetail(val req: SupportRequest) : ActivityStage
    data class IncidentTimeline(val item: SafetyTimelineItem) : ActivityStage
    data object WeeklyReport : ActivityStage
    data object HistoryPrivacy : ActivityStage
}

private fun isNetworkOnline(ctx: Context): Boolean = runCatching {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(true)

/* ======================= SCREEN 1–6: SAFETY ACTIVITY CENTER ======================= */

@Composable
fun ActivityScreen(state: AppState) {
    val ctx = LocalContext.current
    val events by EventBus.events.collectAsState()
    val requests by SupportRequestStore.requests.collectAsState()
    val activities by SupportRequestStore.activities.collectAsState()
    val historyEnabled by SupportRequestStore.historyEnabledFlow.collectAsState()
    val outboxEntries by SupportOutbox.entriesFlow.collectAsState()
    val paired by FamilyStore.pairedFlow.collectAsState()
    val activeLinks by FamilyStore.activeLinksFlow.collectAsState()
    val storedCases by VerificationCaseStore.casesFlow.collectAsState()
    var queueRefreshTick by remember { mutableIntStateOf(0) }
    val pendingAlertCount = remember(events, queueRefreshTick) { AlertSender.pendingCount() }
    val vi = LocalLang.current == Lang.VI

    LaunchedEffect(paired, state.demoMode) {
        if (!state.demoMode && paired) {
            SupportRequestRepository.syncFromBackend()
        } else {
            SupportRequestStore.expireStale()
        }
    }

    val now = remember(events, requests, activities) { System.currentTimeMillis() }
    val todayStart = remember(now) { startOfToday(now) }
    val weekStart = remember(now) { startOfWeek(now) }

    // Transparent, realistic demo data showcasing Incident Timeline, Scam Alert, and Attention item
    val demoTimeline = remember(vi, todayStart) {
        val tBase = todayStart + 14 * 3600_000L
        val demoReqAck = SupportRequest(
            id = "demo-req-ack",
            createdAt = tBase + 18 * 60_000L,
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = if (vi) "Nghi ngờ giả danh người thân hỏi chuyển tiền" else "Suspected family impersonation transfer",
            reasons = if (vi) {
                listOf("Nhắn từ số điện thoại mới", "Hối chuyển tiền gấp 15 triệu", "Đề nghị không gọi vào số cũ")
            } else {
                listOf("Messaged from an unfamiliar number", "Pushed for urgent 15M transfer", "Told not to call saved number")
            },
            status = RequestStatus.ACKNOWLEDGED,
            acknowledgedAt = tBase + 22 * 60_000L,
        )
        listOf(
            SafetyTimelineItem(
                id = "demo-inc-1",
                time = tBase + 25 * 60_000L,
                category = SafetyCategory.SCAM_ALERT,
                title = if (vi) "Nghi ngờ giả danh người thân" else "Suspected family impersonation",
                statusText = if (vi) "Minh đã xác nhận xem · Đã mở gọi số lưu" else "Minh confirmed · Dialer opened",
                isUrgent = false,
                isPositive = true,
                needsAttention = false,
                reasons = demoReqAck.reasons,
                steps = if (vi) {
                    listOf(
                        IncidentStep(tBase + 10 * 60_000L, "Đã kiểm tra nội dung tin nhắn", "Phát hiện dấu hiệu mạo danh người thân"),
                        IncidentStep(tBase + 11 * 60_000L, "Phát hiện yêu cầu chuyển tiền gấp", "Nhắn từ số mới + đòi chuyển khoản ngay"),
                        IncidentStep(tBase + 18 * 60_000L, "Đã gửi tóm tắt nhờ Minh xem", "Chỉ gửi 3 lý do, không gửi tin nhắn gốc"),
                        IncidentStep(tBase + 22 * 60_000L, "Minh đã xác nhận đã xem", "Đã nắm tình huống để hỗ trợ", positive = true),
                        IncidentStep(tBase + 25 * 60_000L, "Đã mở trình quay số gọi lại Minh", "Xác minh qua số tin cậy đã lưu", positive = true),
                    )
                } else {
                    listOf(
                        IncidentStep(tBase + 10 * 60_000L, "Checked suspicious message", "Detected family impersonation signs"),
                        IncidentStep(tBase + 11 * 60_000L, "Detected urgent transfer request", "New phone number + rushed transfer"),
                        IncidentStep(tBase + 18 * 60_000L, "Sent help card to Minh", "Shared summary only without raw SMS"),
                        IncidentStep(tBase + 22 * 60_000L, "Minh confirmed viewing", "Supporter acknowledged the summary", positive = true),
                        IncidentStep(tBase + 25 * 60_000L, "Opened dialer for saved number", "Cross-checked via trusted phone", positive = true),
                    )
                },
                supportRequest = demoReqAck,
            ),
            SafetyTimelineItem(
                id = "demo-att-1",
                time = tBase + 5 * 60_000L,
                category = SafetyCategory.SCAM_ALERT,
                title = if (vi) "Mở ngân hàng khi nghe số lạ" else "Banking opened during unknown call",
                statusText = if (vi) "Cần kiểm tra lại để đảm bảo an toàn" else "Needs verification review",
                isUrgent = true,
                isPositive = false,
                needsAttention = true,
                reasons = if (vi) {
                    listOf("Đang nghe cuộc gọi từ số ngoài danh bạ", "Mở ứng dụng ngân hàng cùng lúc")
                } else {
                    listOf("Ongoing call from unknown number", "Banking app opened simultaneously")
                },
            ),
            SafetyTimelineItem(
                id = "demo-blk-2",
                time = todayStart + 9 * 3600_000L + 15 * 60_000L,
                category = SafetyCategory.PROTECTION_ACTION,
                title = if (vi) "Đã chặn truy cập vcb-xacthuc-24h.xyz" else "Blocked vcb-xacthuc-24h.xyz",
                statusText = if (vi) "Tên miền dùng đuôi lạ, nghi giả mạo ngân hàng" else "Suspicious domain ending flagged",
                isUrgent = false,
                isPositive = true,
                needsAttention = false,
                reasons = if (vi) {
                    listOf("Tên miền vcb-xacthuc-24h.xyz có dấu hiệu giả mạo ngân hàng")
                } else {
                    listOf("Domain vcb-xacthuc-24h.xyz resembles phishing")
                },
            ),
            SafetyTimelineItem(
                id = "demo-chk-3",
                time = todayStart - 24 * 3600_000L + 16 * 3600_000L,
                category = SafetyCategory.MANUAL_CHECK,
                title = if (vi) "Đã kiểm tra đường dẫn dịch vụ công" else "Checked government portal URL",
                statusText = if (vi) "dichvucong.gov.vn · Chưa thấy dấu hiệu giả mạo" else "dichvucong.gov.vn · No known phishing signals",
                isUrgent = false,
                isPositive = false,
                needsAttention = false,
            ),
        )
    }

    val realTimeline = remember(events, requests, activities, vi, historyEnabled) {
        if (!historyEnabled) emptyList() else buildSafetyTimeline(events, requests, activities, vi)
    }
    val timeline = if (state.demoMode) demoTimeline else realTimeline

    val demoCases = remember(vi, todayStart) {
        val baseOpen = AdaptiveVerificationEngine.createCase(
            rawInput = if (vi) "Yêu cầu cập nhật sinh trắc học ngân hàng qua link lạ" else "Bank biometric update via unknown link",
            scenarioOverride = VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
            nowMs = todayStart + 11 * 3600_000L,
            caseId = "demo-case-open",
        ).copy(
            state = VerificationCaseState.CROSS_VERIFY,
            lastSupporterName = "Lan",
            lastSupporterResponseCode = CollaborativeVerification.RESP_HOLD_CALLING_NOW,
        )
        val baseResolved = AdaptiveVerificationEngine.createCase(
            rawInput = if (vi) "Giả danh Minh nhắn số mới nhờ chuyển 15 triệu" else "Impersonated Minh asking 15M transfer from new number",
            scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
            nowMs = todayStart + 9 * 3600_000L,
            caseId = "demo-case-resolved",
        ).copy(
            state = VerificationCaseState.RESOLVED_LIKELY_SCAM,
            lastSupporterName = "Minh",
            lastSupporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
        )
        listOf(baseOpen, baseResolved)
    }
    val effectiveCases = when {
        state.demoMode -> demoCases
        !historyEnabled -> emptyList()
        else -> storedCases
    }
    val openCases = remember(effectiveCases) {
        effectiveCases.filter { AdaptiveVerificationEngine.isCaseOpen(it) }
    }
    val resolvedCases = remember(effectiveCases) {
        effectiveCases.filterNot { AdaptiveVerificationEngine.isCaseOpen(it) }
    }

    var stage by remember { mutableStateOf<ActivityStage>(ActivityStage.Center) }
    var filter by remember { mutableStateOf(CenterFilter.ALL) }

    val subArg = state.args["sub"]
    LaunchedEffect(subArg) {
        if (subArg == "weekly") {
            stage = ActivityStage.WeeklyReport
        }
    }

    LaunchedEffect(stage) {
        state.activitySubFlowActive = stage != ActivityStage.Center
    }
    DisposableEffect(Unit) {
        onDispose { state.activitySubFlowActive = false }
    }

    BackHandler(enabled = stage != ActivityStage.Center) {
        stage = ActivityStage.Center
    }

    val online = if (state.demoMode) true else remember(stage) { isNetworkOnline(ctx) }
    val attentionItems = remember(timeline) { extractAttentionItems(timeline) }
    val weekSummary = remember(timeline, weekStart) { computePeriodSummary(timeline, weekStart, weekStart) }

    Box(Modifier.fillMaxSize().background(Fp.Bg)) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                val forward = targetState != ActivityStage.Center
                if (forward) {
                    (slideInHorizontally(tween(260, easing = WarmEase)) { it / 5 } + fadeIn(tween(220))) togetherWith
                        fadeOut(tween(140))
                } else {
                    fadeIn(tween(200)) togetherWith
                        (slideOutHorizontally(tween(220, easing = WarmEase)) { it / 5 } + fadeOut(tween(140)))
                }
            },
            label = "activityStage",
        ) { cur ->
            when (cur) {
                ActivityStage.Center -> SafetyActivityCenterView(
                    openCases = openCases,
                    resolvedCases = resolvedCases,
                    timeline = timeline,
                    attentionItems = attentionItems,
                    weekSummary = weekSummary,
                    historyEnabled = historyEnabled,
                    demoMode = state.demoMode,
                    online = online,
                    todayStart = todayStart,
                    filter = filter,
                    onSelectFilter = { filter = it },
                    onOpenCase = { vc ->
                        if (state.demoMode) state.go(Screen.Verify)
                        else state.openExistingVerifyCase(vc.caseId)
                    },
                    onOpenWeeklyReport = { stage = ActivityStage.WeeklyReport },
                    onOpenHistoryPrivacy = { stage = ActivityStage.HistoryPrivacy },
                    onOpenItem = { item ->
                        stage = when {
                            item.steps.isNotEmpty() -> ActivityStage.IncidentTimeline(item)
                            item.supportRequest != null -> ActivityStage.SupportDetail(item.supportRequest)
                            else -> ActivityStage.AlertDetail(item)
                        }
                    },
                )

                is ActivityStage.AlertDetail -> AlertDetailView(
                    item = cur.item,
                    onMarkHandled = {
                        if (!state.demoMode && cur.item.sourceActivityId != null) {
                            SupportRequestStore.resolveAttention(cur.item.sourceActivityId)
                        }
                        stage = ActivityStage.Center
                    },
                    onVerify = { state.go(Screen.Verify) },
                    onAskHelp = {
                        state.openSupportPreview(
                            cur.item.title,
                            cur.item.reasons.ifEmpty { listOf(cur.item.statusText) },
                        )
                    },
                    onIncident = { state.go(Screen.Lost) },
                    onBack = { stage = ActivityStage.Center },
                )

                is ActivityStage.SupportDetail -> {
                    val liveReq = requests.firstOrNull { it.id == cur.req.id } ?: cur.req
                    val retryScope = rememberCoroutineScope()
                    val retryOk = tr("Đã gửi lại bản tóm tắt", "Resent help summary")
                    val retryFail = tr("Chưa gửi được — hãy gọi trực tiếp số tin cậy", "Could not send — call trusted number directly")
                    val syncedToast = tr("Đã cập nhật trạng thái từ máy chủ", "Synced from server")
                    val cancelToast = tr("Đã hủy yêu cầu hỗ trợ", "Request cancelled")
                    val escalateOk = tr("Đã chuyển tiếp hỏi chéo sang người dự phòng", "Escalated cross-check to backup supporter")
                    val escalateQueued = tr("Chưa nối được máy chủ — đã xếp hàng chuyển tiếp", "Queued backup escalation")
                    SupportRequestDetailView(
                        req = liveReq,
                        activeLinks = activeLinks,
                        online = online,
                        demoMode = state.demoMode,
                        onRetry = {
                            if (!state.demoMode) {
                                retryScope.launch {
                                    val res = SupportRequestRepository.retry(ctx, liveReq)
                                    state.say(if (res.status == RequestStatus.SENT || res.status == RequestStatus.ACCEPTED) retryOk else retryFail)
                                }
                            }
                            stage = ActivityStage.Center
                        },
                        onSyncStatus = {
                            if (!state.demoMode) {
                                retryScope.launch {
                                    SupportRequestRepository.syncFromBackend()
                                    state.say(syncedToast)
                                }
                            }
                        },
                        onCancel = {
                            if (!state.demoMode) {
                                retryScope.launch {
                                    SupportRequestRepository.cancel(liveReq)
                                    state.say(cancelToast)
                                }
                            }
                            stage = ActivityStage.Center
                        },
                        onEscalate = { fallbackLink ->
                            if (!state.demoMode) {
                                retryScope.launch {
                                    val nextReq = SupportRequestRepository.escalateToFallback(
                                        context = ctx,
                                        original = liveReq,
                                        fallbackLink = fallbackLink,
                                    )
                                    val ok = nextReq.status == RequestStatus.SENT || nextReq.status == RequestStatus.ACKNOWLEDGED
                                    state.say(if (ok) escalateOk else escalateQueued)
                                    stage = ActivityStage.SupportDetail(nextReq)
                                }
                            }
                        },
                        onVerify = { state.go(Screen.Verify) },
                        onIncident = { state.go(Screen.Lost) },
                        onBack = { stage = ActivityStage.Center },
                    )
                }

                is ActivityStage.IncidentTimeline -> IncidentTimelineView(
                    item = cur.item,
                    onVerify = { state.go(Screen.Verify) },
                    onAskHelp = {
                        state.openSupportPreview(
                            cur.item.title,
                            cur.item.reasons.ifEmpty { listOf(cur.item.statusText) },
                        )
                    },
                    onIncident = { state.go(Screen.Lost) },
                    onBack = { stage = ActivityStage.Center },
                )

                ActivityStage.WeeklyReport -> WeeklyReportView(
                    timeline = timeline,
                    now = now,
                    weekStart = weekStart,
                    onOpenPrivacySettings = { stage = ActivityStage.HistoryPrivacy },
                    onBack = { stage = ActivityStage.Center },
                )

                ActivityStage.HistoryPrivacy -> {
                    val clearedMsg = tr("Đã xóa lịch sử trên thiết bị này", "Cleared local history")
                    val clearedOutboxMsg = tr("Đã dọn hàng đợi gửi lại", "Cleared pending send queue")
                    val clearedTempMsg = tr("Đã xóa bộ nhớ tạm & bản nháp", "Cleared temporary drafts & cache")
                    HistoryPrivacySettingsView(
                        historyEnabled = historyEnabled,
                        totalStoredCount = events.size + requests.size + activities.size,
                        pendingOutboxCount = outboxEntries.size,
                        pendingAlertCount = pendingAlertCount,
                        hasTempData = state.hasPendingShare || state.checkDraft.isNotBlank(),
                        demoMode = state.demoMode,
                        onToggleHistory = { enabled ->
                            if (!state.demoMode) SupportRequestStore.setHistoryEnabled(enabled)
                        },
                        onClearAll = {
                            if (!state.demoMode) {
                                SupportRequestStore.clearLocalHistory()
                                VerificationCaseStore.clearAll()
                                EventBus.clearAll()
                            }
                            state.say(clearedMsg)
                        },
                        onClearOutbox = {
                            if (!state.demoMode) {
                                SupportOutbox.clear()
                                AlertSender.clearQueue()
                                queueRefreshTick++
                            }
                            state.say(clearedOutboxMsg)
                        },
                        onClearTemp = {
                            clearTemporaryData(ctx, state)
                            queueRefreshTick++
                            state.say(clearedTempMsg)
                        },
                        onOpenPrivacyDoc = { state.go(Screen.Privacy) },
                        onBack = { stage = ActivityStage.Center },
                    )
                }
            }
        }
    }
}

/* ======================= SCREEN 1: SAFETY ACTIVITY CENTER ======================= */

@Composable
private fun SafetyActivityCenterView(
    openCases: List<VerificationCase>,
    resolvedCases: List<VerificationCase>,
    timeline: List<SafetyTimelineItem>,
    attentionItems: List<SafetyTimelineItem>,
    weekSummary: PeriodSummary,
    historyEnabled: Boolean,
    demoMode: Boolean,
    online: Boolean,
    todayStart: Long,
    filter: CenterFilter,
    onSelectFilter: (CenterFilter) -> Unit,
    onOpenCase: (VerificationCase) -> Unit,
    onOpenWeeklyReport: () -> Unit,
    onOpenHistoryPrivacy: () -> Unit,
    onOpenItem: (SafetyTimelineItem) -> Unit,
) {
    val vi = LocalLang.current == Lang.VI
    val hasChecks = timeline.any { it.category == SafetyCategory.MANUAL_CHECK || it.category == SafetyCategory.FAMILY_VERIFICATION }

    val filtered = remember(timeline, filter) {
        when (filter) {
            CenterFilter.ALL -> timeline
            CenterFilter.ALERTS -> timeline.filter { it.category == SafetyCategory.SCAM_ALERT || it.category == SafetyCategory.PROTECTION_ACTION || it.category == SafetyCategory.PROTECTION_SETTINGS }
            CenterFilter.REQUESTS -> timeline.filter { it.category == SafetyCategory.SUPPORT_REQUEST || it.supportRequest != null }
            CenterFilter.CHECKS -> timeline.filter { it.category == SafetyCategory.MANUAL_CHECK || it.category == SafetyCategory.FAMILY_VERIFICATION }
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { dayStartFor(it.time) } }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        TabHeader(
            title = tr("Hoạt động", "Activity"),
            trailingLabel = tr("Báo cáo", "Report"),
            trailingIcon = FpIcons.Chart,
            onTrailingClick = onOpenWeeklyReport,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))

            if (!online && !demoMode) {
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
                        tr("Đang mất Internet — các yêu cầu gửi nhờ hỗ trợ mới sẽ tạm chờ kết nối.", "Offline — new help requests will pause until connected."),
                        style = FpType.Small,
                        color = Fp.Warn,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            if (!historyEnabled && !demoMode) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Fp.Paper)
                        .padding(20.dp),
                ) {
                    Icon(FpIcons.EyeOff, null, tint = Fp.Ink2, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Đang tắt lưu lịch sử trên máy", "Local history saving is off"), style = FpType.Title, color = Fp.Ink)
                    Text(
                        tr("Theo cài đặt riêng tư của bạn, các lượt kiểm tra và sự kiện mới sẽ không lưu tại đây.", "Based on your privacy choice, new checks and alerts are not stored here."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                    )
                    FpButton(
                        text = tr("Quản lý lịch sử & quyền riêng tư", "Manage history & privacy"),
                        onClick = onOpenHistoryPrivacy,
                        tone = Tone.Outline,
                    )
                }
                Spacer(Modifier.height(BottomNavSpace + 18.dp))
                return@Column
            }

            // 1. Đang xử lý (gộp các tình huống mở & yêu cầu hỗ trợ cần chú ý — ẩn khi trống)
            if (openCases.isNotEmpty() || attentionItems.isNotEmpty()) {
                WarmReveal(delayMillis = 0) {
                    Column {
                        Text(
                            tr("Đang xử lý", "In progress"),
                            style = FpType.Section,
                            color = Fp.Ink,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            openCases.take(3).forEach { vc ->
                                VerificationSessionRowCard(
                                    vc = vc,
                                    isOpen = true,
                                    vi = vi,
                                    onClick = { onOpenCase(vc) },
                                )
                            }
                            attentionItems.take(2).forEach { att ->
                                val bg = if (att.isUrgent) Fp.DangerTint else Fp.WarnTint
                                val tint = if (att.isUrgent) Fp.Danger else Fp.Warn
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(bg)
                                        .warmPress(onClick = { onOpenItem(att) })
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(FpIcons.Alert, null, tint = tint, modifier = Modifier.size(21.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(att.title, style = FpType.Body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold), color = Fp.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(att.statusText, style = FpType.Small, color = tint, modifier = Modifier.padding(top = 2.dp))
                                    }
                                    Text(
                                        if (att.supportRequest != null) tr("Thử lại", "Retry") else tr("Xem", "Review"),
                                        style = FpType.Small.copy(fontWeight = FontWeight.SemiBold),
                                        color = tint,
                                    )
                                    Icon(FpIcons.Chevron, null, tint = tint, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }

            // 2. Lịch sử thống nhất (chỉ 3 bộ lọc đơn giản; Báo cáo tuần ở nút góc phải)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CenterFilterChip(tr("Tất cả", "All"), filter == CenterFilter.ALL) { onSelectFilter(CenterFilter.ALL) }
                CenterFilterChip(tr("Cảnh báo", "Alerts"), filter == CenterFilter.ALERTS) { onSelectFilter(CenterFilter.ALERTS) }
                CenterFilterChip(tr("Hỗ trợ", "Support"), filter == CenterFilter.REQUESTS) { onSelectFilter(CenterFilter.REQUESTS) }
            }

            // Timeline theo ngày
            if (grouped.isEmpty()) {
                Spacer(Modifier.height(20.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Fp.Paper)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(FpIcons.ListLog, null, tint = Fp.Ink3, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Chưa có hoạt động nào", "No activity yet"), style = FpType.Title, color = Fp.Ink)
                    Text(
                        tr("Các cảnh báo, lượt kiểm tra và yêu cầu hỗ trợ sẽ hiển thị theo ngày tại đây.", "Alerts, checks, and family help requests appear by day here."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            } else {
                grouped.forEach { (dayStart, dayItems) ->
                    Spacer(Modifier.height(20.dp))
                    Text(formatDayTitle(dayStart, todayStart, vi), style = FpType.Section, color = Fp.Ink)
                    Spacer(Modifier.height(10.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Fp.Paper),
                    ) {
                        dayItems.forEachIndexed { idx, item ->
                            TimelineItemRow(item = item, onClick = { onOpenItem(item) })
                            if (idx < dayItems.lastIndex) Divider(start = 66.dp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Divider()
            EditorialRow(
                title = tr("Quản lý lịch sử & quyền riêng tư", "History & privacy settings"),
                sub = tr("Bật tắt lưu lịch sử hoặc xóa dữ liệu trên máy", "Toggle local history or clear saved records"),
                icon = FpIcons.Lock,
                divider = false,
                onClick = onOpenHistoryPrivacy,
            )
            Spacer(Modifier.height(BottomNavSpace + 18.dp))
        }
    }
}

@Composable
private fun VerificationSessionRowCard(
    vc: VerificationCase,
    isOpen: Boolean,
    vi: Boolean,
    onClick: () -> Unit,
) {
    val (bg, accent, statusLabel) = when (vc.state) {
        VerificationCaseState.RESOLVED_LIKELY_SCAM,
        VerificationCaseState.INCIDENT_ESCALATED -> Triple(
            Fp.DangerTint,
            Fp.Danger,
            if (vi) "Phát hiện giả mạo · Đã dừng" else "Likely scam · Stopped",
        )
        VerificationCaseState.RESOLVED_USER_CONFIRMED_STOP -> Triple(
            Fp.SageSoft,
            Fp.BrandDark,
            if (vi) "Đã tạm dừng an toàn" else "Paused safely",
        )
        VerificationCaseState.RESOLVED_USER_PROCEEDING_AFTER_CHECK -> Triple(
            Fp.SageSoft,
            Fp.Brand,
            if (vi) "Đã đối chiếu đủ" else "Checks completed",
        )
        else -> Triple(
            Fp.WarnTint,
            Fp.Warn,
            if (vc.lastSupporterName != null) {
                if (vi) "Chờ xử lý · ${vc.lastSupporterName} đã phản hồi" else "Pending · ${vc.lastSupporterName} replied"
            } else if (vc.state == VerificationCaseState.CROSS_VERIFY) {
                if (vi) "Đang chờ xác minh chéo" else "Awaiting cross-check"
            } else {
                if (vi) "Chưa hoàn tất" else "In progress"
            },
        )
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (isOpen) bg else Fp.Paper)
            .warmPress(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (isOpen) Fp.Paper else bg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isOpen) FpIcons.Clock else FpIcons.ShieldOk,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                vc.summary,
                style = FpType.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                color = Fp.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$statusLabel · ${formatTimeHHmm(vc.updatedAt)}",
                style = FpType.Small.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            if (isOpen) tr("Tiếp tục", "Resume") else tr("Xem", "View"),
            style = FpType.Small.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
        )
        Icon(FpIcons.Chevron, null, tint = accent, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun TimelineItemRow(item: SafetyTimelineItem, onClick: () -> Unit) {
    val (icon, medBg, medTint) = when (item.category) {
        SafetyCategory.SCAM_ALERT -> Triple(
            FpIcons.Alert,
            if (item.isUrgent) Fp.DangerTint else Fp.SageSoft,
            if (item.isUrgent) Fp.Danger else Fp.Brand,
        )
        SafetyCategory.PROTECTION_ACTION -> Triple(FpIcons.ShieldOk, Fp.SageSoft, Fp.Brand)
        SafetyCategory.MANUAL_CHECK -> Triple(FpIcons.ScanText, Fp.BgDeep.copy(alpha = 0.7f), Fp.Brand)
        SafetyCategory.FAMILY_VERIFICATION -> Triple(FpIcons.UserCheck, Fp.SageSoft, Fp.Brand)
        SafetyCategory.SUPPORT_REQUEST -> Triple(
            FpIcons.Send,
            if (item.isUrgent) Fp.DangerTint else if (item.isPositive) Fp.SageSoft else Fp.WarnTint,
            if (item.isUrgent) Fp.Danger else if (item.isPositive) Fp.Brand else Fp.Warn,
        )
        SafetyCategory.PROTECTION_SETTINGS -> Triple(FpIcons.Sliders, Fp.WarnTint, Fp.Warn)
    }

    val statusColor = when {
        item.isUrgent -> Fp.Danger
        item.isPositive -> Fp.Brand
        else -> Fp.Ink2
    }

    Row(
        Modifier
            .fillMaxWidth()
            .warmPress(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(medBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = medTint, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = FpType.Body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Medium),
                color = Fp.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.statusText,
                style = FpType.Small,
                color = statusColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                formatTimeHHmm(item.time),
                style = FpType.Small.copy(fontSize = 12.5.sp, fontFeatureSettings = "tnum"),
                color = Fp.Ink3,
            )
            Icon(FpIcons.Chevron, null, tint = Fp.Ink3, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun CenterFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Fp.Brand else Fp.Paper, tween(180), label = "actChipBg")
    val fg by animateColorAsState(if (selected) Fp.White else Fp.Ink, tween(180), label = "actChipFg")
    Box(
        Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(CircleShape)
            .background(bg)
            .warmPress(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = fg)
    }
}

/* ======================= SCREEN 2: ALERT DETAIL ======================= */

@Composable
private fun AlertDetailView(
    item: SafetyTimelineItem,
    onMarkHandled: () -> Unit,
    onVerify: () -> Unit,
    onAskHelp: () -> Unit,
    onIncident: () -> Unit,
    onBack: () -> Unit,
) {
    val vi = LocalLang.current == Lang.VI
    val categoryName = when (item.category) {
        SafetyCategory.SCAM_ALERT -> if (vi) "Cảnh báo dấu hiệu rủi ro" else "Risk alert"
        SafetyCategory.PROTECTION_ACTION -> if (vi) "Hành động bảo vệ trên máy" else "On-device protection action"
        SafetyCategory.MANUAL_CHECK -> if (vi) "Kết quả kiểm tra nội dung" else "Manual scam check"
        SafetyCategory.FAMILY_VERIFICATION -> if (vi) "Xác minh gia đình" else "Family verification"
        SafetyCategory.SUPPORT_REQUEST -> if (vi) "Yêu cầu hỗ trợ" else "Support request"
        SafetyCategory.PROTECTION_SETTINGS -> if (vi) "Thiết lập bảo vệ" else "Protection setting"
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Chi tiết sự kiện", "Event detail"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (item.isUrgent) Fp.DangerTint else Fp.Paper)
                    .padding(20.dp),
            ) {
                Text(categoryName, style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = if (item.isUrgent) Fp.Danger else Fp.Brand)
                Spacer(Modifier.height(6.dp))
                Text(item.title, style = FpType.Headline, color = Fp.Ink)
                Text(
                    "${formatTimeHHmm(item.time)} · ${item.statusText}",
                    style = FpType.Label,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            if (item.reasons.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text(tr("Dấu hiệu chính được ghi nhận", "Key signs recorded"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 10.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.Paper)
                        .padding(horizontal = 16.dp),
                ) {
                    item.reasons.take(3).forEachIndexed { idx, r ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("${idx + 1}.", style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = if (item.isUrgent) Fp.Danger else Fp.Brand)
                            Text(r, style = FpType.Body, color = Fp.Ink, modifier = Modifier.weight(1f))
                        }
                        if (idx < item.reasons.take(3).lastIndex) Divider()
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("Bước tiếp theo", "Next steps"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 10.dp))
            FpButton(
                text = tr("Xác minh người thân", "Verify with saved family"),
                onClick = onVerify,
                tone = if (item.isUrgent) Tone.Danger else Tone.Primary,
                icon = FpIcons.Phone,
                big = true,
            )
            Spacer(Modifier.height(10.dp))
            FpButton(
                text = tr("Gửi nhờ người thân xem", "Send for family review"),
                onClick = onAskHelp,
                tone = Tone.Outline,
                icon = FpIcons.Send,
            )
            if (item.needsAttention) {
                Spacer(Modifier.height(10.dp))
                FpButton(
                    text = tr("Đánh dấu đã kiểm tra xong", "Mark as reviewed"),
                    onClick = onMarkHandled,
                    tone = Tone.Neutral,
                    icon = FpIcons.Check,
                )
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
                    title = tr("Đã lỡ chuyển tiền hoặc cài app lạ?", "Already transferred or installed an app?"),
                    icon = FpIcons.Alert,
                    iconTint = Fp.Danger,
                    divider = false,
                    onClick = onIncident,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SCREEN 3: SUPPORT REQUEST DETAIL ======================= */

@Composable
private fun SupportRequestDetailView(
    req: SupportRequest,
    activeLinks: List<SupporterLinkDto> = emptyList(),
    online: Boolean,
    demoMode: Boolean,
    onRetry: () -> Unit,
    onSyncStatus: () -> Unit = {},
    onCancel: () -> Unit = {},
    onEscalate: (SupporterLinkDto) -> Unit = {},
    onVerify: () -> Unit,
    onIncident: () -> Unit,
    onBack: () -> Unit,
) {
    val vi = LocalLang.current == Lang.VI
    val respLabel = supporterResponseLabel(req.supporterResponseCode, vi)
    val respGuidance = supporterResponseGuidance(req.supporterResponseCode, vi)
    val alternativeLinks = activeLinks.filter {
        it.status == "ACTIVE" && it.linkId != req.recipientLinkId
    }
    val backupLink = req.fallbackLinkId?.let { fid -> alternativeLinks.firstOrNull { it.linkId == fid } }
        ?: alternativeLinks.firstOrNull()
    val canEscalate = !demoMode &&
        backupLink != null &&
        CollaborativeVerification.canEscalateToFallback(req, activeLinks)
    val tone = if (respLabel != null) supporterResponseTone(req.supporterResponseCode) else requestStatusTone(req.status)
    val (_, fg) = toneColors(tone)
    val cardBg = when {
        req.supporterResponseCode == CollaborativeVerification.RESP_CONFIRMED_FAKE -> Fp.DangerTint
        req.status == RequestStatus.ACKNOWLEDGED && req.supporterResponseCode != CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT -> Fp.SageSoft
        req.status in setOf(RequestStatus.FAILED, RequestStatus.RETRYABLE_FAILED, RequestStatus.EXPIRED) -> Fp.DangerTint
        req.status in setOf(RequestStatus.CANCELLED, RequestStatus.CANCEL_PENDING) -> Fp.BgDeep
        else -> Fp.WarnTint
    }
    val statusExplanation = when {
        respGuidance != null -> respGuidance
        req.status == RequestStatus.DRAFT -> tr("Bản nháp chưa gửi lên máy chủ.", "Draft not yet submitted.")
        req.status == RequestStatus.QUEUED -> tr("Đang xếp hàng gửi lại tự động khi kết nối ổn định.", "Queued for automatic retry when online.")
        req.status == RequestStatus.ACCEPTED -> tr("Máy chủ đã tiếp nhận yêu cầu và chuẩn bị gửi tới Telegram người thân.", "Server accepted request and queued Telegram delivery.")
        req.status == RequestStatus.SENDING -> tr("Đang gửi tới Telegram của ${req.recipientName}…", "Sending to ${req.recipientName} on Telegram…")
        req.status == RequestStatus.SENT -> tr("Đã gửi đi — nhưng chưa có xác nhận người thân đã đọc. Nếu đang cần gấp, hãy gọi trực tiếp số đã lưu.", "Sent — not yet confirmed viewed. Call your saved number if urgent.")
        req.status == RequestStatus.ACKNOWLEDGED -> tr("Người thân đã xác nhận đã xem thẻ. Tuy nhiên, việc đã xem chưa đồng nghĩa sự cố đã được giải quyết xong.", "Supporter confirmed reading this card. Viewing alone does not mean the issue is resolved.")
        req.status == RequestStatus.RETRYABLE_FAILED -> tr("Kết nối Telegram gián đoạn tạm thời. Bạn có thể thử gửi lại hoặc gọi trực tiếp số tin cậy.", "Temporary Telegram delivery error. You can retry or call a trusted number directly.")
        req.status == RequestStatus.DELIVERY_UNKNOWN -> tr("Quá thời gian chờ phản hồi từ Telegram nên chưa xác định tin đã tới hay chưa. Hãy kiểm tra trạng thái mới nhất hoặc gọi trực tiếp — không tự gửi lặp mù.", "Timed out waiting for Telegram confirmation; delivery state is unknown. Refresh status or call directly instead of blind resend.")
        req.status == RequestStatus.CANCEL_PENDING -> tr("Đang đồng bộ lệnh hủy lên máy chủ. Nếu tin nhắn Telegram đã giao trước đó, hệ thống không thể tự thu hồi.", "Cancellation is pending server sync. Messages already delivered to Telegram cannot be recalled.")
        req.status == RequestStatus.FAILED -> tr(
            if (!online && !demoMode) "Chưa gửi được do mất kết nối Internet hoặc máy chủ từ chối. Bạn có thể gọi số đã lưu ngay bây giờ."
            else "Gửi không thành công. Hãy thử gửi lại hoặc gọi trực tiếp cho người thân.",
            "Failed to send. Retry or call your saved contact directly.",
        )
        req.status == RequestStatus.EXPIRED -> tr("Yêu cầu đã hết hạn phản hồi. Hãy gửi yêu cầu mới hoặc gọi trực tiếp số tin cậy.", "Request expired without confirmation. Send a new one or call directly.")
        else -> tr("Yêu cầu hỗ trợ đã được hủy. Lưu ý: nếu tin Telegram đã được giao trước lúc hủy, người nhận vẫn có thể thấy tin cũ.", "Support request cancelled. Note: previously delivered Telegram messages cannot be recalled.")
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Theo dõi nhờ hỗ trợ", "Help request status"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardBg)
                    .padding(18.dp),
            ) {
                Text(respLabel ?: requestStatusLabel(req.status, vi), style = FpType.Title, color = fg)
                Text(statusExplanation, style = FpType.Small, color = Fp.Ink, modifier = Modifier.padding(top = 6.dp))
                if (!req.supporterNote.isNullOrBlank()) {
                    Text("“${req.supporterNote}”", style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 6.dp))
                }
            }

            Spacer(Modifier.height(18.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Người nhận", "Recipient"),
                    sub = if (req.recipientRelation.isNotBlank()) "${req.recipientName} · ${req.recipientRelation}" else req.recipientName,
                )
                EditorialRow(title = tr("Tình huống", "Situation"), sub = req.situation)
                if (req.verificationDimensions.isNotEmpty()) {
                    EditorialRow(
                        title = tr("Hạng mục cần kiểm chứng", "Verification scope"),
                        sub = req.verificationDimensions.joinToString(" · ") { verificationDimensionLabel(it, vi) },
                    )
                }
                EditorialRow(title = tr("Thời điểm gửi", "Sent time"), sub = formatTimeHHmm(req.createdAt))
                if (req.acknowledgedAt != null || req.supporterRespondedAt != null) {
                    EditorialRow(
                        title = tr("Thời điểm phản hồi", "Responded at"),
                        sub = formatTimeHHmm(req.supporterRespondedAt ?: req.acknowledgedAt ?: req.createdAt),
                        divider = req.reasons.isNotEmpty(),
                    )
                }
                if (req.reasons.isNotEmpty()) {
                    EditorialRow(title = tr("Dấu hiệu đã gửi", "Shared clues"), sub = req.reasons.joinToString("\n"), divider = false)
                }
            }

            Spacer(Modifier.height(20.dp))
            if (canEscalate && backupLink != null) {
                FpButton(
                    text = tr("Hỏi chéo thêm với ${backupLink.childName}", "Escalate cross-check to ${backupLink.childName}"),
                    onClick = { onEscalate(backupLink) },
                    tone = Tone.Outline,
                    icon = FpIcons.Users,
                )
                Spacer(Modifier.height(10.dp))
            }
            if (req.status == RequestStatus.FAILED || req.status == RequestStatus.RETRYABLE_FAILED || req.status == RequestStatus.QUEUED) {
                FpButton(
                    text = tr("Gửi lại yêu cầu", "Resend request"),
                    onClick = onRetry,
                    icon = FpIcons.Send,
                    big = true,
                )
                Spacer(Modifier.height(10.dp))
            } else if (req.status in setOf(RequestStatus.SENT, RequestStatus.ACCEPTED, RequestStatus.SENDING, RequestStatus.DELIVERY_UNKNOWN, RequestStatus.CANCEL_PENDING) && !demoMode) {
                FpButton(
                    text = tr("Kiểm tra xác nhận từ máy chủ", "Refresh status from server"),
                    onClick = onSyncStatus,
                    tone = Tone.Outline,
                    icon = FpIcons.RefreshCw,
                )
                Spacer(Modifier.height(10.dp))
            }
            FpButton(
                text = tr("Gọi qua số tin cậy đã lưu", "Call saved trusted number"),
                onClick = onVerify,
                tone = if (req.status == RequestStatus.FAILED || req.status == RequestStatus.EXPIRED || req.status == RequestStatus.CANCELLED) Tone.Outline else Tone.Primary,
                icon = FpIcons.Phone,
                big = req.status != RequestStatus.FAILED && req.status != RequestStatus.EXPIRED && req.status != RequestStatus.CANCELLED,
            )
            if (!SupportRequestStateMachine.isTerminal(req.status) && !demoMode) {
                Spacer(Modifier.height(10.dp))
                FpButton(
                    text = tr("Hủy yêu cầu", "Cancel request"),
                    onClick = onCancel,
                    tone = Tone.Neutral,
                )
            }
            Spacer(Modifier.height(10.dp))
            FpButton(
                text = tr("Hướng dẫn xử lý sự cố", "Incident guidance"),
                onClick = onIncident,
                tone = Tone.Outline,
                icon = FpIcons.Alert,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SCREEN 4: INCIDENT TIMELINE ======================= */

@Composable
private fun IncidentTimelineView(
    item: SafetyTimelineItem,
    onVerify: () -> Unit,
    onAskHelp: () -> Unit,
    onIncident: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Diễn biến tình huống", "Incident timeline"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Fp.Paper)
                    .padding(18.dp),
            ) {
                Text(item.title, style = FpType.Headline, color = Fp.Ink)
                Text(item.statusText, style = FpType.Label.copy(fontWeight = FontWeight.Medium), color = Fp.Brand, modifier = Modifier.padding(top = 4.dp))
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("Các bước đã diễn ra", "Recorded sequence"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 12.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                item.steps.forEachIndexed { idx, step ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(24.dp)) {
                            Spacer(Modifier.height(4.dp))
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (step.positive) Fp.Brand else Fp.Ink3),
                            )
                            if (idx < item.steps.lastIndex) {
                                Box(
                                    Modifier
                                        .width(2.dp)
                                        .height(46.dp)
                                        .background(Fp.LineStrong),
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).padding(bottom = if (idx < item.steps.lastIndex) 16.dp else 2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(step.label, style = FpType.Body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Medium), color = Fp.Ink, modifier = Modifier.weight(1f))
                                Text(formatTimeHHmm(step.time), style = FpType.Small.copy(fontFeatureSettings = "tnum"), color = Fp.Ink3)
                            }
                            if (step.detail.isNotBlank()) {
                                Text(step.detail, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            FpButton(text = tr("Gọi xác minh lại người thân", "Call saved relative"), onClick = onVerify, icon = FpIcons.Phone, big = true)
            Spacer(Modifier.height(10.dp))
            FpButton(text = tr("Gửi cập nhật nhờ hỗ trợ", "Send update for review"), onClick = onAskHelp, tone = Tone.Outline, icon = FpIcons.Send)
            Spacer(Modifier.height(10.dp))
            FpButton(text = tr("Mở hướng dẫn xử lý sự cố", "Open incident help"), onClick = onIncident, tone = Tone.DangerOutline, icon = FpIcons.Alert)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SCREEN 5: WEEKLY REPORT ======================= */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeeklyReportView(
    timeline: List<SafetyTimelineItem>,
    now: Long,
    weekStart: Long,
    onOpenPrivacySettings: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val vi = LocalLang.current == Lang.VI
    var use30Days by remember { mutableStateOf(false) }
    var sharePreviewOpen by remember { mutableStateOf(false) }
    var exportOptions by remember { mutableStateOf(SelectiveExportOptions()) }

    val since = if (use30Days) now - 30L * 86_400_000L else weekStart
    val summary = remember(timeline, since, weekStart) { computePeriodSummary(timeline, since, weekStart) }
    val fourWeekCounts = remember(timeline, now) { computeFourWeekBuckets(timeline, now) }
    val dayNames = if (vi) listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN") else listOf("M", "T", "W", "T", "F", "S", "S")
    val weekNames = if (vi) listOf("Tuần -3", "Tuần -2", "Tuần -1", "Tuần này") else listOf("Wk -3", "Wk -2", "Wk -1", "This wk")
    val chartCounts = if (use30Days) fourWeekCounts else summary.dayCounts
    val chartLabels = if (use30Days) weekNames else dayNames
    val maxBar = chartCounts.maxOrNull()?.coerceAtLeast(1) ?: 1

    val reportText = remember(summary, timeline, since, use30Days, exportOptions, vi) {
        buildSelectiveExportText(
            summary = summary,
            items = timeline,
            sinceMillis = since,
            use30Days = use30Days,
            options = exportOptions,
            vi = vi,
        )
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Báo cáo hoạt động", "Activity report"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CenterFilterChip(tr("Tuần này", "This week"), !use30Days) { use30Days = false }
                CenterFilterChip(tr("30 ngày qua", "Last 30 days"), use30Days) { use30Days = true }
            }

            Spacer(Modifier.height(16.dp))
            // Minimal 7-day activity chart
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Fp.Paper)
                    .padding(18.dp),
            ) {
                Text(
                    if (use30Days) tr("Nhịp độ 4 tuần gần đây", "4-week activity breakdown")
                    else tr("Nhịp độ hoạt động theo ngày", "Daily activity breakdown"),
                    style = FpType.Section,
                    color = Fp.Ink,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().height(92.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    chartCounts.forEachIndexed { idx, count ->
                        val frac = count.toFloat() / maxBar.toFloat()
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Text(
                                if (count > 0) count.toString() else "",
                                style = FpType.Small.copy(fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
                                color = Fp.Brand,
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                Modifier
                                    .width(if (use30Days) 28.dp else 18.dp)
                                    .height((10 + 48 * frac).dp)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(if (count > 0) Fp.Brand else Fp.BgDeep),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(chartLabels[idx], style = FpType.Small.copy(fontSize = 12.sp), color = Fp.Ink2)
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(tr("Tổng hợp theo nhóm", "Category totals"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(title = tr("Lượt kiểm tra thủ công", "Manual checks"), sub = summary.checks.toString(), icon = FpIcons.ScanText)
                EditorialRow(title = tr("Cảnh báo dấu hiệu rủi ro", "Risk alerts recorded"), sub = summary.alerts.toString(), icon = FpIcons.Alert, iconTint = Fp.Warn)
                EditorialRow(title = tr("Hoạt động bảo vệ trên máy", "Protection actions"), sub = summary.protectionActions.toString(), icon = FpIcons.ShieldOk)
                EditorialRow(title = tr("Yêu cầu nhờ người thân xem", "Family help requests"), sub = summary.supportRequests.toString(), icon = FpIcons.Send)
                EditorialRow(title = tr("Phản hồi đã xác nhận xem", "Confirmed family reviews"), sub = summary.familyReplies.toString(), icon = FpIcons.UserCheck, divider = false)
            }

            Spacer(Modifier.height(14.dp))
            Text(
                tr("Số liệu phản ánh các sự kiện được phép lưu trên máy này, không thay thế cảnh giác cá nhân và không khẳng định an toàn tuyệt đối.", "Counts reflect permitted local events only and never claim guaranteed safety."),
                style = FpType.Small,
                color = Fp.Ink2,
            )

            Spacer(Modifier.height(18.dp))
            FpButton(
                text = tr("Xem trước & chia sẻ báo cáo", "Preview & share report"),
                onClick = { sharePreviewOpen = true },
                icon = FpIcons.Send,
                big = true,
            )
            Spacer(Modifier.height(10.dp))
            FpButton(
                text = tr("Quản lý lưu lịch sử", "History & privacy settings"),
                onClick = onOpenPrivacySettings,
                tone = Tone.Outline,
                icon = FpIcons.Lock,
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    if (sharePreviewOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sharePreviewOpen = false },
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
                Text(tr("Chọn mục muốn xuất & chia sẻ", "Choose sections to export"), style = FpType.Headline, color = Fp.Ink)
                Spacer(Modifier.height(8.dp))
                ExportCheckToggle(
                    label = tr("Tổng hợp số liệu theo nhóm", "Category totals summary"),
                    checked = exportOptions.includeSummary,
                    onCheckedChange = { exportOptions = exportOptions.copy(includeSummary = it) },
                )
                ExportCheckToggle(
                    label = tr("Danh sách cảnh báo & hành động bảo vệ", "Risk alerts & protection actions"),
                    checked = exportOptions.includeAlerts,
                    onCheckedChange = { exportOptions = exportOptions.copy(includeAlerts = it) },
                )
                ExportCheckToggle(
                    label = tr("Yêu cầu nhờ người thân hỗ trợ", "Family help requests"),
                    checked = exportOptions.includeSupportRequests,
                    onCheckedChange = { exportOptions = exportOptions.copy(includeSupportRequests = it) },
                )
                ExportCheckToggle(
                    label = tr("Lịch sử tự kiểm tra & xác minh", "Manual checks & verification"),
                    checked = exportOptions.includeManualChecks,
                    onCheckedChange = { exportOptions = exportOptions.copy(includeManualChecks = it) },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    reportText,
                    style = FpType.Small,
                    color = Fp.Ink,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(16.dp))
                        .background(Fp.Paper)
                        .padding(14.dp),
                )
                Spacer(Modifier.height(16.dp))
                FpButton(
                    text = tr("Chia sẻ bản tóm tắt", "Share summary"),
                    onClick = {
                        sharePreviewOpen = false
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, reportText)
                        }
                        runCatching {
                            ctx.startActivity(Intent.createChooser(sendIntent, trTextAct("Chia sẻ báo cáo FamilyProtect", "Share FamilyProtect report", vi)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    icon = FpIcons.Send,
                )
            }
        }
    }
}

@Composable
private fun ExportCheckToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .warmPress(onClick = { onCheckedChange(!checked) })
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = Fp.Brand),
        )
        Text(label, style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = Fp.Ink)
    }
}

/* ======================= SCREEN 6: HISTORY & PRIVACY SETTINGS ======================= */

@Composable
private fun HistoryPrivacySettingsView(
    historyEnabled: Boolean,
    totalStoredCount: Int,
    pendingOutboxCount: Int,
    pendingAlertCount: Int,
    hasTempData: Boolean,
    demoMode: Boolean,
    onToggleHistory: (Boolean) -> Unit,
    onClearAll: () -> Unit,
    onClearOutbox: () -> Unit,
    onClearTemp: () -> Unit,
    onOpenPrivacyDoc: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    var confirmOutbox by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Lịch sử & Quyền riêng tư", "History & Privacy"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Lưu lịch sử hoạt động trên máy", "Save activity history locally"), style = FpType.Body.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                        Text(
                            tr("Cho phép xem lại cảnh báo, lượt kiểm tra và trạng thái yêu cầu hỗ trợ.", "Keeps risk alerts, check summaries, and help requests on this phone."),
                            style = FpType.Small,
                            color = Fp.Ink2,
                        )
                    }
                    Switch(
                        checked = historyEnabled,
                        onCheckedChange = onToggleHistory,
                        colors = SwitchDefaults.colors(checkedThumbColor = Fp.White, checkedTrackColor = Fp.Brand),
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("Dữ liệu KHÔNG bao giờ được lưu vào lịch sử", "Data NEVER stored in history"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(title = tr("Nguyên văn tin nhắn SMS, Zalo hay ảnh chụp", "Raw SMS, chat text, or screenshots"), icon = FpIcons.EyeOff)
                EditorialRow(title = tr("Mã OTP, mật khẩu hay số tài khoản", "OTP codes, passwords, or bank numbers"), icon = FpIcons.Lock)
                EditorialRow(title = tr("Đường dẫn đầy đủ hay lịch sử duyệt web", "Full URLs or browsing history"), icon = FpIcons.Unlink, divider = false)
            }

            Spacer(Modifier.height(20.dp))
            Text(tr("Hàng đợi gửi & dữ liệu tạm (tách riêng khỏi lịch sử)", "Outbox & temporary data (separate from history)"), style = FpType.Section, color = Fp.Ink, modifier = Modifier.padding(bottom = 10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                val totalQueued = pendingOutboxCount + pendingAlertCount
                EditorialRow(
                    title = tr("Hàng đợi gửi lại (Outbox)", "Retry send queue (Outbox)"),
                    sub = if (totalQueued > 0) {
                        tr("$pendingOutboxCount thẻ hỗ trợ · $pendingAlertCount cảnh báo chờ mạng", "$pendingOutboxCount help card(s) · $pendingAlertCount queued alert(s)")
                    } else {
                        tr("Trống — không có mục nào chờ gửi", "Empty — nothing waiting to retry")
                    },
                    icon = FpIcons.Clock,
                    onClick = if (totalQueued > 0) {
                        { confirmOutbox = true }
                    } else {
                        null
                    },
                )
                EditorialRow(
                    title = tr("Dọn bản nháp & bộ nhớ tạm", "Clear drafts & temporary cache"),
                    sub = if (hasTempData) {
                        tr("Đang giữ nháp kiểm tra hoặc nội dung chia sẻ tạm", "Holds current check draft or pending share")
                    } else {
                        tr("Chỉ xóa file tạm & nháp — giữ nguyên lịch sử và gia đình", "Clears cache & drafts without touching history or contacts")
                    },
                    icon = FpIcons.RefreshCw,
                    divider = false,
                    onClick = onClearTemp,
                )
            }

            Spacer(Modifier.height(20.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Xóa toàn bộ lịch sử trên máy", "Clear all local history"),
                    sub = if (demoMode) tr("Đang lưu ở chế độ xem thử", "Demo mode active") else tr("Hiện có $totalStoredCount mục đã lưu cục bộ", "$totalStoredCount items stored locally"),
                    icon = FpIcons.Trash,
                    iconTint = Fp.Danger,
                    titleColor = Fp.Danger,
                    onClick = { confirmClear = true },
                )
                EditorialRow(
                    title = tr("Xem cam kết quyền riêng tư đầy đủ", "Read full privacy details"),
                    icon = FpIcons.Info,
                    divider = false,
                    onClick = onOpenPrivacyDoc,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Xóa toàn bộ lịch sử?", "Clear all history?"), style = FpType.Headline) },
            text = { Text(tr("Thao tác xóa toàn bộ cảnh báo, lượt kiểm tra và thẻ nhờ hỗ trợ đã lưu trên điện thoại này. Danh bạ Gia đình vẫn được giữ nguyên.", "Removes all stored alerts, checks, and help requests from this device. Saved family contacts remain intact."), style = FpType.Body) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClearAll() }) {
                    Text(tr("Xóa tất cả", "Clear all"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(tr("Giữ lại", "Cancel"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }

    if (confirmOutbox) {
        AlertDialog(
            onDismissRequest = { confirmOutbox = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Xóa hàng đợi gửi lại?", "Clear retry outbox?"), style = FpType.Headline) },
            text = { Text(tr("Các yêu cầu hỗ trợ đang chờ có mạng để gửi lại sẽ bị hủy khỏi hàng đợi. Lịch sử đã lưu trên máy vẫn được giữ.", "Stops pending offline retries from sending when connected again. Local activity history stays unchanged."), style = FpType.Body) },
            confirmButton = {
                TextButton(onClick = { confirmOutbox = false; onClearOutbox() }) {
                    Text(tr("Xóa hàng đợi", "Clear outbox"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmOutbox = false }) {
                    Text(tr("Giữ lại", "Cancel"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }
}

private fun trTextAct(viText: String, enText: String, vi: Boolean): String = if (vi) viText else enText
