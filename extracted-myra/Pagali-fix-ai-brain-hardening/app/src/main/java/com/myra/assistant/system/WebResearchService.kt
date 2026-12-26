package com.myra.assistant.system

import android.text.Html
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLDecoder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Public-source web research for MYRA.
 * Uses parallel DuckDuckGo/Bing/Wikipedia search, Google News RSS and Open-Meteo (no API key required).
 * Runs from AndroidToolsExecutor on Dispatchers.IO. Results always include source URLs.
 */
class WebResearchService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        // Search/feed providers are fixed public HTTPS endpoints. Do not follow
        // redirects automatically: a compromised provider or open redirect must
        // not make the phone fetch an arbitrary LAN/private-network destination.
        // If a provider redirects, its fallback provider can still be tried.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    data class Result(val success: Boolean, val message: String)

    fun search(rawQuery: String): Result {
        val query = rawQuery.trim().take(240)
        if (query.isBlank()) return Result(false, "किस विषय की इंटरनेट पर खोज करनी है?")

        // Query independent providers in parallel and combine their results. A working
        // provider no longer suppresses corroborating results from the other providers.
        val ddg = CompletableFuture.supplyAsync({ runCatching { searchDuckDuckGo(query) }.getOrDefault(emptyList()) }, SEARCH_EXECUTOR)
        val bing = CompletableFuture.supplyAsync({ runCatching { searchBing(query) }.getOrDefault(emptyList()) }, SEARCH_EXECUTOR)
        val wiki = CompletableFuture.supplyAsync({ runCatching { searchWikipedia(query) }.getOrDefault(emptyList()) }, SEARCH_EXECUTOR)
        runCatching { CompletableFuture.allOf(ddg, bing, wiki).get(27, TimeUnit.SECONDS) }
        listOf(ddg, bing, wiki).forEach { if (!it.isDone) it.cancel(true) }
        val results = combineWebSearchResults(
            ddg.getNow(emptyList()),
            bing.getNow(emptyList()),
            wiki.getNow(emptyList()),
        )
        if (results.isEmpty()) return Result(false, "“$query” के लिए DuckDuckGo, Bing और Wikipedia से पढ़ने योग्य परिणाम नहीं मिले। इंटरनेट कनेक्शन जाँचकर या सवाल के शब्द बदलकर फिर कोशिश करें।")
        val text = buildString {
            append("इंटरनेट रिसर्च — “").append(query).append("”। DuckDuckGo, Bing और Wikipedia के उपलब्ध परिणामों को मिलाकर दोहराए गए लिंक हटाए गए हैं। ये खोज-स्निपेट हैं, पूरी रिपोर्ट नहीं; महत्वपूर्ण निर्णय से पहले मूल पेज खोलकर तारीख, लेखक और प्रमाण जाँचें।")
            results.forEachIndexed { index, item ->
                append("\n").append(index + 1).append(". ").append(item.first)
                if (item.second.isNotBlank()) append(" — ").append(item.second.take(260))
                append("\nस्रोत लिंक: ").append(item.third)
            }
            append("\nस्रोतों में मतभेद या अपर्याप्त प्रमाण हों तो निष्कर्ष को अनिश्चित मानें।")
        }
        return Result(true, text)
    }

    private fun searchDuckDuckGo(query: String): List<Triple<String, String, String>> {
        val url = HttpUrl.Builder().scheme("https").host("html.duckduckgo.com").addPathSegment("html")
            .addQueryParameter("q", query).build()
        val html = get(url.toString()).orEmpty()
        val anchors = Regex("""(?is)<a\b(?=[^>]*class=["'][^"']*result__a)([^>]*)>(.*?)</a>""")
            .findAll(html).toList()
        return anchors.mapIndexedNotNull { index, match ->
            val attributes = match.groupValues[1]
            val rawHref = Regex("""(?is)href=["']([^"']+)["']""").find(attributes)?.groupValues?.get(1)
            val href = rawHref?.let(::resolveDuckDuckGoUrl)
            val title = cleanHtml(match.groupValues[2])
            val segmentEnd = anchors.getOrNull(index + 1)?.range?.first ?: html.length
            val segment = html.substring(match.range.last + 1, segmentEnd.coerceAtMost(html.length))
            val snippet = Regex("""(?is)class=["'][^"']*result__snippet[^"']*["'][^>]*>(.*?)</(?:a|div|td)>""")
                .find(segment)?.groupValues?.get(1)?.let(::cleanHtml).orEmpty()
            if (!href.isNullOrBlank() && title.isNotBlank() && isSafeNewsSourceUrl(href)) Triple(title, snippet, href) else null
        }.distinctBy { it.third }.take(6)
    }

    /**
     * Structured, key-free fallback. Unlike the HTML providers above, the MediaWiki
     * API returns JSON and is not coupled to search-result page markup.
     */
    private fun searchWikipedia(query: String): List<Triple<String, String, String>> {
        val languageHost = wikipediaHostForQuery(query)
        val url = HttpUrl.Builder().scheme("https").host(languageHost).addPathSegment("w").addPathSegment("api.php")
            .addQueryParameter("action", "query")
            .addQueryParameter("list", "search")
            .addQueryParameter("srsearch", query)
            .addQueryParameter("srnamespace", "0")
            .addQueryParameter("srlimit", "5")
            .addQueryParameter("format", "json")
            .addQueryParameter("utf8", "1")
            .build()
        val json = get(url.toString())?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptyList()
        val items = json.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title").trim()
            if (title.isBlank()) return@mapNotNull null
            val snippet = cleanHtml(item.optString("snippet")).take(260)
            val articleUrl = HttpUrl.Builder().scheme("https").host(languageHost)
                .addPathSegment("wiki").addPathSegment(title.replace(' ', '_')).build().toString()
            Triple(title, snippet, articleUrl)
        }.distinctBy { it.third }.take(5)
    }

    /** Fallback public search provider used when DuckDuckGo returns no parsable results. */
    private fun searchBing(query: String): List<Triple<String, String, String>> {
        val url = HttpUrl.Builder().scheme("https").host("www.bing.com").addPathSegment("search")
            .addQueryParameter("q", query).build()
        val html = get(url.toString()) ?: return emptyList()
        val matches = Regex("""(?is)<h2[^>]*>\s*<a[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""")
            .findAll(html).toList()
        return matches.mapNotNull { match ->
            val href = Html.fromHtml(match.groupValues[1], Html.FROM_HTML_MODE_LEGACY).toString()
            val title = cleanHtml(match.groupValues[2])
            val next = matches.getOrNull(matches.indexOf(match) + 1)?.range?.first ?: html.length
            val segment = html.substring(match.range.last + 1, next.coerceAtMost(html.length))
            val snippet = Regex("""(?is)<p[^>]*>(.*?)</p>""").find(segment)?.groupValues?.get(1)?.let(::cleanHtml).orEmpty()
            if (isSafeNewsSourceUrl(href) && title.isNotBlank() && !href.contains("bing.com/ck/")) {
                Triple(title, snippet, href)
            } else null
        }.distinctBy { it.third }.take(5)
    }

    fun weather(rawLocation: String): Result {
        val location = rawLocation.trim().take(120)
        if (location.isBlank()) return Result(false, "मौसम बताने के लिए शहर या जगह का नाम बताइए।")
        val geoUrl = HttpUrl.Builder().scheme("https").host("geocoding-api.open-meteo.com")
            .addPathSegment("v1").addPathSegment("search")
            .addQueryParameter("name", location).addQueryParameter("count", "1")
            .addQueryParameter("language", "hi").addQueryParameter("format", "json").build()
        val geo = get(geoUrl.toString())?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return Result(false, "मौसम सेवा से जगह की जानकारी नहीं मिली। इंटरनेट जाँचें।")
        val place = geo.optJSONArray("results")?.optJSONObject(0)
            ?: return Result(false, "“$location” नाम की जगह नहीं मिली। शहर का सही नाम बताइए।")
        val lat = place.optDouble("latitude", Double.NaN)
        val lon = place.optDouble("longitude", Double.NaN)
        if (!lat.isFinite() || !lon.isFinite()) return Result(false, "इस जगह के निर्देशांक उपलब्ध नहीं हैं।")
        val forecastUrl = HttpUrl.Builder().scheme("https").host("api.open-meteo.com")
            .addPathSegment("v1").addPathSegment("forecast")
            .addQueryParameter("latitude", lat.toString()).addQueryParameter("longitude", lon.toString())
            .addQueryParameter("current", "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
            .addQueryParameter("forecast_days", "1").addQueryParameter("timezone", "auto").build()
        val forecast = get(forecastUrl.toString())?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return Result(false, "मौसम का ताज़ा डेटा अभी उपलब्ध नहीं है। थोड़ी देर बाद कोशिश करें।")
        val current = forecast.optJSONObject("current") ?: return Result(false, "मौसम का वर्तमान डेटा उपलब्ध नहीं है।")
        val daily = forecast.optJSONObject("daily")
        val max = daily?.optJSONArray("temperature_2m_max")?.optDouble(0, Double.NaN)
        val min = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, Double.NaN)
        val rain = daily?.optJSONArray("precipitation_probability_max")?.optInt(0, -1)
        val code = current.optInt("weather_code", -1)
        val description = weatherDescription(code)
        val name = listOf(place.optString("name"), place.optString("admin1"), place.optString("country"))
            .filter { it.isNotBlank() }.distinct().joinToString(", ")
        val message = buildString {
            append("मौसम अपडेट — ").append(name).append("\n")
            append("अभी: ").append(current.optDouble("temperature_2m")).append("°C, ").append(description).append("\n")
            append("महसूस हो रहा: ").append(current.optDouble("apparent_temperature")).append("°C; ")
            append("नमी: ").append(current.optInt("relative_humidity_2m")).append("%; ")
            append("हवा: ").append(current.optDouble("wind_speed_10m")).append(" km/h.\n")
            if (max?.isFinite() == true && min?.isFinite() == true) append("आज का तापमान: ").append(min).append("°C से ").append(max).append("°C.\n")
            if (rain != null && rain >= 0) append("बारिश की अधिकतम संभावना: ").append(rain).append("%.\n")
            append("स्रोत: Open-Meteo — https://open-meteo.com/")
        }
        return Result(true, message)
    }

    fun news(rawTopic: String): Result {
        val topic = rawTopic.trim().take(120)
        val builder = HttpUrl.Builder().scheme("https").host("news.google.com").addPathSegment("rss")
        if (topic.isNotBlank()) builder.addPathSegment("search").addQueryParameter("q", topic)
        val url = builder.addQueryParameter("hl", "hi").addQueryParameter("gl", "IN").addQueryParameter("ceid", "IN:hi").build()
        val xml = get(url.toString()) ?: return Result(false, "अभी समाचार फ़ीड नहीं खुल रही। इंटरनेट जाँचकर फिर कोशिश करें।")
        val items = parseNews(xml).take(7)
        if (items.isEmpty()) return Result(false, "इस समय समाचार फ़ीड में परिणाम नहीं मिले।")
        val heading = if (topic.isBlank()) "आज की मुख्य खबरें" else "“$topic” से जुड़ी खबरें"
        val message = buildString {
            append(heading).append(" — Google News RSS\n")
            items.forEachIndexed { index, item ->
                append(index + 1).append(". ").append(item.first).append("\n")
                if (item.second.isNotBlank()) append("समय: ").append(item.second).append("\n")
                append("लिंक: ").append(item.third).append("\n")
            }
            append("समाचार का समय और पूरी खबर खोलकर सत्यापित करें।")
        }
        return Result(true, message)
    }

    private fun get(url: String): String? = runCatching {
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
            .header("Accept-Language", "hi-IN,hi;q=0.9,en;q=0.8").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()?.takeIf { it.isNotBlank() && it.length < 2_000_000 }
        }
    }.getOrNull()

    private fun parseNews(xml: String): List<Triple<String, String, String>> =
        parseNewsFeed(xml)


    private fun resolveDuckDuckGoUrl(raw: String): String {
        val decoded = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
        val target = Regex("""[?&]uddg=([^&]+)""").find(decoded)?.groupValues?.get(1)
        return if (target != null) runCatching { URLDecoder.decode(target, "UTF-8") }.getOrDefault(decoded) else decoded
    }

    private fun cleanHtml(raw: String): String =
        Html.fromHtml(raw.replace(Regex("""(?is)<br\s*/?>"""), " "), Html.FROM_HTML_MODE_LEGACY)
            .toString().replace(Regex("\\s+"), " ").trim()

    companion object {
        // Three lightweight public-source requests run concurrently; daemon threads
        // avoid keeping the Android process alive after a screen is closed.
        private val SEARCH_EXECUTOR = Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "myra-web-search").apply { isDaemon = true }
        }
    }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "आसमान साफ़"
        1, 2 -> "आंशिक बादल"
        3 -> "बादल छाए हुए"
        45, 48 -> "कोहरा"
        51, 53, 55, 56, 57 -> "हल्की बूंदाबांदी"
        61, 63, 65, 66, 67 -> "बारिश"
        71, 73, 75, 77 -> "बर्फ़बारी"
        80, 81, 82 -> "बारिश की बौछारें"
        85, 86 -> "बर्फ़ की बौछारें"
        95, 96, 99 -> "गरज-चमक के साथ तूफ़ान"
        else -> "मौसम की स्थिति उपलब्ध"
    }
}


