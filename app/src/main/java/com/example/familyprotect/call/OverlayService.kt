package com.example.familyprotect.call

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.example.familyprotect.R
import com.example.familyprotect.core.Services
import com.example.familyprotect.ui.theme.Fp
import kotlin.math.abs

class OverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var currentView: View? = null
    private var bubbleView: View? = null
    private var bubbleTimerView: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleAttached = false
    private val bubbleHandler = Handler(Looper.getMainLooper())
    private val bubbleTick = object : Runnable {
        override fun run() {
            if (bubbleView == null) return
            updateBubbleState()
            if (bubbleView != null) {
                bubbleHandler.postDelayed(this, BUBBLE_TICK_MS)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null || action == ACTION_HIDE) {
            stopOverlay()
            return START_NOT_STICKY
        }

        val isIncoming = action == ACTION_SHOW_INCOMING
        startForegroundOverlay(isIncoming)

        if (!Settings.canDrawOverlays(this)) {
            if (isIncoming) {
                CallNotifications.showIncomingFullScreenAlert(this, intent.getStringExtra(EXTRA_PHONE))
            }
            stopOverlay()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_SHOW_INCOMING -> showIncomingView(intent.getStringExtra(EXTRA_PHONE))
            ACTION_SHOW_BUBBLE -> showBubbleView()
            else -> stopOverlay()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        clearBubbleState()
        removeCurrentView()
        isRunning = false
        super.onDestroy()
    }

    private fun startForegroundOverlay(isIncoming: Boolean) {
        val notification = CallNotifications.overlayForegroundNotification(this, isIncoming)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                CallNotifications.NOTIF_ID_OVERLAY,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(CallNotifications.NOTIF_ID_OVERLAY, notification)
        }
    }

    private fun showIncomingView(phone: String?) {
        clearBubbleState()
        val view = LayoutInflater.from(this).inflate(R.layout.call_overlay, null)
        val phoneText = view.findViewById<TextView>(R.id.overlayPhone)
        val sosButton = view.findViewById<Button>(R.id.overlaySosButton)

        phoneText.text = if (!phone.isNullOrBlank()) {
            "Số lạ: $phone"
        } else {
            "Số lạ: Số ẩn"
        }

        sosButton.setOnClickListener {
            Services.call.rejectRinging()
            Services.call.callFamily("Từ chối cuộc gọi lạ", phone)
            CallMonitor.clearIncoming()
            CallNotifications.cancelCallAlert(this)
            stopOverlay()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(32)
        }

        attachOverlayView(view, params)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubbleView() {
        if (bubbleView != null) {
            updateBubbleState()
            return
        }
        removeCurrentView()

        val view = LayoutInflater.from(this).inflate(R.layout.call_bubble, null)
        val bubbleButton = view.findViewById<TextView>(R.id.bubbleSosButton)
        val timerView = view.findViewById<TextView>(R.id.bubbleTimer).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Fp.Warn.toArgb())
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(110)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startRawX = 0f
        var startRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        bubbleButton.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = (startX + dx.toInt()).coerceAtLeast(0)
                        params.y = (startY + dy.toInt()).coerceAtLeast(0)
                        runCatching { windowManager?.updateViewLayout(view, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        val phone = CallMonitor.state.value?.phone ?: CallMonitor.lastIncoming
                        Services.call.endActive()
                        Services.call.callFamily("Tắt cuộc gọi đang nói", phone)
                        CallMonitor.clearIncoming()
                        CallNotifications.cancelCallAlert(this)
                        stopOverlay()
                    }
                    true
                }

                else -> false
            }
        }

        bubbleView = view
        bubbleTimerView = timerView
        bubbleParams = params
        bubbleAttached = false

        updateBubbleState()
        if (bubbleView != null) {
            bubbleHandler.removeCallbacks(bubbleTick)
            bubbleHandler.postDelayed(bubbleTick, BUBBLE_TICK_MS)
        }
    }

    private fun updateBubbleState() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val timerView = bubbleTimerView ?: return

        if (!Settings.canDrawOverlays(this)) {
            stopOverlay()
            return
        }

        // Banking apps check for overlay windows; detach from WindowManager while keeping state/position.
        if (CallTimer.shouldHide(ForegroundApp.latest(this))) {
            if (bubbleAttached) {
                runCatching { windowManager?.removeViewImmediate(view) }
                if (currentView === view) {
                    currentView = null
                }
                bubbleAttached = false
            }
            return
        }

        val call = StrangerCalls.current.value
        val text = if (call != null) {
            val elapsed = (System.currentTimeMillis() - call.startedAt).coerceAtLeast(0L)
            CallTimer.bubbleText(elapsed, isVietnamese())
        } else {
            null
        }
        if (text != null) {
            if (timerView.text != text) timerView.text = text
            if (timerView.visibility != View.VISIBLE) timerView.visibility = View.VISIBLE
        } else if (timerView.visibility != View.GONE) {
            timerView.visibility = View.GONE
        }

        if (!bubbleAttached) {
            attachOverlayView(view, params)
            bubbleAttached = currentView === view
        }
    }

    private fun clearBubbleState() {
        bubbleHandler.removeCallbacks(bubbleTick)
        bubbleView = null
        bubbleTimerView = null
        bubbleParams = null
        bubbleAttached = false
    }

    private fun isVietnamese(): Boolean =
        getSharedPreferences("fp", MODE_PRIVATE).getString("lang", "vi") != "en"

    private fun attachOverlayView(view: View, params: WindowManager.LayoutParams) {
        removeCurrentView()
        val added = runCatching {
            windowManager?.addView(view, params)
            currentView = view
        }.onFailure {
            Log.w(TAG, "Failed to add overlay view", it)
        }.isSuccess
        if (!added) {
            stopOverlay()
        }
    }

    private fun removeCurrentView() {
        val view = currentView ?: return
        currentView = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun stopOverlay() {
        clearBubbleState()
        removeCurrentView()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "OverlayService"
        private const val BUBBLE_TICK_MS = 2_000L
        const val ACTION_SHOW_INCOMING = "com.example.familyprotect.call.SHOW_INCOMING"
        const val ACTION_SHOW_BUBBLE = "com.example.familyprotect.call.SHOW_BUBBLE"
        const val ACTION_HIDE = "com.example.familyprotect.call.HIDE"
        const val EXTRA_PHONE = "phone"

        @Volatile
        private var isRunning = false

        fun showIncoming(ctx: Context, phone: String?) {
            val appCtx = ctx.applicationContext ?: ctx
            if (!Settings.canDrawOverlays(appCtx)) {
                CallNotifications.showIncomingFullScreenAlert(appCtx, phone)
                return
            }
            val intent = Intent(appCtx, OverlayService::class.java).apply {
                action = ACTION_SHOW_INCOMING
                putExtra(EXTRA_PHONE, phone)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure {
                Log.w(TAG, "Cannot start OverlayService foreground for incoming call; falling back to notification", it)
                CallNotifications.showIncomingFullScreenAlert(appCtx, phone)
            }
        }

        fun showBubble(ctx: Context) {
            val appCtx = ctx.applicationContext ?: ctx
            if (!Settings.canDrawOverlays(appCtx)) return
            val intent = Intent(appCtx, OverlayService::class.java).apply {
                action = ACTION_SHOW_BUBBLE
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure {
                Log.w(TAG, "Cannot start OverlayService foreground for bubble", it)
            }
        }

        fun hide(ctx: Context) {
            val appCtx = ctx.applicationContext ?: ctx
            if (!isRunning) return
            val intent = Intent(appCtx, OverlayService::class.java).apply {
                action = ACTION_HIDE
            }
            runCatching { appCtx.startService(intent) }
        }
    }
}
