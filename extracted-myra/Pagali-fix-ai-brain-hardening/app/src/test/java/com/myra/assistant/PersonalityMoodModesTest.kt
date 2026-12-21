package com.myra.assistant

import com.myra.assistant.ai.GeminiLiveClient
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.PersonalityMode
import com.myra.assistant.model.VoiceOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalityMoodModesTest {

    @Test
    fun allEightMoodModesAreAvailableAndPersistable() {
        val expected = listOf(
            PersonalityMode.FRIENDLY,
            PersonalityMode.CARING,
            PersonalityMode.PROFESSIONAL,
            PersonalityMode.ENERGETIC,
            PersonalityMode.CALM,
            PersonalityMode.PLAYFUL,
            PersonalityMode.STUDY,
            PersonalityMode.FOCUS,
        )

        assertEquals(expected, PersonalityMode.entries)
        expected.forEach { mode ->
            assertEquals(mode, PersonalityMode.fromKey(mode.key))
        }
    }

    @Test
    fun everyMoodHasItsOwnConversationBehaviorInstructions() {
        PersonalityMode.entries.forEach { mode ->
            val prompt = GeminiLiveClient.buildSystemPrompt(
                settings = MyraSettings(personality = mode),
            )
            assertTrue(
                "Prompt should contain instructions for ${mode.displayName}",
                prompt.contains("Mood: ${mode.displayName.replace(" Mode", "")}"),
            )
        }
    }

    @Test
    fun changingMoodDoesNotChangeTheConfiguredAoedeVoice() {
        val voiceBeforeMoodChange = VoiceOption.AOEDE.voiceId

        PersonalityMode.entries.forEach { mode ->
            val settings = MyraSettings(
                voice = VoiceOption.AOEDE,
                personality = mode,
            )
            assertEquals(voiceBeforeMoodChange, settings.voice.voiceId)
        }

        assertEquals("Aoede", voiceBeforeMoodChange)
    }
}
