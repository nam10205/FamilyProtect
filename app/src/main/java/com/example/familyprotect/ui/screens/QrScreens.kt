package com.example.familyprotect.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.UrlVerdict
import com.example.familyprotect.core.event
import com.example.familyprotect.shield.QrClassifier
import com.example.familyprotect.shield.QrLevel
import com.example.familyprotect.shield.QrVerdict
import com.example.familyprotect.ui.AppBar
import com.example.familyprotect.ui.AppState
import com.example.familyprotect.ui.Foot
import com.example.familyprotect.ui.FpButton
import com.example.familyprotect.ui.FpIcons
import com.example.familyprotect.ui.Lang
import com.example.familyprotect.ui.LocalLang
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.Spot
import com.example.familyprotect.ui.TileTone
import com.example.familyprotect.ui.Tone
import com.example.familyprotect.ui.tr
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val ASSET_VN_BANKS = "shield/vn_banks.json"
private const val ASSET_BAD_ACCOUNTS = "shield/bad_accounts.txt"
private const val MAX_TEXT_PREVIEW_CHARS = 200

internal fun qrResultCopy(v: QrVerdict, vi: Boolean): Pair<String, String> = when (v) {
    is QrVerdict.ZaloLogin -> if (vi) {
        "Đừng quét mã này bằng Zalo" to
            "Đây có thể là mã đăng nhập Zalo. Ai bảo bạn quét mã này bằng Zalo để nhận quà là đang muốn vào Zalo của bạn."
    } else {
        "Don't scan this with Zalo" to
            "This may be a Zalo login code. Anyone asking you to scan it in Zalo for a prize is trying to access your Zalo account."
    }

    is QrVerdict.ZaloGroup -> if (vi) {
        "Mã mời vào nhóm Zalo" to
            "Chỉ vào nhóm nếu bạn biết người gửi. Nhóm lạ hay mời đầu tư và việc nhẹ lương cao."
    } else {
        "Zalo group invite" to
            "Only join if you know who sent it. Unknown groups often push investment scams and fake high-pay jobs."
    }

    is QrVerdict.Transfer -> if (v.level == QrLevel.NEUTRAL) {
        val bankName = v.bank ?: v.bin.ifBlank { if (vi) "Chưa rõ" else "Unknown" }
        val accountText = v.account ?: if (vi) "Chưa rõ" else "Unknown"
        val amountPart = v.amount?.takeIf { it.isNotBlank() }?.let {
            if (vi) " Số tiền: $it." else " Amount: $it."
        }.orEmpty()
        if (vi) {
            "Mã chuyển khoản" to
                "Ngân hàng: $bankName. Số tài khoản: $accountText.$amountPart Không thấy tài khoản này trong danh sách lừa đảo. Chỉ chuyển khi bạn biết rõ người nhận."
        } else {
            "Bank transfer code" to
                "Bank: $bankName. Account: $accountText.$amountPart This account is not on our scam list. Only transfer if you know the recipient."
        }
    } else {
        val reasonText = v.reasons.joinToString(", ").ifBlank {
            if (vi) "Mã có dấu hiệu bất thường" else "This code looks suspicious"
        }
        if (vi) {
            "Đừng chuyển tiền" to "Lý do: $reasonText."
        } else {
            "Don't send money" to "Reason: $reasonText."
        }
    }

    is QrVerdict.Link -> if (v.level == QrLevel.NEUTRAL) {
        if (vi) {
            "Không thấy trang này trong danh sách lừa đảo" to
                "Địa chỉ: ${v.domain}. Đừng nhập mật khẩu hay mã OTP nếu không chắc."
        } else {
            "Not on our scam list" to
                "Address: ${v.domain}. Do not enter passwords or OTP codes unless you are sure."
        }
    } else {
        val reasonText = v.reasons.joinToString(", ").ifBlank {
            if (vi) "Nằm trong danh sách cảnh báo" else "Flagged by scam checks"
        }
        if (vi) {
            "Trang lừa đảo" to "${v.domain}. Lý do: $reasonText."
        } else {
            "Scam site" to "${v.domain}. Reason: $reasonText."
        }
    }

    is QrVerdict.Text -> {
        val preview = v.text.take(MAX_TEXT_PREVIEW_CHARS).ifBlank {
            if (vi) "(Trống)" else "(Empty)"
        }
        val title = if (vi) "Mã này chỉ chứa chữ" else "This code only has text"
        title to preview
    }
}

