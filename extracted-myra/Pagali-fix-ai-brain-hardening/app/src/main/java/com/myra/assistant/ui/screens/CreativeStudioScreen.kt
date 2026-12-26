package com.myra.assistant.ui.screens

import com.myra.assistant.ai.GeminiImageGenerationService
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    var mode by remember { mutableStateOf(StudioMode.ENHANCE) }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var greeting by remember { mutableStateOf("आपका दिन खुशियों से भरा रहे!") }
    var sketchPrompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("अपनी फोटो चुनें या शुभकामना लिखें।") }
    var generatedDescription by remember { mutableStateOf<String?>(null) }
    var recognizedImageText by remember { mutableStateOf<String?>(null) }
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
            recognizedImageText = null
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
                        StudioMode.GREETING -> "Design a premium greeting card. Render this exact message prominently in Devanagari Hindi, preserving every word exactly: \"$initialPrompt\". Use elegant festive artwork, tasteful colors and readable typography. Do not translate, paraphrase or add text. No watermark. Portrait card."
                        StudioMode.CREATE -> "Create one polished original image from the user request: $initialPrompt. Interpret Hindi and English naturally. If the request is short or simply asks for any picture, choose a beautiful, coherent subject and visual concept yourself instead of repeating the request literally. Make thoughtful artistic choices, strong composition, natural lighting, rich detail and a professional finish. If this requests a phone wallpaper, compose vertically with safe space for clock and icons. Do not show prompt text or add captions unless requested. No watermark."
                        else -> "Create an original hand-drawn pencil sketch based on this description: $initialPrompt. Use refined graphite linework, subtle cross-hatching and a clean paper background. No captions or watermark."
                    }
                    val generated = withContext(Dispatchers.IO) {
                        imageService.generate(
                            apiKey = apiKey,
                            prompt = prompt,
                            aspectRatio = when (requestedMode) { StudioMode.GREETING -> "4:5"; StudioMode.CREATE -> if (initialPrompt.contains("wallpaper", true) || initialPrompt.contains("वॉलपेपर")) "9:16" else "3:4"; else -> "3:4" },
                        )
                    }
                    result = generated.bitmap
                    generatedDescription = generated.description
                    status = "आपकी AI तस्वीर तैयार है। Save दबाकर गैलरी में रखें।"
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
                recognizedImageText = null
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
                source?.let { selectedBitmap ->
                    Image(selectedBitmap.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 340.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                status = "फोटो का टेक्स्ट डिवाइस पर पढ़ा जा रहा है…"
                                recognizedImageText = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val image = InputImage.fromBitmap(selectedBitmap, 0)
                                        val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                        val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
                                        try {
                                            val first = Tasks.await(latin.process(image)).text
                                            val second = Tasks.await(devanagari.process(image)).text
                                            listOf(first, second).filter { it.isNotBlank() }.distinct().joinToString("\n")
                                        } finally {
                                            latin.close()
                                            devanagari.close()
                                        }
                                    }.getOrNull()?.takeIf { it.isNotBlank() }
                                }
                                status = if (recognizedImageText.isNullOrBlank()) "इस फोटो में पढ़ने योग्य टेक्स्ट नहीं मिला।"
                                    else "फोटो का टेक्स्ट डिवाइस पर पढ़ लिया गया। यह Gemini को नहीं भेजा गया।"
                                busy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    ) { Text("फोटो से हिंदी / English टेक्स्ट पढ़ें") }
                    recognizedImageText?.let { detected ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("फोटो में मिला टेक्स्ट", style = MaterialTheme.typography.titleSmall)
                                Text(detected.take(8000), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (mode == StudioMode.SKETCH || mode == StudioMode.CREATE) {
                    OutlinedTextField(
                        value = sketchPrompt, onValueChange = { sketchPrompt = it },
                        label = { Text(if (mode == StudioMode.CREATE) "कैसी तस्वीर / पोस्टर / वॉलपेपर बनाएँ?" else "किस तरह का स्केच बनाएँ?") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2,
                        placeholder = { Text(if (mode == StudioMode.CREATE) "जैसे: पहाड़ों में सूर्योदय, एक सुंदर AI साथी, जन्मदिन पोस्टर…" else "जैसे: पहाड़ और उगता सूरज…") },
                    )
                }
                Button(
                    onClick = {
                        val input = source
                        val selectedMode = mode
                        val prompt = if (selectedMode == StudioMode.ENHANCE) {
                            "Edit and enhance the supplied photograph. Improve exposure, white balance, natural colors, fine detail and clarity. Preserve the original subject identity, facial features, pose, clothing, objects, composition and background. Do not add people or invented objects. Make a faithful realistic enhancement."
                        } else if (selectedMode == StudioMode.CREATE) {
                            "Create one polished original image from this creative brief: $sketchPrompt. Interpret Hindi and English naturally. If the request is short or simply asks for any picture, choose a beautiful, coherent subject and visual concept yourself instead of repeating the request literally. Make thoughtful artistic choices, strong composition, natural lighting, rich detail and a professional finish. If it asks for a phone wallpaper, use a vertical composition with safe space for clock and icons. Do not show prompt text or add captions or watermarks unless requested."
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
                                        prompt = "Design a premium greeting card. Render this exact message prominently in Devanagari Hindi, preserving every word exactly: \"${greeting.trim()}\". Use elegant festive artwork, tasteful colors, readable typography and balanced spacing. Do not translate, paraphrase, misspell or add other text. No watermark. Portrait card.",
                                        aspectRatio = "4:5",
                                    )
                                }
                                result = generated.bitmap
                                generatedDescription = generated.description
                                status = "AI Greeting Card तैयार है। Save दबाकर गैलरी में रखें।"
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

private fun scaledCopy(input: Bitmap, maxSide: Int = 1600): Bitmap {
    val scale = min(1f, maxSide.toFloat() / max(input.width, input.height))
    return Bitmap.createScaledBitmap(input, max(1, (input.width * scale).toInt()), max(1, (input.height * scale).toInt()), true)
}

private fun enhanceBitmap(input: Bitmap): Bitmap {
    val src = scaledCopy(input)
    val w = src.width; val h = src.height
    val pixels = IntArray(w * h); src.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = IntArray(pixels.size)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x; val c = pixels[i]
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        val left = pixels[y*w + max(0, x-1)]; val right = pixels[y*w + min(w-1, x+1)]
        val up = pixels[max(0, y-1)*w+x]; val down = pixels[min(h-1, y+1)*w+x]
        fun channel(v: Int, a: Int, z: Int, p: Int, q: Int, pick: (Int)->Int): Int {
            val blur = (pick(a)+pick(z)+pick(p)+pick(q))/4
            return (128 + (v - 128) * 1.10 + (v - blur) * 0.45).toInt().coerceIn(0,255)
        }
        out[i] = Color.argb(Color.alpha(c), channel(r,left,right,up,down,Color::red), channel(g,left,right,up,down,Color::green), channel(b,left,right,up,down,Color::blue))
    }
    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).also { src.recycle() }
}

private fun sketchBitmap(input: Bitmap): Bitmap {
    val src = scaledCopy(input, 1200)
    val w = src.width; val h = src.height
    val pixels = IntArray(w*h); src.getPixels(pixels,0,w,0,0,w,h)
    val gray = IntArray(pixels.size) { i ->
        val c=pixels[i]; (Color.red(c)*0.299 + Color.green(c)*0.587 + Color.blue(c)*0.114).toInt()
    }
    val out = IntArray(pixels.size)
    for (y in 0 until h) for (x in 0 until w) {
        val xm=max(0,x-1); val xp=min(w-1,x+1); val ym=max(0,y-1); val yp=min(h-1,y+1)
        val gx = -gray[ym*w+xm] + gray[ym*w+xp] - 2*gray[y*w+xm] + 2*gray[y*w+xp] - gray[yp*w+xm] + gray[yp*w+xp]
        val gy = -gray[ym*w+xm] - 2*gray[ym*w+x] - gray[ym*w+xp] + gray[yp*w+xm] + 2*gray[yp*w+x] + gray[yp*w+xp]
        val edge = min(255, abs(gx)+abs(gy))
        val shade = (255 - edge * 0.72).toInt().coerceIn(0,255)
        out[y*w+x] = Color.rgb(shade, shade, shade)
    }
    return Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888).also { src.recycle() }
}

private fun greetingCard(message: String): Bitmap {
    val w=1080; val h=1350
    val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(bitmap)
    val bg=Paint(Paint.ANTI_ALIAS_FLAG).apply { shader=android.graphics.LinearGradient(0f,0f,w.toFloat(),h.toFloat(), intArrayOf(Color.rgb(18,32,65),Color.rgb(89,48,105),Color.rgb(224,126,100)),null,android.graphics.Shader.TileMode.CLAMP) }
    canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),bg)
    val decor=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.argb(65,255,255,255); style=Paint.Style.STROKE; strokeWidth=5f }
    canvas.drawRoundRect(RectF(48f,48f,1032f,1302f),48f,48f,decor)
    for (i in 0..11) {
        val x=90f+(i*83f)%900; val y=130f+(i*137f)%1080
        decor.style=Paint.Style.FILL; canvas.drawCircle(x,y,5f+(i%4)*3f,decor); decor.style=Paint.Style.STROKE
    }
    val title=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textAlign=Paint.Align.CENTER; textSize=72f; typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.BOLD); setShadowLayer(8f,2f,3f,Color.BLACK) }
    canvas.drawText("दिल से शुभकामनाएँ",w/2f,390f,title)
    val body=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textAlign=Paint.Align.CENTER; textSize=52f; typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL); setShadowLayer(6f,1f,2f,Color.BLACK) }
    val words=message.split(Regex("\\s+")); val lines=mutableListOf<String>(); var line=""
    words.forEach { word -> val test=if(line.isEmpty()) word else "$line $word"; if(body.measureText(test)>850f && line.isNotEmpty()){lines+=line;line=word}else line=test }
    if(line.isNotEmpty()) lines+=line
    lines.take(7).forEachIndexed { index, text -> canvas.drawText(text,w/2f,590f+index*76f,body) }
    val foot=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textAlign=Paint.Align.CENTER; textSize=30f }
    canvas.drawText("स्नेह और शुभकामनाओं सहित  •  MYRA",w/2f,1190f,foot)
    return bitmap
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
    var insertedUri: Uri? = null
    return try {
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Gallery item could not be created")
        insertedUri = uri
        resolver.openOutputStream(uri)?.use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                throw IOException("Image encode failed")
            }
            stream.flush()
        } ?: throw IOException("Gallery output unavailable")

        val publishValues = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }
        if (resolver.update(uri, publishValues, null, null) != 1) {
            throw IOException("Gallery item could not be published")
        }
        uri
    } catch (_: Exception) {
        // Remove an unpublished row so failed saves never leave broken pending images.
        insertedUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
        null
    }
}

