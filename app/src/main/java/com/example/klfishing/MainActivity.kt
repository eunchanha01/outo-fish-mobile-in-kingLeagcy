package com.example.klfishing

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private class Field(val label: String, val get: () -> Int, val set: (Int) -> Unit)

    private lateinit var cfg: Config
    private lateinit var tvState: TextView
    private lateinit var cbVertical: CheckBox
    private lateinit var cbToLow: CheckBox
    private lateinit var cbSwap: CheckBox
    private val inputs = ArrayList<Pair<Field, EditText>>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(s: String, size: Float) = TextView(this).apply {
        text = s
        textSize = size
        setPadding(0, dp(8), 0, dp(4))
    }

    private fun button(s: String, f: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setOnClickListener { f() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(16), dp(16), dp(16))
        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        root.addView(label("KL Pesca AFK (킹레거시 자동 낚시)", 24f))
        tvState = label("", 14f)
        root.addView(tvState)

        root.addView(button("1. 화면 위에 띄우기 권한 허용") {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        })
        root.addView(button("2. 접근성 켜기 (KL Pesca AFK)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("3. 플로팅 패널 시작") { start() })

        root.addView(label("시간 및 세부 설정", 18f))
        val defs = listOf(
            Field("낚싯대 던질 때 누르는 시간 (ms)", { cfg.castHoldMs }, { cfg.castHoldMs = it }),
            Field("던진 후 대기 시간 (ms)", { cfg.afterCastMs }, { cfg.afterCastMs = it }),
            Field("화면 읽는 간격 (ms)", { cfg.scanMs }, { cfg.scanMs = it }),
            Field("미니게임 톡 누르는 시간 (ms)", { cfg.pulseMs }, { cfg.pulseMs = it }),
            Field("낚시 끝 판정: 미니게임 사라진 후 대기 (ms)", { cfg.endGraceMs }, { cfg.endGraceMs = it }),
            Field("낚시 사이 대기 시간 (ms)", { cfg.betweenMs }, { cfg.betweenMs = it }),
            Field("시간 랜덤 흔들기 비율 (%)", { cfg.jitterPct }, { cfg.jitterPct = it }),
            Field("입질 최대 대기 (초)", { cfg.biteTimeoutSec }, { cfg.biteTimeoutSec = it }),
            Field("미니게임 최대 시간 (초)", { cfg.miniTimeoutSec }, { cfg.miniTimeoutSec = it }),
            Field("색상 인식 허용 오차 (0-255)", { cfg.colorTol }, { cfg.colorTol = it }),
            Field("감지 최소 픽셀 수", { cfg.minPixels }, { cfg.minPixels = it })
        )
        for (f in defs) {
            root.addView(label(f.label, 13f))
            val et = EditText(this)
            et.inputType = InputType.TYPE_CLASS_NUMBER
            et.setText(f.get().toString())
            root.addView(et)
            inputs.add(Pair(f, et))
        }

        cbVertical = CheckBox(this)
        cbVertical.text = "미니게임 막대가 세로임 (가로면 체크 해제)"
        cbVertical.isChecked = cfg.vertical == 1
        root.addView(cbVertical)

        cbToLow = CheckBox(this)
        cbToLow.text = "누르면 막대가 위/왼쪽으로 감 (아래/오른쪽이면 체크 해제)"
        cbToLow.isChecked = cfg.holdTowardLow == 1
        root.addView(cbToLow)

        cbSwap = CheckBox(this)
        cbSwap.text = "색상 역할 반전 (조작할 막대 ↔ 목표 영역)"
        cbSwap.isChecked = cfg.swapRoles == 1
        root.addView(cbSwap)

        root.addView(button("설정 저장") {
            saveAll()
            toast("설정이 저장됐어")
        })
    }

    override fun onResume() {
        super.onResume()
        val overlay = Settings.canDrawOverlays(this)
        val a11y = AutoFishService.instance != null
        tvState.text = "화면 위에 띄우기: " + (if (overlay) "OK" else "필요") +
            "\n접근성: " + (if (a11y) "OK" else "필요") +
            "\n위치 보정: " + (if (cfg.calibrated()) "OK" else "패널에서 Calibrar 누르기")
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
