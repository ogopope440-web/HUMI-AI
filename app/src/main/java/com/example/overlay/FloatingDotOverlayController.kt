package com.example.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.agent.HumuLiveAgentRuntime
import com.example.ui.viewmodel.AiTurnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

/**
 * Floating circular HUMU Dot-Dot ("•••") indicator & mini-controller rendered via
 * TYPE_ACCESSIBILITY_OVERLAY inside HumuAccessibilityService when live call is active
 * and HUMU AI is minimized or the user is browsing another app.
 */
class FloatingDotOverlayController(
    private val serviceContext: Context,
    private val runtime: HumuLiveAgentRuntime
) {
    private val windowManager = serviceContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rootContainer: LinearLayout? = null
    private var dotOrbView: FloatingDotOrbView? = null
    private var controlsPill: LinearLayout? = null
    private var muteBtn: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isAdded = false
    private var isMenuExpanded = false

    private enum class VisualPhase {
        IDLE, LISTENING, THINKING, SPEAKING, MUTED
    }

    fun startObserving() {
        scope.launch {
            combine(
                runtime.isLiveCallActive,
                runtime.isAppInForeground,
                runtime.isListening,
                runtime.isSpeaking,
                runtime.aiTurnState,
                runtime.isMicMuted,
                runtime.rmsLevel
            ) { values ->
                val live = values[0] as Boolean
                val inFg = values[1] as Boolean
                val listening = values[2] as Boolean
                val speaking = values[3] as Boolean
                val turnState = values[4] as AiTurnState
                val muted = values[5] as Boolean
                val rms = values[6] as Float
                OverlaySnapshot(
                    shouldShow = live && !inFg,
                    phase = when {
                        muted -> VisualPhase.MUTED
                        listening -> VisualPhase.LISTENING
                        turnState is AiTurnState.Thinking -> VisualPhase.THINKING
                        speaking -> VisualPhase.SPEAKING
                        else -> VisualPhase.IDLE
                    },
                    rms = rms,
                    muted = muted
                )
            }.collect { snap ->
                mainHandler.post {
                    if (snap.shouldShow) {
                        ensureOverlayVisible()
                        dotOrbView?.updateState(snap.phase, snap.rms)
                        muteBtn?.text = if (snap.muted) "Unmute" else "Mute"
                    } else {
                        hideOverlay()
                    }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOverlayVisible() {
        if (isAdded) return
        val density = serviceContext.resources.displayMetrics.density
        val screenW = serviceContext.resources.displayMetrics.widthPixels
        val screenH = serviceContext.resources.displayMetrics.heightPixels

        val container = LinearLayout(serviceContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val orbSizePx = (56 * density).toInt()
        val orb = FloatingDotOrbView(serviceContext).apply {
            layoutParams = LinearLayout.LayoutParams(orbSizePx, orbSizePx)
        }

        val pillBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E6131630"))
            cornerRadius = 24 * density
            setStroke((1 * density).toInt(), Color.parseColor("#6639E5B6"))
        }
        val pill = LinearLayout(serviceContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            val padH = (10 * density).toInt()
            val padV = (6 * density).toInt()
            setPadding(padH, padV, padH, padV)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (8 * density).toInt()
            }
        }

        fun makeActionChip(label: String, textColor: Int, onClick: () -> Unit): TextView {
            return TextView(serviceContext).apply {
                text = label
                textSize = 12f
                setTextColor(textColor)
                val h = (10 * density).toInt()
                val v = (6 * density).toInt()
                setPadding(h, v, h, v)
                setOnClickListener { onClick() }
            }
        }

        val openBtn = makeActionChip("Open", Color.parseColor("#39E5B6")) {
            collapseMenu()
            val intent = Intent(serviceContext, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_VOICE, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching { serviceContext.startActivity(intent) }
        }
        val muteButton = makeActionChip("Mute", Color.WHITE) {
            runtime.toggleLiveMute()
        }
        val endBtn = makeActionChip("End", Color.parseColor("#FF7A7A")) {
            collapseMenu()
            runtime.endLiveCall()
        }

        pill.addView(openBtn)
        pill.addView(muteButton)
        pill.addView(endBtn)

        container.addView(orb)
        container.addView(pill)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW - orbSizePx - (14 * density).toInt()
            y = (screenH * 0.36f).toInt()
        }

        val touchSlop = ViewConfiguration.get(serviceContext).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var longPressed = false
        val longPressRunnable = Runnable {
            longPressed = true
            orb.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            isMenuExpanded = !isMenuExpanded
            pill.visibility = if (isMenuExpanded) View.VISIBLE else View.GONE
        }

        orb.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    longPressed = false
                    mainHandler.postDelayed(longPressRunnable, 420L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (dragging && isAdded) {
                        params.x = (startX + dx).coerceIn(0, screenW - orbSizePx)
                        params.y = (startY + dy).coerceIn((36 * density).toInt(), screenH - orbSizePx - (48 * density).toInt())
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!dragging && !longPressed) {
                        runtime.onLiveOrbTapped()
                    } else if (dragging && isAdded && !isMenuExpanded) {
                        val snapLeft = params.x < (screenW / 2)
                        params.x = if (snapLeft) (12 * density).toInt() else (screenW - orbSizePx - (12 * density).toInt())
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(container, params)
            rootContainer = container
            dotOrbView = orb
            controlsPill = pill
            muteBtn = muteButton
            layoutParams = params
            isAdded = true
            orb.startAnimating()
        }.onFailure {
            Log.w(TAG, "Could not attach Accessibility overlay: ${it.message}")
        }
    }

    private fun collapseMenu() {
        isMenuExpanded = false
        controlsPill?.visibility = View.GONE
    }

    private fun hideOverlay() {
        dotOrbView?.stopAnimating()
        if (isAdded && rootContainer != null) {
            runCatching { windowManager.removeViewImmediate(rootContainer) }
        }
        rootContainer = null
        dotOrbView = null
        controlsPill = null
        muteBtn = null
        layoutParams = null
        isAdded = false
        isMenuExpanded = false
    }

    fun destroy() {
        scope.cancel()
        mainHandler.post { hideOverlay() }
    }

    private data class OverlaySnapshot(
        val shouldShow: Boolean,
        val phase: VisualPhase,
        val rms: Float,
        val muted: Boolean
    )

    private class FloatingDotOrbView(context: Context) : View(context) {
        private var phase: VisualPhase = VisualPhase.IDLE
        private var rmsLevel: Float = 0f
        private var animPhase: Float = 0f

        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 1200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                animPhase = it.animatedValue as Float
                invalidate()
            }
        }

        fun updateState(newPhase: VisualPhase, rms: Float) {
            phase = newPhase
            rmsLevel = rms
            invalidate()
        }

        fun startAnimating() {
            if (!animator.isStarted) animator.start()
        }

        fun stopAnimating() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = (minOf(width, height) / 2f) * 0.78f

            val coreColor = when (phase) {
                VisualPhase.LISTENING -> Color.parseColor("#1BE0B0")
                VisualPhase.SPEAKING -> Color.parseColor("#38BDF8")
                VisualPhase.THINKING -> Color.parseColor("#A78BFA")
                VisualPhase.MUTED -> Color.parseColor("#475569")
                VisualPhase.IDLE -> Color.parseColor("#2DD4BF")
            }
            val outerEdgeColor = when (phase) {
                VisualPhase.LISTENING -> Color.parseColor("#0B5E4F")
                VisualPhase.SPEAKING -> Color.parseColor("#2A267A")
                VisualPhase.THINKING -> Color.parseColor("#311B6B")
                VisualPhase.MUTED -> Color.parseColor("#1E293B")
                VisualPhase.IDLE -> Color.parseColor("#143B5C")
            }

            // Soft outer glow
            val pulseBoost = when (phase) {
                VisualPhase.LISTENING -> 1f + rmsLevel * 0.14f + 0.05f * sin(animPhase.toDouble()).toFloat()
                VisualPhase.SPEAKING -> 1f + 0.09f * sin((animPhase * 2f).toDouble()).toFloat()
                VisualPhase.THINKING -> 1f + 0.06f * sin(animPhase.toDouble()).toFloat()
                else -> 1f
            }

            haloPaint.shader = RadialGradient(
                cx,
                cy,
                radius * 1.28f * pulseBoost,
                intArrayOf(
                    Color.argb(145, Color.red(coreColor), Color.green(coreColor), Color.blue(coreColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius * 1.25f * pulseBoost, haloPaint)

            // Main cosmic sphere
            bodyPaint.shader = RadialGradient(
                cx - radius * 0.25f,
                cy - radius * 0.28f,
                radius * 1.1f,
                intArrayOf(coreColor, outerEdgeColor),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, bodyPaint)

            ringPaint.strokeWidth = radius * 0.09f
            ringPaint.color = Color.argb(190, 255, 255, 255)
            canvas.drawCircle(cx, cy, radius * 0.96f, ringPaint)

            // Animated 3-dot voice indicator inside the circular dot ("• • •")
            val spacing = radius * 0.44f
            val baseDotR = radius * 0.145f
            for (i in -1..1) {
                val idxPhase = animPhase + (i + 1) * 0.9f
                val offsetY = when (phase) {
                    VisualPhase.SPEAKING -> -sin((idxPhase * 2f).toDouble()).toFloat() * (radius * 0.24f)
                    VisualPhase.LISTENING -> -sin(idxPhase.toDouble()).toFloat() * (radius * (0.14f + rmsLevel * 0.18f))
                    VisualPhase.THINKING -> -sin(idxPhase.toDouble()).toFloat() * (radius * 0.15f)
                    VisualPhase.IDLE -> -sin(idxPhase.toDouble()).toFloat() * (radius * 0.06f)
                    VisualPhase.MUTED -> 0f
                }
                val dotAlpha = if (phase == VisualPhase.MUTED) 130 else 245
                dotPaint.alpha = dotAlpha
                val dotRadius = if (phase == VisualPhase.THINKING) {
                    baseDotR * (0.85f + 0.30f * ((sin(idxPhase.toDouble()).toFloat() + 1f) / 2f))
                } else {
                    baseDotR
                }
                canvas.drawCircle(cx + i * spacing, cy + offsetY, dotRadius, dotPaint)
            }
        }
    }

    companion object {
        private const val TAG = "HumuDotOverlay"
    }
}
