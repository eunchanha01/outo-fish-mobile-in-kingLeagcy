package com.example.klfishing

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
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

    private val bgColor = Color.parseColor("#FAF8FC")
    private val cardColor = Color.WHITE
    private val accent = Color.parseColor("#8A74D6")
    private val accentSoft = Color.parseColor("#EFEBFA")
    private val textMain = Color.parseColor("#2D2A3E")
    private val textSub = Color.parseColor("#7A7590")
    private val inputBg = Color.parseColor("#F3F0FA")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun roundBg(color: Int, radiusDp: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(radiusDp).toFloat()
        g.setColor(color)
        return g
    }

    private fun makeCard(): LinearLayout {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.background = roundBg(cardColor, 28)
        v.setPadding(dp(18), dp(16), dp(18), dp(16))
        v.elevation = dp(4).toFloat()
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(14)
        v.setLayoutParams(lp)
        return v
    }

    private fun makeSpace(h: Int): View {
        val v = View(this)
        v.setLayoutParams(LinearLayout.LayoutParams(1, dp(h)))
        return v
    }

    private fun makeSection(s: String): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = 15f
        t.setTypeface(null, Typeface.BOLD)
        t.setTextColor(textMain)
        t.setPadding(dp(4), dp(10), 0, dp(8))
        return t
    }

    private fun makeLabel(s: String): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = 13f
        t.setTextColor(textSub)
        t.setPadding(dp(4), dp(10), 0, dp(4))
        return t
    }

    private fun makePillButton(s: String, filled: Boolean, f: () -> Unit): Button {
        val b = Button(this)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTypeface(null, Typeface.BOLD)
        b.setTextColor(if (filled) Color.WHITE else accent)
        b.background = roundBg(if (filled) accent else accentSoft, 20)
        b.setPadding(dp(16), dp(4), dp(16), dp(4))
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        )
        lp.bottomMargin = dp(8)
        b.setLayoutParams(lp)
        b.setOnClickListener { f() }
        return b
    }

    private fun makeCheck(s: String, checked: Boolean): CheckBox {
        val c = CheckBox(this)
        c.text = s
        c.isChecked = checked
        c.textSize = 13f
        c.setTextColor(textMain)
        c.buttonTintList = ColorStateList.valueOf(accent)
        c.setPadding(dp(4), dp(6), 0, dp(6))
        return c
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(bgColor)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(32), dp(18), dp(40))
        scroll.addView(root)
        setContentView(scroll)

        val hello = TextView(this)
        hello.text = "안녕하세요 👋"
        hello.textSize = 14f
        hello.setTextColor(textSub)
        hello.setPadding(dp(4), 0, 0, dp(2))
        root.addView(hello)

        val title = TextView(this)
        title.text = "땅콩총 낚시 오토"
        title.textSize = 28f
        title.setTypeface(null, Typeface.BOLD)
        title.setTextColor(accent)
        title.setPadding(dp(4), 0, 0, dp(14))
        root.addView(title)

        tvState = TextView(this)
        tvState.textSize = 13f
        tvState.setTextColor(textMain)
        tvState.background = roundBg(accentSoft, 22)
        tvState.setPadding(dp(16), dp(14), dp(16), dp(14))
        tvState.lineSpacingExtra = dp(4).toFloat()
        root.addView(tvState)
        root.addView(makeSpace(16))

        root.addView(makeSection("권한 설정"))
        val card1 = makeCard()
        card1.addView(makePillButton("1. 화면 위에 띄우기 권한", true) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        card1.addView(makePillButton("2. 접근성 켜기", false) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        card1.addView(makePillButton("3. 플로팅 패널 시작 🚀", true) { start() })
        root.addView(card1)

        root.addView(makeSection("타이밍 설정"))
        val card2 = makeCard()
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

        root.addView(makeSection("감지 설정"))
        val card3 = makeCard()
        val detectDefs = listOf(
            Field("색상 인식 허용 오차", "0-255", { cfg.colorTol }, { cfg.colorTol = it }),
            Field("감지 최소 픽셀 수", "px", { cfg.minPixels }, { cfg.minPixels = it })
        )
        addFields(card3, detectDefs)
        card3.addView(makeSpace(6))

        cbVertical = makeCheck("미니게임 막대가 세로임 (가로면 해제)", cfg.vertical == 1)
        card3.addView(cbVertical)
        cbToLow = makeCheck("누르면 막대가 위/왼쪽으로 감", cfg.holdTowardLow == 1)
        card3.addView(cbToLow)
        cbSwap = makeCheck("색상 역할 반전", cfg.swapRoles == 1)
        card3.addView(cbSwap)
        root.addView(card3)

        root.addView(makeSpace(8))
        root.addView(makePillButton("설정 저장하기 ✨", true) {
            saveAll()
            toast("저장 완료!")
        })
    }

    private fun addFields(parent: LinearLayout, defs: List<Field>) {
        for (f in defs) {
            parent.addView(makeLabel("${f.label} (${f.unit})"))
            val et = EditText(this)
            et.inputType = InputType.TYPE_CLASS_NUMBER
            et.setText(f.get().toString())
            et.textSize = 15f
            et.setTextColor(textMain)
            et.background = roundBg(inputBg, 16)
            et.setPadding(dp(16), dp(12), dp(16), dp(12))
            parent.addView(et)
            inputs.add(Pair(f, et))
        }
    }

    override fun onResume() {
        super.onResume()
        val overlay = Settings.canDrawOverlays(this)
        val a11y = AutoFishService.instance != null
        val cal = cfg.calibrated()
        tvState.text = buildString {
            append("화면 위에 띄우기   ")
            append(if (overlay) "✅ OK" else "❌ 필요")
            append("\n접근성   ")
            append(if (a11y) "✅ OK" else "❌ 필요")
            append("\n보정   ")
            append(if (cal) "✅ 바로 시작 가능" else "❌ 패널에서 보정")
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
