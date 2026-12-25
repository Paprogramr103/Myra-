package com.myra.assistant.ai

import com.myra.assistant.model.PersonalityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalityModeVoiceCommandTest {
    @Test
    fun \`recognizes Hindi and Hinglish activation phrases for all eight styles\`() {
        assertEquals(PersonalityMode.CARING, PersonalityModeVoiceCommand.parse("मायरा केयरिंग मोड ऑन करो"))
        assertEquals(PersonalityMode.FRIENDLY, PersonalityModeVoiceCommand.parse("MYRA, turn Friendly mode on"))
        assertEquals(PersonalityMode.PROFESSIONAL, PersonalityModeVoiceCommand.parse("professional mode activate karo"))
        assertEquals(PersonalityMode.ENERGETIC, PersonalityModeVoiceCommand.parse("energetic mode on"))
        assertEquals(PersonalityMode.CALM, PersonalityModeVoiceCommand.parse("मायरा शांत मोड चालू करो"))
        assertEquals(PersonalityMode.PLAYFUL, PersonalityModeVoiceCommand.parse("playful mode activate"))
        assertEquals(PersonalityMode.STUDY, PersonalityModeVoiceCommand.parse("study mode on karo"))
        assertEquals(PersonalityMode.FOCUS, PersonalityModeVoiceCommand.parse("फोकस मोड चालू करो"))
    }

    @Test
    fun \`does not change mode when user is only asking about a style\`() {
        assertNull(PersonalityModeVoiceCommand.parse("What is caring mode?"))
        assertNull(PersonalityModeVoiceCommand.parse("मुझे केयरिंग मोड के बारे में बताओ"))
    }
}
