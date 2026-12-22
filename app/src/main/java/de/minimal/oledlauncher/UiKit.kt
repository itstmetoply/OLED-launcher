package de.minimal.oledlauncher

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class LauncherPalette(
    val clockPrimary: Int,
    val clockSecondary: Int,
    val accent: Int,
    val favText: Int,
    val appText: Int,
    val capturedText: Int,
    val headerText: Int,
    val metaText: Int,
    val anchorText: Int,
    val iconTint: Int,
    val scrubberRest: Int,
    val scrubberActiveDim: Int,
    val divider: Int
)

object UiKit {

    val BG_OLED: Int = Color.BLACK
    val SURFACE_CARD: Int = Color.parseColor("#0B0B0B")
    val SURFACE_ELEVATED: Int = Color.parseColor("#131313")
    val BORDER_SUBTLE: Int = Color.parseColor("#1E1E1E")
    val DIVIDER: Int = Color.parseColor("#161616")
    val TEXT_PRIMARY: Int = Color.parseColor("#EAEAEA")
    val TEXT_APP_AOD: Int = Color.parseColor("#9A9A9A")
    val TEXT_SECONDARY: Int = Color.parseColor("#7E7E7E")
    val TEXT_MUTED: Int = Color.parseColor("#424242")
    val DANGER: Int = Color.parseColor("#FF453A")

    val ACCENT_OPTIONS: List<Pair<String, Int>> = listOf(
        "Weiß" to Color.WHITE,
        "Amber" to Color.parseColor("#FFB300"),
        "Rot" to Color.parseColor("#FF3B30"),
        "Eisblau" to Color.parseColor("#64D2FF"),
        "Grün" to Color.parseColor("#30D158")
    )

    val FONT_OPTIONS: List<Pair<Int, String>> = listOf(
        0 to "Space",
        1 to "Mono",
        2 to "Editorial"
    )

    val CLOCK_OPTIONS: List<Pair<Int, String>> = listOf(
        3 to "AOD",
        1 to "Dot",
        0 to "Clean",
        2 to "Kompakt"
    )

    val MODE_OPTIONS: List<Pair<Int, String>> = listOf(
        LauncherPrefs.MODE_NORMAL to "Alltag",
        LauncherPrefs.MODE_FOCUS to "Fokus",
        LauncherPrefs.MODE_NIGHT to "Nacht"
    )

    val MAGNET_SENSITIVITY_OPTIONS: List<Pair<Int, String>> = listOf(
        0 to "Ruhig",
        1 to "Mittel",
        2 to "Direkt"
    )

    val SCREEN_TIME_RANGE_OPTIONS: List<Pair<Int, String>> = listOf(
        UsageTimeHelper.RANGE_TODAY to "Heute",
        UsageTimeHelper.RANGE_7_DAYS to "7 Tage"
    )

