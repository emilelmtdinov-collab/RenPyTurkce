package com.renpy.turkce

import android.os.Bundle
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

data class TranslationResult(
    val success: Boolean,
    val completed: String,
    val total: String,
    val error: String,
    val output: File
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

    var selectedFile by remember {
        mutableStateOf<File?>(null)
    }

    var fileContent by remember {
        mutableStateOf("")
    }

    var status by remember {
        mutableStateOf("Oyun seçilməyib")
    }

    var loading by remember {
        mutableStateOf(false)
    }

    var analysisInfo by remember {
        mutableStateOf("")
    }

    var decompileInfo by remember {
        mutableStateOf("")
    }

    var jsonInfo by remember {
        mutableStateOf("")
    }

    var translationInfo by remember {
        mutableStateOf("")
    }

    var geminiApiKey by remember {
        mutableStateOf("")
    }

    var showFileContent by remember {
        mutableStateOf(false)
    }

    // ZIP / APK SEÇİMİ

    val archivePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->

        if (uri != null) {

            loading = true
            extractedFiles = emptyList()
            rpycFiles = emptyList()
            selectedFile = null
            fileContent = ""
            showFileContent = false

            analysisInfo = ""
            decompileInfo = ""
            jsonInfo = ""
            translationInfo = ""

            scope.launch {
                try {

                    val result = extractArchive(context, uri)

                    extractedFiles = result.textFiles
                    rpycFiles = result.rpycFiles

                    analysisInfo = """
                        ANALİZ TAMAMLANDI

                        Ümumi fayl sayı: ${result.totalCount}
                        Mətn faylları: ${result.textFiles.size}
                        RPYC faylları: ${result.rpycCount}
                        RPA arxivləri: ${result.rpaCount}
                    """.trimIndent()

                    status = "Arxiv uğurla açıldı."

                } catch (e: Exception) {

                    status = "Xəta: ${e.message}"

                } finally {
                    loading = false
                }
            }
        }
    }

    // RPYC DEKOMPİLYASİYA

    fun startDecompilation() {

        if (rpycFiles.isEmpty()) {
            status = "RPYC faylı tapılmadı."
            return
        }

        loading = true
        decompileInfo = ""
        jsonInfo = ""
        translationInfo = ""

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

                    val pythonResult = module.callAttr(
                        "decompile_folder",
                        input.absolutePath,
                        output.absolutePath
                    ).toString()

                    Log.d("RENpy_DEBUG", pythonResult)

                    val generated = output.walkTopDown()
                        .filter {
                            it.isFile &&
                            it.extension.equals("rpy", true)
                        }
                        .toList()

                    Pair(pythonResult, generated)
                }

                extractedFiles = (
                    extractedFiles + result.second
                ).distinctBy {
                    it.absolutePath
                }

                decompileInfo = """
                    DEKOMPİLYASİYA NƏTİCƏSİ

                    ${result.first}

                    Yaradılan RPY faylları: ${result.second.size}
                """.trimIndent()

                status = "Dekom­pilyasiya tamamlandı."

            } catch (e: Exception) {

                decompileInfo = Log.getStackTraceString(e)
                status = "Dekom­pilyasiya xətası: ${e.message}"

            } finally {
                loading = false
            }
        }
    }

    // RPY → JSON ANALİZ

    fun startTextAnalysis() {

        val inputFolder = File(
            context.cacheDir,
            "renpy_decompiled"
        )

        val rpyFiles = inputFolder.walkTopDown()
            .filter {
                it.isFile &&
                it.extension.equals("rpy", true)
            }
            .toList()

        if (rpyFiles.isEmpty()) {
            status = "Əvvəl RPYC dekompilyasiyasını et."
            return
        }

        loading = true
        jsonInfo = ""
        translationInfo = ""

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

                    val filesValue = response.callAttr(
                        "get",
                        "files_analyzed"
                    )

                    val textsValue = response.callAttr(
                        "get",
                        "total_texts"
                    )

                    val files = filesValue?.toString() ?: "0"
                    val texts = textsValue?.toString() ?: "0"

                    Triple(files, texts, output)
                }

                jsonInfo = """
                    JSON ANALİZİ TAMAMLANDI

                    Analiz edilən RPY faylları: ${result.first}
                    Tapılan mətnlər: ${result.second}

                    JSON faylı:
                    ${result.third.absolutePath}
                """.trimIndent()

                status = "Mətnlər JSON formatında çıxarıldı."

            } catch (e: Exception) {

                jsonInfo = Log.getStackTraceString(e)
                status = "JSON xətası: ${e.message}"

            } finally {
                loading = false
            }
        }
    }

    // GEMINI TƏRCÜMƏ

    fun startGeminiTranslation() {

        if (geminiApiKey.isBlank()) {
            status = "Gemini API açarı daxil edilməyib."
            return
        }

        val input = File(
            context.cacheDir,
            "translation.json"
        )

        if (!input.exists()) {
            status = "Əvvəl JSON analizi apar."
            return
        }

        loading = true
        translationInfo = ""

        scope.launch {

            try {

                val result = withContext(Dispatchers.IO) {

                    val output = File(
                        context.cacheDir,
                        "translation_translated.json"
                    )

                    val python = Python.getInstance()

                    val module = python.getModule(
                        "gemini_translator"
                    )

                    // Python funksiyasının düzgün çağırılması:
                    // translate(api_key, cache_dir)

                    val response = module.callAttr(
                        "translate",
                        geminiApiKey.trim(),
                        context.cacheDir.absolutePath
                    )

                    if (response == null) {
                        throw Exception(
                            "Python boş cavab qaytardı."
                        )
                    }

                    fun readPythonValue(key: String): String {

                        val value = response.callAttr(
                            "get",
                            key
                        )

                        return value?.toString()
                            ?.takeUnless { it == "None" }
                            ?: ""
                    }

                    val success = readPythonValue("success")
                        .equals("True", ignoreCase = true)

                    val completed = readPythonValue("completed")
                        .ifBlank { "0" }

                    val total = readPythonValue("total")
                        .ifBlank { "0" }

                    val error = readPythonValue("error")
                        .ifBlank {
                            "Naməlum Gemini xətası"
                        }

                    TranslationResult(
                        success = success,
                        completed = completed,
                        total = total,
                        error = error,
                        output = output
                    )
                }

                translationInfo = if (result.success) {

                    """
                    TƏRCÜMƏ TAMAMLANDI

                    Dil: Türkçe

                    Tərcümə edilən mətnlər:
                    ${result.completed} / ${result.total}

                    Nəticə faylı:
                    ${result.output.absolutePath}
                    """.trimIndent()

                } else {

                    """
                    TƏRCÜMƏ DAYANDI

                    Tamamlanan:
                    ${result.completed} / ${result.total}

                    Xəta:
                    ${result.error}

                    Saxlanılan fayl:
                    ${result.output.absolutePath}
                    """.trimIndent()
                }

                status = if (result.success) {
                    "Türk dilinə tərcümə tamamlandı."
                } else {
                    "Tərcümə yarımçıq qaldı."
                }

            } catch (e: Exception) {

                translationInfo = Log.getStackTraceString(e)
                status = "Gemini xətası: ${e.message}"

            } finally {
                loading = false
            }
        }
    }

    // FAYL OXUMA

    fun openFile(file: File) {

        selectedFile = file
        showFileContent = true
        fileContent = "Mətn yüklənir..."
        loading = true

        scope.launch {

            try {

                fileContent = withContext(Dispatchers.IO) {
                    file.readText(Charsets.UTF_8)
                }

                status = "Fayl oxundu: ${file.name}"

            } catch (e: Exception) {

                fileContent = "Oxuma xətası: ${e.message}"
                status = "Fayl oxuna bilmədi."

            } finally {
                loading = false
            }
        }
    }

    BackHandler(enabled = showFileContent) {
        showFileContent = false
        selectedFile = null
        fileContent = ""
    }

    // İNTERFEYS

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
                .padding(12.dp)
        ) {

            Text(
                "RenPy Türkçe Pro",
                fontSize = 25.sp,
                color = Color.White
            )

            Spacer(Modifier.height(10.dp))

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

            Spacer(Modifier.height(12.dp))

            HorizontalDivider(color = Color.DarkGray)

            Text(
                "GEMINI API TƏRCÜMƏ",
                color = Color.White,
                fontSize = 16.sp
            )

            Spacer(Modifier.height(6.dp))

            OutlinedTextField(
                value = geminiApiKey,
                onValueChange = {
                    geminiApiKey = it
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation =
                    PasswordVisualTransformation(),
                label = {
                    Text("Gemini API açarı")
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF448AFF),
                    unfocusedBorderColor = Color.Gray
                )
            )

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = {
                    startGeminiTranslation()
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading && jsonInfo.isNotEmpty()
            ) {
                Text("GEMINI İLƏ TÜRK DİLİNƏ TƏRCÜMƏ ET")
            }

            Spacer(Modifier.height(8.dp))

            Text(
                status,
                color = Color(0xFF80CBC4),
                fontSize = 13.sp
            )

            if (loading) {

                Spacer(Modifier.height(6.dp))

                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!showFileContent) {

                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxWidth()
                        .verticalScroll(
                            rememberScrollState()
                        )
                ) {

                    if (analysisInfo.isNotEmpty()) {
                        Text(
                            analysisInfo,
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }

                    if (decompileInfo.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            decompileInfo,
                            color = Color(0xFFFFD180),
                            fontSize = 11.sp
                        )
                    }

                    if (jsonInfo.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            jsonInfo,
                            color = Color(0xFF80CBC4),
                            fontSize = 12.sp
                        )
                    }

                    if (translationInfo.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            translationInfo,
                            color = Color(0xFF80CBC4),
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "TAPILAN MƏTN FAYLLARI (${extractedFiles.size})",
                    color = Color.White,
                    fontSize = 15.sp
                )

                Spacer(Modifier.height(5.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxWidth()
                ) {

                    items(
                        items = extractedFiles,
                        key = { it.absolutePath }
                    ) { file ->

                        Card(
                            onClick = {
                                openFile(file)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFF202A3A)
                            )
                        ) {

                            Column(
                                modifier = Modifier.padding(12.dp)
                            ) {

                                Text(
                                    file.name,
                                    color = Color.White,
                                    fontSize = 15.sp
                                )

                                Text(
                                    file.parent ?: "",
                                    color = Color.LightGray,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }

            } else {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.SpaceBetween
                ) {

                    Text(
                        "FAYL MƏZMUNU",
                        color = Color.White,
                        fontSize = 17.sp
                    )

                    Text(
                        "GERİ",
                        color = Color(0xFF80CBC4),
                        modifier = Modifier.clickable {
                            showFileContent = false
                            selectedFile = null
                            fileContent = ""
                        }
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    selectedFile?.absolutePath ?: "",
                    color = Color.LightGray,
                    fontSize = 10.sp
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = fileContent,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    placeholder = {
                        Text("Mətn burada görünəcək...")
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF448AFF),
                        unfocusedBorderColor = Color.Gray
                    )
                )
            }
        }
    }
}

// ZIP / APK ÇIXARMA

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
        "xml"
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

                    val outputFile = File(root, safeName)

                    val safePath =
                        outputFile.canonicalPath.startsWith(
                            root.canonicalPath + File.separator
                        ) &&
                        !safeName.split("/").contains("..")

                    if (
                        safePath &&
                        (
                            extension in allowedExtensions ||
                            extension == "rpyc" ||
                            extension == "rpymc"
                        )
                    ) {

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
                                        "Arxiv təhlükəsizlik limitini aşdı."
                                    )
                                }

                                output.write(
                                    buffer,
                                    0,
                                    count
                                )
                            }
                        }

                        when (extension) {

                            "rpyc", "rpymc" -> {
                                rpycCount++
                                rpycFiles.add(outputFile)
                            }

                            "rpa" -> {
                                rpaCount++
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
