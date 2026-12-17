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
 * 120Hz-Buchstabenleiste mit elastischer Gauß-Welle (Niagara-Physik).
 * Überlagert den rechten Rand, fängt Touches aber nur im äußersten 38dp-Streifen ab.
 */
class AlphabetScrubberView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var sections: List<Char> = DEFAULT_SECTIONS
    private var activeIndex: Int = -1
    private var isScrubbing: Boolean = false

    private var accentColor: Int = Color.WHITE
    private val mutedColor: Int = Color.parseColor("#4F4F4F")

    private val waveSpring = SpringValue(0f, stiffness = 420f, dampingRatio = 0.72f)
    private val touchYSpring = SpringValue(0f, stiffness = 780f, dampingRatio = 0.88f)
    private var animRunning = false
    private var lastFrameNanos = 0L

    private val touchStripWidthPx = UiKit.dpF(context, 38f)
    private val restRightInsetPx = UiKit.dpF(context, 16f)
    private val maxWaveShiftPx = UiKit.dpF(context, 38f)
    private val waveSigmaPx = UiKit.dpF(context, 54f)
    private val baseTextPx = spToPx(10.5f)
    private val maxTextPx = spToPx(19f)

    var onSectionSelected: ((Char) -> Unit)? = null
    var onScrubStateChanged: ((Boolean) -> Unit)? = null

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
            val a2 = touchYSpring.step(dt)
            invalidate()

            if (a1 || a2) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                animRunning = false
                lastFrameNanos = 0L
            }
        }
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        invalidate()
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
        val baseX = width - restRightInsetPx
        val waveAmt = waveSpring.value.coerceIn(0f, 1.15f)
        val fingerY = touchYSpring.value

        // Subtiler vertikaler Indikator-Punkt am rechten Rand beim Ziehen
        if (waveAmt > 0.03f) {
            dotPaint.color = accentColor
            dotPaint.alpha = (waveAmt.coerceIn(0f, 1f) * 210f).toInt()
            canvas.drawCircle(width - UiKit.dpF(context, 4f), fingerY.coerceIn(paddingTop.toFloat(), (height - paddingBottom).toFloat()), UiKit.dpF(context, 2.2f), dotPaint)
        }

        for (i in sections.indices) {
            val yCenter = paddingTop + step * i + step / 2f
            val dy = yCenter - fingerY
            val gaussian = if (waveAmt > 0.005f) {
                exp(-(dy * dy) / (2f * waveSigmaPx * waveSigmaPx))
            } else {
                0f
            }
            val lift = (gaussian * waveAmt).coerceIn(0f, 1.15f)
            val isSelected = i == activeIndex && isScrubbing

            val drawX = baseX - lift * maxWaveShiftPx
            letterPaint.textSize = baseTextPx + (maxTextPx - baseTextPx) * lift.coerceIn(0f, 1f)
            letterPaint.typeface = if (lift > 0.45f || isSelected) boldTypeface else regularTypeface
            letterPaint.color = if (isSelected) {
                accentColor
            } else {
                MotionKit.lerpColor(mutedColor, accentColor, (lift * 0.85f).coerceIn(0f, 1f))
            }

            val baseline = yCenter - (letterPaint.descent() + letterPaint.ascent()) / 2f
            canvas.drawText(sections[i].toString(), drawX, baseline, letterPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sections.isEmpty()) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.x < width - touchStripWidthPx) {
                    return false
                }
                isScrubbing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                touchYSpring.snapTo(event.y)
                waveSpring.target = 1f
                onScrubStateChanged?.invoke(true)
                handleTouchY(event.y)
                startLoop()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScrubbing) return false
                touchYSpring.target = event.y
                handleTouchY(event.y)
                startLoop()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isScrubbing) return false
                isScrubbing = false
                activeIndex = -1
                waveSpring.target = 0f
                onScrubStateChanged?.invoke(false)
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