    /**
     * OLED-Lichtstärken-Staffelung:
     * Die große Uhr bleibt immer der hellste Anker (#FFFFFF),
     * während die fettere App-Liste angenehm gedimmt und sparsam ruht.
     */
    fun resolvePalette(prefs: LauncherPrefs, isNight: Boolean, isEco: Boolean): LauncherPalette {
        val rawDim = prefs.ambientDimPercent / 100f
        val dim = (rawDim * if (isEco) 0.72f else 1f).coerceIn(0.18f, 1f)

        if (isNight) {
            fun red(r: Int, g: Int = 0, b: Int = 0): Int =
                Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

            val clockR = if (isEco) 184 else 220
            val favR = (76 + 82 * dim).toInt()
            val appR = (52 + 66 * dim).toInt()
            val metaR = (46 + 44 * dim).toInt()
            return LauncherPalette(
                clockPrimary = red(clockR, 34, 30),
                clockSecondary = red((clockR * 0.72f).toInt(), 22, 20),
                accent = red(238, 60, 48),
                favText = red(favR, 20, 18),
                appText = red(appR, 14, 14),
                capturedText = red(255, 82, 68),
                headerText = red((36 + 28 * dim).toInt(), 10, 10),
                metaText = red(metaR, 14, 14),
                anchorText = red((56 + 46 * dim).toInt(), 16, 16),
                iconTint = red((38 + 24 * dim).toInt(), 10, 10),
                scrubberRest = red((42 + 24 * dim).toInt(), 8, 8),
                scrubberActiveDim = red((64 + 34 * dim).toInt(), 14, 14),
                divider = red(24, 6, 6)
            )
        }

        fun gray(v: Int): Int {
            val c = v.coerceIn(0, 255)
            return Color.rgb(c, c, c)
        }

        val clockP = if (isEco) gray(228) else Color.WHITE
        val clockS = if (isEco) gray(168) else gray(206)
        val accentNow = if (isEco) gray(188) else prefs.accentColor

        val favG = (84 + 108 * dim).toInt()      // bei 52% -> ~140 (#8C8C8C)
        val appG = (52 + 100 * dim).toInt()      // bei 52% -> ~104 (#686868)
        val metaG = (42 + 60 * dim).toInt()      // bei 52% -> ~73  (#494949)
        val headerG = (30 + 38 * dim).toInt()    // bei 52% -> ~50
        val iconG = (32 + 34 * dim).toInt()      // bei 52% -> ~50
        val scrubRestG = (38 + 34 * dim).toInt() // bei 52% -> ~56 (#383838)
        val scrubDimG = (54 + 44 * dim).toInt()

        return LauncherPalette(
            clockPrimary = clockP,
            clockSecondary = clockS,
            accent = accentNow,
            favText = gray(favG),
            appText = gray(appG),
            capturedText = Color.WHITE,
            headerText = gray(headerG),
            metaText = gray(metaG),
            anchorText = gray((54 + 62 * dim).toInt()),
            iconTint = gray(iconG),
            scrubberRest = gray(scrubRestG),
            scrubberActiveDim = gray(scrubDimG),
            divider = gray(18)
        )
    }

    private val fontCache = mutableMapOf<String, Typeface>()

    private fun loadAssetFont(context: Context, assetPath: String, fallback: Typeface): Typeface {
        return fontCache.getOrPut(assetPath) {
            try {
                Typeface.createFromAsset(context.assets, assetPath)
            } catch (_: Exception) {
                fallback
            }
        }
    }

    fun monoTypeface(context: Context, bold: Boolean = false): Typeface {
        val asset = if (bold) "fonts/jetbrains_mono_bold.ttf" else "fonts/jetbrains_mono_regular.ttf"
        val fallback = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
        return loadAssetFont(context, asset, fallback)
    }

    /**
     * Kräftigere Standard-Typografie (Medium statt dünnem Light) für bessere Lesbarkeit & Treffsicherheit.
     */
    fun typefaceFor(context: Context, fontStyle: Int, bold: Boolean = false): Typeface =
        when (fontStyle) {
            1 -> monoTypeface(context, bold)
            2 -> loadAssetFont(
                context,
                "fonts/editorial_serif.ttf",
                Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            )
            else -> loadAssetFont(
                context,
                "fonts/space_grotesk_medium.ttf",
                Typeface.create(
                    if (bold) "sans-serif-medium" else "sans-serif",
                    if (bold) Typeface.BOLD else Typeface.NORMAL
                )
            )
        }

    fun applyOledSystemBars(
        activity: Activity,
        hideStatusBar: Boolean = true,
        hideNavBar: Boolean = false,
        adjustNothing: Boolean = false
    ) {
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (adjustNothing) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }

        window.clearFlags(
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        if (hideStatusBar) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }

        if (hideNavBar) {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        }

