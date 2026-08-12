package com.adialer.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val number = intent.getStringExtra("number") ?: return
        val name = intent.getStringExtra("name") ?: "Unknown"

        createNotificationChannel(context)

        val dialIntent = Intent(Intent.ACTION_CALL)
        dialIntent.data = Uri.parse("tel:$number")
        val dialPendingIntent = PendingIntent.getActivity(
            context,
            number.hashCode(),
            dialIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, "adialer_reminders")
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle("Call Reminder")
            .setContentText("Call $name now")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_menu_call, "Dial", dialPendingIntent)

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(number.hashCode(), builder.build())

        // Clear the persisted reminder so it doesn't re-fire after a reboot
        AndroidBridge(context).removeReminder(number)
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "ADialer Reminders"
            val descriptionText = "Notifications for call reminders"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel("adialer_reminders", name, importance).apply {
                description = descriptionText
            }
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
}