/** Merge public-provider results, remove duplicate destinations, and keep a bounded list. */
internal fun combineWebSearchResults(
    duckDuckGo: List<Triple<String, String, String>>,
    bing: List<Triple<String, String, String>>,
    wikipedia: List<Triple<String, String, String>>,
): List<Triple<String, String, String>> {
    val seen = mutableSetOf<String>()
    val interleaved = buildList {
        val maxSize = maxOf(duckDuckGo.size, bing.size, wikipedia.size)
        for (index in 0 until maxSize) {
            duckDuckGo.getOrNull(index)?.let(::add)
            bing.getOrNull(index)?.let(::add)
            wikipedia.getOrNull(index)?.let(::add)
        }
    }
    return interleaved.mapNotNull { item ->
        val title = item.first.trim()
        val snippet = item.second.trim()
        val url = item.third.trim()
        if (title.isBlank() || !isSafeNewsSourceUrl(url)) return@mapNotNull null
        val key = runCatching {
            val uri = java.net.URI(url)
            (uri.host.orEmpty().lowercase() + uri.rawPath.orEmpty().trimEnd('/') + "?" + uri.rawQuery.orEmpty())
        }.getOrDefault(url.lowercase())
        if (!seen.add(key)) null else Triple(title, snippet, url)
    }.take(8)
}

