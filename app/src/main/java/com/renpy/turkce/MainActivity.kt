package com.renpy.turkce

import android.os.Bundle
import android.content.Intent
import android.net.Uri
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
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

data class ExtractResult(
    val textFiles: List<File>,
    val rpycCount: Int,
    val rpaCount: Int,
    val totalCount: Int
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    var selectedFile by remember {
        mutableStateOf<String?>(null)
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

    // ZIP və APK seçimi
    val archivePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->

        if (uri != null) {

            loading = true
            fileContent = ""
            selectedFile = null
            extractedFiles = emptyList()
            analysisInfo = ""

            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        extractArchive(context, uri)
                    }

                    extractedFiles = result.textFiles

                    analysisInfo = """
                        ANALİZ TAMAMLANDI

                        Ümumi fayl sayı: ${result.totalCount}
                        Oxuna bilən mətn faylları: ${result.textFiles.size}
                        RPYС faylları: ${result.rpycCount}
                        RPA arxivləri: ${result.rpaCount}
                    """.trimIndent()

                    status = "Arxiv uğurla açıldı."

                } catch (e: Exception) {
                    status = "Xəta: ${e.message}"
                }

                loading = false
            }
        }
    }

    // Qovluq seçimi
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->

        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )

                val folder = DocumentFile.fromTreeUri(context, uri)

                extractedFiles = folder?.listFiles()
                    ?.filter {
                        it.isFile &&
                        it.name?.substringAfterLast(".", "")
                            ?.lowercase() in listOf(
                                "rpy", "txt", "json", "xml"
                            )
                    }
                    ?.mapNotNull { document ->
                        // Qovluqdakı fayllar aşağıda ayrıca oxunacaq.
                        // Bu versiyada arxivdən çıxarılan fayllar əsas siyahıdır.
                        null
                    } ?: emptyList()

                status = "Qovluq seçildi. Arxiv seçimi ilə faylları analiz edə bilərsən."

            } catch (e: Exception) {
                status = "Qovluq xətası: ${e.message}"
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("ZIP / APK FAYLI SEÇ")
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    folderPicker.launch(null)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("OYUN QOVLUĞUNU SEÇ")
            }

            Spacer(Modifier.height(12.dp))

            Text(
                status,
                color = Color(0xFF80CBC4)
            )

            Spacer(Modifier.height(8.dp))

            if (analysisInfo.isNotEmpty()) {
                Text(
                    analysisInfo,
                    color = Color.White,
                    fontSize = 14.sp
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

                                loading = true
                                selectedFile = file.name

                                scope.launch {
                                    try {
                                        fileContent = withContext(
                                            Dispatchers.IO
                                        ) {
                                            file.readText(Charsets.UTF_8)
                                        }

                                        status = "Fayl oxundu."

                                    } catch (e: Exception) {
                                        fileContent = "Oxuma xətası: ${e.message}"
                                    }

                                    loading = false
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

            Text(
                "FAYL MƏZMUNU",
                color = Color.White
            )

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

// ZIP və APK arxivindən faylların çıxarılması
suspend fun extractArchive(
    context: android.content.Context,
    uri: Uri
): ExtractResult = withContext(Dispatchers.IO) {

    val root = File(context.cacheDir, "renpy_extracted")

    root.deleteRecursively()
    root.mkdirs()

    val textFiles = mutableListOf<File>()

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

                    val name = entry.name
                        .replace('\\', '/')

                    val extension = name
                        .substringAfterLast(".", "")
                        .lowercase()

                    if (extension == "rpyc") {
                        rpycCount++
                    }

                    if (extension == "rpa") {
                        rpaCount++
                    }

                    val safeName = name.removePrefix("/")

                    val outputFile = File(root, safeName)
                    val canonicalRoot = root.canonicalPath + File.separator
                    val canonicalOutput = outputFile.canonicalPath

                    val safePath = canonicalOutput.startsWith(canonicalRoot) &&
                        !safeName.split("/").contains("..")

                    if (
                        safePath &&
                        extension in allowedExtensions
                    ) {

                        outputFile.parentFile?.mkdirs()

                        var written = 0L

                        outputFile.outputStream().use { output ->

                            val buffer = ByteArray(8192)
                            var count: Int

                            while (zip.read(buffer).also { count = it } != -1) {

                                written += count
                                totalBytes += count

                                if (
                                    written > 20L * 1024 * 1024 ||
                                    totalBytes > 200L * 1024 * 1024
                                ) {
                                    throw Exception(
                                        "Arxiv çox böyükdür. Təhlükəsizlik limiti aşıldı."
                                    )
                                }

                                output.write(buffer, 0, count)
                            }
                        }

                        textFiles.add(outputFile)
                    }
                }

                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

    } ?: throw Exception("Fayl açıla bilmədi.")

    ExtractResult(
        textFiles = textFiles,
        rpycCount = rpycCount,
        rpaCount = rpaCount,
        totalCount = totalCount
    )
}
