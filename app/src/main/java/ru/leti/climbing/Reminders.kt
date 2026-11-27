package ru.leti.climbing

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal fun updateReminderSchedule(context: Context, enabled: Boolean) {
    val work = WorkManager.getInstance(context)
    if (enabled) {
        work.enqueueUniquePeriodicWork(
            "attendance-reminders", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(4, TimeUnit.HOURS).build(),
        )
    } else {
        work.cancelUniqueWork("attendance-reminders")
        NotificationManagerCompat.from(context).cancel(401)
    }
}

internal data class Reminder(val period: AttendancePeriod, val days: Int, val message: String)

internal fun findReminder(periods: List<AttendancePeriod>, today: LocalDate): Reminder? {
    val endedYesterday = periods.firstOrNull { it.status == PeriodStatus.MISSED && it.end.plusDays(1) == today }
    if (endedYesterday != null) {
        return Reminder(endedYesterday, 0, "Период №${endedYesterday.number} завершился. Не хватило посещений: ${endedYesterday.missing}.")
    }
    val active = periods.firstOrNull { it.status == PeriodStatus.ACTIVE } ?: return null
    val days = (active.end.toEpochDay() - today.toEpochDay() + 1).toInt()
    return if (days == 5 || days == 2) {
        Reminder(active, days, "Дней до конца с учётом сегодняшнего: $days. Не хватает посещений: ${active.missing}.")
    } else null
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ClimbingApp
        val backup = app.repository.snapshot()
        val semester = backup.semester?.takeIf { it.reminders } ?: return Result.success()
        val today = LocalDate.now()
        val reminder = findReminder(calculatePeriods(semester, backup.dates, today), today) ?: return Result.success()
        val manager = NotificationManagerCompat.from(app)
        if (!manager.areNotificationsEnabled()) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()
        val channel = "attendance"
        app.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, "Посещаемость", NotificationManager.IMPORTANCE_DEFAULT))
        val sent = app.getSharedPreferences("sent_reminders", Context.MODE_PRIVATE)
        val key = "${reminder.period.start}/${reminder.period.end}/${reminder.days}"
        if (sent.getBoolean(key, false)) return Result.success()
        val pending = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Скалолазание ЛЭТИ")
            .setContentText(reminder.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.message))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            manager.notify(401, notification)
        } catch (_: SecurityException) {
            return Result.success()
        }
        sent.edit().putBoolean(key, true).apply()
        return Result.success()
    }
}
