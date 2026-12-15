
package com.renpy.turkce

import android.os.Bundle
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

data class ExtractResult(
    val textFiles: List<File>,
    val rpycFiles: List<File>,
    val rpycCount: Int,
    val rpaCount: Int,
    val totalCount: Int
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }

        setContent {
            RenPyApp()
        }
    }
}

@Composable
fun RenPyApp() {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var extractedFiles by remember {
        mutableStateOf<List<File>>(emptyList())
    }

    var rpycFiles by remember {
        mutableStateOf<List<File>>(emptyList())
    }

    var apiKey by remember {
        mutableStateOf("")
    }

    var selectedBatchSize by remember {
        mutableIntStateOf(5)
    }

    var status by remember {
        mutableStateOf("Oyun seçilməyib")
    }

    var loading by remember {
        mutableStateOf(false)
    }

    var info by remember {
        mutableStateOf("")
    }

    var fileContent by remember {
        mutableStateOf("")
    }

    var showFileContent by remember {
        mutableStateOf(false)
    }

    var translationCompleted by remember {
        mutableIntStateOf(0)
    }

    var translationTotal by remember {
        mutableIntStateOf(0)
    }

    val archivePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->

        if (uri != null) {

            loading = true
            info = ""
            extractedFiles = emptyList()
            rpycFiles = emptyList()
            showFileContent = false

            scope.launch {
                try {

                    val result = extractArchive(context, uri)

                    extractedFiles = result.textFiles
                    rpycFiles = result.rpycFiles

                    File(
                        context.cacheDir,
                        "translation.json"
                    ).delete()

                    File(
                        context.cacheDir,
                        "translation_translated.json"
                    ).delete()

                    File(
                        context.cacheDir,
                        "translation_hybrid_translated.json"
                    ).delete()

                    info = """
                        ARXİV AÇILDI

                        Ümumi fayllar: ${result.totalCount}
                        Mətn faylları: ${result.textFiles.size}
                        RPYC faylları: ${result.rpycCount}
                        RPA arxivləri: ${result.rpaCount}
                    """.trimIndent()

                    status = "Arxiv uğurla açıldı."

                } catch (e: Exception) {

                    status = "Arxiv xətası: ${e.message}"

                } finally {
                    loading = false
                }
            }
        }
    }

    fun startDecompilation() {

        if (rpycFiles.isEmpty()) {
            status = "RPYC faylı tapılmadı."
            return
        }

        loading = true

        scope.launch {
            try {

                val result = withContext(Dispatchers.IO) {

                    val input = File(
                        context.cacheDir,
                        "renpy_extracted"
                    )

                    val output = File(
                        context.cacheDir,
                        "renpy_decompiled"
                    )

                    output.deleteRecursively()
                    output.mkdirs()

                    val python = Python.getInstance()
                    val module = python.getModule("renpy_tools_py")

                    val response = module.callAttr(
                        "decompile_folder",
                        input.absolutePath,
                        output.absolutePath
                    ).toString()

                    val generated = output.walkTopDown()
                        .filter {
                            it.isFile &&
                            it.extension.equals("rpy", true)
                        }
                        .toList()

                    Pair(response, generated)
                }

                extractedFiles = (
                    extractedFiles + result.second
                ).distinctBy {
                    it.absolutePath
                }

                info = """
                    DEKOMPİLYASİYA TAMAMLANDI

                    ${result.first}

                    Yaradılan RPY faylları: ${result.second.size}
                """.trimIndent()

                status = "Dekompilyasiya tamamlandı."

            } catch (e: Exception) {

                info = Log.getStackTraceString(e)
                status = "Dekompilyasiya xətası: ${e.message}"

            } finally {
                loading = false
            }
        }
    }

    fun startTextAnalysis() {

        val inputFolder = File(
            context.cacheDir,
            "renpy_decompiled"
        )

        if (
            !inputFolder.exists() ||
            inputFolder.walkTopDown().none {
                it.isFile &&
                it.extension.equals("rpy", true)
            }
        ) {
            status = "Əvvəl RPYC dekompilyasiyasını et."
            return
        }

        loading = true

        scope.launch {
            try {

                val result = withContext(Dispatchers.IO) {

                    val python = Python.getInstance()
                    val module = python.getModule("rpy_analyzer")

                    val output = File(
                        context.cacheDir,
                        "translation.json"
                    )

                    val response = module.callAttr(
                        "analyze_folder",
                        inputFolder.absolutePath,
                        output.absolutePath
                    )

                    val files = response.callAttr(
                        "get",
                        "files_analyzed"
                    ).toString()

                    val texts = response.callAttr(
                        "get",
                        "total_texts"
                    ).toString()

                    Triple(files, texts, output)
                }

                info = """
                    JSON ANALİZİ TAMAMLANDI

                    RPY faylları: ${result.first}
                    Tapılan mətnlər: ${result.second}

                    ${result.third.absolutePath}
                """.trimIndent()

                status = "Mətnlər JSON formatına çıxarıldı."

            } catch (e: Exception) {

                info = Log.getStackTraceString(e)
                status = "JSON xətası: ${e.message}"

            } finally {
                loading = false
            }
        }
    }

    fun startOfflineTranslation() {

        val input = File(
            context.cacheDir,
            "translation.json"
        )

        if (!input.exists()) {
            status = "Əvvəl JSON analizi apar."
            return
        }

        loading = true
        translationCompleted = 0
        translationTotal = 0

        scope.launch {

            var translator: OfflineRenPyTranslator? = null

            try {

                translator = OfflineRenPyTranslator()

                status = "Offline model yoxlanılır..."

                translator.downloadModel()

                val output = File(
                    context.cacheDir,
                    "translation_translated.json"
                )

                val result = translator.translateJson(
                    input,
                    output
                ) { completed, total ->

                    translationCompleted = completed
                    translationTotal = total
                }

                info = """
                    OFFLINE TƏRCÜMƏ TAMAMLANDI

                    Nəticə: ${result.completed} / ${result.total}

                    ${result.outputPath}
                """.trimIndent()

                status = "Offline tərcümə tamamlandı."

            } catch (e: Exception) {

                info = Log.getStackTraceString(e)
                status = "Offline tərcümə xətası: ${e.message}"

            } finally {

                translator?.close()
                loading = false
            }
        }
    }

    fun startHybridTranslation() {

        val input = File(
            context.cacheDir,
            "translation.json"
        )

        if (!input.exists()) {
            status = "Əvvəl JSON analizi apar."
            return
        }

        if (apiKey.isBlank()) {
            status = "Gemini API açarını daxil et."
            return
        }

        loading = true
        translationCompleted = 0
        translationTotal = 0

        scope.launch {

            var translator: HybridRenPyTranslator? = null

            try {

                translator = HybridRenPyTranslator(
                    batchSize = selectedBatchSize
                )

                status = "Hibrid tərcümə başladılır..."

                val output = File(
                    context.cacheDir,
                    "translation_hybrid_translated.json"
                )

                val result = translator.translateJson(
                    apiKey = apiKey.trim(),
                    inputFile = input,
                    outputFile = output
                ) { completed, total ->

                    translationCompleted = completed
                    translationTotal = total
                }

                info = """
                    HİBRİD TƏRCÜMƏ TAMAMLANDI

                    Sorğu ölçüsü: $selectedBatchSize
                    Ümumi mətn: ${result.total}
                    Tamamlanan: ${result.completed}

                    Gemini AI: ${result.aiTranslated}
                    Offline ML Kit: ${result.offlineTranslated}
                    Xətalı: ${result.failed}

                    Nəticə:
                    ${result.outputPath}
                """.trimIndent()

                status = "Hibrid tərcümə prosesi bitdi."

            } catch (e: Exception) {

                info = Log.getStackTraceString(e)
                status = "Hibrid tərcümə xətası: ${e.message}"

            } finally {

                translator?.close()
                loading = false
            }
        }
    }

    fun openTranslatedFile(fileName: String) {

        val file = File(
            context.cacheDir,
            fileName
        )

        if (!file.exists()) {
            status = "Nəticə faylı tapılmadı."
            return
        }

        loading = true

        scope.launch {
            try {

                fileContent = withContext(Dispatchers.IO) {
                    file.readText(Charsets.UTF_8)
                }

                showFileContent = true
                status = "Nəticə faylı açıldı."

            } catch (e: Exception) {

                status = "Fayl oxunmadı: ${e.message}"

            } finally {
                loading = false
            }
        }
    }

    BackHandler(enabled = showFileContent) {
        showFileContent = false
        fileContent = ""
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF448AFF),
            background = Color(0xFF10131C),
            surface = Color(0xFF1C2230)
        )
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF10131C))
                .verticalScroll(rememberScrollState())
                .padding(14.dp)
        ) {

            Text(
                "RenPy Türkçe Pro",
                color = Color.White,
                fontSize = 25.sp
            )

            Spacer(Modifier.height(12.dp))

            if (!showFileContent) {

                Button(
                    onClick = {
                        archivePicker.launch(arrayOf("*/*"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading
                ) {
                    Text("ZIP / APK FAYLI SEÇ")
                }

                Spacer(Modifier.height(6.dp))

                Button(
                    onClick = {
                        startDecompilation()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading && rpycFiles.isNotEmpty()
                ) {
                    Text("RPYC FAYLLARINI AÇ (${rpycFiles.size})")
                }

                Spacer(Modifier.height(6.dp))

                Button(
                    onClick = {
                        startTextAnalysis()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading &&
                        File(
                            context.cacheDir,
                            "renpy_decompiled"
                        ).exists()
                ) {
                    Text("MƏTNLƏRİ JSON-A ÇIXAR")
                }

                Spacer(Modifier.height(14.dp))

                HorizontalDivider(color = Color.DarkGray)

                Spacer(Modifier.height(10.dp))

                Text(
                    "GEMINI AI + OFFLINE",
                    color = Color(0xFF80CBC4),
                    fontSize = 17.sp
                )

                Spacer(Modifier.height(6.dp))

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text("Gemini API açarı")
                    },
                    placeholder = {
                        Text("API açarını daxil et")
                    },
                    visualTransformation =
                        PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !loading,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF448AFF),
                        unfocusedBorderColor = Color.Gray
                    )
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    "Açar bu ekranda saxlanılır; tətbiq bağlandıqda yadda qalmır. Onu heç kimlə paylaşma.",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )

                // SORĞU ÖLÇÜSÜ SEÇİMİ

                Spacer(Modifier.height(12.dp))

                Text(
                    "BİR SORĞUDA MƏTN SAYI",
                    color = Color.White,
                    fontSize = 14.sp
                )

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    listOf(5, 10, 15, 25).forEach { amount ->

                        if (selectedBatchSize == amount) {

                            Button(
                                onClick = {
                                    selectedBatchSize = amount
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !loading,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("$amount")
                            }

                        } else {

                            OutlinedButton(
                                onClick = {
                                    selectedBatchSize = amount
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !loading,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("$amount")
                            }
                        }
                    }
                }

                Text(
                    "Seçilən: $selectedBatchSize mətn / sorğu",
                    color = Color(0xFF80CBC4),
                    fontSize = 12.sp
                )

                Spacer(Modifier.height(10.dp))

                Button(
                    onClick = {
                        startHybridTranslation()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading &&
                        File(
                            context.cacheDir,
                            "translation.json"
                        ).exists()
                ) {
                    Text("HİBRİD AI TƏRCÜMƏSİ")
                }

                Spacer(Modifier.height(8.dp))

                HorizontalDivider(color = Color.DarkGray)

                Spacer(Modifier.height(8.dp))

                Text(
                    "OFFLINE ML KIT",
                    color = Color.White,
                    fontSize = 16.sp
                )

                Text(
                    "İlk istifadədə tərcümə modeli üçün internet lazımdır.",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )

                Spacer(Modifier.height(6.dp))

                Button(
                    onClick = {
                        startOfflineTranslation()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading &&
                        File(
                            context.cacheDir,
                            "translation.json"
                        ).exists()
                ) {
                    Text("YALNIZ OFFLINE TƏRCÜMƏ")
                }

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = {
                        openTranslatedFile(
                            "translation_hybrid_translated.json"
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading
                ) {
                    Text("HİBRİD NƏTİCƏNİ GÖSTƏR")
                }

                Button(
                    onClick = {
                        openTranslatedFile(
                            "translation_translated.json"
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading
                ) {
                    Text("OFFLINE NƏTİCƏNİ GÖSTƏR")
                }

                if (translationTotal > 0) {

                    Spacer(Modifier.height(8.dp))

                    Text(
                        "Tərcümə: $translationCompleted / $translationTotal",
                        color = Color(0xFF80CBC4)
                    )

                    LinearProgressIndicator(
                        progress = {
                            if (translationTotal == 0) 0f
                            else translationCompleted.toFloat() /
                                translationTotal.toFloat()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    status,
                    color = Color(0xFF80CBC4),
                    fontSize = 13.sp
                )

                if (loading) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (info.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        info,
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "TAPILAN MƏTN FAYLLARI (${extractedFiles.size})",
                    color = Color.White,
                    fontSize = 15.sp
                )

                extractedFiles.forEach { file ->

                    TextButton(
                        onClick = {
                            scope.launch {
                                try {
                                    fileContent = withContext(Dispatchers.IO) {
                                        file.readText(Charsets.UTF_8)
                                    }
                                    showFileContent = true
                                } catch (e: Exception) {
                                    status = "Fayl xətası: ${e.message}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            file.name,
                            color = Color.LightGray
                        )
                    }
                }

            } else {

                Text(
                    "FAYL MƏZMUNU",
                    color = Color.White,
                    fontSize = 18.sp
                )

                TextButton(
                    onClick = {
                        showFileContent = false
                    }
                ) {
                    Text("GERİ")
                }

                OutlinedTextField(
                    value = fileContent,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(500.dp)
                )
            }
        }
    }
}

suspend fun extractArchive(
    context: android.content.Context,
    uri: Uri
): ExtractResult = withContext(Dispatchers.IO) {

    val root = File(
        context.cacheDir,
        "renpy_extracted"
    )

    root.deleteRecursively()
    root.mkdirs()

    val textFiles = mutableListOf<File>()
    val rpycFiles = mutableListOf<File>()

    var rpycCount = 0
    var rpaCount = 0
    var totalCount = 0
    var totalBytes = 0L

    val allowedExtensions = setOf(
        "rpy",
        "txt",
        "json",
        "xml",
        "rpyc",
        "rpymc"
    )

    context.contentResolver.openInputStream(uri)?.use { input ->

        ZipInputStream(input).use { zip ->

            var entry = zip.nextEntry

            while (entry != null) {

                if (!entry.isDirectory) {

                    totalCount++

                    val name = entry.name.replace('\\', '/')
                    val safeName = name.removePrefix("/")

                    val extension = name.substringAfterLast(
                        ".",
                        ""
                    ).lowercase()

                    if (extension == "rpa") {
                        rpaCount++
                    }

                    if (extension in allowedExtensions) {

                        val outputFile = File(root, safeName)

                        val safePath =
                            outputFile.canonicalPath.startsWith(
                                root.canonicalPath + File.separator
                            ) &&
                            !safeName.split("/").contains("..")

                        if (!safePath) {
                            throw Exception("Təhlükəli arxiv fayl yolu.")
                        }

                        outputFile.parentFile?.mkdirs()

                        var written = 0L

                        outputFile.outputStream().use { output ->

                            val buffer = ByteArray(8192)

                            while (true) {

                                val count = zip.read(buffer)

                                if (count == -1) break

                                written += count
                                totalBytes += count

                                if (
                                    written > 20L * 1024 * 1024 ||
                                    totalBytes > 200L * 1024 * 1024
                                ) {
                                    throw Exception(
                                        "Arxiv ölçü limiti aşıldı."
                                    )
                                }

                                output.write(buffer, 0, count)
                            }
                        }

                        when (extension) {

                            "rpyc", "rpymc" -> {
                                rpycCount++
                                rpycFiles.add(outputFile)
                            }

                            else -> {
                                textFiles.add(outputFile)
                            }
                        }
                    }
                }

                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    } ?: throw Exception("Fayl açıla bilmədi.")

    ExtractResult(
        textFiles = textFiles,
        rpycFiles = rpycFiles,
        rpycCount = rpycCount,
        rpaCount = rpaCount,
        totalCount = totalCount
    )
}
