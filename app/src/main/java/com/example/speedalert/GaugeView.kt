package com.example.speedalert

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** 可切換 5 種風格的車速表；外圈/指針隨速度平順移動，開啟 App 時有全速掃描動畫。 */
class GaugeView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    companion object {
        val STYLES = listOf("科技風", "跑車・賽道", "跑車・F1 燈號", "跑車・GT 斜切", "旋轉刻度", "脈衝擴散", "等化器柱", "環形圓點", "半圓指針", "方框進度")
        val FONTS = listOf("標準粗體", "細體", "窄體", "等寬", "襯線", "手寫斜體")
        val MAXES = listOf(100, 120, 140, 160, 180, 200, 220, 240, 260, 300)
        const val DEFAULT_MAX = 200
        const val DEFAULT_HUE = 187
        /** 預設色（不含紅色，避免與超速紅色混淆；橘色留給限速標記）。 */
        val PRESETS = listOf(
            "青藍" to Color.parseColor("#00ACC1"), "天藍" to Color.parseColor("#1E88E5"),
            "靛藍" to Color.parseColor("#3949AB"), "紫色" to Color.parseColor("#8E24AA"),
            "洋紅" to Color.parseColor("#D81B60"), "綠色" to Color.parseColor("#43A047"),
            "萊姆" to Color.parseColor("#7CB342"), "金黃" to Color.parseColor("#F9A825"),
            "石墨" to Color.parseColor("#455A64"), "黑色" to Color.parseColor("#212121")
        )
        val INTROS = listOf("關閉" to 0, "快（2 秒）" to 2000, "標準（3.5 秒）" to 3500, "慢（4.5 秒）" to 4500, "很慢（7 秒）" to 7000)
        const val DEFAULT_INTRO_MS = 4500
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

