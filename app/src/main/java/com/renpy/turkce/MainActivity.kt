
package com.renpy.turkce

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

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

    private data class Analysis(
        val files: MutableList<String> = mutableListOf(),
        val counts: MutableMap<String, Int> = mutableMapOf(),
        val readable: MutableList<RpyFile> = mutableListOf(),
        var unreadable: Int = 0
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
            selectFile(101, "application/zip")
        })

        content.addView(createBlueButton("APK faylı seç") {
            selectFile(
                102,
                "application/vnd.android.package-archive"
            )
        })

        content.addView(createBlueButton("Layihəni analiz et") {
            analyzeProject()
        })

        content.addView(createBlueButton("Tərcüməyə başla") {
            statusText.text =
                "Tərcümə mühərriki növbəti mərhələdə əlavə ediləcək."
        })

        content.addView(createBlueButton("Təmizlə") {
            selectedUri = null
            selectedType = ""
            statusText.text = "Məlumatlar təmizləndi."
        })

        content.addView(TextView(this).apply {
            text = "Əməliyyat məlumatları"
            textSize = 19f
            setTextColor(Color.WHITE)
            setPadding(5, 25, 5, 10)
        })

        statusText = TextView(this).apply {
            text = "RenPy layihəsi seçilməyib."
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(15, 20, 15, 20)
            setBackgroundColor(Color.rgb(40, 43, 55))
            minHeight = 180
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
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),
            100
        )
    }

    private fun selectFile(request: Int, mime: String) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
        }

        startActivityForResult(intent, request)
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
            else -> ""
        }

        try {
            contentResolver.takePersistableUriPermission(
                uri,
                data.flags and
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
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

        val type = selectedType

        statusText.text = "Analiz aparılır..."

        Thread {
            try {
                val result = when (type) {
                    "APK", "ZIP" -> scanArchive(uri)
                    "Qovluq" -> scanFolder(uri)
                    else -> Analysis()
                }

                runOnUiThread {
                    showResults(result)
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text =
                        "Analiz xətası:\n${e.message}"
                }
            }
        }.start()
    }

    private fun getExtension(name: String): String {
        return name.substringAfterLast(
            ".",
            "digər"
        ).lowercase()
    }

    private fun registerFile(
        result: Analysis,
        name: String,
        text: String? = null
    ) {

        result.files.add(name)

        val ext = getExtension(name)

        result.counts[ext] =
            (result.counts[ext] ?: 0) + 1

        if (text != null) {
            result.readable.add(
                RpyFile(name, text)
            )
        } else if (
            ext == "rpy" ||
            ext == "txt"
        ) {
            result.unreadable++
        }
    }

    private fun scanArchive(uri: Uri): Analysis {

        val result = Analysis()

        val input = contentResolver.openInputStream(uri)
            ?: throw Exception("Fayl açıla bilmədi.")

        ZipInputStream(input).use { zip ->

            var entry = zip.nextEntry

            while (entry != null && result.files.size < 2000) {

                if (!entry.isDirectory) {

                    val name = entry.name

                    val ext = getExtension(name)

                    if (ext == "rpy" || ext == "txt") {

                        val bytes = readLimited(zip, 2_000_000)

                        val text = bytes?.let {
                            String(it, Charsets.UTF_8)
                        }

                        registerFile(result, name, text)

                    } else {
                        registerFile(result, name)
                    }
                }

                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        return result
    }

    private fun scanFolder(uri: Uri): Analysis {

        val result = Analysis()

        val rootId =
            DocumentsContract.getTreeDocumentId(uri)

        scanDirectory(uri, rootId, result, 0)

        return result
    }

    private fun scanDirectory(
        treeUri: Uri,
        documentId: String,
        result: Analysis,
        depth: Int
    ) {

        if (depth > 15 || result.files.size >= 2000) return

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

            while (
                cursor.moveToNext() &&
                result.files.size < 2000
            ) {

                val id = cursor.getString(0)
                val name = cursor.getString(1)
                val mime = cursor.getString(2)

                if (
                    mime ==
                    DocumentsContract.Document.MIME_TYPE_DIR
                ) {

                    scanDirectory(
                        treeUri,
                        id,
                        result,
                        depth + 1
                    )

                } else {

                    val ext = getExtension(name)

                    if (ext == "rpy" || ext == "txt") {

                        val fileUri =
                            DocumentsContract.buildDocumentUriUsingTree(
                                treeUri,
                                id
                            )

                        val text = try {
                            contentResolver
                                .openInputStream(fileUri)
                                ?.use {
                                    readLimited(it, 2_000_000)
                                        ?.let { bytes ->
                                            String(
                                                bytes,
                                                Charsets.UTF_8
                                            )
                                        }
                                }
                        } catch (_: Exception) {
                            null
                        }

                        registerFile(result, name, text)

                    } else {
                        registerFile(result, name)
                    }
                }
            }
        }
    }

    private fun readLimited(
        input: java.io.InputStream,
        limit: Int
    ): ByteArray? {

        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0

        while (true) {

            val count = input.read(buffer)

            if (count == -1) break

            total += count

            if (total > limit) {
                return null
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

                val dialogue =
                    match.groupValues[1].trim()

                if (
                    dialogue.isNotEmpty() &&
                    !dialogue.startsWith("{")
                ) {
                    result.add(dialogue)
                }
            }
        }

        return result
    }

    private fun showResults(result: Analysis) {

        val dialogues = result.readable.flatMap {
            extractDialogue(it.text)
        }

        val output = StringBuilder()

        output.append("ANALİZ TAMAMLANDI\n\n")

        output.append("ÜMUMİ FAYL SAYI: ")
        output.append(result.files.size)
        output.append("\n")

        output.append("OXUNA BİLƏN MƏTN FAYLLARI: ")
        output.append(result.readable.size)
        output.append("\n")

        output.append("OXUNA BİLMƏYƏN MƏTN FAYLLARI: ")
        output.append(result.unreadable)
        output.append("\n\n")

        output.append("FAYL FORMATLARI:\n")

        val important = listOf(
            "rpy", "rpyc", "rpa", "txt",
            "json", "xml", "so", "dex",
            "png", "jpg", "webp"
        )

        for (ext in important) {
            val count = result.counts[ext] ?: 0

            if (count > 0) {
                output.append("$ext: $count\n")
            }
        }

        output.append("\nDİGƏR FORMATLAR:\n")

        for ((ext, count) in result.counts) {
            if (ext !in important) {
                output.append("$ext: $count\n")
            }
        }

        output.append("\nFAYLLARIN SİYAHISI:\n\n")

        for ((index, name) in result.files.take(80).withIndex()) {
            output.append("${index + 1}. $name\n")
        }

        if (result.files.size > 80) {
            output.append(
                "\nDaha ${result.files.size - 80} fayl var.\n"
            )
        }

        output.append("\nTAPILAN DİALOQLAR: ")
        output.append(dialogues.size)

        output.append("\n\nMƏTN NÜMUNƏLƏRİ:\n\n")

        if (dialogues.isEmpty()) {
            output.append(
                "Açıq dialoq tapılmadı.\n"
            )
        } else {
            for ((index, dialogue) in
                dialogues.take(20).withIndex()
            ) {
                output.append("${index + 1}. $dialogue\n\n")
            }
        }

        output.append(
            "\nQEYD: RPA və RPYC faylları hələ açılmır. " +
            "Onlar yalnız aşkarlanır və sayılır."
        )

        statusText.text = output.toString()
    }
}
