package com.example.familyprotect.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.GuardService
import com.example.familyprotect.core.PairStatus
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal const val PAIR_POLL_INTERVAL_MS = 3_000L
private const val PAIR_SUCCESS_DISPLAY_MS = 1_500L

internal val ONBOARDING_PERMS: List<Perm> = listOf(
    Perm.NOTIFICATIONS,
    Perm.LOCAL_NETWORK,
    Perm.PHONE,
    Perm.CALL_PHONE,
    Perm.CONTACTS,
    Perm.CALL_SCREENING,
    Perm.OVERLAY,
    Perm.NOTIF_LISTENER,
    Perm.VPN,
    Perm.USAGE,
    Perm.BATTERY,
)

internal fun nextUngrantedPermissionIndex(
    startIndex: Int,
    perms: List<Perm> = ONBOARDING_PERMS,
    isGranted: (Perm) -> Boolean,
): Int? {
    for (i in startIndex.coerceAtLeast(0) until perms.size) {
        if (!isGranted(perms[i])) return i
    }
    return null
}

internal fun ensurePairCode(
    existing: String?,
    save: (String) -> Unit,
    generate: () -> String = { Random.nextInt(100_000, 1_000_000).toString() },
): String {
    val validExisting = existing?.takeIf { it.length == 6 && it.all(Char::isDigit) }
    if (validExisting != null) return validExisting
    return generate().also(save)
}

internal suspend fun runPairingLoop(
    code: String,
    pollIntervalMs: Long = PAIR_POLL_INTERVAL_MS,
    registerPair: suspend (String) -> Boolean = Backend::pair,
    fetchStatus: suspend () -> PairStatus = Backend::pairStatus,
    waitMs: suspend (Long) -> Unit = { delay(it) },
    onRegisterResult: (Boolean) -> Unit,
    onPaired: suspend (String?) -> Unit,
    onStatus: (PairStatus) -> Unit = {},
) {
    var registered = false
    while (currentCoroutineContext().isActive) {
        if (!registered) {
            registered = registerPair(code)
            onRegisterResult(registered)
        }
        if (registered) {
            val status = fetchStatus()
            onStatus(status)
            if (status.paired) {
                onPaired(status.childName)
                return
            }
        }
        waitMs(pollIntervalMs)
    }
}

