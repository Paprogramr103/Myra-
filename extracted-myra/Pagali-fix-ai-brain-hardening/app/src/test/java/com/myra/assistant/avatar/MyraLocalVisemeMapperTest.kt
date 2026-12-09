package com.myra.assistant.avatar

import org.junit.Assert.assertEquals
import org.junit.Test

class MyraLocalVisemeMapperTest {
    @Test fun mapsHindiAndEnglishMouthShapes() {
        assertEquals(MyraViseme.AA, MyraLocalVisemeMapper.visemeAt("आ", 0L))
        assertEquals(MyraViseme.MBP, MyraLocalVisemeMapper.visemeAt("म", 0L))
        assertEquals(MyraViseme.FV, MyraLocalVisemeMapper.visemeAt("फ", 0L))
        assertEquals(MyraViseme.OH, MyraLocalVisemeMapper.visemeAt("o", 0L))
        assertEquals(MyraViseme.MBP, MyraLocalVisemeMapper.visemeAt("b", 0L))
    }
    @Test fun advancesUsingEstimatedAudioTimeline() {
        assertEquals(MyraViseme.AA, MyraLocalVisemeMapper.visemeAt("a m", 0L))
        assertEquals(MyraViseme.REST, MyraLocalVisemeMapper.visemeAt("a m", 100L))
        assertEquals(MyraViseme.MBP, MyraLocalVisemeMapper.visemeAt("a m", 140L))
    }
    @Test fun emptyOrExhaustedTranscriptReturnsRest() {
        assertEquals(MyraViseme.REST, MyraLocalVisemeMapper.visemeAt("", 0L))
        assertEquals(MyraViseme.REST, MyraLocalVisemeMapper.visemeAt("hi", 10_000L))
    }
}
