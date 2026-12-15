package com.example.familyprotect.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.SupporterInboxItemDto
import com.example.familyprotect.core.SupporterInboxStore
import com.example.familyprotect.core.SupporterParentLinkDto
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatSupporterTime(ts: Long): String {
    val fmt = SimpleDateFormat("HH:mm, dd/MM", Locale.getDefault())
    return fmt.format(Date(ts))
}

/**
 * In-app Supporter Mode focused strictly on timely assistance:
 * 1) Parents you help (with optional 6-digit invite connection)
 * 2) Pending requests needing your input
 * 3) Recent support outcomes
 * Never monitors parent browsing, GPS, or full message history.
 */
@Composable
fun SupporterHubScreen(state: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val vi = LocalLang.current == Lang.VI

    val realParents by SupporterInboxStore.parentsFlow.collectAsState()
    val realInbox by SupporterInboxStore.inboxFlow.collectAsState()
    val contacts by FamilyStore.contacts.collectAsState()
    val ownerName by FamilyStore.ownerNameFlow.collectAsState()

    var demoInboxState by remember(vi) { mutableStateOf(SupporterInboxStore.demoInbox(vi)) }
    val parents: List<SupporterParentLinkDto> = if (state.demoMode && realParents.isEmpty()) {
        SupporterInboxStore.demoParents(vi)
    } else {
        realParents
    }
    val inbox: List<SupporterInboxItemDto> = if (state.demoMode && realInbox.isEmpty()) {
        demoInboxState
    } else {
        realInbox
    }

    var pairDialogOpen by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var helperNameInput by remember(ownerName) { mutableStateOf(ownerName.ifBlank { "" }) }
    var claiming by remember { mutableStateOf(false) }
    var claimError by remember { mutableStateOf<String?>(null) }

    var respondTarget by remember { mutableStateOf<SupporterInboxItemDto?>(null) }
    var noteInput by remember { mutableStateOf("") }
    var sendingResponse by remember { mutableStateOf(false) }

    // Silent background auto-sync while supporter screen is active
    LaunchedEffect(state.demoMode) {
        if (!state.demoMode) {
            while (true) {
                SupporterInboxStore.syncFromBackend()
                delay(8_000L)
            }
        }
    }

    val pendingItems = remember(inbox) {
        inbox.filter { it.supporterResponseCode == null && it.status !in setOf("CANCELLED", "EXPIRED") }
    }
    val completedItems = remember(inbox) {
        inbox.filter { it.supporterResponseCode != null }
    }

    fun callParent(parentName: String) {
        if (state.demoMode) {
            state.call(CallSource.Home)
            return
        }
        val match = contacts.firstOrNull {
            it.name.contains(parentName, ignoreCase = true) || parentName.contains(it.name, ignoreCase = true)
        } ?: contacts.firstOrNull()
        val dialErr = if (vi) "Chưa có số điện thoại của $parentName trong danh bạ" else "No phone saved for $parentName"
        if (match == null || match.phone.isBlank()) {
            state.say(dialErr)
            return
        }
        val clean = Phones.normalize(match.phone)
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
        runCatching { ctx.startActivity(intent) }.onFailure { state.say(dialErr) }
    }

    fun sendResponse(item: SupporterInboxItemDto, code: String, note: String? = null) {
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        if (state.demoMode) {
            demoInboxState = demoInboxState.map { cur ->
                if (cur.id == item.id) {
                    cur.copy(
                        status = "ACKNOWLEDGED",
                        supporterResponseCode = code,
                        supporterRespondedAt = System.currentTimeMillis(),
                        supporterNote = cleanNote,
                    )
                } else {
                    cur
                }
            }
            respondTarget = null
            noteInput = ""
            state.say(if (vi) "Đã gửi phản hồi cho ${item.parentName}" else "Response sent to ${item.parentName}")
            return
        }
        if (sendingResponse) return
        sendingResponse = true
        scope.launch {
            val ok = SupporterInboxStore.respond(item.id, code, cleanNote)
            sendingResponse = false
            if (ok) {
                respondTarget = null
                noteInput = ""
                state.say(if (vi) "Đã gửi phản hồi cho ${item.parentName}" else "Response sent to ${item.parentName}")
            } else {
                state.say(if (vi) "Chưa gửi được — kiểm tra mạng rồi thử lại" else "Could not send — check connection")
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(
            title = tr("Chế độ người hỗ trợ", "Supporter mode"),
            onBack = { state.back() },
            trailingLabel = tr("Kết nối", "Connect"),
            onTrailingClick = {
                claimError = null
                pairDialogOpen = true
            },
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(
                tr("Hỗ trợ người thân kịp thời khi có yêu cầu đáng ngờ — không theo dõi điện thoại cá nhân.", "Help relatives verify risky requests in real time — without monitoring their phone."),
                style = FpType.Body,
                color = Fp.Ink2,
            )

            // 1. Yêu cầu cần xử lý (Primary focus when active)
            Spacer(Modifier.height(18.dp))
            Text(
                tr("Yêu cầu cần xử lý", "Needs your attention"),
                style = FpType.Section,
                color = Fp.Ink,
            )
            Spacer(Modifier.height(10.dp))

            if (pendingItems.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Fp.Paper)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        tr("Hiện chưa có yêu cầu nào cần hỗ trợ", "No active requests right now"),
                        style = FpType.Title,
                        color = Fp.Ink,
                    )
                    Text(
                        tr("Khi bố mẹ bấm Nhờ người thân giúp, tình huống sẽ tự hiện ở đây.", "When your parent taps Ask family for help, it appears here automatically."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    pendingItems.forEach { item ->
                        PendingSupportCard(
                            item = item,
                            vi = vi,
                            onCallParent = { callParent(item.parentName) },
                            onRespondClick = {
                                noteInput = ""
                                respondTarget = item
                            },
                        )
                    }
                }
            }

            // 2. Người thân đang hỗ trợ
            Spacer(Modifier.height(18.dp))
            Text(
                tr("Người thân đang hỗ trợ", "Parents you support"),
                style = FpType.Section,
                color = Fp.Ink,
            )
            Spacer(Modifier.height(8.dp))
            if (parents.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Fp.Paper)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        tr("Nhập mã 6 số từ máy bố mẹ để nhận yêu cầu hỗ trợ ngay trong ứng dụng.", "Enter the 6-digit code from your parent's phone to receive requests directly in-app."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                    FpButton(
                        text = tr("Kết nối bằng mã 6 số", "Connect with 6-digit code"),
                        onClick = {
                            claimError = null
                            pairDialogOpen = true
                        },
                        icon = FpIcons.Users,
                    )
                }
            } else {
                Divider()
                parents.forEachIndexed { index, parent ->
                    EditorialRow(
                        title = parent.parentName.ifBlank { tr("Người thân", "Parent") },
                        sub = tr("Đã kết nối hỗ trợ trong ứng dụng", "Connected for in-app assistance"),
                        icon = FpIcons.Users,
                        iconTint = Fp.Brand,
                        divider = index < parents.lastIndex,
                        onClick = { callParent(parent.parentName) },
                    ) {
                        Row(
                            Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(CircleShape)
                                .background(Fp.SageSoft)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(FpIcons.Phone, null, tint = Fp.Brand, modifier = Modifier.size(14.dp))
                            Text(tr("Gọi", "Call"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                    }
                }
            }

            // 3. Kết quả hỗ trợ
            if (completedItems.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    tr("Kết quả hỗ trợ", "Completed assistance"),
                    style = FpType.Section,
                    color = Fp.Ink,
                )
                Spacer(Modifier.height(8.dp))
                Divider()
                completedItems.take(5).forEachIndexed { idx, item ->
                    val label = supporterResponseLabel(item.supporterResponseCode, vi) ?: item.status
                    val isFake = item.supporterResponseCode == CollaborativeVerification.RESP_CONFIRMED_FAKE
                    EditorialRow(
                        title = "${item.parentName} · ${item.situation}",
                        sub = "$label · ${formatSupporterTime(item.supporterRespondedAt ?: item.createdAt)}",
                        icon = if (isFake) FpIcons.Alert else FpIcons.Check,
                        iconTint = if (isFake) Fp.Danger else Fp.Brand,
                        divider = idx < completedItems.take(5).lastIndex,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                tr("Telegram vẫn hoạt động song song như kênh dự phòng nếu người thân chưa cài ứng dụng này.", "Telegram continues working as a backup channel if another relative prefers it."),
                style = FpType.Small,
                color = Fp.Ink2,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pairDialogOpen) {
        AlertDialog(
            onDismissRequest = { if (!claiming) pairDialogOpen = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Kết nối với máy người thân", "Connect to parent's device"), style = FpType.Title, color = Fp.Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr("Mở Gia đình trên máy bố mẹ để lấy mã ghép cặp 6 số.", "Open Family on your parent's phone to get the 6-digit invite code."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                    OutlinedTextField(
                        value = helperNameInput,
                        onValueChange = { helperNameInput = it },
                        singleLine = true,
                        label = { Text(tr("Tên của bạn (VD: Minh)", "Your name (e.g. Minh)"), style = FpType.Small) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Fp.Brand, unfocusedBorderColor = Fp.LineStrong),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { raw -> codeInput = raw.filter(Char::isDigit).take(6) },
                        singleLine = true,
                        label = { Text(tr("Mã 6 số", "6-digit code"), style = FpType.Small) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Fp.Brand, unfocusedBorderColor = Fp.LineStrong),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!claimError.isNullOrBlank()) {
                        Text(claimError.orEmpty(), style = FpType.Small, color = Fp.Danger)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (claiming) return@TextButton
                        if (codeInput.length != 6) {
                            claimError = if (vi) "Hãy nhập đủ 6 chữ số" else "Enter all 6 digits"
                            return@TextButton
                        }
                        if (state.demoMode) {
                            pairDialogOpen = false
                            state.say(if (vi) "Đã kết nối (chế độ xem thử)" else "Connected (demo mode)")
                            return@TextButton
                        }
                        claiming = true
                        claimError = null
                        scope.launch {
                            val res = SupporterInboxStore.claimCode(codeInput, helperNameInput)
                            claiming = false
                            if (res != null) {
                                pairDialogOpen = false
                                codeInput = ""
                                state.say(if (vi) "Đã kết nối với ${res.parentName}" else "Connected to ${res.parentName}")
                            } else {
                                claimError = if (vi) {
                                    "Mã không đúng hoặc đã hết hạn. Hãy tạo mã mới trên máy người thân."
                                } else {
                                    "Invalid or expired code. Generate a fresh code on parent's phone."
                                }
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (claiming) tr("Đang nối…", "Connecting…") else tr("Kết nối", "Connect"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!claiming) pairDialogOpen = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Hủy", "Cancel"), color = Fp.Ink2)
                }
            },
        )
    }

    respondTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { if (!sendingResponse) respondTarget = null },
            containerColor = Fp.Paper,
            title = { Text(tr("Phản hồi cho ${item.parentName}", "Respond to ${item.parentName}"), style = FpType.Title, color = Fp.Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.situation, style = FpType.Small, color = Fp.Ink2)
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it.take(120) },
                        singleLine = true,
                        placeholder = { Text(tr("Lời nhắn ngắn (không bắt buộc)", "Short note (optional)"), style = FpType.Small, color = Fp.Ink3) },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Fp.Brand, unfocusedBorderColor = Fp.LineStrong),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    FpButton(
                        text = tr("Dừng lại, con gọi ngay", "Hold — calling you now"),
                        onClick = { sendResponse(item, CollaborativeVerification.RESP_HOLD_CALLING_NOW, noteInput) },
                        icon = FpIcons.Phone,
                    )
                    FpButton(
                        text = tr("Xác nhận giả mạo", "Confirmed fake"),
                        onClick = { sendResponse(item, CollaborativeVerification.RESP_CONFIRMED_FAKE, noteInput) },
                        tone = Tone.Danger,
                        icon = FpIcons.Alert,
                    )
                    FpButton(
                        text = tr("Chưa kiểm chứng được", "Could not verify yet"),
                        onClick = { sendResponse(item, CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT, noteInput) },
                        tone = Tone.Outline,
                    )
                    FpButton(
                        text = tr("Khuyên gọi tổng đài chính thức", "Call official hotline"),
                        onClick = { sendResponse(item, CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL, noteInput) },
                        tone = Tone.Neutral,
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { if (!sendingResponse) respondTarget = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Đóng", "Close"), color = Fp.Ink2)
                }
            },
        )
    }
}

@Composable
private fun PendingSupportCard(
    item: SupporterInboxItemDto,
    vi: Boolean,
    onCallParent: () -> Unit,
    onRespondClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Fp.Paper)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(item.parentName.ifBlank { tr("Người thân", "Parent") }, TileTone.Warn)
            Text(formatSupporterTime(item.createdAt), style = FpType.Small, color = Fp.Ink2)
        }
        Text(
            item.situation,
            style = FpType.Title,
            color = Fp.Ink,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.reasons.isNotEmpty()) {
            Text(
                item.reasons.take(2).joinToString(" · "),
                style = FpType.Small,
                color = Fp.Ink2,
            )
        }
        Spacer(Modifier.height(2.dp))
        FpButton(
            text = tr("Gọi cho ${item.parentName}", "Call ${item.parentName}"),
            onClick = onCallParent,
            icon = FpIcons.Phone,
            big = true,
        )
        FpButton(
            text = tr("Gửi phản hồi kiểm tra", "Send verification feedback"),
            onClick = onRespondClick,
            tone = Tone.Outline,
            icon = FpIcons.Send,
        )
    }
}
