package com.example.speedalert

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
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
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "容許超速（km/h）"
            setText(prefs.getInt("tol", 0).toString())
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        AlertDialog.Builder(this)
            .setTitle("設定")
            .setMessage("超過限速多少 km/h 才警報（0 表示一超速就警報）")
            .setView(box)
            .setPositiveButton("儲存") { _, _ ->
                prefs.edit().putInt("tol", input.text.toString().toIntOrNull()?.coerceIn(0, 50) ?: 0).apply()
            }
            .setNegativeButton("取消", null)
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