@Composable
fun QrScanScreen(state: AppState) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val noQrMessage = tr("Không thấy mã QR trong ảnh này", "No QR code found in this image")

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf(false) }
    var pickError by remember { mutableStateOf<String?>(null) }
    val handledRef = remember { AtomicBoolean(false) }

    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
    }
    DisposableEffect(scanner) {
        onDispose { scanner.close() }
    }

    fun navigateToResult(raw: String) {
        if (handledRef.compareAndSet(false, true)) {
            state.args = mapOf("raw" to raw)
            state.go(Screen.QrResult)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    var requestedOnEntry by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !requestedOnEntry) {
            requestedOnEntry = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    ctx,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pickError = null
        val inputImage = try {
            InputImage.fromFilePath(ctx, uri)
        } catch (_: Throwable) {
            pickError = noQrMessage
            null
        } ?: return@rememberLauncherForActivityResult

        scanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstNotNullOfOrNull { it.rawValue?.takeIf(String::isNotBlank) }
                if (raw != null) {
                    navigateToResult(raw)
                } else {
                    pickError = noQrMessage
                }
            }
            .addOnFailureListener {
                pickError = noQrMessage
            }
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        AppBar(tr("Quét mã QR an toàn", "Scan a QR code safely"), onBack = { state.back() })

        if (hasCameraPermission && !cameraError) {
            val previewView = remember { PreviewView(ctx) }
            DisposableEffect(previewView, lifecycleOwner, hasCameraPermission) {
                var disposed = false
                val analysisExecutor = Executors.newSingleThreadExecutor()
                val mainExecutor = ContextCompat.getMainExecutor(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                var boundProvider: ProcessCameraProvider? = null

                cameraProviderFuture.addListener(
                    {
                        if (disposed) return@addListener
                        runCatching {
                            val provider = cameraProviderFuture.get()
                            boundProvider = provider
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            imageAnalysis.setAnalyzer(
                                analysisExecutor,
                                createQrAnalyzer(
                                    scanner = scanner,
                                    handledRef = handledRef,
                                    onFound = { raw ->
                                        imageAnalysis.clearAnalyzer()
                                        mainExecutor.execute { navigateToResult(raw) }
                                    },
                                ),
                            )
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageAnalysis,
                            )
                        }.onFailure {
                            cameraError = true
                        }
                    },
                    mainExecutor,
                )

                onDispose {
                    disposed = true
                    boundProvider?.unbindAll()
                    analysisExecutor.shutdown()
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth().background(Fp.Night)) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    tr(
                        "Đưa mã QR vào khung hình để kiểm tra trước khi quét bằng Zalo hay ngân hàng",
                        "Point at a QR code to check it before scanning with Zalo or a bank app",
                    ),
                    style = FpType.Label.copy(fontWeight = FontWeight.Medium),
                    color = Fp.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Fp.Night.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Spot(FpIcons.QrCode, TileTone.Info, 112.dp)
                Spacer(Modifier.height(20.dp))
                Text(
                    if (!hasCameraPermission) {
                        tr("Cần quyền máy ảnh để quét mã", "Camera permission needed")
                    } else {
                        tr("Không mở được máy ảnh", "Cannot open camera")
                    },
                    style = FpType.Headline,
                    textAlign = TextAlign.Center,
                )
                Text(
                    if (!hasCameraPermission) {
                        tr(
                            "FamilyProtect cần quyền máy ảnh để soi mã QR giúp bạn. Bạn cũng có thể chọn ảnh có mã QR từ máy.",
                            "FamilyProtect needs camera access to inspect QR codes for you. You can also choose an image with a QR code from your device.",
                        )
                    } else {
                        tr(
                            "Thiết bị hiện không dùng được máy ảnh. Bạn vẫn có thể chọn ảnh có mã QR từ máy để kiểm tra.",
                            "The camera is currently unavailable. You can still choose an image with a QR code to check.",
                        )
                    },
                    style = FpType.Body,
                    color = Fp.Ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (!hasCameraPermission) {
                    Spacer(Modifier.height(20.dp))
                    FpButton(
                        tr("Mở cài đặt", "Open settings"),
                        { openAppSettings(ctx) },
                        tone = Tone.Outline,
                    )
                }
            }
        }

        Foot {
            if (pickError != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Fp.WarnTint)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                    Text(pickError.orEmpty(), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Warn)
                }
            }
            FpButton(
                tr("Chọn ảnh có mã QR", "Choose image with QR code"),
                {
                    pickError = null
                    pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                big = true,
                icon = FpIcons.QrCode,
            )
        }
    }
}

