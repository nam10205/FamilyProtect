package com.example.familyprotect.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.familyprotect.core.Services
import com.example.familyprotect.ui.screens.ApkScreen
import com.example.familyprotect.ui.screens.BankScreen
import com.example.familyprotect.ui.screens.BlockedCallScreen
import com.example.familyprotect.ui.screens.BrowserScreen
import com.example.familyprotect.ui.screens.ChatScreen
import com.example.familyprotect.ui.screens.CallingScreen
import com.example.familyprotect.ui.screens.ConsentScreen
import com.example.familyprotect.ui.screens.DontPayScreen
import com.example.familyprotect.ui.screens.FakeFriendScreen
import com.example.familyprotect.ui.screens.FamilyScreen
import com.example.familyprotect.ui.screens.InCallScreen
import com.example.familyprotect.ui.screens.IncomingScreen
import com.example.familyprotect.ui.screens.LinkBlockedScreen
import com.example.familyprotect.ui.screens.LostMoneyScreen
import com.example.familyprotect.ui.screens.ActivityScreen
import com.example.familyprotect.ui.screens.GuideScreen
import com.example.familyprotect.ui.screens.HomeScreen
import com.example.familyprotect.ui.screens.PairScreen
import com.example.familyprotect.ui.screens.PermissionsScreen
import com.example.familyprotect.ui.screens.QrResultScreen
import com.example.familyprotect.ui.screens.QrScanScreen
import com.example.familyprotect.ui.screens.primePermissionStates
import com.example.familyprotect.ui.screens.SettingsScreen
import com.example.familyprotect.ui.screens.ZaloScreen
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

enum class Screen(val darkTop: Boolean = true, val darkBottom: Boolean = false) {
    Consent(darkTop = false), Permissions, Pair, Home, Activity, Family, Settings, Guide,
    Incoming, InCall(darkBottom = true), Zalo, Calling(darkBottom = true),
    DontPay(darkTop = false), Link(darkTop = false), Apk(darkTop = false), Lost,
    Blocked, Chat, Browser(darkTop = false), Bank, FakeFriend(darkTop = false),
    QrScan, QrResult(darkTop = false),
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
    private var versionTapCount = 0
    private var prev = Screen.Home

    fun tapVersion(): Boolean {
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
        when (cmd) {
            "home" -> { demoMode = true; prev = Screen.Home; args = emptyMap(); screen = Screen.Home }
            "blocked" -> { demoMode = true; go(Screen.Blocked) }
            "incoming" -> { demoMode = true; go(Screen.Incoming) }
            "incall" -> { demoMode = true; go(Screen.InCall) }
            "chat_call" -> { demoMode = true; chat(ChatFlow.Call) }
            "chat_link" -> { demoMode = true; chat(ChatFlow.Link) }
            "chat_apk" -> { demoMode = true; chat(ChatFlow.Apk) }
            "fake_friend" -> {
                demoMode = true
                args = mapOf("name" to "Minh Nguyễn", "contact" to "Minh", "phone" to "0912345678")
                go(Screen.FakeFriend)
            }
            "qr_scan" -> {
                demoMode = true
                args = emptyMap()
                go(Screen.QrScan)
            }
            "qr_zalo" -> {
                demoMode = true
                args = mapOf("raw" to "https://id.zalo.me/account?continue=x")
                go(Screen.QrResult)
            }
            "vi" -> changeLang(Lang.VI)
            "en" -> changeLang(Lang.EN)
        }
    }

    fun changeLang(l: Lang) { lang = l; prefs.edit().putString("lang", if (l == Lang.EN) "en" else "vi").apply() }

    fun go(s: Screen) {
        if (s != screen && screen !in listOf(Screen.Calling, Screen.DontPay)) prev = screen
        if (s == Screen.Home) args = emptyMap()
        screen = s
    }

