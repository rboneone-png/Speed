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
        if (savedInstanceState == null) {
            if (settings.introMs > 0) gauge.post { gauge.playSweep(settings.introMs.toLong()) } // 開啟 App 時先跑一次全速動畫（旋轉螢幕不重播）
            showOnboardingOnce()
        }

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

        // 結束：停止警報服務並關閉 App
        findViewById<android.view.View>(R.id.exit).setOnClickListener {
            stopService(Intent(this, SpeedService::class.java))
            finishAndRemoveTask()
        }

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
        g.configure(settings.style, settings.maxSpeed, settings.accent, settings.font)
    }

    /** 第一次開啟時說明需要的權限，並引導關閉電池最佳化，避免鎖屏後警報中斷。 */
    private fun showOnboardingOnce() {
        if (settings.onboarded) return
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("使用前說明")
            .setMessage(
                "1. 需要「定位」權限來取得車速與位置。\n" +
                "2. 需要「通知」權限，讓警報在背景與鎖屏時持續執行。\n" +
                "3. 建議把本 App 的電池使用設為「不受限制」，否則部分手機鎖屏後會中斷警報。\n" +
                "4. 限速資料僅供參考，行車請以現場標誌為準。"
            )
            .setPositiveButton("我知道了") { _, _ -> settings.onboarded = true }
            .setNeutralButton("開啟電池設定") { _, _ ->
                settings.onboarded = true
                try { startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (e: Exception) {}
            }
            .setCancelable(false)
            .show()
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
        } else {
            android.widget.Toast.makeText(this, "需要定位權限才能偵測車速", android.widget.Toast.LENGTH_LONG).show()
        }
    }

}
