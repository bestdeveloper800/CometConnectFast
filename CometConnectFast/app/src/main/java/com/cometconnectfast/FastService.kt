package com.cometconnectfast

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Hosts the floating "Comet Connect Fast" panel (accessibility overlay window) and replays the
 * pre-computed solutions as touch gestures on top of the game.
 */
class FastService : AccessibilityService() {

    companion object {
        const val GAME_PKG = "com.gruppusmonstri.cometconnect"
        @Volatile var instance: FastService? = null
        fun showPanel() { instance?.let { s -> s.ui.post { s.setPanelVisible(true, force = true) } } }
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var repo: LevelRepo
    private val prefs by lazy { getSharedPreferences("ccf", Context.MODE_PRIVATE) }

    private var panel: LinearLayout? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var statusView: TextView? = null
    private var levelView: TextView? = null
    private var modeBtn: Button? = null
    private var speedView: TextView? = null
    private var overlayOnTop: View? = null

    private var modeIdx = 0
    private var levelIdx = 0
    private var speed = 1.0f
    @Volatile private var stopRequested = false
    @Volatile private var running = false
    private var worker: Thread? = null
    private var userWantsPanel = true

    private val mode get() = LevelRepo.MODES[modeIdx]

    // ---------------------------------------------------------------- lifecycle

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        repo = LevelRepo.load(this)
        buildPanel()
        setPanelVisible(true, force = true)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (running || !userWantsPanel) return
        if (pkg == GAME_PKG) setPanelVisible(true)
        else if (pkg != "com.android.systemui" && pkg != packageName && !pkg.contains("inputmethod")) setPanelVisible(false)
    }

