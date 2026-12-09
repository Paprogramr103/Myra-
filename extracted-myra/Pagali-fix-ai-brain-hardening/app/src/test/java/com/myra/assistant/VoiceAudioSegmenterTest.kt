package com.myra.assistant

import com.myra.assistant.security.VoiceAudioSegmenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceAudioSegmenterTest {
    private fun pcm(frames: Int, active: IntRange?): ByteArray {
        val frameBytes = 640
        val data = ByteArray(frames * frameBytes)
        if (active != null) {
            for (frame in active) {
                for (i in frame * frameBytes until (frame + 1) * frameBytes step 2) {
                    data[i] = 0x00
                    data[i + 1] = 0x10 // 4096 / 32768 = 0.125 normalized RMS
                }
            }
        }
        return data
    }

    @Test fun rejectsSilence() {
        assertNull(VoiceAudioSegmenter.latestSpeechSegment(pcm(100, null)))
    }

    @Test fun rejectsTooShortSpeech() {
        assertNull(VoiceAudioSegmenter.latestSpeechSegment(pcm(100, 80..89)))
    }

    @Test fun selectsOnlyLatestSpeechBurst() {
        val data = pcm(120, 10..35).let { first ->
            val later = pcm(120, 80..105)
            ByteArray(first.size + later.size).also {
                first.copyInto(it, 0)
                later.copyInto(it, first.size)
            }
        }
        val segment = VoiceAudioSegmenter.latestSpeechSegment(data)!!
        // 100 ms pre-roll + 26 active frames + 100 ms post-roll, not the older burst.
        assertEquals(36 * 640, segment.size)
    }
}
