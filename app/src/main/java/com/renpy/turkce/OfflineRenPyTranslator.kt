
package com.renpy.turkce

import android.util.Log
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class OfflineTranslationResult(
    val total: Int,
    val completed: Int,
    val outputPath: String
)

class OfflineRenPyTranslator {

    private val options = TranslatorOptions.Builder()
        .setSourceLanguage(TranslateLanguage.ENGLISH)
        .setTargetLanguage(TranslateLanguage.TURKISH)
        .build()

    private val translator: Translator =
        Translation.getClient(options)

    suspend fun downloadModel() {
        withContext(Dispatchers.IO) {
            val conditions = DownloadConditions.Builder()
                .build()

            translator.downloadModelIfNeeded(conditions).await()
        }
    }

    // Ren'Py və Python format dəyişənləri
    private val placeholderRegex = Regex(
        """(\[[^\]\r\n]*\]|\{[^{}\r\n]*\}|%\([^)]+\)[a-zA-Z]|%[sdif]|%%)"""
    )

    private fun protectPlaceholders(
        text: String
    ): Pair<String, List<String>> {

        val placeholders = mutableListOf<String>()

        val protectedText = placeholderRegex.replace(text) { match ->

            val token = "ZXQPH${placeholders.size}QXZ"

            placeholders.add(match.value)

            token
        }

        return Pair(protectedText, placeholders)
    }

    private fun restorePlaceholders(
        text: String,
        placeholders: List<String>
    ): String {

        var result = text

        placeholders.forEachIndexed { index, original ->

            val token = "ZXQPH${index}QXZ"

            if (!result.contains(token)) {
                throw IllegalStateException(
                    "Placeholder qorunmadı: $original"
                )
            }

            result = result.replace(token, original)
        }

        return result
    }

    suspend fun translateText(
        original: String
    ): String {

        if (original.isBlank()) return original

        val (protectedText, placeholders) =
            protectPlaceholders(original)

        if (protectedText.isBlank()) return original

        val translated = withContext(Dispatchers.IO) {
            translator.translate(protectedText).await()
        }

        return restorePlaceholders(
            translated,
            placeholders
        )
    }

    suspend fun translateJson(
        inputFile: File,
        outputFile: File,
        onProgress: (Int, Int) -> Unit
    ): OfflineTranslationResult {

        if (!inputFile.exists()) {
            throw IllegalArgumentException(
                "translation.json tapılmadı: ${inputFile.absolutePath}"
            )
        }

        return withContext(Dispatchers.IO) {

            val inputText = inputFile.readText(Charsets.UTF_8)
            val root = JSONObject(inputText)

            val translations = root.optJSONArray("translations")
                ?: throw IllegalArgumentException(
                    "JSON daxilində translations siyahısı yoxdur."
                )

            val total = translations.length()

            val previousTranslations =
                loadPreviousTranslations(outputFile)

            var completed = 0

            for (i in 0 until total) {

                val item = translations.getJSONObject(i)

                val id = item.optString("id", i.toString())
                val original = item.optString("original", "")

                if (original.isBlank()) {
                    completed++

                    withContext(Dispatchers.Main) {
                        onProgress(completed, total)
                    }

                    continue
                }

                // Əvvəlki tərcüməni yoxla.
                val previousItem =
                    previousTranslations.optJSONObject(id)

                if (
                    previousItem != null &&
                    previousItem.optString("original") == original &&
                    previousItem.optString("translated").isNotBlank() &&
                    !previousItem.has("error")
                ) {

                    item.put(
                        "translated",
                        previousItem.optString("translated")
                    )

                    item.remove("error")

                    completed++

                    withContext(Dispatchers.Main) {
                        onProgress(completed, total)
                    }

                    continue
                }

                try {

                    val translated = translateText(original)

                    item.put("translated", translated)
                    item.remove("error")

                    saveJson(root, outputFile)

                } catch (e: Exception) {

                    Log.e(
                        "RenPyTranslator",
                        "Tərcümə xətası: $original",
                        e
                    )

                    item.put("translated", original)

                    item.put(
                        "error",
                        e.message ?: "Tərcümə xətası"
                    )
                }

                completed++

                withContext(Dispatchers.Main) {
                    onProgress(completed, total)
                }
            }

            saveJson(root, outputFile)

            OfflineTranslationResult(
                total = total,
                completed = completed,
                outputPath = outputFile.absolutePath
            )
        }
    }

    private fun loadPreviousTranslations(
        outputFile: File
    ): JSONObject {

        if (!outputFile.exists()) {
            return JSONObject()
        }

        return try {

            val root = JSONObject(
                outputFile.readText(Charsets.UTF_8)
            )

            val array = root.optJSONArray("translations")
                ?: return JSONObject()

            val result = JSONObject()

            for (i in 0 until array.length()) {

                val item = array.getJSONObject(i)

                val id = item.optString("id", "")

                if (id.isNotBlank()) {
                    result.put(id, item)
                }
            }

            result

        } catch (e: Exception) {
            JSONObject()
        }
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

        tempFile.copyTo(
            outputFile,
            overwrite = true
        )

        tempFile.delete()
    }

    fun close() {
        translator.close()
    }
}
