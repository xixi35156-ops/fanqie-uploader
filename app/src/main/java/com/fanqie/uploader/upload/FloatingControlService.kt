package com.fanqie.uploader.upload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.fanqie.uploader.FanqieUploaderApp
import com.fanqie.uploader.MainActivity
import com.fanqie.uploader.data.model.TaskState
import com.fanqie.uploader.data.model.UploadTaskState

/**
 * Foreground service hosting both the persistent upload notification and an optional
 * draggable floating control pill so the user can pause/resume/stop while inside
 * the Fanqie Writer Assistant app.
 */
class FloatingControlService : Service() {

    companion object {
        const val CHANNEL_PROGRESS = "fanqie_upload_progress"
        const val CHANNEL_ALERT = "fanqie_upload_alert"
        const val NOTIF_ID_PROGRESS = 1001
        const val NOTIF_ID_ALERT = 1002

        private const val ACTION_START = "com.fanqie.uploader.action.FLOATING_START"
        private const val ACTION_UPDATE = "com.fanqie.uploader.action.FLOATING_UPDATE"
        private const val ACTION_STOP = "com.fanqie.uploader.action.FLOATING_STOP"

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val progressChannel = NotificationChannel(
                    CHANNEL_PROGRESS,
                    "批量上传进度",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "显示当前小说批量保存草稿的进度"
                }
                val alertChannel = NotificationChannel(
                    CHANNEL_ALERT,
                    "上传异常与完成提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "验证码、登录失效、未知弹窗或任务完成时提醒"
                }
                nm.createNotificationChannel(progressChannel)
                nm.createNotificationChannel(alertChannel)
            }
        }

        fun start(context: Context) {
            ensureChannels(context)
            val intent = Intent(context, FloatingControlService::class.java).apply { action = ACTION_START }
            ContextCompat.startForegroundService(context, intent)
        }

        fun notifyState(context: Context, state: UploadTaskState) {
            ensureChannels(context)
            val intent = Intent(context, FloatingControlService::class.java).apply {
                action = ACTION_UPDATE
                putExtra("title", "${state.state.label} ${state.successCount + state.skippedCount}/${state.totalCount}")
                putExtra("subtitle", state.currentChapterTitle.ifBlank { state.statusMessage })
                putExtra("paused", state.state == TaskState.PAUSED || state.state == TaskState.WAITING_USER)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingControlService::class.java).apply { action = ACTION_STOP }
            runCatching { context.stopService(intent) }
        }

        fun notifyAlert(context: Context, title: String, content: String) {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val pi = PendingIntent.getActivity(
                context, 2, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ALERT)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle(title)
                .setContentText(content)
                .setStyle(NotificationCompat.BigTextStyle().bigText(content))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID_ALERT, notif)
        }
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var statusLabel: TextView? = null
    private var toggleBtn: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        when (intent?.action) {
            ACTION_STOP -> {
                removeOverlay()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val title = intent.getStringExtra("title") ?: "批量上传中"
                val sub = intent.getStringExtra("subtitle") ?: ""
                val paused = intent.getBooleanExtra("paused", false)
                statusLabel?.text = title
                toggleBtn?.text = if (paused) "继续" else "暂停"
                updateNotification(title, sub)
            }
            else -> {
                startForeground(NOTIF_ID_PROGRESS, buildProgressNotification("番茄批量上传助手", "控制面板已就绪"))
                showOverlayIfPermitted()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlay()
    }

    private fun buildProgressNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pi = PendingIntent.getActivity(
            this, 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(title: String, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID_PROGRESS, buildProgressNotification(title, text))
    }

    private fun showOverlayIfPermitted() {
        if (overlayView != null) return
        if (!Settings.canDrawOverlays(this)) return

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(140)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#EEFFFFFF"))
                setStroke(dp(1), Color.parseColor("#C9B8F2"))
            }
            elevation = dp(6).toFloat()
        }

        val status = TextView(this).apply {
            text = "上传中"
            setTextColor(Color.parseColor("#4E3590"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, 0, dp(8), 0)
        }
        statusLabel = status

        val app = application as? FanqieUploaderApp
        val controller = app?.uploadController

        val toggle = TextView(this).apply {
            text = "暂停"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#7C5CBF"))
            }
            setOnClickListener {
                val cur = controller?.taskState?.value?.state
                if (cur == TaskState.RUNNING) {
                    controller.pauseTask("通过悬浮窗暂停")
                    text = "继续"
                } else {
                    controller?.resumeTask()
                    text = "暂停"
                }
            }
        }
        toggleBtn = toggle

        val stopBtn = TextView(this).apply {
            text = "停止"
            setTextColor(Color.parseColor("#C64343"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                controller?.stopTask()
            }
        }

        container.addView(status)
        container.addView(toggle)
        container.addView(stopBtn)

        // Make draggable
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (touchX - event.rawX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    wm.updateViewLayout(container, params)
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(container, params)
            overlayView = container
        }
    }

    private fun removeOverlay() {
        overlayView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        overlayView = null
        statusLabel = null
        toggleBtn = null
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()
}
