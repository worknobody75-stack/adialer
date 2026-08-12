package com.adialer.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.os.Build

class MissedCallReceiver : BroadcastReceiver() {

    companion object {
        private var wasRinging = false
        private var lastNumber: String? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

            if (state == TelephonyManager.EXTRA_STATE_RINGING) {
                wasRinging = true
                lastNumber = number
            } else if (state == TelephonyManager.EXTRA_STATE_IDLE) {
                if (wasRinging && lastNumber != null) {
                    val missedNumber = lastNumber!!
                    Handler(Looper.getMainLooper()).postDelayed({
                        handleMissedCall(context, missedNumber)
                    }, 3000)
                }
                wasRinging = false
                lastNumber = null
            } else if (state == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                wasRinging = false
            }
        }
    }

    private fun handleMissedCall(context: Context, number: String) {
        val bridge = AndroidBridge(context)
        if (bridge.isSpamNumber(number)) return

        val prefs = context.getSharedPreferences("ADialerPrefs", Context.MODE_PRIVATE)

        // Respect the user's auto-reply setting (off = never send)
        if (!prefs.getBoolean("auto_sms_enabled", true)) return

        val message = prefs.getString("auto_sms_message", "") ?: ""
        if (message.isBlank()) return

        try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, message, null, null)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}