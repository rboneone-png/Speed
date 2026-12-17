package com.example.speedalert

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/** 超速警報聲播放器：供背景服務與設定頁「試聽」共用。 */
class AlertPlayer(private val ctx: Context) {
    companion object {
        val NAMES = listOf("短嗶聲", "雙嗶聲", "警報聲", "急促警示", "系統鬧鐘鈴聲", "語音播報", "警報聲＋語音")
        const val DEFAULT = 6
        val INTERVALS = listOf(2, 3, 5, 8, 10, 15, 20, 30)
        const val DEFAULT_INTERVAL = 5
    }

    private val handler = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = ToneGenerator(AudioManager.STREAM_ALARM, 100)
    private var toneVol = 100
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(ctx) {
            if (it == TextToSpeech.SUCCESS) {
                tts?.language = Locale.TAIWAN
                tts?.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                )
                ttsReady = true
            }
        }
    }

    /** [volumePct]：10~100，為 App 內的增益，實際大小仍受手機「鬧鐘音量」影響。 */
    fun play(option: Int, limit: Int?, volumePct: Int = 100) {
        val vol = volumePct.coerceIn(10, 100)
        if (vol != toneVol) {
            tone?.release()
            tone = try { ToneGenerator(AudioManager.STREAM_ALARM, vol) } catch (e: Exception) { null }
            toneVol = vol
        }
        when (option) {
            0 -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 300)
            1 -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
            2 -> tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
            3 -> tone?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 1000)
            4 -> ringtone(vol)
            5 -> speak(limit, vol)
            else -> { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600); speak(limit, vol) }
        }
    }

    private fun ringtone(vol: Int) {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: return
        val r = RingtoneManager.getRingtone(ctx, uri) ?: return
        r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        if (android.os.Build.VERSION.SDK_INT >= 28) r.volume = vol / 100f
        r.play()
        handler.postDelayed({ if (r.isPlaying) r.stop() }, 1500)
    }

    private fun speak(limit: Int?, vol: Int) {
        if (!ttsReady) return
        val text = if (limit != null) "您已超速，限速 $limit" else "您已超速"
        val params = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, vol / 100f) }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "over")
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        tts?.shutdown(); tone?.release()
    }
}
