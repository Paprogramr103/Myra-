package com.myra.assistant

import com.myra.assistant.system.wikipediaHostForQuery
import org.junit.Assert.assertEquals
import org.junit.Test

class WebResearchLanguageTest {
    @Test
    fun `Hindi Devanagari queries use Hindi Wikipedia`() {
        assertEquals("hi.wikipedia.org", wikipediaHostForQuery("मौसम और समाचार"))
    }

    @Test
    fun `English and Roman Hindi queries use English Wikipedia`() {
        assertEquals("en.wikipedia.org", wikipediaHostForQuery("latest technology news"))
        assertEquals("en.wikipedia.org", wikipediaHostForQuery("Bharat ka itihas"))
    }

    @Test
    fun `mixed query with Devanagari uses Hindi Wikipedia`() {
        assertEquals("hi.wikipedia.org", wikipediaHostForQuery("India की राजधानी"))
    }
}
