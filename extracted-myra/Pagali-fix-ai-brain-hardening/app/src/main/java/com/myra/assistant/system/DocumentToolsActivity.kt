package com.myra.assistant.system

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.FileOutputStream
import android.provider.MediaStore
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** User-mediated document actions; files are accessed only after selection in Android's SAF picker. */
class DocumentToolsActivity : Activity() {
    companion object {
        const val EXTRA_ACTION = "document_action"
        const val EXTRA_QUERY = "document_query"
        private const val REQUEST_PICK = 7301
    }
    private var action = "FIND_FILE"
    private var searchQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        action = intent.getStringExtra(EXTRA_ACTION) ?: "FIND_FILE"
        searchQuery = intent.getStringExtra(EXTRA_QUERY).orEmpty().trim().take(120)
        val picker = if (action == "FIND_FILE") {
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        } else Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (action == "IMAGE_TO_PDF" || action == "IMAGE_TO_TEXT") "image/*" else "*/*"
            if (action == "IMAGE_TO_PDF") putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try { startActivityForResult(picker, REQUEST_PICK) }
        catch (e: Exception) { toast("File picker नहीं खुला: ${e.message}"); finish() }
    }

    @Deprecated("Retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK) return
        if (resultCode != RESULT_OK || data == null) { toast("कोई file नहीं चुनी गई।"); finish(); return }
        when (action) {
            "IMAGE_TO_PDF" -> createPdf(data)
            "IMAGE_TO_TEXT" -> runOcr(data.data)
            "FIND_FILE" -> searchSelectedFolder(data.data)
            "OPEN_FILE" -> openSelectedFile(data.data)
            else -> finish()
        }
    }

    private fun selectedUris(data: Intent): List<Uri> {
        val list = mutableListOf<Uri>()
        data.data?.let(list::add)
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(list::add) }
        return list.distinct()
    }

    private fun createPdf(data: Intent) {
        val uris = selectedUris(data)
        if (uris.isEmpty()) { finish(); return }
        val pdf = PdfDocument()
        try {
            uris.forEachIndexed { index, uri ->
                val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: error("Image ${index + 1} नहीं पढ़ी जा सकी")
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(bitmap.width.coerceAtLeast(1), bitmap.height.coerceAtLeast(1), index + 1).create())
                page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                pdf.finishPage(page)
                bitmap.recycle()
            }
            val name = "MYRA_Images_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.pdf"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val outUri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Downloads में file entry नहीं बनी")
                try {
                    contentResolver.openOutputStream(outUri)?.use { pdf.writeTo(it) } ?: error("PDF output नहीं खुला")
                    values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
                    contentResolver.update(outUri, values, null, null)
                    toast("PDF Downloads में save हुई: $name")
                } catch (e: Exception) {
                    contentResolver.delete(outUri, null, null)
                    throw e
                }
            } else {
                val directory = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: error("App Downloads folder उपलब्ध नहीं")
                if (!directory.exists() && !directory.mkdirs()) error("Downloads folder नहीं बन सका")
                val output = File(directory, name)
                FileOutputStream(output).use { pdf.writeTo(it) }
                toast("PDF app के Downloads folder में save हुई: ${output.name}")
            }
        } catch (e: Exception) { toast("PDF नहीं बन सकी: ${e.message}") }
        finally { pdf.close(); finish() }
    }

    private fun runOcr(uri: Uri?) {
        if (uri == null) { finish(); return }
        try {
            val image = InputImage.fromFilePath(this, uri)
            val latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val devanagariRecognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            latinRecognizer.process(image)
                .continueWithTask { latinTask ->
                    val latinText = if (latinTask.isSuccessful) latinTask.result.text else ""
                    devanagariRecognizer.process(image).continueWith { devanagariTask ->
                        val hindiText = if (devanagariTask.isSuccessful) devanagariTask.result.text else ""
                        listOf(latinText, hindiText).filter { it.isNotBlank() }.distinct().joinToString("\\n\\n")
                    }
                }
                .addOnSuccessListener { recognized ->
                    AlertDialog.Builder(this).setTitle("MYRA Image to Text")
                        .setMessage(recognized.ifBlank { "इस image में पढ़ने योग्य text नहीं मिला।" })
                        .setPositiveButton("ठीक है") { _, _ -> finish() }
                        .setOnCancelListener { finish() }
                        .show()
                }
                .addOnFailureListener { toast("OCR असफल: ${it.message}"); finish() }
                .addOnCompleteListener { latinRecognizer.close(); devanagariRecognizer.close() }
        } catch (e: Exception) { toast("Image पढ़ी नहीं जा सकी: ${e.message}"); finish() }
    }


    private fun searchSelectedFolder(treeUri: Uri?) {
        if (treeUri == null || searchQuery.isBlank()) { toast("Folder या file का नाम नहीं मिला।"); finish(); return }
        try { contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        catch (_: SecurityException) { /* Current picker grant remains usable for this session. */ }
        val root = DocumentFile.fromTreeUri(this, treeUri)
        if (root == null || !root.isDirectory) { toast("चुना गया folder पढ़ा नहीं जा सका।"); finish(); return }
        val matches = mutableListOf<DocumentFile>()
        var visited = 0
        fun walk(folder: DocumentFile, depth: Int) {
            if (depth > 6 || visited >= 800 || matches.size >= 30) return
            val children = runCatching { folder.listFiles() }.getOrDefault(emptyArray())
            for (child in children) {
                visited++
                if (child.name?.contains(searchQuery, ignoreCase = true) == true) matches += child
                if (child.isDirectory && visited < 800) walk(child, depth + 1)
                if (visited >= 800 || matches.size >= 30) break
            }
        }
        walk(root, 0)
        if (matches.isEmpty()) {
            AlertDialog.Builder(this).setTitle("File नहीं मिली")
                .setMessage("चुने गए folder में “$searchQuery” से मिलता नाम नहीं मिला। Search अधिकतम 800 entries तक चला।")
                .setPositiveButton("ठीक है") { _, _ -> finish() }.show()
            return
        }
        val labels = matches.map { (it.name ?: "Unnamed file") + if (it.isDirectory) "  [Folder]" else "" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Found ${matches.size} match(es)")
            .setItems(labels) { _, index ->
                val item = matches[index]
                if (item.isDirectory) { toast("Folder मिला: ${item.name}. उस folder में अलग से search करें।"); finish() }
                else openSelectedFile(item.uri)
            }
            .setOnCancelListener { finish() }.show()
    }

    private fun showFileInfo(uri: Uri?) {
        if (uri == null) { finish(); return }
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Selected file"
        val mime = contentResolver.getType(uri) ?: "Unknown type"
        AlertDialog.Builder(this).setTitle("File found").setMessage("Name: $name\nType: $mime")
            .setPositiveButton("Open") { _, _ -> openSelectedFile(uri) }
            .setNegativeButton("Close") { _, _ -> finish() }.show()
    }

    private fun openSelectedFile(uri: Uri?) {
        if (uri == null) { finish(); return }
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, contentResolver.getType(uri) ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { startActivity(Intent.createChooser(view, "Open file with")) }
        catch (e: Exception) { toast("Compatible viewer नहीं मिला: ${e.message}") }
        finish()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
