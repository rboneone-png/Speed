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
import android.widget.Spinner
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

        SpeedService.listener = { kmh, lim, src, over ->
            gauge.update(kmh, lim, over)
            sign.text = lim?.toString() ?: "--"
            status.text = src
        }
        refresh()

        findViewById<android.view.View>(R.id.settings).setOnClickListener { showSettings() }

        btn.setOnClickListener {
            if (SpeedService.running) {
                stopService(Intent(this, SpeedService::class.java))
                btn.postDelayed({ refresh() }, 200)
            } else {
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
            }
        }
    }

    private fun showSettings() {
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
                    .apply()
            }
            .setNegativeButton("取消", null)
            .setOnDismissListener { player.release() }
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
