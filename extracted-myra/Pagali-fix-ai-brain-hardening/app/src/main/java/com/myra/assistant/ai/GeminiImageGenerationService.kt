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
                    describeApiError(response.code, responseText, message),
                )
            }
            val root = JSONObject(responseText)
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (blockReason.isNotBlank() && blockReason != "BLOCK_REASON_UNSPECIFIED") {
                throw IOException("Gemini ने safety filter के कारण इस image request को रोका ($blockReason)। कृपया prompt बदलकर फिर कोशिश करें।")
            }
            val candidates = root.optJSONArray("candidates")
                ?: throw IOException("Gemini ने image candidate नहीं लौटाया।")
            val first = candidates.optJSONObject(0)
                ?: throw IOException("Gemini का image response खाली है।")
            val finishReason = first.optString("finishReason").orEmpty()
            if (finishReason.isNotBlank() && finishReason != "STOP" && finishReason != "FINISH_REASON_UNSPECIFIED") {
                val detail = first.optString("finishMessage").takeIf { it.isNotBlank() }
                throw IOException(
                    when (finishReason) {
                        "SAFETY", "IMAGE_SAFETY" -> "Gemini ने safety filter के कारण तस्वीर नहीं बनाई। कृपया prompt बदलें।"
                        "RECITATION" -> "Gemini ने इस अनुरोध को content policy के कारण रोक दिया। नया prompt दें।"
                        else -> "Gemini ने तस्वीर पूरी नहीं की ($finishReason)" + (detail?.let { ": $it" } ?: "") + "। फिर कोशिश करें।"
                    },
                )
            }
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

    private fun describeApiError(code: Int, responseText: String, message: String): String {
        val error = runCatching { JSONObject(responseText).optJSONObject("error") }.getOrNull()
        val status = error?.optString("status").orEmpty()
        val details = error?.optJSONArray("details")
        var retryDelay: String? = null
        var quotaMetric: String? = null
        if (details != null) {
            for (i in 0 until details.length()) {
                val detail = details.optJSONObject(i) ?: continue
                val type = detail.optString("@type")
                if (type.endsWith("RetryInfo")) {
                    retryDelay = detail.optString("retryDelay").takeIf { it.isNotBlank() }
                }
                val violations = detail.optJSONArray("violations")
                if (violations != null) {
                    for (j in 0 until violations.length()) {
                        val metric = violations.optJSONObject(j)?.optString("quotaMetric").orEmpty()
                        if (metric.isNotBlank()) quotaMetric = metric
                    }
                }
            }
        }
        return when {
            code == 429 || status == "RESOURCE_EXHAUSTED" -> buildString {
                append("Gemini Image API का quota/rate limit पूरा हो गया है। ")
                append("यह MYRA की स्क्रीन या prompt की गलती नहीं है। ")
                if (!retryDelay.isNullOrBlank()) append("Google द्वारा दिया गया retry समय: $retryDelay. ")
                if (!quotaMetric.isNullOrBlank()) append("सीमा: $quotaMetric. ")
                append("Quota reset होने तक प्रतीक्षा करें या Google AI Studio में इसी API Key की billing और image-model quota जाँचें।")
            }
            code == 400 -> "Gemini ने अनुरोध स्वीकार नहीं किया: ${message.ifBlank { "Prompt या image settings जाँचें।" }.take(240)}"
            code == 401 -> "Gemini API Key अमान्य है। MYRA Settings में सही key सेव करें।"
            code == 403 -> "API Key को Image model की अनुमति नहीं है या project policy ने अनुरोध रोका है। Google AI Studio में key और API access जाँचें।"
            code == 404 -> "Gemini Image model इस API Key/project के लिए उपलब्ध नहीं है। Model access जाँचें।"
            code in 500..599 -> "Google Gemini की सेवा में अस्थायी समस्या है ($code)। कुछ देर बाद फिर कोशिश करें।"
            else -> "Gemini सेवा त्रुटि ($code): ${message.take(220)}"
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
