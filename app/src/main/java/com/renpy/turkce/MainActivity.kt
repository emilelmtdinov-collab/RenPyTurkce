
package com.renpy.turkce

import android.os.Bundle
import android.content.Intent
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

    var selectedFolder by remember {
        mutableStateOf<DocumentFile?>(null)
    }

    var files by remember {
        mutableStateOf<List<DocumentFile>>(emptyList())
    }

    var selectedFile by remember {
        mutableStateOf<String?>(null)
    }

    var fileContent by remember {
        mutableStateOf("")
    }

    var status by remember {
        mutableStateOf("Oyun qovluğu seçilməyib")
    }

    var loading by remember {
        mutableStateOf(false)
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->

        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )

                selectedFolder = DocumentFile.fromTreeUri(context, uri)

                files = selectedFolder?.listFiles()
                    ?.filter {
                        it.isFile &&
                        it.name?.endsWith(".rpy", ignoreCase = true) == true
                    } ?: emptyList()

                status = "Tapılan .rpy faylları: ${files.size}"
                fileContent = ""
                selectedFile = null

            } catch (e: Exception) {
                status = "Qovluq seçilərkən xəta: ${e.message}"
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
                text = "RenPy Türkçe Pro",
                fontSize = 25.sp,
                color = Color.White
            )

            Spacer(Modifier.height(16.dp))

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
                text = status,
                color = Color(0xFF80CBC4)
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = "OYUN FAYLLARI",
                color = Color.White
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {

                items(files) { file ->

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {

                                loading = true
                                selectedFile = file.name

                                scope.launch {
                                    try {
                                        val content = withContext(
                                            Dispatchers.IO
                                        ) {
                                            context.contentResolver
                                                .openInputStream(file.uri)
                                                ?.bufferedReader(Charsets.UTF_8)
                                                ?.use { it.readText() }
                                                ?: "Fayl oxunmadı."
                                        }

                                        fileContent = content
                                        status = "Fayl uğurla oxundu."

                                    } catch (e: Exception) {
                                        fileContent =
                                            "Xəta: ${e.message}"

                                        status =
                                            "Fayl oxunarkən xəta baş verdi."
                                    }

                                    loading = false
                                }
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF202A3A)
                        )
                    ) {

                        Text(
                            text = file.name ?: "Naməlum fayl",
                            color = Color.White,
                            modifier = Modifier.padding(15.dp)
                        )
                    }
                }
            }

            if (loading) {
                CircularProgressIndicator()
            }

            selectedFile?.let {
                Text(
                    text = "Seçilmiş fayl: $it",
                    color = Color(0xFF80CBC4)
                )
            }

            Text(
                text = "FAYL MƏZMUNU",
                color = Color.White,
                fontSize = 16.sp
            )

            OutlinedTextField(
                value = fileContent,
                onValueChange = {},
                readOnly = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                placeholder = {
                    Text("Oxunan mətn burada görünəcək...")
                }
            )

            Spacer(Modifier.height(10.dp))

            Button(
                onClick = {
                    status = if (selectedFile != null) {
                        "Fayl oxunub. Növbəti mərhələyə hazırdır."
                    } else {
                        "Əvvəlcə fayl seç."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("FAYLLARI ANALİZ ET")
            }
        }
    }
}
