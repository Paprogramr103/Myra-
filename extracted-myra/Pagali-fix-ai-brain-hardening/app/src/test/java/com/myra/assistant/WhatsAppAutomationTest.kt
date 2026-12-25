package com.myra.assistant

import com.myra.assistant.ai.WhatsAppAction
import com.myra.assistant.ai.WhatsAppSelectors
import com.myra.assistant.ai.WhatsAppTask
import com.myra.assistant.ai.WhatsAppTaskState
import com.myra.assistant.ai.WhatsAppTaskStateMachine
import com.myra.assistant.ai.WhatsAppUiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppAutomationTest {
    @Test
    fun selectorRejectsStaleObservationAndForeignPackage() {
        val current = WhatsAppUiElement(9, 1, "com.whatsapp", text = "Papa", clickable = true)
        assertNotNull(WhatsAppSelectors.resolve(listOf(current), 9, "com.whatsapp", exactTexts = setOf("Papa")))
        assertNull(WhatsAppSelectors.resolve(listOf(current), 8, "com.whatsapp", exactTexts = setOf("Papa")))
        assertNull(WhatsAppSelectors.resolve(listOf(current), 9, "com.android.settings", exactTexts = setOf("Papa")))
    }

    @Test
    fun selectorRejectsDisabledHiddenAndNonClickableTargetsByDefault() {
        val hidden = WhatsAppUiElement(1, 1, "com.whatsapp", text = "Papa", visible = false, clickable = true)
        val disabled = WhatsAppUiElement(1, 2, "com.whatsapp", text = "Papa", enabled = false, clickable = true)
        val staticText = WhatsAppUiElement(1, 3, "com.whatsapp", text = "Papa")
        assertNull(WhatsAppSelectors.resolve(listOf(hidden, disabled, staticText), 1, "com.whatsapp", exactTexts = setOf("Papa")))
    }

    @Test
    fun selectorPrefersResourceIdOverTextAndStableIndex() {
        val text = WhatsAppUiElement(1, 0, "com.whatsapp", text = "Search", clickable = true)
        val id = WhatsAppUiElement(1, 1, "com.whatsapp", resourceId = "com.whatsapp:id/menuitem_search", clickable = true)
        val result = WhatsAppSelectors.resolve(listOf(text, id), 1, "com.whatsapp", resourceIds = setOf("menuitem_search"), exactTexts = setOf("Search"))
        assertEquals(1, result?.index)
    }

    @Test
    fun selectorRejectsAmbiguousEqualStrengthTargets() {
        val first = WhatsAppUiElement(1, 4, "com.whatsapp", text = "Rahul", clickable = true)
        val second = WhatsAppUiElement(1, 9, "com.whatsapp", text = "Rahul", clickable = true)
        assertNull(WhatsAppSelectors.resolve(listOf(first, second), 1, "com.whatsapp", exactTexts = setOf("Rahul")))
    }

    @Test
    fun contactNameMatchingRejectsPartialPrefixes() {
        assertTrue(WhatsAppSelectors.matchesExactNameTokens(listOf("rahul"), listOf("rahul", "sharma")))
        assertFalse(WhatsAppSelectors.matchesExactNameTokens(listOf("rah"), listOf("rahul")))
        assertFalse(WhatsAppSelectors.matchesExactNameTokens(listOf("raj"), listOf("rajesh")))
        assertFalse(WhatsAppSelectors.matchesExactNameTokens(emptyList(), listOf("rahul")))
    }

    @Test
    fun contactRowMatchesOnlyExactFirstVisibleName() {
        assertTrue(WhatsAppSelectors.matchesExactContactLabel("Papa\nLast message preview", "Papa"))
        assertTrue(WhatsAppSelectors.matchesExactContactLabel("Mummy • 2 new messages", "Mummy"))
        assertFalse(WhatsAppSelectors.matchesExactContactLabel("Papaji", "Papa"))
        assertFalse(WhatsAppSelectors.matchesExactContactLabel("Rahul Sharma\nlast message", "Rahul"))
    }

    @Test
    fun sensitiveVerificationScreensAreBlocked() {
        assertTrue(WhatsAppSelectors.isSensitiveGate(listOf(WhatsAppUiElement(1, 0, "com.whatsapp", text = "Enter code"))))
        assertTrue(WhatsAppSelectors.isSensitiveGate(listOf(WhatsAppUiElement(1, 0, "com.whatsapp", password = true))))
        assertFalse(WhatsAppSelectors.isSensitiveGate(listOf(WhatsAppUiElement(1, 0, "com.whatsapp", text = "Chats"))))
    }

    @Test
    fun taskStateMachineRequiresReobserveBeforeRetry() {
        assertTrue(WhatsAppTaskStateMachine.canTransition(WhatsAppTaskState.RETRY, WhatsAppTaskState.REOBSERVE))
        assertFalse(WhatsAppTaskStateMachine.canTransition(WhatsAppTaskState.RETRY, WhatsAppTaskState.EXECUTING_ACTION))
        assertFalse(WhatsAppTaskStateMachine.canTransition(WhatsAppTaskState.COMPLETED, WhatsAppTaskState.OBSERVING))
    }

    @Test
    fun sendConfirmationIsBoundToExactTaskId() {
        val task = WhatsAppTask(action = WhatsAppAction.SEND_MESSAGE, confirmedTaskId = "other-task")
        assertFalse(task.hasFreshSendConfirmation())
        assertTrue(task.copy(confirmedTaskId = task.taskId).hasFreshSendConfirmation())
        assertFalse(WhatsAppTask(action = WhatsAppAction.READ_CHAT).hasFreshSendConfirmation())
    }
}
