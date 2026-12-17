package com.example.speedalert

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import java.util.concurrent.Executors

class SpeedService : Service() {
    private val repo by lazy { SpeedLimitRepository(OfficialLimits(this)) { MapStore.get(applicationContext) } }
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var fused: FusedLocationProviderClient
    private val callback = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) { r.lastLocation?.let { onLocationChanged(it) } }
    }
    private var player: AlertPlayer? = null
    private var limit: Int? = null
    private var source = ""
    private var querying = false
    private var lastAlert = 0L

    private val settings by lazy { SettingsStore(this) }
    private var lastFix = 0L
    // 超過 5 秒沒有定位更新 → 視為搜尋中
    private val watchdog = object : Runnable {
        override fun run() {
            if (lastFix != 0L && System.currentTimeMillis() - lastFix > 5000) {
                SpeedStateHolder.state.value = SpeedUiState(running = true, gps = GpsStatus.SEARCHING, limit = limit, source = source)
            }
            main.postDelayed(this, 2000)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ch = "speed"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "超速警報", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, ch).setContentTitle("超速警報執行中")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation).setOngoing(true).build()
        startForeground(1, n)
        if (player == null) player = AlertPlayer(this)
        fused = LocationServices.getFusedLocationProviderClient(this)
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(500L).build()
        fused.requestLocationUpdates(req, callback, Looper.getMainLooper())
        lastFix = 0L
        SpeedStateHolder.state.value = SpeedUiState(running = true, gps = GpsStatus.SEARCHING)
        main.removeCallbacks(watchdog); main.postDelayed(watchdog, 2000)
        return START_STICKY
    }

    private fun onLocationChanged(loc: Location) {
        val kmh = (loc.speed * 3.6f).toInt()
        if (!querying) {
            querying = true
            io.execute {
                repo.query(loc.latitude, loc.longitude)?.let { limit = it.limit; source = it.source }
                querying = false
            }
        }
        val tol = settings.tolerance
        val lim = limit
        val over = lim != null && kmh > lim + tol
        if (over && System.currentTimeMillis() - lastAlert >= settings.alertIntervalSec * 1000L) {
            lastAlert = System.currentTimeMillis()
            player?.play(settings.sound, lim, settings.alertVolume)
        }
        lastFix = System.currentTimeMillis()
        val weak = loc.hasAccuracy() && loc.accuracy > 50f
        SpeedStateHolder.state.value = SpeedUiState(
            running = true, speedKmh = kmh, limit = lim, source = source, over = over,
            gps = if (weak) GpsStatus.WEAK else GpsStatus.OK
        )
    }

    override fun onDestroy() {
        main.removeCallbacks(watchdog)
        SpeedStateHolder.state.value = SpeedUiState()
        fused.removeLocationUpdates(callback)
        player?.release(); io.shutdown()
        super.onDestroy()
    }
}