        enforceBlackSystemBarViews(activity)
        window.decorView.post { enforceBlackSystemBarViews(activity) }
    }

    /**
     * Übermalt statusBarBackground, navigationBarBackground und DecorView hart mit #000000 (alpha=1f),
     * damit HyperOS beim Öffnen der Tastatur (Gboard) keinen hellen #F4EFF7-Balken oben einblenden kann.
     */
    fun enforceBlackSystemBarViews(activity: Activity) {
        val window = activity.window
        val decorBg = window.decorView.background
        if (decorBg !is ColorDrawable || decorBg.color != Color.BLACK) {
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            window.decorView.setBackgroundColor(Color.BLACK)
        }
        @Suppress("DEPRECATION")
        if (window.statusBarColor != Color.BLACK) {
            window.statusBarColor = Color.BLACK
        }
        @Suppress("DEPRECATION")
        if (window.navigationBarColor != Color.BLACK) {
            window.navigationBarColor = Color.BLACK
        }

        window.decorView.findViewById<View>(android.R.id.statusBarBackground)?.apply {
            val bg = background
            if (bg !is ColorDrawable || bg.color != Color.BLACK) {
                setBackgroundColor(Color.BLACK)
            }
            if (alpha != 1f) alpha = 1f
        }
        window.decorView.findViewById<View>(android.R.id.navigationBarBackground)?.apply {
            val bg = background
            if (bg !is ColorDrawable || bg.color != Color.BLACK) {
                setBackgroundColor(Color.BLACK)
            }
            if (alpha != 1f) alpha = 1f
        }
    }

    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun dpF(context: Context, value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        )

    fun cardDrawable(
        context: Context,
        radiusDp: Float = 18f,
        fill: Int = SURFACE_CARD,
        stroke: Int = BORDER_SUBTLE,
        strokeDp: Float = 1f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(context, radiusDp)
        setColor(fill)
        if (stroke != Color.TRANSPARENT && strokeDp > 0f) {
            setStroke(dpF(context, strokeDp).toInt().coerceAtLeast(1), stroke)
        }
    }

    fun pillDrawable(
        context: Context,
        fill: Int,
        stroke: Int = Color.TRANSPARENT,
        strokeDp: Float = 1f
    ): GradientDrawable = cardDrawable(context, 999f, fill, stroke, strokeDp)

    fun circleDrawable(
        context: Context,
        fill: Int,
        stroke: Int = Color.TRANSPARENT,
        strokeDp: Float = 1.5f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        if (stroke != Color.TRANSPARENT && strokeDp > 0f) {
            setStroke(dpF(context, strokeDp).toInt().coerceAtLeast(1), stroke)
        }
    }

    fun fadeEdgeDrawable(topToBottom: Boolean): GradientDrawable = GradientDrawable(
        if (topToBottom) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.BOTTOM_TOP,
        intArrayOf(Color.BLACK, Color.parseColor("#CC000000"), Color.TRANSPARENT)
    )

    fun topSheetDrawable(context: Context, radiusDp: Float = 26f): GradientDrawable {
        val r = dpF(context, radiusDp)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(SURFACE_CARD)
            setStroke(dp(context, 1), BORDER_SUBTLE)
        }
    }

    fun rippleSelectable(
        context: Context,
        radiusDp: Float = 12f,
        fill: Int = Color.TRANSPARENT,
        stroke: Int = Color.TRANSPARENT
    ): Drawable {
        val content = cardDrawable(
            context,
            radiusDp,
            fill,
            stroke,
            if (stroke == Color.TRANSPARENT) 0f else 1f
        )
        val mask = cardDrawable(context, radiusDp, Color.WHITE, Color.TRANSPARENT, 0f)
        return RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#22FFFFFF")),
            content,
            mask
        )
    }

    fun showBottomSheet(
        context: Context,
        content: View,
        blurTarget: View? = null,
        blurEnabled: Boolean = true
    ): Dialog {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = topSheetDrawable(context, 26f)
            setPadding(dp(context, 20), dp(context, 10), dp(context, 20), dp(context, 26))
        }

        val handleZone = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(context, 4), 0, dp(context, 14))
        }
        val handle = View(context).apply {
            background = pillDrawable(context, Color.parseColor("#343434"))
            layoutParams = LinearLayout.LayoutParams(dp(context, 42), dp(context, 4))
        }
        handleZone.addView(handle)

        var startRawY = 0f
        val dismissThreshold = dpF(context, 78f)
        handleZone.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (ev.rawY - startRawY).coerceAtLeast(0f)
                    wrapper.translationY = dy
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = (ev.rawY - startRawY).coerceAtLeast(0f)
                    if (dy > dismissThreshold) {
                        dialog.dismiss()
                    } else {
                        wrapper.animate()
                            .translationY(0f)
                            .setDuration(180L)
                            .setInterpolator(DecelerateInterpolator(2f))
                            .start()
                    }
                    true
                }
                else -> false
            }
        }

        wrapper.addView(handleZone)
        wrapper.addView(content)
        dialog.setContentView(wrapper)

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.62f)
            @Suppress("DEPRECATION")
            navigationBarColor = SURFACE_CARD
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isNavigationBarContrastEnforced = false
            }
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightNavigationBars = false
        }

        MotionKit.animateBlur(blurTarget, blurIn = true, enabled = blurEnabled)
        dialog.setOnDismissListener {
            MotionKit.animateBlur(blurTarget, blurIn = false, enabled = blurEnabled)
        }

        wrapper.translationY = dpF(context, 160f)
        wrapper.alpha = 0f
        dialog.show()
        wrapper.post {
            wrapper.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(230L)
                .setInterpolator(DecelerateInterpolator(2.3f))
                .start()
        }
        return dialog
    }
}

