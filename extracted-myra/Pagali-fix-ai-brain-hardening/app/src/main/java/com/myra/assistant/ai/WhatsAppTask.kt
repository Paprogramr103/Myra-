package com.myra.assistant.ai

import java.util.UUID

enum class WhatsAppAction { SEND_MESSAGE, READ_UNREAD, READ_CHAT, MUTE_CHAT, UNMUTE_CHAT, MARK_READ, SEARCH_CHAT }
enum class WhatsAppTaskState {
    IDLE, OPENING_APP, OBSERVING, RESOLVING_TARGET, VALIDATING_TARGET, EXECUTING_ACTION,
    WAITING_FOR_UI, VERIFYING, NEXT_STEP, RETRY, REOBSERVE, WAITING_FOR_CONFIRMATION,
    WAITING_FOR_USER, COMPLETED, FAILED, CANCELLED
}

data class WhatsAppTask(
    val taskId: String = UUID.randomUUID().toString(),
    val action: WhatsAppAction,
    val contactQuery: String? = null,
    val resolvedContact: String? = null,
    val message: String? = null,
    val mediaUri: String? = null,
    val currentStep: String = "OBSERVE",
    val status: WhatsAppTaskState = WhatsAppTaskState.IDLE,
    val retryCount: Int = 0,
    val maxRetries: Int = 2,
    val confirmedTaskId: String? = null,
) {
    fun hasFreshSendConfirmation(): Boolean = action == WhatsAppAction.SEND_MESSAGE &&
        confirmedTaskId == taskId
}

/** Explicit legal transitions. Every retry must pass through REOBSERVE. */
object WhatsAppTaskStateMachine {
    private val terminal = setOf(WhatsAppTaskState.COMPLETED, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED)
    private val legal = mapOf(
        WhatsAppTaskState.IDLE to setOf(WhatsAppTaskState.OPENING_APP, WhatsAppTaskState.OBSERVING, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.OPENING_APP to setOf(WhatsAppTaskState.OBSERVING, WhatsAppTaskState.WAITING_FOR_USER, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.OBSERVING to setOf(WhatsAppTaskState.RESOLVING_TARGET, WhatsAppTaskState.WAITING_FOR_USER, WhatsAppTaskState.EXECUTING_ACTION, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.RESOLVING_TARGET to setOf(WhatsAppTaskState.VALIDATING_TARGET, WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.WAITING_FOR_USER, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.VALIDATING_TARGET to setOf(WhatsAppTaskState.EXECUTING_ACTION, WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.WAITING_FOR_USER, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.EXECUTING_ACTION to setOf(WhatsAppTaskState.WAITING_FOR_UI, WhatsAppTaskState.WAITING_FOR_CONFIRMATION, WhatsAppTaskState.VERIFYING, WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.WAITING_FOR_USER, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.WAITING_FOR_UI to setOf(WhatsAppTaskState.OBSERVING, WhatsAppTaskState.VERIFYING, WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.VERIFYING to setOf(WhatsAppTaskState.NEXT_STEP, WhatsAppTaskState.COMPLETED, WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.NEXT_STEP to setOf(WhatsAppTaskState.OBSERVING, WhatsAppTaskState.RESOLVING_TARGET, WhatsAppTaskState.EXECUTING_ACTION, WhatsAppTaskState.COMPLETED, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.RETRY to setOf(WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.REOBSERVE to setOf(WhatsAppTaskState.OBSERVING, WhatsAppTaskState.FAILED, WhatsAppTaskState.CANCELLED),
        WhatsAppTaskState.WAITING_FOR_CONFIRMATION to setOf(WhatsAppTaskState.EXECUTING_ACTION, WhatsAppTaskState.CANCELLED, WhatsAppTaskState.FAILED),
        WhatsAppTaskState.WAITING_FOR_USER to setOf(WhatsAppTaskState.REOBSERVE, WhatsAppTaskState.CANCELLED, WhatsAppTaskState.FAILED),
    )
    fun canTransition(from: WhatsAppTaskState, to: WhatsAppTaskState): Boolean =
        if (from in terminal) false else to in terminal || legal[from].orEmpty().contains(to)
    fun requireTransition(from: WhatsAppTaskState, to: WhatsAppTaskState) {
        require(canTransition(from, to)) { "Illegal WhatsApp task transition: $from -> $to" }
    }
}
