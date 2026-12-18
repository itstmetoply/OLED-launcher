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
import kotlin.math.cos
import kotlin.math.exp

/**
 * Gekrümmtes 120Hz-Buchstabenrad („ins Display gedreht“) mit frühem Ein-Daumen-Magneten:
 *  - Buchstaben liegen nicht mehr in einer starren Linie, sondern auf einem weichen 3D-Bogen,
 *    der oben und unten perspektivisch ins Display zurückkippt.
 *  - Stufenlose X-Nähe (`proximity`) skaliert & weichzeichnet die App-Liste schon beim Rüberziehen.
 *  - Magnet greift bereits vor der Mitte (ab 33% nach innen), 15% kräftiger als in v5.1.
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
    private var curved3d: Boolean = true

    private var accentColor: Int = Color.WHITE
    private var restingColor: Int = Color.parseColor("#282828")
    private var activeDimColor: Int = Color.parseColor("#4D4D4D")

    private val waveSpring = SpringValue(0f, stiffness = 310f, dampingRatio = 0.62f)
    private val magnetSpring = SpringValue(0f, stiffness = 320f, dampingRatio = 0.68f)
    private val proximitySpring = SpringValue(0f, stiffness = 280f, dampingRatio = 0.78f)
    private val touchYSpring = SpringValue(0f, stiffness = 700f, dampingRatio = 0.82f)
    private val touchXSpring = SpringValue(0f, stiffness = 560f, dampingRatio = 0.84f)
    private var animRunning = false
    private var lastFrameNanos = 0L

    private val touchStripWidthPx = UiKit.dpF(context, 48f)
    private val restEdgeInsetPx = UiKit.dpF(context, 13f)
    private val restArcDepthPx = UiKit.dpF(context, 14f)
    private val maxWaveShiftPx = UiKit.dpF(context, 62f)
    private val waveSigmaPx = UiKit.dpF(context, 78f)
    private val baseTextPx = spToPx(11.4f)
    private val maxTextPx = spToPx(25f)

    // Magnet startet bereits vor der Mitte (~33% vom Rand nach innen)
    private val magnetEnterFraction = 0.33f
    private val magnetExitFraction = 0.24f

    var onSectionSelected: ((sectionChar: Char, fingerY: Float) -> Unit)? = null
    var onScrubStateChanged: ((active: Boolean, magnetCapturedOnRelease: Boolean) -> Unit)? = null
    var onMagnetModeChanged: ((magnetActive: Boolean) -> Unit)? = null
    var onWaveFrame: ((
        waveAmount: Float,
        magnetAmount: Float,
        proximity: Float,
        fingerScreenX: Float,
        fingerY: Float,
        magnetActive: Boolean
    ) -> Unit)? = null

    val currentSectionChar: Char?
        get() = sections.getOrNull(activeIndex)

    val currentWaveAmount: Float get() = waveSpring.value
    val currentMagnetAmount: Float get() = magnetSpring.value
    val currentProximity: Float get() = proximitySpring.value
    val currentFingerScreenX: Float get() = touchXSpring.value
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
            val a3 = proximitySpring.step(dt)
            val a4 = touchYSpring.step(dt)
            val a5 = touchXSpring.step(dt)
            invalidate()
            onWaveFrame?.invoke(
                waveSpring.value,
                magnetSpring.value,
                proximitySpring.value,
                touchXSpring.value,
                touchYSpring.value,
                isMagnetActive
            )

            if (isScrubbing || a1 || a2 || a3 || a4 || a5) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                animRunning = false
                lastFrameNanos = 0L
                onWaveFrame?.invoke(0f, 0f, 0f, touchXSpring.value, touchYSpring.value, false)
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

    fun setCurved3d(enabled: Boolean) {
        if (curved3d != enabled) {
            curved3d = enabled
            invalidate()
        }
    }

    fun setSections(newSections: List<Char>) {
        sections = if (newSections.isEmpty()) DEFAULT_SECTIONS else newSections
        activeIndex = -1
        invalidate()
    }

    private fun containerWidthPx(): Float {
        val pw = (parent as? View)?.width ?: 0
        return if (pw > 0) pw.toFloat() else resources.displayMetrics.widthPixels.toFloat()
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
        val midY = paddingTop + availableHeight * 0.5f
        val halfH = (availableHeight * 0.5f).coerceAtLeast(1f)
        val baseX = if (leftHanded) restEdgeInsetPx else width - restEdgeInsetPx
        val inwardDir = if (leftHanded) 1f else -1f

        val waveAmt = waveSpring.value.coerceIn(0f, 1.25f)
        val magAmt = magnetSpring.value.coerceIn(0f, 1.25f)
        val fingerY = touchYSpring.value

        val scrubberVisualWave = waveAmt * (1f - magAmt.coerceIn(0f, 1f) * 0.70f)
        val scrubberAlphaScale = 1f - magAmt.coerceIn(0f, 1f) * 0.68f

        if (waveAmt > 0.03f) {
            dotPaint.color = accentColor
            dotPaint.alpha = (waveAmt.coerceIn(0f, 1f) * 235f).toInt()
            val clampedDotY = fingerY.coerceIn(paddingTop.toFloat(), (height - paddingBottom).toFloat())
            val dotX = if (leftHanded) UiKit.dpF(context, 4f) else width - UiKit.dpF(context, 4f)
            val dotR = UiKit.dpF(context, if (isMagnetActive) 3.2f else 2.4f)
            canvas.drawCircle(dotX, clampedDotY, dotR, dotPaint)
        }

        val baseColorNow = MotionKit.lerpColor(restingColor, activeDimColor, scrubberVisualWave.coerceIn(0f, 1f))

        for (i in sections.indices) {
            val yCenter = paddingTop + step * i + step / 2f
            val normY = ((yCenter - midY) / halfH).coerceIn(-1f, 1f)
            val depthCos = if (curved3d) cos(normY * 1.02f) else 1f

            val dy = yCenter - fingerY
            val gaussian = if (scrubberVisualWave > 0.005f) {
                exp(-(dy * dy) / (2f * waveSigmaPx * waveSigmaPx))
            } else {
                0f
            }
            val lift = (gaussian * scrubberVisualWave).coerceIn(0f, 1.25f)
            val isSelected = i == activeIndex && isScrubbing

            // Sanfte Bogenkrümmung ins Display hinein (Mitte stolz nach innen, oben/unten rollen weg)
            val restArcShift = if (curved3d) (depthCos - 0.52f).coerceAtLeast(0f) * restArcDepthPx * 2.0f else 0f
            val drawX = baseX + inwardDir * (restArcShift + lift * maxWaveShiftPx)

            val depthTextFactor = if (curved3d) (0.86f + 0.14f * depthCos) else 1f
            letterPaint.textSize = (baseTextPx * depthTextFactor) + (maxTextPx - baseTextPx) * lift.coerceIn(0f, 1f)
            letterPaint.typeface = if (lift > 0.38f || isSelected) boldTypeface else regularTypeface
            val col = if (isSelected) {
                accentColor
            } else {
                MotionKit.lerpColor(baseColorNow, accentColor, (lift * 0.92f).coerceIn(0f, 1f))
            }
            val depthAlpha = if (curved3d) (0.58f + 0.42f * depthCos) else 1f
            val finalAlpha = (Color.alpha(col) * depthAlpha * scrubberAlphaScale)
                .toInt()
                .coerceIn(if (isSelected) 160 else 20, 255)
            letterPaint.color = col
            letterPaint.alpha = finalAlpha

            val baseline = yCenter - (letterPaint.descent() + letterPaint.ascent()) / 2f

            if (curved3d) {
                // Perspektivische 3D-Verkürzung & leichte Drehung entlang der Trommel-Kurve
                val upright = lift.coerceIn(0f, 1f)
                val vScale = (0.68f + 0.32f * depthCos) * (1f - upright) + 1f * upright
                val hScale = (0.86f + 0.14f * depthCos) * (1f - upright) + 1f * upright
                val tiltDeg = normY * (if (leftHanded) -12f else 12f) * (1f - upright * 0.85f)

                canvas.save()
                canvas.translate(drawX, yCenter)
                canvas.rotate(tiltDeg)
                canvas.scale(hScale, vScale)
                canvas.drawText(sections[i].toString(), 0f, baseline - yCenter, letterPaint)
                canvas.restore()
            } else {
                canvas.drawText(sections[i].toString(), drawX, baseline, letterPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sections.isEmpty()) return false

        val containerW = containerWidthPx().coerceAtLeast(1f)
        val fingerScreenX = (left + event.x).coerceIn(0f, containerW)
        val inwardDist = if (leftHanded) fingerScreenX else (containerW - fingerScreenX)
        val inwardFraction = (inwardDist / containerW).coerceIn(0f, 1f)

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
                touchXSpring.snapTo(fingerScreenX)
                proximitySpring.snapTo(inwardFraction)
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
                touchXSpring.target = fingerScreenX
                proximitySpring.target = inwardFraction

                if (!isMagnetActive && inwardFraction >= magnetEnterFraction) {
                    isMagnetActive = true
                    magnetSpring.target = 1f
                    onMagnetModeChanged?.invoke(true)
                } else if (isMagnetActive && inwardFraction <= magnetExitFraction) {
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
                proximitySpring.target = 0f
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
            onSectionSelected?.invoke(sections[index], y)
        }
    }

    private fun spToPx(sp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

    companion object {
        val DEFAULT_SECTIONS: List<Char> =
            listOf('★') + ('A'..'Z').toList() + listOf('#')
    }
}


/**
 * Taktile Buchstaben-Lupe im Kreis:
 * Schwebt beim Ziehen über die A-Z-Leiste frei neben dem Daumen (nie darunter),
 * zeigt den aktuell gewählten Buchstaben vergrößert im Linsen-Kreis
 * und blendet sanft aus, sobald der App-Magnet einrastet.
 */
