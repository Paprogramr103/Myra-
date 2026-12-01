package com.myra.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBrainRouterTest {

    @Test
    fun `defines exactly nine specialist roles`() {
        assertEquals(9, MultiBrainRouter.Brain.values().size)
    }

    @Test
    fun `every specialist has a meaningful title and responsibility`() {
        MultiBrainRouter.Brain.values().forEach { brain ->
            assertTrue(brain.title.isNotBlank())
            assertTrue(brain.responsibility.length > 35)
        }
    }

    @Test
    fun `system instruction describes all eight roles`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        MultiBrainRouter.Brain.values().forEach { brain ->
            assertTrue("Missing role: ${brain.title}", prompt.contains(brain.title))
        }
    }

    @Test
    fun `master coordinator and semantic multilingual routing are explicit`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("Master Coordinator"))
        assertTrue(prompt.contains("Selection is semantic"))
        assertTrue(prompt.contains("Hindi, Hinglish, English"))
        assertTrue(prompt.contains("mixed-domain"))
    }

    @Test
    fun `safety veto and permission gates are explicit`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("veto unsafe"))
        assertTrue(prompt.contains("confirmation gates"))
        assertTrue(prompt.contains("consent-dependent"))
    }

    @Test
    fun `architecture does not claim separate paid models`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("one currently configured Gemini Live model"))
        assertTrue(prompt.contains("NINE SPECIALIST REASONING ROLES"))
        assertTrue(prompt.contains("Advanced Planning & Research"))
        assertTrue(prompt.contains("Do not call extra paid APIs"))
        assertFalse(prompt.contains("nine independent models"))
    }
    @Test
    fun `planning workflow requires evidence assumptions milestones and calculator inputs`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("PLANNING & RESEARCH WORKFLOW"))
        assertTrue(prompt.contains("web_search"))
        assertTrue(prompt.contains("analyze_business_numbers"))
        assertTrue(prompt.contains("Never invent local demand"))
        assertTrue(prompt.contains("measurable KPIs"))
    }

}
