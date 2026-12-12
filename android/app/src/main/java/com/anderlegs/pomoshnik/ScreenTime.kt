package com.anderlegs.pomoshnik

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId

/** Screen-time control for social apps (needs "Usage access"). */
object ScreenTime {
    val apps = linkedMapOf(
        "com.instagram.android" to "Instagram", "com.zhiliaoapp.musically" to "TikTok", "com.ss.android.ugc.trill" to "TikTok",
        "com.google.android.youtube" to "YouTube", "org.telegram.messenger" to "Telegram", "org.telegram.messenger.web" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X", "com.whatsapp" to "WhatsApp", "com.vkontakte.android" to "VK",
        "com.facebook.katana" to "Facebook", "com.twitter.android" to "X", "com.snapchat.android" to "Snapchat",
        "video.like" to "Likee", "ru.ok.android" to "OK", "com.reddit.frontpage" to "Reddit", "tv.twitch.android.app" to "Twitch",
        "com.pinterest" to "Pinterest", "com.threads.android" to "Threads",
    )
    fun name(pkg: String) = apps[pkg] ?: pkg

    fun granted(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun request(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    val enabled get() = Prefs.sp.getBoolean("st_enabled", true)
    val limit get() = Prefs.sp.getInt("st_limit", 60)

    /** Minutes per tracked app today. */
    fun today(ctx: Context): Map<String, Int> {
        if (!granted(ctx)) return emptyMap()
        return runCatching {
            val um = ctx.getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val ev = um.queryEvents(start, now)
            val e = UsageEvents.Event()
            val open = HashMap<String, Long>()
            val tot = HashMap<String, Long>()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                val p = e.packageName ?: continue
                if (p !in apps) continue
                when (e.eventType) {
                    1 -> if (p !in open) open[p] = e.timeStamp // ACTIVITY_RESUMED
                    2, 23 -> open.remove(p)?.let { tot[p] = (tot[p] ?: 0L) + (e.timeStamp - it) } // PAUSED / STOPPED
                }
            }
            open.forEach { (p, t) -> tot[p] = (tot[p] ?: 0L) + (now - t).coerceAtMost(3 * 3600_000L) }
            tot.mapValues { (it.value / 60000).toInt() }.filter { it.value > 0 }
        }.getOrDefault(emptyMap())
    }

    fun check(ctx: Context) {
        Store.init(ctx)
        if (!enabled || !granted(ctx)) return
        val u = today(ctx)
        val total = u.values.sum()
        val lim = limit
        if (total < lim) return
        val key = "st_level_" + LocalDate.now()
        val level = total / lim + (total % lim) / 30 // notify at limit, then every extra 30 min
        val sp = ctx.getSharedPreferences("screen_time", Context.MODE_PRIVATE)
        if (sp.getInt(key, -1) >= level) return
        sp.edit().putInt(key, level).apply()
        val top = u.maxByOrNull { it.value }
        Notifier.createChannel(ctx)
        val open = PendingIntent.getActivity(ctx, 91, Intent(ctx, MainActivity::class.java).putExtra("open", "nzt")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val text = "Сегодня в соцсетях уже $total мин при лимите $lim." + (top?.let { " Больше всего — ${name(it.key)} (${it.value} мин)." } ?: "") +
            " Может, лучше 25 минут фокуса?"
        val n = NotificationCompat.Builder(ctx, Notifier.CHANNEL).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("📵 Хватит листать").setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(open).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(90, n) }
    }

    fun schedule(ctx: Context) {
        runCatching {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(ctx, 93, Intent(ctx, ScreenTimeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 60_000L, AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi)
        }
    }
}

class ScreenTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { ScreenTime.check(context) }
}

@Composable
fun ScreenTimeCard() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var granted by remember { mutableStateOf(ScreenTime.granted(ctx)) }
    var enabled by remember { mutableStateOf(ScreenTime.enabled) }
    var limit by remember { mutableIntStateOf(ScreenTime.limit) }
    LaunchedEffect(Unit) { while (true) { delay(5000); granted = ScreenTime.granted(ctx); tick++ } }
    val usage = remember(tick, granted) { ScreenTime.today(ctx).toList().sortedByDescending { it.second } }
    val total = usage.sumOf { it.second }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SmallCaps("📵 СОЦСЕТИ СЕГОДНЯ")
        if (!granted) {
            Text("Чтобы считать время в Instagram, TikTok, YouTube, Telegram и других, дай доступ «Статистика использования» для «Помощника».",
                fontSize = 14.sp, color = subColor())
            Text("Дать доступ →", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = accent(), modifier = Modifier.clickable { ScreenTime.request(ctx) })
            return@Column
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$total", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = if (total >= limit) RedC else primaryText())
            Text(" / $limit мин", fontSize = 15.sp, color = subColor(), modifier = Modifier.padding(bottom = 5.dp))
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(fill(0.08f))) {
            Box(Modifier.fillMaxWidth((total / limit.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                .background(if (total >= limit) RedC else if (total >= limit * 0.7) OrangeC else GreenC))
        }
        if (usage.isEmpty()) Text("Сегодня соцсети не открывались. Так держать!", fontSize = 13.sp, color = subColor())
        usage.take(6).forEach { (p, m) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ScreenTime.name(p), fontSize = 15.sp, color = primaryText(), modifier = Modifier.width(110.dp))
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(fill(0.08f))) {
                    Box(Modifier.fillMaxWidth((m / usage.first().second.toFloat()).coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(accent()))
                }
                Text("$m мин", fontSize = 13.sp, color = subColor(), modifier = Modifier.padding(start = 8.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Предупреждать", color = primaryText(), modifier = Modifier.weight(1f))
            IosSwitch(enabled, { enabled = it; Prefs.sp.edit().putBoolean("st_enabled", it).apply() })
        }
        val opts = listOf(30, 60, 90, 120)
        Segmented(opts.map { "$it мин" }, opts.indexOf(limit).coerceAtLeast(0), { limit = opts[it]; Prefs.sp.edit().putInt("st_limit", opts[it]).apply() }, Modifier.fillMaxWidth())
        Text("Уведомлю, когда превысишь лимит за день, и потом каждые 30 минут сверху.", fontSize = 12.sp, color = subColor())
    }
}
