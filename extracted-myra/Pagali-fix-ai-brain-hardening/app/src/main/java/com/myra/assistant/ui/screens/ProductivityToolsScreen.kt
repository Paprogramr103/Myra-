package com.myra.assistant.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myra.assistant.service.AccessibilityHelperService
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private data class MyraNote(val id: String, val title: String, val body: String)
private data class PdfPageResult(val pageCount: Int, val bitmap: Bitmap, val recognizedText: String)
private data class StorageSnapshot(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
}
private data class TreeFileEntry(val documentId: String, val name: String, val sizeBytes: Long)
private data class TreeStorageSnapshot(val fileCount: Int, val folderCount: Int, val totalBytes: Long, val extensionCounts: Map<String, Int>, val truncated: Boolean, val entries: List<TreeFileEntry>)

@Composable
fun ProductivityToolsScreen(onBack: () -> Unit, initialFileQuery: String = "") {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(loadNotes(context)) }
    var status by remember { mutableStateOf("आपकी Notes निजी encrypted storage में सेव होती हैं।") }
    var exportText by remember { mutableStateOf("") }
    var exportTitle by remember { mutableStateOf("MYRA Document") }
    val scope = rememberCoroutineScope()
    var selectedPdfUri by remember { mutableStateOf<Uri?>(null) }
    var pdfPageCount by remember { mutableStateOf(0) }
    var pdfPageIndex by remember { mutableStateOf(0) }
    var pdfPageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pdfOcrText by remember { mutableStateOf("") }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var renameValue by remember { mutableStateOf("") }
    var destinationFolderUri by remember { mutableStateOf<Uri?>(null) }
    var newFolderName by remember { mutableStateOf("") }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var storageSnapshot by remember { mutableStateOf(readStorageSnapshot()) }
    var treeStorageSnapshot by remember { mutableStateOf<TreeStorageSnapshot?>(null) }
    var isScanningStorage by remember { mutableStateOf(false) }
    var fileSearchQuery by remember { mutableStateOf(initialFileQuery) }

    fun loadPdfPage(uri: Uri, pageIndex: Int) {
        scope.launch {
            status = "PDF पेज ${pageIndex + 1} पढ़ा जा रहा है…"
            runCatching { withContext(Dispatchers.IO) { renderAndRecognizePdfPage(context, uri, pageIndex) } }
                .onSuccess { page ->
                    pdfPageCount = page.pageCount
                    pdfPageIndex = pageIndex
                    pdfPageBitmap = page.bitmap
                    pdfOcrText = page.recognizedText
                    status = "PDF पेज ${pageIndex + 1}/${page.pageCount} तैयार है। OCR डिवाइस पर हुआ।"
                }
                .onFailure { status = "PDF पेज नहीं पढ़ा जा सका: ${it.message}" }
        }
    }

    DisposableEffect(pdfPageBitmap) {
        onDispose { pdfPageBitmap?.recycle() }
    }

    val pdfCreator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) status = runCatching { writePdf(context, uri, exportTitle, exportText); "PDF सफलतापूर्वक बनाया गया।" }.getOrElse { "PDF नहीं बन पाया: ${it.message}" }
    }
    val pptCreator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.presentationml.presentation")) { uri ->
        if (uri != null) status = runCatching { writePptx(context, uri, exportTitle, exportText); "PPTX प्रस्तुति बनाई गई।" }.getOrElse { "PPTX नहीं बन पाया: ${it.message}" }
    }
    val pdfReader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedPdfUri = uri
            loadPdfPage(uri, 0)
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedFileUri = uri
            status = runCatching { describeFile(context, uri) }.getOrElse { "फ़ाइल नहीं खुली: ${it.message}" }
            selectedFileName = runCatching { displayName(context, uri) }.getOrDefault("")
            renameValue = selectedFileName
        }
    }
    val textFileSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) status = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(exportText.toByteArray(Charsets.UTF_8)) } ?: error("फ़ाइल सेव नहीं हो सकी।")
            "Text फ़ाइल सेव हो गई।"
        }.getOrElse { "Text फ़ाइल सेव नहीं हुई: " + it.message }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            destinationFolderUri = uri
            status = "Move के लिए गंतव्य फ़ोल्डर चुना गया।"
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
                Button(onClick = { pdfReader.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) { Text("PDF खोलें और पेज-दर-पेज पढ़ें") }
                if (pdfPageCount > 0 && pdfPageBitmap != null) {
                    Text("पेज ${pdfPageIndex + 1} / $pdfPageCount", style = MaterialTheme.typography.titleMedium)
                    Image(bitmap = pdfPageBitmap!!.asImageBitmap(), contentDescription = "PDF पेज ${pdfPageIndex + 1}", modifier = Modifier.fillMaxWidth().height(360.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { selectedPdfUri?.let { loadPdfPage(it, (pdfPageIndex - 1).coerceAtLeast(0)) } }, enabled = pdfPageIndex > 0) { Text("पिछला पेज") }
                        Button(onClick = { selectedPdfUri?.let { loadPdfPage(it, (pdfPageIndex + 1).coerceAtMost(pdfPageCount - 1)) } }, enabled = pdfPageIndex < pdfPageCount - 1) { Text("अगला पेज") }
                    }
                    Text("Hindi + English OCR", style = MaterialTheme.typography.titleSmall)
                    Text(pdfOcrText.ifBlank { "इस पेज पर पढ़ने योग्य टेक्स्ट नहीं मिला।" }, style = MaterialTheme.typography.bodySmall)
                }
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
                Text("PPT Creator", style = MaterialTheme.typography.titleLarge)
                Text("लंबी सामग्री को अपने-आप कई स्लाइड में बाँटकर editable PowerPoint (.pptx) बनाया जाएगा।")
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
                Text("Storage Overview", style = MaterialTheme.typography.titleLarge)
                val snapshot = storageSnapshot
                if (snapshot == null) {
                    Text("Android internal storage usage उपलब्ध नहीं हुआ।", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("कुल: ${formatBytes(snapshot.totalBytes)}  •  उपयोग: ${formatBytes(snapshot.usedBytes)}  •  खाली: ${formatBytes(snapshot.freeBytes)}")
                }
                Text("यह Android के internal data partition का अनुमान है; SD card और सभी media folders का पूर्ण हिसाब नहीं है।", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { storageSnapshot = readStorageSnapshot() }, modifier = Modifier.fillMaxWidth()) { Text("Storage फिर से जाँचें") }
                Button(onClick = {
                    val tree = destinationFolderUri
                    if (tree == null) status = "पहले नीचे File Management में फ़ोन की Internal Storage या SD card का root folder चुनें।"
                    else scope.launch {
                        isScanningStorage = true
                        status = "चुने हुए storage folder और उसके subfolders की जाँच हो रही है…"
                        val result = withContext(Dispatchers.IO) { scanStorageTree(context, tree) }
                        treeStorageSnapshot = result.getOrNull()
                        status = result.fold({ if (it.truncated) "50,000 entries की सुरक्षित सीमा पूरी हुई; परिणाम आंशिक है।" else "चुने हुए folder का scan पूरा हुआ।" }, { "Storage scan नहीं हो सका: ${it.message}" })
                        isScanningStorage = false
                    }
                }, enabled = !isScanningStorage, modifier = Modifier.fillMaxWidth()) { Text(if (isScanningStorage) "Storage scan हो रहा है…" else "चुने हुए Internal / SD folder का पूरा scan") }
                treeStorageSnapshot?.let { result ->
                    Text("चुने folder में: ${result.folderCount} folders • ${result.fileCount} files • ${formatBytes(result.totalBytes)} कुल फ़ाइल आकार")
                    Text("फ़ाइल प्रकार: " + result.extensionCounts.entries.sortedByDescending { it.value }.take(12).joinToString { "${it.key}: ${it.value}" }, style = MaterialTheme.typography.bodySmall)
                    if (result.truncated) Text("सीमा के कारण कुछ entries छूट सकती हैं।", color = MaterialTheme.colorScheme.error)
                }
                Text("पूरे फोन/SD card का scan करने के लिए Android picker में संबंधित storage का root चुनें। Android अनुमति के बिना दूसरे folders नहीं पढ़े जाएँगे।", style = MaterialTheme.typography.bodySmall)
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
                Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("फ़ोल्डर चुनें / प्रबंधित करें") }
                OutlinedTextField(value = fileSearchQuery, onValueChange = { fileSearchQuery = it.take(120) }, label = { Text("चुने storage में फ़ाइल खोजें") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                treeStorageSnapshot?.let { snapshot ->
                    val matches = snapshot.entries.filter { fileSearchQuery.isBlank() || it.name.contains(fileSearchQuery.trim(), ignoreCase = true) }.take(12)
                    Text(if (matches.isEmpty()) "कोई मिलती हुई फ़ाइल नहीं मिली।" else "मिलती हुई फ़ाइलें (अधिकतम 12):", style = MaterialTheme.typography.titleSmall)
                    matches.forEach { entry ->
                        TextButton(onClick = {
                            val tree = destinationFolderUri
                            if (tree != null) {
                                selectedFileUri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.documentId)
                                selectedFileName = entry.name
                                renameValue = entry.name
                                status = "${entry.name} चुनी गई। अब Rename, Move या Delete से पहले विवरण जाँचें।"
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("${entry.name}  •  ${formatBytes(entry.sizeBytes)}") }
                    }
                }
                if (destinationFolderUri != null) {
                    OutlinedTextField(value = newFolderName, onValueChange = { newFolderName = it.take(80) }, label = { Text("नए फ़ोल्डर का नाम") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        val tree = destinationFolderUri
                        val cleanName = newFolderName.trim().replace("/", "_").replace("\\", "_")
                        if (tree == null || cleanName.isBlank()) status = "पहले फ़ोल्डर चुनें और नया नाम लिखें।"
                        else runCatching {
                            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                            DocumentsContract.createDocument(context.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, cleanName)
                        }.onSuccess { created ->
                            if (created == null) status = "इस provider में नया फ़ोल्डर बनाना उपलब्ध नहीं है।"
                            else { newFolderName = ""; status = "नया फ़ोल्डर बनाया गया।" }
                        }.onFailure { status = "फ़ोल्डर नहीं बन पाया: ${it.message}" }
                    }, modifier = Modifier.fillMaxWidth()) { Text("नया फ़ोल्डर बनाएँ") }
                }
                if (selectedFileUri != null) {
                    Text("चुनी गई फ़ाइल: $selectedFileName", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(value = renameValue, onValueChange = { renameValue = it.take(180) }, label = { Text("नया फ़ाइल नाम") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        val uri = selectedFileUri
                        if (uri == null || renameValue.isBlank()) status = "पहले फ़ाइल चुनें और नया नाम लिखें।"
                        else runCatching { DocumentsContract.renameDocument(context.contentResolver, uri, renameValue.trim()) }
                            .onSuccess { renamed ->
                                if (renamed == null) status = "यह फ़ाइल provider rename की अनुमति नहीं देता।"
                                else { selectedFileUri = renamed; selectedFileName = renameValue.trim(); status = "फ़ाइल का नाम बदल गया।" }
                            }.onFailure { status = "Rename नहीं हो पाया: ${it.message}" }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Rename करें") }
                    Button(onClick = { showDeleteConfirmation = true }, modifier = Modifier.fillMaxWidth()) { Text("चुनी गई फ़ाइल हटाएँ") }
                    Button(onClick = {
                        val source = selectedFileUri
                        val targetTree = destinationFolderUri
                        if (source == null || targetTree == null) status = "पहले फ़ाइल और गंतव्य फ़ोल्डर दोनों चुनें।"
                        else runCatching {
                            val sourceId = DocumentsContract.getDocumentId(source)
                            val parentId = sourceId.substringBeforeLast('/', "")
                            require(parentId.isNotBlank()) { "इस provider में source folder नहीं मिला।" }
                            val sourceParent = DocumentsContract.buildDocumentUri(source.authority, parentId)
                            val targetParent = DocumentsContract.buildDocumentUriUsingTree(targetTree, DocumentsContract.getTreeDocumentId(targetTree))
                            DocumentsContract.moveDocument(context.contentResolver, source, sourceParent, targetParent)
                        }.onSuccess { moved ->
                            if (moved == null) status = "यह provider Move सपोर्ट नहीं करता।"
                            else { selectedFileUri = moved; status = "फ़ाइल चुने गए फ़ोल्डर में Move हुई।" }
                        }.onFailure { status = "Move उपलब्ध नहीं हुआ: ${it.message}" }
                    }, modifier = Modifier.fillMaxWidth()) { Text("चुने फ़ोल्डर में Move करें") }
                }
            }
        }
        if (showDeleteConfirmation) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirmation = false },
                title = { Text("फ़ाइल हटाएँ?") },
                text = { Text("क्या आप सच में चुनी गई फ़ाइल '$selectedFileName' हटाना चाहते हैं? यह कार्रवाई वापस नहीं हो सकती।") },
                confirmButton = {
                    TextButton(onClick = {
                        val uri = selectedFileUri
                        if (uri == null) status = "पहले फ़ाइल चुनें।"
                        else runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                            .onSuccess { deleted ->
                                if (deleted) { selectedFileUri = null; selectedFileName = ""; renameValue = ""; status = "फ़ाइल हटाई गई।" }
                                else status = "फ़ाइल provider ने हटाने की अनुमति नहीं दी।"
                            }.onFailure { status = "Delete नहीं हो पाया: ${it.message}" }
                        showDeleteConfirmation = false
                    }) { Text("हटाएँ") }
                },
                dismissButton = { TextButton(onClick = { showDeleteConfirmation = false }) { Text("रद्द करें") } },
            )
        }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
    }
}

