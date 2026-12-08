package com.example.speedalert

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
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

        findViewById<android.view.View>(R.id.settings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }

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

    override fun onResume() {
        super.onResume()
        applyGaugePrefs(findViewById(R.id.gauge))
        // 螢幕常亮（設定頁可開關）
        if (settings.keepScreenOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (r.isNotEmpty() && r[0] == 0) {
            ContextCompat.startForegroundService(this, Intent(this, SpeedService::class.java))
        }
    }

}
