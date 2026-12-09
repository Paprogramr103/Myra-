package com.myra.assistant.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MyraAvatarMorphWeightsTest {
    @Test fun mapsBlinkSmileAndJawToBundledGlbTargetIndices() {
        val frame = MyraAvatarFrame(
            breath = 0.5f, headYaw = 0f, headPitch = 0f, eyeLookX = 0f, eyeLookY = 0f,
            blink = 1f, smile = 0.4f, browInnerUp = 0.2f, jawOpen = 0.7f,
            mouthClose = 0f, mouthFunnel = 0f, mouthPucker = 0f,
            mouthSmileLeft = 0.4f, mouthSmileRight = 0.4f,
            mouthUpperUpLeft = 0.1f, mouthUpperUpRight = 0.1f,
            cheekSquintLeft = 0.2f, cheekSquintRight = 0.2f,
        )
        val weights = MyraAvatarMorphWeights.from(frame)
        assertEquals(34, weights.size)
        assertEquals(1f, weights[0], 0f) // eyeBlinkLeft
        assertEquals(1f, weights[1], 0f) // eyeBlinkRight
        assertEquals(0.7f, weights[11], 0f) // jawOpen
        assertEquals(0.4f, weights[12], 0f) // mouthSmile
        assertEquals(0.7f, weights[29], 0f) // viseme_aa
    }

    @Test fun pcmEnvelopeIsSilentForZeroPcmAndRisesForLoudPcm() {
        assertEquals(0f, AvatarAudioEnvelope.pcm16Rms(ByteArray(64)), 0f)
        val loud = ByteArray(128)
        for (i in loud.indices step 2) {
            loud[i] = 0xff.toByte()
            loud[i + 1] = 0x3f
        }
        assertTrue(AvatarAudioEnvelope.pcm16Rms(loud) > 0.8f)
    }
}
