package com.myra.assistant.service

import java.util.Locale
import kotlin.math.ceil

/**
 * Conservative matching for visible YouTube result labels.
 *
 * Returns an index only when one distinct visible result is the clear best
 * match. Ambiguous results intentionally produce null so automation does not
 * play a different song just because it appeared first.
 */
internal object YouTubeResultMatcher {
    private val stopWords = setOf(
        "youtube", "play", "search", "song", "songs", "video", "videos", "music",
        "gana", "gaana", "gane", "gaane", "chalao", "bajao", "lagao", "sunao",
        "sunna", "on", "the", "please", "par", "pe", "ka", "ki", "ke", "ko",
        "चलाओ", "बजाओ", "गाना", "गाने", "गाना", "सुनाओ", "पर", "पे", "का",
        "की", "के", "को", "प्ले", "करो", "कर", "दो", "मेरा", "मेरी", "यूट्यूब",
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
            // Prefer the complete spoken phrase, but never use list order to
            // resolve equal scores between different visible results.
            val phraseBonus = if (label.contains(normalizedQuery)) 1 else 0
            Scored(index, matched * 2 + phraseBonus)
        }
        if (scored.isEmpty()) return null
        val bestScore = scored.maxOf { it.score }
        val best = scored.filter { it.score == bestScore }
        return best.singleOrNull()?.index
    }
}
