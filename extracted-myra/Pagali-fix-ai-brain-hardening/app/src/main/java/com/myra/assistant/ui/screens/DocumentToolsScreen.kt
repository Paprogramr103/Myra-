package com.myra.assistant.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DocumentToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var extractedText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("फोटो चुनें। MYRA उसमें मौजूद टेक्स्ट पढ़ सकती है या उसे PDF में सेव कर सकती है।") }
    var busy by remember { mutableStateOf(false) }
    var pendingPdf by remember { mutableStateOf<ByteArray?>(null) }

    val savePdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { destination ->
        val bytes = pendingPdf
        pendingPdf = null
        if (destination != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(destination)?.use { it.write(bytes) }
                    ?: error("PDF destination could not be opened.")
            }.onSuccess { status = "PDF चुनी गई जगह पर सेव हो गई।" }
                .onFailure { status = "PDF सेव नहीं हुई: ${it.message}" }
        } else if (destination == null) {
            status = "PDF सेव करना रद्द किया गया।"
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            extractedText = ""
            busy = true
            status = "फोटो पढ़ी जा रही है…"
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                            ?: error("Selected image could not be decoded.")
                    }
                }
                decoded.onSuccess { bitmap ->
                    selectedBitmap = bitmap
                    status = "फोटो तैयार है। अब OCR या PDF चुनें।"
                }.onFailure { error ->
                    selectedBitmap = null
                    status = "फोटो नहीं खुली: ${error.message}"
                }
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("MYRA Document Tools", style = MaterialTheme.typography.titleLarge)
        }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { pickImage.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Image, contentDescription = null)
            Text("  फोटो / दस्तावेज़ चुनें")
        }
        selectedBitmap?.let { bitmap ->
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Selected document image",
                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val bitmap = selectedBitmap
                    if (bitmap == null) {
                        status = "पहले फोटो चुनें।"
                    } else {
                        busy = true
                        status = "Devanagari text is being recognized…"
                        val recognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
                        recognizer.process(InputImage.fromBitmap(bitmap, 0))
                            .addOnSuccessListener { result ->
                                extractedText = result.text
                                status = if (result.text.isBlank()) "No Devanagari text found." else "Devanagari text recognized."
                                busy = false
                                recognizer.close()
                            }
                            .addOnFailureListener { error ->
                                status = "Devanagari OCR failed: ${error.message ?: "unknown error"}"
                                busy = false
                                recognizer.close()
                            }
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = !busy && selectedBitmap != null,
            ) { Text("Devanagari OCR") }
            Button(
                onClick = {
                    val bitmap = selectedBitmap
                    if (bitmap == null) {
                        status = "पहले फोटो चुनें।"
                    } else {
                        busy = true
                        status = "English text पढ़ा जा रहा है…"
                        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        recognizer.process(InputImage.fromBitmap(bitmap, 0))
                            .addOnSuccessListener { result ->
                                extractedText = result.text
                                status = if (result.text.isBlank()) "पढ़ने योग्य टेक्स्ट नहीं मिला।" else "टेक्स्ट पढ़ लिया गया।"
                                busy = false
                                recognizer.close()
                            }
                            .addOnFailureListener { error ->
                                status = "OCR विफल हुआ: ${error.message ?: "unknown error"}"
                                busy = false
                                recognizer.close()
                            }
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = !busy && selectedBitmap != null,
            ) { Text("English OCR") }
        }
        Button(
            onClick = {
                val bitmap = selectedBitmap
                if (bitmap == null) {
                    status = "पहले फोटो चुनें।"
                } else {
                    busy = true
                    status = "PDF तैयार की जा रही है…"
                    scope.launch {
                        val generated = withContext(Dispatchers.Default) {
                            runCatching {
                                val document = PdfDocument()
                                try {
                                    val pageInfo = PdfDocument.PageInfo.Builder(
                                        bitmap.width.coerceAtLeast(1),
                                        bitmap.height.coerceAtLeast(1),
                                        1,
                                    ).create()
                                    val page = document.startPage(pageInfo)
                                    page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                                    document.finishPage(page)
                                    val output = ByteArrayOutputStream()
                                    document.writeTo(output)
                                    output.toByteArray()
                                } finally {
                                    document.close()
                                }
                            }
                        }
                        generated.onSuccess { bytes ->
                            pendingPdf = bytes
                            status = "PDF तैयार है। सेव करने की जगह चुनें।"
                            savePdf.launch("MYRA_Document_${System.currentTimeMillis()}.pdf")
                        }.onFailure { error ->
                            status = "PDF नहीं बन सकी: ${error.message}"
                        }
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && selectedBitmap != null,
        ) {
            Icon(Icons.Default.Description, contentDescription = null)
            Text(" PDF बनाएँ और सेव करें")
        }
        if (busy) CircularProgressIndicator()
        if (extractedText.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(extractedText, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
