
package com.renpy.turkce

import android.os.Bundle
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

    var extractedFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var rpycFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var selectedFile by remember { mutableStateOf<String?>(null) }
    var fileContent by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Oyun seçilməyib") }
    var loading by remember { mutableStateOf(false) }
    var analysisInfo by remember { mutableStateOf("") }
    var decompileInfo by remember { mutableStateOf("") }

    val archivePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            loading = true
            extractedFiles = emptyList()
            rpycFiles = emptyList()
            fileContent = ""
            selectedFile = null
            analysisInfo = ""
            decompileInfo = ""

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

    fun startDecompilation() {
        if (rpycFiles.isEmpty()) {
            status = "RPYC faylı tapılmadı."
            return
        }

        loading = true
        decompileInfo = ""

        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val input = File(context.cacheDir, "renpy_extracted")
                    val output = File(context.cacheDir, "renpy_decompiled")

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

                    val generatedFiles = output.walkTopDown()
                        .filter {
                            it.isFile &&
                            it.extension.equals("rpy", ignoreCase = true)
                        }
                        .toList()

                    Triple(pythonResult, generatedFiles, output)
                }

                extractedFiles = (
                    extractedFiles + result.second
                ).distinctBy { it.absolutePath }

                decompileInfo = """
                    PYTHON NƏTİCƏSİ:

                    ${result.first}

                    Yaradılan RPY faylları: ${result.second.size}
                """.trimIndent()

                status = "Dekom­pilyasiya yoxlaması tamamlandı."

            } catch (e: Exception) {
                decompileInfo = Log.getStackTraceString(e)
                status = "Python xətası: ${e.message}"
            } finally {
                loading = false
            }
        }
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
                .padding(16.dp)
        ) {
            Text(
                "RenPy Türkçe Pro",
                fontSize = 25.sp,
                color = Color.White
            )

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    archivePicker.launch(arrayOf("*/*"))
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading
            ) {
                Text("ZIP / APK FAYLI SEÇ")
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { startDecompilation() },
                enabled = !loading && rpycFiles.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("RPYC FAYLLARINI AÇ (${rpycFiles.size})")
            }

            Spacer(Modifier.height(12.dp))

            Text(status, color = Color(0xFF80CBC4))

            if (analysisInfo.isNotEmpty()) {
                Text(
                    analysisInfo,
                    color = Color.White,
                    fontSize = 14.sp
                )
            }

            if (decompileInfo.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    decompileInfo,
                    color = Color(0xFFFFD180),
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                "TAPILAN MƏTN FAYLLARI",
                color = Color.White
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(extractedFiles) { file ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                selectedFile = file.name
                                loading = true

                                scope.launch {
                                    try {
                                        fileContent = withContext(Dispatchers.IO) {
                                            file.readText(Charsets.UTF_8)
                                        }
                                        status = "Fayl oxundu."
                                    } catch (e: Exception) {
                                        fileContent =
                                            "Oxuma xətası: ${e.message}"
                                    } finally {
                                        loading = false
                                    }
                                }
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF202A3A)
                        )
                    ) {
                        Text(
                            file.name,
                            color = Color.White,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (loading) {
                CircularProgressIndicator()
            }

            selectedFile?.let {
                Text(
                    "Seçilmiş fayl: $it",
                    color = Color(0xFF80CBC4)
                )
            }

            Text("FAYL MƏZMUNU", color = Color.White)

            OutlinedTextField(
                value = fileContent,
                onValueChange = {},
                readOnly = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                placeholder = {
                    Text("Mətn burada görünəcək...")
                }
            )
        }
    }
}

suspend fun extractArchive(
    context: android.content.Context,
    uri: Uri
): ExtractResult = withContext(Dispatchers.IO) {

    val root = File(context.cacheDir, "renpy_extracted")

    root.deleteRecursively()
    root.mkdirs()

    val textFiles = mutableListOf<File>()
    val rpycFiles = mutableListOf<File>()

    var rpycCount = 0
    var rpaCount = 0
    var totalCount = 0
    var totalBytes = 0L

    val allowedExtensions = setOf(
        "rpy", "txt", "json", "xml"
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
                        ".", ""
                    ).lowercase()

                    val outputFile = File(root, safeName)

                    val safePath =
                        outputFile.canonicalPath.startsWith(
                            root.canonicalPath + File.separator
                        ) && !safeName.split("/").contains("..")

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

                                output.write(buffer, 0, count)
                            }
                        }

                        when (extension) {
                            "rpyc", "rpymc" -> {
                                rpycCount++
                                rpycFiles.add(outputFile)
                            }

                            else -> textFiles.add(outputFile)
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
