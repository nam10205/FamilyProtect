package com.example.familyprotect.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.familyprotect.ui.AppBar
import com.example.familyprotect.ui.AppState
import com.example.familyprotect.ui.Foot
import com.example.familyprotect.ui.FpButton
import com.example.familyprotect.ui.FpCard
import com.example.familyprotect.ui.FpIcons
import com.example.familyprotect.ui.IconTile
import com.example.familyprotect.ui.Spot
import com.example.familyprotect.ui.Perm
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.StatusPill
import com.example.familyprotect.ui.StepLine
import com.example.familyprotect.ui.TileTone
import com.example.familyprotect.ui.Tone
import com.example.familyprotect.ui.findComponentActivity
import com.example.familyprotect.ui.granted
import com.example.familyprotect.ui.request
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import com.example.familyprotect.ui.tr
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
) {
    var registered = false
    while (currentCoroutineContext().isActive) {
        if (!registered) {
            registered = registerPair(code)
            onRegisterResult(registered)
        }
        if (registered) {
            val status = fetchStatus()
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
    var stepIndex by remember {
        mutableStateOf(nextUngrantedPermissionIndex(0, ONBOARDING_PERMS) { it.granted(ctx) })
    }
    var navigatedToPair by remember { mutableStateOf(false) }

    fun advanceIfCurrentGranted() {
        val idx = stepIndex ?: return
        if (ONBOARDING_PERMS[idx].granted(ctx)) {
            stepIndex = nextUngrantedPermissionIndex(idx + 1, ONBOARDING_PERMS) { it.granted(ctx) }
        }
    }

    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle
        if (lifecycle == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    advanceIfCurrentGranted()
                }
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }

    LaunchedEffect(stepIndex) {
        if (stepIndex == null && !navigatedToPair) {
            navigatedToPair = true
            state.go(Screen.Pair)
        }
    }

    val currentIndex = stepIndex ?: return
    val perm = ONBOARDING_PERMS[currentIndex]

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Cấp quyền bảo vệ", "Enable protection"))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            StatusPill(
                text = tr("Bước ${currentIndex + 1}/${ONBOARDING_PERMS.size}", "Step ${currentIndex + 1}/${ONBOARDING_PERMS.size}"),
                tone = TileTone.Info,
            )
            FpCard(Modifier.padding(horizontal = 0.dp), padding = 24.dp) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    IconTile(permIcon(perm), TileTone.Brand, 72.dp)
                    Text(
                        tr(perm.vi, perm.en),
                        style = FpType.Display,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        permReason(perm),
                        style = FpType.Body,
                        color = Fp.Ink2,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Text(
                tr(
                    "Bác có thể bật ngay bây giờ hoặc để sau trong mục Cài đặt.",
                    "You can turn this on now or later in Settings.",
                ),
                style = FpType.Label,
                color = Fp.Ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
        Foot {
            FpButton(
                text = tr("Bật quyền này", "Enable this permission"),
                onClick = {
                    activity?.let { act ->
                        perm.request(act) { advanceIfCurrentGranted() }
                    }
                },
                big = true,
            )
            FpButton(
                text = tr("Để sau", "Do this later"),
                onClick = {
                    stepIndex = nextUngrantedPermissionIndex(currentIndex + 1, ONBOARDING_PERMS) { it.granted(ctx) }
                },
                tone = Tone.Outline,
            )
        }
    }
}

@Composable
fun PairScreen(state: AppState) {
    val ctx = LocalContext.current
    val initiallyPaired = remember { FamilyStore.paired }
    var connected by remember { mutableStateOf(initiallyPaired) }
    var childName by remember { mutableStateOf<String?>(null) }
    var serverError by remember { mutableStateOf(false) }

    val code = remember(initiallyPaired) {
        if (initiallyPaired) null
        else ensurePairCode(FamilyStore.pairCode, save = { FamilyStore.pairCode = it })
    }

    LaunchedEffect(code, initiallyPaired) {
        if (initiallyPaired || code == null) return@LaunchedEffect
        runPairingLoop(
            code = code,
            onRegisterResult = { ok -> serverError = !ok },
            onPaired = { name ->
                FamilyStore.paired = true
                GuardService.start(ctx)
                childName = name
                connected = true
                delay(PAIR_SUCCESS_DISPLAY_MS)
                state.go(Screen.Home)
            },
        )
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Kết nối với con", "Connect with family"), onBack = if (connected) null else ({ state.back() }))

        if (connected) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Spot(FpIcons.ShieldOk, TileTone.Ok, 128.dp)
                Spacer(Modifier.height(16.dp))
                val title = if (!childName.isNullOrBlank()) {
                    tr("Đã kết nối với $childName", "Connected to $childName")
                } else {
                    tr("Đã kết nối", "Connected")
                }
                Text(title, style = FpType.Display, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(
                    tr(
                        "Mọi cảnh báo lừa đảo sẽ được gửi ngay cho người thân qua Telegram.",
                        "Scam alerts will be sent straight to your family on Telegram.",
                    ),
                    style = FpType.Body,
                    color = Fp.Ink2,
                    textAlign = TextAlign.Center,
                )
            }
            Foot {
                FpButton(
                    text = tr("Về trang chủ", "Back to home"),
                    onClick = { state.go(Screen.Home) },
                    big = true,
                )
            }
        } else {
            val pairCode = code.orEmpty()
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FpCard(padding = 24.dp) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            tr("Mã kết nối của máy", "Device pairing code"),
                            style = FpType.Title,
                            color = Fp.Ink2,
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .background(Fp.BrandTint, RoundedCornerShape(12.dp))
                                .border(1.dp, Fp.Brand.copy(alpha = .25f), RoundedCornerShape(12.dp))
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                pairCode,
                                style = FpType.Figure.copy(letterSpacing = 6.sp),
                                color = Fp.Brand,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (serverError) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Fp.WarnTint, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                                Text(
                                    tr("Chưa kết nối được máy chủ, đang thử lại", "Could not connect to server, retrying"),
                                    style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                                    color = Fp.Warn,
                                )
                            }
                        }
                    }
                }

                FpCard(padding = 20.dp) {
                    Text(
                        tr("Hướng dẫn cho con", "Instructions for family"),
                        style = FpType.Title.copy(fontWeight = FontWeight.Bold),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr(
                            "Con mở Telegram, tìm bot FamilyProtect, nhắn: /start $pairCode",
                            "Open Telegram, search for bot FamilyProtect, and send: /start $pairCode",
                        ),
                        style = FpType.Body,
                        color = Fp.Ink,
                    )
                    Spacer(Modifier.height(8.dp))
                    StepLine(1, tr("Mở Telegram trên điện thoại của con.", "Open Telegram on your family member's phone."))
                    StepLine(2, tr("Tìm kiếm bot FamilyProtect.", "Search for bot FamilyProtect."))
                    StepLine(3, tr("Nhắn /start $pairCode và chờ vài giây.", "Send /start $pairCode and wait a few seconds."))
                }
            }
            Foot {
                FpButton(
                    text = tr("Làm sau", "Do this later"),
                    onClick = { state.go(Screen.Home) },
                    tone = Tone.Outline,
                )
            }
        }
    }
}

