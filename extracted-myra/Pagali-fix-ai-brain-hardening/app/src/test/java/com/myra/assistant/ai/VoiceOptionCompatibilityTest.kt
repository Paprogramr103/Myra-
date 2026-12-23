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
    fun `persisted Aoede voice id remains compatible case insensitively`() {
        assertEquals(VoiceOption.AOEDE, VoiceOption.fromId("Aoede"))
        assertEquals(VoiceOption.AOEDE, VoiceOption.fromId("aoede"))
    }
}