    override fun onInterrupt() { stopRequested = true }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopRequested = true
        removeOverlayOnTop()
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
        instance = null
        return super.onUnbind(intent)
    }

    // ---------------------------------------------------------------- screen / mapping

    private fun screenSize(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun boardMap(): BoardMap {
        if (prefs.contains("bm_w")) {
            return BoardMap(prefs.getFloat("bm_l", 0f), prefs.getFloat("bm_t", 0f), prefs.getFloat("bm_w", 1f), prefs.getFloat("bm_h", 1f))
        }
        val (w, h) = screenSize()
        return BoardMap.fullScreen(w, h)
    }

    private fun savedPoint(key: String): Pt? =
        if (prefs.contains(key + "_x")) Pt(prefs.getFloat(key + "_x", 0f), prefs.getFloat(key + "_y", 0f)) else null

    private fun savePoint(key: String, p: Pt) {
        prefs.edit().putFloat(key + "_x", p.x).putFloat(key + "_y", p.y).apply()
    }

    private fun currentLevel(): Level? = repo.level(mode, levelIdx)

    // ---------------------------------------------------------------- panel UI

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text; textSize = 12f; isAllCaps = false
        minHeight = dp(36); minimumHeight = dp(36); setPadding(dp(6), 0, dp(6), 0)
        setOnClickListener { onClick() }
    }

    private fun row(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        v.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
    }

    private fun buildPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(225, 16, 22, 34))
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        val title = TextView(this).apply {
            text = "☄ Comet Connect Fast  (drag)"; setTextColor(Color.rgb(154, 220, 251)); textSize = 13f
        }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0
        title.setOnTouchListener { _, ev ->
            val lp = panelLp ?: return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = ev.rawX; dy = ev.rawY; sx = lp.x; sy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = sx + (ev.rawX - dx).toInt(); lp.y = sy + (ev.rawY - dy).toInt()
                    try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
                }
            }
            true
        }
        root.addView(title)

        modeBtn = button("Mode: connect") { if (!running) { modeIdx = (modeIdx + 1) % LevelRepo.MODES.size; levelIdx = 0; refresh() } }
        levelView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f }
        statusView = TextView(this).apply { setTextColor(Color.rgb(255, 200, 92)); textSize = 11f; text = "Ready." }
        speedView = TextView(this).apply { setTextColor(Color.LTGRAY); textSize = 11f }

        root.addView(modeBtn)
        root.addView(row(
            button("−10") { if (!running) { levelIdx = maxOf(0, levelIdx - 10); refresh() } },
            button("−1") { if (!running) { levelIdx = maxOf(0, levelIdx - 1); refresh() } },
            button("+1") { if (!running) { levelIdx = minOf(repo.count(mode) - 1, levelIdx + 1); refresh() } },
            button("+10") { if (!running) { levelIdx = minOf(repo.count(mode) - 1, levelIdx + 10); refresh() } },
        ))
        root.addView(levelView)
        root.addView(row(
            button("Solve level") { startRun(1) },
            button("Solve all from here") { startRun(Int.MAX_VALUE) },
        ))
        root.addView(row(
            button("Preview dots") { previewDots() },
            button("■ Stop") { stopRequested = true; setStatus("Stopping…") },
        ))
        root.addView(row(
            button("Calibrate…") { showCalibrationMenu() },
            button("Hide") { userWantsPanel = false; setPanelVisible(false) },
        ))
        root.addView(row(
            button("Speed −") { speed = maxOf(0.4f, speed - 0.2f); refresh() },
            button("Speed +") { speed = minOf(2.0f, speed + 0.2f); refresh() },
        ))
        root.addView(speedView)
        root.addView(statusView)

        panel = root
        panelLp = WindowManager.LayoutParams(
            dp(260), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(40) }
        refresh()
    }

    private var panelAttached = false

    private fun setPanelVisible(visible: Boolean, force: Boolean = false) {
        val p = panel ?: return
        if (force) userWantsPanel = true
        if (visible && !panelAttached) {
            try { wm.addView(p, panelLp); panelAttached = true } catch (_: Exception) {}
        } else if (!visible && panelAttached) {
            try { wm.removeView(p) } catch (_: Exception) {}
            panelAttached = false
        }
    }

    private fun refresh() {
        modeBtn?.text = "Mode: $mode  (tap to switch)"
        val lv = currentLevel()
        levelView?.text = if (lv == null) "No level" else "Level ${levelIdx + 1}/${repo.count(mode)}:  ${lv.label}"
        speedView?.text = "Swipe speed ×${"%.1f".format(speed)}"
    }

    private fun setStatus(s: String) { ui.post { statusView?.text = s } }

    // ---------------------------------------------------------------- calibration

    private fun showCalibrationMenu() {
        if (running) return
        val lv = currentLevel() ?: return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(240, 16, 22, 34)); setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val lp = WindowManager.LayoutParams(
            dp(280), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        fun close() { try { wm.removeView(box) } catch (_: Exception) {} }
        box.addView(TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 12f
            text = "Open a level first (any mode), then calibrate only what you need. " +
                "Board: fixes planet positions. Next: the button on the level-complete screen. " +
                "Palette: colour swatches in colour mode. Recenter: the HUD recenter button (colour boss levels 30 and 40)."
        })
        box.addView(button("Board (tap 2 planets)") { close(); calibrateBoard(lv) })
        box.addView(button("Next-level button") { close(); captureOne("Tap the NEXT button on the level-complete screen.") { savePoint("next", it); setStatus("Next button saved.") } })
        box.addView(button("Colour palette") { close(); calibratePalette() })
        box.addView(button("Recenter button") { close(); captureOne("Tap the RECENTER button in the level HUD.") { savePoint("recenter", it); setStatus("Recenter saved.") } })
        box.addView(button("Reset all calibration") { prefs.edit().clear().apply(); setStatus("Calibration cleared."); close() })
        box.addView(button("Close") { close() })
        try { wm.addView(box, lp) } catch (_: Exception) {}
    }

    private class DotView(ctx: Context, val prompt: String, val dots: List<Triple<Pt, String, Int>>) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            p.style = Paint.Style.FILL; p.color = Color.argb(110, 0, 0, 0); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
            for ((pt, label, col) in dots) {
                p.color = col; c.drawCircle(pt.x, pt.y, 16f, p)
                p.color = Color.WHITE; p.textSize = 36f; c.drawText(label, pt.x + 22f, pt.y - 22f, p)
            }
            p.color = Color.WHITE; p.textSize = 42f
            c.drawText(prompt, 40f, 90f, p)
        }
    }

    /** Full-screen overlay that swallows one tap and returns its raw screen position. */
    private fun captureTaps(prompt: String, dots: List<Triple<Pt, String, Int>>, touchable: Boolean, onTap: (Pt) -> Unit) {
        removeOverlayOnTop()
        val v = DotView(this, prompt, dots)
        if (touchable) v.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_UP) {
                val pt = Pt(ev.rawX, ev.rawY)
                removeOverlayOnTop(); onTap(pt)
            }
            true
        }
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT,
        )
        try { wm.addView(v, lp); overlayOnTop = v } catch (_: Exception) {}
    }

    private fun removeOverlayOnTop() {
        overlayOnTop?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        overlayOnTop = null
    }

    private fun captureOne(prompt: String, cb: (Pt) -> Unit) = captureTaps(prompt, emptyList(), true, cb)

    private fun calibrateBoard(lv: Level) {
        val pair = calibrationPair(lv.nodes)
        if (pair == null) { setStatus("This level has no suitable planet pair; open another level."); return }
        val map = boardMap()
        val ua = lv.nodes.getValue(pair.first); val ub = lv.nodes.getValue(pair.second)
        val dots = listOf(Triple(map.px(ua), "A", Color.RED), Triple(map.px(ub), "B", Color.CYAN))
        captureTaps("Tap the planet at the red dot A (centre of the planet)", dots, true) { pa ->
            captureTaps("Now tap the planet at the cyan dot B", dots, true) { pb ->
                val fit = BoardMap.fit(ua, pa, ub, pb)
                if (fit == null) setStatus("Calibration failed (taps inconsistent). Try again.")
                else {
                    prefs.edit().putFloat("bm_l", fit.left).putFloat("bm_t", fit.top).putFloat("bm_w", fit.width).putFloat("bm_h", fit.height).apply()
                    setStatus("Board calibrated. Use Preview dots to check.")
                }
            }
        }
    }

    private fun calibratePalette() {
        val n = 4
        fun ask(i: Int) {
            if (i >= n) { setStatus("Palette saved."); return }
            captureOne("Colour mode: tap swatch #${i + 1} of $n (swatch order = colour index ${i}). Skip unused with the same spot.") {
                savePoint("pal$i", it); ask(i + 1)
            }
        }
        ask(0)
    }

    private fun previewDots() {
        val lv = currentLevel() ?: return
        val map = boardMap()
        val dots = lv.nodes.map { (id, u) -> Triple(map.px(u), id, Color.argb(220, 255, 64, 64)) }
        captureTaps("Preview: red dots = where the solver will press. Tap anywhere to close.", dots, true) { }
    }

    // ---------------------------------------------------------------- running

    private fun startRun(count: Int) {
        if (running) return
        val lv0 = currentLevel() ?: return
        if (mode == "color") {
            val needPal = lv0.colors
            for (i in 0 until needPal) if (savedPoint("pal$i") == null) { setStatus("Calibrate the colour palette first."); return }
        }
        if (count > 1 && savedPoint("next") == null) { setStatus("Calibrate the Next-level button first (or use 'Solve level')."); return }
        stopRequested = false; running = true
        removeOverlayOnTop()
        ui.post { panel?.visibility = View.INVISIBLE }
        worker = Thread {
            var solved = 0
            try {
                var i = levelIdx
                while (!stopRequested && i < repo.count(mode) && solved < count) {
                    val lv = repo.level(mode, i) ?: break
                    setStatus("Solving ${lv.label}")
                    playLevel(lv)
                    solved++; i++
                    levelIdx = i.coerceAtMost(repo.count(mode) - 1)
                    if (solved < count && i < repo.count(mode) && !stopRequested) {
                        sleep(3200)
                        val nxt = savedPoint("next")
                        if (nxt != null) tap(nxt)
                        sleep(2600)
                    }
                }
                setStatus(if (stopRequested) "Stopped after $solved level(s)." else "Done: $solved level(s) played.")
            } catch (e: Exception) {
                setStatus("Error: ${e.message}")
            } finally {
                running = false
                ui.post { panel?.visibility = View.VISIBLE; refresh() }
            }
        }.also { it.start() }
    }

    private fun sleep(ms: Long) {
        var left = ms
        while (left > 0 && !stopRequested) { val s = minOf(left, 100L); Thread.sleep(s); left -= s }
    }

    private fun playLevel(lv: Level) {
        val map = boardMap()
        if (lv.recenter) {
            val rc = savedPoint("recenter") ?: throw IllegalStateException("Calibrate the Recenter button (this level is larger than the screen).")
            tap(rc); sleep(900)
        }
        if (lv.actions.isNotEmpty()) {
            for ((kind, arg) in lv.actions) {
                if (stopRequested) return
                if (kind == "sel") {
                    val sw = savedPoint("pal$arg") ?: throw IllegalStateException("Palette swatch $arg not calibrated.")
                    tap(sw)
                } else {
                    val u = lv.nodes[arg] ?: throw IllegalStateException("Unknown planet $arg")
                    tap(map.px(u))
                }
                sleep(260)
            }
            return
        }
        for ((k, stroke) in lv.strokes.withIndex()) {
            if (stopRequested) return
            val pts = stroke.map { map.px(lv.nodes.getValue(it)) }
            if (pts.size < 2) { tap(pts[0]); continue }
            val path = Path()
            path.moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
            val dur = swipeDurationMs(pathLength(pts), 0.9f * speed)
            if (!dispatchBlocking(path, dur)) throw IllegalStateException("Gesture was rejected or cancelled.")
            sleep(lv.waits.getOrElse(k) { 1500 }.toLong())
        }
    }

    private fun tap(p: Pt) {
        val path = Path(); path.moveTo(p.x, p.y); path.lineTo(p.x + 1f, p.y)
        dispatchBlocking(path, 70)
    }

    private fun dispatchBlocking(path: Path, durMs: Long): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, durMs)).build()
        val accepted = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, Handler(Looper.getMainLooper()))
        if (!accepted) return false
        latch.await(durMs + 4000, TimeUnit.MILLISECONDS)
        return ok
    }
}