    fun call(source: CallSource) {
        callSource = source
        val reason = when (source) {
            CallSource.Home -> "Bố/mẹ bấm gọi con"
            CallSource.Call -> "Từ chối cuộc gọi lạ"
            CallSource.Zalo -> "Cuộc gọi Zalo từ người lạ"
            CallSource.Ble -> "Nút SOS"
        }
        val phone = if (source != CallSource.Home) args["phone"] else null
        // The demo video plays the call screen without touching the real call stack.
        if (!demoMode) Services.call.callFamily(reason, phone)
        go(Screen.Calling)
    }

    fun agree() { prefs.edit().putBoolean("consented", true).apply(); go(Screen.Permissions) }

    fun back() {
        val next = when (screen) {
            Screen.Home, Screen.Consent -> screen
            Screen.Pair -> if (prev == Screen.Settings) Screen.Settings else Screen.Home
            Screen.Lost, Screen.Guide, Screen.Apk -> if (prev != screen) prev else Screen.Home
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

    // Status and nav bar icons follow the colour of what sits under them.
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !s.darkTop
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
            if (state.screen != Screen.Consent) {
                state.demoMode = false
                state.args = targetArgs
                state.go(targetScreen)
            }
            ScreenBus.target = null
        }
    }

    BackHandler(enabled = s != Screen.Home && s != Screen.Consent) { state.back() }

    CompositionLocalProvider(LocalLang provides state.lang) {
        Box(Modifier.fillMaxSize().background(Fp.Bg)) {
            AnimatedContent(
                targetState = s,
                transitionSpec = {
                    val from = tabOf(initialState)
                    val to = tabOf(targetState)
                    if (from != null && to != null) {
                        // Tab to tab: both pages move together by a full width, like dragging one page off and the next one in.
                        val dir = if (to.ordinal > from.ordinal) 1 else -1
                        slideInHorizontally(tween(360, easing = TabEase)) { dir * it } togetherWith
                            slideOutHorizontally(tween(360, easing = TabEase)) { -dir * it }
                    } else {
                        (fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 40 }) togetherWith fadeOut(tween(160))
                    }
                },
                label = "screen",
            ) { screen ->
                when (screen) {
                    Screen.Consent -> ConsentScreen(state)
                    Screen.Permissions -> PermissionsScreen(state)
                    Screen.Pair -> PairScreen(state)
                    Screen.Home -> HomeScreen(state)
                    Screen.Activity -> ActivityScreen(state)
                    Screen.Family -> FamilyScreen(state)
                    Screen.Settings -> SettingsScreen(state)
                    Screen.Guide -> GuideScreen(state)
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
                    Screen.FakeFriend -> FakeFriendScreen(state)
                    Screen.QrScan -> QrScanScreen(state)
                    Screen.QrResult -> QrResultScreen(state)
                }
            }
            // The tab bar lives outside the animated pages so it stays put while they slide.
            val tab = tabOf(s)
            if (tab != null) BottomNav(tab, { state.go(screenOf(it)) }, Modifier.align(Alignment.BottomCenter))
            Toast(state, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private val TabEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private fun tabOf(s: Screen): Tab? = when (s) {
    Screen.Home -> Tab.Home
    Screen.Activity -> Tab.Activity
    Screen.Family -> Tab.Family
    Screen.Settings -> Tab.Settings
    else -> null
}

private fun screenOf(t: Tab): Screen = when (t) {
    Tab.Home -> Screen.Home
    Tab.Activity -> Screen.Activity
    Tab.Family -> Screen.Family
    Tab.Settings -> Screen.Settings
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
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
    ) {
        Row(
            Modifier
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
                .fillMaxWidth()
                .background(Color(0xFF2B2D31), RoundedCornerShape(12.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FpIcons.Check, null, tint = Color(0xFF7DDB9B), modifier = Modifier.size(24.dp))
            Text(msg ?: "", style = FpType.Body, color = Fp.White)
        }
    }
}
