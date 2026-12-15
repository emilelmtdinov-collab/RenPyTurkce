package com.renpy.turkce

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class OfflineTranslationResult(
    val total: Int,
    val completed: Int,
    val outputPath: String
)

class OfflineRenPyTranslator {

    private var translator: Translator? = null

    private val placeholderRegex = Regex(
        """(\[[^\]\r\n]*\]|\{[^{}\r\n]*\}|%\([^)]+\)[a-zA-Z]|%[sdif]|%%)"""
    )

    private val manualTranslations = mapOf(

        // ID 1-10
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

        // ID 11-20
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

        // ID 21-34
        "the now familiar scenery accompanied my train rides." to
                "Artık alışık olduğum manzara, tren yolculuklarım boyunca bana eşlik ediyordu.",

        "a city covered in shades of gold from the sun. the wind softly brushing against the grass and leaves." to
                "Güneşin altın tonlarına bürüdüğü bir şehir. Rüzgâr çimenlere ve yapraklara usulca dokunuyordu.",

        "this scenery, that i had seen so many times, had become a grey, static blur in my memory." to
                "Defalarca gördüğüm bu manzara, hafızamda gri ve hareketsiz bir bulanıklığa dönüşmüştü.",

        "the one small shop that i had grown quite fond of drew closer in the distance." to
                "Çok sevdiğim o küçük dükkân, uzaktan yavaş yavaş yaklaşıyordu.",

        "a smell of freshly ground coffee hung in the air." to
                "Havada taze çekilmiş kahvenin kokusu asılıydı.",

        "compared to the cold, crisp outside air, the inside of the shop was as cozy as a warm hug." to
                "Dışarıdaki soğuk ve keskin havayla karşılaştırıldığında, dükkânın içi sıcak bir kucaklaşma kadar huzurluydu.",

        "people gathered around the tables, a group of friends talking, some desperate students cramming more hours right before a test." to
                "İnsanlar masaların etrafında toplanmıştı. Bir grup arkadaş sohbet ediyor, bazı çaresiz öğrenciler ise sınavdan hemen önce birkaç saat daha ders çalışıyordu.",

        "a particularly loud blond guy laughed with a group of friends." to
                "Özellikle yüksek sesle gülen sarışın bir adam, arkadaş grubuyla birlikteydi.",

        "hello. welcome to brook brews, how can i help you?" to
                "Merhaba. Brook Brews'e hoş geldiniz. Size nasıl yardımcı olabilirim?",

        "her voice sounded tired and bored." to
                "Sesi yorgun ve sıkılmış geliyordu.",

        "hey! your uniform is really nice, i haven't seen it before. is it like... a maid café thing?" to
                "Hey! Üniformanız gerçekten çok güzel, daha önce hiç görmemiştim. Şey gibi mi... Bir hizmetçi kafesi konsepti mi?",

        "...technically." to
                "...Teknik olarak öyle.",

        "as usual you ordered..." to
                "Her zamanki gibi sipariş ettiğin...",

        "sure." to
                "Tabii."
    )

    private fun normalizeText(text: String): String {
        return text
            .replace('’', '\'')
            .replace('‘', '\'')
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun findManualTranslation(text: String): String? {
        return manualTranslations[normalizeText(text)]
    }

    private fun createTranslator(): Translator {
        if (translator == null) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.TURKISH)
                .build()

            translator = Translation.getClient(options)
        }