enum class IconType {
    SEARCH, SETTINGS, BACK, CLOSE, STAR, STAR_FILLED, EDIT, HIDE, INFO, TRASH, CHEVRON, HOME, PAUSE, FOCUS,
    CLOCK, PALETTE, HAND, BELL, MOON, APPS, EYE, FLASH
}

class LineIconView(
    context: Context,
    private val icon: IconType,
    tint: Int = Color.WHITE,
    private val sizeDp: Int = 20
) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = UiKit.dpF(context, 1.55f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }

    private val path = Path()
    private val rect = RectF()

    fun setTint(color: Int) {
        strokePaint.color = color
        fillPaint.color = color
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = UiKit.dp(context, sizeDp)
        setMeasuredDimension(px, px)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        when (icon) {
            IconType.SEARCH -> {
                canvas.drawCircle(w * 0.44f, h * 0.44f, w * 0.27f, strokePaint)
                canvas.drawLine(w * 0.64f, h * 0.64f, w * 0.85f, h * 0.85f, strokePaint)
            }
            IconType.SETTINGS -> {
                canvas.drawLine(w * 0.16f, h * 0.34f, w * 0.84f, h * 0.34f, strokePaint)
                canvas.drawCircle(w * 0.36f, h * 0.34f, w * 0.09f, fillPaint)
                canvas.drawLine(w * 0.16f, h * 0.66f, w * 0.84f, h * 0.66f, strokePaint)
                canvas.drawCircle(w * 0.64f, h * 0.66f, w * 0.09f, fillPaint)
            }
            IconType.BACK -> {
                canvas.drawLine(w * 0.24f, h * 0.50f, w * 0.80f, h * 0.50f, strokePaint)
                path.reset()
                path.moveTo(w * 0.48f, h * 0.26f)
                path.lineTo(w * 0.24f, h * 0.50f)
                path.lineTo(w * 0.48f, h * 0.74f)
                canvas.drawPath(path, strokePaint)
            }
            IconType.CLOSE -> {
                canvas.drawLine(w * 0.26f, h * 0.26f, w * 0.74f, h * 0.74f, strokePaint)
                canvas.drawLine(w * 0.74f, h * 0.26f, w * 0.26f, h * 0.74f, strokePaint)
            }
            IconType.STAR, IconType.STAR_FILLED -> {
                path.reset()
                val cx = w * 0.50f
                val cy = h * 0.52f
                val outerR = w * 0.38f
                val innerR = w * 0.16f
                for (i in 0 until 10) {
                    val angle = -PI / 2.0 + i * PI / 5.0
                    val r = if (i % 2 == 0) outerR else innerR
                    val x = cx + (r * cos(angle)).toFloat()
                    val y = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                if (icon == IconType.STAR_FILLED) {
                    canvas.drawPath(path, fillPaint)
                } else {
                    canvas.drawPath(path, strokePaint)
                }
            }
            IconType.EDIT -> {
                path.reset()
                path.moveTo(w * 0.22f, h * 0.78f)
                path.lineTo(w * 0.30f, h * 0.56f)
                path.lineTo(w * 0.68f, h * 0.18f)
                path.lineTo(w * 0.82f, h * 0.32f)
                path.lineTo(w * 0.44f, h * 0.70f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconType.HIDE -> {
                rect.set(w * 0.14f, h * 0.30f, w * 0.86f, h * 0.70f)
                canvas.drawOval(rect, strokePaint)
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.08f, fillPaint)
                canvas.drawLine(w * 0.20f, h * 0.80f, w * 0.80f, h * 0.20f, strokePaint)
            }
            IconType.INFO -> {
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.36f, strokePaint)
                canvas.drawCircle(w * 0.50f, h * 0.34f, w * 0.045f, fillPaint)
                canvas.drawLine(w * 0.50f, h * 0.46f, w * 0.50f, h * 0.68f, strokePaint)
            }
            IconType.TRASH -> {
                canvas.drawLine(w * 0.20f, h * 0.30f, w * 0.80f, h * 0.30f, strokePaint)
                canvas.drawLine(w * 0.38f, h * 0.20f, w * 0.62f, h * 0.20f, strokePaint)
                path.reset()
                path.moveTo(w * 0.28f, h * 0.30f)
                path.lineTo(w * 0.33f, h * 0.80f)
                path.lineTo(w * 0.67f, h * 0.80f)
                path.lineTo(w * 0.72f, h * 0.30f)
                canvas.drawPath(path, strokePaint)
            }
            IconType.CHEVRON -> {
                path.reset()
                path.moveTo(w * 0.38f, h * 0.26f)
                path.lineTo(w * 0.64f, h * 0.50f)
                path.lineTo(w * 0.38f, h * 0.74f)
                canvas.drawPath(path, strokePaint)
            }
            IconType.HOME -> {
                path.reset()
                path.moveTo(w * 0.18f, h * 0.48f)
                path.lineTo(w * 0.50f, h * 0.20f)
                path.lineTo(w * 0.82f, h * 0.48f)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(w * 0.28f, h * 0.46f)
                path.lineTo(w * 0.28f, h * 0.80f)
                path.lineTo(w * 0.72f, h * 0.80f)
                path.lineTo(w * 0.72f, h * 0.46f)
                canvas.drawPath(path, strokePaint)
            }
            IconType.PAUSE -> {
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.36f, strokePaint)
                canvas.drawLine(w * 0.50f, h * 0.50f, w * 0.50f, h * 0.28f, strokePaint)
                canvas.drawLine(w * 0.50f, h * 0.50f, w * 0.66f, h * 0.58f, strokePaint)
            }
            IconType.FOCUS -> {
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.34f, strokePaint)
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.10f, fillPaint)
            }
            IconType.CLOCK -> {
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.36f, strokePaint)
                canvas.drawLine(w * 0.50f, h * 0.50f, w * 0.50f, h * 0.27f, strokePaint)
                canvas.drawLine(w * 0.50f, h * 0.50f, w * 0.67f, h * 0.50f, strokePaint)
            }
            IconType.PALETTE -> {
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.36f, strokePaint)
                canvas.drawCircle(w * 0.38f, h * 0.42f, w * 0.055f, fillPaint)
                canvas.drawCircle(w * 0.55f, h * 0.35f, w * 0.055f, fillPaint)
                canvas.drawCircle(w * 0.64f, h * 0.52f, w * 0.055f, fillPaint)
            }
            IconType.HAND -> {
                canvas.drawLine(w * 0.22f, h * 0.50f, w * 0.78f, h * 0.50f, strokePaint)
                path.reset()
                path.moveTo(w * 0.38f, h * 0.32f)
                path.lineTo(w * 0.20f, h * 0.50f)
                path.lineTo(w * 0.38f, h * 0.68f)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(w * 0.62f, h * 0.32f)
                path.lineTo(w * 0.80f, h * 0.50f)
                path.lineTo(w * 0.62f, h * 0.68f)
                canvas.drawPath(path, strokePaint)
            }
            IconType.BELL -> {
                path.reset()
                path.moveTo(w * 0.24f, h * 0.68f)
                path.lineTo(w * 0.76f, h * 0.68f)
                path.moveTo(w * 0.30f, h * 0.68f)
                path.lineTo(w * 0.30f, h * 0.46f)
                rect.set(w * 0.30f, h * 0.24f, w * 0.70f, h * 0.64f)
                path.arcTo(rect, 180f, 180f, false)
                path.lineTo(w * 0.70f, h * 0.68f)
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(w * 0.50f, h * 0.78f, w * 0.05f, fillPaint)
            }
            IconType.MOON -> {
                path.reset()
                rect.set(w * 0.20f, h * 0.20f, w * 0.80f, h * 0.80f)
                path.arcTo(rect, 55f, 235f, false)
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(w * 0.64f, h * 0.34f, w * 0.045f, fillPaint)
            }
            IconType.APPS -> {
                val r = w * 0.07f
                canvas.drawCircle(w * 0.30f, h * 0.32f, r, fillPaint)
                canvas.drawCircle(w * 0.70f, h * 0.32f, r, fillPaint)
                canvas.drawCircle(w * 0.30f, h * 0.68f, r, fillPaint)
                canvas.drawCircle(w * 0.70f, h * 0.68f, r, fillPaint)
            }
            IconType.EYE -> {
                rect.set(w * 0.14f, h * 0.30f, w * 0.86f, h * 0.70f)
                canvas.drawOval(rect, strokePaint)
                canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.10f, fillPaint)
            }
            IconType.FLASH -> {
                path.reset()
                path.moveTo(w * 0.56f, h * 0.16f)
                path.lineTo(w * 0.28f, h * 0.54f)
                path.lineTo(w * 0.50f, h * 0.54f)
                path.lineTo(w * 0.44f, h * 0.84f)
                path.lineTo(w * 0.72f, h * 0.46f)
                path.lineTo(w * 0.50f, h * 0.46f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
        }
    }
}

