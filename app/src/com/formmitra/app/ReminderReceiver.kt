package com.formmitra.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val job = JobNotifications.jobFromIntent(intent) ?: return
            JobNotifications.showReminder(context, job)
        } catch (e: Throwable) { }
    }
}