class LetterLoupeView(context: Context) : View(context) {

    private var letter: String = ""
    private var accentColor: Int = Color.WHITE
    private var lensSizePx: Float = UiKit.dpF(context, 68f)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0C0C0C")
        style = Paint.Style.FILL
    }

    private val outerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = UiKit.dpF(context, 1.5f)
    }

    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#242424")
        style = Paint.Style.STROKE
        strokeWidth = UiKit.dpF(context, 1f)
    }

    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = UiKit.dpF(context, 1.4f)
        strokeCap = Paint.Cap.ROUND
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = UiKit.monoTypeface(context, bold = true)
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            29f,
            context.resources.displayMetrics
        )
    }

    private val glintRect = android.graphics.RectF()

    init {
        visibility = View.GONE
        alpha = 0f
        isClickable = false
        isFocusable = false
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        outerRimPaint.color = color
        textPaint.color = color
        invalidate()
    }

    fun setLetter(ch: Char?) {
        val next = ch?.toString().orEmpty()
        if (next != letter) {
            letter = next
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = (lensSizePx + UiKit.dpF(context, 6f)).toInt()
        setMeasuredDimension(px, px)
    }

    override fun onDraw(canvas: Canvas) {
        if (letter.isEmpty()) return
        val cx = width / 2f
        val cy = height / 2f
        val outerR = lensSizePx * 0.5f - UiKit.dpF(context, 1f)
        val innerR = outerR - UiKit.dpF(context, 4.5f)

        canvas.drawCircle(cx, cy, outerR, fillPaint)
        canvas.drawCircle(cx, cy, innerR, innerRimPaint)
        canvas.drawCircle(cx, cy, outerR, outerRimPaint)

        // Subtiler Linsen-Lichtbogen oben links (Lupe-Optik)
        val gr = outerR - UiKit.dpF(context, 6f)
        glintRect.set(cx - gr, cy - gr, cx + gr, cy + gr)
        canvas.drawArc(glintRect, 205f, 48f, false, glintPaint)

        val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(letter, cx, baseline, textPaint)
    }
}