    fun configure(style: Int, maxSpeed: Int, color: Int, font: Int) {
        this.style = style.coerceIn(0, STYLES.size - 1)
        this.maxSpeed = maxSpeed.coerceIn(60, 400)
        this.font = font.coerceIn(0, FONTS.size - 1)
        base = color
        if (this.style == 8) { startAngle = 180f; sweep = 180f } else { startAngle = 135f; sweep = 270f }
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
    fun playSweep(durationMs: Long = DEFAULT_INTRO_MS.toLong()) {
        anim?.cancel()
        sweeping = true
        anim = ValueAnimator.ofFloat(0f, maxSpeed.toFloat(), 0f).apply {
            duration = durationMs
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
            1 -> drawRacing(canvas, cx, cy, r, dp)
            2 -> drawF1(canvas, dp)
            3 -> drawGt(canvas, cx, cy, r, dp)
            4 -> drawRotary(canvas, cx, cy, r, dp)
            5 -> { drawPulse(canvas, cx, cy, r, dp); postInvalidateOnAnimation() }
            6 -> drawEq(canvas, dp)
            7 -> drawRingDot(canvas, cx, cy, r, dp)
            8 -> drawHalf(canvas, dp)
            else -> drawFrame(canvas, dp)
        }
    }

    private fun lerp(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * u).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * u).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u).toInt()
        )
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

    // 2. 跑車・賽道：轉速錶造型，尾段紅線區、尖銳指針、下方數字視窗
    private fun drawRacing(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r, Color.parseColor("#263238"))
        val face = r * 0.93f
        p.reset(); p.isAntiAlias = true
        p.shader = RadialGradient(cx, cy - face * 0.25f, face, Color.WHITE, Color.parseColor("#DCE3E8"), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, face, p); p.shader = null
        val zr = face * 0.88f
        p.style = Paint.Style.STROKE; p.strokeWidth = face * 0.07f; p.strokeCap = Paint.Cap.BUTT; p.color = red
        cv.drawArc(RectF(cx - zr, cy - zr, cx + zr, cy + zr), startAngle + sweep * 0.85f, sweep * 0.15f, false, p)
        drawTicks(cv, cx, cy, face * 0.80f, face * 0.64f, face * 0.72f, face * 0.52f, "#111111", "#78909C", "#111111", dp)
        limitMark(cv, cx, cy, face * 0.96f, face * 0.76f, dp)
        // 尖銳指針
        val deg = angle(shown)
        val path = Path()
        path.moveTo(px(cx, face * 0.82f, deg), py(cy, face * 0.82f, deg))
        path.lineTo(px(cx, 5f * dp, deg + 90), py(cy, 5f * dp, deg + 90))
        path.lineTo(px(cx, -face * 0.16f, deg), py(cy, -face * 0.16f, deg))
        path.lineTo(px(cx, 5f * dp, deg - 90), py(cy, 5f * dp, deg - 90))
        path.close()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL; p.color = accent()
        p.setShadowLayer(4f * dp, 2f * dp, 3f * dp, Color.parseColor("#55000000"))
        cv.drawPath(path, p); p.clearShadowLayer()
        p.color = Color.parseColor("#263238"); cv.drawCircle(cx, cy, face * 0.085f, p)
        p.color = accent(); cv.drawCircle(cx, cy, face * 0.04f, p)
        // 數字視窗
        val wr = RectF(cx - face * 0.38f, cy + face * 0.28f, cx + face * 0.38f, cy + face * 0.76f)
        p.color = Color.parseColor("#ECEFF1"); cv.drawRoundRect(wr, 10f * dp, 10f * dp, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * dp; p.color = Color.parseColor("#263238")
        cv.drawRoundRect(wr, 10f * dp, 10f * dp, p)
        drawNumber(cv, cx, cy + face * 0.55f, face * 0.25f, dp, false, face * 0.15f)
    }

    // 3. 跑車・F1 燈號：方向盤換檔燈（綠→黃→紅）+ 大數字 + 方格旗條（非圓形）
    private fun drawF1(cv: Canvas, dp: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val pad = 16f * dp
        val rect = RectF(pad, pad, w - pad, h - pad)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, Color.WHITE, Color.parseColor("#DDE3E8"), Shader.TileMode.CLAMP)
        p.setShadowLayer(8f * dp, 0f, 4f * dp, Color.parseColor("#40203040"))
        cv.drawRoundRect(rect, 22f * dp, 22f * dp, p); p.clearShadowLayer(); p.shader = null
        p.color = Color.parseColor("#263238")
        cv.drawRoundRect(RectF(rect.left + 10f * dp, rect.top + 8f * dp, rect.right - 10f * dp, rect.top + 18f * dp), 5f * dp, 5f * dp, p)
        // 換檔燈
        val n = 15
        val pitch = (rect.width() - 40f * dp) / n
        val ledR = min(pitch * 0.38f, 16f * dp)
        val ly = rect.top + 40f * dp
        for (i in 0 until n) {
            val base = when { i < 5 -> "#43A047"; i < 10 -> "#FFB300"; else -> "#E53935" }
            val lit = (i + 0.5f) / n * maxSpeed <= shown
            val x = rect.left + 20f * dp + pitch * (i + 0.5f)
            p.style = Paint.Style.FILL
            if (lit) {
                p.color = Color.parseColor(base)
                p.setShadowLayer(8f * dp, 0f, 0f, (Color.parseColor(base) and 0x00FFFFFF) or 0x99000000.toInt())
            } else {
                p.color = lerp(Color.parseColor(base), Color.WHITE, 0.8f)
            }
            cv.drawCircle(x, ly, ledR, p); p.clearShadowLayer()
        }
        // 大數字
        val size = min(rect.width() * 0.3f, rect.height() * 0.36f)
        p.style = Paint.Style.FILL; p.typeface = numberTypeface(); p.textAlign = Paint.Align.CENTER; p.textSize = size
        p.color = if (isOver()) red else Color.BLACK
        val by = rect.top + rect.height() * 0.70f
        cv.drawText(numberValue().toString(), w / 2f, by, p)
        p.typeface = Typeface.MONOSPACE; p.textSize = 14f * dp; p.color = Color.parseColor("#546E7A")
        cv.drawText("km/h", w / 2f, by + 22f * dp, p)
        p.textAlign = Paint.Align.LEFT; p.textSize = 12f * dp; p.color = Color.parseColor("#FB8C00")
        cv.drawText("LIMIT " + (curLimit()?.toString() ?: "--"), rect.left + 20f * dp, rect.bottom - 30f * dp, p)
        // 方格旗條
        val sq = 6f * dp
        var x = rect.left + 20f * dp; var k = 0
        while (x + sq <= rect.right - 20f * dp) {
            for (row in 0..1) {
                p.color = if ((k + row) % 2 == 0) Color.parseColor("#263238") else Color.WHITE
                cv.drawRect(x, rect.bottom - 18f * dp + row * sq, x + sq, rect.bottom - 18f * dp + (row + 1) * sq, p)
            }
            x += sq; k++
        }
    }

    // 4. 跑車・GT 斜切：碳纖斜紋底，斜切分段塊由主色漸變到紅色
    private fun drawGt(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f, Color.parseColor("#F1F4F6"))
        val clip = Path().apply { addCircle(cx, cy, r * 0.97f, Path.Direction.CW) }
        cv.save(); cv.clipPath(clip)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * dp; p.color = Color.parseColor("#DDE3E8")
        var d = -2f * r
        while (d < 2f * r) { cv.drawLine(cx - r + d, cy - r, cx + r + d, cy + r, p); d += 8f * dp }
        cv.restore()
        val n = 24
        val lim = curLimit()
        val r1 = r * 0.62f; val r2 = r * 0.90f
        val gap = 1.2f; val skew = 7f
        for (i in 0 until n) {
            val a0 = startAngle + sweep * i / n + gap / 2
            val a1 = startAngle + sweep * (i + 1) / n - gap / 2
            val f = (i + 0.5f) / n
            val isLimit = lim != null && lim >= i.toFloat() / n * maxSpeed && lim < (i + 1f) / n * maxSpeed
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
            p.color = when {
                isLimit -> Color.parseColor("#FB8C00")
                f * maxSpeed <= shown -> lerp(accent(), red, f * f)
                else -> Color.parseColor("#CFD8DC")
            }
            val path = Path()
            path.moveTo(px(cx, r1, a0), py(cy, r1, a0))
            path.lineTo(px(cx, r2, a0 + skew), py(cy, r2, a0 + skew))
            path.lineTo(px(cx, r2, a1 + skew), py(cy, r2, a1 + skew))
            path.lineTo(px(cx, r1, a1), py(cy, r1, a1))
            path.close(); cv.drawPath(path, p)
        }
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.color = Color.parseColor("#546E7A"); p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        p.textSize = 13f * dp; p.textAlign = Paint.Align.CENTER
        cv.drawText("GT", cx, cy - r * 0.28f, p)
        drawNumber(cv, cx, cy + r * 0.2f, r * 0.5f, dp, false)
    }

    // 5. 旋轉刻度：刻度環隨速度轉動，目前速度固定對準上方指標
    private fun drawRotary(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val big = r * 0.9f
        val k = 1.6f // 每 km/h 轉動的角度
        val ms = majorStep()
        for (v in 0..maxSpeed step ms / 2) {
            val deg = -90f + (v - shown) * k
            val off = abs(deg + 90f)
            if (off > 115f) continue
            val major = v % ms == 0
            val a = (255 * (1f - off / 130f).coerceIn(0.15f, 1f)).toInt()
            p.reset(); p.isAntiAlias = true
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = (if (major) 3f else 1.6f) * dp
            p.color = Color.argb(a, 0x37, 0x47, 0x4F)
            val r2 = if (major) big * 0.80f else big * 0.88f
            cv.drawLine(px(cx, big, deg), py(cy, big, deg), px(cx, r2, deg), py(cy, r2, deg), p)
            if (major) {
                p.style = Paint.Style.FILL; p.strokeWidth = 0f; p.textSize = 12f * dp
                p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.MONOSPACE
                p.color = Color.argb(a, 0x26, 0x32, 0x38)
                cv.drawText(v.toString(), px(cx, big * 0.66f, deg), py(cy, big * 0.66f, deg) + 4f * dp, p)
            }
        }
        curLimit()?.let {
            val deg = -90f + (it - shown) * k
            if (abs(deg + 90f) <= 115f) {
                p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = 4f * dp
                p.color = Color.parseColor("#FB8C00")
                cv.drawLine(px(cx, big * 1.02f, deg), py(cy, big * 1.02f, deg), px(cx, big * 0.74f, deg), py(cy, big * 0.74f, deg), p)
            }
        }
        // 上方固定指標
        val tri = Path()
        tri.moveTo(cx, cy - big * 0.78f); tri.lineTo(cx - 9f * dp, cy - big * 1.06f); tri.lineTo(cx + 9f * dp, cy - big * 1.06f); tri.close()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL; p.color = accent()
        p.setShadowLayer(4f * dp, 0f, 2f * dp, Color.parseColor("#55000000"))
        cv.drawPath(tri, p); p.clearShadowLayer()
        drawNumber(cv, cx, cy + r * 0.16f, r * 0.4f, dp, false)
    }

    // 6. 脈衝擴散：圓形面積隨速度擴大，外擴波紋持續擴散
    private fun drawPulse(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val big = r * 0.9f
        val level = (shown / maxSpeed).coerceIn(0f, 1f)
        val fr = big * (0.18f + 0.82f * level)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx, cy, max(fr, 1f), (accent() and 0x00FFFFFF) or 0x30000000, (accent() and 0x00FFFFFF) or 0xB0000000.toInt(), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, fr, p); p.shader = null
        val t = (System.currentTimeMillis() % 1800L) / 1800f
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dp
        p.color = (accent() and 0x00FFFFFF) or ((140 * (1f - t)).toInt() shl 24)
        cv.drawCircle(cx, cy, fr + (big - fr) * t, p)
        p.color = Color.parseColor("#B0BEC5"); p.strokeWidth = 2f * dp
        cv.drawCircle(cx, cy, big, p)
        curLimit()?.let {
            val lr = big * (0.18f + 0.82f * (it / maxSpeed.toFloat()).coerceIn(0f, 1f))
            p.color = Color.parseColor("#FB8C00"); p.strokeWidth = 3f * dp
            p.pathEffect = DashPathEffect(floatArrayOf(10f * dp, 6f * dp), 0f)
            cv.drawCircle(cx, cy, lr, p); p.pathEffect = null
        }
        drawNumber(cv, cx, cy + r * 0.17f, r * 0.5f, dp, false)
    }

    // 7. 等化器柱：階梯式直條由左到右點亮（非圓形）
    private fun drawEq(cv: Canvas, dp: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val left = 24f * dp; val right = w - 24f * dp
        val top = 24f * dp; val bottom = h - 28f * dp
        val n = 20
        val gap = 4f * dp
        val bw = (right - left - gap * (n - 1)) / n
        val lim = curLimit()
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        for (i in 0 until n) {
            val f = (i + 1f) / n
            val bh = (bottom - top) * (0.2f + 0.8f * f)
            val x = left + i * (bw + gap)
            val isLimit = lim != null && lim >= i.toFloat() / n * maxSpeed && lim < (i + 1f) / n * maxSpeed
            p.color = when {
                isLimit -> Color.parseColor("#FB8C00")
                (i + 0.5f) / n * maxSpeed <= shown -> accent()
                else -> Color.parseColor("#CFD8DC")
            }
            cv.drawRoundRect(RectF(x, bottom - bh, x + bw, bottom), bw * 0.3f, bw * 0.3f, p)
        }
        // 左上空白處放數字
        val size = min(h * 0.22f, w * 0.16f)
        p.typeface = numberTypeface(); p.textAlign = Paint.Align.LEFT; p.textSize = size
        p.color = if (isOver()) red else Color.BLACK
        cv.drawText(numberValue().toString(), left, top + size, p)
        p.typeface = Typeface.MONOSPACE; p.textSize = 14f * dp; p.color = Color.parseColor("#546E7A")
        cv.drawText("km/h", left, top + size + 20f * dp, p)
    }

    // 8. 環形圓點：整圈細環，圓點沿圓周移動
    private fun drawRingDot(cv: Canvas, cx: Float, cy: Float, r: Float, dp: Float) {
        disk(cv, cx, cy, r * 0.97f)
        val rr = r * 0.82f
        val oval = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * dp; p.color = Color.parseColor("#ECEFF1")
        cv.drawCircle(cx, cy, r * 0.66f, p)
        p.strokeWidth = r * 0.045f; p.strokeCap = Paint.Cap.ROUND; p.color = Color.parseColor("#CFD8DC")
        cv.drawCircle(cx, cy, rr, p)
        val level = (shown / maxSpeed).coerceIn(0f, 1f)
        if (level > 0.002f) {
            p.color = accent()
            p.setShadowLayer(8f * dp, 0f, 2f * dp, (accent() and 0x00FFFFFF) or 0x99000000.toInt())
            cv.drawArc(oval, -90f, 360f * level, false, p); p.clearShadowLayer()
        }
        curLimit()?.let {
            val d = -90f + 360f * (it / maxSpeed.toFloat()).coerceIn(0f, 1f)
            p.style = Paint.Style.FILL; p.color = Color.parseColor("#FB8C00")
            cv.drawCircle(px(cx, rr, d), py(cy, rr, d), r * 0.035f, p)
        }
        val deg = -90f + 360f * level
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        p.setShadowLayer(5f * dp, 0f, 2f * dp, Color.parseColor("#55000000"))
        cv.drawCircle(px(cx, rr, deg), py(cy, rr, deg), r * 0.07f, p); p.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dp; p.color = accent()
        cv.drawCircle(px(cx, rr, deg), py(cy, rr, deg), r * 0.07f, p)
        drawNumber(cv, cx, cy + r * 0.2f, r * 0.55f, dp, false)
    }

    // 9. 半圓指針：上半圓 + 轉動指針，數字在底線下方（非整圓）
    private fun drawHalf(cv: Canvas, dp: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val R = min(w / 2f - 20f * dp, h * 0.7f)
        if (R <= 0f) return
        val cx = w / 2f
        val cy = (h - R * 1.55f) / 2f + R
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx, cy, R, Color.WHITE, Color.parseColor("#E3EBF3"), Shader.TileMode.CLAMP)
        p.setShadowLayer(R * 0.08f, 0f, R * 0.04f, Color.parseColor("#30203040"))
        cv.drawArc(RectF(cx - R, cy - R, cx + R, cy + R), 180f, 180f, true, p); p.clearShadowLayer(); p.shader = null
        arc(cv, cx, cy, R * 0.93f, R * 0.05f, shown, accent(), glow = false, dp = dp)
        drawTicks(cv, cx, cy, R * 0.84f, R * 0.72f, R * 0.78f, R * 0.60f, "#37474F", "#90A4AE", "#455A64", dp)
        limitMark(cv, cx, cy, R * 1.0f, R * 0.88f, dp)
        val deg = angle(shown)
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = 4f * dp; p.strokeCap = Paint.Cap.ROUND
        p.color = accent()
        p.setShadowLayer(4f * dp, 2f * dp, 3f * dp, Color.parseColor("#55000000"))
        cv.drawLine(cx, cy, px(cx, R * 0.78f, deg), py(cy, R * 0.78f, deg), p); p.clearShadowLayer()
        p.style = Paint.Style.FILL; p.color = Color.parseColor("#263238")
        cv.drawCircle(cx, cy, R * 0.06f, p)
        drawNumber(cv, cx, cy + R * 0.40f, R * 0.34f, dp, false, R * 0.2f)
    }

    // 10. 方框進度：圓角方框邊線隨速度順時針填滿
    private fun drawFrame(cv: Canvas, dp: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val s = min(w, h) - 32f * dp
        if (s <= 0f) return
        val cx = w / 2f; val cy = h / 2f
        val rect = RectF(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
        val rad = s * 0.22f
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL; p.color = Color.WHITE
        p.setShadowLayer(8f * dp, 0f, 4f * dp, Color.parseColor("#40203040"))
        cv.drawRoundRect(rect, rad, rad, p); p.clearShadowLayer()
        val inset = 14f * dp
        val track = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
        val path = Path(); path.addRoundRect(track, rad * 0.8f, rad * 0.8f, Path.Direction.CW)
        val pm = PathMeasure(path, false)
        val len = pm.length
        p.style = Paint.Style.STROKE; p.strokeWidth = 9f * dp; p.strokeCap = Paint.Cap.ROUND; p.color = Color.parseColor("#CFD8DC")
        cv.drawPath(path, p)
        val level = (shown / maxSpeed).coerceIn(0f, 1f)
        if (level > 0.002f) {
            val seg = Path(); pm.getSegment(0f, len * level, seg, true)
            p.color = accent()
            p.setShadowLayer(8f * dp, 0f, 2f * dp, (accent() and 0x00FFFFFF) or 0x99000000.toInt())
            cv.drawPath(seg, p); p.clearShadowLayer()
        }
        curLimit()?.let {
            val pos = FloatArray(2)
            pm.getPosTan(len * (it / maxSpeed.toFloat()).coerceIn(0f, 1f), pos, null)
            p.style = Paint.Style.FILL; p.color = Color.parseColor("#FB8C00")
            cv.drawCircle(pos[0], pos[1], 6f * dp, p)
        }
        drawNumber(cv, cx, cy + s * 0.12f, s * 0.36f, dp, false)
    }
}