@OptIn(ExperimentalGetImage::class)
private fun createQrAnalyzer(
    scanner: com.google.mlkit.vision.barcode.BarcodeScanner,
    handledRef: AtomicBoolean,
    onFound: (String) -> Unit,
): ImageAnalysis.Analyzer = ImageAnalysis.Analyzer { imageProxy ->
    val mediaImage = imageProxy.image
    if (mediaImage == null || handledRef.get()) {
        imageProxy.close()
        return@Analyzer
    }
    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
    scanner.process(inputImage)
        .addOnSuccessListener { barcodes ->
            val raw = barcodes.firstNotNullOfOrNull { it.rawValue?.takeIf(String::isNotBlank) }
            if (raw != null) {
                onFound(raw)
            }
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}

@Composable
fun QrResultScreen(state: AppState) {
    val ctx = LocalContext.current
    val vi = LocalLang.current == Lang.VI
    val raw = state.args["raw"].orEmpty()
    var verdict by remember(raw) { mutableStateOf<QrVerdict?>(null) }

    LaunchedEffect(raw) {
        verdict = null
        val result = withContext(Dispatchers.IO) {
            val (banks, badAccounts) = loadQrAssets(ctx)
            QrClassifier.classify(
                raw = raw,
                blocklist = Services.blocklist,
                checkUrl = if (state.demoMode) {
                    { url -> UrlVerdict(finalUrl = url, domain = "", blocked = false) }
                } else {
                    Backend::checkUrl
                },
                banks = banks,
                badAccounts = badAccounts,
            )
        }
        verdict = result
        if (result.level == QrLevel.DANGER && !state.demoMode) {
            val (title, _) = qrResultCopy(result, vi = true)
            EventBus.report(
                event(
                    type = EventType.QR_RISK,
                    severity = Severity.DANGER,
                    title = title,
                    detail = qrEventDetail(result),
                    url = qrEventUrl(result),
                ),
            )
        }
    }

    val v = verdict
    if (v == null) {
        Box(
            Modifier.fillMaxSize().background(Fp.Bg).statusBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = Fp.Brand)
        }
        return
    }

    val (title, body) = qrResultCopy(v, vi = vi)
    val tone = when (v.level) {
        QrLevel.DANGER -> TileTone.Brand
        QrLevel.WARN -> TileTone.Warn
        QrLevel.NEUTRAL -> TileTone.Info
    }
    val icon = when (v) {
        is QrVerdict.ZaloLogin, is QrVerdict.ZaloGroup -> FpIcons.Alert
        is QrVerdict.Transfer -> FpIcons.Bank
        is QrVerdict.Link -> if (v.level == QrLevel.DANGER) FpIcons.Unlink else FpIcons.Globe
        is QrVerdict.Text -> FpIcons.QrCode
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()) {
            ResultHead(icon, tone, title, body)
        }
        Foot {
            FpButton(
                tr("Quét mã khác", "Scan another code"),
                {
                    state.args = emptyMap()
                    state.go(Screen.QrScan)
                },
                big = true,
                icon = FpIcons.QrCode,
            )
            FpButton(
                tr("Về trang chủ", "Back to home"),
                { state.go(Screen.Home) },
                tone = Tone.Outline,
            )
        }
    }
}

private fun loadQrAssets(ctx: Context): Pair<Map<String, String>, Set<String>> {
    val banks = runCatching {
        ctx.assets.open(ASSET_VN_BANKS).bufferedReader().use { QrClassifier.parseBanks(it.readText()) }
    }.getOrDefault(emptyMap())
    val badAccounts = runCatching {
        ctx.assets.open(ASSET_BAD_ACCOUNTS).bufferedReader().use { QrClassifier.parseAccounts(it.readText()) }
    }.getOrDefault(emptySet())
    return banks to badAccounts
}

private fun qrEventDetail(v: QrVerdict): String = when (v) {
    is QrVerdict.ZaloLogin -> "Mã đăng nhập Zalo"
    is QrVerdict.Link -> "${v.domain}: ${v.reasons.joinToString()}".trimEnd(':', ' ')
    is QrVerdict.Transfer -> v.reasons.joinToString()
    else -> v.reasons.joinToString()
}

private fun qrEventUrl(v: QrVerdict): String? = when (v) {
    is QrVerdict.ZaloLogin -> v.url
    is QrVerdict.Link -> v.url
    else -> null
}

private fun openAppSettings(ctx: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", ctx.packageName, null),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { ctx.startActivity(intent) }
}
