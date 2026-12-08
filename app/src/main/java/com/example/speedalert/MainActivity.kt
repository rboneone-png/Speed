package com.example.speedalert

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var btn: Button
    private lateinit var settings: SettingsStore
    private lateinit var blink: android.animation.ObjectAnimator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = SettingsStore(this)
        btn = findViewById(R.id.toggle)
        val gauge = findViewById<GaugeView>(R.id.gauge)
        val sign = findViewById<TextView>(R.id.limitSign)
        val status = findViewById<TextView>(R.id.status)
        val warn = findViewById<android.widget.ImageView>(R.id.warning)
        blink = android.animation.ObjectAnimator.ofFloat(warn, "alpha", 1f, 0.1f).apply {
            duration = 350
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
        }

        applyGaugePrefs(gauge)
        gauge.post { gauge.playSweep() } // 開啟 App 時先跑一次全速動畫

        // 訂閱服務狀態：畫面只負責顯示，不直接依賴服務
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SpeedStateHolder.state.collect { s ->
                    gauge.update(s.speedKmh, s.limit, s.over)
                    sign.text = s.limit?.toString() ?: "--"
                    status.text = when {
                        !s.running -> "按「開始」啟動警報"
                        s.gps == GpsStatus.SEARCHING -> "GPS 搜尋中…"
                        s.gps == GpsStatus.WEAK -> s.source + "（GPS 訊號弱）"
                        else -> s.source
                    }
                    btn.text = if (s.running) "停止" else "開始"
                    val show = s.over && s.running
                    if (show && warn.visibility != android.view.View.VISIBLE) {
                        warn.visibility = android.view.View.VISIBLE; blink.start()
                    } else if (!show && warn.visibility == android.view.View.VISIBLE) {
                        blink.cancel(); warn.alpha = 1f; warn.visibility = android.view.View.GONE
                    }
                }
            }
        }

        findViewById<android.view.View>(R.id.settings).setOnClickListener { showSettings(gauge) }

        btn.setOnClickListener {
            if (SpeedStateHolder.state.value.running) {
                stopService(Intent(this, SpeedService::class.java))
            } else {
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
            }
        }
    }

    private fun applyGaugePrefs(g: GaugeView) {
        g.configure(settings.style, settings.maxSpeed, settings.hue, settings.font)
    }

    private fun showSettings(gauge: GaugeView) {
        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()
        val player = AlertPlayer(this)

        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "容許超速（km/h）"
            setText(settings.tolerance.toString())
        }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, AlertPlayer.NAMES)
            setSelection(settings.sound)
        }
        val maxSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                GaugeView.MAXES.map { "$it km/h" })
            setSelection(GaugeView.MAXES.indexOf(settings.maxSpeed).coerceAtLeast(0))
        }
        val styleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, GaugeView.STYLES)
            setSelection(settings.style)
        }
        val fontSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, GaugeView.FONTS)
            setSelection(settings.font)
        }
        val hueBar = SeekBar(this).apply {
            max = 360
            progress = settings.hue
            splitTrack = false
            progressDrawable = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 0.9f)) }
            ).apply { cornerRadius = 8 * dp; setSize(0, (10 * dp).toInt()) }
        }
        // 即時預覽：選項一變動，主畫面的儀表立刻套用
        fun preview() = gauge.configure(styleSpinner.selectedItemPosition,
            GaugeView.MAXES[maxSpinner.selectedItemPosition], hueBar.progress, fontSpinner.selectedItemPosition)
        val sel = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) = preview()
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        maxSpinner.onItemSelectedListener = sel
        styleSpinner.onItemSelectedListener = sel
        fontSpinner.onItemSelectedListener = sel
        hueBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) = preview()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        gauge.setDemo(true)
        val test = Button(this).apply {
            text = "▶ 試聽"
            setOnClickListener { player.play(spinner.selectedItemPosition, 50) }
        }
        val appCtx = applicationContext
        val mapInfo = TextView(this).apply { text = MapStore.info(appCtx) }
        val update = Button(this).apply {
            text = "更新圖資"
            setOnClickListener {
                isEnabled = false
                val self = this
                Thread {
                    val msg = try {
                        MapStore.download(appCtx) { pct -> runOnUiThread { self.text = "下載中 $pct%" } }
                        "更新完成"
                    } catch (e: Exception) { "更新失敗：${e.message}" }
                    runOnUiThread {
                        self.text = "更新圖資"; self.isEnabled = true
                        mapInfo.text = MapStore.info(appCtx) + "\n" + msg
                    }
                }.start()
            }
        }
        fun label(t: String) = TextView(this).apply { text = t; setPadding(0, pad / 2, 0, 0) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(label("容許超速（超過限速多少 km/h 才警報，0 表示一超速就警報）"))
            addView(input)
            addView(label("儀表最高速度"))
            addView(maxSpinner)
            addView(label("儀表格式"))
            addView(styleSpinner)
            addView(label("速度字型"))
            addView(fontSpinner)
            addView(label("儀表顏色"))
            addView(hueBar)
            addView(label("警報聲"))
            addView(spinner)
            addView(test)
            addView(label("道路圖資（離線查詢限速）"))
            addView(mapInfo)
            addView(update)
        }
        AlertDialog.Builder(this)
            .setTitle("設定")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("儲存") { _, _ ->
                settings.tolerance = input.text.toString().toIntOrNull() ?: 0
                settings.sound = spinner.selectedItemPosition
                settings.maxSpeed = GaugeView.MAXES[maxSpinner.selectedItemPosition]
                settings.style = styleSpinner.selectedItemPosition
                settings.font = fontSpinner.selectedItemPosition
                settings.hue = hueBar.progress
            }
            .setNegativeButton("取消", null)
            .setOnDismissListener { player.release(); gauge.setDemo(false); applyGaugePrefs(gauge) }
            .show()
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (r.isNotEmpty() && r[0] == 0) {
            ContextCompat.startForegroundService(this, Intent(this, SpeedService::class.java))
        }
    }

}
