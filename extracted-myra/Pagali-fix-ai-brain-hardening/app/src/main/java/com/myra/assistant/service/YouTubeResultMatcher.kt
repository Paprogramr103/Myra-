package com.myra.assistant.service

import java.util.Locale
import kotlin.math.ceil

/**
 * Matches explicit titles strictly. For a pure mood/genre request, YouTube's
 * relevance-ranked first matching visible card is a valid recommendation.
 */
internal object YouTubeResultMatcher {
    private val stopWords = setOf(
        "youtube", "play", "search", "song", "songs", "video", "videos", "music",
        "gana", "gaana", "gane", "gaane", "chalao", "bajao", "lagao", "sunao",
        "sunna", "on", "the", "please", "par", "pe", "ka", "ki", "ke", "ko",
        "चलाओ", "बजाओ", "गाना", "गाने", "गाना", "सुनाओ", "पर", "पे", "का",
        "की", "के", "को", "प्ले", "करो", "कर", "दो", "मेरा", "मेरी", "यूट्यूब",
    )
    private val languageTokens = setOf("hindi", "english", "bollywood", "indian", "हिंदी", "बॉलीवुड")
    private val moodSynonyms = mapOf(
        "romantic" to setOf("romantic", "love", "ishq", "pyaar", "pyar", "mohabbat", "romance", "रोमांटिक", "प्यार", "इश्क", "मोहब्बत", "प्रेम"),
        "sad" to setOf("sad", "heartbreak", "broken", "emotional", "दर्द", "उदास", "गम", "विरह"),
        "devotional" to setOf("devotional", "bhajan", "bhakti", "aarti", "भजन", "भक्ति", "आरती", "भक्ति"),
        "party" to setOf("party", "dance", "club", "नाच", "डांस", "पार्टी"),
        "energetic" to setOf("energetic", "motivation", "workout", "hype", "जोश", "मोटिवेशन"),
        "relaxing" to setOf("relaxing", "calm", "peaceful", "soothing", "सुकून", "शांत", "आराम"),
        "classical" to setOf("classical", "raag", "शास्त्रीय", "राग"),
    )

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    fun bestMatchIndex(query: String, visibleResultLabels: List<String>): Int? {
        val normalizedQuery = normalize(query)
        val queryTokens = normalizedQuery.split(" ")
            .filter { it.length > 1 && it !in stopWords }
            .distinct()
        if (queryTokens.isEmpty()) return null

        data class Scored(val index: Int, val score: Int)
        val uniqueLabels = linkedMapOf<String, Int>()
        visibleResultLabels.forEachIndexed { index, rawLabel ->
            val label = normalize(rawLabel)
            if (label.isNotBlank()) uniqueLabels.putIfAbsent(label, index)
        }

        val minimumCoverage = if (queryTokens.size == 1) 1
            else ceil(queryTokens.size * 0.75).toInt()
        val scored = uniqueLabels.mapNotNull { (label, index) ->
            val labelTokens = label.split(" ").toSet()
            val matched = queryTokens.count { it in labelTokens }
            if (matched < minimumCoverage) return@mapNotNull null
            val phraseBonus = if (label.contains(normalizedQuery)) 1 else 0
            Scored(index, matched * 2 + phraseBonus)
        }
        if (scored.isNotEmpty()) {
            val bestScore = scored.maxOf { it.score }
            scored.filter { it.score == bestScore }.singleOrNull()?.let { return it.index }
        }

        // Mood-only requests (e.g. "romantic song chalao") do not name a
        // track. Match the user's mood against YouTube's result-card labels,
        // then use YouTube's own relevance order among those matching cards.
        val categories = moodSynonyms.filterKeys { it in queryTokens }
        val isCategoryOnly = categories.isNotEmpty() &&
            queryTokens.all { it in moodSynonyms.keys || it in languageTokens }
        if (!isCategoryOnly) return null
        val synonyms = categories.values.flatten().toSet()
        return uniqueLabels.entries.firstOrNull { (label, _) ->
            label.split(" ").any { it in synonyms }
        }?.value
    }
}
