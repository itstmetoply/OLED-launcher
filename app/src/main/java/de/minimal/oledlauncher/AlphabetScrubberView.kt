package de.minimal.oledlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import kotlin.math.exp

/**
 * Zweistufige 120Hz-Magnet-Buchstabenleiste (rechts oder gespiegelt links):
 *  - Phase 1 (am Rand): A-Z-Welle springt zum Buchstaben. Loslassen bricht sauber ab.
 *  - Phase 2 (Daumen Richtung Liste ziehen): A-Z friert ein, der Magnet fängt die App
 *    auf Daumenhöhe ein und öffnet sie direkt beim Loslassen.
 */
class AlphabetScrubberView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var sections: List<Char> = DEFAULT_SECTIONS
    private var activeIndex: Int = -1
    private var isScrubbing: Boolean = false
    private var isMagnetActive: Boolean = false
    private var leftHanded: Boolean = false

    private var accentColor: Int = Color.WHITE
    private var restingColor: Int = Color.parseColor("#222222")
    private var activeDimColor: Int = Color.parseColor("#444444")

    private val waveSpring = SpringValue(0f, stiffness = 360f, dampingRatio = 0.68f)
    private val magnetSpring = SpringValue(0f, stiffness = 420f, dampingRatio = 0.74f)
    private val touchYSpring = SpringValue(0f, stiffness = 780f, dampingRatio = 0.86f)
    private var animRunning = false
    private var lastFrameNanos = 0L

    private val touchStripWidthPx = UiKit.dpF(context, 44f)
    private val restEdgeInsetPx = UiKit.dpF(context, 12f)
    private val maxWaveShiftPx = UiKit.dpF(context, 56f)
    private val waveSigmaPx = UiKit.dpF(context, 72f)
    private val magnetEnterDistPx = UiKit.dpF(context, 46f)
    private val magnetExitDistPx = UiKit.dpF(context, 32f)
    private val baseTextPx = spToPx(9f)
    private val maxTextPx = spToPx(22f)

    var onSectionSelected: ((Char) -> Unit)? = null
    var onScrubStateChanged: ((active: Boolean, magnetCapturedOnRelease: Boolean) -> Unit)? = null
    var onMagnetModeChanged: ((magnetActive: Boolean) -> Unit)? = null
    var onWaveFrame: ((waveAmount: Float, magnetAmount: Float, fingerY: Float, magnetActive: Boolean) -> Unit)? = null

    val currentWaveAmount: Float get() = waveSpring.value
    val currentMagnetAmount: Float get() = magnetSpring.value
    val currentFingerY: Float get() = touchYSpring.value
    val isInMagnetMode: Boolean get() = isMagnetActive

    private val regularTypeface = UiKit.monoTypeface(context, bold = false)
    private val boldTypeface = UiKit.monoTypeface(context, bold = true)

    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastFrameNanos == 0L) 0.008f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
            lastFrameNanos = frameTimeNanos

            val a1 = waveSpring.step(dt)
            val a2 = magnetSpring.step(dt)
            val a3 = touchYSpring.step(dt)
            invalidate()
            onWaveFrame?.invoke(waveSpring.value, magnetSpring.value, touchYSpring.value, isMagnetActive)

            if (a1 || a2 || a3) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                animRunning = false
                lastFrameNanos = 0L
                onWaveFrame?.invoke(0f, 0f, touchYSpring.value, false)
            }
        }
    }

    fun applyColors(accent: Int, rest: Int, activeDim: Int) {
        accentColor = accent
        restingColor = rest
        activeDimColor = activeDim
        invalidate()
    }

    fun setLeftHanded(left: Boolean) {
        if (leftHanded != left) {
            leftHanded = left
            invalidate()
        }
    }

    fun setSections(newSections: List<Char>) {
        sections = if (newSections.isEmpty()) DEFAULT_SECTIONS else newSections
        activeIndex = -1
        invalidate()
    }

    private fun startLoop() {
        if (!animRunning) {
            animRunning = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animRunning = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sections.isEmpty()) return

        val availableHeight = height - paddingTop - paddingBottom
        if (availableHeight <= 0) return

        val step = availableHeight.toFloat() / sections.size
        val baseX = if (leftHanded) restEdgeInsetPx else width - restEdgeInsetPx
        val shiftDir = if (leftHanded) 1f else -1f

        val waveAmt = waveSpring.value.coerceIn(0f, 1.2f)
        val magAmt = magnetSpring.value.coerceIn(0f, 1.2f)
        val fingerY = touchYSpring.value

        // Im Magnet-Modus tritt die A-Z-Welle sanft zurück, damit die eingefangene App im Fokus steht
        val scrubberVisualWave = waveAmt * (1f - magAmt.coerceIn(0f, 1f) * 0.62f)
        val scrubberAlphaScale = 1f - magAmt.coerceIn(0f, 1f) * 0.58f

        if (waveAmt > 0.03f) {
            dotPaint.color = accentColor
            dotPaint.alpha = (waveAmt.coerceIn(0f, 1f) * 230f).toInt()
            val clampedDotY = fingerY.coerceIn(paddingTop.toFloat(), (height - paddingBottom).toFloat())
            val dotX = if (leftHanded) UiKit.dpF(context, 4f) else width - UiKit.dpF(context, 4f)
            val dotR = UiKit.dpF(context, if (isMagnetActive) 3.0f else 2.2f)
            canvas.drawCircle(dotX, clampedDotY, dotR, dotPaint)
        }

        val baseColorNow = MotionKit.lerpColor(restingColor, activeDimColor, scrubberVisualWave.coerceIn(0f, 1f))

        for (i in sections.indices) {
            val yCenter = paddingTop + step * i + step / 2f
            val dy = yCenter - fingerY
            val gaussian = if (scrubberVisualWave > 0.005f) {
                exp(-(dy * dy) / (2f * waveSigmaPx * waveSigmaPx))
            } else {
                0f
            }
            val lift = (gaussian * scrubberVisualWave).coerceIn(0f, 1.2f)
            val isSelected = i == activeIndex && isScrubbing

            val drawX = baseX + shiftDir * (lift * maxWaveShiftPx)
            letterPaint.textSize = baseTextPx + (maxTextPx - baseTextPx) * lift.coerceIn(0f, 1f)
            letterPaint.typeface = if (lift > 0.42f || isSelected) boldTypeface else regularTypeface
            val col = if (isSelected) {
                accentColor
            } else {
                MotionKit.lerpColor(baseColorNow, accentColor, (lift * 0.90f).coerceIn(0f, 1f))
            }
            letterPaint.color = col
            letterPaint.alpha = (Color.alpha(col) * scrubberAlphaScale).toInt().coerceIn(28, 255)

            val baseline = yCenter - (letterPaint.descent() + letterPaint.ascent()) / 2f
            canvas.drawText(sections[i].toString(), drawX, baseline, letterPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sections.isEmpty()) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val insideStrip = if (leftHanded) {
                    event.x <= touchStripWidthPx
                } else {
                    event.x >= width - touchStripWidthPx
                }
                if (!insideStrip) return false

                isScrubbing = true
                isMagnetActive = false
                parent?.requestDisallowInterceptTouchEvent(true)
                touchYSpring.snapTo(event.y)
                waveSpring.target = 1f
                magnetSpring.target = 0f
                onScrubStateChanged?.invoke(true, false)
                handleTouchY(event.y)
                startLoop()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScrubbing) return false
                touchYSpring.target = event.y

                val inwardDist = if (leftHanded) {
                    event.x.coerceAtLeast(0f)
                } else {
                    (width - event.x).coerceAtLeast(0f)
                }

                if (!isMagnetActive && inwardDist >= magnetEnterDistPx) {
                    isMagnetActive = true
                    magnetSpring.target = 1f
                    onMagnetModeChanged?.invoke(true)
                } else if (isMagnetActive && inwardDist <= magnetExitDistPx) {
                    isMagnetActive = false
                    magnetSpring.target = 0f
                    onMagnetModeChanged?.invoke(false)
                }

                if (!isMagnetActive) {
                    handleTouchY(event.y)
                }
                startLoop()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isScrubbing) return false
                val shouldLaunch = (event.actionMasked == MotionEvent.ACTION_UP) && isMagnetActive
                isScrubbing = false
                isMagnetActive = false
                activeIndex = -1
                waveSpring.target = 0f
                magnetSpring.target = 0f
                onScrubStateChanged?.invoke(false, shouldLaunch)
                parent?.requestDisallowInterceptTouchEvent(false)
                startLoop()
                performClick()
                return true
            }
        }
        return false
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun handleTouchY(y: Float) {
        val availableHeight = height - paddingTop - paddingBottom
        if (availableHeight <= 0) return

        val clampedY = (y - paddingTop).coerceIn(0f, availableHeight - 1f)
        val index = ((clampedY / availableHeight) * sections.size)
            .toInt()
            .coerceIn(0, sections.lastIndex)

        if (index != activeIndex) {
            activeIndex = index
            onSectionSelected?.invoke(sections[index])
        }
    }

    private fun spToPx(sp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

    companion object {
        val DEFAULT_SECTIONS: List<Char> =
            listOf('★') + ('A'..'Z').toList() + listOf('#')
    }
}
