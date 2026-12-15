package com.example.familyprotect.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.familyprotect.BuildConfig
import com.example.familyprotect.call.LegacyCallController
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.AiVerificationBrief
import com.example.familyprotect.core.verification.VerificationCaseStore
import com.example.familyprotect.core.verification.VerificationPlanner
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.core.verification.VerificationSource
import com.example.familyprotect.ui.screens.ActivityScreen
import com.example.familyprotect.ui.screens.ApkScreen
import com.example.familyprotect.ui.screens.BankScreen
import com.example.familyprotect.ui.screens.BlockedCallScreen
import com.example.familyprotect.ui.screens.BrowserScreen
import com.example.familyprotect.ui.screens.CallingScreen
import com.example.familyprotect.ui.screens.ChatScreen
import com.example.familyprotect.ui.screens.CheckScreen
import com.example.familyprotect.ui.screens.ConsentScreen
import com.example.familyprotect.ui.screens.DontPayScreen
import com.example.familyprotect.ui.screens.FamilyScreen
import com.example.familyprotect.ui.screens.GuideScreen
import com.example.familyprotect.ui.screens.HardeningScreen
import com.example.familyprotect.ui.screens.HomeScreen
import com.example.familyprotect.ui.screens.InCallScreen
import com.example.familyprotect.ui.screens.IncomingScreen
import com.example.familyprotect.ui.screens.LinkBlockedScreen
import com.example.familyprotect.ui.screens.LostMoneyScreen
import com.example.familyprotect.ui.screens.PairScreen
import com.example.familyprotect.ui.screens.PermissionManagerScreen
import com.example.familyprotect.ui.screens.PermissionsScreen
import com.example.familyprotect.ui.screens.PrivacyScreen
import com.example.familyprotect.ui.screens.SettingsScreen
import com.example.familyprotect.ui.screens.SupportRequestScreen
import com.example.familyprotect.ui.screens.SupporterHubScreen
import com.example.familyprotect.ui.screens.SupporterHubScreen
import com.example.familyprotect.ui.screens.VerifyScreen
import com.example.familyprotect.ui.screens.ZaloScreen
import com.example.familyprotect.ui.screens.primePermissionStates
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

enum class Screen(val darkTop: Boolean = false, val darkBottom: Boolean = false) {
    Consent, Permissions, Pair,
    Home, Check, Family, Activity,
    Settings, Guide, Hardening, PermManager,
    Verify, Privacy, SupportRequest, HelperPreview, SupporterHub,
    Incoming(darkTop = true),
    InCall(darkTop = true, darkBottom = true),
    Zalo(darkTop = true),
    Calling(darkTop = true, darkBottom = true),
    DontPay,
    Link(darkTop = true),
    Apk(darkTop = true),
    Lost,
    Blocked(darkTop = true),
    Chat(darkTop = true),
    Browser,
    Bank(darkTop = true),
}

/** Which scam the chat illustration plays out. */
enum class ChatFlow { Call, Link, Apk }

/** Commands sent with `adb shell am start --es demo <name>` to set up a scene for the demo video. */
object DemoBus { var cmd by mutableStateOf<String?>(null) }

/** Screen navigation requests sent from outside Activity via `Screens.open`. */
object ScreenBus { var target by mutableStateOf<Pair<Screen, Map<String, String>>?>(null) }

/** Where a call to the child started. It decides what the calling screen lists as already done. */
enum class CallSource { Home, Call, Ble, Zalo }

class AppState(private val prefs: android.content.SharedPreferences) {
    var lang by mutableStateOf(if (prefs.getString("lang", "vi") == "en") Lang.EN else Lang.VI)
        private set
    var screen by mutableStateOf(if (prefs.getBoolean("consented", false)) Screen.Home else Screen.Consent)
        private set
    var callSource by mutableStateOf(CallSource.Home)
        private set
    var toast by mutableStateOf<String?>(null)
        private set
    var toastId by mutableIntStateOf(0)
        private set
    var chatFlow by mutableStateOf(ChatFlow.Call)
        private set
    var args by mutableStateOf<Map<String, String>>(emptyMap())
    var demoMode by mutableStateOf(false)
    var demoControlsUnlocked by mutableStateOf(false)
        private set
    var darkTopOverride by mutableStateOf<Boolean?>(null)
    var checkDraft by mutableStateOf("")
    var checkSubFlowActive by mutableStateOf(false)
    var familySubFlowActive by mutableStateOf(false)
    var activitySubFlowActive by mutableStateOf(false)
    private var versionTapCount = 0
    private var prev = Screen.Home

