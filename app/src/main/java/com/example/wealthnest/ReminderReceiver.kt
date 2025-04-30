package com.example.wealthnest



import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent) {
        val reminderName = intent.getStringExtra("name") ?: "Bill Reminder"

        // Create a notification channel (For Android 8.0+)
        val channelId = "reminder_channel"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Reminder Notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for bill reminders"
            }
            val notificationManager =
                context?.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }

        // Create and show the notification
        val notification = NotificationCompat.Builder(context!!, channelId)
            .setSmallIcon(R.drawable.ic_notification) // Use an existing icon in your project
            .setContentTitle("Reminder")
            .setContentText("It's time for: $reminderName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        with(NotificationManagerCompat.from(context)) {
            notify(System.currentTimeMillis().toInt(), notification)
        }

        // **Send Broadcast to Update UI (Turn Off Switch)**
        val updateIntent = Intent("com.example.wealthnest.REMINDER_TRIGGERED")
        updateIntent.putExtra("name", reminderName)
        context.sendBroadcast(updateIntent)
    }
}


