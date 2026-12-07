package com.myra.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallDecisionParserTest {
    @Test
    fun parsesHindiAndRomanHindiAcceptCommands() {
        assertEquals(CallDecisionParser.Decision.ACCEPT, CallDecisionParser.parse(listOf("उठाओ")))
        assertEquals(CallDecisionParser.Decision.ACCEPT, CallDecisionParser.parse(listOf("कॉल उठा लो")))
        assertEquals(CallDecisionParser.Decision.ACCEPT, CallDecisionParser.parse(listOf("phone uthao")))
        assertEquals(CallDecisionParser.Decision.ACCEPT, CallDecisionParser.parse(listOf("haan")))
        assertEquals(CallDecisionParser.Decision.ACCEPT, CallDecisionParser.parse(listOf("answer the call")))
    }

    @Test
    fun parsesHindiAndRomanHindiRejectCommands() {
        assertEquals(CallDecisionParser.Decision.REJECT, CallDecisionParser.parse(listOf("कॉल काट दो")))
        assertEquals(CallDecisionParser.Decision.REJECT, CallDecisionParser.parse(listOf("फोन काटो")))
        assertEquals(CallDecisionParser.Decision.REJECT, CallDecisionParser.parse(listOf("nahi uthana")))
        assertEquals(CallDecisionParser.Decision.REJECT, CallDecisionParser.parse(listOf("reject")))
        assertEquals(CallDecisionParser.Decision.REJECT, CallDecisionParser.parse(listOf("mat uthao")))
    }

    @Test
    fun rejectionTakesPrecedenceAndUnclearSpeechDoesNothing() {
        assertEquals(CallDecisionParser.Decision.REJECT, CallDecisionParser.parse(listOf("mat uthao", "uthao")))
        assertNull(CallDecisionParser.parse(listOf("hello myra")))
        assertNull(CallDecisionParser.parse(emptyList()))
    }
}
