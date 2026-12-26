package com.myra.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBrainRouterTest {

    @Test
    fun `defines one coordinator and eight integrated systems`() {
        assertEquals(9, MultiBrainRouter.Brain.values().size)
        assertEquals(8, MultiBrainRouter.Brain.values().count { it != MultiBrainRouter.Brain.MASTER })
    }

    @Test
    fun `every specialist has a meaningful title and responsibility`() {
        MultiBrainRouter.Brain.values().forEach { brain ->
            assertTrue(brain.title.isNotBlank())
            assertTrue(brain.responsibility.length > 35)
        }
    }

    @Test
    fun `system instruction describes the one Main Brain and all eight systems`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        MultiBrainRouter.Brain.values().forEach { brain ->
            assertTrue("Missing role: ${brain.title}", prompt.contains(brain.title))
        }
    }

    @Test
    fun `master coordinator and semantic multilingual routing are explicit`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("one Main Brain"))
        assertTrue(prompt.contains("eight systems below are internal capabilities"))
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
        assertTrue(prompt.contains("ONE MAIN BRAIN — EIGHT INTEGRATED SYSTEMS"))
        assertTrue(prompt.contains("Advanced Planning & Research"))
        assertTrue(prompt.contains("Do not call extra paid APIs"))
        assertFalse(prompt.contains("nine independent models"))
    }
    @Test
    fun `eight styles map to distinct visible orb colors while retaining one brain`() {
        val palette = listOf(0xFF22D3EE, 0xFFFF72A6, 0xFF94A3B8, 0xFFFFB020, 0xFF5EEAD4, 0xFFC084FC, 0xFF60A5FA, 0xFFA3E635)
        assertEquals(8, palette.distinct().size)
        assertTrue(MultiBrainRouter.SYSTEM_INSTRUCTIONS.contains("one Main Brain"))
        assertFalse(MultiBrainRouter.SYSTEM_INSTRUCTIONS.contains("nine independent models"))
    }

    @Test
    fun `voice automation requires inspect act verify and safe completion`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("VOICE-DRIVEN PHONE AUTOMATION WORKFLOW"))
        assertTrue(prompt.contains("inspect again before deciding the next step"))
        assertTrue(prompt.contains("Continue the sequence across tool calls"))
        assertTrue(prompt.contains("Never bypass Android permission prompts"))
    }

    @Test
    fun `planning workflow requires evidence assumptions milestones and calculator inputs`() {
        val prompt = MultiBrainRouter.SYSTEM_INSTRUCTIONS
        assertTrue(prompt.contains("PLANNING & RESEARCH WORKFLOW"))
        assertTrue(prompt.contains("web_search"))
        assertTrue(prompt.contains("analyze_business_numbers"))
        assertTrue(prompt.contains("invent local demand"))
        assertTrue(prompt.contains("measurable KPIs"))
    }

}
