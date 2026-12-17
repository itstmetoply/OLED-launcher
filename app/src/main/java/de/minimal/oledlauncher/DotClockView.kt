package de.minimal.oledlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Prozedurale 5x7-Dot-Matrix-Uhr im Industrial/Nothing-Stil.
 */
class DotClockView(context: Context) : View(context) {

    private var timeText: String = "00:00"
    private var dotPitchPx: Float = UiKit.dpF(context, 6.2f)
    private var dotRadiusPx: Float = UiKit.dpF(context, 2.2f)
    private var charGapCols: Float = 1.35f

    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val unlitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#161616")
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
        dotPitchPx = UiKit.dpF(context, 6.2f * scale)
        dotRadiusPx = UiKit.dpF(context, 2.2f * scale)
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
                        val r = if (active) dotRadiusPx else dotRadiusPx * 0.68f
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
