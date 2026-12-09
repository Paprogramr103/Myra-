package com.myra.assistant.ai

/**
 * Conservative, language-aware confirmation matching for irreversible WhatsApp sends.
 * Negative phrases always take precedence over affirmative phrases.
 */
object WhatsAppConfirmationPolicy {
    private val negativePhrases = listOf(
        "nahi", "नहीं", "ना भेजो", "न भेजो", "मत भेजो", "mat bhejo", "मत भेजना", "mat bhejna",
        "अभी मत भेजो", "nahi bhejna", "bhejna mat", "भेजना मत", "send mat", "send mat karo",
        "मत करना", "नहीं चाहिए", "रहने दो", "छोड़ दो", "no", "not now", "dont send", "don't send",
        "do not send", "never mind", "cancel", "cancel it", "रद्द", "रोक दो", "stop",
        "बदल दो", "badal do", "change it",
    )
    private val affirmativePhrases = setOf(
        "haan", "हाँ", "जी हाँ", "जी हां", "yes", "okay", "ok", "ठीक है",
        "theek hai", "बिल्कुल", "bilkul", "send kar do", "bhej do", "भेज दो",
        "सेंड कर दो", "हाँ भेज दो", "हां भेज दो", "भेज दीजिए", "भेज देना",
        "हाँ भेज दीजिए", "हां भेज दीजिए", "जी हाँ भेज दीजिए", "जी हां भेज दीजिए",
        "हाँ, भेज दीजिए", "हां, भेज दीजिए", "जी, भेज दीजिए", "जी भेज दीजिए",
        "yes send it", "yes send", "haan bhej do", "haan bhej dijiye",
        "कर दीजिए", "कर दो", "जी कर दीजिए", "जी कर दो",
        "हाँ कर दीजिए", "हां कर दीजिए", "हाँ कर दो", "हां कर दो",
        "kar dijiye", "kar do", "ji kar dijiye", "ji kar do",
        "haan kar dijiye", "haan kar do",
    )
    fun isNegative(spokenText: String): Boolean {
        val padded = " " + normalize(spokenText) + " "
        return negativePhrases.any { phrase -> padded.contains(" " + normalize(phrase) + " ") }
    }
    fun isAffirmative(spokenText: String): Boolean {
        val normalized = normalize(spokenText)
        return normalized in affirmativePhrases.map(::normalize) && !isNegative(normalized)
    }
    private fun normalize(value: String): String = value.lowercase()
        .replace(Regex("""[,.!?।؛:]+"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
