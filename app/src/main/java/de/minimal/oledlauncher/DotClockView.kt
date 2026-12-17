package de.minimal.oledlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View

/**
 * Prozedurale 5x7-Dot-Matrix-Uhr im Industrial/Nothing-Stil.
 */
class DotClockView(context: Context) : View(context) {

    private var timeText: String = "00:00"
    private var dotPitchPx: Float = UiKit.dpF(context, 6.0f)
    private var dotRadiusPx: Float = UiKit.dpF(context, 2.1f)
    private var charGapCols: Float = 1.35f

    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6E6E6")
        style = Paint.Style.FILL
    }

    private val unlitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#131313")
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

    fun setAccentColor(color: Int) {
        colonPaint.color = color
        invalidate()
    }

    fun setCompactScale(scale: Float) {
        dotPitchPx = UiKit.dpF(context, 6.0f * scale)
        dotRadiusPx = UiKit.dpF(context, 2.1f * scale)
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
                        val r = if (active) dotRadiusPx else dotRadiusPx * 0.65f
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
 * Zweizeilige Always-On-Display Uhr (Stunden groß oben, Minuten direkt darunter + Akzentpunkt).
 */
class StackedClockView(context: Context) : View(context) {

    private var hours: String = "00"
    private var minutes: String = "00"
    private var scaleFactor: Float = 1f

    private val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#ECECEC")
        typeface = UiKit.typefaceFor(context, 0, bold = false)
        letterSpacing = -0.04f
    }

    private val minutePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9A9A9A")
        typeface = UiKit.typefaceFor(context, 0, bold = true)
        letterSpacing = -0.04f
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
            50f * scaleFactor,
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
        val dotSpace = UiKit.dpF(context, 14f * scaleFactor)
        val lineH = hourPaint.textSize * 0.88f
        val totalW = (textW + dotSpace + paddingLeft + paddingRight).toInt()
        val totalH = (lineH * 2f + UiKit.dpF(context, 6f * scaleFactor) + paddingTop + paddingBottom).toInt()
        setMeasuredDimension(
            resolveSize(totalW.coerceAtLeast(1), widthMeasureSpec),
            resolveSize(totalH.coerceAtLeast(1), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val x = paddingLeft.toFloat()
        val lineH = hourPaint.textSize * 0.88f
        val y1 = paddingTop.toFloat() + lineH * 0.90f
        val y2 = y1 + lineH * 0.96f

        canvas.drawText(hours, x, y1, hourPaint)
        canvas.drawText(minutes, x, y2, minutePaint)

        val minW = minutePaint.measureText(minutes)
        val dotR = UiKit.dpF(context, 2.7f * scaleFactor)
        val dotCx = x + minW + UiKit.dpF(context, 7f * scaleFactor)
        val dotCy = y2 - dotR * 1.4f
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

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#181818")
        style = Paint.Style.FILL
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6E6E6E")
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

    fun setAccentColor(color: Int) {
        accentColor = color
        updateFillColor()
        invalidate()
    }

    private fun updateFillColor() {
        fillPaint.color = when {
            percent <= 15 && !charging -> Color.parseColor("#FF453A")
            percent <= 25 && !charging -> Color.parseColor("#FFB300")
            charging -> accentColor
            else -> Color.parseColor("#6E6E6E")
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(UiKit.dp(context, 68), UiKit.dp(context, 2))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        trackRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(trackRect, r, r, trackPaint)

        val fillW = (w * (percent / 100f)).coerceAtLeast(h)
        fillRect.set(0f, 0f, fillW, h)
        canvas.drawRoundRect(fillRect, r, r, fillPaint)
    }
}
