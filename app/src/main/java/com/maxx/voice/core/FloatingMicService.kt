/* Draggable floating mic button overlay */
package com.maxx.voice.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.maxx.voice.*
import com.maxx.voice.ui.*
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FloatingMicService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var micButton: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    companion object {
        private const val CHANNEL_ID = "maxx_floating_mic"
        private const val NOTIFICATION_ID = 4202
        const val ACTION_START = "com.maxx.voice.overlay.START"
        const val ACTION_STOP = "com.maxx.voice.overlay.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingMicService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingMicService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        if (micButton == null) {
            attachFloatingButton()
            observeListeningState()
        }
        _isRunning.value = true
        return START_STICKY
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Maxx Floating Mic",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic_overlay)
            .setContentTitle("Maxx Floating Mic")
            .setContentText("Tap the floating mic button anywhere to speak a command.")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingButton() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val buttonSizePx = (58 * density).toInt()
        val padPx = (14 * density).toInt()

        val button = ImageView(this).apply {
            setImageResource(R.drawable.ic_mic_overlay)
            setPadding(padPx, padPx, padPx, padPx)
            elevation = 10 * density
            contentDescription = "Maxx Floating Mic"
            background = createCircleBackground(listening = false)
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            buttonSizePx,
            buttonSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - buttonSizePx - (16 * density).toInt()).coerceAtLeast(0)
            y = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var downTime = 0L
        var moved = false

        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downTime = System.currentTimeMillis()
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                        params.x = (startX + dx).coerceIn(0, resources.displayMetrics.widthPixels - buttonSizePx)
                        params.y = (startY + dy).coerceIn(0, resources.displayMetrics.heightPixels - buttonSizePx)
                        wm.updateViewLayout(button, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val heldMs = System.currentTimeMillis() - downTime
                        val orchestrator = (application as MaxxApp).orchestrator
                        if (heldMs >= 650L) {
                            orchestrator.emergencyStop()
                            Toast.makeText(this, "Maxx stopped", Toast.LENGTH_SHORT).show()
                        } else {
                            orchestrator.toggleListening()
                        }
                    }
                    true
                }

                else -> false
            }
        }

        layoutParams = params
        micButton = button
        wm.addView(button, params)
    }

    private fun observeListeningState() {
        val orchestrator = (application as MaxxApp).orchestrator
        serviceScope.launch {
            orchestrator.voiceController.isListening.collect { listening ->
                micButton?.background = createCircleBackground(listening)
            }
        }
    }

    private fun createCircleBackground(listening: Boolean): GradientDrawable {
        val density = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (listening) Color.parseColor("#18B884") else Color.parseColor("#1763E6"))
            setStroke((2 * density).toInt(), Color.parseColor("#FFFFFF"))
        }
    }

    override fun onDestroy() {
        _isRunning.value = false
        serviceScope.cancel()
        micButton?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        micButton = null
        super.onDestroy()
    }
}
