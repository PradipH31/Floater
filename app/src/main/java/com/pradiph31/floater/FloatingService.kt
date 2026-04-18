package com.pradiph31.floater

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import java.util.Calendar

class FloatingService : Service() {

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_LABEL = "extra_app_label"
        private const val CHANNEL_ID = "floater_channel"
        private const val NOTIFICATION_ID = 1
        private const val UPDATE_INTERVAL_MS = 30_000L
    }

    private lateinit var windowManager: WindowManager
    private lateinit var textView: TextView
    private lateinit var handler: Handler
    private var targetPackage: String = ""
    private var appLabel: String = ""

    private val updateRunnable = object : Runnable {
        override fun run() {
            updateUsageTime()
            handler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        handler = Handler(Looper.getMainLooper())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        targetPackage = intent?.getStringExtra(EXTRA_PACKAGE_NAME) ?: ""
        appLabel = intent?.getStringExtra(EXTRA_APP_LABEL) ?: ""

        if (targetPackage.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()
        createOverlay()
        updateUsageTime()
        handler.postDelayed(updateRunnable, UPDATE_INTERVAL_MS)

        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Floater Overlay", NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Floater")
            .setContentText("Tracking $appLabel")
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun createOverlay() {
        val dp = { value: Float ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()
        }

        textView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(0xCC000000.toInt())
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            text = "$appLabel: --:--"
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8f)
            y = dp(48f)
        }

        // Drag support
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        textView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(textView, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(textView, params)
    }

    private fun updateUsageTime() {
        val usm = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        val end = System.currentTimeMillis()

        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
        val totalMs = stats
            ?.filter { it.packageName == targetPackage }
            ?.sumOf { it.totalTimeInForeground } ?: 0L

        val hours = totalMs / 3_600_000
        val minutes = (totalMs % 3_600_000) / 60_000
        val seconds = (totalMs % 60_000) / 1_000

        val timeStr = if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m ${seconds}s"
        textView.text = "$appLabel: $timeStr"
    }

    override fun onDestroy() {
        handler.removeCallbacks(updateRunnable)
        if (::textView.isInitialized) {
            windowManager.removeView(textView)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

