package com.adialer.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Reschedules pending call reminders after a reboot.
 * Reminders are persisted by AndroidBridge.persistReminder()
 * and cleared by ReminderReceiver once fired.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences("ADialerPrefs", Context.MODE_PRIVATE)
        val json = prefs.getString("reminders", "[]") ?: "[]"
        val now = System.currentTimeMillis()
        val future = JSONArray()

        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val timeMillis = obj.optLong("timeMillis")
                if (timeMillis <= now) continue // already fired; drop it

                val number = obj.optString("number", "")
                val name = obj.optString("name", "")

                val alarmIntent = Intent(context, ReminderReceiver::class.java).apply {
                    putExtra("number", number)
                    putExtra("name", name)
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    number.hashCode(),
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                // Non-exact — safe on Android 12+, requires no restricted permission
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeMillis, pendingIntent)

                future.put(obj)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        prefs.edit().putString("reminders", future.toString()).apply()
    }
}