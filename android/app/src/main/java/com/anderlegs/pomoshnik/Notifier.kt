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

    const val ALARM_CHANNEL = "task_alarms"

    private data class Plan(val key: String, val at: LocalDateTime, val title: String, val text: String, val taskId: String? = null, val open: String? = null)

    private fun plans(d: AppData, now: LocalDateTime): List<Plan> {
        val out = mutableListOf<Plan>()
        for (t in d.tasks) {
            if (!t.remind || t.done) continue
            val tm = t.time?.toTime() ?: continue
            val at = t.day.toDate().atTime(tm)
            if (at.isAfter(now)) {
                val g = d.goal(t.goalId)
                out += Plan("task-${t.id}", at, (g?.emoji?.plus(" ") ?: "") + t.title, if (t.note.isNotBlank()) t.note else "Пора: ${tm.hm()}", t.id)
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
        val n = d.nzt
        if (n.enabled) {
            fun next(s: String): LocalDateTime? {
                val tm = s.toTime() ?: return null
                val at = LocalDate.now().atTime(tm)
                return if (at.isAfter(now)) at else at.plusDays(1)
            }
            next(n.wake)?.let {
                out += if (n.wakeAlarm) Plan("nzt-wake", it, "☀️ Подъём", "Доброе утро! Проведи вправо — брифинг дня", "wake", "brief")
                else Plan("nzt-wake", it, "☀️ Брифинг дня", "Открой, чтобы спланировать день", open = "brief")
            }
            next(n.review)?.let { out += Plan("nzt-review", it, "📝 Вечерний разбор", "Подведи итоги дня и выбери главную задачу на завтра", open = "review") }
            n.bed.toTime()?.minusMinutes(n.windDown.toLong())?.hm()?.let { next(it) }?.let {
                out += Plan("nzt-wind", it, "🌙 Пора сворачиваться", "Через ${n.windDown} мин сон в ${n.bed}. Убери экраны.", open = "nzt")
            }
            for (p in d.protocol) {
                if (!p.notify || p.time == n.wake || p.time == n.review) continue
                next(p.time)?.let { out += Plan("nzt-p-${p.id}", it, "${p.emoji} ${p.title}", "Протокол дня · ${p.time}", open = "nzt") }
            }
        }
        return out
    }

    private fun pending(ctx: Context, key: String, title: String = "", text: String = "", create: Boolean = true, taskId: String? = null, open: String? = null): PendingIntent? {
        val i = Intent(ctx, AlarmReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("pomo://$key")
            putExtra("title", title)
            putExtra("text", text)
            if (taskId != null) putExtra("taskId", taskId)
            if (open != null) putExtra("open", open)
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
                val pi = pending(ctx, p.key, p.title, p.text, taskId = p.taskId, open = p.open) ?: continue
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
            }
            sp.edit().putStringSet("keys", newKeys).apply()
        } catch (_: Exception) {}
    }

    /** One-off notification (e.g. focus timer end). */
    fun scheduleOne(ctx: Context, key: String, atMillis: Long, title: String, text: String, taskId: String? = null) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = pending(ctx, key, title, text, taskId = taskId) ?: return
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

    fun createAlarmChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(ALARM_CHANNEL) != null) return
        val sound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        nm.createNotificationChannel(
            NotificationChannel(ALARM_CHANNEL, "Будильник задач", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Полноэкранный будильник в момент задачи"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 600, 800, 600, 800)
                setSound(sound, android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setBypassDnd(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun alarmNotifId(taskId: String) = ("alarm-" + taskId).hashCode()

    fun canFullScreen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** Full-screen alarm for a task (like the system alarm clock). */
    fun showAlarm(ctx: Context, taskId: String, title: String, text: String) {
        createAlarmChannel(ctx)
        fun act(action: String, rc: Int): PendingIntent = PendingIntent.getActivity(
            ctx, alarmNotifId(taskId) + rc,
            Intent(ctx, AlarmActivity::class.java).putExtra("taskId", taskId).putExtra("title", title).putExtra("text", text)
                .putExtra("action", action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val full = act("show", 0)
        val n = NotificationCompat.Builder(ctx, ALARM_CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(Prefs.accentColor.toInt())
            .setContentTitle("⏰ " + title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .addAction(0, "Отложить", act("snooze", 1))
            .addAction(0, "Начать", act("start", 2))
            .build()
        n.flags = n.flags or android.app.Notification.FLAG_INSISTENT
        try { NotificationManagerCompat.from(ctx).notify(alarmNotifId(taskId), n) } catch (_: SecurityException) {}
    }

    fun stopAlarm(ctx: Context, taskId: String) {
        NotificationManagerCompat.from(ctx).cancel(alarmNotifId(taskId))
    }

    fun snooze(ctx: Context, taskId: String, title: String, text: String, minutes: Int = 10) {
        stopAlarm(ctx, taskId)
        scheduleOne(ctx, "snooze-$taskId", System.currentTimeMillis() + minutes * 60_000L, title, text, taskId)
    }

    fun show(ctx: Context, key: String, title: String, text: String, openWhat: String? = null) {
        createChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, key.hashCode(), Intent(ctx, MainActivity::class.java).apply { if (openWhat != null) putExtra("open", openWhat) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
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
        val title = intent.getStringExtra("title") ?: "Помощник"
        val text = intent.getStringExtra("text") ?: ""
        val taskId = intent.getStringExtra("taskId")
        val task = taskId?.let { id -> Store.d.tasks.firstOrNull { it.id == id } }
        val openWhat = intent.getStringExtra("open")
        if (taskId == "wake") Notifier.showAlarm(context, "wake", title, text)
        else if (task != null && !task.done && Prefs.alarmMode.value) Notifier.showAlarm(context, task.id, title, text)
        else Notifier.show(context, key, title, text, openWhat)
        Notifier.rescheduleAll(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        Notifier.rescheduleAll(context)
        Widgets.refresh(context)
        ScreenTime.schedule(context)
    }
}
