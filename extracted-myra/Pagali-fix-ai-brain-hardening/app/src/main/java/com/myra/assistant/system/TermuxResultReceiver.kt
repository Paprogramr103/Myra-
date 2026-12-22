package com.myra.assistant.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val nonce = intent.getStringExtra(EXTRA_NONCE)
        TermuxBridgeController.acceptResult(nonce, intent)
    }

    companion object {
        const val EXTRA_NONCE = "com.myra.assistant.termux.NONCE"
    }
}
