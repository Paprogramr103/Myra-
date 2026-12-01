package com.myra.assistant

import com.myra.assistant.service.isWakePhraseTranscript
import com.myra.assistant.service.nextWakeRecognitionLanguage
import com.myra.assistant.service.selectedWakeModelLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordLanguageTest {
    @Test
    fun selectsEnglishAcousticModelForEnglishDeviceLocales() {
        assertEquals("en", selectedWakeModelLanguage("en"))
        assertEquals("en", selectedWakeModelLanguage("en-IN"))
        assertEquals("en", selectedWakeModelLanguage("en-US"))
    }

    @Test
    fun selectsHindiAcousticModelForHindiAndOtherDeviceLocales() {
        assertEquals("hi", selectedWakeModelLanguage("hi"))
        assertEquals("hi", selectedWakeModelLanguage("hi-IN"))
        assertEquals("hi", selectedWakeModelLanguage("fr-FR"))
    }

    @Test
    fun alternatesEnglishAndHindiRecognitionLocales() {
        assertEquals("hi-IN", nextWakeRecognitionLanguage("en-IN"))
        assertEquals("en-IN", nextWakeRecognitionLanguage("hi-IN"))
        assertEquals("en-IN", nextWakeRecognitionLanguage("unknown"))
    }

    @Test
    fun recognizesHindiWakePhrases() {
        assertTrue(isWakePhraseTranscript("हे मायरा"))
        assertTrue(isWakePhraseTranscript("सुनो मायरा"))
        assertTrue(isWakePhraseTranscript("हाय मयरा"))
    }

    @Test
    fun recognizesEnglishWakePhrasesWhenModelReturnsEnglishWords() {
        assertTrue(isWakePhraseTranscript("hey myra"))
        assertTrue(isWakePhraseTranscript("hello mayra"))
        assertTrue(isWakePhraseTranscript("ok myra"))
        assertTrue(isWakePhraseTranscript("OK MYRA"))
    }

    @Test
    fun rejectsNameWithoutCallWordAndCallWordWithoutName() {
        assertFalse(isWakePhraseTranscript("मायरा"))
        assertFalse(isWakePhraseTranscript("हे दोस्त"))
    }

    @Test
    fun rejectsSubstringFalsePositives() {
        assertFalse(isWakePhraseTranscript("this is myra"))
        assertFalse(isWakePhraseTranscript("say hi everyone"))
        assertFalse(isWakePhraseTranscript("say hi myra"))
        assertFalse(isWakePhraseTranscript("hey there myra"))
        assertFalse(isWakePhraseTranscript("मैं मायरा से बात कर रहा हूँ"))
    }
}