private fun scanStorageTree(context: Context, treeUri: Uri): Result<TreeStorageSnapshot> = runCatching {
    val resolver = context.contentResolver
    val rootId = DocumentsContract.getTreeDocumentId(treeUri)
    val stack = ArrayDeque<Pair<String, Int>>()
    stack.add(rootId to 0)
    val extensions = linkedMapOf<String, Int>()
    var files = 0
    var folders = 0
    var bytes = 0L
    var visited = 0
    var truncated = false
    val entries = mutableListOf<TreeFileEntry>()
    while (stack.isNotEmpty()) {
        val (parentId, depth) = stack.removeLast()
        if (depth > 32) { truncated = true; continue }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        resolver.query(childrenUri, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        ), null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val typeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext()) {
                visited++
                if (visited > 50_000) { truncated = true; break }
                val id = cursor.getString(idCol) ?: continue
                val name = cursor.getString(nameCol).orEmpty()
                val mime = cursor.getString(typeCol).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    folders++
                    stack.add(id to depth + 1)
                } else {
                    files++
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    bytes += size
                    entries += TreeFileEntry(id, name, size)
                    val ext = name.substringAfterLast('.', "").lowercase().ifBlank { "(no extension)" }
                    extensions[ext] = (extensions[ext] ?: 0) + 1
                }
            }
        } ?: error("Storage provider ने folder contents उपलब्ध नहीं कराए।")
        if (truncated) break
    }
    TreeStorageSnapshot(files, folders, bytes, extensions, truncated, entries.toList())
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

