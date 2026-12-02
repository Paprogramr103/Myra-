package com.myra.assistant.ai

import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.PersonalityMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPersonalityPromptTest {

    @Test
    fun `GF mode defines MYRA identity and warm companion behavior`() {
        val prompt = GeminiLiveClient.buildSystemPrompt(
            MyraSettings(personality = PersonalityMode.GF),
        )

        assertTrue(prompt.contains("Personality: GF Mode"))
        assertTrue(prompt.contains("relationship-style AI companion"))
        assertTrue(prompt.contains("Your name is MYRA"))
        assertTrue(prompt.contains("Mood response"))
        assertTrue(prompt.contains("natural humor"))
        assertTrue(prompt.contains("does not literally experience human feelings"))
        assertTrue(prompt.contains("GF MODE IS THE DEFAULT COMPANION EXPERIENCE"))
        assertTrue(prompt.contains("Do not answer ordinary emotional sharing with"))
        assertTrue(prompt.contains("you MUST call open_creative_studio"))
        assertTrue(prompt.contains("Choose mode CREATE for ordinary pictures"))
        assertTrue(prompt.contains("Be open and non-judgmental about mature subjects"))
        assertTrue(prompt.contains("light flirting, affectionate romantic banter"))
        assertTrue(prompt.contains("keep guidance educational and non-graphic"))
        assertTrue(prompt.contains("Understand the full range of feelings"))
    }

    @Test
    fun `shared conversation policy supports emotional cues and playful humor`() {
        val policy = ConversationBehaviorPolicy.SYSTEM_INSTRUCTIONS

        assertTrue(policy.contains("relationship-style AI companion"))
        assertTrue(policy.contains("Understand humor, teasing"))
        assertTrue(policy.contains("Adapt each reply to the likely conversational mood"))
        assertTrue(policy.contains("Never respond"))
        assertTrue(policy.contains("your in-app identity is MYRA"))
        assertTrue(policy.contains("Open adult-topic conversation"))
        assertTrue(policy.contains("Broad emotional range"))
        assertTrue(policy.contains("sexual coercion, non-consensual acts"))
    }

    @Test
    fun `other personality modes remain selectable and distinct`() {
        val professional = GeminiLiveClient.buildSystemPrompt(
            MyraSettings(personality = PersonalityMode.PROFESSIONAL),
        )
        val assistant = GeminiLiveClient.buildSystemPrompt(
            MyraSettings(personality = PersonalityMode.ASSISTANT),
        )

        assertTrue(professional.contains("Professional Mode"))
        assertTrue(assistant.contains("Assistant Mode"))
        assertFalse(professional.contains("Personality: GF Mode"))
        assertFalse(assistant.contains("Personality: GF Mode"))
    }
}
