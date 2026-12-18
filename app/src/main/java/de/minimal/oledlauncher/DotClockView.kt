package de.minimal.oledlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View

/**
 * Prozedurale 5x7-Dot-Matrix-Uhr – größer & präsenter als Always-On-Anker.
 */
class DotClockView(context: Context) : View(context) {

    private var timeText: String = "00:00"
    private var dotPitchPx: Float = UiKit.dpF(context, 7.6f)
    private var dotRadiusPx: Float = UiKit.dpF(context, 2.7f)
    private var charGapCols: Float = 1.35f

    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val unlitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F0F0F")
        style = Paint.Style.FILL
    }

    private val colonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    fun setTime(text: String) {
        if (timeText != text) {
            timeText = text
            requestLayout()
            invalidate()
        }
    }

    fun setColors(primary: Int, accent: Int, unlit: Int = Color.parseColor("#0F0F0F")) {
        litPaint.color = primary
        colonPaint.color = accent
        unlitPaint.color = unlit
        invalidate()
    }

    fun setAccentColor(color: Int) {
        colonPaint.color = color
        invalidate()
    }

    fun setCompactScale(scale: Float) {
        dotPitchPx = UiKit.dpF(context, 7.6f * scale)
        dotRadiusPx = UiKit.dpF(context, 2.7f * scale)
        requestLayout()
        invalidate()
    }

    private fun totalColumns(): Float {
        if (timeText.isEmpty()) return 0f
        var cols = 0f
        for (i in timeText.indices) {
            val glyph = GLYPHS[timeText[i]] ?: GLYPHS['0']!!
            cols += glyph[0].length
            if (i < timeText.lastIndex) cols += charGapCols
        }
        return cols
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (totalColumns() * dotPitchPx + paddingLeft + paddingRight).toInt()
        val h = (7f * dotPitchPx + paddingTop + paddingBottom).toInt()
        setMeasuredDimension(
            resolveSize(w.coerceAtLeast(1), widthMeasureSpec),
            resolveSize(h.coerceAtLeast(1), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        var colOffset = 0f
        val startX = paddingLeft.toFloat() + dotPitchPx * 0.5f
        val startY = paddingTop.toFloat() + dotPitchPx * 0.5f

        for (i in timeText.indices) {
            val ch = timeText[i]
            val glyph = GLYPHS[ch] ?: GLYPHS['0']!!
            val isColon = ch == ':'
            val cols = glyph[0].length

            for (row in 0 until 7) {
                val line = glyph[row]
                for (col in 0 until cols) {
                    val cx = startX + (colOffset + col) * dotPitchPx
                    val cy = startY + row * dotPitchPx
                    val active = line[col] == 'X'
                    val p = when {
                        active && isColon -> colonPaint
                        active -> litPaint
                        !isColon -> unlitPaint
                        else -> null
                    }
                    if (p != null) {
                        val r = if (active) dotRadiusPx else dotRadiusPx * 0.58f
                        canvas.drawCircle(cx, cy, r, p)
                    }
                }
            }
            colOffset += cols + charGapCols
        }
    }

    companion object {
        private val GLYPHS: Map<Char, Array<String>> = mapOf(
            '0' to arrayOf(".XXX.", "X...X", "X..XX", "X.X.X", "XX..X", "X...X", ".XXX."),
            '1' to arrayOf("..X..", ".XX..", "..X..", "..X..", "..X..", "..X..", ".XXX."),
            '2' to arrayOf(".XXX.", "X...X", "....X", "..XX.", ".X...", "X....", "XXXXX"),
            '3' to arrayOf(".XXX.", "X...X", "....X", "..XX.", "....X", "X...X", ".XXX."),
            '4' to arrayOf("...X.", "..XX.", ".X.X.", "X..X.", "XXXXX", "...X.", "...X."),
            '5' to arrayOf("XXXXX", "X....", "XXXX.", "....X", "....X", "X...X", ".XXX."),
            '6' to arrayOf(".XXX.", "X....", "XXXX.", "X...X", "X...X", "X...X", ".XXX."),
            '7' to arrayOf("XXXXX", "....X", "...X.", "..X..", ".X...", ".X...", ".X..."),
            '8' to arrayOf(".XXX.", "X...X", "X...X", ".XXX.", "X...X", "X...X", ".XXX."),
            '9' to arrayOf(".XXX.", "X...X", "X...X", ".XXXX", "....X", "...X.", ".XX.."),
            ':' to arrayOf("...", ".X.", ".X.", "...", ".X.", ".X.", "...")
        )
    }
}

/**
 * Große, zentrierte Always-On-Display Uhr (74sp) – kräftig und hellster Anker auf dem Screen.
 */
class StackedClockView(context: Context) : View(context) {

    private var hours: String = "00"
    private var minutes: String = "00"
    private var scaleFactor: Float = 1f

    private val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = UiKit.typefaceFor(context, 0, bold = false)
        letterSpacing = -0.045f
    }

    private val minutePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CFCFCF")
        textAlign = Paint.Align.CENTER
        typeface = UiKit.typefaceFor(context, 0, bold = true)
        isFakeBoldText = true
        letterSpacing = -0.045f
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    init {
        applySizes()
    }

    private fun applySizes() {
        val px = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            74f * scaleFactor,
            resources.displayMetrics
        )
        hourPaint.textSize = px
        minutePaint.textSize = px
    }

    fun setTime(hhMm: String) {
        val parts = hhMm.split(":")
        val h = parts.getOrNull(0) ?: "00"
        val m = parts.getOrNull(1) ?: "00"
        if (h != hours || m != minutes) {
            hours = h
            minutes = m
            requestLayout()
            invalidate()
        }
    }

    fun setColors(primary: Int, secondary: Int, accent: Int) {
        hourPaint.color = primary
        minutePaint.color = secondary
        dotPaint.color = accent
        invalidate()
    }

    fun setAccentColor(color: Int) {
        dotPaint.color = color
        invalidate()
    }

    fun setCompactScale(scale: Float) {
        scaleFactor = scale
        applySizes()
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val textW = maxOf(hourPaint.measureText(hours), minutePaint.measureText(minutes))
        val boldExtra = if (minutePaint.isFakeBoldText) minutePaint.textSize * 0.04f else 0f
        val dotSpace = UiKit.dpF(context, 44f * scaleFactor)
        val lineH = hourPaint.textSize * 0.84f
        val totalW = (textW + boldExtra + dotSpace + paddingLeft + paddingRight).toInt()
        val totalH = (lineH * 2f + UiKit.dpF(context, 4f * scaleFactor) + paddingTop + paddingBottom).toInt()
        setMeasuredDimension(
            resolveSize(totalW.coerceAtLeast(1), widthMeasureSpec),
            resolveSize(totalH.coerceAtLeast(1), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val lineH = hourPaint.textSize * 0.84f
        val y1 = paddingTop.toFloat() + lineH * 0.90f
        val y2 = y1 + lineH * 0.93f

        canvas.drawText(hours, cx, y1, hourPaint)
        canvas.drawText(minutes, cx, y2, minutePaint)

        val minW = minutePaint.measureText(minutes)
        val dotR = UiKit.dpF(context, 3.4f * scaleFactor)
        val edgeGuard = UiKit.dpF(context, 2f * scaleFactor)
        val dotCx = (cx + minW * 0.5f + UiKit.dpF(context, 10f * scaleFactor))
            .coerceAtMost(width - dotR - edgeGuard)
        val dotCy = y2 - dotR * 1.35f
        canvas.drawCircle(dotCx, dotCy, dotR, dotPaint)
    }
}

/**
 * Hauchdünne AOD-Instrumentenlinie für den Akkustand.
 */
class BatteryBarView(context: Context) : View(context) {

    private var percent: Int = 100
    private var charging: Boolean = false
    private var accentColor: Int = Color.WHITE
    private var nightMode: Boolean = false
    private var timerActive: Boolean = false
    private var timerProgress: Float = 0f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141414")
        style = Paint.Style.FILL
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4F4F4F")
        style = Paint.Style.FILL
    }

    private val trackRect = RectF()
    private val fillRect = RectF()

    fun updateBattery(pct: Int, isCharging: Boolean) {
        percent = pct.coerceIn(0, 100)
        charging = isCharging
        updateFillColor()
        invalidate()
    }

    fun updateTimerProgress(active: Boolean, remainingFraction: Float) {
        val clamped = remainingFraction.coerceIn(0f, 1f)
        if (timerActive != active || kotlin.math.abs(timerProgress - clamped) > 0.002f) {
            timerActive = active
            timerProgress = clamped
            updateFillColor()
            invalidate()
        }
    }

    fun setStyle(accent: Int, isNight: Boolean) {
        accentColor = accent
        nightMode = isNight
        trackPaint.color = if (isNight) Color.parseColor("#1D0606") else Color.parseColor("#141414")
        updateFillColor()
        invalidate()
    }

    private fun updateFillColor() {
        fillPaint.color = when {
            timerActive -> accentColor
            nightMode -> Color.parseColor("#7A1A1A")
            percent <= 15 && !charging -> Color.parseColor("#FF453A")
            percent <= 25 && !charging -> Color.parseColor("#FFB300")
            charging -> accentColor
            else -> Color.parseColor("#4F4F4F")
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(UiKit.dp(context, 80), UiKit.dp(context, 2))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        trackRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(trackRect, r, r, trackPaint)

        val ratio = if (timerActive) timerProgress else (percent / 100f)
        val fillW = (w * ratio).coerceIn(if (ratio > 0f) h else 0f, w)
        if (fillW > 0f) {
            fillRect.set(0f, 0f, fillW, h)
            canvas.drawRoundRect(fillRect, r, r, fillPaint)
        }
    }
}