class OledSwitchView(context: Context) : View(context) {

    var isChecked: Boolean = false
        set(value) {
            field = value
            thumbSpring.target = if (value) 1f else 0f
            startAnim()
        }

    var accentColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    var onCheckedChange: ((Boolean) -> Unit)? = null

    private val thumbSpring = SpringValue(0f, stiffness = 560f, dampingRatio = 0.78f)
    private var animating = false
    private var lastNanos = 0L

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiKit.dpF(context, 1.2f)
        color = Color.parseColor("#333333")
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trackRect = RectF()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastNanos == 0L) 0.008f else (frameTimeNanos - lastNanos) / 1_000_000_000f
            lastNanos = frameTimeNanos
            val active = thumbSpring.step(dt)
            invalidate()
            if (active) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                animating = false
                lastNanos = 0L
            }
        }
    }

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            isChecked = !isChecked
            onCheckedChange?.invoke(isChecked)
        }
    }

    fun setCheckedImmediate(checked: Boolean) {
        isChecked = checked
        thumbSpring.snapTo(if (checked) 1f else 0f)
        invalidate()
    }

    private fun startAnim() {
        if (!animating) {
            animating = true
            lastNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animating = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(UiKit.dp(context, 46), UiKit.dp(context, 26))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = UiKit.dpF(context, 1f)
        trackRect.set(inset, inset, w - inset, h - inset)
        val radius = h / 2f
        val p = thumbSpring.value.coerceIn(0f, 1f)

        trackPaint.color = MotionKit.lerpColor(Color.parseColor("#1A1A1A"), accentColor, p)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)
        if (p < 0.9f) {
            borderPaint.alpha = ((1f - p) * 255f).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(trackRect, radius, radius, borderPaint)
        }

        val thumbRadius = h * 0.34f
        val startCx = h / 2f
        val endCx = w - h / 2f
        val thumbCx = startCx + (endCx - startCx) * thumbSpring.value
        thumbPaint.color = MotionKit.lerpColor(Color.parseColor("#7A7A7A"), Color.BLACK, p)
        canvas.drawCircle(thumbCx, h / 2f, thumbRadius, thumbPaint)
    }
}
