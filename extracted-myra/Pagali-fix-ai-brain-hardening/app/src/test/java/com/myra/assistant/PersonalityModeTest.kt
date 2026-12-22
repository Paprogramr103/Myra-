package com.myra.assistant

import com.myra.assistant.model.PersonalityMode
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.ai.GeminiLiveClient
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalityModeTest {
    @Test
    fun exposesOneUnifiedAdaptivePersonality() {
        assertEquals(1, PersonalityMode.entries.size)
        assertEquals(PersonalityMode.ADAPTIVE, PersonalityMode.entries.single())
        assertEquals("ADAPTIVE", PersonalityMode.ADAPTIVE.key)
    }

    @Test
    fun migratesAllLegacyPersonalityKeysToAdaptive() {
        listOf("GF", "ASSISTANT", "FRIENDLY", "CARING", "PROFESSIONAL", "ENERGETIC", "CALM", "PLAYFUL", "STUDY", "FOCUS", null)
            .forEach { assertEquals(PersonalityMode.ADAPTIVE, PersonalityMode.fromKey(it)) }
    }
    @Test
    fun toolExecutionBudgetBoundsStepsAndResetsForNextTurn() {
        val budget = com.myra.assistant.ai.ToolExecutionBudget(maxSteps = 3)
        budget.beginTurn()
        org.junit.Assert.assertTrue(budget.tryAcquire())
        org.junit.Assert.assertTrue(budget.tryAcquire())
        org.junit.Assert.assertTrue(budget.tryAcquire())
        org.junit.Assert.assertFalse(budget.tryAcquire())
        assertEquals(3, budget.usedSteps())

        budget.beginTurn()
        assertEquals(0, budget.usedSteps())
        org.junit.Assert.assertTrue(budget.tryAcquire())
    }

    @Test
    fun systemPromptIncludesVerifiedReasoningAndSafetyProtocol() {
        val prompt = GeminiLiveClient.buildSystemPrompt(MyraSettings())
        listOf(
            "Reasoning and task-orchestration protocol",
            "Break multi-step tasks",
            "inspect success",
            "obtain clear user confirmation",
            "report only verified completed actions",
            "Never pretend"
        ).forEach { phrase ->
            org.junit.Assert.assertTrue("Missing prompt rule: $phrase", prompt.contains(phrase, ignoreCase = true))
        }
    }

    @Test
    fun systemPromptKeepsAdaptivePersonalityAndConfiguredVoiceInstruction() {
        val prompt = GeminiLiveClient.buildSystemPrompt(MyraSettings())
        org.junit.Assert.assertTrue(prompt.contains("Unified Adaptive MYRA"))
        org.junit.Assert.assertTrue(prompt.contains("voice identity, pitch, speed"))
    }

}
