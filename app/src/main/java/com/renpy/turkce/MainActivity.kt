package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import android.view.ViewGroup

class MainActivity : Activity() {

    private val bg = Color.rgb(20, 22, 32)
    private val accent = Color.rgb(90, 120, 230)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 35, 24, 24)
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

        addButton(root, "📁 Oyun qovluğu seç") {
            Toast.makeText(this, "Qovluq seçimi hazırlanacaq", Toast.LENGTH_SHORT).show()
        }

        addButton(root, "📦 ZIP faylı seç") {
            Toast.makeText(this, "ZIP seçimi hazırlanacaq", Toast.LENGTH_SHORT).show()
        }

        addButton(root, "📱 APK faylı seç") {
            Toast.makeText(this, "APK seçimi hazırlanacaq", Toast.LENGTH_SHORT).show()
        }

        addButton(root, "🔍 RPY fayllarını analiz et") {
            Toast.makeText(this, "Analiz modulu hazırlanacaq", Toast.LENGTH_SHORT).show()
        }

        addButton(root, "🌐 Onlayn tərcümə") {
            Toast.makeText(this, "Onlayn tərcümə modulu hazırlanacaq", Toast.LENGTH_SHORT).show()
        }

        addButton(root, "📴 Oflayn tərcümə") {
            Toast.makeText(this, "Oflayn model hazırlanacaq", Toast.LENGTH_SHORT).show()
        }

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun addButton(
        root: LinearLayout,
        text: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(accent)
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            60
        )
        params.setMargins(0, 15, 0, 0)
        root.addView(button, params)
    }
}
