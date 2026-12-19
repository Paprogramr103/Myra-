package com.myra.assistant.system

import org.junit.Assert.assertEquals
import org.junit.Test

class CreativeStudioModePolicyTest {
    @Test
    fun preservesAllFourCreativeStudioModes() {
        assertEquals("GREETING", CreativeStudioModePolicy.normalize("greeting"))
        assertEquals("SKETCH", CreativeStudioModePolicy.normalize("Sketch"))
        assertEquals("ENHANCE", CreativeStudioModePolicy.normalize(" enhance "))
        assertEquals("CREATE", CreativeStudioModePolicy.normalize("create"))
    }

    @Test
    fun fallsBackToSketchForMissingOrUnknownMode() {
        assertEquals("SKETCH", CreativeStudioModePolicy.normalize(null))
        assertEquals("SKETCH", CreativeStudioModePolicy.normalize(""))
        assertEquals("SKETCH", CreativeStudioModePolicy.normalize("ANIMATION"))
    }
}
