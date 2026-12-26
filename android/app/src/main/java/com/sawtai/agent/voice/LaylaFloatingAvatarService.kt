package com.sawtai.agent.voice

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.sawtai.agent.MainActivity
import kotlin.math.abs

/**
 * Draggable small floating girl avatar bubble sitting at the bottom corner of the screen
 * over any app (requires SYSTEM_ALERT_WINDOW). Tap to summon Layla; drag anywhere.
 */
class LaylaFloatingAvatarService : Service() {
    private var windowManager: WindowManager? = null
    private var avatarView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val sizePx = (64 * density).toInt()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = (16 * density).toInt()
            y = (96 * density).toInt()
        }

        val view = FloatingAvatarBubbleView(this)
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (touchY - event.rawY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    params.x = (initialX + dx).coerceAtLeast(0)
                    params.y = (initialY + dy).coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val open = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra(SawtVoiceSessionService.EXTRA_START_LISTENING, true)
                        }
                        runCatching { startActivity(open) }
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(view, params)
            avatarView = view
            isShowing = true
        }.onFailure {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        avatarView?.let { v -> runCatching { windowManager?.removeView(v) } }
        avatarView = null
        isShowing = false
        super.onDestroy()
    }

    private class FloatingAvatarBubbleView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val r = w * 0.44f

            // Glowing background
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(0f, 0f, w, h, 0xFF2E165A.toInt(), 0xFF0E2A47.toInt(), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, paint)
            paint.shader = null

            // Outer emerald-pink border
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w * 0.05f
            paint.color = 0xFFF472B6.toInt()
            canvas.drawCircle(cx, cy, r, paint)

            // Hair
            paint.style = Paint.Style.FILL
            paint.color = 0xFF3B1D5E.toInt()
            canvas.drawCircle(cx, cy - r * 0.06f, r * 0.62f, paint)

            // Face
            paint.color = 0xFFF9D5BE.toInt()
            rect.set(cx - r * 0.42f, cy - r * 0.36f, cx + r * 0.42f, cy + r * 0.50f)
            canvas.drawRoundRect(rect, r * 0.42f, r * 0.42f, paint)

            // Eyes
            paint.color = 0xFF1F1235.toInt()
            canvas.drawCircle(cx - r * 0.17f, cy + r * 0.02f, r * 0.08f, paint)
            canvas.drawCircle(cx + r * 0.17f, cy + r * 0.02f, r * 0.08f, paint)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(cx - r * 0.19f, cy - r * 0.01f, r * 0.025f, paint)
            canvas.drawCircle(cx + r * 0.15f, cy - r * 0.01f, r * 0.025f, paint)

            // Smile
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w * 0.03f
            paint.color = 0xFFC2415D.toInt()
            path.reset()
            path.moveTo(cx - r * 0.14f, cy + r * 0.23f)
            path.quadTo(cx, cy + r * 0.35f, cx + r * 0.14f, cy + r * 0.23f)
            canvas.drawPath(path, paint)

            // Star hairpin
            paint.style = Paint.Style.FILL
            paint.color = 0xFFFDE68A.toInt()
            canvas.drawCircle(cx + r * 0.32f, cy - r * 0.28f, r * 0.10f, paint)
        }
    }

    companion object {
        const val ACTION_STOP = "com.sawtai.agent.STOP_FLOATING_AVATAR"

        @Volatile
        var isShowing: Boolean = false

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            context.startService(Intent(context, LaylaFloatingAvatarService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LaylaFloatingAvatarService::class.java).apply { action = ACTION_STOP })
        }
    }
}
