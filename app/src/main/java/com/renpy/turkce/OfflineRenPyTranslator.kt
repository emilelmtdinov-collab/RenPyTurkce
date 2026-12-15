
package com.renpy.turkce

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

    private val translator: Translator

    init {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TURKISH)
            .build()

        translator = Translation.getClient(options)
    }

    /**
     * Türk dili modelini telefona yükləyir.
     * İlk yükləmə üçün internet lazımdır.
     */
    suspend fun downloadModel() {
        val conditions = DownloadConditions.Builder()
            .build()

        translator.downloadModelIfNeeded(conditions).await()
    }

    /**
     * Ren'Py dəyişənlərini və format kodlarını qoruyur.
     */
    private fun protectPlaceholders(
        text: String
    ): Pair<String, List<String>> {

        val placeholders = mutableListOf<String>()

        val regex = Regex(
            """(\[[^\]]+]|{[^{}]+}|%\([^)]+\)[a-zA-Z]|%[sdif])"""
        )

        val protectedText = regex.replace(text) { match ->
            val index = placeholders.size
            placeholders.add(match.value)
            "ZXQPLACEHOLDER${index}QXZ"
        }

        return protectedText to placeholders
    }

    /**
     * Qorunan dəyişənləri ilkin vəziyyətinə qaytarır.
     */
    private fun restorePlaceholders(
        translatedText: String,
        placeholders: List<String>
    ): String {

        var result = translatedText

        placeholders.forEachIndexed { index, original ->
            val token = "ZXQPLACEHOLDER${index}QXZ"

            if (!result.contains(token, ignoreCase = true)) {
                throw Exception(
                    "Tərcümə zamanı qorunan dəyişən itdi: $original"
                )
            }

            result = result.replace(
                token,
                original,
                ignoreCase = true
            )
        }

        return result
    }

    /**
     * Bir mətni ingilis dilindən türk dilinə çevirir.
     */
    suspend fun translateText(text: String): String {

        if (text.isBlank()) return text

        val protected = protectPlaceholders(text)

        val translated = translator
            .translate(protected.first)
            .await()

        return restorePlaceholders(
            translated,
            protected.second
        )
    }

    /**
     * translation.json faylını oxuyur,
     * mətnləri çevirir və translation_translated.json yaradır.
     *
     * JSON formatı:
     * {
     *   "translations": [
     *     {
     *       "id": "1",
     *       "original": "Hello",
     *       "translated": ""
     *     }
     *   ]
     * }
     */
    suspend fun translateJson(
        inputFile: File,
        outputFile: File,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): OfflineTranslationResult {

        return withContext(Dispatchers.IO) {

            if (!inputFile.exists()) {
                throw Exception(
                    "translation.json faylı tapılmadı."
                )
            }

            outputFile.parentFile?.mkdirs()

            val root = JSONObject(
                inputFile.readText(Charsets.UTF_8)
            )

            val translations = root.optJSONArray("translations")
                ?: throw Exception(
                    "JSON daxilində translations siyahısı tapılmadı."
                )

            val total = translations.length()

            if (total == 0) {
                throw Exception(
                    "Tərcümə ediləcək mətn yoxdur."
                )
            }

            // Əvvəlki tərcümələri yadda saxla.
            val previousMap = mutableMapOf<String, String>()

            if (outputFile.exists()) {
                try {
                    val previousRoot = JSONObject(
                        outputFile.readText(Charsets.UTF_8)
                    )

                    val previousArray =
                        previousRoot.optJSONArray("translations")

                    if (previousArray != null) {
                        for (i in 0 until previousArray.length()) {
                            val item = previousArray.optJSONObject(i)
                                ?: continue

                            val id = item.optString("id")
                            val translated = item.optString("translated")

                            if (id.isNotBlank() && translated.isNotBlank()) {
                                previousMap[id] = translated
                            }
                        }
                    }
                } catch (_: Exception) {
                    previousMap.clear()
                }
            }

            // Əvvəlki tərcümələri yeni JSON-a köçür.
            for (i in 0 until total) {
                val item = translations.optJSONObject(i)
                    ?: continue

                val id = item.optString("id")
                val previous = previousMap[id]

                if (!previous.isNullOrBlank()) {
                    item.put("translated", previous)
                }
            }

            var completed = 0

            // Artıq tərcümə olunmuş mətnləri hesabla.
            for (i in 0 until total) {
                val item = translations.optJSONObject(i)
                    ?: continue

                if (item.optString("translated").isNotBlank()) {
                    completed++
                }
            }

            // Qalan mətnləri tərcümə et.
            for (i in 0 until total) {

                val item = translations.optJSONObject(i)
                    ?: continue

                val original = item.optString("original")
                val existing = item.optString("translated")

                if (existing.isNotBlank()) {
                    continue
                }

                if (original.isBlank()) {
                    item.put("translated", "")
                    completed++
                    saveJson(root, outputFile)

                    withContext(Dispatchers.Main) {
                        onProgress(completed, total)
                    }

                    continue
                }

                val translatedText = translateText(original)

                if (translatedText.isBlank()) {
                    throw Exception(
                        "Boş tərcümə alındı. ID: ${item.optString("id")}"
                    )
                }

                item.put("translated", translatedText)

                completed++

                // Hər mətn bitdikdən sonra nəticəni saxla.
                saveJson(root, outputFile)

                withContext(Dispatchers.Main) {
                    onProgress(completed, total)
                }
            }

            // Son nəticəni saxla.
            saveJson(root, outputFile)

            OfflineTranslationResult(
                total = total,
                completed = completed,
                outputPath = outputFile.absolutePath
            )
        }
    }

    /**
     * JSON-u müvəqqəti fayla yazır, sonra əsas faylı yeniləyir.
     */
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

    /**
     * İş bitdikdə translator resurslarını bağlayır.
     */
    fun close() {
        translator.close()
    }
}
