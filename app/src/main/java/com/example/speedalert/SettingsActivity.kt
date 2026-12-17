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
import android.widget.LinearLayout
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
        fun refreshPreview() = preview.configure(st.style, st.maxSpeed, st.accent, st.font)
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
        val volText = findViewById<TextView>(R.id.volumeText)
        findViewById<SeekBar>(R.id.volume).apply {
            progress = st.alertVolume; volText.text = "${st.alertVolume}%"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                    val vol = v.coerceIn(10, 100)
                    st.alertVolume = vol; volText.text = "$vol%"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        findViewById<Button>(R.id.test).setOnClickListener { player.play(sound.selectedItemPosition, 50, st.alertVolume) }

        // 儀表
        spinner(R.id.maxSpeed, GaugeView.MAXES.map { "$it km/h" }, GaugeView.MAXES.indexOf(st.maxSpeed)) { st.maxSpeed = GaugeView.MAXES[it] }
        spinner(R.id.style, GaugeView.STYLES, st.style) { st.style = it }
        spinner(R.id.font, GaugeView.FONTS, st.font) { st.font = it }
        // 預設色：點選色塊即套用
        val colorRow = findViewById<LinearLayout>(R.id.colorRow)
        val swatches = ArrayList<View>()
        fun refreshSwatches() {
            swatches.forEachIndexed { i, v ->
                val sel = GaugeView.PRESETS[i].second == st.accent
                (v.background as GradientDrawable).setStroke(((if (sel) 4 else 1) * dp).toInt(),
                    Color.parseColor(if (sel) "#263238" else "#B0BEC5"))
            }
        }
        GaugeView.PRESETS.forEach { (name, color) ->
            val v = View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
                layoutParams = LinearLayout.LayoutParams((40 * dp).toInt(), (40 * dp).toInt())
                    .apply { setMargins((6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt()) }
                contentDescription = name
                setOnClickListener { st.accent = color; refreshSwatches(); refreshPreview() }
            }
            colorRow.addView(v); swatches.add(v)
        }
        refreshSwatches()

        // 啟動動畫速度
        spinner(R.id.intro, GaugeView.INTROS.map { it.first }, GaugeView.INTROS.indexOfFirst { it.second == st.introMs }) { st.introMs = GaugeView.INTROS[it].second }
        findViewById<Button>(R.id.previewIntro).setOnClickListener {
            val ms = st.introMs
            if (ms > 0) preview.playSweep(ms.toLong())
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
