package com.myra.assistant

import com.myra.assistant.system.combineWebSearchResults
import com.myra.assistant.system.wikipediaHostForQuery
import com.myra.assistant.system.parseNewsFeed
import com.myra.assistant.system.isSafeNewsSourceUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class WebResearchLanguageTest {
    @Test
    fun `web search merges providers removes duplicate urls and rejects unsafe links`() {
        val merged = combineWebSearchResults(
            listOf(
                Triple("Official result", "primary snippet", "https://gov.example/guide"),
                Triple("Duplicate title", "same destination", "https://gov.example/guide"),
            ),
            listOf(
                Triple("Independent result", "second provider", "https://university.example/topic"),
                Triple("Unsafe", "bad destination", "javascript:alert(1)"),
            ),
            listOf(
                Triple("Wikipedia result", "encyclopedia context", "https://en.wikipedia.org/wiki/Topic"),
            ),
        )
        assertEquals(3, merged.size)
        assertEquals("Official result", merged[0].first)
        assertEquals("Independent result", merged[1].first)
        assertEquals("Wikipedia result", merged[2].first)
    }

    @Test
    fun `web search result list is capped at eight entries`() {
        val results = (1..12).map {
            Triple("Title $it", "Snippet $it", "https://source$it.example/page")
        }
        assertEquals(8, combineWebSearchResults(results, emptyList(), emptyList()).size)
    }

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

    @Test
    fun `RSS news items preserve title date and HTTPS source link`() {
        val xml = """<?xml version="1.0"?><rss><channel>
            <item><title>मुख्य खबर</title><link>https://news.example/story</link>
            <pubDate>Tue, 23 Dec 2026 01:00:00 GMT</pubDate></item>
        </channel></rss>"""
        val items = parseNewsFeed(xml)
        assertEquals(1, items.size)
        assertEquals("मुख्य खबर", items[0].first)
        assertEquals("Tue, 23 Dec 2026 01:00:00 GMT", items[0].second)
        assertEquals("https://news.example/story", items[0].third)
    }

    @Test
    fun `Atom news entries read alternate href and published date`() {
        val xml = """<?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>Technology update</title><link rel="alternate" href="https://news.example/atom"/>
            <published>2026-12-23T01:00:00Z</published></entry>
        </feed>"""
        val items = parseNewsFeed(xml)
        assertEquals(1, items.size)
        assertEquals("Technology update", items[0].first)
        assertEquals("2026-12-23T01:00:00Z", items[0].second)
        assertEquals("https://news.example/atom", items[0].third)
    }

    @Test
    fun `news parser ignores non HTTPS links and duplicate URLs`() {
        val xml = """<rss><channel>
            <item><title>Unsafe</title><link>javascript:alert(1)</link></item>
            <item><title>First</title><link>https://news.example/same</link></item>
            <item><title>Duplicate</title><link>https://news.example/same</link></item>
        </channel></rss>"""
        val items = parseNewsFeed(xml)
        assertEquals(1, items.size)
        assertEquals("First", items[0].first)
    }
    @Test
    fun `RSS parser decodes named and numeric XML entities without Android Html`() {
        val xml = """<rss><channel>
            <item><title>Tom &amp; Jerry &#x1F431; &#233;</title>
            <link>https://news.example/story?a=1&amp;b=2</link>
            <pubDate><![CDATA[Wed, 23 Dec 2026 01:00:00 GMT]]></pubDate></item>
        </channel></rss>"""
        val items = parseNewsFeed(xml)
        assertEquals(1, items.size)
        assertEquals("Tom & Jerry 🐱 é", items[0].first)
        assertEquals("Wed, 23 Dec 2026 01:00:00 GMT", items[0].second)
        assertEquals("https://news.example/story?a=1&b=2", items[0].third)
    }


    @Test
    fun `news source URL validation accepts public HTTPS and rejects unsafe destinations`() {
        assertEquals(true, isSafeNewsSourceUrl("https://news.example/story?a=1"))
        assertEquals(true, isSafeNewsSourceUrl("https://news.example:443/story"))
        assertEquals(false, isSafeNewsSourceUrl("http://news.example/story"))
        assertEquals(false, isSafeNewsSourceUrl("javascript:alert(1)"))
        assertEquals(false, isSafeNewsSourceUrl("https://user:pass@news.example/story"))
        assertEquals(false, isSafeNewsSourceUrl("https://news.example:8443/story"))
        assertEquals(false, isSafeNewsSourceUrl("https://news.example/a b"))
        assertEquals(false, isSafeNewsSourceUrl("https://localhost/story"))
        assertEquals(false, isSafeNewsSourceUrl("https://printer.local/story"))
        assertEquals(false, isSafeNewsSourceUrl("https://127.0.0.1/story"))
        assertEquals(false, isSafeNewsSourceUrl("https://192.168.1.10/story"))
        assertEquals(false, isSafeNewsSourceUrl("https://[::1]/story"))
        assertEquals(false, isSafeNewsSourceUrl(""))
    }
}
