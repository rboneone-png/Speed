package com.example.speedalert

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var btn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        btn = findViewById(R.id.toggle)
        val tol = findViewById<EditText>(R.id.tolerance)
        val speed = findViewById<TextView>(R.id.speed)
        val limit = findViewById<TextView>(R.id.limit)
        val status = findViewById<TextView>(R.id.status)
        val prefs = getSharedPreferences("s", MODE_PRIVATE)
        tol.setText(prefs.getInt("tol", 0).toString())

        SpeedService.listener = { kmh, lim, est, over, off ->
            speed.text = kmh.toString()
            speed.setTextColor(if (over) Color.RED else Color.GRAY)
            limit.text = "限速：" + (lim?.toString() ?: "--")
            status.text = if (lim == null) "查無限速資料" else if (off) "（公路總局省道速限）" else if (est) "（依道路類型估計）" else "（OpenStreetMap）"
        }
        refresh()
        btn.setOnClickListener {
            if (SpeedService.running) {
                stopService(Intent(this, SpeedService::class.java))
                btn.postDelayed({ refresh() }, 200)
            } else {
                prefs.edit().putInt("tol", tol.text.toString().toIntOrNull() ?: 0).apply()
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
            }
        }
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
