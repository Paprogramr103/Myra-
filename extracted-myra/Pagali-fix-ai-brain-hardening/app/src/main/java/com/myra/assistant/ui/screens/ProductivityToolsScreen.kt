package com.myra.assistant.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myra.assistant.service.AccessibilityHelperService
import com.myra.assistant.service.ScreenRecordingService
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

private data class MyraNote(val id: String, val title: String, val body: String)

@Composable
fun ProductivityToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRecordingUri by remember { mutableStateOf<Uri?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(loadNotes(context)) }
    var status by remember { mutableStateOf("आपकी Notes निजी encrypted storage में सेव होती हैं।") }
    var exportText by remember { mutableStateOf("") }
    var exportTitle by remember { mutableStateOf("MYRA Document") }

    val pdfCreator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) status = runCatching { writePdf(context, uri, exportTitle, exportText); "PDF सफलतापूर्वक बनाया गया।" }.getOrElse { "PDF नहीं बन पाया: ${it.message}" }
    }
    val pptCreator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.presentationml.presentation")) { uri ->
        if (uri != null) status = runCatching { writePptx(context, uri, exportTitle, exportText); "PPTX प्रस्तुति बनाई गई।" }.getOrElse { "PPTX नहीं बन पाया: ${it.message}" }
    }
    val pdfReader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) status = runCatching { readPdfInfo(context, uri) }.getOrElse { "PDF पढ़ नहीं पाया: ${it.message}" }
    }

    val ocrImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                status = "तस्वीर से हिंदी और अंग्रेज़ी टेक्स्ट पढ़ा जा रहा है…"
                status = runCatching { recognizeImageText(context, uri) }
                    .fold(
                        onSuccess = { if (it.isBlank()) "तस्वीर में पढ़ने योग्य टेक्स्ट नहीं मिला।" else "तस्वीर से निकला टेक्स्ट:\n${it.take(12000)}" },
                        onFailure = { "OCR नहीं चल पाया: ${it.message ?: "अज्ञात त्रुटि"}" },
                    )
                if (status.startsWith("तस्वीर से निकला टेक्स्ट:")) {
                    exportText = status.substringAfter("तस्वीर से निकला टेक्स्ट:\n")
                    exportTitle = "MYRA OCR"
                }
            }
        }
    }
    val imagePdfCreator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { outputUri ->
        val imageUri = selectedImageUri
        if (outputUri != null && imageUri != null) {
            scope.launch {
                status = withContext(Dispatchers.IO) {
                    runCatching { writeImagePdf(context, imageUri, outputUri) }
                        .fold({ "तस्वीर का PDF सफलतापूर्वक बन गया।" }, { "Image-to-PDF नहीं बन पाया: ${it.message}" })
                }
                selectedImageUri = null
            }
        }
    }
    val imagePdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            imagePdfCreator.launch("MYRA_Image.pdf")
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) status = runCatching { describeFile(context, uri) }.getOrElse { "फ़ाइल नहीं खुली: ${it.message}" }
    }
    val textFileSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) status = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(exportText.toByteArray(Charsets.UTF_8)) } ?: error("फ़ाइल सेव नहीं हो सकी।")
            "Text फ़ाइल सेव हो गई।"
        }.getOrElse { "Text फ़ाइल सेव नहीं हुई: " + it.message }
    }
    val screenCapturePermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val outputUri = pendingRecordingUri
        val permissionData = result.data
        if (result.resultCode == Activity.RESULT_OK && permissionData != null && outputUri != null) {
            val serviceIntent = Intent(context, ScreenRecordingService::class.java).apply {
                action = ScreenRecordingService.ACTION_START
                putExtra(ScreenRecordingService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenRecordingService.EXTRA_RESULT_DATA, permissionData)
                putExtra(ScreenRecordingService.EXTRA_OUTPUT_URI, outputUri.toString())
            }
            runCatching { ContextCompat.startForegroundService(context, serviceIntent) }
                .onSuccess { status = "Screen recording शुरू करने का अनुरोध भेजा गया। रोकने के लिए नीचे Stop दबाएँ।" }
                .onFailure { status = "Screen recording शुरू नहीं हुई: ${it.message}" }
        } else {
            status = "Screen recording की अनुमति नहीं दी गई या फ़ाइल नहीं चुनी गई।"
        }
        pendingRecordingUri = null
    }
    val recordingFileCreator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        pendingRecordingUri = uri
        if (uri != null) {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCapturePermission.launch(manager.createScreenCaptureIntent())
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            status = "चुना गया फ़ोल्डर: ${uri}"
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MYRA Productivity", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onBack) { Text("वापस") }
        }
        Text("Notes, PDF, PPT और आपकी चुनी हुई फ़ाइलों के लिए सुरक्षित टूल।", style = MaterialTheme.typography.bodyMedium)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("नोट्स", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(value = title, onValueChange = { title = it.take(120) }, label = { Text("शीर्षक") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = body, onValueChange = { body = it.take(20000) }, label = { Text("नोट लिखें") }, modifier = Modifier.fillMaxWidth(), minLines = 4)
                Button(onClick = {
                    if (title.isBlank() || body.isBlank()) status = "शीर्षक और नोट दोनों लिखें।"
                    else {
                        val next = (notes.filterNot { it.title.equals(title.trim(), true) } + MyraNote(java.util.UUID.randomUUID().toString(), title.trim(), body.trim())).takeLast(500)
                        status = if (saveNotes(context, next)) { notes = next; title = ""; body = ""; "नोट सुरक्षित रूप से सेव हो गया।" } else "नोट सेव नहीं हो पाया।"
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("नोट सेव करें") }
                notes.takeLast(12).asReversed().forEach { note ->
                    Text(note.title, style = MaterialTheme.typography.titleMedium)
                    Text(note.body.take(220), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { title = note.title; body = note.body }) { Text("खोलें") }
                        Button(onClick = {
                            val next = notes.filterNot { it.id == note.id }
                            if (saveNotes(context, next)) { notes = next; status = "नोट हटाया गया।" } else status = "नोट हट नहीं पाया।"
                        }) { Text("हटाएँ") }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PDF Reader और Creator", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { pdfReader.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) { Text("PDF खोलें और पेज जानकारी पढ़ें") }
                OutlinedTextField(value = exportTitle, onValueChange = { exportTitle = it.take(120) }, label = { Text("PDF शीर्षक") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = exportText, onValueChange = { exportText = it.take(30000) }, label = { Text("PDF सामग्री") }, modifier = Modifier.fillMaxWidth(), minLines = 4)
                Button(onClick = {
                    if (exportText.isBlank()) status = "PDF बनाने के लिए सामग्री लिखें।"
                    else pdfCreator.launch(safeFileName(exportTitle) + ".pdf")
                }, modifier = Modifier.fillMaxWidth()) { Text("PDF बनाएँ") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Image OCR और Image-to-PDF", style = MaterialTheme.typography.titleLarge)
                Text("चुनी हुई तस्वीर से हिंदी/अंग्रेज़ी टेक्स्ट निकालें या पूरी तस्वीर को PDF पेज में बदलें। तस्वीर तभी पढ़ी जाएगी जब आप उसे चुनेंगे।")
                Button(onClick = { ocrImagePicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("तस्वीर से टेक्स्ट निकालें (OCR)")
                }
                Button(onClick = { imagePdfPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("तस्वीर को PDF में बदलें")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PPT Creator", style = MaterialTheme.typography.titleLarge)
                Text("शीर्षक और सामग्री से एक editable PowerPoint (.pptx) फ़ाइल बनाई जाएगी।")
                Button(onClick = {
                    if (exportText.isBlank()) status = "PPT बनाने के लिए सामग्री लिखें।"
                    else pptCreator.launch(safeFileName(exportTitle) + ".pptx")
                }, modifier = Modifier.fillMaxWidth()) { Text("PowerPoint बनाएँ") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Screen Reading और Secure Capture", style = MaterialTheme.typography.titleLarge)
                Text("ये सुविधाएँ MYRA की Accessibility अनुमति चालू होने पर चलेंगी। बैंकिंग/पेमेंट ऐप, editable fields और password fields का टेक्स्ट पढ़ने से रोकने के लिए फ़िल्टर है।")
                Button(onClick = {
                    val visible = AccessibilityHelperService.readCurrentScreenText()
                    status = visible?.let { "वर्तमान स्क्रीन का सुरक्षित टेक्स्ट:\n" + it.take(4000) } ?: "स्क्रीन पढ़ने के लिए Accessibility Service चालू करें या पढ़ने योग्य टेक्स्ट उपलब्ध नहीं है।"
                }, modifier = Modifier.fillMaxWidth()) { Text("वर्तमान स्क्रीन पढ़ें") }
                Button(onClick = {
                    AccessibilityHelperService.captureCurrentScreen { fileName ->
                        status = if (fileName != null) "स्क्रीनशॉट MYRA के private cache में अस्थायी रूप से सेव हुआ: $fileName" else "Screen Capture उपलब्ध नहीं हुआ। Android 11+ और MYRA Accessibility अनुमति जाँचें।"
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("मेरी अनुमति से स्क्रीन कैप्चर करें") }
                Text("स्क्रीनशॉट private cache में रहता है; MYRA उसे अपने-आप upload या share नहीं करती।")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Screen Recording", style = MaterialTheme.typography.titleLarge)
                Text("Android की screen-sharing अनुमति के बाद वीडियो चुनी हुई फ़ाइल में सेव होगा। यह सुविधा microphone/audio रिकॉर्ड नहीं करती।")
                Button(onClick = { recordingFileCreator.launch("MYRA_Screen_Recording.mp4") }, modifier = Modifier.fillMaxWidth()) {
                    Text("मेरी अनुमति से Screen Recording शुरू करें")
                }
                Button(onClick = {
                    context.startService(Intent(context, ScreenRecordingService::class.java).setAction(ScreenRecordingService.ACTION_STOP))
                    status = "Screen recording रोकने का अनुरोध भेजा गया। फ़ाइल सेव होने के लिए कुछ सेकंड दें।"
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("Screen Recording रोकें")
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("File Management", style = MaterialTheme.typography.titleLarge)
                Text("Android के system file picker से ही फ़ाइल/फ़ोल्डर चुनें। MYRA को पूरी storage का छिपा access नहीं मिलता।")
                Button(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("फ़ाइल चुनें / खोलें") }
                Button(onClick = {
                    if (exportText.isBlank()) status = "पहले ऊपर सामग्री लिखें।" else textFileSaver.launch(safeFileName(exportTitle) + ".txt")
                }, modifier = Modifier.fillMaxWidth()) { Text("Text फ़ाइल बनाएँ / सेव करें") }
                Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("अपना फ़ोल्डर चुनें") }
            }
        }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
    }
}


private suspend fun recognizeImageText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val image = InputImage.fromFilePath(context, uri)
    val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    try {
        val latinText = awaitMlTask(latin.process(image)).text.trim()
        val devanagariText = awaitMlTask(devanagari.process(image)).text.trim()
        listOf(devanagariText, latinText)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n\n")
    } finally {
        latin.close()
        devanagari.close()
    }
}

private suspend fun <T> awaitMlTask(task: Task<T>): T = suspendCancellableCoroutine { continuation ->
    task.addOnSuccessListener { value ->
        if (continuation.isActive) continuation.resume(value)
    }.addOnFailureListener { error ->
        if (continuation.isActive) continuation.resumeWithException(error)
    }
}

private fun writeImagePdf(context: Context, imageUri: Uri, outputUri: Uri) {
    // Decode bounds first, then sample large camera photos to avoid excessive heap use.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(imageUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        ?: error("चुनी हुई तस्वीर नहीं पढ़ी जा सकी।")
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("तस्वीर का आकार पढ़ा नहीं जा सका।")
    val maxDimension = 1800
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
        sampleSize *= 2
    }
    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    }
    val bitmap = context.contentResolver.openInputStream(imageUri)?.use {
        BitmapFactory.decodeStream(it, null, decodeOptions)
    } ?: error("चुनी हुई तस्वीर decode नहीं हो सकी।")
    val document = PdfDocument()
    try {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 24f
        val scale = minOf((pageWidth - margin * 2) / bitmap.width.toFloat(), (pageHeight - margin * 2) / bitmap.height.toFloat())
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val left = (pageWidth - drawWidth) / 2f
        val top = (pageHeight - drawHeight) / 2f
        val page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(left, top, left + drawWidth, top + drawHeight), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        document.finishPage(page)
        context.contentResolver.openOutputStream(outputUri)?.use { document.writeTo(it) }
            ?: error("PDF destination में लिखने की अनुमति नहीं मिली।")
    } finally {
        document.close()
        bitmap.recycle()
    }
}

private fun securePrefs(context: Context) = runCatching {
    val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    EncryptedSharedPreferences.create(context, "myra_private_notes", master, EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
}.getOrThrow()

private fun loadNotes(context: Context): List<MyraNote> = runCatching {
    val raw = securePrefs(context).getString("items", "[]") ?: "[]"
    val array = JSONArray(raw)
    (0 until array.length()).mapNotNull { i ->
        val item = array.optJSONObject(i) ?: return@mapNotNull null
        MyraNote(item.optString("id"), item.optString("title"), item.optString("body"))
            .takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
    }.takeLast(500)
}.getOrDefault(emptyList())

private fun saveNotes(context: Context, notes: List<MyraNote>): Boolean = runCatching {
    val array = JSONArray()
    notes.takeLast(500).forEach { array.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)) }
    securePrefs(context).edit().putString("items", array.toString()).commit()
}.getOrDefault(false)

private fun safeFileName(raw: String): String = raw.trim().replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').take(60).ifBlank { "MYRA_Document" }

private fun writePdf(context: Context, uri: Uri, title: String, text: String) {
    val pdf = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; color = android.graphics.Color.BLACK }
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; isFakeBoldText = true; color = android.graphics.Color.BLACK }
    val lines = mutableListOf<String>()
    text.lines().forEach { raw ->
        var remaining = raw
        if (remaining.isBlank()) lines += "" else while (remaining.isNotEmpty()) {
            val count = paint.breakText(remaining, true, 520f, null).coerceAtLeast(1)
            lines += remaining.take(count)
            remaining = remaining.drop(count)
        }
    }
    var index = 0
    var pageNumber = 0
    while (index < lines.size || pageNumber == 0) {
        pageNumber++
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        page.canvas.drawText(title.take(70), 40f, 55f, titlePaint)
        var y = 88f
        while (index < lines.size && y < pageHeight - 48) {
            page.canvas.drawText(lines[index].take(110), 40f, y, paint)
            y += 18f
            index++
        }
        pdf.finishPage(page)
    }
    context.contentResolver.openOutputStream(uri)?.use { pdf.writeTo(it) } ?: error("फ़ाइल में लिखने की अनुमति नहीं मिली।")
    pdf.close()
}

private fun readPdfInfo(context: Context, uri: Uri): String {
    val name = describeFile(context, uri)
    val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("PDF फ़ाइल नहीं खुली।")
    pfd.use {
        val renderer = android.graphics.pdf.PdfRenderer(it)
        val pages = renderer.pageCount
        renderer.close()
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }
        return "$name\nPDF Reader: कुल $pages पेज मिले। अगर PDF viewer उपलब्ध है तो वह खोल दिया गया है।"
    }
}

private fun describeFile(context: Context, uri: Uri): String {
    var name = "चुनी गई फ़ाइल"
    var size = -1L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
        }
    }
    return if (size >= 0) "$name (${size} bytes)" else name
}

private fun writePptx(context: Context, uri: Uri, title: String, text: String) {
    val output = context.contentResolver.openOutputStream(uri) ?: error("PPTX destination नहीं खुला।")
    output.use { stream ->
        ZipOutputStream(stream).use { zip ->
            fun entry(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val escapedTitle = xml(title)
            val escapedBody = xml(text)
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/><Override PartName="/ppt/slides/slide1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/></Types>""")
            entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/></Relationships>""")
            entry("ppt/presentation.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst><p:sldSz cx="9144000" cy="5143500" type="wide"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
            entry("ppt/_rels/presentation.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/></Relationships>""")
            entry("ppt/slides/slide1.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr><p:sp><p:nvSpPr><p:cNvPr id="2" name="Title and Content"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="hi-IN" sz="3000" b="1"/><a:t>$escapedTitle</a:t></a:r><a:endParaRPr lang="hi-IN"/></a:p><a:p><a:r><a:rPr lang="hi-IN" sz="1800"/><a:t>$escapedBody</a:t></a:r><a:endParaRPr lang="hi-IN"/></a:p></p:txBody></p:sp></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>""")
        }
    }
}

private fun xml(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
