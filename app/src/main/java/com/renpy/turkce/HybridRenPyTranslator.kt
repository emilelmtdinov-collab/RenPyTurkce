
package com.renpy.turkce

import android.util.Log
import com.chaquo.python.Python
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HybridTranslationResult(
    val total: Int,
    val completed: Int,
    val aiTranslated: Int,
    val offlineTranslated: Int,
    val failed: Int,
    val outputPath: String
)

class HybridRenPyTranslator(
    private val batchSize: Int = 5
) {

    init {
        require(batchSize in listOf(5, 10, 15, 25)) {
            "Sorğu ölçüsü 5, 10, 15 və ya 25 olmalıdır."
        }
    }

    private val placeholderRegex = Regex(
        """(\[[^\]\r\n]*\]|\{[^{}\r\n]*\}|%\([^)]+\)[a-zA-Z]|%[sdif]|%%)"""
    )

    private var offlineTranslator: OfflineRenPyTranslator? = null
    private var offlineModelReady = false

    private fun cacheKey(item: JSONObject): String {
        return listOf(
            item.optString("file", ""),
            item.optString("line", ""),
            item.optString("original", "")
        ).joinToString("|")
    }

    private fun placeholders(text: String): List<String> {
        return placeholderRegex.findAll(text)
            .map { it.value }
            .toList()
    }

    private fun isValidTranslation(
        original: String,
        translated: String
    ): Boolean {

        if (translated.isBlank()) return false

        if (placeholders(original) != placeholders(translated)) {
            return false
        }

        return true
    }

    private fun saveJson(
        root: JSONObject,
        outputFile: File
    ) {

        outputFile.parentFile?.mkdirs()

        val tempFile = File(
            outputFile.parentFile,
            outputFile.name + ".tmp"
        )

        tempFile.writeText(
            root.toString(2),
            Charsets.UTF_8
        )

        if (outputFile.exists()) {
            outputFile.delete()
        }

        if (!tempFile.renameTo(outputFile)) {
            tempFile.copyTo(outputFile, overwrite = true)
            tempFile.delete()
        }
    }

    private fun loadPrevious(
        outputFile: File
    ): HashMap<String, String> {

        val result = HashMap<String, String>()

        if (!outputFile.exists()) return result

        try {

            val root = JSONObject(
                outputFile.readText(Charsets.UTF_8)
            )

            val array = root.optJSONArray("translations")
                ?: return result

            for (i in 0 until array.length()) {

                val item = array.optJSONObject(i)
                    ?: continue

                val translated = item.optString(
                    "translated",
                    ""
                )

                if (translated.isNotBlank()) {
                    result[cacheKey(item)] = translated
                }
            }

        } catch (_: Exception) {
            result.clear()
        }

        return result
    }

    private suspend fun offlineTranslate(
        text: String
    ): String {

        if (offlineTranslator == null) {
            offlineTranslator = OfflineRenPyTranslator()
        }

        if (!offlineModelReady) {
            offlineTranslator!!.downloadModel()
            offlineModelReady = true
        }

        return offlineTranslator!!.translateText(text)
    }

    private fun callGemini(
        apiKey: String,
        batch: JSONArray
    ): JSONObject {

        val python = Python.getInstance()

        val module = python.getModule(
            "gemini_translator"
        )

        val response = module.callAttr(
            "translate_batch_json",
            apiKey,
            batch.toString()
        ).toString()

        return JSONObject(response)
    }

    private fun callReviewer(
        apiKey: String,
        batch: JSONArray
    ): JSONArray {

        val python = Python.getInstance()

        val module = python.getModule(
            "translation_reviewer"
        )

        val response = module.callAttr(
            "review_batch_json",
            apiKey,
            batch.toString()
        ).toString()

        return JSONArray(response)
    }

    private fun reviewTranslations(
        apiKey: String,
        items: List<JSONObject>
    ) {

        if (apiKey.isBlank() || items.isEmpty()) return

        try {

            val reviewRequest = JSONArray()

            for (item in items) {

                val translated = item.optString(
                    "translated",
                    ""
                )

                if (translated.isBlank()) continue

                reviewRequest.put(
                    JSONObject().apply {

                        put("id", item.opt("id"))

                        put(
                            "speaker",
                            item.optString("speaker", "")
                        )

                        put(
                            "type",
                            item.optString("type", "")
                        )

                        put(
                            "original",
                            item.optString("original", "")
                        )

                        put("translated", translated)
                    }
                )
            }

            if (reviewRequest.length() == 0) return

            val reviewed = callReviewer(
                apiKey,
                reviewRequest
            )

            val corrected = HashMap<String, String>()

            for (i in 0 until reviewed.length()) {

                val result = reviewed.optJSONObject(i)
                    ?: continue

                val id = result.optString("id", "")

                val text = result.optString(
                    "translated",
                    ""
                )

                if (id.isNotBlank() && text.isNotBlank()) {
                    corrected[id] = text
                }
            }

            for (item in items) {

                val id = item.optString("id", "")

                val correctedText = corrected[id]
                    ?: continue

                val original = item.optString(
                    "original",
                    ""
                )

                if (
                    isValidTranslation(
                        original,
                        correctedText
                    )
                ) {

                    item.put(
                        "translated",
                        correctedText
                    )
                }
            }

        } catch (e: CancellationException) {

            throw e

        } catch (e: Exception) {

            Log.e(
                "GeminiReviewer",
                "Tərcümə yoxlaması uğursuz oldu",
                e
            )
        }
    }

    suspend fun translateJson(
        apiKey: String,
        inputFile: File,
        outputFile: File,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): HybridTranslationResult {

        return withContext(Dispatchers.IO) {

            require(inputFile.exists()) {
                "Mənbə JSON tapılmadı."
            }

            val root = JSONObject(
                inputFile.readText(Charsets.UTF_8)
            )

            val items = root.optJSONArray("translations")
                ?: JSONArray()

            val total = items.length()

            val previous = loadPrevious(outputFile)

            var completed = 0
            var aiCount = 0
            var offlineCount = 0
            var failedCount = 0

            val pending = mutableListOf<JSONObject>()

            // Əvvəlki tərcümələri yoxla
            for (i in 0 until total) {

                val item = items.optJSONObject(i)
                    ?: continue

                val original = item.optString(
                    "original",
                    ""
                )

                val oldTranslation = previous[cacheKey(item)]

                if (
                    oldTranslation != null &&
                    isValidTranslation(original, oldTranslation)
                ) {

                    item.put("translated", oldTranslation)
                    item.remove("error")

                    completed++

                } else if (original.isBlank()) {

                    item.put("translated", "")
                    completed++

                } else {

                    item.put("translated", "")
                    pending.add(item)
                }
            }

            withContext(Dispatchers.Main) {
                onProgress(completed, total)
            }

            val pythonReady = apiKey.isNotBlank()

            var position = 0

            while (position < pending.size) {

                val end = minOf(
                    position + batchSize,
                    pending.size
                )

                val batchItems = pending.subList(
                    position,
                    end
                )

                val requestArray = JSONArray()

                for (item in batchItems) {

                    val id = item.optString("id", "")

                    val originalIndex = findOriginalIndex(
                        items,
                        id
                    )

                    val before = if (originalIndex > 0) {

                        items.optJSONObject(originalIndex - 1)
                            ?.optString("original", "") ?: ""

                    } else {
                        ""
                    }

                    val after = if (
                        originalIndex >= 0 &&
                        originalIndex + 1 < items.length()
                    ) {

                        items.optJSONObject(originalIndex + 1)
                            ?.optString("original", "") ?: ""

                    } else {
                        ""
                    }

                    requestArray.put(
                        JSONObject().apply {

                            put("id", item.opt("id"))

                            put(
                                "original",
                                item.optString("original")
                            )

                            put(
                                "speaker",
                                item.optString("speaker", "")
                            )

                            put(
                                "type",
                                item.optString("type", "dialogue")
                            )

                            put("context_before", before)
                            put("context_after", after)
                        }
                    )
                }

                val aiResults = HashMap<String, String>()

                // Gemini AI tərcüməsi
                if (pythonReady) {

                    try {

                        val response = callGemini(
                            apiKey,
                            requestArray
                        )

                        val responseItems = response.optJSONArray(
                            "translations"
                        ) ?: throw Exception(
                            "Gemini cavabında translations siyahısı yoxdur."
                        )

                        for (i in 0 until responseItems.length()) {

                            val resultItem = responseItems.optJSONObject(i)
                                ?: continue

                            val id = resultItem.optString("id", "")

                            val translated = resultItem.optString(
                                "translated",
                                ""
                            )

                            if (id.isNotBlank()) {
                                aiResults[id] = translated
                            }
                        }

                        if (aiResults.isEmpty()) {
                            throw Exception(
                                "Gemini boş tərcümə siyahısı qaytardı."
                            )
                        }

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        Log.e(
                            "GeminiTranslator",
                            "Gemini sorğusu uğursuz oldu",
                            e
                        )

                        throw Exception(
                            "GEMINI API XƏTASI: ${e.message}",
                            e
                        )
                    }
                }

                // İlkin tərcümə
                for (item in batchItems) {

                    val id = item.optString("id", "")

                    val original = item.optString(
                        "original",
                        ""
                    )

                    val aiText = aiResults[id]

                    try {

                        val translated: String

                        if (
                            aiText != null &&
                            isValidTranslation(original, aiText)
                        ) {

                            translated = aiText
                            aiCount++

                        } else {

                            translated = offlineTranslate(original)

                            if (
                                !isValidTranslation(
                                    original,
                                    translated
                                )
                            ) {

                                throw Exception(
                                    "Offline tərcümə placeholder yoxlamasından keçmədi."
                                )
                            }

                            offlineCount++
                        }

                        item.put("translated", translated)
                        item.remove("error")

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        item.put(
                            "error",
                            e.message ?: "Tərcümə xətası"
                        )

                        failedCount++
                    }

                    completed++

                    saveJson(root, outputFile)

                    withContext(Dispatchers.Main) {
                        onProgress(completed, total)
                    }
                }

                // Avtomatik keyfiyyət yoxlaması
                if (pythonReady) {

                    val successfulItems = batchItems.filter {
                        it.optString(
                            "translated",
                            ""
                        ).isNotBlank()
                    }

                    reviewTranslations(
                        apiKey,
                        successfulItems
                    )

                    saveJson(root, outputFile)
                }

                position = end
            }

            saveJson(root, outputFile)

            HybridTranslationResult(
                total = total,
                completed = completed,
                aiTranslated = aiCount,
                offlineTranslated = offlineCount,
                failed = failedCount,
                outputPath = outputFile.absolutePath
            )
        }
    }

    private fun findOriginalIndex(
        items: JSONArray,
        id: String
    ): Int {

        for (i in 0 until items.length()) {

            val item = items.optJSONObject(i)
                ?: continue

            if (item.optString("id", "") == id) {
                return i
            }
        }

        return -1
    }

    fun close() {

        try {
            offlineTranslator?.close()
        } catch (_: Exception) {
        }

        offlineTranslator = null
        offlineModelReady = false
    }
}