    fun tapVersion(): Boolean {
        if (!BuildConfig.ALLOW_DEMO_MODE) return false
        if (demoControlsUnlocked) return false
        versionTapCount++
        if (versionTapCount >= 5) {
            demoControlsUnlocked = true
            return true
        }
        return false
    }

    fun chat(f: ChatFlow) { chatFlow = f; prev = Screen.Home; screen = Screen.Chat }

    fun demo(cmd: String) {
        if (!BuildConfig.ALLOW_DEMO_MODE) return
        when (cmd) {
            "home" -> { demoMode = true; prev = Screen.Home; args = emptyMap(); checkSubFlowActive = false; familySubFlowActive = false; activitySubFlowActive = false; screen = Screen.Home }
            "blocked" -> { demoMode = true; go(Screen.Blocked) }
            "incoming" -> { demoMode = true; go(Screen.Incoming) }
            "incall" -> { demoMode = true; go(Screen.InCall) }
            "chat_call" -> { demoMode = true; chat(ChatFlow.Call) }
            "chat_link" -> { demoMode = true; chat(ChatFlow.Link) }
            "chat_apk" -> { demoMode = true; chat(ChatFlow.Apk) }
            "onboarding" -> { demoMode = false; args = mapOf("skipSplash" to "1"); screen = Screen.Consent }
            "account" -> { demoMode = true; args = emptyMap(); screen = Screen.Settings }
            "vi" -> changeLang(Lang.VI)
            "en" -> changeLang(Lang.EN)
        }
    }

    fun changeLang(l: Lang) { lang = l; prefs.edit().putString("lang", if (l == Lang.EN) "en" else "vi").apply() }

    fun go(s: Screen) {
        if (s == Screen.Home && hasPendingShare) {
            val restored = consumePendingShare()
            if (restored != null) {
                if (screen !in listOf(Screen.Calling, Screen.DontPay)) prev = screen
                checkSubFlowActive = false
                familySubFlowActive = false
                activitySubFlowActive = false
                darkTopOverride = null
                demoMode = false
                args = restored
                screen = Screen.Check
                return
            }
        }
        if (s != screen && screen !in listOf(Screen.Calling, Screen.DontPay)) prev = screen
        if (s == Screen.Home) args = emptyMap()
        if (s != Screen.Check) checkSubFlowActive = false
        if (s != Screen.Family) familySubFlowActive = false
        if (s != Screen.Activity) activitySubFlowActive = false
        darkTopOverride = null
        screen = s
    }

    fun openCheckWithPrefill(text: String, autoRun: Boolean = true) {
        args = buildMap {
            put("prefill", text)
            if (autoRun) put("autorun", "1")
        }
        go(Screen.Check)
    }

    val hasPendingShare: Boolean
        get() {
            val mode = prefs.getString("pending_share_mode", null)?.takeIf { it.isNotBlank() } ?: return false
            val savedAt = prefs.getLong("pending_share_saved_at", 0L)
            if (savedAt > 0L && System.currentTimeMillis() - savedAt > PENDING_SHARE_TTL_MS) {
                clearPendingShare()
                return false
            }
            return mode.isNotEmpty()
        }

    fun savePendingShare(
        targetArgs: Map<String, String>,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val mode = targetArgs["mode"] ?: return
        val cappedPrefill = (targetArgs["prefill"] ?: "").take(MAX_PENDING_SHARE_PREFILL_CHARS)
        prefs.edit()
            .putString("pending_share_mode", mode)
            .putString("pending_share_prefill", cappedPrefill)
            .putString("pending_share_uri", targetArgs["imageUri"] ?: "")
            .putLong("pending_share_saved_at", nowMs)
            .apply()
    }

