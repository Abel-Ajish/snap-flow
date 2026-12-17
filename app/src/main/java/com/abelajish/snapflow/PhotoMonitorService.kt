package com.abelajish.snapflow

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class PhotoMonitorService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var observer: ContentObserver? = null
    private var windowManager: WindowManager? = null
    private var promptView: android.view.View? = null
    private val scanRunnable = Runnable { scanAndPrompt() }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification: Notification = NotificationCompat.Builder(this, "snapflow-monitor")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("SnapFlow is monitoring Camera")
            .setContentText("New DCIM/Camera photos can be reviewed in your approval queue.")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        startForeground(1001, notification)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                handler.removeCallbacks(scanRunnable)
                handler.postDelayed(scanRunnable, 900)
            }
        }.also { contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, it) }
        scanAndPrompt()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("snapflow-monitor", "SnapFlow photo monitoring", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun scanAndPrompt() {
        if (!Settings.canDrawOverlays(this)) return
        try {
            PhotoScanner.scan(this, promptNew = true)
            showNextPendingPrompt()
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: Exception) {
            // Keep monitoring; WorkManager performs a later reconciliation.
        }
    }

    private fun showNextPendingPrompt() {
        if (!Settings.canDrawOverlays(this) || promptView != null) return
        val store = PhotoStore(this)
        val next = try { store.getAll().firstOrNull { !it.approved && !it.prompted } } finally { store.close() }
        if (next != null) {
            PhotoStore(this).use { it.markPrompted(next.id) }
            showPrompt(next)
        }
    }

    private fun showPrompt(photo: PhotoRecord) {
        if (!Settings.canDrawOverlays(this)) return
        removePrompt()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.rgb(28, 31, 38))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(80, 88, 102))
            }
        }
        val heading = TextView(this).apply {
            text = "Approve this photo for your shared-album queue?"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        val fileName = TextView(this).apply {
            text = photo.name
            setTextColor(Color.LTGRAY)
            textSize = 12f
            maxLines = 1
            setPadding(0, dp(5), 0, dp(10))
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        val later = Button(this).apply { text = "Later"; setOnClickListener { removePrompt(); showNextPendingPrompt() } }
        val review = Button(this).apply {
            text = "Review"
            setOnClickListener {
                val open = Intent(this@PhotoMonitorService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivity(open)
                removePrompt()
            }
        }
        val approve = Button(this).apply {
            text = "Approve"
            setOnClickListener {
                PhotoStore(this@PhotoMonitorService).use { it.setApproved(listOf(photo.id)) }
                removePrompt()
                showNextPendingPrompt()
            }
        }
        actions.addView(later)
        actions.addView(review)
        actions.addView(approve)
        panel.addView(heading)
        panel.addView(fileName)
        panel.addView(actions)
        val params = WindowManager.LayoutParams(
            minOf(dp(360), resources.displayMetrics.widthPixels - dp(20)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(26) }
        try {
            windowManager?.addView(panel, params)
            promptView = panel
        } catch (_: Exception) { promptView = null }
    }

    private fun removePrompt() {
        promptView?.let { view -> try { windowManager?.removeView(view) } catch (_: Exception) { } }
        promptView = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(scanRunnable)
        observer?.let { contentResolver.unregisterContentObserver(it) }
        observer = null
        removePrompt()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}