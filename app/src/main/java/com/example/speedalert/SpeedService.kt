package com.example.speedalert

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.location.Location
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import java.util.Locale
import java.util.concurrent.Executors

class SpeedService : Service() {
    private val repo by lazy { SpeedLimitRepository(OfficialLimits(this)) }
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var fused: FusedLocationProviderClient
    private val callback = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) { r.lastLocation?.let { onLocationChanged(it) } }
    }
    private var tts: TextToSpeech? = null
    private var tone: ToneGenerator? = null
    private var limit: Int? = null
    private var estimated = false
    private var official = false
    private var querying = false
    private var lastAlert = 0L

    companion object {
        @Volatile var listener: ((speedKmh: Int, limit: Int?, estimated: Boolean, over: Boolean, official: Boolean) -> Unit)? = null
        @Volatile var running = false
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
        tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) tts?.language = Locale.TAIWAN }
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
        fused = LocationServices.getFusedLocationProviderClient(this)
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(500L).build()
        fused.requestLocationUpdates(req, callback, Looper.getMainLooper())
        running = true
        return START_STICKY
    }

    private fun onLocationChanged(loc: Location) {
        val kmh = (loc.speed * 3.6f).toInt()
        if (!querying) {
            querying = true
            io.execute {
                repo.query(loc.latitude, loc.longitude)?.let { limit = it.limit; estimated = it.estimated; official = it.official }
                querying = false
            }
        }
        val tol = getSharedPreferences("s", MODE_PRIVATE).getInt("tol", 0)
        val lim = limit
        val over = lim != null && kmh > lim + tol
        if (over && System.currentTimeMillis() - lastAlert > 4000) {
            lastAlert = System.currentTimeMillis()
            tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
            tts?.speak("您已超速，限速 $lim", TextToSpeech.QUEUE_ADD, null, "over")
        }
        main.post { listener?.invoke(kmh, lim, estimated, over, official) }
    }

    override fun onDestroy() {
        running = false
        fused.removeLocationUpdates(callback)
        tts?.shutdown(); tone?.release(); io.shutdown()
        super.onDestroy()
    }
}