    fun clearPendingShare() {
        prefs.edit()
            .remove("pending_share_mode")
            .remove("pending_share_prefill")
            .remove("pending_share_uri")
            .remove("pending_share_saved_at")
            .apply()
    }

    fun consumePendingShare(nowMs: Long = System.currentTimeMillis()): Map<String, String>? {
        val mode = prefs.getString("pending_share_mode", null)?.takeIf { it.isNotBlank() } ?: return null
        val savedAt = prefs.getLong("pending_share_saved_at", 0L)
        val prefill = prefs.getString("pending_share_prefill", "").orEmpty()
        val imageUri = prefs.getString("pending_share_uri", "").orEmpty()
        clearPendingShare()
        if (savedAt > 0L && nowMs - savedAt > PENDING_SHARE_TTL_MS) {
            return null
        }
        return buildMap {
            put("mode", mode)
            put("shared", "1")
            if (prefill.isNotBlank()) put("prefill", prefill)
            if (imageUri.isNotBlank()) put("imageUri", imageUri)
        }
    }

    companion object {
        const val PENDING_SHARE_TTL_MS = 10L * 60_000L
        private const val MAX_PENDING_SHARE_PREFILL_CHARS = 8_000
    }

    fun handleIncomingTarget(targetScreen: Screen, targetArgs: Map<String, String>) {
        val isShare = targetArgs["shared"] == "1" && targetScreen == Screen.Check
        if (isShare && (screen == Screen.Consent || screen == Screen.Permissions)) {
            savePendingShare(targetArgs)
            return
        }
        if (screen != Screen.Consent) {
            demoMode = false
            args = targetArgs
            go(targetScreen)
        }
    }

    fun openVerifyContact(index: Int = 0) {
        args = mapOf("contactIndex" to index.toString())
        go(Screen.Verify)
    }

    fun openVerifyContactById(contactId: String) {
        args = mapOf("contactId" to contactId)
        go(Screen.Verify)
    }

    fun openAdaptiveVerify(
        rawInput: String = "",
        result: ScamCheckResult? = null,
        contactId: String? = null,
        scenarioOverride: VerificationScenario? = null,
        source: VerificationSource = VerificationSource.MANUAL,
        aiBrief: AiVerificationBrief? = null,
    ) {
        val contacts = FamilyStore.contacts.value
        val matched = if (!contactId.isNullOrBlank()) {
            contacts.firstOrNull { it.id == contactId }
        } else {
            VerificationPlanner.matchContactForCase(rawInput, contacts)
        }
        val effectiveContactId = contactId?.takeIf { it.isNotBlank() } ?: matched?.id
        var created = AdaptiveVerificationEngine.createCase(
            rawInput = rawInput,
            result = result,
            scenarioOverride = scenarioOverride,
            claimedPersonName = matched?.name.orEmpty(),
            source = source,
            matchedContactId = effectiveContactId,
        )
        if (aiBrief != null) {
            created = AdaptiveVerificationEngine.applyAiBrief(
                current = created,
                brief = aiBrief,
                contacts = contacts,
            )
        }
        VerificationCaseStore.upsert(created)
        val redactedRaw = PrivacyPolicyEngine.redactSensitiveText(rawInput, maxLen = 1_500)
        args = buildMap {
            put("caseId", created.caseId)
            val cid = contactId?.takeIf { it.isNotBlank() } ?: created.matchedContactId
            if (!cid.isNullOrBlank()) put("contactId", cid)
            if (redactedRaw.isNotBlank()) put("rawInput", redactedRaw)
        }
        go(Screen.Verify)
    }

    fun openExistingVerifyCase(caseId: String) {
        val existing = VerificationCaseStore.findById(caseId)
        args = buildMap {
            put("caseId", caseId)
            existing?.matchedContactId?.takeIf { it.isNotBlank() }?.let { put("contactId", it) }
        }
        go(Screen.Verify)
    }