@Composable
fun PermissionsScreen(state: AppState) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findComponentActivity() }
    val contacts by FamilyStore.contacts.collectAsState()
    var contactDialogOpen by remember { mutableStateOf(false) }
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

    val notifGranted = permStates[Perm.NOTIFICATIONS] == true

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(
            title = tr("Quyền cần thiết", "Essential permissions"),
            onBack = {
                state.args = mapOf("step" to "supporter", "skipSplash" to "1")
                state.go(Screen.Consent)
            },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(
                tr("Bật thông báo để nhận cảnh báo ngay khi có rủi ro. Các tính năng kiểm tra và gọi xác minh luôn dùng được ngay cả khi bạn bỏ qua bước này.", "Enable notifications to receive risk alerts. Manual checks and verification calls always work even if you skip this step."),
                style = FpType.Body,
                color = Fp.Ink2,
            )

            Spacer(Modifier.height(22.dp))
            Text(tr("1. SỐ TIN CẬY ĐỂ GỌI XÁC MINH", "1. TRUSTED VERIFICATION NUMBER"), style = FpType.Eyebrow, color = Fp.Ink2)
            Spacer(Modifier.height(8.dp))
            Divider()
            val primary = contacts.firstOrNull()
            if (primary != null) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FamilyPortrait(name = primary.name, relation = primary.relation, size = 48.dp)
                    Column(Modifier.weight(1f)) {
                        Text(primary.name, style = FpType.Title.copy(fontWeight = FontWeight.Bold))
                        val sub = if (primary.relation.isNotBlank()) "${primary.relation} · ${formatPhoneDigits(primary.phone)}"
                        else formatPhoneDigits(primary.phone)
                        Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
                    }
                    StatusPill(tr("Đã lưu", "Saved"), tone = TileTone.Ok)
                }
                Divider()
            } else {
                EditorialRow(
                    title = tr("Thêm số tin cậy đầu tiên", "Add first trusted number"),
                    sub = tr("Không yêu cầu người được gọi cài ứng dụng.", "Does not require the recipient to install any app."),
                    icon = FpIcons.Plus,
                    onClick = { contactDialogOpen = true },
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(tr("2. THÔNG BÁO CẢNH BÁO (KHUYẾN NGHỊ)", "2. ALERT NOTIFICATIONS (OPTIONAL)"), style = FpType.Eyebrow, color = Fp.Ink2)
            Spacer(Modifier.height(8.dp))
            Divider()
            EditorialRow(
                title = tr("Hiện thông báo khi phát hiện rủi ro", "Show notifications when risks appear"),
                sub = tr("Các tính năng kiểm tra thủ công và gọi xác minh vẫn hoạt động bình thường nếu bạn chưa bật.", "Manual checks and verification calls work even without this."),
                icon = FpIcons.Bell,
                iconTint = if (notifGranted) Fp.Brand else Fp.Warn,
                trailing = {
                    if (notifGranted) {
                        StatusPill(tr("Đã bật", "On"), tone = TileTone.Ok)
                    } else {
                        Box(
                            Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Fp.Brand)
                                .warmPress(onClick = { activity?.let { Perm.NOTIFICATIONS.request(it) { refreshTick++ } } })
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(tr("Bật", "Enable"), style = FpType.Small.copy(fontWeight = FontWeight.Bold), color = Fp.White)
                        }
                    }
                },
            )
            EditorialRow(
                title = tr("Thiết lập bảo vệ nâng cao khác", "Other protection settings"),
                sub = tr("Tùy chọn bật thêm khi bạn cần dùng.", "Optional — enable only for features you want."),
                icon = FpIcons.ShieldOk,
                divider = false,
                onClick = { state.go(Screen.Hardening) },
            )
        }
        Foot {
            FpButton(
                text = tr("Vào Trang chủ (Dùng ngay)", "Go to Home (Use now)"),
                onClick = { state.go(Screen.Home) },
                big = true,
            )
            FpButton(
                text = tr("Mời người hỗ trợ qua Telegram", "Invite supporter on Telegram"),
                onClick = { state.go(Screen.Pair) },
                tone = Tone.Outline,
            )
        }
    }

    if (contactDialogOpen) {
        ContactEditorDialog(
            initial = null,
            existing = contacts,
            editingIndex = null,
            onSave = { saved ->
                FamilyStore.setContacts(upsertContact(contacts, saved, null))
                contactDialogOpen = false
            },
            onDismiss = { contactDialogOpen = false },
        )
    }
}

