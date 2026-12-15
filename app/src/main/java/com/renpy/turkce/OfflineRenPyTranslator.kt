
package com.renpy.turkce

import android.util.Log
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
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

    // Ren'Py dəyişənləri, format kodları və placeholder-lər.
    private val placeholderRegex = Regex(
        """(\[[^\]\r\n]*\]|\{[^{}\r\n]*\}|%\([^)]+\)[a-zA-Z]|%[sdif]|%%)"""
    )

    // Tez-tez rast gəlinən ifadələr üçün kontekstli tərcümələr.
    private val manualTranslations = mapOf(
        "it was early fall." to "Sonbaharın başlarıydı.",
        "the leaves were still falling outside." to
            "Dışarıda yapraklar hâlâ dökülüyordu.",
        "the first rays of sunlight were already entering the room." to
            "Güneşin ilk ışıkları çoktan odaya süzülüyordu.",
        "time to give another shot at networking." to
            "İnsanlarla yeniden iletişim kurmayı denemenin zamanı geldi.",
        "no running away from it now, i guess." to
            "Sanırım artık bundan kaçış yok.",
        "my tired expression looked back at me in the mirror." to
            "Aynadaki yansımamda yorgun yüzümle karşılaştım.",
        "i turned onto my side and grabbed my phone." to
            "Yan dönüp telefonumu elime aldım.",
        "6 am. as per usual." to
            "Sabah saat 6. Her zamanki gibi."
    )

    suspend fun downloadModel() {
        withContext(Dispatchers.IO) {
            val conditions = DownloadConditions.Builder()
                .build()

            translator.downloadModelIfNeeded(conditions).await()
        }
    }

    suspend fun translateText(original: String): String {
        if (original.isBlank()) return original

        val matches = placeholderRegex.findAll(original).toList()

        if (matches.isEmpty()) {
            return translatePlainText(original)
        }

        val result = StringBuilder()
        var lastIndex = 0

        for (match in matches) {
            if (match.range.first > lastIndex) {
                val part = original.substring(
                    lastIndex,
                    match.range.first
                )

                result.append(
                    if (part.isBlank()) part
                    else translatePlainText(part)
                )
            }

            // Placeholder olduğu kimi saxlanılır.
            result.append(match.value)

            lastIndex = match.range.last + 1
        }

        if (lastIndex < original.length) {
            val remaining = original.substring(lastIndex)

            result.append(
                if (remaining.isBlank()) remaining
                else translatePlainText(remaining)
            )
        }

        return result.toString()
    }

    private suspend fun translatePlainText(text: String): String {
        if (text.isBlank()) return text

        // Başlanğıc və son boşluqları qoruyuruq.
        val leading = text.takeWhile { it.isWhitespace() }
        val trailing = text.takeLastWhile { it.isWhitespace() }

        val core = text
            .removePrefix(leading)
            .removeSuffix(trailing)

        if (core.isBlank()) return text

        // Əvvəlcə hazır kontekst tərcümələrini yoxla.
        val normalized = core
            .trim()
            .lowercase()
            .replace("’", "'")
            .replace(Regex("\\s+"), " ")

        val manual = manualTranslations[normalized]

        if (manual != null) {
            return leading + manual + trailing
        }

        // Tapılmasa ML Kit ilə offline tərcümə et.
        return withContext(Dispatchers.IO) {
            leading + translator.translate(core).await() + trailing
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

            val root = JSONObject(
                inputFile.readText(Charsets.UTF_8)
            )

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

                // Əvvəlki tərcüməni təkrar istifadə et.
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
                } else {
                    try {
                        val translated = translateText(original)

                        item.put("translated", translated)
                        item.remove("error")

                    } catch (e: CancellationException) {
                        throw e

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
                }

                completed++

                // Hər mətnin nəticəsini yadda saxla.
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

        if (!outputFile.exists()) return JSONObject()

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