    fun openSupportPreview(
        situation: String,
        reasons: List<String>,
        recipientLinkId: String? = null,
        recipientName: String? = null,
        requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
        verificationDimensions: List<String> = emptyList(),
        caseId: String? = null,
    ) {
        val cleanDims = CollaborativeVerification.sanitizeDimensions(verificationDimensions)
        args = buildMap {
            put("mode", "preview")
            put("situation", situation)
            put("requestKind", requestKind)
            if (cleanDims.isNotEmpty()) put("dims", cleanDims.joinToString(","))
            caseId?.takeIf { it.isNotBlank() }?.let { put("caseId", it) }
            recipientLinkId?.takeIf { it.isNotBlank() }?.let { put("recipientLinkId", it) }
            recipientName?.takeIf { it.isNotBlank() }?.let { put("recipientName", it) }
            reasons.take(3).forEachIndexed { i, r -> put("r$i", r) }
        }
        go(Screen.SupportRequest)
    }

    fun openSupportDetail(requestId: String) {
        args = mapOf("mode" to "detail", "requestId" to requestId)
        go(Screen.SupportRequest)
    }

    fun call(source: CallSource) {
        callSource = source
        val reason = when (source) {
            CallSource.Home -> LegacyCallController.HOME_REASON
            CallSource.Call -> "Từ chối cuộc gọi lạ"
            CallSource.Zalo -> "Cuộc gọi Zalo từ người lạ"
            CallSource.Ble -> "Nút SOS"
        }
        val phone = if (source != CallSource.Home) args["phone"] else null
        Services.call.callFamily(reason, phone)
        go(Screen.Calling)
    }

    fun cancelCall() {
        Services.call.cancelFamilyCall()
        go(Screen.Home)
    }

    fun agree() { prefs.edit().putBoolean("consented", true).apply(); go(Screen.Permissions) }

    fun back() {
        val next = when (screen) {
            Screen.Home, Screen.Consent -> screen
            Screen.Pair -> when (prev) {
                Screen.Settings, Screen.Family, Screen.Permissions -> prev
                else -> Screen.Home
            }
            Screen.Hardening, Screen.PermManager, Screen.HelperPreview, Screen.SupporterHub -> if (prev != screen) prev else Screen.Settings
            Screen.Verify, Screen.Privacy, Screen.SupportRequest, Screen.Settings, Screen.Lost, Screen.Guide, Screen.Apk ->
                if (prev != screen) prev else Screen.Home
            else -> Screen.Home
        }
        if (next == Screen.Home) args = emptyMap()
        screen = next
    }

    fun say(msg: String) { toast = msg; toastId++ }
    fun clearToast() { toast = null }
}

