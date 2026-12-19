package com.example.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar

private const val TAG = "SundayReminder"
const val CHANNEL_ID_SUNDAY = "exampulse_sunday_reminders"
const val ACTION_SUNDAY_REMINDER = "com.example.exampulse.ACTION_SUNDAY_REMINDER"
const val NOTIFICATION_ID_SUNDAY = 1001

object SundayReminderManager {

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Sunday Test Reminders"
            val descriptionText = "Weekly notifications reminding you to take and analyze Sunday practice tests"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID_SUNDAY, name, importance).apply {
                description = descriptionText
                enableVibration(true)
            }
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun isTodaySunday(): Boolean {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
    }

    fun scheduleWeeklySundayAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, SundayReminderReceiver::class.java).apply {
            action = ACTION_SUNDAY_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID_SUNDAY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.WEEK_OF_YEAR, 1)
            }
        }

        try {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                cal.timeInMillis,
                AlarmManager.INTERVAL_DAY * 7,
                pendingIntent
            )
            Log.d(TAG, "Scheduled repeating Sunday reminder for: ${cal.time}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule Sunday alarm", e)
        }
    }

    fun sendImmediateSundayNotification(
        context: Context,
        customTitle: String? = null,
        customBody: String? = null
    ) {
        createNotificationChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.w(TAG, "POST_NOTIFICATIONS permission not granted.")
                return
            }
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "analyze")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = customTitle ?: "📝 Sunday Test Today!"
        val text = customBody ?: "Practice test ready? Upload your Question Paper & Answer Key PDFs to diagnose your weaklings."

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_SUNDAY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_SUNDAY, notification)
    }

    fun openCalendarForSundayTest(context: Context) {
        try {
            val cal = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.WEEK_OF_YEAR, 1)
                }
            }

            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, "Sunday Test & Weakness Analysis (ExamPulse AI)")
                putExtra(
                    CalendarContract.Events.DESCRIPTION,
                    "Weekly practice test day! Upload Question Paper and Answer Key PDFs to ExamPulse AI to find weak areas, mistake patterns, and review step-by-step explanations."
                )
                putExtra(CalendarContract.Events.RRULE, "RRULE:FREQ=WEEKLY;BYDAY=SU")
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, cal.timeInMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, cal.timeInMillis + 3 * 3600 * 1000)
                putExtra(CalendarContract.Events.HAS_ALARM, 1)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Could not open calendar intent", e)
        }
    }

    fun shareSundayTestMessage(context: Context) {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "🔔 Sunday Test Today! Have you taken your practice exam? Let's upload our Question Paper and Answer Key to ExamPulse AI to find our weak areas and study together!"
                )
            }
            val chooser = Intent.createChooser(sendIntent, "Send Sunday Test Reminder via…").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e(TAG, "Could not share Sunday message", e)
        }
    }
}

class SundayReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        Log.d(TAG, "Sunday reminder broadcast received: $action")
        if (action == ACTION_SUNDAY_REMINDER) {
            SundayReminderManager.sendImmediateSundayNotification(context)
        }
        SundayReminderManager.scheduleWeeklySundayAlarm(context)
    }
}
