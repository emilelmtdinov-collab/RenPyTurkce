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

    // Ren'Py placeholder və format kodları qorunur.
    private val placeholderRegex = Regex(
        """(\[[^\]\r\n]*\]|\{[^{}\r\n]*\}|%\([^)]+\)[a-zA-Z]|%[sdif]|%%)"""
    )

    // Kontekstli və əl ilə yoxlanılmış tərcümələr.
    private val manualTranslations = mapOf(

        "it was early fall." to
            "Sonbaharın başlarıydı.",

        "the leaves were still falling outside." to
            "Dışarıda yapraklar hâlâ dökülüyordu.",

        "the streets, covered in many hues of orange and yellow." to
            "Sokaklar, turuncunun ve sarının türlü tonlarına bürünmüştü.",

        "nature, even when shedding it's colors" to
            "Doğa, renklerini dökerken bile",

        "nature, even when shedding its colors" to
            "Doğa, renklerini dökerken bile",

        "stayed beautiful and vibrant" to
            "Güzel ve canlı kalmaya devam ediyordu",

        "but for you, and your boring life" to
            "Ama senin ve sıkıcı hayatın için her şey farklıydı",

        "it's another september." to
            "Yine sıradan bir eylül.",

        "i turned onto my side and grabbed my phone." to
            "Yan dönüp telefonumu elime aldım.",

        "6 am. as per usual." to
            "Sabah saat 6. Her zamanki gibi.",

        "the first rays of sunlight were already entering the room." to
            "Güneşin ilk ışıkları çoktan odaya süzülüyordu.",

        "oh, today is..." to
            "Ah, bugün...",

        "right, i almost forgot that there was a workshop today." to
            "Doğru ya, bugün bir atölye olduğunu neredeyse unutuyordum.",

        "time to give another shot at networking." to
            "İnsanlarla yeniden iletişim kurmayı denemenin zamanı geldi.",

        "it is a pretty important part of my field, after all." to
            "Sonuçta bu, kendi alanımın oldukça önemli bir parçası.",

        "it's one of those days where i have to force myself to talk to people i don't know..." to
            "Tanımadığım insanlarla konuşmak için kendimi zorlamam gereken günlerden biri...",

        "no running away from it now, i guess." to
            "Sanırım artık bundan kaçış yok.",

        "as i got up..." to
            "Yataktan kalkarken...",

        "... i looked at the mirror..." to
            "... Aynaya baktım...",

        "my tired expression looked back at me in the mirror." to
            "Aynadaki yansımamda yorgun yüzümle karşılaştım.",

        "it was going to be a long day. just like yesterday. and just like it would be tomorrow." to
            "Uzun bir gün olacaktı. Tıpkı dün gibi. Yarın da öyle olacaktı.",

        "the now familiar scenery accompanied my train rides." to
            "Artık alışık olduğum manzara, tren yolculuklarım boyunca bana eşlik ediyordu."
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

            // Placeholder dəyişdirilmədən saxlanılır.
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

        val leading = text.takeWhile { it.isWhitespace() }
        val trailing = text.takeLastWhile { it.isWhitespace() }

        val core = text
            .removePrefix(leading)
            .removeSuffix(trailing)

        if (core.isBlank()) return text

        val normalized = core
            .trim()
            .lowercase()
            .replace("’", "'")
            .replace(Regex("\\s+"), " ")

        val manual = manualTranslations[normalized]

        if (manual != null) {
            return leading + manual + trailing
        }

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

                // Hər mətn tərcümə olunduqca yadda saxlanılır.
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
