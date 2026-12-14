
package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.net.Uri

class MainActivity : Activity() {

    private lateinit var statusText: TextView

    private var selectedUri: Uri? = null
    private var selectedType = ""

    private val bg = Color.rgb(20, 22, 32)
    private val accent = Color.rgb(33, 100, 220)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createInterface()
    }

    private fun createBlueButton(
        text: String,
        onClick: () -> Unit
    ): TextView {

        return TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(20, 20, 20, 20)

            setBackgroundColor(accent)

            isClickable = true
            isFocusable = true

            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )

            params.setMargins(0, 8, 0, 8)
            layoutParams = params

            setOnClickListener {
                onClick()
            }
        }
    }

    private fun createInterface() {

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = TextView(this).apply {
            text = "RenPy Türkçe Pro"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(10, 20, 10, 25)
        }

        content.addView(title)

        content.addView(createBlueButton("Qovluq seç") {
            selectFolder()
        })

        content.addView(createBlueButton("ZIP faylı seç") {
            selectZip()
        })

        content.addView(createBlueButton("APK faylı seç") {
            selectApk()
        })

        content.addView(createBlueButton("Layihəni analiz et") {
            analyzeProject()
        })

        content.addView(createBlueButton("Tərcüməyə başla") {
            startTranslation()
        })

        content.addView(createBlueButton("Təmizlə") {
            selectedUri = null
            selectedType = ""
            statusText.text = "Məlumatlar təmizləndi."
        })

        val statusTitle = TextView(this).apply {
            text = "Əməliyyat məlumatları"
            textSize = 19f
            setTextColor(Color.WHITE)
            setPadding(5, 25, 5, 10)
        }

        content.addView(statusTitle)

        statusText = TextView(this).apply {
            text = "RenPy layihəsi seçilməyib."
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(15, 20, 15, 20)
            setBackgroundColor(Color.rgb(40, 43, 55))
            minHeight = 120
            gravity = Gravity.TOP
        }

        content.addView(statusText)

        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)
    }

    private fun selectFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, 100)
    }

    private fun selectZip() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
        }
        startActivityForResult(intent, 101)
    }

    private fun selectApk() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.android.package-archive"
        }
        startActivityForResult(intent, 102)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode == RESULT_OK && data?.data != null) {

            selectedUri = data.data

            selectedType = when (requestCode) {
                100 -> "Qovluq"
                101 -> "ZIP"
                102 -> "APK"
                else -> "Naməlum"
            }

            if (requestCode == 100) {
                try {
                    contentResolver.takePersistableUriPermission(
                        data.data!!,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    // İcazə alınmasa da seçilmiş URI saxlanılır.
                }
            }

            statusText.text =
                "$selectedType uğurla seçildi.\n\nURI:\n$selectedUri"
        }
    }

    private fun analyzeProject() {
        if (selectedUri == null) {
            statusText.text = "Əvvəlcə qovluq, ZIP və ya APK seç."
            return
        }

        statusText.text =
            "Seçilmiş fayl: $selectedType\n\n" +
            "Layihə seçildi. Tam analiz modulu hələ hazırlanmalıdır."
    }

    private fun startTranslation() {
        if (selectedUri == null) {
            statusText.text = "Əvvəlcə tərcümə ediləcək layihəni seç."
            return
        }

        statusText.text =
            "Tərcümə modulu hələ hazırlanır.\n\n" +
            "Seçilmiş layihə: $selectedType"
    }
}
