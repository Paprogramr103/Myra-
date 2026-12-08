package com.myra.assistant.service

/** Pure fail-closed verification: text left in an editable composer is never proof of sending. */
internal object SocialMessageVerificationPolicy {
    private fun normalize(value: String): String =
        value.replace(Regex("""\\s+"""), " ").trim()

    fun isSentMessageVisible(
        expectedMessage: String,
        editableComposerTexts: List<String>,
        visibleNonEditableTexts: List<String>,
    ): Boolean {
        val expected = normalize(expectedMessage)
        if (expected.isBlank()) return false
        if (editableComposerTexts.any { normalize(it) == expected }) return false
        return visibleNonEditableTexts.count { normalize(it) == expected } == 1
    }
}
