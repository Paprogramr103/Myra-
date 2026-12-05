package com.myra.assistant

import com.myra.assistant.service.YouTubeResultMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeResultMatcherTest {
    @Test
    fun selectsTheOnlyResultMeetingTheFullSpokenQuery() {
        val labels = listOf(
            "Arijit Singh - Kesariya (Official Video)",
            "Arijit Singh - Channa Mereya",
            "Kesariya dance cover",
        )
        assertEquals(0, YouTubeResultMatcher.bestMatchIndex("Arijit Singh Kesariya", labels))
    }

    @Test
    fun rejectsTwoDifferentResultsWithTheSameMatchScore() {
        val labels = listOf(
            "Arijit Singh - Kesariya Official Video",
            "Arijit Singh - Channa Mereya Official Video",
        )
        assertNull(YouTubeResultMatcher.bestMatchIndex("Arijit Singh", labels))
    }

    @Test
    fun rejectsAmbiguousSingleArtistSearchInsteadOfChoosingFirst() {
        val labels = listOf(
            "Arijit Singh - Tum Hi Ho",
            "Arijit Singh - Agar Tum Saath Ho",
        )
        assertNull(YouTubeResultMatcher.bestMatchIndex("Arijit Singh songs", labels))
    }

    @Test
    fun ignoresPlaybackCommandWordsAndSupportsHindiTitles() {
        assertEquals(
            0,
            YouTubeResultMatcher.bestMatchIndex(
                "यूट्यूब पर रोमांटिक गाने चलाओ",
                listOf("रोमांटिक गाने - हिंदी म्यूजिक"),
            ),
        )
    }

    @Test
    fun rejectsBlankOrCommandOnlyQueries() {
        assertNull(YouTubeResultMatcher.bestMatchIndex("YouTube par gaana chalao", listOf("Trending songs")))
        assertNull(YouTubeResultMatcher.bestMatchIndex(" ", listOf("Some song")))
    }
}
