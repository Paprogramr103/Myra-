package com.myra.assistant.ui.screens

import com.myra.assistant.ai.GeminiImageGenerationService
import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private enum class StudioMode { ENHANCE, GREETING, SKETCH, CREATE }

@Composable
fun CreativeStudioScreen(
    apiKey: String,
    initialPrompt: String = "",
    initialMode: String = "SKETCH",
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember(initialMode) {
        mutableStateOf(
            when (initialMode.uppercase()) {
                "GREETING" -> StudioMode.GREETING
                "ENHANCE" -> StudioMode.ENHANCE
                "CREATE" -> StudioMode.CREATE
                else -> StudioMode.SKETCH
            },
        )
    }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var greeting by remember { mutableStateOf("आपका दिन खुशियों से भरा रहे!") }
    var sketchPrompt by remember { mutableStateOf("एक सुंदर पहाड़ और उगता सूरज") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("अपनी फोटो चुनें या शुभकामना लिखें।") }
    var generatedDescription by remember { mutableStateOf<String?>(null) }
    val imageService = remember { GeminiImageGenerationService() }
    fun galleryReadPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    fun hasGalleryReadAccess(): Boolean = when {
        Build.VERSION.SDK_INT >= 34 ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        Build.VERSION.SDK_INT >= 33 ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        else -> ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
    fun loadNewestGalleryPhoto() {
        scope.launch {
            busy = true
            status = "गैलरी में सबसे नई उपलब्ध फोटो ढूँढ़ रही हूँ…"
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val projection = arrayOf(MediaStore.Images.Media._ID)
                    context.contentResolver.query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        null,
                        null,
                        "${MediaStore.Images.Media.DATE_ADDED} DESC",
                    )?.use { cursor ->
                        if (!cursor.moveToFirst()) null else {
                            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                            val uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                            decodeGalleryBitmap(context, uri)
                        }
                    }
                }.getOrNull()
            }
            source = loaded
            result = null
            generatedDescription = null
            status = if (loaded != null) "गैलरी की सबसे नई उपलब्ध फोटो मिल गई। मूल फोटो सुरक्षित है; Enhance दबाने पर ही Gemini को भेजी जाएगी।"
                else "कोई उपलब्ध फोटो नहीं मिली। अनुमति जाँचें या गैलरी से फोटो चुनें।"
            busy = false
        }
    }
    val galleryPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.any { it } || hasGalleryReadAccess()) loadNewestGalleryPhoto()
        else status = "फोटो पढ़ने की अनुमति नहीं मिली। आप गैलरी से एक फोटो चुन सकते हैं।"
    }

    LaunchedEffect(initialPrompt, initialMode) {
        if (initialPrompt.isNotBlank()) {
            val requestedMode = when (initialMode.uppercase()) {
                "GREETING" -> StudioMode.GREETING
                "ENHANCE" -> StudioMode.ENHANCE
                "CREATE" -> StudioMode.CREATE
                else -> StudioMode.SKETCH
            }
            mode = requestedMode
            when (requestedMode) {
                StudioMode.GREETING -> greeting = initialPrompt
                StudioMode.SKETCH -> sketchPrompt = initialPrompt
                StudioMode.ENHANCE -> Unit
                StudioMode.CREATE -> sketchPrompt = initialPrompt
            }
            if (requestedMode == StudioMode.ENHANCE) {
                status = "सबसे नई फोटो ढूँढ़ रही हूँ; अनुमति मिलने के बाद ही फोटो पढ़ी जाएगी।"
                if (hasGalleryReadAccess()) loadNewestGalleryPhoto()
                else galleryPermissionLauncher.launch(galleryReadPermissions())
            } else {
                busy = true
                status = "आपके बोले हुए अनुरोध से Gemini AI तस्वीर बना रहा है…"
                try {
                    val prompt = when (requestedMode) {
                        StudioMode.GREETING -> "Create an elegant premium portrait greeting-card background only. Use tasteful festive artwork, refined colors, balanced composition and a calm central area reserved for message text. Do not include any letters, words, numbers, symbols, logos or watermark. The exact Hindi message will be added separately."
                        StudioMode.CREATE -> "Create a polished original image from this complete creative brief: $initialPrompt. Make thoughtful artistic choices, strong composition, coherent lighting, rich detail and professional finish. If this requests a phone wallpaper, compose vertically with safe space for clock and icons. No watermark."
                        else -> "Create an original hand-drawn pencil sketch based on this description: $initialPrompt. Use refined graphite linework, subtle cross-hatching and a clean paper background. No captions or watermark."
                    }
                    val generated = withContext(Dispatchers.IO) {
                        imageService.generate(
                            apiKey = apiKey,
                            prompt = prompt,
                            aspectRatio = when (requestedMode) { StudioMode.GREETING -> "4:5"; StudioMode.CREATE -> if (initialPrompt.contains("wallpaper", true) || initialPrompt.contains("वॉलपेपर")) "9:16" else "3:4"; else -> "3:4" },
                        )
                    }
                    val finalBitmap = if (requestedMode == StudioMode.GREETING) {
                        withContext(Dispatchers.Default) {
                            renderGreetingCard(generated.bitmap, initialPrompt)
                        }.also { generated.bitmap.recycle() }
                    } else {
                        generated.bitmap
                    }
                    result = finalBitmap
                    generatedDescription = generated.description
                    val isWallpaperRequest = requestedMode == StudioMode.CREATE &&
                        (initialPrompt.contains("wallpaper", ignoreCase = true) ||
                            initialPrompt.contains("वॉलपेपर", ignoreCase = true))
                    if (isWallpaperRequest) {
                        status = "AI wallpaper तैयार है; Home Screen पर लागू किया जा रहा है…"
                        status = withContext(Dispatchers.IO) {
                            runCatching {
                                android.app.WallpaperManager.getInstance(context).setBitmap(
                                    finalBitmap,
                                    null,
                                    true,
                                    android.app.WallpaperManager.FLAG_SYSTEM,
                                )
                                "आपका नया Home Screen wallpaper सफलतापूर्वक लागू हो गया।"
                            }.getOrElse {
                                "AI wallpaper तैयार है, लेकिन Android इसे लागू नहीं कर सका: ${it.message ?: "अनुमति या system error"}। नीचे दिए बटन से दोबारा कोशिश करें।"
                            }
                        }
                    } else {
                        status = "आपकी AI तस्वीर तैयार है। Save दबाकर गैलरी में रखें।"
                    }
                } catch (error: Exception) {
                    status = error.message ?: "Gemini image generation विफल हुआ।"
                } finally {
                    busy = false
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                val loaded = withContext(Dispatchers.IO) {
                    decodeGalleryBitmap(context, uri)
                }
                source = loaded
                result = null
                generatedDescription = null
                status = if (loaded != null) "फोटो तैयार है। अब सुधारें या स्केच बनाएँ।" else "फोटो पढ़ी नहीं जा सकी।"
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column(Modifier.weight(1f)) {
                Text("MYRA Creative Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("फोटो सुधारें • कार्ड बनाएँ • स्केच तैयार करें", style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioMode.entries.forEach { item ->
                FilterChip(
                    selected = mode == item,
                    onClick = { mode = item; result = null; generatedDescription = null },
                    label = { Text(when(item) { StudioMode.ENHANCE -> "Photo"; StudioMode.GREETING -> "Greeting"; StudioMode.SKETCH -> "Sketch"; StudioMode.CREATE -> "Create" }) },
                    leadingIcon = {
                        Icon(when(item) {
                            StudioMode.ENHANCE -> Icons.Default.AutoAwesome
                            StudioMode.GREETING -> Icons.Default.CardGiftcard
                            StudioMode.SKETCH -> Icons.Default.Brush
                            StudioMode.CREATE -> Icons.Default.Image
                        }, contentDescription = null)
                    },
                )
            }
        }

        when (mode) {
            StudioMode.ENHANCE, StudioMode.SKETCH, StudioMode.CREATE -> {
                if (mode == StudioMode.ENHANCE) {
                    OutlinedButton(
                        onClick = {
                            if (hasGalleryReadAccess()) loadNewestGalleryPhoto()
                            else galleryPermissionLauncher.launch(galleryReadPermissions())
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("गैलरी की सबसे नई फोटो ढूँढ़ें")
                    }
                }
                if (mode != StudioMode.CREATE) {
                    OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Image, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (source == null) "गैलरी से फोटो चुनें" else "दूसरी फोटो चुनें")
                    }
                }
                Text(
                    when (mode) {
                        StudioMode.ENHANCE -> "Gemini फोटो की रोशनी, रंग और बारीकियाँ बेहतर करेगा। मूल फोटो सुरक्षित रहेगी।"
                        StudioMode.SKETCH -> "फोटो चुनें तो उसी का AI स्केच बनेगा। फोटो न चुनें तो नीचे लिखे विवरण से स्केच बनेगा।"
                        StudioMode.CREATE -> "अपनी कल्पना लिखें—MYRA पोस्टर, illustration, wallpaper या दूसरी original image बनाएगी।"
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                source?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 340.dp)) }
                if (mode == StudioMode.SKETCH || mode == StudioMode.CREATE) {
                    OutlinedTextField(
                        value = sketchPrompt, onValueChange = { sketchPrompt = it },
                        label = { Text(if (mode == StudioMode.CREATE) "कैसी तस्वीर / पोस्टर / वॉलपेपर बनाएँ?" else "किस तरह का स्केच बनाएँ?") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2,
                    )
                }
                Button(
                    onClick = {
                        val input = source
                        val selectedMode = mode
                        val prompt = if (selectedMode == StudioMode.ENHANCE) {
                            "Edit and enhance the supplied photograph. Improve exposure, white balance, natural colors, fine detail and clarity. Preserve the original subject identity, facial features, pose, clothing, objects, composition and background. Do not add people or invented objects. Make a faithful realistic enhancement."
                        } else if (selectedMode == StudioMode.CREATE) {
                            "Create a polished original image from this complete creative brief: $sketchPrompt. Make thoughtful artistic choices, strong composition, coherent lighting, rich detail and professional finish. If it asks for a phone wallpaper, use a vertical composition with safe space for clock and icons. Do not add captions or watermarks unless requested."
                        } else if (input != null) {
                            "Turn the supplied photograph into a refined hand-drawn pencil sketch. Preserve subject identity, pose, proportions and key scene details. Use graphite lines, subtle cross-hatching and paper texture. No color, extra objects, captions or watermark. Style direction: $sketchPrompt"
                        } else {
                            "Create an original hand-drawn pencil sketch based on this description: $sketchPrompt. Use refined graphite linework, subtle cross-hatching and clean paper background. No captions or watermark."
                        }
                        scope.launch {
                            busy = true
                            result = null
                            generatedDescription = null
                            status = "Gemini AI तस्वीर बना रहा है… इसमें थोड़ा समय लग सकता है।"
                            try {
                                val generated = withContext(Dispatchers.IO) {
                                    imageService.generate(
                                        apiKey = apiKey,
                                        prompt = prompt,
                                        source = input,
                                        aspectRatio = when (selectedMode) { StudioMode.ENHANCE -> "4:3"; StudioMode.CREATE -> if (sketchPrompt.contains("wallpaper", true) || sketchPrompt.contains("वॉलपेपर")) "9:16" else "3:4"; else -> "3:4" },
                                    )
                                }
                                result = generated.bitmap
                                generatedDescription = generated.description
                                status = "AI तस्वीर तैयार है। Save दबाकर नई कॉपी गैलरी में रखें।"
                            } catch (error: Exception) {
                                status = error.message ?: "Gemini image generation विफल हुआ।"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && (mode == StudioMode.SKETCH || mode == StudioMode.CREATE || source != null),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(when (mode) { StudioMode.ENHANCE -> "Gemini AI से फोटो सुधारें"; StudioMode.CREATE -> "Gemini AI से तस्वीर बनाएँ"; else -> "Gemini AI से स्केच बनाएँ" }) }
                if (mode == StudioMode.ENHANCE && source == null) {
                    Text("पहले सबसे नई फोटो ढूँढ़ें या गैलरी से फोटो चुनें।", style = MaterialTheme.typography.bodySmall)
                }
            }
            StudioMode.GREETING -> {
                OutlinedTextField(
                    value = greeting, onValueChange = { greeting = it },
                    label = { Text("कार्ड पर लिखने का संदेश") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3,
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            result = null
                            generatedDescription = null
                            status = "Gemini AI आपका ग्रीटिंग कार्ड बना रहा है…"
                            try {
                                val generated = withContext(Dispatchers.IO) {
                                    imageService.generate(
                                        apiKey = apiKey,
                                        prompt = "Create an elegant premium portrait greeting-card background only. Use tasteful festive artwork, refined colors, balanced composition and a calm central area reserved for message text. Do not include any letters, words, numbers, symbols, logos or watermark. The exact Hindi message will be added separately.",
                                        aspectRatio = "4:5",
                                    )
                                }
                                val card = withContext(Dispatchers.Default) {
                                    renderGreetingCard(generated.bitmap, greeting.trim())
                                }
                                generated.bitmap.recycle()
                                result = card
                                generatedDescription = generated.description
                                status = "AI Greeting Card तैयार है। Hindi message को साफ़ text के रूप में जोड़ा गया है; Save दबाकर गैलरी में रखें।"
                            } catch (error: Exception) {
                                status = error.message ?: "Greeting card generation विफल हुआ।"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = greeting.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Gemini AI से Greeting Card बनाएँ") }
            }
        }

        result?.let { bitmap ->
            Text("AI Preview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 420.dp))
            generatedDescription?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        status = withContext(Dispatchers.IO) {
                            runCatching {
                                val wallpaperManager = android.app.WallpaperManager.getInstance(context)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                    wallpaperManager.setBitmap(bitmap, null, true, android.app.WallpaperManager.FLAG_SYSTEM)
                                } else {
                                    @Suppress("DEPRECATION")
                                    wallpaperManager.setBitmap(bitmap)
                                }
                                "Home screen wallpaper सफलतापूर्वक बदल दिया गया।"
                            }.getOrElse { "Wallpaper नहीं बदल सका: ${it.message ?: "Android ने अनुमति नहीं दी"}" }
                        }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Set as Home Wallpaper") }
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        val name = when(mode) {
                            StudioMode.ENHANCE -> "MYRA_Enhanced"
                            StudioMode.GREETING -> "MYRA_Greeting"
                            StudioMode.SKETCH -> "MYRA_Sketch"
                            StudioMode.CREATE -> "MYRA_Creative"
                        }
                        val saved = withContext(Dispatchers.IO) { saveToGallery(context, bitmap, name) }
                        status = if (saved != null) "गैलरी में सेव हो गया।" else "सेव नहीं हो सका। Android 10 या नया संस्करण आवश्यक है।"
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Icon(Icons.Default.Save, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("नई कॉपी गैलरी में सेव करें") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        Text(
            "गोपनीयता: Gemini AI विकल्प चुनने पर चुनी हुई फोटो Google Gemini API को भेजी जाती है। फोटो केवल Generate दबाने पर भेजें। मूल फोटो नहीं बदलती; परिणाम नई फाइल में सेव होता है। इसके लिए इंटरनेट, वैध Gemini API Key, model access और quota/बिलिंग जरूरी हो सकते हैं।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun decodeGalleryBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
    var sample = 1
    while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 1800) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}

internal fun renderGreetingCard(background: Bitmap, message: String): Bitmap {
    require(message.isNotBlank()) { "Greeting message खाली नहीं हो सकता।" }
    val output = background.copy(Bitmap.Config.ARGB_8888, true)
        ?: throw IOException("Greeting card image copy नहीं बन सकी।")
    val canvas = Canvas(output)
    val width = output.width.toFloat()
    val height = output.height.toFloat()
    val horizontalPadding = (width * 0.10f).toInt().coerceAtLeast(24)
    val textWidth = (output.width - horizontalPadding * 2).coerceAtLeast(120)

    val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(142, 12, 18, 34)
    }
    val panel = RectF(
        width * 0.045f,
        height * 0.23f,
        width * 0.955f,
        height * 0.78f,
    )
    canvas.drawRoundRect(panel, width * 0.035f, width * 0.035f, panelPaint)

    val title = "दिल से शुभकामनाएँ"
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = (width * 0.060f).coerceIn(30f, 68f)
        typeface = android.graphics.Typeface.create(
            "sans-serif-medium",
            android.graphics.Typeface.BOLD,
        )
        setShadowLayer(5f, 1f, 2f, Color.BLACK)
    }
    val titleLayout = StaticLayout.Builder.obtain(
        title, 0, title.length, titlePaint, textWidth,
    ).setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
        .setIncludePad(false)
        .build()

    var bodySize = (width * 0.050f).coerceIn(25f, 56f)
    var bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = bodySize
        typeface = android.graphics.Typeface.create(
            "sans-serif",
            android.graphics.Typeface.NORMAL,
        )
        setShadowLayer(4f, 1f, 2f, Color.BLACK)
    }
    var bodyLayout = StaticLayout.Builder.obtain(
        message, 0, message.length, bodyPaint, textWidth,
    ).setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
        .setIncludePad(true)
        .setLineSpacing(5f, 1.08f)
        .build()

    val maxBodyHeight = height * 0.34f
    while (bodyLayout.height > maxBodyHeight && bodySize > 22f) {
        bodySize -= 2f
        bodyPaint = TextPaint(bodyPaint).apply { textSize = bodySize }
        bodyLayout = StaticLayout.Builder.obtain(
            message, 0, message.length, bodyPaint, textWidth,
        ).setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(true)
            .setLineSpacing(4f, 1.05f)
            .build()
    }

    val gap = (height * 0.025f).coerceAtLeast(12f)
    val totalHeight = titleLayout.height + gap + bodyLayout.height
    var top = (height - totalHeight) / 2f
    if (top < panel.top + 12f) top = panel.top + 12f

    canvas.save()
    canvas.translate(0f, top)
    titleLayout.draw(canvas)
    canvas.translate(0f, titleLayout.height + gap)
    bodyLayout.draw(canvas)
    canvas.restore()
    return output
}

private fun saveToGallery(context: android.content.Context, bitmap: Bitmap, prefix: String): Uri? {
    if (Build.VERSION.SDK_INT < 29) return null
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MYRA")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    var pendingUri: Uri? = null
    return try {
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null
        pendingUri = uri
        resolver.openOutputStream(uri)?.use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                throw IOException("Image encode failed")
            }
        } ?: throw IOException("Gallery output unavailable")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        if (resolver.update(uri, values, null, null) <= 0) {
            throw IOException("Gallery item could not be finalized")
        }
        pendingUri = null
        uri
    } catch (_: Exception) {
        pendingUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
        null
    }
}

