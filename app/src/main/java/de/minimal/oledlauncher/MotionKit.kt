package de.minimal.oledlauncher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Leichtgewichtige 120Hz-Federphysik ohne externe Bibliotheken.
 */
class SpringValue(
    initial: Float = 0f,
    var stiffness: Float = 420f,
    var dampingRatio: Float = 0.82f
) {
    var value: Float = initial
    var target: Float = initial
    var velocity: Float = 0f

    fun snapTo(v: Float) {
        value = v
        target = v
        velocity = 0f
    }

    fun step(dtSeconds: Float): Boolean {
        val dt = dtSeconds.coerceIn(0.001f, 0.032f)
        val damping = 2f * dampingRatio * sqrt(stiffness)
        val force = -stiffness * (value - target) - damping * velocity
        velocity += force * dt
        value += velocity * dt

        val settled = abs(value - target) < 0.001f && abs(velocity) < 0.002f
        if (settled) {
            value = target
            velocity = 0f
            return false
        }
        return true
    }

    fun isActive(): Boolean = abs(value - target) >= 0.001f || abs(velocity) >= 0.002f
}

object MotionKit {

    fun animateBlur(target: View?, blurIn: Boolean, enabled: Boolean) {
        if (target == null) return
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            target.animate()
                .alpha(if (blurIn) 0.45f else 1f)
                .scaleX(if (blurIn) 0.98f else 1f)
                .scaleY(if (blurIn) 0.98f else 1f)
                .setDuration(190L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
            return
        }

        val maxRadius = 22f
        val start = if (blurIn) 0f else maxRadius
        val end = if (blurIn) maxRadius else 0f

        target.animate()
            .scaleX(if (blurIn) 0.972f else 1f)
            .scaleY(if (blurIn) 0.972f else 1f)
            .alpha(if (blurIn) 0.72f else 1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()

        ValueAnimator.ofFloat(start, end).apply {
            duration = 220L
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { anim ->
                val r = anim.animatedValue as Float
                if (r > 0.6f) {
                    target.setRenderEffect(
                        RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                    )
                } else {
                    target.setRenderEffect(null)
                }
            }
            start()
        }
    }

    /**
     * Rein typografisches Tap-Feedback ohne Hintergrund-Rechteck:
     * Kurzes Aufleuchten der Schrift + sanftes Einzucken, Hintergrund bleibt 100% #000000.
     */
    fun animateTypographicTap(view: View, flashColor: Int, onEnd: () -> Unit) {
        view.animate().cancel()
        val tv = view as? TextView
        val originalColor = tv?.currentTextColor
        if (tv != null) {
            tv.setTextColor(flashColor)
        }
        view.animate()
            .scaleX(0.955f)
            .scaleY(0.955f)
            .setDuration(65L)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(95L)
                    .withEndAction {
                        if (tv != null && originalColor != null) {
                            tv.setTextColor(originalColor)
                        }
                        onEnd()
                    }
                    .start()
            }
            .start()
    }

    fun lerpColor(from: Int, to: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * f).toInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * f).toInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * f).toInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f).toInt()
        return Color.argb(a, r, g, b)
    }
}

/**
 * Optionales, subtiles OLED-Lichtfeld (standardmäßig aus für maximalen AOD-Stromsparmodus).
 */
class TouchGlowView(context: Context) : View(context) {

    private val radiusPx = UiKit.dpF(context, 140f)
    private val alphaSpring = SpringValue(0f, stiffness = 240f, dampingRatio = 0.92f)
    private val xSpring = SpringValue(0f, stiffness = 620f, dampingRatio = 0.95f)
    private val ySpring = SpringValue(0f, stiffness = 620f, dampingRatio = 0.95f)

    private var accentColor: Int = Color.WHITE
    private var running: Boolean = false
    private var lastFrameNanos: Long = 0L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var agslShader: Any? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastFrameNanos == 0L) 0.008f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
            lastFrameNanos = frameTimeNanos

            val a1 = alphaSpring.step(dt)
            val a2 = xSpring.step(dt)
            val a3 = ySpring.step(dt)
            invalidate()

            if (a1 || a2 || a3) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                running = false
                lastFrameNanos = 0L
            }
        }
    }

    init {
        isClickable = false
        isFocusable = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            agslShader = try {
                RuntimeShader(AGSL_GLOW)
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        invalidate()
    }

    fun clear() {
        alphaSpring.snapTo(0f)
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        invalidate()
    }

    fun onGlobalTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                xSpring.snapTo(event.x)
                ySpring.snapTo(event.y)
                alphaSpring.target = 0.075f
                startLoop()
            }
            MotionEvent.ACTION_MOVE -> {
                xSpring.target = event.x
                ySpring.target = event.y
                alphaSpring.target = 0.075f
                startLoop()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                alphaSpring.target = 0f
                startLoop()
            }
        }
    }

    private fun startLoop() {
        if (!running) {
            running = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onDraw(canvas: Canvas) {
        val alpha = alphaSpring.value
        if (alpha <= 0.002f) return

        val cx = xSpring.value
        val cy = ySpring.value

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader is RuntimeShader) {
            val shader = agslShader as RuntimeShader
            shader.setFloatUniform("uCenter", cx, cy)
            shader.setFloatUniform("uRadius", radiusPx)
            shader.setFloatUniform("uAlpha", alpha)
            shader.setFloatUniform(
                "uColor",
                Color.red(accentColor) / 255f,
                Color.green(accentColor) / 255f,
                Color.blue(accentColor) / 255f
            )
            paint.shader = shader
            canvas.drawRect(
                cx - radiusPx * 1.4f,
                cy - radiusPx * 1.4f,
                cx + radiusPx * 1.4f,
                cy + radiusPx * 1.4f,
                paint
            )
        } else {
            val cInt = Color.argb(
                (alpha * 255f).toInt().coerceIn(0, 255),
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
            paint.shader = RadialGradient(
                cx, cy, radiusPx,
                intArrayOf(cInt, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radiusPx, paint)
        }
    }

    companion object {
        private const val AGSL_GLOW = """
            uniform float2 uCenter;
            uniform float uRadius;
            uniform float uAlpha;
            uniform float3 uColor;
            half4 main(float2 fragCoord) {
                float d = distance(fragCoord, uCenter) / max(uRadius, 1.0);
                float falloff = exp(-d * d * 2.8);
                float a = clamp(falloff * uAlpha, 0.0, 1.0);
                return half4(half3(uColor) * half(a), half(a));
            }
        """
    }
}
