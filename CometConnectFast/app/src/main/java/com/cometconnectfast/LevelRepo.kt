package com.cometconnectfast

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Loads assets/levels.json (generated and rule-verified by tools/export_levels.py). */
class LevelRepo private constructor(private val modes: Map<String, List<Level>>) {
    fun count(mode: String): Int = modes[mode]?.size ?: 0
    fun level(mode: String, index: Int): Level? = modes[mode]?.getOrNull(index)

    companion object {
        val MODES = listOf("connect", "dots", "color")

        fun load(ctx: Context): LevelRepo {
            val text = ctx.assets.open("levels.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text).getJSONObject("modes")
            val out = HashMap<String, List<Level>>()
            for (mode in MODES) {
                val arr = root.getJSONArray(mode)
                out[mode] = (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
            }
            return LevelRepo(out)
        }

        private fun parse(o: JSONObject): Level {
            val nodesJson = o.getJSONObject("nodes")
            val nodes = HashMap<String, Pt>()
            for (k in nodesJson.keys()) {
                val p = nodesJson.getJSONArray(k)
                nodes[k] = Pt(p.getDouble(0).toFloat(), p.getDouble(1).toFloat())
            }
            val strokes = ArrayList<List<String>>()
            o.optJSONArray("strokes")?.let { a ->
                for (i in 0 until a.length()) strokes.add(strings(a.getJSONArray(i)))
            }
            val waits = ArrayList<Int>()
            o.optJSONArray("wait")?.let { a -> for (i in 0 until a.length()) waits.add(a.getInt(i)) }
            val actions = ArrayList<Pair<String, String>>()
            o.optJSONArray("actions")?.let { a ->
                for (i in 0 until a.length()) {
                    val p = a.getJSONArray(i)
                    actions.add(p.getString(0) to p.get(1).toString())
                }
            }
            return Level(
                index = o.getInt("i"), name = o.getString("name"),
                recenter = o.optBoolean("recenter", false), colors = o.optInt("colors", 0),
                nodes = nodes, strokes = strokes, waits = waits, actions = actions,
            )
        }

        private fun strings(a: JSONArray): List<String> = (0 until a.length()).map { a.getString(it) }
    }
}
