package com.example.klfishing

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private class Field(val label: String, val unit: String, val get: () -> Int, val set: (Int) -> Unit)

    private lateinit var cfg: Config
    private lateinit var tvState: TextView
    private lateinit var cbVertical: CheckBox
    private lateinit var cbToLow: CheckBox
    private lateinit var cbSwap: CheckBox
    private val inputs = ArrayList<Pair<Field, EditText>>()

    private val bgColor = Color.parseColor("#FFF4F8")
    private val cardColor = Color.WHITE
    private val accent = Color.parseColor("#FF7AA98A")
    private val textMain = Color.parseColor("#FF33413A")
    private val textSub = Color.parseColor("#FF7A8A82")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun roundBg(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1.5f.toInt()), strokeColor)
        }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(cardColor, 22)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        elevation = dp(2).toFloat()
    }

    private fun title(s: String) = TextView(this).apply {
        text = s
        textSize = 22f
        setTypeface(null, Typeface.BOLD)
        setTextColor(textMain)
    }

    private fun section(s: String) = TextView(this).apply {
        text = s
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(accent)
        setPadding(dp(4), dp(16), 0, dp(6))
    }

    private fun label(s: String) = TextView(this).apply {
        text = s
        textSize = 13f
        setTextColor(textSub)
        setPadding(dp(4), dp(8), 0, dp(2))
    }

    private fun pillButton(s: String, filled: Boolean, f: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(if (filled) Color.WHITE else accent)
        background = roundBg(if (filled) accent else Color.parseColor("#FFE8F3EC"), 26, if (filled) null else accent)
        setPadding(dp(16), dp(4), dp(16), dp(4))
        setOnClickListener { f() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)

        val scroll = ScrollView(this).apply { setBackgroundColor(bgColor) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }
        scroll.addView(root)
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = "🐟 KL 낚시 AFK"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textMain)
        })

        tvState = TextView(this).apply {
            textSize = 13f
            setTextColor(textSub)
            setPadding(dp(4), dp(10), 0, dp(4))
        }
        root.addView(tvState)

        // 권한 카드
        root.addView(section("권한 설정"))
        val card1 = card()
        card1.addView(pillButton("1. 화면 위에 띄우기 권한", true) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        card1.addView(space(8))
        card1.addView(pillButton("2. 접근성 켜기", false) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        card1.addView(space(8))
        card1.addView(pillButton("3. 플로팅 패널 시작 🚀", true) { start() })
        root.addView(card1)

        // 타이밍 카드
        root.addView(section("타이밍 설정"))
        val card2 = card()
        val timeDefs = listOf(
            Field("낚싯대 던질 때 누르는 시간", "ms", { cfg.castHoldMs }, { cfg.castHoldMs = it }),
            Field("던진 후 대기 시간", "ms", { cfg.afterCastMs }, { cfg.afterCastMs = it }),
            Field("화면 읽는 간격", "ms", { cfg.scanMs }, { cfg.scanMs = it }),
            Field("미니게임 톡 누르는 시간", "ms", { cfg.pulseMs }, { cfg.pulseMs = it }),
            Field("미니게임 사라진 후 대기", "ms", { cfg.endGraceMs }, { cfg.endGraceMs = it }),
            Field("낚시 사이 대기 시간", "ms", { cfg.betweenMs }, { cfg.betweenMs = it }),
            Field("시간 랜덤 흔들기", "%", { cfg.jitterPct }, { cfg.jitterPct = it }),
            Field("입질 최대 대기", "초", { cfg.biteTimeoutSec }, { cfg.biteTimeoutSec = it }),
            Field("미니게임 최대 시간", "초", { cfg.miniTimeoutSec }, { cfg.miniTimeoutSec = it })
        )
        addFields(card2, timeDefs)
        root.addView(card2)

        // 감지 카드
        root.addView(section("감지 설정"))
        val card3 = card()
        val detectDefs = listOf(
            Field("색상 인식 허용 오차", "0-255", { cfg.colorTol }, { cfg.colorTol = it }),
            Field("감지 최소 픽셀 수", "px", { cfg.minPixels }, { cfg.minPixels = it })
        )
        addFields(card3, detectDefs)
        card3.addView(space(10))

        cbVertical = cuteCheck("미니게임 막대가 세로임 (가로면 해제)", cfg.vertical == 1)
        card3.addView(cbVertical)
        cbToLow = cuteCheck("누르면 막대가 위/왼쪽으로 감", cfg.holdTowardLow == 1)
        card3.addView(cbToLow)
        cbSwap = cuteCheck("색상 역할 반전", cfg.swapRoles == 1)
        card3.addView(cbSwap)
        root.addView(card3)

        root.addView(space(20))
        root.addView(pillButton("설정 저장하기", true) {
            saveAll()
            toast("저장 완료! ✨")
        })
    }

    private fun space(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun addFields(parent: LinearLayout, defs: List<Field>) {
        for (f in defs) {
            parent.addView(label("${f.label} (${f.unit})"))
            val et = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(f.get().toString())
                textSize = 15f
                setTextColor(textMain)
                background = roundBg(Color.parseColor("#FFF4F8"), 14, Color.parseColor("#FFDCE8E0"))
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            parent.addView(et)
            inputs.add(Pair(f, et))
        }
    }

    private fun cuteCheck(s: String, checked: Boolean) = CheckBox(this).apply {
        text = s
        isChecked = checked
        textSize = 13f
        setTextColor(textMain)
        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        setPadding(dp(4), dp(4), 0, dp(4))
    }

    override fun onResume() {
        super.onResume()
        val overlay = Settings.canDrawOverlays(this)
        val a11y = AutoFishService.instance != null
        val cal = cfg.calibrated()
        tvState.text = buildString {
            append("화면 위에 띄우기: ")
            append(if (overlay) "✅ OK" else "❌ 필요")
            append("\n접근성: ")
            append(if (a11y) "✅ OK" else "❌ 필요")
            append("\n위치 보정: ")
            append(if (cal) "✅ OK" else "❌ 패널에서 Calibrar")
        }
    }

    override fun onPause() {
        saveAll()
        super.onPause()
    }

    private fun saveAll() {
        for ((f, et) in inputs) {
            val v = et.text.toString().trim().toIntOrNull()
            if (v != null) f.set(v)
        }
        cfg.vertical = if (cbVertical.isChecked) 1 else 0
        cfg.holdTowardLow = if (cbToLow.isChecked) 1 else 0
        cfg.swapRoles = if (cbSwap.isChecked) 1 else 0
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun start() {
        saveAll()
        if (!Settings.canDrawOverlays(this)) {
            toast("화면 위에 띄우기 권한이 없어 (1번)")
            return
        }
        if (AutoFishService.instance == null) {
            toast("접근성 서비스를 켜줘 (2번)")
            return
        }
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), 100)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, BotService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            startForegroundService(i)
            moveTaskToBack(true)
        } else if (requestCode == 100) {
            toast("낚시를 인식하려면 화면 캡처가 꼭 필요해")
        }
    }
}
