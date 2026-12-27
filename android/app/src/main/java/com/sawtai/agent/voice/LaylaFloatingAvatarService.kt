package com.sawtai.agent.voice

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.sawtai.agent.MainActivity
import com.sawtai.agent.R
import com.sawtai.agent.agent.ActionExecutor
import com.sawtai.agent.agent.FreeAiClient
import com.sawtai.agent.agent.LaylaLearningHandler
import com.sawtai.agent.agent.LocalCommandParser
import com.sawtai.agent.agent.PolicyEngine
import com.sawtai.agent.data.AppPreferences
import com.sawtai.agent.data.LaylaMemoryStore
import com.sawtai.agent.data.NetworkMonitor
import com.sawtai.agent.data.ShortcutsStore
import com.sawtai.agent.security.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * Autonomous floating anime girl avatar overlay for Layla ("ليلي").
 *
 * Works completely IN-PLACE over any app — NO need to open MainActivity!
 * - Single tap: listens right here, understands, executes actions, replies in a compact
 *   floating speech bubble above the anime avatar, and speaks aloud.
 * - Double tap: opens the full Layla app (chat, voiceprint, voice picker, memory & settings).
 * - Drag anywhere on screen.
 */
class LaylaFloatingAvatarService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var bubbleView: TextView? = null
    private var avatarView: AnimeAvatarBubbleView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private lateinit var prefs: AppPreferences
    private lateinit var secretStore: SecretStore
    private lateinit var memoryStore: LaylaMemoryStore
    private lateinit var shortcutsStore: ShortcutsStore
    private lateinit var executor: ActionExecutor
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var speechHelper: OnDeviceSpeechHelper
    private val freeAi = FreeAiClient()
    private var tts: TtsManager? = null

    private var lastTapMs = 0L
    private val hideBubbleRunnable = Runnable {
        bubbleView?.visibility = View.GONE
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        prefs = AppPreferences(this)
        secretStore = SecretStore(this)
        memoryStore = LaylaMemoryStore(this)
        shortcutsStore = ShortcutsStore(this)
        executor = ActionExecutor(this)
        networkMonitor = NetworkMonitor(this)
        speechHelper = OnDeviceSpeechHelper(this)
        tts = TtsManager(
            context = this,
            onSpeakingChanged = { speaking ->
                mainHandler.post {
                    avatarView?.setBubbleState(if (speaking) BubbleState.SPEAKING else BubbleState.IDLE)
                }
            },
            onSpeechCompleted = {
                mainHandler.post {
                    avatarView?.setBubbleState(BubbleState.IDLE)
                    LaylaWakeService.pausedForActiveSession = false
                }
            }
        ).also { syncTtsConfig(it) }

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val avatarSizePx = (68 * density).toInt()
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
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = (14 * density).toInt()
            y = (96 * density).toInt()
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val bubble = TextView(this).apply {
            visibility = View.GONE
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxWidth = (240 * density).toInt()
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply {
                setColor(0xE81C1136.toInt())
                cornerRadius = 16 * density
                setStroke((1.5f * density).toInt(), 0xFFA78BFA.toInt())
            }
            elevation = 6 * density
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (6 * density).toInt()
            }
            setOnClickListener {
                visibility = View.GONE
            }
        }
        bubbleView = bubble

        val avatar = AnimeAvatarBubbleView(this).apply {
            layoutParams = LinearLayout.LayoutParams(avatarSizePx, avatarSizePx)
        }
        avatarView = avatar

        container.addView(bubble)
        container.addView(avatar)

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        avatar.setOnTouchListener { _, event ->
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
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = (initialX + dx).coerceAtLeast(0)
                    params.y = (initialY + dy).coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapMs < 320L) {
                            lastTapMs = 0L
                            openFullApp()
                        } else {
                            lastTapMs = now
                            mainHandler.postDelayed({
                                if (lastTapMs == now) {
                                    listenInPlace()
                                }
                            }, 330L)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(container, params)
            rootView = container
            isShowing = true
            instanceRef = WeakReference(this)
            displayBubble("أهلاً! دوس عليّا وأكلمك علطول هنا، أو دوستين أفتح التطبيق.", 4500L)
        }.onFailure {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_VOICE -> {
                tts?.let { syncTtsConfig(it) }
            }
            ACTION_EXECUTE_TEXT -> {
                val cmd = intent.getStringExtra(EXTRA_COMMAND).orEmpty()
                if (cmd.isNotBlank()) handleTextInPlace(cmd)
            }
        }
        return START_STICKY
    }

    private fun syncTtsConfig(manager: TtsManager) {
        val preset = runCatching { VoiceStylePreset.valueOf(prefs.voiceStylePresetName) }
            .getOrDefault(VoiceStylePreset.NATURAL_GPT)
        manager.applyPreset(preset)
        manager.configureVoiceTut(
            enabled = prefs.voiceTutEnabled,
            speaker = prefs.voiceTutSpeaker,
            hfToken = secretStore.hfToken,
            customUrl = prefs.voiceTutUrl
        )
        manager.configureOpenAi(secretStore.openAiApiKey, prefs.openAiVoiceName)
        if (prefs.selectedVoiceId.isNotBlank()) {
            manager.applyVoiceById(prefs.selectedVoiceId)
        }
    }

    private fun listenInPlace() {
        tts?.stop()
        tts?.let { syncTtsConfig(it) }
        LaylaWakeService.pausedForActiveSession = true
        avatarView?.setBubbleState(BubbleState.LISTENING)
        displayBubble("سامعاك... اتكلم!", 8000L)

        val preferOffline = !networkMonitor.checkCurrentlyOnline()
        speechHelper.startListening(
            preferOffline = preferOffline,
            onLevel = { lvl -> avatarView?.setAudioLevel(lvl) },
            onResult = { transcript ->
                handleTextInPlace(transcript)
            },
            onError = { err ->
                LaylaWakeService.pausedForActiveSession = false
                avatarView?.setBubbleState(BubbleState.IDLE)
                displayBubble(err, 4500L)
            }
        )
    }

    fun handleTextInPlace(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank()) return
        tts?.let { syncTtsConfig(it) }
        LaylaWakeService.pausedForActiveSession = true
        avatarView?.setBubbleState(BubbleState.THINKING)
        displayBubble("بفكرلك...", 8000L)

        serviceScope.launch {
            // 1. Check voice learning / memory commands first
            val learningReply = LaylaLearningHandler.tryHandle(clean, memoryStore, shortcutsStore)
            if (learningReply != null) {
                speakAndShow(learningReply, verbatim = false)
                return@launch
            }

            // 2. Check learned shortcuts
            val expanded = shortcutsStore.match(clean) ?: clean
            var effective = LocalCommandParser.parseChained(expanded)

            if (effective.safetyFlags.blocked) {
                speakAndShow(effective.replyAr, verbatim = false)
                return@launch
            }

            // 3. Always attempt online AI NLU when freeAiEnabled (only mark offline on real network IO error)
            if (LocalCommandParser.isUnmatchedFallback(effective) && prefs.freeAiEnabled) {
                val outcome = freeAi.understandAndActDetailed(
                    userMessage = effective.transcript,
                    friendContext = memoryStore.buildFriendContext(),
                    smartAiKey = secretStore.smartAiApiKey,
                    openAiFallbackKey = secretStore.openAiApiKey
                )
                if (outcome.response != null) {
                    networkMonitor.markOnline(true)
                    effective = outcome.response
                } else if (outcome.isRealNetworkFailure && !networkMonitor.checkCurrentlyOnline()) {
                    networkMonitor.markOnline(false)
                } else {
                    networkMonitor.markOnline(true)
                    effective = effective.copy(
                        replyAr = "السيرفر المجاني عليه ضغط لحظي — قولّي أمر مباشر أو ضيف مفتاح Groq مجاني في الإعدادات."
                    )
                }
            }

            // 4. Execute safe actions right in-place without forcing MainActivity open
            val decision = PolicyEngine.evaluate(
                actions = effective.actions,
                skipConfirmationForCallsAndWhatsApp = prefs.skipConfirmCallsAndWa
            )
            if (decision.allowedActions.isEmpty()) {
                speakAndShow(effective.replyAr, verbatim = false)
                return@launch
            }
            if (decision.requiresUserConfirmation) {
                // Only open full app when user confirmation/biometric approval is strictly needed
                displayBubble("${effective.replyAr} — هفتحلك للتأكيد.", 5000L)
                val open = Intent(this@LaylaFloatingAvatarService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(LaylaWakeService.EXTRA_WAKE_COMMAND, clean)
                }
                LaylaWakeService.pausedForActiveSession = false
                avatarView?.setBubbleState(BubbleState.IDLE)
                runCatching { startActivity(open) }
                return@launch
            }

            val results = executor.executeAll(decision.allowedActions)
            val isVerbatim = decision.allowedActions.any { it.tool == "tts.speak_text" }
            val reply = results.joinToString("، ") { it.messageAr }.ifBlank { effective.replyAr }
            speakAndShow(reply, verbatim = isVerbatim)
        }
    }

    private fun speakAndShow(reply: String, verbatim: Boolean) {
        displayBubble(reply, 7000L)
        if (prefs.ttsEnabled || verbatim) {
            tts?.speak(reply, verbatim = verbatim)
        } else {
            avatarView?.setBubbleState(BubbleState.IDLE)
            LaylaWakeService.pausedForActiveSession = false
        }
    }

    fun displayBubble(text: String, autoHideMs: Long = 6500L) {
        mainHandler.post {
            bubbleView?.text = text
            bubbleView?.visibility = View.VISIBLE
            mainHandler.removeCallbacks(hideBubbleRunnable)
            mainHandler.postDelayed(hideBubbleRunnable, autoHideMs)
        }
    }

    private fun openFullApp() {
        val open = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(open) }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        speechHelper.stop()
        tts?.shutdown()
        tts = null
        serviceScope.cancel()
        rootView?.let { v -> runCatching { windowManager?.removeView(v) } }
        rootView = null
        avatarView = null
        bubbleView = null
        isShowing = false
        instanceRef = null
        LaylaWakeService.pausedForActiveSession = false
        super.onDestroy()
    }

    private enum class BubbleState { IDLE, LISTENING, THINKING, SPEAKING }

    private class AnimeAvatarBubbleView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val clipPath = Path()
        private val drawRect = RectF()
        private val avatarBitmap: Bitmap? = BitmapFactory.decodeResource(resources, R.drawable.layla_anime_avatar)

        private var state: BubbleState = BubbleState.IDLE
        private var audioLevel: Float = 0f

        fun setBubbleState(newState: BubbleState) {
            state = newState
            if (newState != BubbleState.LISTENING) audioLevel = 0f
            invalidate()
        }

        fun setAudioLevel(level: Float) {
            audioLevel = level.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val r = w * 0.43f

            val ringColor = when (state) {
                BubbleState.LISTENING -> 0xFF10B981.toInt()
                BubbleState.SPEAKING -> 0xFFF472B6.toInt()
                BubbleState.THINKING -> 0xFFFBBF24.toInt()
                BubbleState.IDLE -> 0xFFA78BFA.toInt()
            }

            // Soft outer halo pulse
            paint.style = Paint.Style.FILL
            paint.color = (ringColor and 0x00FFFFFF) or 0x44000000
            val haloR = r * (1.09f + audioLevel * 0.08f)
            canvas.drawCircle(cx, cy, haloR, paint)

            // Clip and draw anime girl portrait
            clipPath.reset()
            clipPath.addCircle(cx, cy, r, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)
            if (avatarBitmap != null) {
                drawRect.set(cx - r, cy - r, cx + r, cy + r)
                canvas.drawBitmap(avatarBitmap, null, drawRect, paint)
            } else {
                paint.color = 0xFF2E165A.toInt()
                canvas.drawCircle(cx, cy, r, paint)
            }
            canvas.restore()

            // Crisp neon ring border
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w * 0.055f
            paint.color = ringColor
            canvas.drawCircle(cx, cy, r, paint)
        }
    }

    companion object {
        const val ACTION_STOP = "com.sawtai.agent.STOP_FLOATING_AVATAR"
        const val ACTION_REFRESH_VOICE = "com.sawtai.agent.REFRESH_FLOATING_VOICE"
        const val ACTION_EXECUTE_TEXT = "com.sawtai.agent.EXECUTE_FLOATING_TEXT"
        const val EXTRA_COMMAND = "floating_command"

        @Volatile
        var isShowing: Boolean = false

        @Volatile
        private var instanceRef: WeakReference<LaylaFloatingAvatarService>? = null

        fun refreshVoice(context: Context) {
            if (!isShowing) return
            instanceRef?.get()?.let { svc ->
                svc.tts?.let { svc.syncTtsConfig(it) }
            } ?: run {
                context.startService(Intent(context, LaylaFloatingAvatarService::class.java).apply {
                    action = ACTION_REFRESH_VOICE
                })
            }
        }

        fun executeInPlaceIfRunning(command: String): Boolean {
            val svc = instanceRef?.get() ?: return false
            if (!isShowing) return false
            svc.mainHandler.post { svc.handleTextInPlace(command) }
            return true
        }

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            context.startService(Intent(context, LaylaFloatingAvatarService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LaylaFloatingAvatarService::class.java).apply { action = ACTION_STOP })
        }
    }
}
