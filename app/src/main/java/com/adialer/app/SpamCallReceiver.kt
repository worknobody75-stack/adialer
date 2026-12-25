package com.adialer.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

class SpamCallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            if (state == TelephonyManager.EXTRA_STATE_RINGING) {
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return

                val bridge = AndroidBridge(context)
                // As the default dialer, AdialerInCallService already handles rejection.
                if (bridge.isDefaultDialer()) return
                if (bridge.shouldRejectIncoming(number)) {
                    rejectCall(context, number)
                }
            }
        }
    }

    private fun rejectCall(context: Context, number: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
                telecomManager.endCall()
                logSpam(context, number)
            }
        }
    }

    private fun logSpam(context: Context, number: String) {
        val prefs = context.getSharedPreferences("ADialerPrefs", Context.MODE_PRIVATE)
        val spamLog = prefs.getString("spam_log", "[]") ?: "[]"
        val array = JSONArray(spamLog)

        val entry = JSONObject()
        entry.put("number", number)
        entry.put("timestamp", System.currentTimeMillis())
        entry.put("type", "spam")
        array.put(entry)

        val count = prefs.getInt("spam_blocked_count", 0)

        prefs.edit()
            .putString("spam_log", array.toString())
            .putInt("spam_blocked_count", count + 1)
            .apply()
    }
}