package com.myra.assistant.ai

/**
 * Interprets the short answer spoken after MYRA asks whether to accept an incoming call.
 * This parser is intentionally used only while an incoming call decision is pending.
 */
internal object CallDecisionParser {
    enum class Decision { ACCEPT, REJECT }

    fun parse(candidates: Iterable<String>): Decision? {
        val normalized = candidates
            .map { it.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ").replace(Regex("""\s+"""), " ").trim() }
            .filter { it.isNotBlank() }

        // Reject/negative phrases are checked first so "mat uthao" is never treated as accept.
        if (normalized.any { phrase ->
                phrase in setOf("no", "nahi", "nahin", "नहीं", "ना") ||
                    listOf(
                        "reject", "decline", "cut", "end call", "hang up",
                        "nahi uthana", "nahin uthana", "mat uthao", "call mat uthao", "phone mat uthao",
                        "कॉल काटो", "कॉल काट दो", "फोन काटो", "फोन काट दो",
                        "काटो", "काट दो", "मत उठाओ", "नहीं उठाना", "फोन मत उठाओ"
                    ).any { phrase.contains(it) }
            }) return Decision.REJECT

        if (normalized.any { phrase ->
                phrase in setOf("yes", "yeah", "haan", "han", "हाँ", "हां", "जी") ||
                    listOf(
                        "accept", "answer", "pick up", "pick the call", "receive call",
                        "uthao", "utha lo", "utha do", "call uthao", "phone uthao",
                        "कॉल उठाओ", "कॉल उठा लो", "फोन उठाओ", "फोन उठा लो",
                        "उठाओ", "उठा लो", "उठा दो", "हाँ उठाओ", "हां उठाओ"
                    ).any { phrase.contains(it) }
            }) return Decision.ACCEPT

        return null
    }
}
