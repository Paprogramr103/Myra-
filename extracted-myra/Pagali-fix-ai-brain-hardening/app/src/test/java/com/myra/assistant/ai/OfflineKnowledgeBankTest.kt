package com.myra.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
import com.myra.assistant.model.AppCommand

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineKnowledgeBankTest {
    @Test
    fun `starter pack contains all planned top level knowledge domains`() {
        assertTrue(OfflineKnowledgeBank.entryCount() >= 25)
        assertEquals(25, OfflineKnowledgeBank.domains().size)
    }

    @Test
    fun `finds Hindi foundational science knowledge offline`() {
        val result = OfflineKnowledgeBank.search("वैज्ञानिक विधि और प्रयोग")
        assertTrue(result.success)
        assertTrue(result.message.contains("वैज्ञानिक विधि"))
        assertTrue(result.message.contains("OFFLINE FOUNDATION KNOWLEDGE"))
    }

    @Test
    fun `finds English foundational maths knowledge offline`() {
        val result = OfflineKnowledgeBank.search("percentage calculation")
        assertTrue(result.success)
        assertTrue(result.message.contains("प्रतिशत"))
    }

    @Test
    fun `unknown and empty queries are honest and bounded`() {
        assertFalse(OfflineKnowledgeBank.search("").success)
        val unknown = OfflineKnowledgeBank.search("quantum chromodynamics")
        assertFalse(unknown.success)
        assertTrue(unknown.message.contains("नहीं मिला"))
        assertTrue(OfflineKnowledgeBank.search("science", limit = 99).matchedCount <= 5)
    }

    @Test
    fun `offline knowledge is a registered Gemini tool mapped to native command`() {
        assertTrue(ToolRegistry.definitions.any { it.name == "search_offline_knowledge" })
        val declarations = ToolRegistry.geminiToolDeclarationsJson()
        assertTrue((0 until declarations.length()).any {
            declarations.getJSONObject(it).optString("name") == "search_offline_knowledge"
        })
        val command = ToolRegistry.toAppCommand(
            "search_offline_knowledge",
            JSONObject().put("query", "basic science"),
        )
        assertEquals(AppCommand.OFFLINE_KNOWLEDGE_SEARCH, command?.type)
        assertEquals("basic science", command?.params?.get("query"))
    }
}
