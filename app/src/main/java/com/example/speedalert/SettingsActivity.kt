package com.example.speedalert

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

/** 設定頁：所有變更即時儲存，上方預覽儀表同步更新。 */
class SettingsActivity : AppCompatActivity() {
    private lateinit var player: AlertPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val st = SettingsStore(this)
        player = AlertPlayer(this)
        val dp = resources.displayMetrics.density

        val preview = findViewById<GaugeView>(R.id.gaugePreview)
        fun refreshPreview() = preview.configure(st.style, st.maxSpeed, st.hue, st.font)
        refreshPreview(); preview.setDemo(true)
        findViewById<View>(R.id.back).setOnClickListener { finish() }

        fun spinner(id: Int, items: List<String>, selected: Int, onPick: (Int) -> Unit): Spinner =
            findViewById<Spinner>(id).also { sp ->
                sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
                sp.setSelection(selected.coerceAtLeast(0))
                sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, i: Long) { onPick(pos); refreshPreview() }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            }

        // 警報
        findViewById<EditText>(R.id.tolerance).apply {
            setText(st.tolerance.toString())
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable?) { st.tolerance = e.toString().toIntOrNull() ?: 0 }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        spinner(R.id.alertInterval, AlertPlayer.INTERVALS.map { "每 $it 秒" }, AlertPlayer.INTERVALS.indexOf(st.alertIntervalSec)) { st.alertIntervalSec = AlertPlayer.INTERVALS[it] }
        val sound = spinner(R.id.sound, AlertPlayer.NAMES, st.sound) { st.sound = it }
        findViewById<Button>(R.id.test).setOnClickListener { player.play(sound.selectedItemPosition, 50) }

        // 儀表
        spinner(R.id.maxSpeed, GaugeView.MAXES.map { "$it km/h" }, GaugeView.MAXES.indexOf(st.maxSpeed)) { st.maxSpeed = GaugeView.MAXES[it] }
        spinner(R.id.style, GaugeView.STYLES, st.style) { st.style = it }
        spinner(R.id.font, GaugeView.FONTS, st.font) { st.font = it }
        findViewById<SeekBar>(R.id.hue).apply {
            max = 360; progress = st.hue; splitTrack = false
            progressDrawable = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 0.9f)) }
            ).apply { cornerRadius = 8 * dp; setSize(0, (10 * dp).toInt()) }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) { st.hue = v; refreshPreview() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        // 圖資
        val mapInfo = findViewById<TextView>(R.id.mapInfo)
        val appCtx = applicationContext
        mapInfo.text = MapStore.info(appCtx)
        findViewById<Button>(R.id.updateMap).apply {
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

        // 其他
        findViewById<SwitchCompat>(R.id.keepOn).apply {
            isChecked = st.keepScreenOn
            setOnCheckedChangeListener { _, on -> st.keepScreenOn = on }
        }
    }

    override fun onDestroy() { player.release(); super.onDestroy() }
}
