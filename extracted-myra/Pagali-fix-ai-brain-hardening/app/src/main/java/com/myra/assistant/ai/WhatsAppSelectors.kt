package com.myra.assistant.ai

/** Pure selector ranking for current-screen WhatsApp observations; never accepts coordinates from the LLM. */
data class WhatsAppUiElement(
    val observationId: Long,
    val index: Int,
    val packageName: String,
    val resourceId: String = "",
    val text: String = "",
    val contentDescription: String = "",
    val className: String = "",
    val visible: Boolean = true,
    val enabled: Boolean = true,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val password: Boolean = false,
    val depth: Int = 0,
)

object WhatsAppSelectors {
    private val allowedPackages = setOf("com.whatsapp", "com.whatsapp.w4b")
    fun normalize(value: String): String = value.lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .replace(Regex("""\s+"""), " ").trim()

    /** WhatsApp rows often expose contact name plus preview on separate lines.
     * Match only the first visible label exactly; never fuzzy-match another person.
     */
    fun matchesExactContactLabel(visibleLabel: String, requestedName: String): Boolean {
        val expected = normalize(requestedName)
        if (expected.isBlank()) return false
        val firstLabel = visibleLabel.lineSequence().firstOrNull().orEmpty()
            .substringBefore(" • ")
            .trim()
        return normalize(firstLabel) == expected
    }

    private val ignoredContactTokens = setOf("ji", "jee", "mr", "mrs", "ms", "shri", "smt", "ko", "ka", "ki", "ke", "please", "जी", "श्री", "श्रीमती", "को", "का", "की", "के")

    fun contactSearchTokens(value: String): List<String> =
        normalize(value).split(" ").filter { it.isNotBlank() && it !in ignoredContactTokens }

    /** Per-token script variants let Hindi speech match Latin-script contacts without
     * weakening full-token matching (for example, Raj must not match Rajesh).
     */
    private fun contactTokenVariants(value: String): List<Set<String>> {
        val rawTokens = normalize(value).split(" ")
            .filter { it.isNotBlank() && it !in ignoredContactTokens }
        return rawTokens.map { rawToken ->
            val variants = linkedSetOf(rawToken)
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                // Keep each successful ICU stage independently: some Android/Robolectric
                // ICU builds lack one transliterator ID even when another is available.
                val transliterator = android.icu.text.Transliterator::class.java
                val latinCandidates = buildList {
                    runCatching {
                        add(transliterator.getInstance("Any-Latin").transliterate(rawToken))
                    }
                    runCatching {
                        add(transliterator.getInstance("Devanagari-Latin").transliterate(rawToken))
                    }
                }
                latinCandidates.forEach { latin ->
                    // Preserve the intermediate transliteration as a fallback, then add
                    // an accent-free form so Jyoti and ज्योति compare consistently.
                    listOf(latin, runCatching {
                        transliterator.getInstance("Latin-ASCII").transliterate(latin)
                    }.getOrNull().orEmpty()).forEach { candidate ->
                        val asciiComparable = java.text.Normalizer.normalize(
                            candidate,
                            java.text.Normalizer.Form.NFD,
                        ).replace(Regex("[\\p{Mn}\\p{Mc}\\p{Me}]"), "")
                        val token = normalize(asciiComparable).replace(" ", "")
                        if (token.isNotBlank()) variants += token
                    }
                }
            }
            variants
        }
    }

    fun contactComparableTokens(value: String): List<String> =
        contactTokenVariants(value).map { it.last() }

    /** Every requested name token must match a complete contact-name token. */
    fun matchesContactName(contactName: String, requestedName: String): Boolean {
        val requested = contactTokenVariants(requestedName)
        val actual = contactTokenVariants(contactName)
        return requested.isNotEmpty() && actual.isNotEmpty() &&
            requested.all { wanted -> actual.any { contactToken -> wanted.intersect(contactToken).isNotEmpty() } }
    }

    fun resolve(
        elements: List<WhatsAppUiElement>,
        observationId: Long,
        expectedPackage: String,
        resourceIds: Set<String> = emptySet(),
        exactDescriptions: Set<String> = emptySet(),
        exactTexts: Set<String> = emptySet(),
        normalizedQuery: String? = null,
        requireClickable: Boolean = true,
    ): WhatsAppUiElement? {
        if (expectedPackage !in allowedPackages) return null
        val current = elements.filter {
            it.observationId == observationId && it.packageName == expectedPackage &&
                it.visible && it.enabled && (!requireClickable || it.clickable)
        }
        val ids = resourceIds.map(::normalize).toSet()
        val descriptions = exactDescriptions.map(::normalize).toSet()
        val texts = exactTexts.map(::normalize).toSet()
        val query = normalizedQuery?.let(::normalize)?.takeIf { it.isNotBlank() }
        fun rank(e: WhatsAppUiElement): Int {
            val id = normalize(e.resourceId.substringAfterLast("/"))
            val desc = normalize(e.contentDescription)
            val txt = normalize(e.text)
            return when {
                id in ids -> 0
                desc in descriptions -> 1
                txt in texts -> 2
                query != null && txt == query -> 3
                query != null && txt.length <= 48 && txt.contains(query) -> 4
                else -> Int.MAX_VALUE
            }
        }
        return current.map { it to rank(it) }.filter { it.second != Int.MAX_VALUE }
            .sortedWith(compareBy<Pair<WhatsAppUiElement, Int>> { it.second }.thenBy { it.first.depth }.thenBy { it.first.index })
            .firstOrNull()?.first
    }

    fun isSensitiveGate(elements: List<WhatsAppUiElement>): Boolean = elements.any { e ->
        val text = normalize(e.text + " " + e.contentDescription)
        e.password || listOf(
            "verify your phone number", "enter code", "two step verification", "restore from backup",
            "report spam", "account may be at risk", "verification code", "phone number",
            "फोन नंबर सत्यापित", "कोड दर्ज", "पिन दर्ज", "बैकअप बहाल",
        ).any { text.contains(normalize(it)) }
    }
}
