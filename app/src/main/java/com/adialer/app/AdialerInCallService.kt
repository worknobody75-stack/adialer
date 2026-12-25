package com.adialer.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService

/**
 * Telecom binds this service when ADialer is the default dialer. It receives
 * every call, rejects spam, and shows [InCallActivity] for the rest.
 */
@Suppress("DEPRECATION")
class AdialerInCallService : InCallService() {

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = refresh()
        override fun onDetailsChanged(call: Call, details: Call.Details) = refresh()
    }

    override fun onCreate() {
        super.onCreate()
        CallHolder.service = this
    }

    override fun onDestroy() {
        if (CallHolder.service === this) CallHolder.service = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        if (call.state == Call.STATE_RINGING && number.isNotEmpty()) {
            val bridge = AndroidBridge(this)
            if (bridge.shouldRejectIncoming(number)) {
                call.reject(false, null)
                bridge.recordSpamBlocked(number)
                return
            }
        }
        CallHolder.calls.add(call)
        call.registerCallback(callback)
        refresh()
        // Outgoing calls open the UI directly. Incoming calls use the
        // full-screen notification so they also work on the lock screen.
        if (call.state != Call.STATE_RINGING) startActivity(callScreenIntent())
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(callback)
        CallHolder.calls.remove(call)
        refresh()
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        CallHolder.notifyChanged()
    }

    private fun refresh() {
        CallHolder.notifyChanged()
        val nm = getSystemService(NotificationManager::class.java)
        val call = CallHolder.primary()
        if (call == null) {
            nm.cancel(NOTIFICATION_ID)
            return
        }
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Calls", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.notify(NOTIFICATION_ID, buildNotification(call))
    }

    private fun buildNotification(call: Call): Notification {
        val ringing = call.state == Call.STATE_RINGING
        val title = call.details.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: "Unknown"
        val screen = PendingIntent.getActivity(
            this, 0, callScreenIntent(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(title)
            .setContentText(if (ringing) "Incoming call" else "Ongoing call")
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(screen)
        if (ringing) {
            builder.setFullScreenIntent(screen, true)
            builder.addAction(action("Decline", CallActionReceiver.ACTION_DECLINE))
            builder.addAction(action("Answer", CallActionReceiver.ACTION_ANSWER))
        } else {
            builder.addAction(action("Hang up", CallActionReceiver.ACTION_HANGUP))
        }
        return builder.build()
    }

    private fun action(label: String, action: String): Notification.Action {
        val intent = Intent(this, CallActionReceiver::class.java).setAction(action)
        val pi = PendingIntent.getBroadcast(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, label, pi).build()
    }

    private fun callScreenIntent(): Intent =
        Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        private const val CHANNEL_ID = "calls"
        private const val NOTIFICATION_ID = 4001
    }
}
