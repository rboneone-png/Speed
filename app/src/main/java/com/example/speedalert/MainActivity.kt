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

class MainActivity : AppCompatActivity() {
    private lateinit var btn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        btn = findViewById(R.id.toggle)
        val gauge = findViewById<GaugeView>(R.id.gauge)
        val sign = findViewById<TextView>(R.id.limitSign)
        val status = findViewById<TextView>(R.id.status)

        val warn = findViewById<android.widget.ImageView>(R.id.warning)
        val blink = android.animation.ObjectAnimator.ofFloat(warn, "alpha", 1f, 0.1f).apply {
            duration = 350
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
        }
        SpeedService.listener = { kmh, lim, src, over ->
            gauge.update(kmh, lim, over)
            if (over) {
                if (warn.visibility != android.view.View.VISIBLE) { warn.visibility = android.view.View.VISIBLE; blink.start() }
            } else if (warn.visibility == android.view.View.VISIBLE) {
                blink.cancel(); warn.alpha = 1f; warn.visibility = android.view.View.GONE
            }
            sign.text = lim?.toString() ?: "--"
            status.text = src
        }
        applyGaugePrefs(gauge)
        gauge.post { gauge.playSweep() } // 開啟 App 時先跑一次全速動畫
        refresh()

        findViewById<android.view.View>(R.id.settings).setOnClickListener { showSettings(gauge) }

        btn.setOnClickListener {
            if (SpeedService.running) {
                stopService(Intent(this, SpeedService::class.java))
                blink.cancel(); warn.alpha = 1f; warn.visibility = android.view.View.GONE
                btn.postDelayed({ refresh() }, 200)
            } else {
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
            }
        }
    }

    private fun applyGaugePrefs(g: GaugeView) {
        val pr = getSharedPreferences("s", MODE_PRIVATE)
        g.configure(pr.getInt("style", 0), pr.getInt("max", GaugeView.DEFAULT_MAX),
            pr.getInt("hue", GaugeView.DEFAULT_HUE), pr.getInt("font", 0))
    }

    private fun showSettings(gauge: GaugeView) {
        val prefs = getSharedPreferences("s", MODE_PRIVATE)
        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()
        val player = AlertPlayer(this)

        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "容許超速（km/h）"
            setText(prefs.getInt("tol", 0).toString())
        }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, AlertPlayer.NAMES)
            setSelection(prefs.getInt("sound", AlertPlayer.DEFAULT).coerceIn(0, AlertPlayer.NAMES.size - 1))
        }
        val maxSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                GaugeView.MAXES.map { "$it km/h" })
            setSelection(GaugeView.MAXES.indexOf(prefs.getInt("max", GaugeView.DEFAULT_MAX)).coerceAtLeast(0))
        }
        val styleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, GaugeView.STYLES)
            setSelection(prefs.getInt("style", 0).coerceIn(0, GaugeView.STYLES.size - 1))
        }
        val fontSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, GaugeView.FONTS)
            setSelection(prefs.getInt("font", 0).coerceIn(0, GaugeView.FONTS.size - 1))
        }
        val hueBar = SeekBar(this).apply {
            max = 360
            progress = prefs.getInt("hue", GaugeView.DEFAULT_HUE)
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
                prefs.edit()
                    .putInt("tol", input.text.toString().toIntOrNull()?.coerceIn(0, 50) ?: 0)
                    .putInt("sound", spinner.selectedItemPosition)
                    .putInt("max", GaugeView.MAXES[maxSpinner.selectedItemPosition])
                    .putInt("style", styleSpinner.selectedItemPosition)
                    .putInt("font", fontSpinner.selectedItemPosition)
                    .putInt("hue", hueBar.progress)
                    .apply()
            }
            .setNegativeButton("取消", null)
            .setOnDismissListener { player.release(); gauge.setDemo(false); applyGaugePrefs(gauge) }
            .show()
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (r.isNotEmpty() && r[0] == 0) {
            ContextCompat.startForegroundService(this, Intent(this, SpeedService::class.java))
            btn.postDelayed({ refresh() }, 200)
        }
    }

    private fun refresh() { btn.text = if (SpeedService.running) "停止" else "開始" }
}