/** Selects the matching Wikipedia language for Hindi (Devanagari) or English queries. */
internal fun wikipediaHostForQuery(query: String): String =
    if (query.any { it.code in 0x0900..0x097F }) "hi.wikipedia.org" else "en.wikipedia.org"


/**
 * Accept only ordinary public HTTPS source URLs before exposing feed links to the UI.
 * Reject credentials, non-standard ports, malformed hosts, and control/space characters.
 */
internal fun isSafeNewsSourceUrl(value: String): Boolean = runCatching {
    if (value.isBlank() || value.any { it.isWhitespace() || it.isISOControl() }) return@runCatching false
    val uri = java.net.URI(value)
    val host = uri.host?.removePrefix("[")?.removeSuffix("]")?.lowercase().orEmpty()
    val ipv4Literal = host.matches(Regex("""\d{1,3}(?:\.\d{1,3}){3}""")) &&
        host.split('.').all { it.toIntOrNull() in 0..255 }
    val localHost = host == "localhost" ||
        host.endsWith(".localhost") || host.endsWith(".local") ||
        host.endsWith(".internal") || host.endsWith(".lan") || host.endsWith(".home")
    uri.scheme.equals("https", ignoreCase = true) &&
        host.isNotBlank() && host.contains('.') &&
        !host.contains(':') && !ipv4Literal && !localHost &&
        uri.rawUserInfo == null &&
        (uri.port == -1 || uri.port == 443)
}.getOrDefault(false)


