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
        .replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ")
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

    // Spoken relationship words/honorifics are not part of the saved contact name.
    // Keep actual name tokens strict so a short name never accidentally selects a similar contact.
    private val ignoredContactTokens = setOf(
        "ji", "jee", "mr", "mrs", "ms", "shri", "smt",
        "bhai", "bhaiya", "bhaiyya", "brother", "bro", "sir",
        "didi", "behen", "sister", "uncle", "aunty", "auntie", "madam",
        "ko", "ka", "ki", "ke", "please",
        "जी", "श्री", "श्रीमती", "भाई", "भैया", "दादा", "दीदी", "बहन",
        "अंकल", "आंटी", "मैडम", "सर", "को", "का", "की", "के",
    )

    fun contactSearchTokens(value: String): List<String> =
        normalize(value).split(" ").filter { it.isNotBlank() && it !in ignoredContactTokens }

    /** Per-token script variants let Hindi speech match Latin-script contacts without
     * weakening full-token matching (for example, Raj must not match Rajesh).
     */
    /** Deterministic Devanagari transliteration fallback; does not depend on device ICU data. */
    private fun transliterateDevanagari(value: String): String {
        val consonants = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
            'च' to "c", 'छ' to "ch", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
            'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
            'क़' to "q", 'ख़' to "kh", 'ग़' to "gh", 'ज़' to "z",
            'ड़' to "r", 'ढ़' to "rh", 'फ़' to "f",
        )
        val vowels = mapOf(
            'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i",
            'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri", 'ए' to "e",
            'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        )
        val matras = mapOf(
            'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u",
            'ू' to "u", 'ृ' to "ri", 'े' to "e", 'ै' to "ai",
            'ो' to "o", 'ौ' to "au",
        )
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            when {
                consonants.containsKey(ch) -> {
                    out.append(consonants.getValue(ch)).append('a')
                    if (i + 1 < value.length) {
                        val next = value[i + 1]
                        when {
                            next == '्' -> {
                                out.setLength(out.length - 1)
                                i++
                            }
                            matras.containsKey(next) -> {
                                out.setLength(out.length - 1)
                                out.append(matras.getValue(next))
                                i++
                            }
                            next == '़' -> i++
                        }
                    }
                }
                vowels.containsKey(ch) -> out.append(vowels.getValue(ch))
                ch == 'ं' || ch == 'ँ' -> out.append('n')
                ch == 'ः' -> out.append('h')
                ch == 'ऽ' -> out.append(' ')
                ch == '़' || ch == '्' || ch in matras -> Unit
                else -> out.append(ch)
            }
            i++
        }
        return out.toString()
    }

    private fun contactTokenVariants(value: String): List<Set<String>> {
        val rawTokens = normalize(value).split(" ")
            .filter { it.isNotBlank() && it !in ignoredContactTokens }
        return rawTokens.map { rawToken ->
            val variants = linkedSetOf(rawToken)
            val deterministicLatin = transliterateDevanagari(rawToken)
            if (deterministicLatin != rawToken) {
                val token = normalize(deterministicLatin).replace(" ", "")
                if (token.isNotBlank()) variants += token
            }
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                // Keep successful transliteration stages independently; an unavailable
                // ICU transliterator must not discard the Hindi-to-Latin fallback.
                val latinCandidates = mutableListOf<String>()
                runCatching {
                    android.icu.text.Transliterator.getInstance("Any-Latin")
                        .transliterate(rawToken)
                }.onSuccess { latinCandidates.add(it) }
                runCatching {
                    android.icu.text.Transliterator.getInstance("Devanagari-Latin")
                        .transliterate(rawToken)
                }.onSuccess { latinCandidates.add(it) }

                latinCandidates.forEach { latin ->
                    val asciiCandidate = runCatching {
                        android.icu.text.Transliterator.getInstance("Latin-ASCII")
                            .transliterate(latin)
                    }.getOrNull()
                    listOfNotNull(latin, asciiCandidate).forEach { candidate ->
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
