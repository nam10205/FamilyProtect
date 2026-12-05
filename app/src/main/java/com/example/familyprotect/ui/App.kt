package com.example.familyprotect.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.familyprotect.ui.screens.ApkScreen
import com.example.familyprotect.ui.screens.CallingScreen
import com.example.familyprotect.ui.screens.ConsentScreen
import com.example.familyprotect.ui.screens.DontPayScreen
import com.example.familyprotect.ui.screens.FamilyScreen
import com.example.familyprotect.ui.screens.InCallScreen
import com.example.familyprotect.ui.screens.IncomingScreen
import com.example.familyprotect.ui.screens.LinkBlockedScreen
import com.example.familyprotect.ui.screens.LostMoneyScreen
import com.example.familyprotect.ui.screens.TodayScreen
import com.example.familyprotect.ui.screens.WeekScreen
import com.example.familyprotect.ui.screens.ZaloScreen
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

enum class Screen(val darkTop: Boolean = true, val darkBottom: Boolean = false) {
    Consent, Today, Week, Family,
    Incoming(darkBottom = true), InCall(darkBottom = true), Zalo(darkBottom = true), Calling(darkBottom = true),
    DontPay, Link(darkTop = false), Apk, Lost,
}

/** Where a call to the child started. It decides what the calling screen lists as already done. */
enum class CallSource { Home, Call, Ble, Zalo }

class AppState(private val prefs: android.content.SharedPreferences) {
    var lang by mutableStateOf(if (prefs.getString("lang", "vi") == "en") Lang.EN else Lang.VI)
        private set
    var screen by mutableStateOf(if (prefs.getBoolean("consented", false)) Screen.Today else Screen.Consent)
        private set
    var callSource by mutableStateOf(CallSource.Home)
        private set
    var toast by mutableStateOf<String?>(null)
        private set
    var toastId by mutableIntStateOf(0)
        private set
    private var prev = Screen.Today

    fun changeLang(l: Lang) { lang = l; prefs.edit().putString("lang", if (l == Lang.EN) "en" else "vi").apply() }

    fun go(s: Screen) {
        if (s != screen && screen !in listOf(Screen.Calling, Screen.DontPay)) prev = screen
        screen = s
    }

    fun call(source: CallSource) { callSource = source; go(Screen.Calling) }

    fun agree() { prefs.edit().putBoolean("consented", true).apply(); go(Screen.Today) }

    fun back() {
        screen = when (screen) {
            Screen.Today, Screen.Consent -> screen
            Screen.Lost -> if (prev != Screen.Lost) prev else Screen.Today
            else -> Screen.Today
        }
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

    BackHandler(enabled = s != Screen.Today && s != Screen.Consent) { state.back() }

    CompositionLocalProvider(LocalLang provides state.lang) {
        Box(Modifier.fillMaxSize().background(Fp.Glaze)) {
            AnimatedContent(
                targetState = s,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 40 }) togetherWith fadeOut(tween(160))
                },
                label = "screen",
            ) { screen ->
                when (screen) {
                    Screen.Consent -> ConsentScreen(state)
                    Screen.Today -> TodayScreen(state)
                    Screen.Week -> WeekScreen(state)
                    Screen.Family -> FamilyScreen(state)
                    Screen.Incoming -> IncomingScreen(state)
                    Screen.InCall -> InCallScreen(state)
                    Screen.Zalo -> ZaloScreen(state)
                    Screen.Calling -> CallingScreen(state)
                    Screen.DontPay -> DontPayScreen(state)
                    Screen.Link -> LinkBlockedScreen(state)
                    Screen.Apk -> ApkScreen(state)
                    Screen.Lost -> LostMoneyScreen(state)
                }
            }
            Toast(state, Modifier.align(Alignment.BottomCenter))
        }
    }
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
                .padding(start = 16.dp, end = 16.dp, bottom = 100.dp)
                .fillMaxWidth()
                .background(Fp.Ink, RoundedCornerShape(16.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FpIcons.Check, null, tint = Fp.OkDot, modifier = Modifier.size(24.dp))
            Text(msg ?: "", style = FpType.Body, color = Fp.White)
        }
    }
}