private fun permIcon(perm: Perm): ImageVector = when (perm) {
    Perm.NOTIFICATIONS -> FpIcons.Bell
    Perm.LOCAL_NETWORK -> FpIcons.Globe
    Perm.PHONE -> FpIcons.Phone
    Perm.CALL_PHONE -> FpIcons.Phone
    Perm.CONTACTS -> FpIcons.Users
    Perm.CALL_SCREENING -> FpIcons.PhoneOff
    Perm.OVERLAY -> FpIcons.Layers
    Perm.NOTIF_LISTENER -> FpIcons.Message
    Perm.VPN -> FpIcons.Unlink
    Perm.USAGE -> FpIcons.Bank
    Perm.BATTERY -> FpIcons.ShieldOk
}

@Composable
private fun permReason(perm: Perm): String = when (perm) {
    Perm.NOTIFICATIONS -> tr(
        "Để báo cho bác ngay khi phát hiện cuộc gọi, tin nhắn hoặc trang web lừa đảo.",
        "To alert you right away when a scam call, message or website is detected.",
    )
    Perm.LOCAL_NETWORK -> tr(
        "Để cập nhật danh sách lừa đảo mới nhất và gửi cảnh báo cho con.",
        "To update the latest scam list and send alerts to your family.",
    )
    Perm.PHONE -> tr(
        "Để nhận biết số lạ gọi đến và giúp ngắt cuộc gọi lừa đảo khi bác bấm nút.",
        "To detect unknown callers and help end scam calls when you tap the button.",
    )
    Perm.CALL_PHONE -> tr(
        "Để gọi ngay cho con hoặc người thân chỉ bằng một nút bấm khi cần giúp đỡ.",
        "To call your family immediately with one tap whenever you need help.",
    )
    Perm.CONTACTS -> tr(
        "Để nhận ra số người thân và người quen, không cảnh báo nhầm.",
        "To recognize family and saved contacts so they are never flagged.",
    )
    Perm.CALL_SCREENING -> tr(
        "Để tự động chặn số lừa đảo đã biết và cảnh báo khi có số lạ gọi đến.",
        "To automatically block known scam numbers and warn about unknown callers.",
    )
    Perm.OVERLAY -> tr(
        "Để hiện nút \"Gọi con\" và cảnh báo ngay trên màn hình khi có cuộc gọi hoặc mở ngân hàng.",
        "To show the \"Call family\" button and warnings on screen during calls or banking.",
    )
    Perm.NOTIF_LISTENER -> tr(
        "Để kiểm tra đường link lừa đảo trong tin nhắn và thông báo Zalo, Messenger.",
        "To check for scam links in text messages and Zalo or Messenger notifications.",
    )
    Perm.VPN -> tr(
        "Để tự động chặn khi bác vô tình bấm vào đường link trang web giả mạo.",
        "To automatically block fake websites if you accidentally tap a scam link.",
    )
    Perm.USAGE -> tr(
        "Để nhắc bác cẩn thận nếu có người lạ đang gọi điện mà bảo bác mở ứng dụng ngân hàng.",
        "To warn you if someone unknown is on a call while you open a banking app.",
    )
    Perm.BATTERY -> tr(
        "Để FamilyProtect luôn hoạt động bảo vệ máy cả ngày mà không bị tắt ngầm.",
        "To keep FamilyProtect running all day without being turned off in the background.",
    )
}
