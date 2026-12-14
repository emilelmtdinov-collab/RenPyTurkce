package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import android.net.Uri
import android.provider.DocumentsContract
import java.util.zip.ZipInputStream
import java.io.ByteArrayOutputStream

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private var selectedUri: Uri? = null
    private var selectedType = ""

    private val blue = Color.rgb(33, 100, 220)
    private val bg = Color.rgb(20, 22, 32)

    private data class RpyFile(
        val name: String,
        val text: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createInterface()
    }

    private fun createBlueButton(
        text: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(20, 20, 20, 20)
            setBackgroundColor(blue)
            isClickable = true
            isFocusable = true

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 8, 0, 8)
            }

            setOnClickListener { action() }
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

        val heading = TextView(this).apply {
            text = "Əməliyyat məlumatları"
            textSize = 19f
            setTextColor(Color.WHITE)
            setPadding(5, 25, 5, 10)
        }

        content.addView(heading)

        statusText = TextView(this).apply {
            text = "RenPy layihəsi seçilməyib."
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(15, 20, 15, 20)
            setBackgroundColor(Color.rgb(40, 43, 55))
            minHeight = 150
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

        if (resultCode != RESULT_OK || data?.data == null) return

        val uri = data.data!!
        selectedUri = uri

        selectedType = when (requestCode) {
            100 -> "Qovluq"
            101 -> "ZIP"
            102 -> "APK"
            else -> "Naməlum"
        }

        try {
            contentResolver.takePersistableUriPermission(
                uri,
                data.flags and (
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            )
        } catch (_: Exception) {
        }

        statusText.text = "$selectedType uğurla seçildi."
    }

    private fun analyzeProject() {
        val uri = selectedUri

        if (uri == null) {
            statusText.text = "Əvvəlcə layihə seç."
            return
        }

        statusText.text = "Analiz aparılır..."

        Thread {
            try {
                val files = when (selectedType) {
                    "ZIP" -> scanZip(uri)
                    "Qovluq" -> scanFolder(uri)
                    "APK" -> emptyList()
                    else -> emptyList()
                }

                runOnUiThread {
                    if (selectedType == "APK") {
                        statusText.text =
                            "APK analizi hələ əlavə edilməyib.\n" +
                            "Hazırda ZIP və qovluq analizi işləyir."
                    } else {
                        showResults(files)
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text =
                        "Analiz xətası:\n${e.message}"
                }
            }
        }.start()
    }

    private fun scanZip(uri: Uri): List<RpyFile> {
        val results = mutableListOf<RpyFile>()

        val input = contentResolver.openInputStream(uri)
            ?: throw Exception("ZIP faylı açıla bilmədi.")

        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry

            while (entry != null) {
                if (!entry.isDirectory &&
                    entry.name.endsWith(".rpy", true)
                ) {
                    val bytes = readLimited(zip, 2_000_000)

                    results.add(
                        RpyFile(
                            entry.name,
                            String(bytes, Charsets.UTF_8)
                        )
                    )
                }

                zip.closeEntry()
                entry = zip.nextEntry

                if (results.size >= 200) break
            }
        }

        return results
    }

    private fun scanFolder(uri: Uri): List<RpyFile> {
        val results = mutableListOf<RpyFile>()
        val rootId = DocumentsContract.getTreeDocumentId(uri)

        scanDirectory(uri, rootId, results, 0)

        return results
    }

    private fun scanDirectory(
        treeUri: Uri,
        documentId: String,
        results: MutableList<RpyFile>,
        depth: Int
    ) {
        if (depth > 15 || results.size >= 200) return

        val childrenUri =
            DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                documentId
            )

        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        contentResolver.query(
            childrenUri,
            columns,
            null,
            null,
            null
        )?.use { cursor ->

            val idIndex = cursor.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID
            )

            val nameIndex = cursor.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )

            val typeIndex = cursor.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )

            while (cursor.moveToNext() && results.size < 200) {
                val id = cursor.getString(idIndex)
                val name = cursor.getString(nameIndex)
                val mime = cursor.getString(typeIndex)

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    scanDirectory(
                        treeUri,
                        id,
                        results,
                        depth + 1
                    )
                } else if (name.endsWith(".rpy", true)) {

                    val fileUri =
                        DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            id
                        )

                    val stream = contentResolver.openInputStream(fileUri)

                    if (stream != null) {
                        stream.use {
                            results.add(
                                RpyFile(
                                    name,
                                    String(
                                        readLimited(it, 2_000_000),
                                        Charsets.UTF_8
                                    )
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun readLimited(
        input: java.io.InputStream,
        limit: Int
    ): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0

        while (true) {
            val count = input.read(buffer)
            if (count == -1) break

            total += count
            if (total > limit) {
                throw Exception("Fayl 2 MB limitini keçir.")
            }

            output.write(buffer, 0, count)
        }

        return output.toByteArray()
    }

    private fun extractDialogue(text: String): List<String> {
        val result = mutableListOf<String>()

        val regex = Regex(
            """^\s*(?:[A-Za-z_][A-Za-z0-9_]*\s+)?["'](.+?)["']\s*(?:#.*)?$"""
        )

        for (line in text.lines()) {
            val match = regex.find(line)

            if (match != null) {
                val dialogue = match.groupValues[1].trim()

                if (dialogue.isNotEmpty() &&
                    !dialogue.startsWith("{")
                ) {
                    result.add(dialogue)
                }
            }
        }

        return result
    }

    private fun showResults(files: List<RpyFile>) {
        val dialogues = files.flatMap {
            extractDialogue(it.text)
        }

        val preview = dialogues.take(12).mapIndexed { index, text ->
            "${index + 1}. $text"
        }.joinToString("\n\n")

        statusText.text = buildString {
            append("ANALİZ TAMAMLANDI\n\n")
            append("Tapılan .rpy faylları: ${files.size}\n")
            append("Tapılan mətnlər: ${dialogues.size}\n\n")

            append("MƏTN NÜMUNƏLƏRİ:\n\n")

            if (preview.isEmpty()) {
                append("Tərcüməyə uyğun mətn tapılmadı.")
            } else {
                append(preview)
            }

            if (dialogues.size > 12) {
                append("\n\nDaha ${dialogues.size - 12} mətn tapıldı.")
            }
        }
    }

    private fun startTranslation() {
        if (selectedUri == null) {
            statusText.text = "Əvvəlcə layihə seç."
            return
        }

        statusText.text =
            "Layihə seçilib.\n\n" +
            "Növbəti mərhələdə türk dili tərcümə " +
            "mühərrikini əlavə edəcəyik."
    }
}
