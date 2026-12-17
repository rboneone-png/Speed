package com.example.speedalert

import android.content.Context

/** 所有使用者設定集中在這裡（沿用舊的 SharedPreferences 名稱與鍵，升級後設定不會遺失）。 */
class SettingsStore(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("s", Context.MODE_PRIVATE)

    var tolerance: Int
        get() = sp.getInt("tol", 0)
        set(v) = sp.edit().putInt("tol", v.coerceIn(0, 50)).apply()
    var sound: Int
        get() = sp.getInt("sound", AlertPlayer.DEFAULT).coerceIn(0, AlertPlayer.NAMES.size - 1)
        set(v) = sp.edit().putInt("sound", v).apply()
    var maxSpeed: Int
        get() = sp.getInt("max", GaugeView.DEFAULT_MAX)
        set(v) = sp.edit().putInt("max", v).apply()
    var style: Int
        get() = sp.getInt("style", 0).coerceIn(0, GaugeView.STYLES.size - 1)
        set(v) = sp.edit().putInt("style", v).apply()
    var font: Int
        get() = sp.getInt("font", 0).coerceIn(0, GaugeView.FONTS.size - 1)
        set(v) = sp.edit().putInt("font", v).apply()
    /** 儀表主色；舊版只存色相（hue），沿用舊設定換算。 */
    var accent: Int
        get() {
            if (sp.contains("accent")) return sp.getInt("accent", GaugeView.PRESETS[0].second)
            val h = sp.getInt("hue", GaugeView.DEFAULT_HUE)
            return if (h == GaugeView.DEFAULT_HUE) GaugeView.PRESETS[0].second else GaugeView.colorFromHue(h)
        }
        set(v) = sp.edit().putInt("accent", v).apply()
    /** 啟動動畫時間（毫秒），0 表示關閉。 */
    var introMs: Int
        get() = sp.getInt("introMs", GaugeView.DEFAULT_INTRO_MS)
        set(v) = sp.edit().putInt("introMs", v).apply()
    var keepScreenOn: Boolean
        get() = sp.getBoolean("keepOn", false)
        set(v) = sp.edit().putBoolean("keepOn", v).apply()
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()
    /** 超速時每隔幾秒響一次提示音。 */
    var alertIntervalSec: Int
        get() = sp.getInt("alertSec", AlertPlayer.DEFAULT_INTERVAL)
        set(v) = sp.edit().putInt("alertSec", v).apply()
    /** 警報音量（10~100%）。 */
    var alertVolume: Int
        get() = sp.getInt("alertVol", 100).coerceIn(10, 100)
        set(v) = sp.edit().putInt("alertVol", v.coerceIn(10, 100)).apply()
}
