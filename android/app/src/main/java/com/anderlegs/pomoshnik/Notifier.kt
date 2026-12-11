package com.anderlegs.pomoshnik

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object Notifier {
    const val CHANNEL = "reminders"
    private const val ACTION = "com.anderlegs.pomoshnik.ALARM"

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Напоминания", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Задачи и привычки"
                enableVibration(true)
            }
        )
    }

    private data class Plan(val key: String, val at: LocalDateTime, val title: String, val text: String)

    private fun plans(d: AppData, now: LocalDateTime): List<Plan> {
        val out = mutableListOf<Plan>()
        for (t in d.tasks) {
            if (!t.remind || t.done) continue
            val tm = t.time?.toTime() ?: continue
            val at = t.day.toDate().atTime(tm)
            if (at.isAfter(now)) {
                val g = d.goal(t.goalId)
                out += Plan("task-${t.id}", at, (g?.emoji?.plus(" ") ?: "") + t.title, if (t.note.isNotBlank()) t.note else "Пора: ${tm.hm()}")
            }
        }
        for (h in d.habits) {
            h.times.forEachIndexed { i, s ->
                val tm = s.toTime() ?: return@forEachIndexed
                var day = LocalDate.now()
                var at = day.atTime(tm)
                if (h.weekly && h.weekday != null && h.weekday in 1..7) {
                    while (day.dayOfWeek.value != h.weekday || !at.isAfter(now)) {
                        day = day.plusDays(1); at = day.atTime(tm)
                    }
                } else if (!at.isAfter(now)) {
                    at = day.plusDays(1).atTime(tm)
                }
                out += Plan("habit-${h.id}-$i", at, "${h.emoji} ${h.title}", "Время для привычки")
            }
        }
        return out
    }

    private fun pending(ctx: Context, key: String, title: String = "", text: String = "", create: Boolean = true): PendingIntent? {
        val i = Intent(ctx, AlarmReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("pomo://$key")
            putExtra("title", title)
            putExtra("text", text)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(ctx, key.hashCode(), i, flags)
    }

    fun rescheduleAll(ctx: Context) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val sp = ctx.getSharedPreferences("alarms", Context.MODE_PRIVATE)
            val old = sp.getStringSet("keys", emptySet()) ?: emptySet()
            val list = plans(Store.d, LocalDateTime.now()).sortedBy { it.at }.take(450)
            val newKeys = list.map { it.key }.toSet()
            for (k in old - newKeys) pending(ctx, k, create = false)?.let { am.cancel(it); it.cancel() }
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            for (p in list) {
                val ms = p.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val pi = pending(ctx, p.key, p.title, p.text) ?: continue
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
            }
            sp.edit().putStringSet("keys", newKeys).apply()
        } catch (_: Exception) {}
    }

    /** One-off notification (e.g. focus timer end). */
    fun scheduleOne(ctx: Context, key: String, atMillis: Long, title: String, text: String) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = pending(ctx, key, title, text) ?: return
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } catch (_: Exception) {}
    }

    fun cancelOne(ctx: Context, key: String) {
        try {
            pending(ctx, key, create = false)?.let { ctx.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
        } catch (_: Exception) {}
    }

    fun show(ctx: Context, key: String, title: String, text: String) {
        createChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Prefs.accentColor.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(key.hashCode(), n) } catch (_: SecurityException) {}
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val key = intent.data?.host ?: intent.data?.toString() ?: "x"
        Notifier.show(context, key, intent.getStringExtra("title") ?: "Помощник", intent.getStringExtra("text") ?: "")
        Notifier.rescheduleAll(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        Notifier.rescheduleAll(context)
        Widgets.refresh(context)
    }
}
