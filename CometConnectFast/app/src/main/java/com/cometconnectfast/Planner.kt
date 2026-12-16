package com.cometconnectfast

import kotlin.math.hypot

/** Pure logic (no Android classes) so it can be unit-checked on a JVM. */

data class Pt(val x: Float, val y: Float)

/** Maps the game's board (fractions 0..1 of its viewport) to physical screen pixels. */
data class BoardMap(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun px(u: Pt): Pt = Pt(left + u.x * width, top + u.y * height)

    companion object {
        fun fullScreen(w: Int, h: Int) = BoardMap(0f, 0f, w.toFloat(), h.toFloat())

        /** Two taps on two known planets -> linear map per axis. Needs distinct x and y fractions. */
        fun fit(u1: Pt, p1: Pt, u2: Pt, p2: Pt): BoardMap? {
            val dux = u2.x - u1.x
            val duy = u2.y - u1.y
            if (kotlin.math.abs(dux) < 0.05f || kotlin.math.abs(duy) < 0.05f) return null
            val w = (p2.x - p1.x) / dux
            val h = (p2.y - p1.y) / duy
            if (w <= 0f || h <= 0f) return null
            return BoardMap(p1.x - u1.x * w, p1.y - u1.y * h, w, h)
        }
    }
}

class Level(
    val index: Int,
    val name: String,
    val recenter: Boolean,
    val colors: Int,
    val nodes: Map<String, Pt>,
    val strokes: List<List<String>>,
    val waits: List<Int>,
    /** color mode only: ("sel","0") selects palette swatch 0, ("tap","A") taps planet A */
    val actions: List<Pair<String, String>>,
) {
    val label: String get() = "W${index / 10 + 1}-${index % 10 + 1}  $name"
}

fun pathLength(points: List<Pt>): Float {
    var d = 0f
    for (i in 1 until points.size) d += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
    return d
}

/** Swipe duration: speed is pixels per millisecond (default about 0.9), never below 120 ms. */
fun swipeDurationMs(lengthPx: Float, speedPxPerMs: Float): Long =
    maxOf(120L, (lengthPx / speedPxPerMs).toLong())

/** The two planets farthest apart on both axes (used for the 2-point board calibration). */
fun calibrationPair(nodes: Map<String, Pt>): Pair<String, String>? {
    var best: Pair<String, String>? = null
    var bestScore = 0f
    val ids = nodes.keys.toList()
    for (i in ids.indices) for (j in i + 1 until ids.size) {
        val a = nodes.getValue(ids[i]); val b = nodes.getValue(ids[j])
        val s = minOf(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y))
        if (s > bestScore) { bestScore = s; best = ids[i] to ids[j] }
    }
    return if (bestScore >= 0.05f) best else null
}
