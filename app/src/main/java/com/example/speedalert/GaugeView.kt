package com.example.speedalert

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** 可切換 5 種風格的車速表；外圈/指針隨速度平順移動，開啟 App 時有全速掃描動畫。 */
class GaugeView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    companion object {
        val STYLES = listOf("科技風", "經典指針", "極簡", "賽車分段", "半圓弧")
        val FONTS = listOf("標準粗體", "細體", "窄體", "等寬", "襯線", "手寫斜體")
        val MAXES = listOf(100, 120, 140, 160, 180, 200, 220, 240, 260, 300)
        const val DEFAULT_MAX = 200
        const val DEFAULT_HUE = 187
        fun colorFromHue(h: Int): Int = Color.HSVToColor(floatArrayOf(h.toFloat().coerceIn(0f, 360f), 1f, 0.76f))
    }

    private var speed = 0
    private var limit: Int? = null
    private var over = false
    private var shown = 0f
    private var anim: ValueAnimator? = null
    private var sweeping = false
    private var demo = false

    private var maxSpeed = DEFAULT_MAX
    private var style = 0
    private var font = 0
    private var base = colorFromHue(DEFAULT_HUE)
    private var startAngle = 135f
    private var sweep = 270f

    private val red = Color.parseColor("#E53935")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    fun configure(style: Int, maxSpeed: Int, hue: Int, font: Int) {
        this.style = style.coerceIn(0, STYLES.size - 1)
        this.maxSpeed = maxSpeed.coerceIn(60, 400)
        this.font = font.coerceIn(0, FONTS.size - 1)
        base = colorFromHue(hue)
        if (this.style == 4) { startAngle = 180f; sweep = 180f } else { startAngle = 135f; sweep = 270f }
        invalidate()
    }

    fun update(speed: Int, limit: Int?, over: Boolean) {
        this.speed = speed.coerceIn(0, maxSpeed); this.limit = limit; this.over = over
        if (!sweeping && !demo) animateTo(this.speed.toFloat())
    }

    /** 設定預覽：顯示固定示範速度。 */
    fun setDemo(on: Boolean) {
        demo = on
        if (!sweeping) animateTo(if (on) maxSpeed * 0.35f else speed.toFloat())
    }

    /** 開啟 App 時：指針/外圈從 0 掃到全速再回到目前速度。 */
    fun playSweep() {
        anim?.cancel()
        sweeping = true
        anim = ValueAnimator.ofFloat(0f, maxSpeed.toFloat(), 0f).apply {
            duration = 2000
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) {
                    sweeping = false
                    animateTo(if (demo) maxSpeed * 0.35f else speed.toFloat())
                }
            })
            start()
        }
    }

    private fun animateTo(target: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(shown, target).apply {
            duration = 500
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    // ---- 共用輔助 ----
    private fun angle(v: Float) = startAngle + sweep * v.coerceIn(0f, maxSpeed.toFloat()) / maxSpeed
    private fun px(cx: Float, r: Float, deg: Float) = cx + cos(Math.toRadians(deg.toDouble())).toFloat() * r
    private fun py(cy: Float, r: Float, deg: Float) = cy + sin(Math.toRadians(deg.toDouble())).toFloat() * r
    private fun majorStep() = when { maxSpeed <= 120 -> 10; maxSpeed <= 240 -> 20; else -> 40 }
    private fun numberTypeface(): Typeface = when (font) {
        0 -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        1 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        2 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
        3 -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        4 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        else -> Typeface.create("cursive", Typeface.BOLD_ITALIC)
    }

    private fun isOver() = over && !sweeping && !demo
    private fun accent() = if (isOver()) red else base
    private fun curLimit(): Int? = if (demo) (maxSpeed * 0.5f).toInt() else limit
    private fun numberValue() = if (sweeping || demo) shown.toInt() else speed

    private fun drawTicks(cv: Canvas, cx: Float, cy: Float, r1: Float, rMajor: Float, rMinor: Float,
                          rLabel: Float, major: String, minor: String, label: String, dp: Float) {
        val ms = majorStep()
        p.reset(); p.isAntiAlias = true
        for (v in 0..maxSpeed step ms / 2) {
            val isMajor = v % ms == 0
            val deg = angle(v.toFloat())
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            p.color = Color.parseColor(if (isMajor) major else minor)
            p.strokeWidth = (if (isMajor) 2.5f else 1.5f) * dp
            val r2 = if (isMajor) rMajor else rMinor
            cv.drawLine(px(cx, r1, deg), py(cy, r1, deg), px(cx, r2, deg), py(cy, r2, deg), p)
            if (isMajor) {
                p.style = Paint.Style.FILL; p.strokeWidth = 0f
                p.color = Color.parseColor(label); p.textSize = 11f * dp
                p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.MONOSPACE
                cv.drawText(v.toString(), px(cx, rLabel, deg), py(cy, rLabel, deg) + 4f * dp, p)
            }
        }
    }

    private fun drawNumber(cv: Canvas, cx: Float, baseY: Float, size: Float, dp: Float, shadow: Boolean, kmhOffset: Float = -1f) {
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL
        p.color = if (isOver()) red else Color.BLACK
        p.typeface = numberTypeface(); p.textAlign = Paint.Align.CENTER; p.textSize = size
        if (shadow) p.setShadowLayer(3f * dp, 2f * dp, 3f * dp, Color.parseColor("#40000000"))
        cv.drawText(numberValue().toString(), cx, baseY, p)
        p.clearShadowLayer()
        p.color = Color.parseColor("#546E7A"); p.typeface = Typeface.MONOSPACE; p.textSize = 14f * dp
        cv.drawText("km/h", cx, baseY + (if (kmhOffset >= 0f) kmhOffset else 22f * dp), p)
    }

    private fun limitMark(cv: Canvas, cx: Float, cy: Float, ra: Float, rb: Float, dp: Float) {
        val l = curLimit() ?: return
        val deg = angle(l.toFloat())
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE; p.color = Color.parseColor("#FB8C00"); p.strokeWidth = 4f * dp
        cv.drawLine(px(cx, ra, deg), py(cy, ra, deg), px(cx, rb, deg), py(cy, rb, deg), p)
    }

    override fun onDraw(canvas: Canvas) {
        val dp = resources.displayMetrics.density
        val cx = width / 2f
        var cy = height / 2f
        var r = min(width, height) / 2f - 16f * dp
        if (style == 4) {
            r = min(width / 2f - 20f * dp, height * 0.78f)
            cy = (height - r * 1.3f) / 2f + r  // 整體（半圓＋下方 km/h）垂直置中
        }
        if (r <= 0) return
        when (style) {
            0 -> drawTech(canvas, cx, cy, r, dp)
            1 -> drawClassic(canvas, cx, cy, r, dp)
            2 -> drawMinimal(canvas, cx, cy, r, dp)
            3 -> drawSport(canvas, cx, cy, r, dp)
            else -> drawHalf(canvas, cx, cy, r, dp)
        }
    }

    // 1. 科技風：斜角外環、立體錶面、外圈速度環
    private fun drawTech(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        p.reset(); p.isAntiAlias = true
        p.color = Color.parseColor("#E8EEF4")
        p.setShadowLayer(r * 0.12f, r * 0.04f, r * 0.08f, Color.parseColor("#60203040"))
        cv.drawCircle(cx, cy, r, p); p.clearShadowLayer()
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.WHITE, Color.parseColor("#9FB3C4"), Color.parseColor("#F4F8FB")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p)
        val face = r * 0.9f
        p.shader = RadialGradient(cx - face * 0.35f, cy - face * 0.4f, face * 1.6f,
            intArrayOf(Color.WHITE, Color.parseColor("#E3EBF3"), Color.parseColor("#C5D3E0")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, face, p); p.shader = null
        drawTicks(cv, cx, cy, face * 0.80f, face * 0.70f, face * 0.74f, face * 0.58f, "#37474F", "#90A4AE", "#455A64", dp)
        ring(cv, cx, cy, r * 0.95f, r * 0.085f, dp, true)
        limitMark(cv, cx, cy, r * 0.95f + r * 0.064f, r * 0.95f - r * 0.064f, dp)
        drawNumber(cv, cx, cy + face * 0.18f + face * 0.0f, face * 0.62f, dp, true)
    }

    private fun ring(cv: Canvas, cx: Float, cy: Float, rr: Float, w: Float, dp: Float, glow: Boolean) {
        val oval = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND
        p.color = Color.parseColor("#CFD8DC")
        cv.drawArc(oval, startAngle, sweep, false, p)
        if (shown > 0.5f) {
            p.color = accent()
            if (glow) p.setShadowLayer(10f * dp, 0f, 2f * dp, (accent() and 0x00FFFFFF) or 0x99000000.toInt())
            cv.drawArc(oval, startAngle, sweep * shown / maxSpeed, false, p)
            p.clearShadowLayer()
        }
    }

    // 2. 經典指針：鉻邊白底錶面 + 會轉動的指針
    private fun drawClassic(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        p.reset(); p.isAntiAlias = true
        p.color = Color.parseColor("#ECEFF1")
        p.setShadowLayer(r * 0.1f, r * 0.03f, r * 0.07f, Color.parseColor("#60203040"))
        cv.drawCircle(cx, cy, r, p); p.clearShadowLayer()
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.parseColor("#FAFAFA"), Color.parseColor("#78909C"), Color.parseColor("#ECEFF1")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p)
        val face = r * 0.9f
        p.shader = RadialGradient(cx, cy - face * 0.2f, face, intArrayOf(Color.WHITE, Color.parseColor("#ECEFF1")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, face, p); p.shader = null
        ring(cv, cx, cy, face * 0.93f, r * 0.03f, dp, false)
        drawTicks(cv, cx, cy, face * 0.84f, face * 0.72f, face * 0.77f, face * 0.60f, "#212121", "#757575", "#212121", dp)
        limitMark(cv, cx, cy, face * 0.9f, face * 0.8f, dp)
        drawNumber(cv, cx, cy + face * 0.52f, face * 0.26f, dp, false)
        // 指針
        val deg = angle(shown)
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 3.5f * dp
        p.color = accent()
        p.setShadowLayer(4f * dp, 2f * dp, 3f * dp, Color.parseColor("#55000000"))
        cv.drawLine(px(cx, -face * 0.16f, deg), py(cy, -face * 0.16f, deg), px(cx, face * 0.74f, deg), py(cy, face * 0.74f, deg), p)
        p.clearShadowLayer()
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx - 3f * dp, cy - 3f * dp, r * 0.09f, Color.parseColor("#78909C"), Color.parseColor("#263238"), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r * 0.065f, p); p.shader = null
    }

    // 3. 極簡：平面白底、細圓環
    private fun drawMinimal(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        p.reset(); p.isAntiAlias = true
        p.color = Color.WHITE
        p.setShadowLayer(r * 0.08f, 0f, r * 0.04f, Color.parseColor("#30203040"))
        cv.drawCircle(cx, cy, r * 0.96f, p); p.clearShadowLayer()
        ring(cv, cx, cy, r * 0.84f, r * 0.045f, dp, false)
        curLimit()?.let {
            val deg = angle(it.toFloat())
            p.reset(); p.isAntiAlias = true; p.color = Color.parseColor("#FB8C00")
            cv.drawCircle(px(cx, r * 0.84f, deg), py(cy, r * 0.84f, deg), r * 0.035f, p)
        }
        drawNumber(cv, cx, cy + r * 0.2f, r * 0.6f, dp, false)
    }

    // 4. 賽車分段：LED 式分段條
    private fun drawSport(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        p.reset(); p.isAntiAlias = true
        p.shader = LinearGradient(cx, cy - r, cx, cy + r, Color.WHITE, Color.parseColor("#DDE5EC"), Shader.TileMode.CLAMP)
        p.setShadowLayer(r * 0.1f, 0f, r * 0.05f, Color.parseColor("#40203040"))
        cv.drawCircle(cx, cy, r * 0.96f, p); p.clearShadowLayer(); p.shader = null
        val n = 50
        val lim = curLimit()
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = r * 0.05f
        for (i in 0 until n) {
            val mid = (i + 0.5f) / n * maxSpeed
            val deg = startAngle + sweep * (i + 0.5f) / n
            val lit = mid <= shown
            val isLimit = lim != null && lim >= i.toFloat() / n * maxSpeed && lim < (i + 1f) / n * maxSpeed
            p.color = when { isLimit -> Color.parseColor("#FB8C00"); lit -> accent(); else -> Color.parseColor("#CFD8DC") }
            val r2 = if (isLimit) r * 0.95f else r * 0.9f
            cv.drawLine(px(cx, r * 0.74f, deg), py(cy, r * 0.74f, deg), px(cx, r2, deg), py(cy, r2, deg), p)
        }
        drawNumber(cv, cx, cy + r * 0.2f, r * 0.55f, dp, false)
    }

    // 5. 半圓弧：上半圓儀表 + 下方大數字
    private fun drawHalf(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        p.reset(); p.isAntiAlias = true
        p.shader = RadialGradient(cx, cy, r, Color.WHITE, Color.parseColor("#E3EBF3"), Shader.TileMode.CLAMP)
        p.setShadowLayer(r * 0.08f, 0f, r * 0.04f, Color.parseColor("#30203040"))
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        cv.drawArc(oval, 180f, 180f, true, p); p.clearShadowLayer(); p.shader = null
        drawTicks(cv, cx, cy, r * 0.74f, r * 0.64f, r * 0.68f, r * 0.54f, "#37474F", "#90A4AE", "#455A64", dp)
        ring(cv, cx, cy, r * 0.87f, r * 0.1f, dp, true)
        limitMark(cv, cx, cy, r * 0.87f + r * 0.075f, r * 0.87f - r * 0.075f, dp)
        // 數字放在半圓內、底線上方置中；km/h 在底線下方
        drawNumber(cv, cx, cy - r * 0.07f, r * 0.38f, dp, false, r * 0.27f)
    }
}
