package com.example.familyprotect.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.ActivityKind
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.ai.VerificationAiClient
import com.example.familyprotect.core.risk.AdaptiveInterventionEngine
import com.example.familyprotect.core.risk.InterventionAction
import com.example.familyprotect.core.risk.InterventionContext
import com.example.familyprotect.core.risk.QrPayloadAnalyzer
import com.example.familyprotect.core.risk.QrPayloadType
import com.example.familyprotect.core.risk.RiskSessionManager
import com.example.familyprotect.core.risk.UrlReputationChecker
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.core.verification.VerificationSource
import com.example.familyprotect.shield.Domains
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.launch
import java.util.Locale

private sealed interface CheckStage {
    data object Hub : CheckStage
    data object TextCheck : CheckStage
    data object ScreenshotCheck : CheckStage
    data object OcrPreview : CheckStage
    data object PhoneLookup : CheckStage
    data object UrlLookup : CheckStage
    data object QrCheck : CheckStage
    data class Guided(
        val situation: GuidedSituation,
        val step: Int = 0,
        val answers: List<Int> = emptyList(),
    ) : CheckStage
    data class Result(
        val res: ScamCheckResult,
        val checkedContent: String,
        val backTo: CheckStage,
    ) : CheckStage
}

private enum class OcrStatus { LOADING, READY, EMPTY, ERROR }

private data class CheckSampleItem(
    val titleVi: String,
    val titleEn: String,
    val preview: String,
    val content: String,
)

