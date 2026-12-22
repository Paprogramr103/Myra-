package com.myra.assistant

import com.myra.assistant.model.PersonalityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalityModeTest {
    @Test
    fun exposesExactlyEightMoodModes() {
        assertEquals(
            setOf("FRIENDLY", "CARING", "PROFESSIONAL", "ENERGETIC", "CALM", "PLAYFUL", "STUDY", "FOCUS"),
            PersonalityMode.entries.map { it.key }.toSet(),
        )
        assertEquals(8, PersonalityMode.entries.size)
    }

    @Test
    fun migratesLegacyPersonalityKeysSafely() {
        assertEquals(PersonalityMode.CARING, PersonalityMode.fromKey("GF"))
        assertEquals(PersonalityMode.PROFESSIONAL, PersonalityMode.fromKey("PROFESSIONAL"))
        assertEquals(PersonalityMode.FRIENDLY, PersonalityMode.fromKey("ASSISTANT"))
    }
}
