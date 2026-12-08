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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** 可切換 5 種風格的車速表；外圈/指針隨速度平順移動，開啟 App 時有全速掃描動畫。 */
class GaugeView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    companion object {
        val STYLES = listOf("科技風", "復古圓盤", "雙環", "放射長短條", "橫向條", "圓點矩陣", "水波", "扇形", "數位液晶", "雷達")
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
        startAngle = 135f; sweep = 270f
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
            duration = 4500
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
        val cy = height / 2f
        val r = min(width, height) / 2f - 16f * dp
        if (r <= 0) return
        when (style) {
            0 -> drawTech(canvas, cx, cy, r, dp)
            1 -> drawRetro(canvas, cx, cy, r, dp)
            2 -> drawDual(canvas, cx, cy, r, dp)
            3 -> drawBars(canvas, cx, cy, r, dp)
            4 -> drawLinear(canvas, dp)
            5 -> drawDots(canvas, cx, cy, r, dp)
            6 -> { drawLiquid(canvas, cx, cy, r, dp); postInvalidateOnAnimation() }
            7 -> drawPie(canvas, cx, cy, r, dp)
            8 -> drawLcd(canvas, dp)
            else -> drawRadar(canvas, cx, cy, r, dp)
        }
    }

    private fun disk(cv: Canvas, cx: Float, cy: Float, r: Float, color: Int = Color.WHITE) {
        p.reset(); p.isAntiAlias = true
        p.color = color
        p.setShadowLayer(r * 0.08f, 0f, r * 0.04f, Color.parseColor("#40203040"))
        cv.drawCircle(cx, cy, r, p); p.clearShadowLayer()
    }

    private fun arc(cv: Canvas, cx: Float, cy: Float, rr: Float, w: Float, value: Float, color: Int,
                    track: Boolean = true, glow: Boolean = false, dp: Float = 1f) {
        val oval = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND
        if (track) { p.color = Color.parseColor("#CFD8DC"); cv.drawArc(oval, startAngle, sweep, false, p) }
        if (value > 0.5f) {
            p.color = color
            if (glow) p.setShadowLayer(10f * dp, 0f, 2f * dp, (color and 0x00FFFFFF) or 0x99000000.toInt())
            cv.drawArc(oval, startAngle, sweep * value.coerceAtMost(maxSpeed.toFloat()) / maxSpeed, false, p)
            p.clearShadowLayer()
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

    // 2. 復古圓盤：金色邊框、米色錶面、三角指針
    private fun drawRetro(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r, Color.parseColor("#D7B56D"))
        p.reset(); p.isAntiAlias = true
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.parseColor("#FFE9A8"), Color.parseColor("#9C7A3C"), Color.parseColor("#FFD97A")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p)
        val face = r * 0.9f
        p.shader = RadialGradient(cx, cy, face, Color.parseColor("#FFF8E1"), Color.parseColor("#F5DEB3"), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, face, p); p.shader = null
        drawTicks(cv, cx, cy, face * 0.86f, face * 0.74f, face * 0.79f, face * 0.62f, "#4E342E", "#8D6E63", "#4E342E", dp)
        limitMark(cv, cx, cy, face * 0.92f, face * 0.80f, dp)
        drawNumber(cv, cx, cy + face * 0.52f, face * 0.26f, dp, false)
        val deg = angle(shown)
        val path = Path()
        path.moveTo(px(cx, face * 0.74f, deg), py(cy, face * 0.74f, deg))
        path.lineTo(px(cx, 6f * dp, deg + 90), py(cy, 6f * dp, deg + 90))
        path.lineTo(px(cx, -face * 0.18f, deg), py(cy, -face * 0.18f, deg))
        path.lineTo(px(cx, 6f * dp, deg - 90), py(cy, 6f * dp, deg - 90))
        path.close()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL; p.color = accent()
        p.setShadowLayer(4f * dp, 2f * dp, 3f * dp, Color.parseColor("#55000000"))
        cv.drawPath(path, p); p.clearShadowLayer()
        p.shader = RadialGradient(cx - 2f * dp, cy - 2f * dp, r * 0.09f, Color.parseColor("#FFE082"), Color.parseColor("#6D4C41"), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r * 0.06f, p); p.shader = null
    }

    // 3. 雙環：外環速度、內環橘色限速
    private fun drawDual(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        arc(cv, cx, cy, r * 0.86f, r * 0.09f, shown, accent(), glow = true, dp = dp)
        val lim = curLimit()
        arc(cv, cx, cy, r * 0.68f, r * 0.04f, (lim ?: 0).toFloat(), Color.parseColor("#FB8C00"), dp = dp)
        drawNumber(cv, cx, cy + r * 0.2f, r * 0.5f, dp, false)
    }

    // 4. 放射長短條：條越往右越長，隨速度點亮
    private fun drawBars(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val n = 60
        val lim = curLimit()
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = r * 0.03f
        for (i in 0 until n) {
            val f = (i + 0.5f) / n
            val deg = startAngle + sweep * f
            val isLimit = lim != null && lim >= i.toFloat() / n * maxSpeed && lim < (i + 1f) / n * maxSpeed
            p.color = when { isLimit -> Color.parseColor("#FB8C00"); f * maxSpeed <= shown -> accent(); else -> Color.parseColor("#CFD8DC") }
            val ro = r * (0.66f + 0.28f * f)
            cv.drawLine(px(cx, r * 0.6f, deg), py(cy, r * 0.6f, deg), px(cx, ro, deg), py(cy, ro, deg), p)
        }
        drawNumber(cv, cx, cy + r * 0.17f, r * 0.5f, dp, false)
    }

    // 5. 橫向條：大數字 + 水平速度條（非圓形）
    private fun drawLinear(cv: Canvas, dp: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val left = 24f * dp; val right = w - 24f * dp
        val barH = 26f * dp
        val size = min(w * 0.3f, h * 0.4f)
        val numY = h / 2f
        // 數字與 km/h
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL; p.typeface = numberTypeface(); p.textAlign = Paint.Align.CENTER; p.textSize = size
        p.color = if (isOver()) red else Color.BLACK
        cv.drawText(numberValue().toString(), w / 2f, numY, p)
        p.typeface = Typeface.MONOSPACE; p.textSize = 14f * dp; p.color = Color.parseColor("#546E7A")
        cv.drawText("km/h", w / 2f, numY + 22f * dp, p)
        // 速度條
        val top = numY + 44f * dp
        val rr = barH / 2f
        p.color = Color.parseColor("#CFD8DC")
        p.setShadowLayer(4f * dp, 0f, 2f * dp, Color.parseColor("#30203040"))
        cv.drawRoundRect(RectF(left, top, right, top + barH), rr, rr, p); p.clearShadowLayer()
        val fillW = (right - left) * (shown / maxSpeed).coerceIn(0f, 1f)
        if (fillW > 1f) {
            p.shader = LinearGradient(left, 0f, right, 0f, Color.parseColor("#B2EBF2").let { (accent() and 0x00FFFFFF) or 0x66000000 }, accent(), Shader.TileMode.CLAMP)
            cv.drawRoundRect(RectF(left, top, left + max(fillW, barH), top + barH), rr, rr, p); p.shader = null
        }
        curLimit()?.let {
            val x = left + (right - left) * it / maxSpeed.toFloat()
            p.color = Color.parseColor("#FB8C00"); p.strokeWidth = 4f * dp; p.style = Paint.Style.STROKE
            cv.drawLine(x, top - 6f * dp, x, top + barH + 6f * dp, p)
        }
        // 刻度數字
        p.reset(); p.isAntiAlias = true; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.MONOSPACE
        p.textSize = 11f * dp; p.color = Color.parseColor("#455A64")
        val ms = majorStep()
        for (v in 0..maxSpeed step ms) cv.drawText(v.toString(), left + (right - left) * v / maxSpeed.toFloat(), top + barH + 20f * dp, p)
    }

    // 6. 圓點矩陣：圓點沿弧線點亮
    private fun drawDots(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val n = 45
        val lim = curLimit()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        for (i in 0 until n) {
            val f = (i + 0.5f) / n
            val deg = startAngle + sweep * f
            val lit = f * maxSpeed <= shown
            val isLimit = lim != null && lim >= i.toFloat() / n * maxSpeed && lim < (i + 1f) / n * maxSpeed
            p.color = when { isLimit -> Color.parseColor("#FB8C00"); lit -> accent(); else -> Color.parseColor("#CFD8DC") }
            val rad = if (lit || isLimit) r * 0.045f else r * 0.028f
            cv.drawCircle(px(cx, r * 0.82f, deg), py(cy, r * 0.82f, deg), rad, p)
        }
        p.color = Color.parseColor("#ECEFF1")
        for (i in 0 until n) {
            val deg = startAngle + sweep * (i + 0.5f) / n
            cv.drawCircle(px(cx, r * 0.68f, deg), py(cy, r * 0.68f, deg), r * 0.015f, p)
        }
        drawNumber(cv, cx, cy + r * 0.2f, r * 0.52f, dp, false)
    }

    // 7. 水波：圓內水位隨速度上升
    private fun drawLiquid(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        val R = r * 0.94f
        disk(cv, cx, cy, R)
        val level = (shown / maxSpeed).coerceIn(0f, 1f)
        val yTop = cy + R - 2f * R * level
        val phase = (System.currentTimeMillis() % 2400L) / 2400f * 2f * Math.PI.toFloat()
        val clip = Path(); clip.addCircle(cx, cy, R, Path.Direction.CW)
        cv.save(); cv.clipPath(clip)
        val wave = Path()
        wave.moveTo(cx - R, cy + R)
        var x = cx - R
        while (x <= cx + R) {
            wave.lineTo(x, yTop + sin((x - cx) / R * 2f * Math.PI.toFloat() + phase) * R * 0.035f)
            x += 4f
        }
        wave.lineTo(cx + R, cy + R); wave.close()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.color = (accent() and 0x00FFFFFF) or 0x66000000
        cv.drawPath(wave, p)
        curLimit()?.let {
            val ly = cy + R - 2f * R * it / maxSpeed.toFloat()
            p.color = Color.parseColor("#FB8C00"); p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dp
            p.pathEffect = DashPathEffect(floatArrayOf(10f * dp, 6f * dp), 0f)
            cv.drawLine(cx - R, ly, cx + R, ly, p)
        }
        cv.restore()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.04f; p.color = accent()
        cv.drawCircle(cx, cy, R, p)
        drawNumber(cv, cx, cy + r * 0.17f, r * 0.5f, dp, false)
    }

    // 8. 扇形：實心扇形隨速度展開
    private fun drawPie(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val R = r * 0.9f
        val oval = RectF(cx - R, cy - R, cx + R, cy + R)
        if (shown > 0.5f) {
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
            p.shader = RadialGradient(cx, cy, R, (accent() and 0x00FFFFFF) or 0x22000000, (accent() and 0x00FFFFFF) or 0xCC000000.toInt(), Shader.TileMode.CLAMP)
            cv.drawArc(oval, startAngle, sweep * shown / maxSpeed, true, p)
        }
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = 2f * dp; p.color = Color.parseColor("#B0BEC5")
        cv.drawArc(oval, startAngle, sweep, true, p)
        drawTicks(cv, cx, cy, R, R * 0.9f, R * 0.94f, R * 0.8f, "#37474F", "#90A4AE", "#263238", dp)
        limitMark(cv, cx, cy, R * 1.0f, R * 0.84f, dp)
        p.reset(); p.isAntiAlias = true; p.color = Color.WHITE
        p.setShadowLayer(r * 0.05f, 0f, r * 0.02f, Color.parseColor("#40203040"))
        cv.drawCircle(cx, cy, r * 0.46f, p); p.clearShadowLayer()
        drawNumber(cv, cx, cy + r * 0.12f, r * 0.34f, dp, false, r * 0.2f)
    }

    // 9. 數位液晶：LCD 面板 + 分段條（非圓形）
    private fun drawLcd(cv: Canvas, dp: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val pw = w - 32f * dp
        val ph = min(h - 32f * dp, pw * 0.7f)
        val l = (w - pw) / 2f; val t = (h - ph) / 2f
        val rect = RectF(l, t, l + pw, t + ph)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, t, 0f, t + ph, Color.parseColor("#E8F5E9"), Color.parseColor("#C5E1A5"), Shader.TileMode.CLAMP)
        p.setShadowLayer(8f * dp, 0f, 4f * dp, Color.parseColor("#40203040"))
        cv.drawRoundRect(rect, 18f * dp, 18f * dp, p); p.clearShadowLayer(); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dp; p.color = Color.parseColor("#9CCC65")
        cv.drawRoundRect(rect, 18f * dp, 18f * dp, p)
        // 限速文字
        p.style = Paint.Style.FILL; p.typeface = Typeface.MONOSPACE; p.textSize = 13f * dp
        p.color = Color.parseColor("#33691E"); p.textAlign = Paint.Align.LEFT
        cv.drawText("LIMIT " + (curLimit()?.toString() ?: "--"), l + 16f * dp, t + 28f * dp, p)
        p.textAlign = Paint.Align.RIGHT
        cv.drawText("km/h", l + pw - 16f * dp, t + 28f * dp, p)
        // 大數字
        val size = min(pw * 0.34f, ph * 0.42f)
        p.typeface = numberTypeface(); p.textAlign = Paint.Align.CENTER; p.textSize = size
        p.color = if (isOver()) red else Color.BLACK
        cv.drawText(numberValue().toString(), w / 2f, t + ph * 0.58f, p)
        // 分段條
        val n = 25
        val gap = 4f * dp
        val bw = (pw - 32f * dp - gap * (n - 1)) / n
        val by = t + ph - 40f * dp
        val lim = curLimit()
        p.style = Paint.Style.FILL
        for (i in 0 until n) {
            val x = l + 16f * dp + i * (bw + gap)
            val isLimit = lim != null && lim >= i.toFloat() / n * maxSpeed && lim < (i + 1f) / n * maxSpeed
            p.color = when { isLimit -> Color.parseColor("#FB8C00"); (i + 0.5f) / n * maxSpeed <= shown -> accent(); else -> Color.parseColor("#AED581") }
            cv.drawRoundRect(RectF(x, by, x + bw, by + 24f * dp), 3f * dp, 3f * dp, p)
        }
    }

    // 10. 雷達：掃描扇面隨速度擴大
    private fun drawRadar(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val R = r * 0.9f
        val oval = RectF(cx - R, cy - R, cx + R, cy + R)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * dp; p.color = Color.parseColor("#CFD8DC")
        for (k in 1..4) cv.drawCircle(cx, cy, R * k / 4f, p)
        cv.drawLine(cx - R, cy, cx + R, cy, p); cv.drawLine(cx, cy - R, cx, cy + R, p)
        if (shown > 0.5f) {
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
            p.color = (accent() and 0x00FFFFFF) or 0x40000000
            cv.drawArc(oval, startAngle, sweep * shown / maxSpeed, true, p)
            val deg = angle(shown)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dp; p.strokeCap = Paint.Cap.ROUND; p.color = accent()
            p.setShadowLayer(8f * dp, 0f, 0f, (accent() and 0x00FFFFFF) or 0x99000000.toInt())
            cv.drawLine(cx, cy, px(cx, R, deg), py(cy, R, deg), p); p.clearShadowLayer()
        }
        drawTicks(cv, cx, cy, R * 1.0f, R * 0.92f, R * 0.96f, R * 0.83f, "#37474F", "#90A4AE", "#455A64", dp)
        limitMark(cv, cx, cy, R * 1.04f, R * 0.88f, dp)
        p.reset(); p.isAntiAlias = true; p.color = (Color.WHITE and 0x00FFFFFF) or 0xE6000000.toInt()
        cv.drawCircle(cx, cy, r * 0.42f, p)
        drawNumber(cv, cx, cy + r * 0.1f, r * 0.32f, dp, false, r * 0.19f)
    }
}