private data class GuidedQuestion(
    val promptVi: String,
    val promptEn: String,
    val optionsVi: List<String>,
    val optionsEn: List<String>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckScreen(state: AppState) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val vi = LocalLang.current == Lang.VI
    val contacts by FamilyStore.contacts.collectAsState()

    var stage by remember { mutableStateOf<CheckStage>(CheckStage.Hub) }
    var shareHelpOpen by remember { mutableStateOf(false) }

    // Sub-flow drafts
    var textFromShare by remember { mutableStateOf(false) }
    var textFromVoice by remember { mutableStateOf(false) }
    var textEmptyError by remember { mutableStateOf(false) }
    var phoneDraft by remember { mutableStateOf("") }
    var phoneEmptyError by remember { mutableStateOf(false) }
    var urlDraft by remember { mutableStateOf("") }
    var urlEmptyError by remember { mutableStateOf(false) }
    var urlChecking by remember { mutableStateOf(false) }
    var qrDraft by remember { mutableStateOf("") }
    var qrEmptyError by remember { mutableStateOf(false) }
    var qrBusy by remember { mutableStateOf(false) }
    var qrNotice by remember { mutableStateOf<String?>(null) }

    // Screenshot & OCR Preview state
    var ocrPreviewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var ocrTextDraft by remember { mutableStateOf("") }
    var ocrStatus by remember { mutableStateOf(OcrStatus.LOADING) }
    var ocrErrorMsg by remember { mutableStateOf<String?>(null) }
    var ocrDetectedQr by remember { mutableStateOf<String?>(null) }
    var ocrFromShare by remember { mutableStateOf(false) }
    var aiVisionBusy by remember { mutableStateOf(false) }
    val aiAssistEnabled by AccountStore.aiAssistEnabledFlow.collectAsState()

    // Result utility state
    var evaluatedTextOpen by remember { mutableStateOf(false) }
    var ttsNote by remember { mutableStateOf<String?>(null) }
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

    fun startOcrFromUri(uri: Uri, shared: Boolean) {
        ocrFromShare = shared
        ocrPreviewBmp = null
        ocrTextDraft = ""
        ocrErrorMsg = null
        ocrDetectedQr = null
        ocrStatus = OcrStatus.LOADING
        stage = CheckStage.OcrPreview
        scope.launch {
            val qrScan = scanQrFromUri(ctx, uri, vi)
            if (qrScan is QrScanOutcome.Success) {
                ocrDetectedQr = qrScan.rawValue
            }
            when (val out = recognizeTextFromUri(ctx, uri, vi)) {
                is OcrOutcome.Success -> {
                    ocrPreviewBmp = out.preview
                    ocrTextDraft = out.text
                    ocrStatus = OcrStatus.READY
                }
                is OcrOutcome.Empty -> {
                    ocrPreviewBmp = out.preview
                    ocrTextDraft = ""
                    ocrStatus = OcrStatus.EMPTY
                }
                is OcrOutcome.Failure -> {
                    ocrPreviewBmp = out.preview
                    ocrTextDraft = ""
                    ocrErrorMsg = out.reason
                    ocrStatus = OcrStatus.ERROR
                }
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            startOcrFromUri(uri, shared = false)
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotBlank()) {
                state.checkDraft = spoken
                textFromVoice = true
                textFromShare = false
                textEmptyError = false
                stage = CheckStage.TextCheck
            } else {
                state.say(trText("Chưa nghe rõ nội dung nói. Bạn hãy thử lại hoặc gõ ngắn nhé.", "Didn't catch clear speech. Try again or type briefly.", vi))
            }
        }
    }

    fun launchVoiceCheck() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (vi) "vi-VN" else "en-US")
            putExtra(RecognizerIntent.EXTRA_PROMPT, trText("Hãy đọc nội dung tin nhắn hoặc yêu cầu nhận được", "Speak the message or request you received", vi))
        }
        runCatching { speechLauncher.launch(intent) }.onFailure {
            state.say(trText("Máy chưa có nhận diện giọng nói. Bạn hãy chụp ảnh hoặc dán chữ.", "Speech recognition unavailable on this device. Use a screenshot or paste text.", vi))
            stage = CheckStage.TextCheck
        }
    }

    // Handle incoming arguments (Share target text/image or internal prefill)
    val modeArg = state.args["mode"]
    val prefillArg = state.args["prefill"]
    val imageUriArg = state.args["imageUri"]
    val isSharedArg = state.args["shared"] == "1"
    val autoRunArg = state.args["autorun"] == "1"
    LaunchedEffect(modeArg, prefillArg, imageUriArg, isSharedArg, autoRunArg) {
        when {
            modeArg == "image" && !imageUriArg.isNullOrBlank() -> {
                val parsed = runCatching { Uri.parse(imageUriArg) }.getOrNull()
                if (parsed != null) startOcrFromUri(parsed, shared = true)
            }
            !prefillArg.isNullOrBlank() -> {
                val singleTokenUrl = isSharedArg && !autoRunArg &&
                    !prefillArg.contains(' ') && !prefillArg.contains('\n') &&
                    runCatching { Domains.fromUrl(prefillArg) != null }.getOrDefault(false)
                if (singleTokenUrl) {
                    urlDraft = prefillArg
                    urlEmptyError = false
                    stage = CheckStage.UrlLookup
                } else {
                    state.checkDraft = prefillArg
                    if (autoRunArg) {
                        val res = checkSuspiciousContent(prefillArg, Services.blocklist, vi)
                            .copy(sourceTag = trText("Kiểm tra nội dung văn bản", "Text content check", vi))
                        stage = CheckStage.Result(res, prefillArg, CheckStage.TextCheck)
                    } else {
                        textFromShare = isSharedArg
                        textFromVoice = false
                        textEmptyError = false
                        stage = CheckStage.TextCheck
                    }
                }
            }
        }
    }

    // Inform AppState when inside a focused sub-flow so BottomNav hides cleanly
    LaunchedEffect(stage) {
        state.checkSubFlowActive = stage != CheckStage.Hub
        if (stage !is CheckStage.Result) {
            evaluatedTextOpen = false
            ttsNote = null
        }
    }
    DisposableEffect(Unit) {
        onDispose { state.checkSubFlowActive = false }
    }

    // Dark status bar override for dark warning/danger result banners
    val resultStage = stage as? CheckStage.Result
    val darkBanner = resultStage != null && (
        resultStage.res.level == CheckLevel.HIGH_RISK ||
            resultStage.res.level == CheckLevel.NEEDS_VERIFICATION ||
            resultStage.res.level == CheckLevel.ERROR
        )
    DisposableEffect(darkBanner) {
        state.darkTopOverride = if (darkBanner) true else null
        onDispose { state.darkTopOverride = null }
    }

    // Internal back navigation across all 7 sub-screens
    BackHandler(enabled = stage != CheckStage.Hub) {
        when (val cur = stage) {
            CheckStage.Hub -> Unit
            CheckStage.TextCheck,
            CheckStage.ScreenshotCheck,
            CheckStage.PhoneLookup,
            CheckStage.UrlLookup,
            CheckStage.QrCheck,
            -> stage = CheckStage.Hub
            CheckStage.OcrPreview -> stage = CheckStage.ScreenshotCheck
            is CheckStage.Guided -> {
                stage = if (cur.step > 0) {
                    cur.copy(step = cur.step - 1, answers = cur.answers.dropLast(1))
                } else {
                    CheckStage.Hub
                }
            }
            is CheckStage.Result -> stage = cur.backTo
        }
    }

    val noPasteMsg = tr("Bộ nhớ tạm chưa có văn bản để dán", "Clipboard has no text to paste")

    fun recordAndShowResult(res: ScamCheckResult, checkedInput: String, backTo: CheckStage) {
        if (!state.demoMode && res.level != CheckLevel.ERROR && res.level != CheckLevel.INSUFFICIENT_INFO) {
            SupportRequestStore.recordActivity(
                kind = ActivityKind.MANUAL_CHECK,
                title = res.headline,
                statusLabel = res.sourceTag.ifBlank { trText("Kiểm tra thủ công", "Manual check", vi) },
                riskHigh = res.level == CheckLevel.HIGH_RISK,
                reasons = res.reasons,
                needsAttention = res.level == CheckLevel.HIGH_RISK,
            )
        }
        stage = CheckStage.Result(res, checkedInput, backTo)
    }

    fun analyzeQrPayload(rawPayload: String, backTo: CheckStage) {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) {
            qrEmptyError = true
            return
        }
        qrNotice = null
        val analysis = QrPayloadAnalyzer.analyze(trimmed, Services.blocklist, contacts, vi)
        if (analysis.type == QrPayloadType.URL) {
            qrBusy = true
            scope.launch {
                val rep = UrlReputationChecker.evaluateUrl(analysis.normalizedTarget, Services.blocklist, vi)
                val merged = QrPayloadAnalyzer.composeQrUrlResult(rep, vi)
                qrBusy = false
                recordAndShowResult(merged, trimmed, backTo)
            }
        } else {
            recordAndShowResult(analysis.result, trimmed, backTo)
        }
    }

    val qrGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            qrBusy = true
            qrNotice = null
            scope.launch {
                when (val outcome = scanQrFromUri(ctx, uri, vi)) {
                    is QrScanOutcome.Success -> {
                        qrDraft = outcome.rawValue
                        qrEmptyError = false
                        qrBusy = false
                        analyzeQrPayload(outcome.rawValue, CheckStage.QrCheck)
                    }
                    QrScanOutcome.Empty -> {
                        qrBusy = false
                        qrNotice = trText("Không thấy mã QR rõ ràng trong ảnh này. Hãy chọn ảnh chụp gần hơn.", "No QR code detected in this image. Pick a clearer screenshot.", vi)
                    }
                    QrScanOutcome.Cancelled -> qrBusy = false
                    is QrScanOutcome.Unavailable -> {
                        qrBusy = false
                        qrNotice = outcome.reason
                    }
                    is QrScanOutcome.Failure -> {
                        qrBusy = false
                        qrNotice = outcome.reason
                    }
                }
            }
        }
    }

    fun handleQuickPaste() {
        val pasted = clipboard.getText()?.text?.trim().orEmpty()
        if (pasted.isEmpty()) {
            state.say(noPasteMsg)
            textFromShare = false
            textEmptyError = false
            stage = CheckStage.TextCheck
            return
        }
        val compactDigits = pasted.replace(Regex("[\\s().+-]"), "")
        val isPlainPhone = compactDigits.length in 8..13 && compactDigits.all { it.isDigit() }
        val looksLikeSingleUrl = !pasted.contains(' ') && runCatching { Domains.fromUrl(pasted) != null }.getOrDefault(false)
        when {
            looksLikeSingleUrl -> {
                urlDraft = pasted
                urlEmptyError = false
                stage = CheckStage.UrlLookup
            }
            isPlainPhone -> {
                phoneDraft = pasted
                phoneEmptyError = false
                stage = CheckStage.PhoneLookup
            }
            else -> {
                state.checkDraft = pasted
                textFromShare = false
                textEmptyError = false
                stage = CheckStage.TextCheck
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Fp.Bg)) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                val forward = targetState != CheckStage.Hub
                if (forward) {
                    (slideInHorizontally(tween(260, easing = WarmEase)) { it / 5 } + fadeIn(tween(220))) togetherWith
                        fadeOut(tween(140))
                } else {
                    fadeIn(tween(200)) togetherWith
                        (slideOutHorizontally(tween(220, easing = WarmEase)) { it / 5 } + fadeOut(tween(140)))
                }
            },
            label = "checkHubFlow",
        ) { cur ->
            when (cur) {
                CheckStage.Hub -> CheckHubView(
                    onOpenHelp = { shareHelpOpen = true },
                    onOpenScreenshot = { stage = CheckStage.ScreenshotCheck },
                    onQuickPaste = ::handleQuickPaste,
                    onVoiceCheck = ::launchVoiceCheck,
                    onOpenText = {
                        textFromShare = false
                        textFromVoice = false
                        textEmptyError = false
                        stage = CheckStage.TextCheck
                    },
                    onOpenPhone = {
                        phoneEmptyError = false
                        stage = CheckStage.PhoneLookup
                    },
                    onOpenUrl = {
                        urlEmptyError = false
                        stage = CheckStage.UrlLookup
                    },
                    onOpenQr = {
                        qrNotice = null
                        qrEmptyError = false
                        stage = CheckStage.QrCheck
                    },
                    onStartSituation = { sit ->
                        val scenario = when (sit) {
                            GuidedSituation.FAMILY_IMPERSONATION -> VerificationScenario.FAMILY_IMPERSONATION
                            GuidedSituation.MONEY_REQUEST -> VerificationScenario.MONEY_OR_VIETQR
                            GuidedSituation.APP_INSTALL -> VerificationScenario.EXTERNAL_APP_INSTALL
                            GuidedSituation.SUSPICIOUS_CALL -> VerificationScenario.GENERAL_SUSPICIOUS
                        }
                        state.openAdaptiveVerify(
                            scenarioOverride = scenario,
                            source = VerificationSource.MANUAL,
                        )
                    },
                )

                CheckStage.TextCheck -> TextCheckView(
                    draft = state.checkDraft,
                    isShared = textFromShare,
                    fromVoice = textFromVoice,
                    emptyError = textEmptyError,
                    onDraftChange = {
                        state.checkDraft = it
                        if (textEmptyError && it.isNotBlank()) textEmptyError = false
                    },
                    onPaste = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isEmpty()) state.say(noPasteMsg)
                        else {
                            state.checkDraft = pasted
                            textEmptyError = false
                        }
                    },
                    onVoiceInput = ::launchVoiceCheck,
                    onClear = {
                        state.checkDraft = ""
                        textFromVoice = false
                        textEmptyError = false
                    },
                    onAnalyze = { content ->
                        if (content.isBlank()) {
                            textEmptyError = true
                        } else {
                            val res = checkSuspiciousContent(content, Services.blocklist, vi)
                                .copy(sourceTag = trText("Kiểm tra nội dung văn bản", "Text content check", vi))
                            recordAndShowResult(res, content, CheckStage.TextCheck)
                        }
                    },
                    onBack = { stage = CheckStage.Hub },
                )

                CheckStage.ScreenshotCheck -> ScreenshotCheckView(
                    onPickFromGallery = { galleryLauncher.launch("image/*") },
                    onTrySampleScreenshot = {
                        val (bmp, extracted) = createSampleScamScreenshot(vi)
                        ocrFromShare = false
                        ocrPreviewBmp = bmp
                        ocrTextDraft = extracted
                        ocrErrorMsg = null
                        ocrStatus = OcrStatus.READY
                        stage = CheckStage.OcrPreview
                    },
                    onOpenTextInstead = { stage = CheckStage.TextCheck },
                    onBack = { stage = CheckStage.Hub },
                )

                CheckStage.OcrPreview -> OcrPreviewView(
                    preview = ocrPreviewBmp,
                    status = ocrStatus,
                    extractedText = ocrTextDraft,
                    errorReason = ocrErrorMsg,
                    detectedQr = ocrDetectedQr,
                    fromShare = ocrFromShare,
                    aiAssistEnabled = aiAssistEnabled,
                    aiVisionBusy = aiVisionBusy,
                    onTextChange = { ocrTextDraft = it },
                    onPickAnother = { galleryLauncher.launch("image/*") },
                    onInspectDetectedQr = { qrPayload ->
                        qrDraft = qrPayload
                        analyzeQrPayload(qrPayload, CheckStage.OcrPreview)
                    },
                    onSwitchManualText = {
                        state.checkDraft = ocrTextDraft
                        stage = CheckStage.TextCheck
                    },
                    onAnalyzeWithAi = {
                        if (!aiVisionBusy) {
                            aiVisionBusy = true
                            scope.launch {
                                val hasOcrText = ocrTextDraft.isNotBlank()
                                val brief = when {
                                    state.demoMode -> null
                                    hasOcrText -> VerificationAiClient.analyzeText(
                                        rawInput = ocrTextDraft,
                                        contacts = contacts,
                                        language = if (vi) "vi" else "en",
                                        aiEnabled = aiAssistEnabled,
                                    )
                                    else -> VerificationAiClient.analyzeScreenshot(
                                        bitmap = ocrPreviewBmp,
                                        ocrText = ocrTextDraft,
                                        contacts = contacts,
                                        language = if (vi) "vi" else "en",
                                        aiEnabled = aiAssistEnabled,
                                    )
                                }
                                aiVisionBusy = false
                                val seed = ocrTextDraft.ifBlank {
                                    brief?.plainSummaryForSenior ?: trText("Ảnh chụp màn hình đáng ngờ", "Suspicious screenshot", vi)
                                }
                                val localRes = checkSuspiciousContent(seed, Services.blocklist, vi)
                                    .copy(sourceTag = trText("Đọc ảnh & tóm tắt yêu cầu", "Screenshot check", vi))
                                state.openAdaptiveVerify(
                                    rawInput = seed,
                                    result = localRes,
                                    source = VerificationSource.OCR_SCREENSHOT,
                                    aiBrief = brief,
                                )
                            }
                        }
                    },
                    onAnalyze = {
                        state.checkDraft = ocrTextDraft
                        val res = checkSuspiciousContent(ocrTextDraft, Services.blocklist, vi)
                            .copy(sourceTag = trText("Đọc chữ từ ảnh chụp màn hình (OCR)", "Screenshot text (OCR)", vi))
                        recordAndShowResult(res, ocrTextDraft, CheckStage.OcrPreview)
                    },
                    onBack = { stage = CheckStage.ScreenshotCheck },
                )

                CheckStage.PhoneLookup -> PhoneLookupView(
                    phone = phoneDraft,
                    emptyError = phoneEmptyError,
                    onPhoneChange = {
                        phoneDraft = it
                        if (phoneEmptyError && it.isNotBlank()) phoneEmptyError = false
                    },
                    onPaste = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isEmpty()) state.say(noPasteMsg)
                        else {
                            phoneDraft = pasted
                            phoneEmptyError = false
                        }
                    },
                    onClear = {
                        phoneDraft = ""
                        phoneEmptyError = false
                    },
                    onLookup = { target ->
                        if (target.isBlank()) {
                            phoneEmptyError = true
                        } else {
                            val res = checkPhoneNumber(target, Services.blocklist, contacts, vi)
                            recordAndShowResult(res, target, CheckStage.PhoneLookup)
                        }
                    },
                    onBack = { stage = CheckStage.Hub },
                )

                CheckStage.UrlLookup -> UrlLookupView(
                    url = urlDraft,
                    emptyError = urlEmptyError,
                    checking = urlChecking,
                    onUrlChange = {
                        urlDraft = it
                        if (urlEmptyError && it.isNotBlank()) urlEmptyError = false
                    },
                    onPaste = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isEmpty()) state.say(noPasteMsg)
                        else {
                            urlDraft = pasted
                            urlEmptyError = false
                        }
                    },
                    onClear = {
                        urlDraft = ""
                        urlEmptyError = false
                    },
                    onLookup = { target ->
                        if (target.isBlank()) {
                            urlEmptyError = true
                        } else if (!urlChecking) {
                            urlChecking = true
                            scope.launch {
                                val res = UrlReputationChecker.evaluateUrl(target, Services.blocklist, vi)
                                urlChecking = false
                                recordAndShowResult(res, target, CheckStage.UrlLookup)
                            }
                        }
                    },
                    onBack = { stage = CheckStage.Hub },
                )

                CheckStage.QrCheck -> QrCheckView(
                    payload = qrDraft,
                    emptyError = qrEmptyError,
                    busy = qrBusy,
                    notice = qrNotice,
                    onPayloadChange = {
                        qrDraft = it
                        qrNotice = null
                        if (qrEmptyError && it.isNotBlank()) qrEmptyError = false
                    },
                    onScanCamera = {
                        if (!qrBusy) {
                            qrBusy = true
                            qrNotice = null
                            scope.launch {
                                when (val out = scanQrFromCamera(ctx, vi)) {
                                    is QrScanOutcome.Success -> {
                                        qrDraft = out.rawValue
                                        qrEmptyError = false
                                        qrBusy = false
                                        analyzeQrPayload(out.rawValue, CheckStage.QrCheck)
                                    }
                                    QrScanOutcome.Empty -> {
                                        qrBusy = false
                                        qrNotice = trText("Chưa đọc được nội dung trong mã QR.", "Scanned QR was empty.", vi)
                                    }
                                    QrScanOutcome.Cancelled -> qrBusy = false
                                    is QrScanOutcome.Unavailable -> {
                                        qrBusy = false
                                        qrNotice = out.reason
                                    }
                                    is QrScanOutcome.Failure -> {
                                        qrBusy = false
                                        qrNotice = out.reason
                                    }
                                }
                            }
                        }
                    },
                    onPickImage = { if (!qrBusy) qrGalleryLauncher.launch("image/*") },
                    onPaste = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isEmpty()) state.say(noPasteMsg)
                        else {
                            qrDraft = pasted
                            qrEmptyError = false
                            qrNotice = null
                        }
                    },
                    onClear = {
                        qrDraft = ""
                        qrEmptyError = false
                        qrNotice = null
                    },
                    onAnalyze = { target -> analyzeQrPayload(target, CheckStage.QrCheck) },
                    onBack = { stage = CheckStage.Hub },
                )

                is CheckStage.Guided -> GuidedAssessmentView(
                    situation = cur.situation,
                    step = cur.step,
                    onSelectOption = { idx ->
                        val nextAnswers = cur.answers + idx
                        if (cur.step < 2) {
                            stage = cur.copy(step = cur.step + 1, answers = nextAnswers)
                        } else {
                            val summaryText = guidedAnswerSummary(cur.situation, nextAnswers, vi)
                            val res = assessGuidedSituation(cur.situation, nextAnswers, vi)
                            recordAndShowResult(res, summaryText, cur)
                        }
                    },
                    onBack = {
                        stage = if (cur.step > 0) {
                            cur.copy(step = cur.step - 1, answers = cur.answers.dropLast(1))
                        } else {
                            CheckStage.Hub
                        }
                    },
                )

                is CheckStage.Result -> {
                    val savedContacts by FamilyStore.contacts.collectAsState()
                    val isPaired by FamilyStore.pairedFlow.collectAsState()
                    val askCross = cur.res.level == CheckLevel.HIGH_RISK || cur.res.level == CheckLevel.NEEDS_VERIFICATION
                    CheckResultView(
                        res = cur.res,
                        checkedContent = cur.checkedContent,
                        evaluatedTextOpen = evaluatedTextOpen,
                        onToggleEvaluatedText = { evaluatedTextOpen = !evaluatedTextOpen },
                        ttsReady = ttsReady,
                        ttsEngine = ttsEngine,
                        ttsNote = ttsNote,
                        onSetTtsNote = { ttsNote = it },
                        hasTrustedContacts = savedContacts.isNotEmpty(),
                        hasActiveSupporter = isPaired || state.demoMode,
                        callActive = RiskSessionManager.snapshot()?.callActive == true,
                        onVerify = {
                            val src = when (cur.backTo) {
                                CheckStage.OcrPreview, CheckStage.ScreenshotCheck -> VerificationSource.OCR_SCREENSHOT
                                CheckStage.QrCheck -> VerificationSource.QR_VIETQR
                                CheckStage.UrlLookup -> VerificationSource.URL_CHECK
                                CheckStage.PhoneLookup -> VerificationSource.PHONE_CHECK
                                CheckStage.TextCheck -> if (textFromVoice) VerificationSource.VOICE_INPUT else VerificationSource.TEXT_CHECK
                                else -> VerificationSource.MANUAL
                            }
                            state.openAdaptiveVerify(
                                rawInput = cur.checkedContent,
                                result = cur.res,
                                source = src,
                            )
                        },
                        onAskFamily = {
                            state.openSupportPreview(
                                situation = cur.res.headline,
                                reasons = cur.res.reasons.ifEmpty { listOf(cur.res.advice) },
                                requestKind = if (askCross) {
                                    CollaborativeVerification.KIND_CROSS_VERIFICATION
                                } else {
                                    CollaborativeVerification.KIND_ALERT_SUMMARY
                                },
                            )
                        },
                        onIncident = { state.go(Screen.Lost) },
                        onBack = { stage = CheckStage.Hub },
                        onBackStep = { stage = cur.backTo },
                    )
                }
            }
        }
    }

    if (shareHelpOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { shareHelpOpen = false },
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
                Text(tr("Cách gửi nhanh từ Zalo hoặc Tin nhắn", "Quick share from Zalo or Messages"), style = FpType.Headline, color = Fp.Ink)
                Text(
                    tr("Bạn có thể kiểm tra ngay mà không cần tự gõ lại nội dung.", "Check immediately without retyping messages."),
                    style = FpType.Body,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
                )
                StepLine(1, tr("Chụp ảnh màn hình tin nhắn đáng ngờ rồi chọn nút Chọn ảnh chụp màn hình trên màn hình này.", "Take a screenshot of the message, then tap Choose a screenshot here."))
                StepLine(2, tr("Hoặc giữ ngón tay vào tin nhắn/ảnh → chọn Chia sẻ → chọn FamilyProtect.", "Or long-press any message/image → tap Share → pick FamilyProtect."))
                StepLine(3, tr("Nếu là cuộc gọi thoại, hãy dùng mục Kiểm tra theo tình huống ở bên dưới.", "If it happened over a phone call, choose Check by situation below."))
                Spacer(Modifier.height(18.dp))
                FpButton(
                    text = tr("Đã hiểu", "Got it"),
                    onClick = { shareHelpOpen = false },
                )
            }
        }
    }
}

