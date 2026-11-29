package com.myra.assistant.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Explicit, user-initiated Gemini image generation and image-editing requests.
 * Uses the API key already stored in Android Keystore-backed MYRA settings.
 */
class GeminiImageGenerationService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .build(),
) {
    data class Result(val bitmap: Bitmap, val description: String?)

    fun generate(
        apiKey: String,
        prompt: String,
        source: Bitmap? = null,
        aspectRatio: String = "3:4",
    ): Result {
        require(apiKey.isNotBlank()) { "पहले MYRA Settings में Gemini API Key सेव करें।" }
        require(prompt.isNotBlank()) { "तस्वीर का विवरण लिखें या बोलें।" }

        val parts = JSONArray()
        parts.put(JSONObject().put("text", prompt.take(8000)))
        source?.let { bitmap ->
            val bytes = encodeSource(bitmap)
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)),
                ),
            )
        }

        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            .put(
                "imageConfig",
                JSONObject()
                    .put("aspectRatio", aspectRatio)
                    .put("imageSize", "1K"),
            )

        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts),
                ),
            )
            .put("generationConfig", generationConfig)
            .toString()

        val request = Request.Builder()
            .url("$BASE_URL/$MODEL:generateContent")
            .header("x-goog-api-key", apiKey.trim())
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    JSONObject(responseText).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                throw IOException(
                    when (response.code) {
                        400 -> "Gemini अनुरोध स्वीकार नहीं हुआ: ${message.ifBlank { "विवरण जाँचें।" }}"
                        401, 403 -> "Gemini API Key अमान्य है या Image model की अनुमति नहीं है।"
                        429 -> "Gemini की सीमा/कोटा पूरी है। थोड़ी देर बाद कोशिश करें।"
                        404 -> "Gemini Image model अभी इस API Key के लिए उपलब्ध नहीं है।"
                        else -> "Gemini सेवा त्रुटि (${response.code}): ${message.take(220)}"
                    },
                )
            }
            val root = JSONObject(responseText)
            val candidates = root.optJSONArray("candidates")
                ?: throw IOException("Gemini ने image candidate नहीं लौटाया।")
            val first = candidates.optJSONObject(0)
                ?: throw IOException("Gemini का image response खाली है।")
            val content = first.optJSONObject("content")
                ?: throw IOException("Gemini response में content नहीं मिला।")
            val responseParts = content.optJSONArray("parts")
                ?: throw IOException("Gemini response में image parts नहीं मिले।")

            var description: String? = null
            var image: Bitmap? = null
            for (index in 0 until responseParts.length()) {
                val part = responseParts.optJSONObject(index) ?: continue
                part.optString("text").takeIf { it.isNotBlank() }?.let { description = it }
                val inline = part.optJSONObject("inlineData")
                    ?: part.optJSONObject("inline_data")
                    ?: continue
                val encoded = inline.optString("data")
                if (encoded.isNotBlank()) {
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (image != null) break
                }
            }
            image ?: throw IOException(
                "Gemini ने image नहीं लौटाई। मॉडल की उपलब्धता और API quota जाँचें।",
            )
            return Result(image!!, description)
        }
    }

    private fun encodeSource(bitmap: Bitmap): ByteArray {
        val maxSide = 1536
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else bitmap
        return try {
            ByteArrayOutputStream().use { output ->
                check(scaled.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                    "चुनी हुई फोटो encode नहीं हो सकी।"
                }
                output.toByteArray()
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val MODEL = "gemini-3.1-flash-image"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
