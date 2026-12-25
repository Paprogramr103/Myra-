package com.myra.assistant.ai

import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.PersonalityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPersonalityPromptTest {

    @Test
    fun `all eight legacy mood values use the same adaptive Main Brain prompt`() {
        val prompts = PersonalityMode.entries.map { mood ->
            GeminiLiveClient.buildSystemPrompt(MyraSettings(personality = mood))
        }
        assertEquals(8, prompts.size)
        // The selected tone is persisted in each prompt, while all eight tones
        // remain capabilities of the same integrated Main Brain.
        assertTrue(prompts.distinct().size > 1)
        assertTrue(prompts.all { it.contains("ONE MAIN BRAIN, EIGHT SELECTABLE ACTIVE STYLES") })
        assertTrue(prompts.all { it.contains("one unified MYRA identity") })
        val prompt = prompts.first()
        assertTrue(prompt.contains("MYRA PERSONALITY — ONE MAIN BRAIN"))
        listOf("Friendly:", "Caring:", "Professional:", "Energetic:", "Calm:", "Playful:", "Study:", "Focus:")
            .forEach { style -> assertTrue("Missing integrated style: $style", prompt.contains(style)) }
        assertTrue(prompt.contains("one unified MYRA identity"))
    }

    @Test
    fun `explicit ChatGPT image requests use visible app automation and verified save`() {
        val prompt = GeminiLiveClient.buildSystemPrompt(MyraSettings())
        assertTrue(prompt.contains("CHATGPT-REQUESTED IMAGE TASKS"))
        assertTrue(prompt.contains("open_app with app_name=\"ChatGPT\""))
        assertTrue(prompt.contains("visible Save or Download action"))
        assertTrue(prompt.contains("verify the resulting success message"))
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