/* ======================= HUB SCREEN ======================= */

@Composable
private fun CheckHubView(
    onOpenHelp: () -> Unit,
    onOpenScreenshot: () -> Unit,
    onQuickPaste: () -> Unit,
    onVoiceCheck: () -> Unit,
    onOpenText: () -> Unit,
    onOpenPhone: () -> Unit,
    onOpenUrl: () -> Unit,
    onOpenQr: () -> Unit,
    onStartSituation: (GuidedSituation) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        TabHeader(
            title = tr("Kiểm tra", "Check"),
            trailingLabel = tr("Cách dùng", "How to"),
            trailingIcon = FpIcons.Info,
            onTrailingClick = onOpenHelp,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))

            // A. Đưa yêu cầu hoặc tin nhắn vào kiểm tra
            WarmReveal(delayMillis = 0) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Fp.SageSoft),
                ) {
                    CheckHubGraphic(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 12.dp, y = (-8).dp)
                            .size(116.dp),
                    )
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            tr("Kiểm tra tin nhắn, ảnh hoặc số lạ", "Check a message, photo, or number"),
                            style = FpType.Display,
                            color = Fp.Ink,
                            modifier = Modifier.padding(end = 44.dp),
                        )
                        Text(
                            tr("Chụp ảnh, dán tin nhắn hoặc đọc nhanh để xem có dấu hiệu đáng ngờ hay không.", "Share a screenshot, paste text, or speak to spot warning signs."),
                            style = FpType.Small,
                            color = Fp.Ink2,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        FpButton(
                            text = tr("Chọn ảnh chụp màn hình", "Choose a screenshot"),
                            onClick = onOpenScreenshot,
                            icon = FpIcons.Image,
                            big = true,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Fp.Paper)
                                    .warmPress(onClick = onQuickPaste)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(FpIcons.Clipboard, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    tr("Dán nội dung", "Paste copied"),
                                    style = FpType.Body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = Fp.Brand,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Fp.Paper)
                                    .warmPress(onClick = onVoiceCheck)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(FpIcons.Mic, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    tr("Nói để kiểm tra", "Voice input"),
                                    style = FpType.Body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = Fp.Brand,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // B. Phương thức đưa thông tin vào (Input methods feeding Verification Session)
            WarmReveal(delayMillis = 45) {
                Column(Modifier.padding(top = 18.dp)) {
                    Text(
                        tr("Hoặc chọn loại đầu vào", "Or pick input type"),
                        style = FpType.Section,
                        color = Fp.Ink,
                        modifier = Modifier.padding(start = 2.dp, bottom = 12.dp),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CheckToolOrb(
                            icon = FpIcons.Message,
                            label = tr("Tin nhắn", "Message"),
                            onClick = onOpenText,
                            modifier = Modifier.weight(1f),
                        )
                        CheckToolOrb(
                            icon = FpIcons.PhoneSearch,
                            label = tr("Số ĐT", "Phone"),
                            onClick = onOpenPhone,
                            modifier = Modifier.weight(1f),
                        )
                        CheckToolOrb(
                            icon = FpIcons.LinkChain,
                            label = tr("Đường dẫn", "Web link"),
                            onClick = onOpenUrl,
                            modifier = Modifier.weight(1f),
                        )
                        CheckToolOrb(
                            icon = FpIcons.QrCode,
                            label = tr("Mã QR", "QR code"),
                            onClick = onOpenQr,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // C. Bắt đầu nhanh theo tình huống (Borderless Warm Alabaster grouped list — ZERO typing needed)
            WarmReveal(delayMillis = 85) {
                Column(Modifier.padding(top = 18.dp)) {
                    Text(
                        tr("Hoặc chọn tình huống bạn đang gặp", "Or pick what just happened"),
                        style = FpType.Section,
                        color = Fp.Ink,
                        modifier = Modifier.padding(start = 2.dp, bottom = 12.dp),
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Fp.Paper),
                    ) {
                        SituationRow(
                            icon = FpIcons.PhoneOff,
                            tint = Fp.Warn,
                            title = tr("Cuộc gọi đáng ngờ", "Suspicious phone call"),
                            onClick = { onStartSituation(GuidedSituation.SUSPICIOUS_CALL) },
                        )
                        Divider(start = 58.dp)
                        SituationRow(
                            icon = FpIcons.UserCheck,
                            tint = Fp.Terracotta,
                            title = tr("Có người tự xưng là người thân", "Someone claims to be family"),
                            onClick = { onStartSituation(GuidedSituation.FAMILY_IMPERSONATION) },
                        )
                        Divider(start = 58.dp)
                        SituationRow(
                            icon = FpIcons.Bank,
                            tint = Fp.Danger,
                            title = tr("Có người yêu cầu chuyển tiền", "Someone asks to send money"),
                            onClick = { onStartSituation(GuidedSituation.MONEY_REQUEST) },
                        )
                        Divider(start = 58.dp)
                        SituationRow(
                            icon = FpIcons.Package,
                            tint = Fp.Brand,
                            title = tr("Có người yêu cầu cài ứng dụng", "Someone asks to install an app"),
                            onClick = { onStartSituation(GuidedSituation.APP_INSTALL) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(BottomNavSpace + 18.dp))
        }
    }
}

@Composable
private fun CheckHubGraphic(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Restrained protective monogram curves + subtle scan corner
        val outer = Path().apply {
            moveTo(w * 0.24f, h * 0.88f)
            cubicTo(w * 0.26f, h * 0.34f, w * 0.56f, h * 0.14f, w * 0.94f, h * 0.22f)
        }
        drawPath(outer, color = Fp.Brand.copy(alpha = 0.11f), style = Stroke(width = w * 0.10f, cap = StrokeCap.Round))
        val inner = Path().apply {
            moveTo(w * 0.48f, h * 0.90f)
            cubicTo(w * 0.52f, h * 0.52f, w * 0.72f, h * 0.38f, w * 0.96f, h * 0.46f)
        }
        drawPath(inner, color = Fp.Terracotta.copy(alpha = 0.20f), style = Stroke(width = w * 0.07f, cap = StrokeCap.Round))
        drawRoundRect(
            color = Fp.Brand.copy(alpha = 0.12f),
            topLeft = Offset(w * 0.50f, h * 0.36f),
            size = Size(w * 0.30f, h * 0.34f),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 3.5f),
        )
    }
}

@Composable
private fun CheckToolOrb(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .warmPress(onClick = onClick, pressedScale = 0.95f)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Fp.Paper),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = FpType.Small.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
            color = Fp.Ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SituationRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .warmPress(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(30.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        }
        Text(
            title,
            style = FpType.Body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Medium),
            color = Fp.Ink,
            modifier = Modifier.weight(1f),
        )
        Icon(FpIcons.Chevron, contentDescription = null, tint = Fp.Ink3, modifier = Modifier.size(18.dp))
    }
}

/* ======================= SUB-SCREEN 1: TEXT CHECK ======================= */

@Composable
private fun TextCheckView(
    draft: String,
    isShared: Boolean,
    fromVoice: Boolean,
    emptyError: Boolean,
    onDraftChange: (String) -> Unit,
    onPaste: () -> Unit,
    onVoiceInput: () -> Unit,
    onClear: () -> Unit,
    onAnalyze: (String) -> Unit,
    onBack: () -> Unit,
) {
    val vi = LocalLang.current == Lang.VI
    var samplesOpen by remember { mutableStateOf(false) }
    val samples = remember(vi) {
        listOf(
            CheckSampleItem(
                titleVi = "Giả danh người thân báo đổi số mới, hỏi tiền gấp",
                titleEn = "Fake family member asking for money via new number",
                preview = "\"Mẹ ơi con đây, máy hỏng nên dùng số mới, chuyển tiền gấp cho con...\"",
                content = "Mẹ ơi con đây, máy con bị rơi mất nên dùng số mới 0909111222. Mẹ chuyển tiền gấp 15 triệu cho con nhé.",
            ),
            CheckSampleItem(
                titleVi = "Tin nhắn giả mạo ngân hàng kèm đường dẫn lạ",
                titleEn = "Fake bank SMS with unusual link",
                preview = "\"VCB thông báo tài khoản tạm khóa. Truy cập vcb-xacthuc-24h.xyz...\"",
                content = "VCB thông báo tài khoản tạm khóa. Truy cập vcb-xacthuc-24h.xyz để mở lại ngay trong 2 giờ.",
            ),
            CheckSampleItem(
                titleVi = "Tin nhắn hỏi thăm bình thường từ người nhà",
                titleEn = "Normal message from family",
                preview = "\"Mẹ ơi chiều nay 6 giờ con ghé qua ăn cơm cùng bố mẹ nhé.\"",
                content = "Mẹ ơi chiều nay 6 giờ con ghé qua ăn cơm cùng bố mẹ nhé.",
            ),
        )
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Kiểm tra tin nhắn", "Message check"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            if (isShared || fromVoice) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.BrandTint)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(if (fromVoice) FpIcons.Mic else FpIcons.Info, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                    Text(
                        if (fromVoice) {
                            tr("Đã chép lại nội dung bạn vừa đọc — kiểm tra lại chữ rồi bấm phân tích.", "Transcribed from voice — review text before analyzing.")
                        } else {
                            tr("Đã nhận nội dung từ Chia sẻ — kiểm tra lại rồi bấm phân tích.", "Received via Share — review before analyzing.")
                        },
                        style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                        color = Fp.BrandDark,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            Text(
                tr("Nội dung nhận được", "Received message"),
                style = FpType.Title,
                color = Fp.Ink,
            )
            Text(
                tr("Chỉ đánh giá dấu hiệu văn bản trên máy, không tự gửi nội dung ra ngoài.", "Evaluates text clues on this device without uploading it."),
                style = FpType.Small,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
            )
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                minLines = 4,
                maxLines = 8,
                textStyle = FpType.Body,
                isError = emptyError,
                placeholder = {
                    Text(
                        tr("Nhập hoặc dán đoạn tin nhắn tại đây...", "Enter or paste the message here..."),
                        style = FpType.Body,
                        color = Fp.Ink3,
                    )
                },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                    errorBorderColor = Fp.Danger,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (emptyError) {
                Text(
                    tr("Hãy dán hoặc nhập nội dung cần kiểm tra.", "Please paste or enter text first."),
                    style = FpType.Small,
                    color = Fp.Danger,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Row(
                Modifier.padding(top = 10.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Fp.SageSoft)
                        .warmPress(onClick = onPaste)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Clipboard, null, tint = Fp.Brand, modifier = Modifier.size(16.dp))
                    Text(tr("Dán", "Paste"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Fp.SageSoft)
                        .warmPress(onClick = onVoiceInput)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Mic, null, tint = Fp.Brand, modifier = Modifier.size(16.dp))
                    Text(tr("Đọc giọng nói", "Speak"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
                if (draft.isNotBlank()) {
                    Box(
                        Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CircleShape)
                            .background(Fp.Paper)
                            .warmPress(onClick = onClear)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(tr("Xóa", "Clear"), style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = Fp.Ink2)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            FpButton(
                text = tr("Phân tích dấu hiệu", "Analyze signs"),
                onClick = { onAnalyze(draft) },
                big = true,
            )

            Spacer(Modifier.height(22.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Thử với nội dung mẫu", "Try example messages"),
                    icon = FpIcons.Book,
                    divider = samplesOpen,
                    onClick = { samplesOpen = !samplesOpen },
                )
                AnimatedVisibility(visible = samplesOpen, enter = expandVertically(), exit = shrinkVertically()) {
                    Column {
                        samples.forEachIndexed { idx, sample ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .warmPress(onClick = {
                                        onDraftChange(sample.content)
                                        onAnalyze(sample.content)
                                    })
                                    .padding(vertical = 13.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(tr(sample.titleVi, sample.titleEn), style = FpType.Body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Medium))
                                    Text(sample.preview, style = FpType.Small, color = Fp.Ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                            }
                            if (idx < samples.lastIndex) Divider()
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/* ======================= SUB-SCREEN 2: SCREENSHOT CHECK ======================= */

@Composable
private fun ScreenshotCheckView(
    onPickFromGallery: () -> Unit,
    onTrySampleScreenshot: () -> Unit,
    onOpenTextInstead: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = tr("Ảnh chụp màn hình", "Screenshot check"), onBack = onBack)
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
                    .background(Fp.SageSoft)
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Fp.Paper),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(FpIcons.Image, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    tr("Đọc chữ trực tiếp từ ảnh trên máy", "Read text from your screenshot locally"),
                    style = FpType.Headline,
                    color = Fp.Ink,
                    textAlign = TextAlign.Center,
                )
                Text(
                    tr("Chọn ảnh chụp màn hình tin nhắn Zalo, SMS hoặc thông báo chuyển khoản. Bạn sẽ xem lại phần chữ trước khi kiểm tra.", "Select a screenshot of Zalo, SMS, or bank messages. You will review extracted text before analyzing."),
                    style = FpType.Body.copy(fontSize = 15.sp),
                    color = Fp.Ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Spacer(Modifier.height(18.dp))
                FpButton(
                    text = tr("Mở thư viện ảnh", "Open photo gallery"),
                    onClick = onPickFromGallery,
                    icon = FpIcons.Image,
                    big = true,
                )
                Spacer(Modifier.height(10.dp))
                FpButton(
                    text = tr("Thử với ảnh chụp mẫu", "Try sample screenshot"),
                    onClick = onTrySampleScreenshot,
                    tone = Tone.Outline,
                    icon = FpIcons.ScanText,
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                tr("Hoặc chia sẻ trực tiếp từ Zalo / Ảnh", "Or share directly from Zalo / Photos"),
                style = FpType.Section,
                color = Fp.Ink,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper)
                    .padding(16.dp),
            ) {
                StepLine(1, tr("Mở ảnh cần hỏi và bấm nút Chia sẻ.", "Open the screenshot and tap Share."))
                StepLine(2, tr("Chọn FamilyProtect trong danh sách ứng dụng.", "Pick FamilyProtect from the share sheet."))
                StepLine(3, tr("Ứng dụng sẽ tự trích xuất chữ để bạn xem trước rồi phân tích.", "Text is extracted locally so you can review and analyze."))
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
                    title = tr("Không có ảnh? Tự nhập hoặc dán chữ", "No screenshot? Enter or paste text"),
                    icon = FpIcons.Message,
                    divider = false,
                    onClick = onOpenTextInstead,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN 3: OCR PREVIEW ======================= */

@Composable
private fun OcrPreviewView(
    preview: Bitmap?,
    status: OcrStatus,
    extractedText: String,
    errorReason: String?,
    detectedQr: String?,
    fromShare: Boolean,
    aiAssistEnabled: Boolean = false,
    aiVisionBusy: Boolean = false,
    onTextChange: (String) -> Unit,
    onPickAnother: () -> Unit,
    onInspectDetectedQr: (String) -> Unit,
    onSwitchManualText: () -> Unit,
    onAnalyzeWithAi: () -> Unit = {},
    onAnalyze: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmAiImageDialog by remember { mutableStateOf(false) }

    if (confirmAiImageDialog) {
        AlertDialog(
            onDismissRequest = { confirmAiImageDialog = false },
            containerColor = Fp.Paper,
            title = { Text(tr("Gửi ảnh để AI hỗ trợ đọc?", "Send screenshot to AI?"), style = FpType.Title, color = Fp.Ink) },
            text = {
                Text(
                    tr(
                        "Không đọc được chữ ngay trên máy. Ảnh sẽ được gửi một lần tới dịch vụ AI để tóm tắt tình huống (không che vùng nhạy cảm bằng OCR được); máy chủ không lưu ảnh lại.",
                        "On-device text was not found. The screenshot is sent once to AI for analysis (visual data is not OCR-redacted) and not stored.",
                    ),
                    style = FpType.Small,
                    color = Fp.Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmAiImageDialog = false
                    onAnalyzeWithAi()
                }) {
                    Text(tr("Đồng ý gửi", "Send once"), color = Fp.Brand, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAiImageDialog = false }) {
                    Text(tr("Hủy", "Cancel"), color = Fp.Ink2)
                }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Xem lại chữ trong ảnh", "Review extracted text"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            if (fromShare) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.BrandTint)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(FpIcons.Info, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                    Text(
                        tr("Đã nhận ảnh từ Chia sẻ — kiểm tra lại nội dung trước khi phân tích.", "Image received via Share — review extracted text before analyzing."),
                        style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                        color = Fp.BrandDark,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            if (preview != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 190.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.Paper),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = tr("Ảnh chụp màn hình đã chọn", "Selected screenshot"),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
            }

            if (!detectedQr.isNullOrBlank()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.WarnTint)
                        .padding(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(FpIcons.QrCode, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                        Text(
                            tr("Phát hiện mã QR bên trong ảnh", "QR code detected inside screenshot"),
                            style = FpType.Title.copy(fontSize = 15.5.sp),
                            color = Fp.Warn,
                        )
                    }
                    Text(
                        detectedQr.take(90) + if (detectedQr.length > 90) "…" else "",
                        style = FpType.Small,
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                    FpButton(
                        text = tr("Kiểm tra mã QR trong ảnh", "Inspect QR inside image"),
                        onClick = { onInspectDetectedQr(detectedQr) },
                        icon = FpIcons.QrCode,
                    )
                }
            }

            when (status) {
                OcrStatus.LOADING -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Fp.Paper)
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Fp.Brand,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            tr("Đang đọc chữ trên ảnh ngay trên máy...", "Reading text on your device..."),
                            style = FpType.Body,
                            color = Fp.Ink,
                        )
                    }
                }

                OcrStatus.EMPTY, OcrStatus.ERROR -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Fp.WarnTint)
                            .padding(16.dp),
                    ) {
                        Text(
                            if (status == OcrStatus.EMPTY) {
                                tr("Không tìm thấy đoạn chữ rõ ràng trong ảnh", "No clear text detected in this image")
                            } else {
                                tr("Không thể đọc chữ từ ảnh này", "Could not read text from this image")
                            },
                            style = FpType.Title.copy(fontSize = 16.sp),
                            color = Fp.Warn,
                        )
                        Text(
                            errorReason ?: tr(
                                "Ảnh bị mờ hoặc chỉ chứa hình ảnh. Bạn có thể chọn ảnh rõ hơn hoặc tự gõ ngắn nội dung.",
                                "The image may be blurry or contain no readable text. Choose another screenshot or type the message.",
                            ),
                            style = FpType.Small,
                            color = Fp.Ink,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    FpButton(
                        text = tr("Chọn ảnh khác", "Choose another screenshot"),
                        onClick = onPickAnother,
                        icon = FpIcons.Image,
                    )
                    Spacer(Modifier.height(10.dp))
                    FpButton(
                        text = tr("Tự nhập nội dung", "Enter text manually"),
                        onClick = onSwitchManualText,
                        tone = Tone.Outline,
                    )
                    if (preview != null && aiAssistEnabled) {
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = if (aiVisionBusy) {
                                tr("Đang nhờ AI tóm tắt ảnh…", "Asking AI to summarize image…")
                            } else {
                                tr("Nhờ AI đọc giúp ảnh này", "Ask AI to read this image")
                            },
                            onClick = { confirmAiImageDialog = true },
                            tone = Tone.Neutral,
                            icon = FpIcons.ShieldOk,
                        )
                    }
                }

                OcrStatus.READY -> {
                    Text(
                        tr("Nội dung đọc được từ ảnh", "Recognized text"),
                        style = FpType.Section,
                        color = Fp.Ink,
                    )
                    Text(
                        tr("Bạn có thể sửa lại vài chữ nếu nhận diện chưa chuẩn dấu tiếng Việt.", "You can adjust minor typos before running the check."),
                        style = FpType.Small,
                        color = Fp.Ink2,
                        modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
                    )
                    OutlinedTextField(
                        value = extractedText,
                        onValueChange = onTextChange,
                        minLines = 4,
                        maxLines = 8,
                        textStyle = FpType.Body,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Fp.Paper,
                            unfocusedContainerColor = Fp.Paper,
                            focusedBorderColor = Fp.Brand,
                            unfocusedBorderColor = Fp.Line,
                            focusedTextColor = Fp.Ink,
                            unfocusedTextColor = Fp.Ink,
                            cursorColor = Fp.Brand,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    FpButton(
                        text = tr("Kiểm tra ngay", "Check now"),
                        onClick = onAnalyze,
                        big = true,
                    )
                    if (aiAssistEnabled && extractedText.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = if (aiVisionBusy) {
                                tr("Đang tóm tắt bằng AI…", "Summarizing with AI…")
                            } else {
                                tr("Tóm tắt bằng AI (chỉ gửi chữ đã che)", "AI summary (redacted text only)")
                            },
                            onClick = onAnalyzeWithAi,
                            tone = Tone.Outline,
                            icon = FpIcons.ShieldOk,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    FpButton(
                        text = tr("Chọn ảnh khác", "Pick another image"),
                        onClick = onPickAnother,
                        tone = Tone.Neutral,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN 4: PHONE NUMBER LOOKUP ======================= */

@Composable
private fun PhoneLookupView(
    phone: String,
    emptyError: Boolean,
    onPhoneChange: (String) -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    onLookup: (String) -> Unit,
    onBack: () -> Unit,
) {
    var samplesOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Tra cứu số điện thoại", "Phone number lookup"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                tr("Nhập số gọi tới hoặc nhắn tin", "Enter caller or sender number"),
                style = FpType.Title,
                color = Fp.Ink,
            )
            Text(
                tr("Đối chiếu với danh sách báo cáo lừa đảo cục bộ trên máy và danh bạ tin cậy của gia đình bạn.", "Checks the local scam report list and your saved family contacts."),
                style = FpType.Small,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            OutlinedTextField(
                value = phone,
                onValueChange = onPhoneChange,
                singleLine = true,
                textStyle = FpType.Headline.copy(fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                isError = emptyError,
                placeholder = {
                    Text(
                        tr("Ví dụ: 0899 123 456", "e.g., 0899 123 456"),
                        style = FpType.Headline.copy(fontWeight = FontWeight.Normal),
                        color = Fp.Ink3,
                    )
                },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                    errorBorderColor = Fp.Danger,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (emptyError) {
                Text(
                    tr("Hãy nhập số điện thoại cần tra cứu.", "Please enter a phone number."),
                    style = FpType.Small,
                    color = Fp.Danger,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Row(
                Modifier.padding(top = 10.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Fp.SageSoft)
                        .warmPress(onClick = onPaste)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Clipboard, null, tint = Fp.Brand, modifier = Modifier.size(16.dp))
                    Text(tr("Dán số", "Paste number"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
                if (phone.isNotBlank()) {
                    Box(
                        Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CircleShape)
                            .background(Fp.Paper)
                            .warmPress(onClick = onClear)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(tr("Xóa", "Clear"), style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = Fp.Ink2)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            FpButton(
                text = tr("Tra cứu số này", "Look up number"),
                onClick = { onLookup(phone) },
                icon = FpIcons.PhoneSearch,
                big = true,
            )

            Spacer(Modifier.height(22.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Thử với số mẫu", "Try sample numbers"),
                    icon = FpIcons.Book,
                    divider = samplesOpen,
                    onClick = { samplesOpen = !samplesOpen },
                )
                AnimatedVisibility(visible = samplesOpen, enter = expandVertically(), exit = shrinkVertically()) {
                    Column {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = {
                                    onPhoneChange("0899 123 456")
                                    onLookup("0899 123 456")
                                })
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("0899 123 456", style = FpType.Body.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium))
                                Text(tr("Số lạ mạo danh tổng đài", "Unknown number example"), style = FpType.Small, color = Fp.Ink2)
                            }
                            Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                        Divider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = {
                                    onPhoneChange("0912 345 678")
                                    onLookup("0912 345 678")
                                })
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("0912 345 678", style = FpType.Body.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium))
                                Text(tr("Số điện thoại thông thường", "Regular phone number"), style = FpType.Small, color = Fp.Ink2)
                            }
                            Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN 5: URL LOOKUP ======================= */

@Composable
private fun UrlLookupView(
    url: String,
    emptyError: Boolean,
    checking: Boolean,
    onUrlChange: (String) -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    onLookup: (String) -> Unit,
    onBack: () -> Unit,
) {
    var samplesOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Kiểm tra đường dẫn", "Link inspection"), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                tr("Đường dẫn trang web cần kiểm tra", "Website link to inspect"),
                style = FpType.Title,
                color = Fp.Ink,
            )
            Text(
                tr("Kiểm tra tên miền giả mạo ngân hàng, dịch vụ công và mở rộng link rút gọn an toàn qua máy chủ — không mở trang web trên điện thoại của bạn.", "Checks phishing domain clues locally and expands shortened redirects safely on the server without opening the page."),
                style = FpType.Small,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                minLines = 2,
                maxLines = 4,
                textStyle = FpType.Body,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                isError = emptyError,
                placeholder = {
                    Text(
                        tr("Ví dụ: vcb-xacthuc-24h.xyz", "e.g., vcb-xacthuc-24h.xyz"),
                        style = FpType.Body,
                        color = Fp.Ink3,
                    )
                },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                    errorBorderColor = Fp.Danger,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (emptyError) {
                Text(
                    tr("Hãy dán đường dẫn hoặc tên miền cần kiểm tra.", "Please paste a link or domain name."),
                    style = FpType.Small,
                    color = Fp.Danger,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Row(
                Modifier.padding(top = 10.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Fp.SageSoft)
                        .warmPress(onClick = onPaste)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Clipboard, null, tint = Fp.Brand, modifier = Modifier.size(16.dp))
                    Text(tr("Dán đường dẫn", "Paste link"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
                if (url.isNotBlank()) {
                    Box(
                        Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CircleShape)
                            .background(Fp.Paper)
                            .warmPress(onClick = onClear)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(tr("Xóa", "Clear"), style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = Fp.Ink2)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            FpButton(
                text = if (checking) {
                    tr("Đang mở rộng và kiểm tra...", "Checking redirects & reputation...")
                } else {
                    tr("Kiểm tra đường dẫn", "Inspect link")
                },
                onClick = { if (!checking) onLookup(url) },
                icon = FpIcons.LinkChain,
                big = true,
            )

            Spacer(Modifier.height(22.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Thử với đường dẫn mẫu", "Try sample links"),
                    icon = FpIcons.Book,
                    divider = samplesOpen,
                    onClick = { samplesOpen = !samplesOpen },
                )
                AnimatedVisibility(visible = samplesOpen, enter = expandVertically(), exit = shrinkVertically()) {
                    Column {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = {
                                    onUrlChange("https://vcb-xacthuc-24h.xyz")
                                    onLookup("https://vcb-xacthuc-24h.xyz")
                                })
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("vcb-xacthuc-24h.xyz", style = FpType.Body.copy(fontWeight = FontWeight.Medium))
                                Text(tr("Đường dẫn giả mạo ngân hàng", "Bank phishing lookalike"), style = FpType.Small, color = Fp.Ink2)
                            }
                            Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                        Divider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = {
                                    onUrlChange("https://dichvucong.gov.vn")
                                    onLookup("https://dichvucong.gov.vn")
                                })
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("https://dichvucong.gov.vn", style = FpType.Body.copy(fontWeight = FontWeight.Medium))
                                Text(tr("Cổng dịch vụ công chính thức", "Official government portal"), style = FpType.Small, color = Fp.Ink2)
                            }
                            Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN 5B: QR CODE CHECK ======================= */

@Composable
private fun QrCheckView(
    payload: String,
    emptyError: Boolean,
    busy: Boolean,
    notice: String?,
    onPayloadChange: (String) -> Unit,
    onScanCamera: () -> Unit,
    onPickImage: () -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    onAnalyze: (String) -> Unit,
    onBack: () -> Unit,
) {
    var samplesOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        WarmBackHeader(title = tr("Kiểm tra mã QR", "QR code check"), onBack = onBack)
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
                    .background(Fp.SageSoft)
                    .padding(18.dp),
            ) {
                Text(
                    tr("Đọc mã QR trước khi quét bằng app ngân hàng", "Inspect any QR code before scanning with your banking app"),
                    style = FpType.Headline.copy(fontSize = 18.sp, lineHeight = 24.sp),
                    color = Fp.Ink,
                )
                Text(
                    tr("Hỗ trợ mã QR đường dẫn, VietQR chuyển khoản, SMS hoặc Wi-Fi để phát hiện dấu hiệu giả mạo trước khi bạn làm theo.", "Inspects link QRs, VietQR transfers, SMS, or Wi-Fi prompts for scam clues first."),
                    style = FpType.Small,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
                )
                FpButton(
                    text = if (busy) tr("Đang xử lý mã QR...", "Reading QR code...") else tr("Quét bằng camera ngay", "Scan with camera"),
                    onClick = onScanCamera,
                    icon = FpIcons.QrCode,
                    big = true,
                )
                Spacer(Modifier.height(10.dp))
                FpButton(
                    text = tr("Chọn ảnh có mã QR từ máy", "Pick QR image from gallery"),
                    onClick = onPickImage,
                    tone = Tone.Outline,
                    icon = FpIcons.Image,
                )
            }

            if (!notice.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.WarnTint)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(FpIcons.Alert, null, tint = Fp.Warn, modifier = Modifier.size(18.dp))
                    Text(notice, style = FpType.Small, color = Fp.Warn)
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                tr("Hoặc dán chuỗi nội dung từ mã QR", "Or paste decoded QR content"),
                style = FpType.Section,
                color = Fp.Ink,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = payload,
                onValueChange = onPayloadChange,
                minLines = 2,
                maxLines = 4,
                textStyle = FpType.Body,
                isError = emptyError,
                placeholder = {
                    Text(
                        tr("Ví dụ: https://... hoặc 00020101...", "e.g., https://... or 00020101..."),
                        style = FpType.Body,
                        color = Fp.Ink3,
                    )
                },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.Line,
                    errorBorderColor = Fp.Danger,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (emptyError) {
                Text(
                    tr("Hãy quét ảnh hoặc dán nội dung mã QR trước.", "Scan or paste QR content first."),
                    style = FpType.Small,
                    color = Fp.Danger,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Row(
                Modifier.padding(top = 10.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Fp.SageSoft)
                        .warmPress(onClick = onPaste)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Clipboard, null, tint = Fp.Brand, modifier = Modifier.size(16.dp))
                    Text(tr("Dán", "Paste"), style = FpType.Small.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
                if (payload.isNotBlank()) {
                    Box(
                        Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CircleShape)
                            .background(Fp.Paper)
                            .warmPress(onClick = onClear)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(tr("Xóa", "Clear"), style = FpType.Small.copy(fontWeight = FontWeight.Medium), color = Fp.Ink2)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            FpButton(
                text = tr("Kiểm tra nội dung QR", "Inspect QR content"),
                onClick = { if (!busy) onAnalyze(payload) },
                icon = FpIcons.QrCode,
                big = true,
            )

            Spacer(Modifier.height(20.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Thử với mẫu QR lừa đảo", "Try sample QR payloads"),
                    icon = FpIcons.Book,
                    divider = samplesOpen,
                    onClick = { samplesOpen = !samplesOpen },
                )
                AnimatedVisibility(visible = samplesOpen, enter = expandVertically(), exit = shrinkVertically()) {
                    Column {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = {
                                    val sampleUrl = "https://vcb-xacthuc.xyz/dang-nhap"
                                    onPayloadChange(sampleUrl)
                                    onAnalyze(sampleUrl)
                                })
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("QR dẫn tới trang giả mạo ngân hàng", "QR linking to phishing page"), style = FpType.Body.copy(fontWeight = FontWeight.Medium))
                                Text("https://vcb-xacthuc.xyz/dang-nhap", style = FpType.Small, color = Fp.Ink2)
                            }
                            Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                        Divider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .warmPress(onClick = {
                                    val sampleVietQr = "00020101021238540010A00000072701240006970436011010123456780208QRIBFTTA530370454065000005802VN62200816Nop phi xac minh6304ABCD"
                                    onPayloadChange(sampleVietQr)
                                    onAnalyze(sampleVietQr)
                                })
                                .padding(vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("VietQR yêu cầu chuyển 500.000đ nộp phí xác minh", "VietQR transfer asking verification fee"), style = FpType.Body.copy(fontWeight = FontWeight.Medium))
                                Text(tr("000201... (VietQR 500.000 VNĐ)", "000201... (VietQR 500,000 VND)"), style = FpType.Small, color = Fp.Ink2)
                            }
                            Text(tr("Thử", "Try"), style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN 6: GUIDED RISK ASSESSMENT (ZERO TYPING) ======================= */

private fun guidedSituationTitle(situation: GuidedSituation, vi: Boolean): String = when (situation) {
    GuidedSituation.SUSPICIOUS_CALL -> if (vi) "Cuộc gọi đáng ngờ" else "Suspicious call"
    GuidedSituation.FAMILY_IMPERSONATION -> if (vi) "Người tự xưng người thân" else "Family impersonation"
    GuidedSituation.MONEY_REQUEST -> if (vi) "Yêu cầu chuyển tiền" else "Money transfer request"
    GuidedSituation.APP_INSTALL -> if (vi) "Yêu cầu cài ứng dụng" else "App install request"
}

private fun questionsForSituation(situation: GuidedSituation): List<GuidedQuestion> = when (situation) {
    GuidedSituation.SUSPICIOUS_CALL -> listOf(
        GuidedQuestion(
            promptVi = "Người gọi tự xưng là ai?",
            promptEn = "Who did the caller claim to be?",
            optionsVi = listOf("Công an, tòa án hoặc viện kiểm sát", "Nhân viên ngân hàng, điện lực hoặc nhà mạng", "Người lạ không rõ hoặc chào mời dịch vụ"),
            optionsEn = listOf("Police, court, or prosecutor", "Bank, utility, or mobile carrier staff", "Unknown caller or service offer"),
        ),
        GuidedQuestion(
            promptVi = "Người đó yêu cầu bạn làm gì?",
            promptEn = "What did they ask you to do?",
            optionsVi = listOf("Chuyển tiền xác minh hoặc giữ bí mật không báo ai", "Đọc mã OTP hoặc bấm vào đường dẫn gửi kèm", "Chỉ hỏi thăm thông tin chung, chưa đòi tiền"),
            optionsEn = listOf("Send verification money or keep it secret", "Share OTP or open a link", "General inquiry without asking for money"),
        ),
        GuidedQuestion(
            promptVi = "Bạn đã thực hiện bước nào chưa?",
            promptEn = "Have you completed any step yet?",
            optionsVi = listOf("Đã chuyển tiền hoặc đã đọc mã OTP", "Chưa — tôi đang giữ máy hoặc vừa tắt máy", "Không liên quan tài chính"),
            optionsEn = listOf("Already transferred money or shared OTP", "No — still deciding or hung up", "Not financial"),
        ),
    )

    GuidedSituation.FAMILY_IMPERSONATION -> listOf(
        GuidedQuestion(
            promptVi = "Họ liên hệ với bạn bằng cách nào?",
            promptEn = "How did they contact you?",
            optionsVi = listOf("Số điện thoại mới hoặc tài khoản Zalo/Facebook mới", "Tài khoản quen từ trước của người thân", "Gọi trực tiếp từ số đã lưu trong máy"),
            optionsEn = listOf("New phone number or new chat account", "Existing chat account of a relative", "Call from a saved phone number"),
        ),
        GuidedQuestion(
            promptVi = "Họ có hỏi vay hoặc nhờ chuyển tiền gấp không?",
            promptEn = "Are they asking for urgent money?",
            optionsVi = listOf("Có — bảo đang kẹt gấp hoặc cần chuyển ngay", "Hỏi việc cá nhân bình thường, không nhắc tới tiền", "Rủ làm công việc hay nhận quà"),
            optionsEn = listOf("Yes — claims an urgent emergency", "Normal check-in without money", "Offering a job or prize"),
        ),
        GuidedQuestion(
            promptVi = "Khi bạn đề nghị gọi nói chuyện lại thì sao?",
            promptEn = "What happens if you ask to call back?",
            optionsVi = listOf("Từ chối nghe máy, viện lý do hỏng mic / đang bận", "Chỉ muốn nhắn tin, hối chuyển tiền sớm", "Nghe máy nói chuyện bình thường"),
            optionsEn = listOf("Refuses calls citing broken phone / busy", "Pushes to text only and transfer quickly", "Answers normally"),
        ),
    )

    GuidedSituation.MONEY_REQUEST -> listOf(
        GuidedQuestion(
            promptVi = "Khoản tiền được yêu cầu để làm gì?",
            promptEn = "What is the money requested for?",
            optionsVi = listOf("Giúp người quen / con cháu đang hỏi gấp qua tin nhắn", "Nộp phí nhận thưởng, xác minh tài khoản hoặc tiền phạt", "Mua hàng / thanh toán hóa đơn quen thuộc"),
            optionsEn = listOf("Helping a relative from an urgent chat", "Prize fee, account unlock, or fine", "Regular bill or known purchase"),
        ),
        GuidedQuestion(
            promptVi = "Bạn có bị thúc giục chuyển ngay lập tức không?",
            promptEn = "Are you pressured to transfer immediately?",
            optionsVi = listOf("Có — giục chuyển trong vài phút kẻo trễ / bị khóa", "Chưa rõ, đang phân vân muốn hỏi lại cho chắc", "Không — hoàn toàn chủ động thời gian"),
            optionsEn = listOf("Yes — pressured within minutes", "Unsure, want to double-check", "No time pressure"),
        ),
        GuidedQuestion(
            promptVi = "Hiện tại bạn đã chuyển tiền chưa?",
            promptEn = "Have you already sent the money?",
            optionsVi = listOf("Đã chuyển tiền rồi", "Chưa chuyển — tôi dừng lại kiểm tra trước"),
            optionsEn = listOf("Already transferred", "Not yet — checking first"),
        ),
    )

    GuidedSituation.APP_INSTALL -> listOf(
        GuidedQuestion(
            promptVi = "Ứng dụng được hướng dẫn tải từ đâu?",
            promptEn = "Where were you told to download the app from?",
            optionsVi = listOf("Từ đường dẫn gửi qua Zalo/SMS hoặc file .apk", "Người gọi lạ bảo mở trình duyệt tải app dịch vụ công / ngân hàng", "Từ cửa hàng CH Play chính thức"),
            optionsEn = listOf("Link in Zalo/SMS or an .apk file", "Unknown caller guiding browser download", "Official Google Play Store"),
        ),
        GuidedQuestion(
            promptVi = "Bạn đã cài ứng dụng đó lên máy chưa?",
            promptEn = "Have you installed that app yet?",
            optionsVi = listOf("Đã cài vào điện thoại rồi", "Chưa cài — mới nhận link hoặc đang hỏi"),
            optionsEn = listOf("Already installed it", "Not installed yet"),
        ),
        GuidedQuestion(
            promptVi = "Ứng dụng hoặc người hướng dẫn có bảo bật thêm quyền lạ không?",
            promptEn = "Did they ask you to turn on unusual permissions?",
            optionsVi = listOf("Có — bảo bật Trợ năng, Nguồn không xác định hoặc đọc màn hình", "Chưa thấy hỏi quyền đặc biệt"),
            optionsEn = listOf("Yes — Accessibility, Unknown Sources, or screen access", "No special permissions asked"),
        ),
    )
}

private fun guidedAnswerSummary(situation: GuidedSituation, answers: List<Int>, vi: Boolean): String {
    val questions = questionsForSituation(situation)
    return questions.mapIndexed { idx, q ->
        val choiceIdx = answers.getOrNull(idx) ?: 0
        val prompt = if (vi) q.promptVi else q.promptEn
        val opts = if (vi) q.optionsVi else q.optionsEn
        val ans = opts.getOrElse(choiceIdx) { "" }
        "• $prompt\n  → $ans"
    }.joinToString("\n")
}

@Composable
private fun GuidedAssessmentView(
    situation: GuidedSituation,
    step: Int,
    onSelectOption: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val vi = LocalLang.current == Lang.VI
    val questions = remember(situation) { questionsForSituation(situation) }
    val q = questions[step.coerceIn(0, questions.lastIndex)]
    val options = if (vi) q.optionsVi else q.optionsEn

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        WarmBackHeader(title = guidedSituationTitle(situation, vi), onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(questions.size) { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(if (i <= step) Fp.Brand else Fp.BgDeep),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                tr("Câu ${step + 1} / ${questions.size}", "Step ${step + 1} of ${questions.size}"),
                style = FpType.Small.copy(fontWeight = FontWeight.SemiBold),
                color = Fp.Brand,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (vi) q.promptVi else q.promptEn,
                style = FpType.Display.copy(fontSize = 22.sp, lineHeight = 29.sp),
                color = Fp.Ink,
            )
            Spacer(Modifier.height(18.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                options.forEachIndexed { idx, optText ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Fp.Paper)
                            .warmPress(onClick = { onSelectOption(idx) })
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            optText,
                            style = FpType.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
                            color = Fp.Ink,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(FpIcons.Chevron, contentDescription = null, tint = Fp.Ink3, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ======================= SUB-SCREEN 7: UNIFIED CHECK RESULT ======================= */

@Composable
private fun CheckResultView(
    res: ScamCheckResult,
    checkedContent: String,
    evaluatedTextOpen: Boolean,
    onToggleEvaluatedText: () -> Unit,
    ttsReady: Boolean,
    ttsEngine: TextToSpeech?,
    ttsNote: String?,
    onSetTtsNote: (String?) -> Unit,
    hasTrustedContacts: Boolean = true,
    hasActiveSupporter: Boolean = false,
    callActive: Boolean = false,
    onVerify: () -> Unit,
    onAskFamily: () -> Unit,
    onIncident: () -> Unit,
    onBack: () -> Unit,
    onBackStep: () -> Unit,
) {
    val vi = LocalLang.current == Lang.VI
    val decision = remember(res, checkedContent, hasTrustedContacts, hasActiveSupporter, callActive) {
        AdaptiveInterventionEngine.decide(
            result = res,
            rawInput = checkedContent,
            context = InterventionContext(
                callActive = callActive,
                hasTrustedContacts = hasTrustedContacts,
                hasActiveSupporter = hasActiveSupporter,
            ),
        )
    }
    val (bannerBg, bannerFg, reasonTint) = when (res.level) {
        CheckLevel.HIGH_RISK -> Triple(Fp.Danger, Fp.White, Fp.Danger)
        CheckLevel.NEEDS_VERIFICATION -> Triple(Fp.Warn, Fp.White, Fp.Warn)
        CheckLevel.INSUFFICIENT_INFO -> Triple(Fp.BgDeep, Fp.Ink, Fp.Ink2)
        CheckLevel.NO_KNOWN_SIGN -> Triple(Fp.BrandTint, Fp.Ink, Fp.Brand)
        CheckLevel.ERROR -> Triple(Fp.Ink, Fp.White, Fp.Danger)
    }
    val adviceColor = if (res.level == CheckLevel.NO_KNOWN_SIGN || res.level == CheckLevel.INSUFFICIENT_INFO) {
        Fp.Ink2
    } else {
        Fp.White.copy(alpha = 0.92f)
    }

    Column(Modifier.fillMaxSize().background(Fp.Bg).navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(bannerBg)
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            ) {
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .warmPress(onClick = onBackStep)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(FpIcons.Back, contentDescription = null, tint = bannerFg, modifier = Modifier.size(20.dp))
                    Text(tr("Quay lại", "Back"), style = FpType.Button.copy(fontSize = 15.5.sp), color = bannerFg)
                }
                Column(Modifier.padding(start = 8.dp, top = 4.dp)) {
                    if (res.sourceTag.isNotBlank()) {
                        Text(
                            res.sourceTag,
                            style = FpType.Small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                            color = adviceColor,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Text(res.headline, style = FpType.Display, color = bannerFg)
                    Text(res.advice, style = FpType.Body, color = adviceColor, modifier = Modifier.padding(top = 8.dp))
                }
            }

            Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                val notice = res.truncationNotice ?: if (res.analysisStatus != AnalysisStatus.COMPLETE && res.checksUnavailable.isNotEmpty()) {
                    tr(
                        "Kiểm tra một phần — chưa thực hiện được bước: ${res.checksUnavailable.joinToString(", ")}",
                        "Partial analysis — unavailable checks: ${res.checksUnavailable.joinToString(", ")}",
                    )
                } else {
                    null
                }
                if (!notice.isNullOrBlank()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Fp.WarnTint)
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(FpIcons.Alert, contentDescription = null, tint = Fp.Warn, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                        Text(notice, style = FpType.Small, color = Fp.Ink)
                    }
                    Spacer(Modifier.height(16.dp))
                }
                val policyAccent = when (decision.action) {
                    InterventionAction.OPEN_INCIDENT_RESPONSE,
                    InterventionAction.PAUSE_AND_VERIFY_IN_SESSION -> Fp.Danger
                    InterventionAction.OPEN_OFFICIAL_CHANNEL,
                    InterventionAction.LAUNCH_DIRECT_VERIFICATION,
                    InterventionAction.LAUNCH_CROSS_VERIFICATION -> if (res.level == CheckLevel.HIGH_RISK) Fp.Danger else Fp.Warn
                    InterventionAction.REQUEST_MORE_CONTEXT,
                    InterventionAction.GENTLE_REMINDER -> Fp.Brand
                    InterventionAction.NO_INTERRUPTION -> Fp.Brand
                }
                Text(
                    if (vi) decision.headlineVi else decision.headlineEn,
                    style = FpType.Title,
                    color = policyAccent,
                )
                Text(
                    if (vi) decision.rationaleVi else decision.rationaleEn,
                    style = FpType.Body,
                    color = Fp.Ink2,
                    modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
                )

                when (decision.action) {
                    InterventionAction.OPEN_INCIDENT_RESPONSE -> {
                        FpButton(
                            text = if (vi) decision.primaryCtaVi else decision.primaryCtaEn,
                            onClick = onIncident,
                            big = true,
                            tone = Tone.Danger,
                            icon = FpIcons.Alert,
                        )
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Gọi người thân ngay", "Call saved family"),
                            onClick = onVerify,
                            tone = Tone.Outline,
                            icon = FpIcons.Phone,
                        )
                    }
                    InterventionAction.PAUSE_AND_VERIFY_IN_SESSION -> {
                        FpButton(
                            text = tr("Kiểm tra ngay", "Check now"),
                            onClick = onVerify,
                            big = true,
                            tone = Tone.Danger,
                            icon = FpIcons.ShieldOk,
                        )
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Nhờ người thân giúp", "Ask family for help"),
                            onClick = onAskFamily,
                            tone = Tone.Outline,
                            icon = FpIcons.Send,
                        )
                    }
                    InterventionAction.LAUNCH_CROSS_VERIFICATION -> {
                        FpButton(
                            text = tr("Nhờ người thân giúp", "Ask family for help"),
                            onClick = onAskFamily,
                            big = true,
                            tone = Tone.Primary,
                            icon = FpIcons.Send,
                        )
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Gọi số đã lưu", "Call saved number"),
                            onClick = onVerify,
                            tone = Tone.Outline,
                            icon = FpIcons.Phone,
                        )
                    }
                    InterventionAction.OPEN_OFFICIAL_CHANNEL,
                    InterventionAction.LAUNCH_DIRECT_VERIFICATION -> {
                        FpButton(
                            text = tr("Kiểm tra ngay", "Check now"),
                            onClick = onVerify,
                            big = true,
                            tone = if (res.level == CheckLevel.HIGH_RISK) Tone.Danger else Tone.Primary,
                            icon = FpIcons.ShieldOk,
                        )
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Nhờ người thân giúp", "Ask family for help"),
                            onClick = onAskFamily,
                            tone = Tone.Outline,
                            icon = FpIcons.Send,
                        )
                    }
                    InterventionAction.REQUEST_MORE_CONTEXT -> {
                        FpButton(
                            text = if (vi) decision.primaryCtaVi else decision.primaryCtaEn,
                            onClick = onBackStep,
                            big = true,
                            tone = Tone.Primary,
                            icon = FpIcons.Search,
                        )
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Gọi số đã lưu", "Call saved number"),
                            onClick = onVerify,
                            tone = Tone.Outline,
                            icon = FpIcons.Phone,
                        )
                    }
                    InterventionAction.GENTLE_REMINDER,
                    InterventionAction.NO_INTERRUPTION -> {
                        FpButton(
                            text = if (vi) decision.primaryCtaVi else decision.primaryCtaEn,
                            onClick = onVerify,
                            tone = Tone.Outline,
                            icon = FpIcons.Phone,
                        )
                        Spacer(Modifier.height(10.dp))
                        FpButton(
                            text = tr("Nhờ người thân xem", "Ask family to review"),
                            onClick = onAskFamily,
                            tone = Tone.Neutral,
                            icon = FpIcons.Send,
                        )
                    }
                }

                if (res.reasons.isNotEmpty()) {
                    var reasonsExpanded by remember(res) { mutableStateOf(false) }
                    Spacer(Modifier.height(18.dp))
                    Divider()
                    CollapsibleDisclosure(
                        title = tr("Vì sao có đánh giá này?", "Why this assessment?"),
                        expanded = reasonsExpanded,
                        onToggle = { reasonsExpanded = !reasonsExpanded },
                    ) {
                        res.reasons.forEachIndexed { i, reason ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text("${i + 1}.", style = FpType.Small.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = reasonTint)
                                Text(reason, style = FpType.Small, color = Fp.Ink, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(CircleShape)
                        .background(Fp.Paper)
                        .warmPress(onClick = {
                            val speechText = buildString {
                                append(res.headline).append(". ").append(res.advice)
                                if (res.reasons.isNotEmpty()) {
                                    append(" Lý do: ").append(res.reasons.joinToString(". "))
                                }
                            }
                            if (ttsReady && ttsEngine != null) {
                                onSetTtsNote(null)
                                ttsEngine.speak(speechText, TextToSpeech.QUEUE_FLUSH, null, "fp-result")
                            } else {
                                onSetTtsNote(
                                    if (vi) "Thiết bị chưa bật giọng đọc tiếng Việt; hãy xem trực tiếp kết luận ở trên."
                                    else "Vietnamese voice reading is unavailable on this device.",
                                )
                            }
                        })
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(FpIcons.Speaker, null, tint = Fp.Brand, modifier = Modifier.size(18.dp))
                    Text(tr("Đọc cho tôi nghe", "Read aloud"), style = FpType.Label.copy(fontWeight = FontWeight.Medium), color = Fp.Brand)
                }
                if (ttsNote != null) {
                    Text(ttsNote, style = FpType.Small, color = Fp.Warn, modifier = Modifier.padding(top = 6.dp))
                }

                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Fp.Paper)
                        .padding(horizontal = 16.dp),
                ) {
                    if (checkedContent.isNotBlank()) {
                        EditorialRow(
                            title = tr("Xem nội dung đã kiểm tra", "View checked input"),
                            icon = FpIcons.Eye,
                            divider = true,
                            onClick = onToggleEvaluatedText,
                        )
                        AnimatedVisibility(visible = evaluatedTextOpen, enter = expandVertically(), exit = shrinkVertically()) {
                            Text(
                                checkedContent,
                                style = FpType.Small,
                                color = Fp.Ink2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Fp.BgDeep.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                            )
                        }
                    }
                    if (!res.urgentIncident) {
                        EditorialRow(
                            title = tr("Tôi đã gặp sự cố", "I already faced an incident"),
                            sub = tr("Đã chuyển tiền hoặc đã cài ứng dụng lạ", "Already transferred money or installed an unfamiliar app"),
                            icon = FpIcons.Alert,
                            iconTint = Fp.Danger,
                            onClick = onIncident,
                        )
                    }
                    EditorialRow(
                        title = tr("Về trung tâm Xác minh", "Back to Verification Hub"),
                        icon = FpIcons.ShieldOk,
                        divider = false,
                        onClick = onBack,
                    )
                }
            }
        }
    }
}

private fun trText(viText: String, enText: String, vi: Boolean): String = if (vi) viText else enText
