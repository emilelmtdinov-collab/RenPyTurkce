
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

    // Ren'Py dəyişənləri və format kodları qorunur.
    private val placeholderRegex = Regex(
        """(\[[^\]\r\n]*\]|\{[^{}\r\n]*\}|%\([^)]+\)[a-zA-Z]|%[sdif]|%%)"""
    )

    suspend fun downloadModel() {
        withContext(Dispatchers.IO) {
            val conditions = DownloadConditions.Builder()
                .build()

            translator.downloadModelIfNeeded(conditions).await()
        }
    }

    /**
     * Placeholder-ləri tərcümədən ayırır.
     * Yalnız adi mətn hissələrini ML Kit-ə göndərir.
     */
    suspend fun translateText(original: String): String {

        if (original.isBlank()) return original

        val matches = placeholderRegex.findAll(original).toList()

        // Heç bir adi mətn yoxdursa, olduğu kimi saxla.
        if (matches.isEmpty()) {
            return translatePlainText(original)
        }

        val result = StringBuilder()
        var lastIndex = 0

        for (match in matches) {

            // Placeholder-dən əvvəlki adi mətn.
            if (match.range.first > lastIndex) {

                val plainText = original.substring(
                    lastIndex,
                    match.range.first
                )

                result.append(
                    if (plainText.isBlank()) {
                        plainText
                    } else {
                        translatePlainText(plainText)
                    }
                )
            }

            // Placeholder dəyişdirilmədən saxlanılır.
            result.append(match.value)

            lastIndex = match.range.last + 1
        }

        // Son placeholder-dən sonrakı mətn.
        if (lastIndex < original.length) {

            val remaining = original.substring(lastIndex)

            result.append(
                if (remaining.isBlank()) {
                    remaining
                } else {
                    translatePlainText(remaining)
                }
            )
        }

        return result.toString()
    }

    private suspend fun translatePlainText(text: String): String {

        if (text.isBlank()) return text

        return withContext(Dispatchers.IO) {
            translator.translate(text).await()
        }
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

                // Əvvəlki uğurlu tərcüməni təkrar istifadə et.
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

                } catch (e: Exception) {

                    Log.e(
                        "RenPyTranslator",
                        "Tərcümə xətası: $original",
                        e
                    )

                    // Xəta olsa, orijinal mətni saxla.
                    item.put("translated", original)

                    item.put(
                        "error",
                        e.message ?: "Tərcümə xətası"
                    )
                }

                completed++

                // Hər elementdən sonra nəticəni yadda saxla.
                saveJson(root, outputFile)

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
            Log.e(
                "RenPyTranslator",
                "Əvvəlki JSON oxunmadı",
                e
            )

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