/**
 * Parses Google News RSS (<item>) and Atom (<entry>) feeds.
 * This small parser deliberately avoids platform XML-pull implementations so the
 * same feed fixtures behave identically in local JVM tests and on Android.
 */
internal fun parseNewsFeed(xml: String): List<Triple<String, String, String>> {
    val entryPattern = Regex(
        """(?is)<(?:[\w.-]+:)?(item|entry)\b[^>]*>(.*?)</(?:[\w.-]+:)?\1\s*>"""
    )
    val results = entryPattern.findAll(xml).mapNotNull { match ->
        val body = match.groupValues[2]
        val titleRaw = Regex("""(?is)<(?:[\w.-]+:)?title\b[^>]*>(.*?)</(?:[\w.-]+:)?title\s*>""")
            .find(body)?.groupValues?.get(1).orEmpty()
        val title = decodeNewsXmlText(titleRaw)
        val linkTag = Regex("""(?is)<(?:[\w.-]+:)?link\b([^>]*)>(.*?)</(?:[\w.-]+:)?link\s*>|<(?:[\w.-]+:)?link\b([^>]*)/\s*>""")
            .findAll(body).firstOrNull { linkMatch ->
                val attrs = linkMatch.groupValues[1] + linkMatch.groupValues[3]
                val rel = Regex("""(?i)\brel\s*=\s*["']([^"']+)["']""")
                    .find(attrs)?.groupValues?.get(1)
                rel.isNullOrBlank() || rel.equals("alternate", ignoreCase = true)
            }
        val attrs = linkTag?.let { it.groupValues[1] + it.groupValues[3] }.orEmpty()
        val href = Regex("""(?i)\bhref\s*=\s*["']([^"']+)["']""")
            .find(attrs)?.groupValues?.get(1)
        val linkRaw = href ?: linkTag?.groupValues?.get(2).orEmpty()
        val link = decodeNewsXmlText(linkRaw)
        val dateRaw = Regex(
            """(?is)<(?:[\w.-]+:)?(?:pubDate|published|updated)\b[^>]*>(.*?)</(?:[\w.-]+:)?(?:pubDate|published|updated)\s*>"""
        ).find(body)?.groupValues?.get(1).orEmpty()
        val date = decodeNewsXmlText(dateRaw)
        if (title.isBlank() || !isSafeNewsSourceUrl(link)) null else Triple(title, date, link)
    }.toList()
    return results.distinctBy { it.third }
}

private fun decodeNewsXmlText(raw: String): String {
    val unwrapped = raw.trim()
        .removePrefix("<![CDATA[").removeSuffix("]]>")
    // Keep the feed parser JVM-testable: android.text.Html is unavailable in
    // local unit tests. Decode XML entities directly without loading Android APIs.
    val decoded = Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos);").replace(unwrapped) { match ->
        when (val entity = match.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> {
                val codePoint = if (entity.startsWith("#x", ignoreCase = true)) {
                    entity.substring(2).toIntOrNull(16)
                } else {
                    entity.removePrefix("#").toIntOrNull()
                }
                codePoint?.takeIf { Character.isValidCodePoint(it) }
                    ?.let { String(Character.toChars(it)) } ?: match.value
            }
        }
    }
    return decoded.replace(Regex("\\s+"), " ").trim()
}
