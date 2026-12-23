package com.myra.assistant.ai

import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.VoiceOption
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceOptionCompatibilityTest {
    @Test
    fun `default voice remains Aoede female`() {
        assertEquals(VoiceOption.AOEDE, MyraSettings().voice)
        assertEquals("Aoede", MyraSettings().voice.voiceId)
        assertEquals("Aoede (Female)", MyraSettings().voice.displayName)
    }

    @Test
    fun `all legacy voice ids normalize to the single Aoede voice`() {
        assertEquals(VoiceOption.AOEDE, VoiceOption.fromId("Aoede"))
        assertEquals(VoiceOption.AOEDE, VoiceOption.fromId("aoede"))
        assertEquals(VoiceOption.AOEDE, VoiceOption.fromId("Charon"))
        assertEquals(1, VoiceOption.entries.size)
    }
}
