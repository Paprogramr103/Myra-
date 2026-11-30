package com.myra.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBrainRouterTest {

    @Test
    fun `routes technical requests to technology brain`() {
        assertEquals(MultiBrainRouter.Brain.TECHNOLOGY, MultiBrainRouter.route("Android APK Gradle build error").brain)
    }

    @Test
    fun `routes finance requests to business finance brain`() {
        assertEquals(MultiBrainRouter.Brain.BUSINESS_FINANCE, MultiBrainRouter.route("Help me make a monthly budget and understand investment risk").brain)
    }

    @Test
    fun `routes creative requests to creativity brain`() {
        assertEquals(MultiBrainRouter.Brain.CREATIVITY, MultiBrainRouter.route("एक सुंदर greeting card और कविता बनाओ").brain)
    }

    @Test
    fun `routes translation requests to language brain`() {
        assertEquals(MultiBrainRouter.Brain.LANGUAGE, MultiBrainRouter.route("इसका अंग्रेजी में अनुवाद करो").brain)
    }

    @Test
    fun `routes recall requests to memory brain`() {
        assertEquals(MultiBrainRouter.Brain.MEMORY, MultiBrainRouter.route("पिछली बार मैंने क्या कहा था").brain)
    }

    @Test
    fun `safety takes priority when a request mixes domains`() {
        assertEquals(MultiBrainRouter.Brain.SAFETY, MultiBrainRouter.route("Android app में OTP और privacy safety कैसे रखें").brain)
    }

    @Test
    fun `unknown or blank input safely uses master coordinator`() {
        assertEquals(MultiBrainRouter.Brain.MASTER, MultiBrainRouter.route("नमस्ते मायरा").brain)
        assertEquals(MultiBrainRouter.Brain.MASTER, MultiBrainRouter.route("  ").brain)
    }

    @Test
    fun `route exposes a nonempty signal for matched request`() {
        val route = MultiBrainRouter.route("Explain science")
        assertTrue(route.confidence > 0)
        assertTrue(route.matchedSignals.isNotEmpty())
    }
}