private fun readStorageSnapshot(): StorageSnapshot? = runCatching {
    val stat = StatFs(Environment.getDataDirectory().absolutePath)
    StorageSnapshot(
        totalBytes = stat.blockCountLong * stat.blockSizeLong,
        freeBytes = stat.availableBlocksLong * stat.blockSizeLong,
    )
}.getOrNull()

private fun formatBytes(bytes: Long): String {
    val gib = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gib >= 1.0) String.format(java.util.Locale.getDefault(), "%.1f GB", gib)
    else String.format(java.util.Locale.getDefault(), "%.0f MB", bytes / (1024.0 * 1024.0))
}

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

private fun renderAndRecognizePdfPage(context: Context, uri: Uri, pageIndex: Int): PdfPageResult {
    val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("PDF फ़ाइल नहीं खुली।")
    return pfd.use {
        val renderer = android.graphics.pdf.PdfRenderer(it)
        try {
            require(pageIndex in 0 until renderer.pageCount) { "PDF पेज नंबर सही नहीं है।" }
            val page = renderer.openPage(pageIndex)
            val bitmap = try {
                val scale = minOf(1.6f, 1500f / page.width.toFloat())
                Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { rendered ->
                    page.render(rendered, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            } finally { page.close() }

            val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            val input = InputImage.fromBitmap(bitmap, 0)
            val englishText = runCatching { Tasks.await(latin.process(input)).text }.getOrDefault("")
            val hindiText = runCatching { Tasks.await(devanagari.process(input)).text }.getOrDefault("")
            latin.close()
            devanagari.close()
            val recognized = listOf(hindiText, englishText).filter { it.isNotBlank() }.distinct().joinToString("\n\n")
            PdfPageResult(renderer.pageCount, bitmap, recognized)
        } finally { renderer.close() }
    }
}

private fun displayName(context: Context, uri: Uri): String {
    var name = "चुनी गई फ़ाइल"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) name = cursor.getString(index) ?: name
        }
    }
    return name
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
    val contentLines = text.lines().flatMap { raw ->
        val line = raw.trim()
        if (line.isBlank()) emptyList() else if (line.length <= 150) listOf(line) else line.chunked(140)
    }
    val slideBodies = contentLines.chunked(5).ifEmpty { listOf(listOf(" ")) }
    output.use { stream ->
        ZipOutputStream(stream).use { zip ->
            fun entry(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val slideOverrides = slideBodies.indices.joinToString("") { index ->
                "<Override PartName=\"/ppt/slides/slide${index + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
            }
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>$slideOverrides</Types>""")
            entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/></Relationships>""")
            val slideIds = slideBodies.indices.joinToString("") { index -> "<p:sldId id=\"${256 + index}\" r:id=\"rId${index + 1}\"/>" }
            entry("ppt/presentation.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><p:sldIdLst>$slideIds</p:sldIdLst><p:sldSz cx="9144000" cy="5143500" type="wide"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
            val slideRels = slideBodies.indices.joinToString("") { index ->
                "<Relationship Id=\"rId${index + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${index + 1}.xml\"/>"
            }
            entry("ppt/_rels/presentation.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$slideRels</Relationships>""")
            slideBodies.forEachIndexed { index, lines ->
                val slideTitle = if (slideBodies.size == 1) title else "$title — ${index + 1}"
                val bodyXml = lines.joinToString("") { line ->
                    "<a:p><a:r><a:rPr lang=\"hi-IN\" sz=\"1800\"/><a:t xml:space=\"preserve\">${xml(line)}</a:t></a:r><a:endParaRPr lang=\"hi-IN\"/></a:p>"
                }
                val slideXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr><p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="hi-IN" sz="3000" b="1"/><a:t>${xml(slideTitle)}</a:t></a:r><a:endParaRPr lang="hi-IN"/></a:p></p:txBody></p:sp><p:sp><p:nvSpPr><p:cNvPr id="3" name="Content"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/>$bodyXml</p:txBody></p:sp></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"""
                entry("ppt/slides/slide${index + 1}.xml", slideXml)
            }
        }
    }
}

private fun xml(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
