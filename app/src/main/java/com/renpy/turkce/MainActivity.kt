package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {

    private val bg = Color.rgb(20, 22, 32)
    private val accent = Color.rgb(65, 95, 190)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 35, 24, 30)
            setBackgroundColor(bg)
        }

        val title = TextView(this).apply {
            text = "RenPy Türkçe Pro"
            textSize = 27f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Ren'Py Game Translator"
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        root.addView(title)
        root.addView(subtitle)

        addButton(root, "📁 Oyun qovluğu seç")
        addButton(root, "📦 ZIP faylı seç")
        addButton(root, "📱 APK faylı seç")
        addButton(root, "🔍 RPY fayllarını analiz et")
        addButton(root, "🌐 Onlayn tərcümə")
        addButton(root, "📴 Oflayn tərcümə")

        val footer = TextView(this).apply {
            text = "RenPy Türkçe Pro • Version 1.0"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 35, 0, 20)
        }

        root.addView(footer)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(root)
        }

        setContentView(scroll)
    }

    private fun addButton(root: LinearLayout, label: String) {
        val button = Button(this).apply {
            text = label
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(accent)
        }

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            60
        )

        params.setMargins(0, 15, 0, 0)
        root.addView(button, params)
    }
}
