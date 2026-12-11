package com.wonderstudios.wondershield

import android.app.Service
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class FloatingMenuService : Service() {
    private lateinit var windowManager: WindowManager
    private var menuView: RadialMenuView? = null
    private lateinit var params: WindowManager.LayoutParams

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val notification = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, "wonder_shield_overlay").setContentTitle("Wonder Shield")
                .setContentText("Floating protection control is active")
                .setSmallIcon(android.R.drawable.ic_lock_lock).setOngoing(true).build()
        else Notification.Builder(this).setContentTitle("Wonder Shield")
            .setContentText("Floating protection control is active")
            .setSmallIcon(android.R.drawable.ic_lock_lock).setOngoing(true).build()
        startForeground(4108, notification)
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow Wonder Shield to display over other apps first.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        menuView = RadialMenuView()
        params = WindowManager.LayoutParams(
            dp(64), dp(64), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(18); y = dp(180) }
        runCatching { windowManager.addView(menuView, params) }.onFailure {
            Toast.makeText(this, "Wonder Shield could not display its floating menu. Check Display over other apps permission.", Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("wonder_shield_overlay", "Wonder Shield floating control", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        menuView?.let { runCatching { windowManager.removeView(it) } }
        menuView = null
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun playMenuClickSound() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_SYSTEM, 65)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 90)
            Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 140)
        }
    }

    private fun activateProtection() {
        if (VpnDnsService.isRunning) {
            Toast.makeText(this, "Protection is already active.", Toast.LENGTH_SHORT).show()
        } else if (VpnService.prepare(this) == null) {
            ContextCompat.startForegroundService(this,
                Intent(this, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_START))
            Toast.makeText(this, "Protection is starting.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Open Wonder Shield to approve its VPN permission.", Toast.LENGTH_LONG).show()
            launchMain()
        }
    }

    private fun launchMain() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(i)
    }

    private inner class RadialMenuView : View(this@FloatingMenuService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var expanded = false
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragged = false
        private val labels = arrayOf("Protection", "Block now", "Safe browse", "Report", "Settings", "Close")
        private val angles = doubleArrayOf(-90.0, -30.0, 30.0, 90.0, 150.0, 210.0)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            if (!expanded) {
                paint.color = Color.rgb(20, 39, 62)
                canvas.drawCircle(width / 2f, height / 2f, 28f * d, paint)
                paint.color = Color.rgb(57, 217, 255)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f * d
                canvas.drawCircle(width / 2f, height / 2f, 28f * d, paint)
                paint.style = Paint.Style.FILL
                val logo = androidx.core.content.ContextCompat.getDrawable(this@FloatingMenuService, R.drawable.wonder_shield_logo)
                logo?.setBounds((width/2- dp(22)), (height/2- dp(22)), (width/2+ dp(22)), (height/2+ dp(22)))
                logo?.draw(canvas)
                return
            }
            val cx = width / 2f
            val cy = height / 2f
            paint.color = 0xDD07111F.toInt()
            canvas.drawCircle(cx, cy, 132f * d, paint)
            for (i in labels.indices) {
                val a = Math.toRadians(angles[i])
                val x = cx + cos(a).toFloat() * 91f * d
                val y = cy + sin(a).toFloat() * 91f * d
                paint.color = if (i == 5) Color.rgb(105, 115, 132) else Color.rgb(22, 54, 78)
                canvas.drawCircle(x, y, 34f * d, paint)
                paint.color = Color.rgb(57, 217, 255)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f * d
                canvas.drawCircle(x, y, 34f * d, paint)
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                paint.textAlign = Paint.Align.CENTER
                paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                paint.textSize = 9f * d
                val words = labels[i].split(" ")
                if (words.size == 1) canvas.drawText(words[0], x, y + 3f * d, paint)
                else {
                    canvas.drawText(words[0], x, y - 2f * d, paint)
                    canvas.drawText(words.drop(1).joinToString(" "), x, y + 10f * d, paint)
                }
            }
            paint.color = Color.rgb(57, 217, 255)
            canvas.drawCircle(cx, cy, 29f * d, paint)
            val centerLogo = androidx.core.content.ContextCompat.getDrawable(this@FloatingMenuService, R.drawable.wonder_shield_logo)
            centerLogo?.setBounds((cx - 25f*d).toInt(), (cy - 25f*d).toInt(), (cx + 25f*d).toInt(), (cy + 25f*d).toInt())
            centerLogo?.draw(canvas)
        }

        private fun resize(open: Boolean) {
            expanded = open
            params.width = dp(if (open) 280 else 64)
            params.height = dp(if (open) 280 else 64)
            if (open) { params.x = (params.x - dp(108)).coerceAtLeast(0); params.y = (params.y - dp(108)).coerceAtLeast(0) }
            else { params.x = (params.x + dp(108)).coerceAtLeast(0); params.y = (params.y + dp(108)).coerceAtLeast(0) }
            windowManager.updateViewLayout(this, params)
            invalidate()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y; dragged = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (!expanded && (kotlin.math.abs(dx) > dp(5) || kotlin.math.abs(dy) > dp(5))) dragged = true
                    if (!expanded && dragged) {
                        params.x = (startX + dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceAtLeast(0)
                        windowManager.updateViewLayout(this, params)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    playMenuClickSound()
                    if (!expanded) {
                        if (!dragged) resize(true)
                    } else {
                        val cx = width / 2f; val cy = height / 2f
                        val dx = event.x - cx; val dy = event.y - cy
                        val distance = kotlin.math.sqrt(dx * dx + dy * dy) / resources.displayMetrics.density
                        if (distance < 35f || distance > 132f) { resize(false); return true }
                        val angle = Math.toDegrees(atan2(dy, dx).toDouble())
                        val index = angles.indices.minByOrNull { i ->
                            val diff = ((angle - angles[i] + 540.0) % 360.0) - 180.0
                            kotlin.math.abs(diff)
                        } ?: 5
                        when (index) {
                            0 -> activateProtection()
                            1 -> {
                                if (!VpnDnsService.isRunning) activateProtection()
                                else Toast.makeText(this@FloatingMenuService, "Protection is already active.", Toast.LENGTH_SHORT).show()
                            }
                            4 -> launchMain()
                            2 -> startActivity(Intent(this@FloatingMenuService, BrowserActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            3 -> Toast.makeText(this@FloatingMenuService,
                                if (VpnDnsService.isRunning) "Protection is active. Browsing history stays on this device." else "Protection is currently off.",
                                Toast.LENGTH_LONG).show()
                            5 -> { resize(false); return true }
                        }
                        resize(false)
                    }
                    return true
                }
            }
            return true
        }
    }
}