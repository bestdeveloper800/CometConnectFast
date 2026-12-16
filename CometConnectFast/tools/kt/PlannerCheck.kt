import com.cometconnectfast.*
fun check(c: Boolean, m: String) { if (!c) { println("FAIL: $m"); System.exit(1) } else println("ok: $m") }
fun main() {
    val m = BoardMap(100f, 20f, 2000f, 1000f)
    val u1 = Pt(0.25f, 0.2f); val u2 = Pt(0.8f, 0.7f)
    val f = BoardMap.fit(u1, m.px(u1), u2, m.px(u2))!!
    check(Math.abs(f.left - 100f) < 0.01 && Math.abs(f.top - 20f) < 0.01 && Math.abs(f.width - 2000f) < 0.01 && Math.abs(f.height - 1000f) < 0.01, "fit recovers the map")
    check(BoardMap.fit(Pt(0.2f, 0.2f), Pt(1f, 1f), Pt(0.21f, 0.7f), Pt(2f, 2f)) == null, "fit rejects near-equal x")
    check(pathLength(listOf(Pt(0f, 0f), Pt(3f, 4f), Pt(3f, 10f))) == 11f, "pathLength")
    check(swipeDurationMs(900f, 0.9f) == 1000L && swipeDurationMs(1f, 0.9f) == 120L, "swipeDurationMs")
    val pair = calibrationPair(mapOf("A" to Pt(0.1f, 0.1f), "B" to Pt(0.9f, 0.2f), "C" to Pt(0.5f, 0.8f)))
    check(pair != null && setOf(pair.first, pair.second) == setOf("A", "C"), "calibrationPair picks the widest pair")
    check(calibrationPair(mapOf("A" to Pt(0.5f, 0.1f), "B" to Pt(0.5f, 0.9f))) == null, "calibrationPair rejects vertical line")
}
