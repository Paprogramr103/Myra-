package com.myra.assistant.avatar

import com.myra.assistant.model.OrbState

/**
 * Names must match the case-sensitive animation names embedded in myra_avatar.glb.
 * The current generated asset contains exactly: Idle, Wave, Talk.
 */
internal object MyraAvatarClipSelector {
    const val IDLE = "Idle"
    const val WAVE = "Wave"
    const val TALK = "Talk"

    fun forState(state: OrbState): String = when (state) {
        OrbState.SPEAKING -> TALK
        OrbState.IDLE, OrbState.LISTENING, OrbState.THINKING -> IDLE
    }
}