        return translator!!
    }

    suspend fun downloadModel(): Boolean {
        return withContext(Dispatchers.IO) {
            val conditions = DownloadConditions.Builder().build()

            createTranslator()
                .downloadModel(conditions)
                .await()

            true
        }
    }

    suspend fun translateText(text: String): String {

        if (text.isBlank()) {
            return text
        }

        // Əvvəlcə tam cümlə üçün manual tərcüməni yoxla.
        findManualTranslation(text)?.let {
            return it
        }

        val matcher = placeholderRegex.toPattern().matcher(text)

        val result = StringBuilder()
        var lastPosition = 0

        while (matcher.find()) {

            // Placeholder-dən əvvəlki adi mətni tərcümə et.
            val normalText = text.substring(
                lastPosition,
                matcher.start()
            )

            result.append(translatePlainText(normalText))

            // Placeholder olduğu kimi saxlanılır.
            result.append(matcher.group())

            lastPosition = matcher.end()
        }

        // Sonuncu hissəni tərcümə et.
        val remainingText = text.substring(lastPosition)

        result.append(translatePlainText(remainingText))

        return result.toString()
    }

    private suspend fun translatePlainText(text: String): String {

        if (text.isBlank()) {
            return text
        }

        val leadingWhitespace = text.takeWhile {
            it.isWhitespace()
        }

        val coreWithTrailing = text.drop(leadingWhitespace.length)

        val trailingWhitespace = coreWithTrailing.takeLastWhile {
            it.isWhitespace()
        }

        val core = if (trailingWhitespace.isNotEmpty()) {
            coreWithTrailing.dropLast(trailingWhitespace.length)
        } else {
            coreWithTrailing
        }

        if (core.isBlank()) {
            return text
        }

        // Hissə üçün manual tərcüməni yoxla.
        val manual = findManualTranslation(core)

        val translated = manual ?: createTranslator()
            .translate(core)
            .await()

        return leadingWhitespace + translated + trailingWhitespace
    }

    suspend fun translateJson(
        inputFile: File,
        outputFile: File,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): OfflineTranslationResult {

        return withContext(Dispatchers.IO) {

            require(inputFile.exists()) {
                "Mənbə JSON faylı tapılmadı: ${inputFile.absolutePath}"
            }

            val root = JSONObject(
                inputFile.readText(Charsets.UTF_8)
            )

            val translations = root.optJSONArray("translations")
                ?: JSONArray()

            val total = translations.length()

            // Əvvəlki nəticələri oxu.
            val previousTranslations = HashMap<String, JSONObject>()

            if (outputFile.exists()) {
                try {
                    val previousRoot = JSONObject(
                        outputFile.readText(Charsets.UTF_8)
                    )

                    val previousArray = previousRoot.optJSONArray(
                        "translations"
                    )

                    if (previousArray != null) {
                        for (i in 0 until previousArray.length()) {

                            val previousItem =
                                previousArray.optJSONObject(i)
                                    ?: continue

                            val previousId = previousItem.optString(
                                "id",
                                ""
                            )

                            if (previousId.isNotBlank()) {
                                previousTranslations[previousId] =
                                    previousItem
                            }
                        }
                    }

                } catch (_: Exception) {
                    previousTranslations.clear()
                }
            }

            var completed = 0

            for (i in 0 until total) {

                val item = translations.optJSONObject(i)
                    ?: continue

                val id = item.optString("id", "")
                val original = item.optString("original", "")

                if (original.isBlank()) {
                    item.put("translated", "")
                    completed++
                    saveJson(root, outputFile)

                    withContext(Dispatchers.Main) {
                        onProgress(completed, total)
                    }

                    continue
                }

                try {

                    // Manual tərcümə varsa, köhnə nəticədən üstün tutulur.
                    val manual = findManualTranslation(original)

                    val previousItem = previousTranslations[id]

                    val previousOriginal = previousItem?.optString(
                        "original",
                        ""
                    ) ?: ""

                    val previousTranslated = previousItem?.optString(
                        "translated",
                        ""
                    ) ?: ""

                    val translated = when {

                        manual != null -> {
                            manual
                        }

                        previousOriginal == original &&
                                previousTranslated.isNotBlank() -> {
                            previousTranslated
                        }

                        else -> {
                            translateText(original)
                        }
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
                }

                completed++

                // Hər mətnin nəticəsini dərhal saxla.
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

    fun close() {
        translator?.close()
        translator = null
    }
}
