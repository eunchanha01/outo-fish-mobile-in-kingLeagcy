package com.example.klfishing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

private class Analysis(
    val mCount: Int,
    val tCount: Int,
    val mPos: Float,
    val tPos: Float,
    val active: Boolean
)

private enum class Phase { CAST, WAIT, MINI }

class BotService : Service() {

    private lateinit var cfg: Config
    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vdisplay: VirtualDisplay? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var paused = true
    @Volatile private var count = 0
    @Volatile private var lastPress = false
    @Volatile private var last = Analysis(0, 0, 0f, 0f, false)
    private var started = false

    private var capW = 0
    private var capH = 0
    private var scale = 2f

    private var panel: LinearLayout? = null
    private var tvCount: TextView? = null
    private var tvStatus: TextView? = null
    private var calLayer: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun ui(f: () -> Unit) { main.post { f() } }
    private fun setStatus(s: String) { ui { tvStatus?.text = s } }
    private fun toast(s: String) { ui { Toast.makeText(this, s, Toast.LENGTH_LONG).show() } }

    private fun roundBg(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }
    }

    private fun countText(n: Int) = "🐟 " + n + "마리 (여기 잡고 이동)"

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (started) return START_NOT_STICKY
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        val code = intent?.getIntExtra("code", 0) ?: 0
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        started = true
        cfg = Config(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startFg()
        startCapture(code, data)
        buildPanel()
        job = scope.launch { engine() }
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("bot", "땅콩총 모바일 낚시 오토", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, "bot")
            .setContentTitle("땅콩총 모바일 낚시 오토")
            .setContentText("플로팅 패널 실행 중")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, n)
        }
    }

    @Suppress("DEPRECATION")
    private fun startCapture(code: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = mpm.getMediaProjection(code, data)
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, main)

        val m = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(m)
        val longSide = maxOf(m.widthPixels, m.heightPixels)
        val shortSide = minOf(m.widthPixels, m.heightPixels)
        capW = longSide / 2
        capH = shortSide / 2
        scale = longSide.toFloat() / capW

        // 보정 없이 화면 비율로 기본 좌표 자동 세팅
        if (cfg.actionX < 0 || cfg.actionY < 0) {
            val w = longSide
            val h = shortSide
            cfg.actionX = w / 2
            cfg.actionY = h / 2
            // 미니게임 가로 막대 영역 (화면 가운데 아래쪽 띠)
            cfg.regionL = w / 6
            cfg.regionR = w - w / 6
            cfg.regionT = h / 2 - h / 8
            cfg.regionB = h / 2 + h / 8
            cfg.vertical = 0
        }

        val r = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        reader = r
        vdisplay = mp.createVirtualDisplay(
            "klfish", capW, capH, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
    }

    private fun buildPanel() {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.background = roundBg(0xEE15211C.toInt(), 18, 0x664CAF7A)
        p.setPadding(dp(12), dp(10), dp(12), dp(10))

        val c = TextView(this)
        c.setTextColor(Color.WHITE)
        c.textSize = 14f
        c.text = countText(0)
        val s = TextView(this)
        s.setTextColor(0xFF9BC4AE.toInt())
        s.textSize = 11f
        s.text = "일시정지됨"
        tvCount = c
        tvStatus = s

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        fun btn(label: String, filled: Boolean, f: () -> Unit) {
            val b = Button(this)
            b.text = label
            b.textSize = 11f
            b.isAllCaps = false
            b.minWidth = 0
            b.minimumWidth = 0
            b.setPadding(dp(8), 0, dp(8), 0)
            b.setTextColor(if (filled) Color.WHITE else 0xFF7AA98A.toInt())
            b.background = roundBg(
                if (filled) 0xFF5E9E7A.toInt() else 0xFFE8F3EC.toInt(),
                18,
                if (filled) null else 0xFF7AA98A.toInt()
            )
            b.setOnClickListener { f() }
            row.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
        }
        btn("시작", true) { startBot() }
        btn("정지", false) { pauseBot() }
        btn("종료", false) { stopSelf() }
        btn("보정", true) { calibrate() }

        p.addView(c)
        p.addView(s)
        p.addView(row)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = dp(8)
        lp.y = dp(100)

        var sx = 0
        var sy = 0
        var dx = 0f
        var dy = 0f
        c.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; dx = e.rawX; dy = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = sx + (e.rawX - dx).toInt()
                    lp.y = sy + (e.rawY - dy).toInt()
                    wm.updateViewLayout(p, lp)
                }
            }
            true
        }
        panel = p
        wm.addView(p, lp)
    }

    private fun startBot() {
        if (AutoFishService.instance == null) {
            toast("접근성이 꺼져 있어")
            return
        }
        paused = false
    }

    private fun pauseBot() {
        paused = true
        setStatus("일시정지됨")
    }

    private fun calibrate() {
        pauseBot()
        if (calLayer != null) return
        val steps = listOf(
            "1/5: 낚싯대 던지는 버튼을 톡 누르세요",
            "2/5: 미니게임 영역의 왼쪽 위 모서리를 톡 누르세요",
            "3/5: 미니게임 영역의 오른쪽 아래 모서리를 톡 누르세요",
            "4/5: 미니게임 뜬 상태에서 '움직이는 막대'를 톡 누르세요",
            "5/5: 미니게임 뜬 상태에서 '목표 영역'을 톡 누르세요"
        )
        var step = 0
        var cornerX = 0
        var cornerY = 0

        val layer = FrameLayout(this)
        layer.setBackgroundColor(0x01000000)
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.background = roundBg(0xEE111A16.toInt(), 16, 0x664CAF7A)
        bar.setPadding(dp(12), dp(10), dp(12), dp(10))
        val tv = TextView(this)
        tv.setTextColor(0xFFFFE082.toInt())
        tv.textSize = 14f
        tv.text = steps[0]
        bar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        fun finish(msg: String) {
            calLayer?.let { runCatching { wm.removeView(it) } }
            calLayer = null
            toast(msg)
        }
        fun next() {
            step++
            if (step >= steps.size) finish("보정 완료! 이제 '시작'을 누르면 돼") else tv.text = steps[step]
        }

        val skip = Button(this)
        skip.text = "건너뛰기"
        skip.isAllCaps = false
        skip.setOnClickListener { next() }
        val cancel = Button(this)
        cancel.text = "취소"
        cancel.isAllCaps = false
        cancel.setOnClickListener { finish("보정 취소됨") }
        bar.addView(skip)
        bar.addView(cancel)
        layer.addView(
            bar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )

        layer.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                val x = e.rawX.toInt()
                val y = e.rawY.toInt()
                when (step) {
                    0 -> { cfg.actionX = x; cfg.actionY = y; next() }
                    1 -> { cornerX = x; cornerY = y; next() }
                    2 -> {
                        cfg.regionL = minOf(cornerX, x)
                        cfg.regionR = maxOf(cornerX, x)
                        cfg.regionT = minOf(cornerY, y)
                        cfg.regionB = maxOf(cornerY, y)
                        next()
                    }
                    else -> {
                        val isController = step == 3
                        scope.launch {
                            var col: Int? = null
                            var tries = 0
                            while (col == null && tries < 30) {
                                col = sampleColor(x, y)
                                if (col == null) delay(60)
                                tries++
                            }
                            ui {
                                if (col == null) {
                                    toast("색을 읽지 못했어. 다시 톡 눌러줘")
                                } else {
                                    if (isController) cfg.controlledColor = col else cfg.targetColor = col
                                    next()
                                }
                            }
                        }
                    }
                }
            }
            true
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        calLayer = layer
        wm.addView(layer, lp)
    }

    private fun sampleColor(sx: Int, sy: Int): Int? {
        val img = try { reader?.acquireLatestImage() } catch (e: Exception) { null } ?: return null
        try {
            val pl = img.planes[0]
            val x = (sx / scale).toInt().coerceIn(0, capW - 1)
            val y = (sy / scale).toInt().coerceIn(0, capH - 1)
            val o = y * pl.rowStride + x * pl.pixelStride
            val b = pl.buffer
            val r = b.get(o).toInt() and 0xFF
            val g = b.get(o + 1).toInt() and 0xFF
            val bl = b.get(o + 2).toInt() and 0xFF
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        } finally {
            img.close()
        }
    }

    private fun analyze(): Analysis {
        val img = try { reader?.acquireLatestImage() } catch (e: Exception) { null } ?: return last
        try {
            val pl = img.planes[0]
            val buf = pl.buffer
            val rs = pl.rowStride
            val ps = pl.pixelStride
            val l = (cfg.regionL / scale).toInt().coerceIn(0, capW - 1)
            val r = (cfg.regionR / scale).toInt().coerceIn(0, capW - 1)
            val t = (cfg.regionT / scale).toInt().coerceIn(0, capH - 1)
            val bt = (cfg.regionB / scale).toInt().coerceIn(0, capH - 1)
            val mc = if (cfg.swapRoles == 0) cfg.controlledColor else cfg.targetColor
            val tc = if (cfg.swapRoles == 0) cfg.targetColor else cfg.controlledColor
            val mr = (mc shr 16) and 0xFF; val mg = (mc shr 8) and 0xFF; val mb = mc and 0xFF
            val tr = (tc shr 16) and 0xFF; val tg = (tc shr 8) and 0xFF; val tb = tc and 0xFF
            val tol = cfg.colorTol
            val vertical = cfg.vertical == 1
            var mN = 0
            var tN = 0
            var mS = 0L
            var tS = 0L
            val limit = buf.limit()
            var y = t
            while (y <= bt) {
                var x = l
                while (x <= r) {
                    val o = y * rs + x * ps
                    if (o + 2 < limit) {
                        val pr = buf.get(o).toInt() and 0xFF
                        val pg = buf.get(o + 1).toInt() and 0xFF
                        val pb = buf.get(o + 2).toInt() and 0xFF
                        if (abs(pr - mr) <= tol && abs(pg - mg) <= tol && abs(pb - mb) <= tol) {
                            mN++
                            mS += if (vertical) y else x
                        } else if (abs(pr - tr) <= tol && abs(pg - tg) <= tol && abs(pb - tb) <= tol) {
                            tN++
                            tS += if (vertical) y else x
                        }
                    }
                    x += 2
                }
                y += 2
            }
            val res = Analysis(
                mN, tN,
                if (mN > 0) mS.toFloat() / mN else 0f,
                if (tN > 0) tS.toFloat() / tN else 0f,
                mN >= cfg.minPixels && tN >= cfg.minPixels
            )
            last = res
            return res
        } finally {
            img.close()
        }
    }

    private fun jitter(v: Int): Long {
        val j = v * cfg.jitterPct / 100
        return (v + Random.nextInt(-j, j + 1)).coerceAtLeast(1).toLong()
    }

    private suspend fun engine() {
        var phase = Phase.CAST
        var phaseStart = 0L
        var lastSeen = 0L
        var hits = 0
        while (currentCoroutineContext().isActive) {
            if (paused) {
                phase = Phase.CAST
                hits = 0
                delay(150)
                continue
            }
            val svc = AutoFishService.instance
            if (svc == null) {
                setStatus("접근성이 꺼져 있음")
                delay(500)
                continue
            }
            when (phase) {
                Phase.CAST -> {
                    setStatus("낚싯대 던지는 중...")
                    svc.press(cfg.actionX, cfg.actionY, jitter(cfg.castHoldMs))
                    delay(jitter(cfg.afterCastMs))
                    hits = 0
                    phase = Phase.WAIT
                    phaseStart = System.currentTimeMillis()
                }
                Phase.WAIT -> {
                    val a = analyze()
                    setStatus("입질 기다리는 중 (막대=" + a.mCount + " 목표=" + a.tCount + ")")
                    if (a.active) hits++ else hits = 0
                    if (hits >= 2) {
                        phase = Phase.MINI
                        phaseStart = System.currentTimeMillis()
                        lastSeen = phaseStart
                    } else if (System.currentTimeMillis() - phaseStart > cfg.biteTimeoutSec * 1000L) {
                        setStatus("입질 없음, 다시 던짐")
                        phase = Phase.CAST
                    }
                    delay(cfg.scanMs.toLong())
                }
                Phase.MINI -> {
                    val a = analyze()
                    val now = System.currentTimeMillis()
                    if (a.active) {
                        lastSeen = now
                        control(svc, a)
                    } else {
                        setStatus("미니게임 끝나는 중...")
                        if (now - lastSeen > cfg.endGraceMs) {
                            count++
                            val c = count
                            ui { tvCount?.text = countText(c) }
                            setStatus("낚시 성공!")
                            delay(jitter(cfg.betweenMs))
                            phase = Phase.CAST
                            continue
                        }
                        delay(cfg.scanMs.toLong())
                    }
                    if (now - phaseStart > cfg.miniTimeoutSec * 1000L) {
                        setStatus("미니게임 너무 김, 다시 시작")
                        phase = Phase.CAST
                    }
                }
            }
        }
    }

    private suspend fun control(svc: AutoFishService, a: Analysis) {
        val err = a.tPos - a.mPos
        val press = when {
            abs(err) < 2f -> lastPress
            cfg.holdTowardLow == 1 -> err < 0
            else -> err > 0
        }
        lastPress = press
        setStatus("미니게임: 막대=" + a.mPos.toInt() + " 목표=" + a.tPos.toInt() + " " + (if (press) "누름" else "뗌"))
        if (press) {
            svc.press(cfg.actionX, cfg.actionY, cfg.pulseMs.toLong())
        } else {
            delay(cfg.pulseMs.toLong())
        }
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        if (::wm.isInitialized) {
            calLayer?.let { runCatching { wm.removeView(it) } }
            panel?.let { runCatching { wm.removeView(it) } }
        }
        runCatching { vdisplay?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        super.onDestroy()
    }
}
