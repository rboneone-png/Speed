package com.example.speedalert

import android.content.Context
import android.animation.ValueAnimator
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

/** 3D 質感圓形車速表：斜角外環、立體錶面、弧形進度與限速標記。 */
class GaugeView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    private var speed = 0
    private var shown = 0f // 動畫中的顯示值，讓外圈平順移動
    private var anim: ValueAnimator? = null
    private var limit: Int? = null
    private var over = false
    private val maxSpeed = 160
    private val startAngle = 135f
    private val sweep = 270f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    fun update(speed: Int, limit: Int?, over: Boolean) {
        this.speed = speed.coerceIn(0, maxSpeed); this.limit = limit; this.over = over
        anim?.cancel()
        anim = ValueAnimator.ofFloat(shown, this.speed.toFloat()).apply {
            duration = 500
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
        invalidate()
    }

    private fun angle(v: Int) = startAngle + sweep * v.coerceIn(0, maxSpeed) / maxSpeed

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val dp = resources.displayMetrics.density
        val r = min(width, height) / 2f - 16f * dp
        if (r <= 0) return

        // 立體陰影
        p.reset(); p.isAntiAlias = true
        p.color = Color.parseColor("#E8EEF4")
        p.setShadowLayer(r * 0.12f, r * 0.04f, r * 0.08f, Color.parseColor("#60203040"))
        canvas.drawCircle(cx, cy, r, p)
        p.clearShadowLayer()

        // 斜角外環
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(Color.WHITE, Color.parseColor("#9FB3C4"), Color.parseColor("#F4F8FB")), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, p)

        // 內凹錶面
        val face = r * 0.9f
        p.shader = RadialGradient(cx - face * 0.35f, cy - face * 0.4f, face * 1.6f,
            intArrayOf(Color.WHITE, Color.parseColor("#E3EBF3"), Color.parseColor("#C5D3E0")), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, face, p)
        p.shader = null

        // 刻度
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        for (v in 0..maxSpeed step 10) {
            val major = v % 20 == 0
            val rad = Math.toRadians(angle(v).toDouble())
            val r1 = face * 0.80f
            val r2 = face * (if (major) 0.70f else 0.74f)
            p.color = Color.parseColor(if (major) "#37474F" else "#90A4AE")
            p.strokeWidth = (if (major) 2.5f else 1.5f) * dp
            canvas.drawLine(cx + cos(rad).toFloat() * r1, cy + sin(rad).toFloat() * r1,
                cx + cos(rad).toFloat() * r2, cy + sin(rad).toFloat() * r2, p)
            if (major) {
                val rt = face * 0.58f
                p.style = Paint.Style.FILL; p.strokeWidth = 0f
                p.color = Color.parseColor("#455A64"); p.textSize = 11f * dp
                p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.MONOSPACE
                canvas.drawText(v.toString(), cx + cos(rad).toFloat() * rt,
                    cy + sin(rad).toFloat() * rt + 4f * dp, p)
                p.style = Paint.Style.STROKE
            }
        }

        // 外圈速度環：沿外圈隨速度增加而填滿；超速時變紅
        val ringR = r * 0.95f
        val ringW = r * 0.085f
        val oval = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        p.style = Paint.Style.STROKE; p.strokeWidth = ringW; p.strokeCap = Paint.Cap.ROUND
        p.color = Color.parseColor("#CFD8DC")           // 底槽
        canvas.drawArc(oval, startAngle, sweep, false, p)
        if (shown > 0.5f) {
            val c = if (over) "#E53935" else "#00ACC1"
            p.color = Color.parseColor(c)
            p.setShadowLayer(10f * dp, 0f, 2f * dp, Color.parseColor(if (over) "#99E53935" else "#9900ACC1"))
            canvas.drawArc(oval, startAngle, sweep * shown / maxSpeed, false, p)
            p.clearShadowLayer()
        }

        // 限速標記（橫跨外圈的橘色短線）
        limit?.let {
            val rad = Math.toRadians(angle(it).toDouble())
            p.color = Color.parseColor("#FB8C00"); p.strokeWidth = 4f * dp; p.strokeCap = Paint.Cap.BUTT
            val ra = ringR + ringW * 0.75f; val rb = ringR - ringW * 0.75f
            canvas.drawLine(cx + cos(rad).toFloat() * ra, cy + sin(rad).toFloat() * ra,
                cx + cos(rad).toFloat() * rb, cy + sin(rad).toFloat() * rb, p)
        }

        // 中央車速：限速內黑色、超速紅色
        p.style = Paint.Style.FILL; p.strokeWidth = 0f
        p.color = if (over) Color.parseColor("#E53935") else Color.BLACK
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textAlign = Paint.Align.CENTER; p.textSize = face * 0.62f
        p.setShadowLayer(3f * dp, 2f * dp, 3f * dp, Color.parseColor("#40000000"))
        canvas.drawText(speed.toString(), cx, cy + face * 0.18f, p)
        p.clearShadowLayer()
        p.color = Color.parseColor("#546E7A"); p.typeface = Typeface.MONOSPACE
        p.textSize = 14f * dp
        canvas.drawText("km/h", cx, cy + face * 0.42f, p)
    }
}
