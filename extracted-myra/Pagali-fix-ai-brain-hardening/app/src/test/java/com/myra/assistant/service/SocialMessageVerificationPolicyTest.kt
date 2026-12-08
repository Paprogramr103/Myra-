package com.myra.assistant.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialMessageVerificationPolicyTest {
    @Test fun composerTextAloneIsNotProofOfSending() {
        assertFalse(
            SocialMessageVerificationPolicy.isSentMessageVisible(
                "Hello there", listOf("Hello there"), emptyList(),
            ),
        )
    }

    @Test fun sentBubbleIsVerifiedOnlyAfterComposerClears() {
        assertTrue(
            SocialMessageVerificationPolicy.isSentMessageVisible(
                "Hello there", emptyList(), listOf("Hello there"),
            ),
        )
    }

    @Test fun duplicateVisibleMatchesAreAmbiguous() {
        assertFalse(
            SocialMessageVerificationPolicy.isSentMessageVisible(
                "Hello there", emptyList(), listOf("Hello there", "Hello there"),
            ),
        )
    }

    @Test fun whitespaceIsNormalizedButEmptyMessagesAreRejected() {
        assertTrue(
            SocialMessageVerificationPolicy.isSentMessageVisible(
                "Hello   there", emptyList(), listOf("Hello\nthere"),
            ),
        )
        assertFalse(
            SocialMessageVerificationPolicy.isSentMessageVisible("  ", emptyList(), listOf("")),
        )
    }

    @Test fun composerStillContainingTextBlocksEvenIfMatchingBubbleExists() {
        assertFalse(
            SocialMessageVerificationPolicy.isSentMessageVisible(
                "Hello there", listOf("Hello there"), listOf("Hello there"),
            ),
        )
    }
}
