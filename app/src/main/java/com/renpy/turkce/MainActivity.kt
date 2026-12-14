package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import android.net.Uri
import android.provider.OpenableColumns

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
            showMessage("Əvvəlcə oyun faylı seçilməlidir.")
        }

        addButton(root, "🌐 Onlayn tərcümə") {
            showMessage("Onlayn tərcümə modulu hazırlanır.")
        }

        addButton(root, "📴 Oflayn tərcümə") {
            showMessage("Oflayn tərcümə modulu hazırlanır.")
        }

        status = TextView(this).apply {
            text = "Hələ heç bir oyun seçilməyib."
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(5, 30, 5, 20)
        }

        root.addView(status)

        val footer = TextView(this).apply {
            text = "RenPy Türkçe Pro • Version 1.0"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 20)
        }

        root.addView(footer)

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

    private fun pickFile(type: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = "*/*"

            if (type == PICK_ZIP) {
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf(
                        "application/zip",
                        "application/x-zip-compressed"
                    )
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
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, PICK_FOLDER)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data?.data == null) {
            return
        }

        val uri = data.data!!

        when (requestCode) {
            PICK_ZIP -> {
                showSelectedFile(uri, "ZIP")
            }

            PICK_APK -> {
                showSelectedFile(uri, "APK")
            }

            PICK_FOLDER -> {
                try {
                    val flags = data.flags and
                        (Intent.FLAG_GRANT_READ_URI_PERMISSION or
                         Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

                    contentResolver.takePersistableUriPermission(
                        uri,
                        flags
                    )
                } catch (_: Exception) {
                }

                status.text = "Qovluq seçildi:\n$uri"
                showMessage("Oyun qovluğu seçildi!")
            }
        }
    }

    private fun showSelectedFile(uri: Uri, type: String) {
        var name = "Naməlum fayl"

        try {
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

                    if (index >= 0) {
                        name = cursor.getString(index)
                    }
                }
            }
        } catch (_: Exception) {
        }

        status.text = "$type faylı seçildi:\n$name"
        showMessage("$type faylı uğurla seçildi!")
    }

    private fun showMessage(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }
}
