package com.cometconnectfast

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        col.addView(TextView(this).apply { text = "Comet Connect Fast"; textSize = 24f; gravity = Gravity.CENTER })
        col.addView(TextView(this).apply {
            textSize = 14f
            text = "\n1. Tap 'Enable accessibility service' and turn on 'Comet Connect Fast' " +
                "(Android requires this to let the app press the screen for you).\n" +
                "2. Tap 'Open Comet Connect'. The floating panel appears over the game.\n" +
                "3. Pick a mode and level in the panel, then 'Solve level' or 'Solve all from here'.\n" +
                "4. First run: use 'Preview dots' to check that the red dots sit on the planets; if not, use Calibrate > Board.\n"
        })
        col.addView(Button(this).apply {
            text = "Enable accessibility service"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        col.addView(Button(this).apply {
            text = "Open Comet Connect"
            setOnClickListener {
                val i = packageManager.getLaunchIntentForPackage(FastService.GAME_PKG)
                if (i == null) Toast.makeText(this@MainActivity, "Comet Connect is not installed.", Toast.LENGTH_LONG).show()
                else { FastService.showPanel(); startActivity(i) }
            }
        })
        col.addView(Button(this).apply {
            text = "Show panel"
            setOnClickListener {
                if (FastService.instance == null) Toast.makeText(this@MainActivity, "Enable the accessibility service first.", Toast.LENGTH_LONG).show()
                else FastService.showPanel()
            }
        })
        setContentView(ScrollView(this).apply { addView(col) })
    }
}