@Composable
fun FamilyProtectApp() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx.getSharedPreferences("fp", Context.MODE_PRIVATE)) }
    val s = state.screen

    val view = LocalView.current
    val darkTop = state.darkTopOverride ?: s.darkTop
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTop
            isAppearanceLightNavigationBars = !s.darkBottom
        }
    }

    LaunchedEffect(Unit) { primePermissionStates(ctx.applicationContext) }

    val cmd = DemoBus.cmd
    LaunchedEffect(cmd) { if (cmd != null) { state.demo(cmd); DemoBus.cmd = null } }

    val target = ScreenBus.target
    LaunchedEffect(target) {
        if (target != null) {
            val (targetScreen, targetArgs) = target
            state.handleIncomingTarget(targetScreen, targetArgs)
            ScreenBus.target = null
        }
    }

    BackHandler(enabled = s != Screen.Home && s != Screen.Consent) { state.back() }

    val fontScaleTier by AccountStore.fontScaleFlow.collectAsState()
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, fontScaleTier) {
        Density(baseDensity.density, baseDensity.fontScale * fontScaleTier.multiplier)
    }

    CompositionLocalProvider(LocalLang provides state.lang, LocalDensity provides scaledDensity) {
        Box(Modifier.fillMaxSize().background(Fp.Bg)) {
            AnimatedContent(
                targetState = s,
                transitionSpec = {
                    val from = tabOf(initialState)
                    val to = tabOf(targetState)
                    when {
                        from != null && to != null -> {
                            val dir = if (to.ordinal > from.ordinal) 1 else -1
                            (slideInHorizontally(tween(320, easing = WarmEase)) { dir * it / 4 } +
                                fadeIn(tween(240))) togetherWith
                                (slideOutHorizontally(tween(280, easing = WarmEase)) { -dir * it / 5 } +
                                    fadeOut(tween(180)))
                        }
                        targetState in setOf(Screen.Incoming, Screen.InCall, Screen.Zalo, Screen.Calling, Screen.Link, Screen.Apk, Screen.Bank) -> {
                            (scaleIn(tween(260, easing = WarmEase), initialScale = 0.96f) + fadeIn(tween(220))) togetherWith
                                fadeOut(tween(160))
                        }
                        else -> {
                            (fadeIn(tween(260)) + slideInVertically(tween(300, easing = WarmEase)) { it / 28 }) togetherWith
                                fadeOut(tween(160))
                        }
                    }
                },
                label = "screen",
            ) { screen ->
                when (screen) {
                    Screen.Consent -> ConsentScreen(state)
                    Screen.Permissions -> PermissionsScreen(state)
                    Screen.Pair -> PairScreen(state)
                    Screen.Home -> HomeScreen(state)
                    Screen.Check -> CheckScreen(state)
                    Screen.Family -> FamilyScreen(state)
                    Screen.Activity -> ActivityScreen(state)
                    Screen.Settings -> SettingsScreen(state)
                    Screen.Guide -> GuideScreen(state)
                    Screen.Hardening -> HardeningScreen(state)
                    Screen.PermManager -> PermissionManagerScreen(state)
                    Screen.Verify -> VerifyScreen(state)
                    Screen.Privacy -> PrivacyScreen(state)
                    Screen.SupportRequest -> SupportRequestScreen(state)
                    Screen.HelperPreview, Screen.SupporterHub -> SupporterHubScreen(state)
                    Screen.Incoming -> IncomingScreen(state)
                    Screen.InCall -> InCallScreen(state)
                    Screen.Zalo -> ZaloScreen(state)
                    Screen.Calling -> CallingScreen(state)
                    Screen.DontPay -> DontPayScreen(state)
                    Screen.Link -> LinkBlockedScreen(state)
                    Screen.Apk -> ApkScreen(state)
                    Screen.Lost -> LostMoneyScreen(state)
                    Screen.Blocked -> BlockedCallScreen(state)
                    Screen.Chat -> ChatScreen(state)
                    Screen.Browser -> BrowserScreen(state)
                    Screen.Bank -> BankScreen(state)
                }
            }
            val tab = tabOf(s)
            val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            val hideNavForSubFlow = (s == Screen.Check && state.checkSubFlowActive) ||
                (s == Screen.Family && state.familySubFlowActive) ||
                (s == Screen.Activity && state.activitySubFlowActive)
            AnimatedVisibility(
                visible = tab != null && !imeOpen && !hideNavForSubFlow,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
            ) {
                if (tab != null) BottomNav(tab, { state.go(screenOf(it)) })
            }
            Toast(state, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private fun tabOf(s: Screen): Tab? = when (s) {
    Screen.Home -> Tab.Home
    Screen.Check -> Tab.Check
    Screen.Family -> Tab.Family
    Screen.Activity -> Tab.Activity
    else -> null
}

private fun screenOf(t: Tab): Screen = when (t) {
    Tab.Home -> Screen.Home
    Tab.Check -> Screen.Check
    Tab.Family -> Screen.Family
    Tab.Activity -> Screen.Activity
}

@Composable
private fun Toast(state: AppState, modifier: Modifier) {
    val msg = state.toast
    LaunchedEffect(state.toastId) {
        if (msg != null) { delay(2800); state.clearToast() }
    }
    AnimatedVisibility(
        visible = msg != null,
        modifier = modifier,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240, easing = WarmEase)) { it / 3 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 3 },
    ) {
        Row(
            Modifier
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 88.dp)
                .fillMaxWidth()
                .background(Fp.BrandDark, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FpIcons.Check, null, tint = Fp.BrandTint, modifier = Modifier.size(22.dp))
            Text(msg ?: "", style = FpType.Body, color = Fp.White)
        }
    }
}
