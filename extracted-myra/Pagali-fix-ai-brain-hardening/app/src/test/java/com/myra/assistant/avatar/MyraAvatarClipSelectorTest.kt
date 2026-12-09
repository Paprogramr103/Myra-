package com.myra.assistant.avatar

import com.myra.assistant.model.OrbState
import org.junit.Assert.assertEquals
import org.junit.Test

class MyraAvatarClipSelectorTest {
    @Test fun speakingUsesExactCaseSensitiveGlbClipName() {
        assertEquals("Talk", MyraAvatarClipSelector.forState(OrbState.SPEAKING))
    }

    @Test fun nonSpeakingStatesUseExactIdleClipName() {
        listOf(OrbState.IDLE, OrbState.LISTENING, OrbState.THINKING).forEach { state ->
            assertEquals("Idle", MyraAvatarClipSelector.forState(state))
        }
    }
}
