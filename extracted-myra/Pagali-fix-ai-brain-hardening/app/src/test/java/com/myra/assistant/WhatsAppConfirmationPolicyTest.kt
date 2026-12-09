package com.myra.assistant

import com.myra.assistant.ai.WhatsAppConfirmationPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppConfirmationPolicyTest {
    @Test fun hindiConfirmationWithPrefixIsAccepted() {
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("हाँ भेज दो"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("हाँ, भेज दो"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("जी हाँ भेज दीजिए"))
    }

    @Test fun englishAndHinglishConfirmationIsAccepted() {
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("haan bhej do"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("yes send it"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("theek hai"))
    }

    @Test fun naturalHindiActionConfirmationsAreAccepted() {
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("हाँ कर दीजिए"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("जी कर दीजिए"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("कर दो"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("haan kar dijiye"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("हाँ, भेज दीजिए"))
    }

    @Test fun refusalTakesPrecedenceOverConfirmation() {
        assertTrue(WhatsAppConfirmationPolicy.isNegative("हाँ नहीं भेजना"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("मत भेजो"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("नहीं भेजो"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("no, don't send it"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("not now"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("अभी मत भेजो"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("haan, mat bhejna"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("haan, mat bhejna"))
    }

    @Test fun additionalHindiAndHinglishRefusalsAreRecognized() {
        assertTrue(WhatsAppConfirmationPolicy.isNegative("भेजना मत"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("bhejna mat"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("send mat karo"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("रहने दो"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("छोड़ दो"))
        assertTrue(WhatsAppConfirmationPolicy.isNegative("cancel it"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("हाँ, रहने दो"))
    }

    @Test fun unrelatedSpeechIsNotConfirmation() {
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("शायद बाद में"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("उसको अभी मत बताना"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("yesterday was nice"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative(""))
    }
    @Test fun confirmationMustBeACompleteExplicitUtterance() {
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("हाँ भेज दो"))
        assertTrue(WhatsAppConfirmationPolicy.isAffirmative("yes send it"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("haan maybe"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("yes but don't send"))
        assertFalse(WhatsAppConfirmationPolicy.isAffirmative("I said yes yesterday"))
    }

}
