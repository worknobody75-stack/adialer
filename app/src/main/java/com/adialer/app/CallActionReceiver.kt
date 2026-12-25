package com.adialer.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Handles the Answer / Decline / Hang up buttons on the call notification. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ANSWER -> CallHolder.answer()
            ACTION_DECLINE, ACTION_HANGUP -> CallHolder.hangUp()
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.adialer.app.ANSWER"
        const val ACTION_DECLINE = "com.adialer.app.DECLINE"
        const val ACTION_HANGUP = "com.adialer.app.HANGUP"
    }
}
