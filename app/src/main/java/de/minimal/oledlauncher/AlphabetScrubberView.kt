package de.minimal.oledlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View

class AlphabetScrubberView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var sections: List<Char> = DEFAULT_SECTIONS
    private var activeIndex: Int = -1

    var onSectionSelected: ((Char) -> Unit)? = null
    var onScrubStateChanged: ((Boolean) -> Unit)? = null

    private val defaultPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#555555")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        textSize = spToPx(10.5f)
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = spToPx(15f)
    }

    fun setAccentColor(color: Int) {
        activePaint.color = color
        invalidate()
    }

    fun setSections(newSections: List<Char>) {
        sections = if (newSections.isEmpty()) DEFAULT_SECTIONS else newSections
        activeIndex = -1
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sections.isEmpty()) return

        val availableHeight = height - paddingTop - paddingBottom
        if (availableHeight <= 0) return

        val step = availableHeight.toFloat() / sections.size
        val centerX = width / 2f

        for (i in sections.indices) {
            val paint = if (i == activeIndex) activePaint else defaultPaint
            val text = sections[i].toString()
            val yCenter = paddingTop + step * i + step / 2f
            val baseline = yCenter - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(text, centerX, baseline, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sections.isEmpty()) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onScrubStateChanged?.invoke(true)
                handleTouchY(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                handleTouchY(event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeIndex = -1
                invalidate()
                onScrubStateChanged?.invoke(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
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
            invalidate()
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
