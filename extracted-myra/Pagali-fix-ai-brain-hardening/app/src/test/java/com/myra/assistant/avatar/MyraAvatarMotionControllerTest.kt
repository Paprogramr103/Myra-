package com.myra.assistant.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MyraAvatarMotionControllerTest {
    @Test fun allMotionValuesStayNormalized() {
        MyraAvatarState.entries.forEach { state ->
            repeat(100) { step ->
                val frame = MyraAvatarMotionController.frameAt(state, step / 10f, MyraViseme.AA, 1.4f)
                listOf(frame.breath, frame.blink, frame.smile, frame.jawOpen, frame.mouthClose,
                    frame.mouthFunnel, frame.mouthPucker, frame.browInnerUp).forEach {
                    assertTrue("Expected normalized value but was $it", it in 0f..1f)
                }
            }
        }
    }

    @Test fun speakingVisemesDriveDistinctMouthShapes() {
        val aa = MyraAvatarMotionController.frameAt(MyraAvatarState.SPEAKING, 1f, MyraViseme.AA, 1f)
        val mbp = MyraAvatarMotionController.frameAt(MyraAvatarState.SPEAKING, 1f, MyraViseme.MBP, 1f)
        val ou = MyraAvatarMotionController.frameAt(MyraAvatarState.SPEAKING, 1f, MyraViseme.OU, 1f)
        assertTrue(aa.jawOpen > mbp.jawOpen)
        assertTrue(mbp.mouthClose > aa.mouthClose)
        assertTrue(ou.mouthPucker > aa.mouthPucker)
    }

    @Test fun nonSpeakingStatesKeepMouthAtRest() {
        listOf(MyraAvatarState.IDLE, MyraAvatarState.LISTENING, MyraAvatarState.THINKING).forEach { state ->
            val frame = MyraAvatarMotionController.frameAt(state, 2f, MyraViseme.AA, 1f)
            assertEquals(0f, frame.jawOpen, 0f)
            assertEquals(0f, frame.mouthFunnel, 0f)
        }
    }
}
