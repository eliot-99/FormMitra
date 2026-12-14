package com.formmitra.app

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Jobs.ensureChannel(context)
        val title = intent.getStringExtra("title") ?: "Sarkari job"
        val org = intent.getStringExtra("org") ?: ""
        val last = intent.getStringExtra("lastDate") ?: ""
        val id = intent.getStringExtra("id") ?: title
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("openJobs", true)
        }
        val pi = PendingIntent.getActivity(context, id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26)
            android.app.Notification.Builder(context, "job-reminders")
        else @Suppress("DEPRECATION") android.app.Notification.Builder(context)
        val notif = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Last date near: $org")
            .setContentText("$title — last date $last. Apply on the official site.")
            .setStyle(android.app.Notification.BigTextStyle()
                .bigText("$title\\n$org\\nLast date: $last\\nApply only on the official website."))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try { nm.notify(id.hashCode(), notif) } catch (e: Exception) { }
    }
}
