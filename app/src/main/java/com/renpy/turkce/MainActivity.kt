package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.drawable.GradientDrawable

class MainActivity : Activity() {

    private val bg = Color.rgb(20, 22, 32)
    private val accent = Color.rgb(65, 95, 190)

    private lateinit var status: TextView

    companion object {
        private const val PICK_ZIP = 101
        private const val PICK_APK = 102
        private const val PICK_FOLDER = 103
    }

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
            setTypeface(null, Typeface.BOLD)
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
            pickFolder()
        }

        addButton(root, "📦 ZIP faylı seç") {
            pickFile(PICK_ZIP)
        }

        addButton(root, "📱 APK faylı seç") {
            pickFile(PICK_APK)
        }

        addButton(root, "🔍 RPY fayllarını analiz et") {
            showMessage("Əvvəlcə oyun seç.")
        }

        addButton(root, "🌐 Onlayn tərcümə") {
            showMessage("Onlayn tərcümə hazırlanır.")
        }

        addButton(root, "📴 Oflayn tərcümə") {
            showMessage("Oflayn tərcümə hazırlanır.")
        }

        status = TextView(this).apply {
            text = "Hələ oyun seçilməyib."
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(5, 30, 5, 20)
        }

        root.addView(status)

        root.addView(TextView(this).apply {
            text = "RenPy Türkçe Pro • Version 1.0"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 20)
        })

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(root)
        }

        setContentView(scroll)
    }

    private fun addButton(
        root: LinearLayout,
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 16f
            setTextColor(Color.WHITE)
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(accent)
                cornerRadius = 18f
            }
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            65
        )

        params.setMargins(0, 15, 0, 0)
        root.addView(button, params)
    }

    private fun pickFile(type: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = "*/*"

            if (type == PICK_ZIP) {
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf("application/zip", "application/x-zip-compressed")
                )
            } else {
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf("application/vnd.android.package-archive")
                )
            }
        }

        startActivityForResult(intent, type)
    }

    private fun pickFolder() {
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),
            PICK_FOLDER
        )
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data?.data == null) return

        val uri = data.data!!

        when (requestCode) {
            PICK_ZIP -> showSelectedFile(uri, "ZIP")
            PICK_APK -> showSelectedFile(uri, "APK")
            PICK_FOLDER -> {
                status.text = "Qovluq seçildi:\n$uri"
                showMessage("Qovluq seçildi!")
            }
        }
    }

    private fun showSelectedFile(uri: Uri, type: String) {
        var name = "Naməlum fayl"

        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )
                if (index >= 0) name = cursor.getString(index)
            }
        }

        status.text = "$type faylı seçildi:\n$name"
        showMessage("$type faylı seçildi!")
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
