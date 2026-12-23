package com.myra.assistant.ai

import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.PersonalityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPersonalityPromptTest {

    @Test
    fun `all eight moods are behavior profiles for the same MYRA identity`() {
        val moods = listOf(
            PersonalityMode.FRIENDLY,
            PersonalityMode.CARING,
            PersonalityMode.PROFESSIONAL,
            PersonalityMode.ENERGETIC,
            PersonalityMode.CALM,
            PersonalityMode.PLAYFUL,
            PersonalityMode.STUDY,
            PersonalityMode.FOCUS,
        )
        assertEquals(8, PersonalityMode.entries.size)
        moods.forEach { mood ->
            val prompt = GeminiLiveClient.buildSystemPrompt(MyraSettings(personality = mood))
            assertTrue(prompt.contains("You are MYRA"))
            assertTrue(prompt.contains("Personality: ${mood.displayName}"))
            assertTrue(prompt.contains("Aoede"))
        }
    }

    @Test
    fun `default voice and default mood remain stable`() {
        val settings = MyraSettings()
        assertEquals("Aoede", settings.voice.voiceId)
        assertEquals(PersonalityMode.FRIENDLY, settings.personality)
    }

    @Test
    fun `legacy personality keys migrate to supported moods`() {
        assertEquals(PersonalityMode.FRIENDLY, PersonalityMode.fromKey("GF"))
        assertEquals(PersonalityMode.FRIENDLY, PersonalityMode.fromKey("ASSISTANT"))
        assertEquals(PersonalityMode.PROFESSIONAL, PersonalityMode.fromKey("PROFESSIONAL"))
    }

    @Test
    fun `shared conversation policy remains available to every mood`() {
        val policy = ConversationBehaviorPolicy.SYSTEM_INSTRUCTIONS
        assertTrue(policy.contains("Adapt each reply to the likely conversational mood"))
        assertTrue(policy.contains("your in-app identity is MYRA"))
        assertTrue(policy.contains("Open adult-topic conversation"))
        assertTrue(policy.contains("Broad emotional range"))
        assertFalse(policy.contains("GF MODE IS THE DEFAULT COMPANION EXPERIENCE"))
    }
}