@Composable
fun PairScreen(state: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val vi = LocalLang.current == Lang.VI
    val initiallyPaired = remember { FamilyStore.paired }
    var connected by remember { mutableStateOf(initiallyPaired) }
    var childName by remember { mutableStateOf(FamilyStore.childName.ifBlank { null }) }
    var serverError by remember { mutableStateOf(false) }
    var expired by remember { mutableStateOf(false) }
    var pendingStatus by remember { mutableStateOf<PairStatus?>(null) }
    var confirming by remember { mutableStateOf(false) }
    var unpairConfirm by remember { mutableStateOf(false) }
    var codeNonce by remember { mutableIntStateOf(0) }

    val code = remember(initiallyPaired, connected, codeNonce) {
        if (connected) null
        else ensurePairCode(FamilyStore.pairCode, save = { FamilyStore.pairCode = it })
    }

    LaunchedEffect(code, connected) {
        if (connected || code == null) return@LaunchedEffect
        expired = false
        pendingStatus = null
        runPairingLoop(
            code = code,
            onRegisterResult = { ok -> serverError = !ok },
            onPaired = { name ->
                FamilyStore.childName = name.orEmpty()
                FamilyStore.paired = true
                GuardService.start(ctx)
                childName = name
                connected = true
                delay(PAIR_SUCCESS_DISPLAY_MS)
                state.go(Screen.Home)
            },
            onStatus = { st ->
                pendingStatus = st
                if (!st.paired && !st.pendingConfirm && st.expiresAt != null && System.currentTimeMillis() > st.expiresAt * 1000L) {
                    expired = true
                }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        WarmBackHeader(title = tr("Mời người hỗ trợ", "Invite supporter"), onBack = { state.back() })

        if (connected) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Spot(FpIcons.ShieldOk, TileTone.Ok, 108.dp)
                Spacer(Modifier.height(16.dp))
                val title = if (!childName.isNullOrBlank()) tr("Đã liên kết với $childName", "Linked with $childName")
                else tr("Đã liên kết qua Telegram", "Linked on Telegram")
                Text(title, style = FpType.Display, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(
                    tr(
                        "Người hỗ trợ nhận thẻ nhờ xem và cảnh báo khi bạn gửi qua Telegram. Nội dung tin nhắn gốc và vị trí không được chia sẻ.",
                        "Supporter receives Telegram summaries only. Raw messages and GPS are never shared.",
                    ),
                    style = FpType.Body,
                    color = Fp.Ink2,
                    textAlign = TextAlign.Center,
                )
            }
            Foot {
                FpButton(tr("Về trang chủ", "Back to home"), { state.go(Screen.Home) }, big = true)
                FpButton(tr("Hủy liên kết thiết bị này", "Disconnect this device"), { unpairConfirm = true }, tone = Tone.DangerOutline)
            }
        } else {
            val pairCode = code.orEmpty()
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                StatusPill(
                    text = when {
                        pendingStatus?.pendingConfirm == true -> tr("Có người xin kết nối — chờ bạn xác nhận", "Supporter requested link — awaiting your confirm")
                        expired -> tr("Mã đã hết hạn (10 phút)", "Code expired (10 min)")
                        serverError -> tr("Chưa kết nối được máy chủ", "Server unreachable")
                        else -> tr("Đang chờ người hỗ trợ xác nhận", "Waiting for supporter confirmation")
                    },
                    tone = when {
                        pendingStatus?.pendingConfirm == true -> TileTone.Ok
                        expired || serverError -> TileTone.Warn
                        else -> TileTone.Info
                    },
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    tr("Xác nhận cả hai phía qua Telegram", "Two-way Telegram confirmation"),
                    style = FpType.Display,
                    color = Fp.Ink,
                )
                Text(
                    tr(
                        "Mã chỉ dùng một lần trong 10 phút. Hai bên đều phải xác nhận trước khi gửi tóm tắt cảnh báo — không xem tin nhắn gốc hay vị trí GPS.",
                        "Invite code is single-use for 10 minutes. Both sides must confirm — never shares raw SMS or GPS.",
                    ),
                    style = FpType.Body,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )

                val pStatus = pendingStatus
                if (pStatus?.pendingConfirm == true) {
                    val supporterName = pStatus.pendingSupporterName?.ifBlank { null } ?: tr("Người thân", "Relative")
                    Spacer(Modifier.height(16.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(Fp.SageSoft)
                            .padding(18.dp),
                    ) {
                        Text(
                            tr("$supporterName trên Telegram muốn liên kết hỗ trợ", "$supporterName on Telegram wants to link"),
                            style = FpType.Title.copy(fontWeight = FontWeight.Bold),
                            color = Fp.BrandDark,
                        )
                        Text(
                            tr("Kiểm tra đúng tên người thân của bạn rồi bấm Xác nhận để kích hoạt liên kết.", "Verify the supporter's name and tap Confirm to activate link."),
                            style = FpType.Small,
                            color = Fp.Ink2,
                            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                        )
                        FpButton(
                            text = if (confirming) tr("Đang xác nhận…", "Confirming…") else tr("Xác nhận liên kết với $supporterName", "Confirm link with $supporterName"),
                            onClick = {
                                if (confirming) return@FpButton
                                confirming = true
                                scope.launch {
                                    val confirmed = Backend.confirmPair(pStatus.pendingChatId)
                                    confirming = false
                                    if (confirmed.paired) {
                                        FamilyStore.applyPairStatus(confirmed)
                                        GuardService.start(ctx)
                                        childName = confirmed.childName
                                        connected = true
                                    }
                                }
                            },
                            big = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        FpButton(
                            text = tr("Từ chối yêu cầu này", "Reject request"),
                            onClick = {
                                scope.launch {
                                    Backend.rejectPair(pStatus.pendingChatId)
                                    pendingStatus = null
                                }
                            },
                            tone = Tone.DangerOutline,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(Fp.BrandTint)
                        .padding(vertical = 22.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(tr("MÃ MỜI LIÊN KẾT", "INVITE CODE"), style = FpType.Eyebrow, color = Fp.Brand)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        pairCode,
                        style = FpType.Hero.copy(fontSize = 34.sp, letterSpacing = 6.sp, fontFeatureSettings = "tnum"),
                        color = Fp.BrandDark,
                        textAlign = TextAlign.Center,
                    )
                }

                if (serverError) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fp.WarnTint).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(19.dp))
                        Text(tr("Chưa kết nối được máy chủ, đang thử lại. Các tính năng kiểm tra và gọi số đã lưu vẫn dùng bình thường.", "Server unreachable, retrying. Local checks still work."), style = FpType.Small, color = Fp.Warn)
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text(tr("CÁCH XÁC NHẬN PHÍA NGƯỜI HỖ TRỢ", "HOW SUPPORTER CONFIRMS"), style = FpType.Eyebrow, color = Fp.Ink2)
                StepLine(1, tr("Người hỗ trợ mở Telegram trên máy của họ.", "Supporter opens Telegram on their phone."))
                StepLine(2, tr("Tìm bot FamilyProtect và nhắn: /start $pairCode", "Find bot FamilyProtect and send: /start $pairCode"))
                StepLine(3, tr("Sau khi xác nhận vai trò, hai máy sẽ hiển thị trạng thái Đã liên kết.", "Once confirmed, both sides show Connected."))

                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .warmPress(onClick = {
                            FamilyStore.pairCode = null
                            expired = false
                            codeNonce++
                        })
                        .padding(vertical = 8.dp),
                ) {
                    Text(tr("Tạo mã mời mới (nếu mã cũ hết hạn)", "Generate new code (if expired)"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
            }
            Foot {
                FpButton(tr("Làm sau — về Trang chủ", "Do later — go Home"), { state.go(Screen.Home) }, tone = Tone.Outline)
            }
        }
    }

    if (unpairConfirm) {
        AlertDialog(
            onDismissRequest = { unpairConfirm = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Hủy liên kết Telegram?", "Disconnect Telegram?"), style = FpType.Headline) },
            text = {
                Text(
                    tr("Người hỗ trợ sẽ ngừng nhận thẻ nhờ xem và cảnh báo cho đến khi bạn mời lại. Các chức năng kiểm tra và gọi số đã lưu vẫn hoạt động bình thường.", "Supporter will stop receiving alerts until re-linked. Local checks and saved calls keep working."),
                    style = FpType.Body,
                )
            },
            confirmButton = {
                val revokedOkMsg = tr("Đã hủy liên kết trên máy và máy chủ", "Disconnected locally and on server")
                val revokedPendingMsg = tr("Đã ngừng gửi trên máy; chờ mạng để thu hồi trên máy chủ", "Stopped locally; server revoke will complete when online")
                TextButton(
                    onClick = {
                        unpairConfirm = false
                        connected = false
                        childName = null
                        scope.launch {
                            val serverOk = FamilyStore.revokeWithServer()
                            state.say(if (serverOk) revokedOkMsg else revokedPendingMsg)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(tr("Hủy liên kết", "Disconnect"), style = FpType.Button, color = Fp.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { unpairConfirm = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(tr("Giữ nguyên", "Keep"), style = FpType.Button, color = Fp.Ink2)
                }
            },
        )
    }
}
