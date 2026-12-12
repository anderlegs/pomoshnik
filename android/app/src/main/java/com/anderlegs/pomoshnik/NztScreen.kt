package com.anderlegs.pomoshnik

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** "Не беспокоить" на время фокус-блока. */
object Dnd {
    var active by mutableStateOf(false)
    private var prev = -1
    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
    fun granted(ctx: Context): Boolean = runCatching { nm(ctx).isNotificationPolicyAccessGranted }.getOrDefault(false)
    fun on(ctx: Context) {
        if (!Store.d.nzt.dnd || !granted(ctx) || active) return
        runCatching {
            prev = nm(ctx).currentInterruptionFilter
            nm(ctx).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            active = true
        }
    }
    fun off(ctx: Context) {
        if (!active) return
        runCatching { nm(ctx).setInterruptionFilter(if (prev > 0) prev else NotificationManager.INTERRUPTION_FILTER_ALL) }
        active = false
    }
    fun request(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

object NztAI {
    private fun ctx(d: AppData, day: LocalDate): String {
        val k = day.toString()
        val tasks = d.tasksOn(day)
        val main = d.day(k).mainTaskId?.let { id -> d.tasks.firstOrNull { it.id == id } }
        val sb = StringBuilder()
        sb.append("Дата: $k (${day.weekdayFull()}).\n")
        if (d.name.isNotBlank()) sb.append("Имя: ${d.name}.\n")
        sb.append("Задачи: ").append(if (tasks.isEmpty()) "нет" else tasks.joinToString("; ") {
            (it.time?.plus(" ") ?: "") + it.title + (if (it.important) " (важно)" else "") + (if (it.done) " — сделано" else "")
        }).append("\n")
        sb.append("Главная задача дня: ${main?.title ?: "не выбрана"}${if (main?.done == true) " (сделана)" else ""}\n")
        d.sleep[k]?.let { sb.append("Сон: лёг ${it.bed}, встал ${it.wake}, ${"%.1f".format(it.hours())} ч, качество ${it.quality}/5\n") }
        sb.append("Фокус сегодня: ${d.focusMinutes(day)} мин из ${d.nzt.focusTarget}\n")
        val daily = d.habits.filter { !it.weekly }
        if (daily.isNotEmpty()) sb.append("Привычки: ").append(daily.joinToString("; ") { it.title + if (it.isDone(day)) " ✓" else "" }).append("\n")
        val y = Nzt.clarity(d, day.minusDays(1)).total
        sb.append("Индекс ясности вчера: $y/100, сегодня: ${Nzt.clarity(d, day).total}/100\n")
        val overdue = d.tasks.filter { !it.done && it.day < k }.take(8)
        if (overdue.isNotEmpty()) sb.append("Зависшие задачи: ").append(overdue.joinToString("; ") { it.title }).append("\n")
        val wins = d.wins.filter { it.day == k }
        if (wins.isNotEmpty()) sb.append("Победы дня: ").append(wins.joinToString("; ") { it.text }).append("\n")
        return sb.toString()
    }

    suspend fun briefing(d: AppData): String = AI.complete(
        "Ты — личный коуч в духе фильма «Области тьмы» (NZT): помогаешь человеку прожить день на максимуме ясности и фокуса. " +
            "Пиши по-русски, коротко, энергично, на «ты», без markdown-заголовков и без звёздочек. До 120 слов.",
        ctx(d, LocalDate.now()) + "\nСделай утренний брифинг: 1) одна фраза-настрой; 2) главный приоритет дня (если не выбран — предложи из задач); " +
            "3) план из 3–4 шагов с примерным временем; 4) один совет по энергии/фокусу.",
    )

    suspend fun review(d: AppData): String = AI.complete(
        "Ты — честный и доброжелательный коуч. Пиши по-русски, на «ты», без markdown-заголовков и звёздочек. До 120 слов.",
        ctx(d, LocalDate.now()) + "\nСделай вечерний разбор: что получилось (похвали конкретно), что не сделано и почему это могло случиться, " +
            "один урок на завтра и что выбрать главной задачей завтра.",
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NztScreen(section: String, onClose: () -> Unit) {
    val d by Store.data.collectAsState()
    IosSheet(onClose) {
        SheetBar("Режим NZT", onCancel = onClose, onDone = onClose, cancel = "")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!d.nzt.enabled) {
                NztIntro()
            } else {
                ClarityCard(d)
                if (section == "review") { ReviewCard(d, auto = true); BriefingCard(d, auto = false) }
                else BriefingCard(d, auto = section == "brief")
                MainTaskCard(d)
                FocusCard(d)
                ProtocolCard(d)
                SleepCard(d)
                EnergyCard(d)
                IdeasCard(d)
                ScreenTimeCard()
                StaleCard(d)
                if (section != "review") ReviewCard(d, auto = false)
                WinsCard(d)
                WeekCard(d)
                NztSettingsCard(d)
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Title(t: String) = SmallCaps(t, Modifier.padding(bottom = 2.dp))

@Composable
private fun Pill(text: String, color: Color = accent(), filled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (filled) color else fill(0.07f)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (filled) Color.White else primaryText(), maxLines = 1) }
}

@Composable
private fun NztIntro() {
    Column(Modifier.fillMaxWidth().card(18), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("💊 Режим NZT", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = primaryText())
        Text(
            "День на максимуме ясности, как в «Областях тьмы»: протокол дня по времени, утренний брифинг от ИИ, " +
                "главная задача дня, фокус-блоки с «Не беспокоить», сон, энергия, банк идей, вечерний разбор и индекс ясности 0–100.",
            fontSize = 15.sp, color = subColor(),
        )
        Pill("Включить режим NZT", modifier = Modifier.fillMaxWidth()) { Store.setNzt { it.copy(enabled = true) } }
        Pill("Включить с неоновой темой NZT", filled = false, modifier = Modifier.fillMaxWidth()) { Store.setNzt { it.copy(enabled = true) }; Prefs.setTheme(3) }
    }
}

@Composable
private fun Ring(value: Int, color: Color, size: Int = 110) {
    val track = fill(0.08f)
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size.dp)) {
            val w = 12.dp.toPx()
            val s = Size(this.size.width - w, this.size.height - w)
            val o = Offset(w / 2, w / 2)
            drawArc(track, 0f, 360f, false, o, s, style = Stroke(w))
            drawArc(color, -90f, 360f * value / 100f, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = primaryText())
            Text("ясность", fontSize = 11.sp, color = subColor())
        }
    }
}

fun clarityColor(v: Int): Color = when { v >= 75 -> GreenC; v >= 45 -> YellowC; else -> RedC }

@Composable
private fun ClarityCard(d: AppData) {
    val c = Nzt.clarity(d, LocalDate.now())
    val xp = Nzt.xp(d)
    val level = xp / 500 + 1
    val streak = Nzt.streak(d)
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(c.total, clarityColor(c.total))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Уровень $level", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = primaryText())
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(fill(0.08f))) {
                    Box(Modifier.fillMaxWidth((xp % 500) / 500f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(accent()))
                }
                Text("${xp % 500} / 500 XP до уровня ${level + 1}", fontSize = 12.sp, color = subColor())
                Text(if (streak > 0) "🔥 Серия: $streak дн. с ясностью ≥ 60" else "Набери 60+, чтобы начать серию", fontSize = 13.sp, color = subColor())
            }
        }
        c.parts.forEach { (label, got, max) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 13.sp, color = primaryText(), modifier = Modifier.width(110.dp))
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(fill(0.08f))) {
                    Box(Modifier.fillMaxWidth(got / max.toFloat()).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(accent()))
                }
                Text("$got/$max", fontSize = 12.sp, color = subColor(), textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
            }
        }
    }
}

@Composable
private fun AiText(text: String, loading: Boolean, error: String?) {
    when {
        loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = accent())
            Spacer(Modifier.width(10.dp)); Text("ИИ думает…", color = subColor(), fontSize = 14.sp)
        }
        error != null -> Text("⚠️ $error", color = RedC, fontSize = 14.sp)
        text.isNotBlank() -> Text(text, color = primaryText(), fontSize = 15.sp)
    }
}

@Composable
private fun BriefingCard(d: AppData, auto: Boolean) {
    val scope = rememberCoroutineScope()
    val note = d.day(todayKey())
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    fun go() {
        if (loading) return
        loading = true; err = null
        scope.launch {
            try {
                val t = NztAI.briefing(Store.d)
                Store.updDay { it.copy(briefing = t) }
                Speaker.speak(t)
            } catch (e: Exception) { err = e.message ?: "Ошибка сети" }
            loading = false
        }
    }
    LaunchedEffect(auto) { if (auto && note.briefing.isBlank()) go() }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("☀️ УТРЕННИЙ БРИФИНГ")
            Spacer(Modifier.weight(1f))
            if (note.briefing.isNotBlank()) Icon(Icons.Rounded.VolumeUp, "Прочитать", tint = accent(),
                modifier = Modifier.size(22.dp).clickable { if (Speaker.speaking) Speaker.stop() else Speaker.speak(note.briefing) })
        }
        AiText(note.briefing, loading, err)
        if (note.briefing.isBlank() && !loading && err == null) Text("ИИ посмотрит задачи, сон и вчерашний день и составит план.", fontSize = 14.sp, color = subColor())
        Pill(if (note.briefing.isBlank()) "Сделать брифинг" else "Обновить", filled = note.briefing.isBlank()) { go() }
    }
}

@Composable
private fun MainTaskCard(d: AppData) {
    val k = todayKey()
    val main = d.day(k).mainTaskId?.let { id -> d.tasks.firstOrNull { it.id == id } }
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val candidates = d.tasksOn(LocalDate.now()).filter { !it.done }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("🎯 ГЛАВНАЯ ЗАДАЧА ДНЯ")
        if (main != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TaskCheck(main.done) { Store.toggleTask(main.id) }
                Spacer(Modifier.width(10.dp))
                Text(main.title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = if (main.done) subColor() else primaryText(),
                    textDecoration = if (main.done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
            }
            if (!main.done) Pill("▶ Фокус на ней", modifier = Modifier.fillMaxWidth()) { UiState.focusTask.value = main.id }
        } else Text("Одна задача, которая сделает день успешным, даже если остальное не успеешь.", fontSize = 14.sp, color = subColor())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                Pill("Выбрать из задач", filled = false) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    if (candidates.isEmpty()) DropdownMenuItem(text = { Text("Нет задач на сегодня") }, onClick = { menu = false })
                    candidates.forEach { t -> DropdownMenuItem(text = { Text(t.title) }, onClick = { menu = false; Store.setMainTask(t.id) }) }
                }
            }
            Pill("+ Новая", filled = false) { adding = true }
        }
    }
    if (adding) TextPrompt("Главная задача дня", "Что сделаешь сегодня обязательно?", onDismiss = { adding = false }) { t ->
        val task = TaskItem(title = t, important = true)
        Store.upsertTask(task); Store.setMainTask(task.id)
    }
}

@Composable
fun TextPrompt(title: String, hint: String, initial: String = "", onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, placeholder = { Text(hint) }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onOk(text.trim()); onDismiss() }) { Text("Готово", color = accent()) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = accent()) } },
        containerColor = cardColor(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusCard(d: AppData) {
    val ctx = LocalContext.current
    val today = d.focusMinutes(LocalDate.now())
    val target = d.nzt.focusTarget
    val week = (0L..6L).sumOf { d.focusMinutes(LocalDate.now().minusDays(it)) }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("🧠 ФОКУС-БЛОКИ")
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$today", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = primaryText())
            Text(" / $target мин сегодня", fontSize = 15.sp, color = subColor(), modifier = Modifier.padding(bottom = 5.dp))
            Spacer(Modifier.weight(1f))
            Text("неделя: ${week / 60} ч ${week % 60} м", fontSize = 13.sp, color = subColor(), modifier = Modifier.padding(bottom = 6.dp))
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(fill(0.08f))) {
            Box(Modifier.fillMaxWidth((today / target.coerceAtLeast(1).toFloat()).coerceAtMost(1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(GreenC))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(25, 50, 90).forEach { m -> Pill("$m мин") { UiState.focusBlock.value = m } }
            Pill("Не могу начать · 5 мин", filled = false) { UiState.focusBlock.value = 5 }
        }
        if (d.nzt.dnd && !Dnd.granted(ctx)) {
            Text("Разрешить «Не беспокоить» во время фокуса →", fontSize = 14.sp, color = accent(), modifier = Modifier.clickable { Dnd.request(ctx) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProtocolCard(d: AppData) {
    val ctx = LocalContext.current
    val note = d.day(todayKey())
    var edit by remember { mutableStateOf<ProtocolItem?>(null) }
    val now = LocalTime.now().hm()
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("📋 ПРОТОКОЛ ДНЯ")
            Spacer(Modifier.weight(1f))
            Text("${note.protocolDone.count { id -> d.protocol.any { it.id == id } }}/${d.protocol.size}", fontSize = 13.sp, color = subColor())
            Icon(Icons.Rounded.Add, "Добавить", tint = accent(), modifier = Modifier.padding(start = 10.dp).size(22.dp)
                .clickable { edit = ProtocolItem(time = now, title = "") })
        }
        d.protocol.forEach { p ->
            val done = p.id in note.protocolDone
            val pastDue = !done && p.time < now
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).combinedClickable(onClick = { Store.toggleProtocol(p.id) }, onLongClick = { edit = p })
                .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TaskCheck(done, 22) { Store.toggleProtocol(p.id) }
                Spacer(Modifier.width(10.dp))
                Text(p.time, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (pastDue) OrangeC else subColor(), modifier = Modifier.width(48.dp))
                Text("${p.emoji} ${p.title}", fontSize = 15.sp, color = if (done) subColor() else primaryText(),
                    textDecoration = if (done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
            }
        }
        Text("Нажми — отметить, удержи — изменить. Напоминания приходят по времени.", fontSize = 12.sp, color = subColor())
    }
    edit?.let { p ->
        var title by remember(p.id) { mutableStateOf(p.title) }
        var emoji by remember(p.id) { mutableStateOf(p.emoji) }
        var time by remember(p.id) { mutableStateOf(p.time) }
        var notify by remember(p.id) { mutableStateOf(p.notify) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text(if (p.title.isEmpty()) "Новый пункт" else "Пункт протокола") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Что делать") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Эмодзи") }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Время", modifier = Modifier.weight(1f), color = primaryText())
                        Pill(time, filled = false) { pickTime(ctx, time.toTime()) { time = it.hm() } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Напоминание", modifier = Modifier.weight(1f), color = primaryText())
                        IosSwitch(notify, { notify = it })
                    }
                    if (p.title.isNotEmpty()) Text("Удалить пункт", color = RedC, modifier = Modifier.clickable { Store.deleteProtocol(p.id); edit = null })
                }
            },
            confirmButton = { TextButton(onClick = {
                if (title.isNotBlank()) Store.upsertProtocol(p.copy(title = title.trim(), emoji = emoji.ifBlank { "✨" }, time = time, notify = notify))
                edit = null
            }) { Text("Готово", color = accent()) } },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Отмена", color = accent()) } },
            containerColor = cardColor(),
        )
    }
}

@Composable
private fun SleepCard(d: AppData) {
    val ctx = LocalContext.current
    val k = todayKey()
    val s = d.sleep[k]
    val bed = s?.bed ?: d.nzt.bed
    val wake = s?.wake ?: d.nzt.wake
    val avg = (1L..7L).mapNotNull { d.sleep[LocalDate.now().minusDays(it).toString()]?.hours() }.let { if (it.isEmpty()) null else it.average() }
    fun save(b: String = bed, w: String = wake, q: Int = s?.quality ?: 3) = Store.setSleep(k, SleepLog(b, w, q))
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("🌙 СОН ПРОШЛОЙ НОЧЬЮ")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Лёг", color = subColor(), fontSize = 14.sp)
            Pill(bed, filled = false) { pickTime(ctx, bed.toTime()) { save(b = it.hm()) } }
            Text("Встал", color = subColor(), fontSize = 14.sp)
            Pill(wake, filled = false) { pickTime(ctx, wake.toTime()) { save(w = it.hm()) } }
            Spacer(Modifier.weight(1f))
            if (s != null) Text("%.1f ч".format(s.hours()), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (s.hours() >= 7) GreenC else OrangeC)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Качество", color = subColor(), fontSize = 14.sp, modifier = Modifier.width(70.dp))
            listOf("😫", "😕", "😐", "🙂", "😴").forEachIndexed { i, e ->
                val sel = s?.quality == i + 1
                Box(Modifier.size(38.dp).clip(CircleShape).background(if (sel) accent().copy(alpha = 0.25f) else fill(0.05f)).clickable { save(q = i + 1) },
                    contentAlignment = Alignment.Center) { Text(e, fontSize = 18.sp) }
            }
        }
        if (s == null) Text("Отметь сон — он входит в индекс ясности.", fontSize = 13.sp, color = subColor())
        avg?.let { Text("Среднее за неделю: %.1f ч".format(it), fontSize = 13.sp, color = subColor()) }
    }
}

@Composable
private fun EnergyCard(d: AppData) {
    val now = LocalTime.now().hour.toString()
    val cur = d.energy[todayKey()]?.get(now)
    val hours = (6..23).toList()
    val avg = hours.map { h ->
        (0L..13L).mapNotNull { d.energy[LocalDate.now().minusDays(it).toString()]?.get(h.toString()) }.let { if (it.isEmpty()) 0.0 else it.average() }
    }
    val best = hours.zip(avg).filter { it.second > 0 }.maxByOrNull { it.second }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("⚡ ЭНЕРГИЯ СЕЙЧАС")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("🪫", "😮‍💨", "😐", "💪", "⚡").forEachIndexed { i, e ->
                val sel = cur == i + 1
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) accent().copy(alpha = 0.25f) else fill(0.05f))
                    .clickable { Store.logEnergy(i + 1) }, contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
            }
        }
        if (avg.any { it > 0 }) {
            Row(Modifier.fillMaxWidth().height(70.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                avg.forEach { v ->
                    Box(Modifier.weight(1f).fillMaxHeight((v / 5).toFloat().coerceAtLeast(0.02f)).clip(RoundedCornerShape(2.dp))
                        .background(if (v >= 4) GreenC else if (v > 0) accent() else fill(0.08f)))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("6", "10", "14", "18", "23").forEach { Text(it, fontSize = 10.sp, color = subColor(), modifier = Modifier.weight(1f)) }
            }
            best?.let { Text("Пик энергии около ${it.first}:00 — ставь туда фокус-блоки.", fontSize = 13.sp, color = subColor()) }
        } else Text("Отмечай энергию несколько раз в день — через пару дней увидишь свои пиковые часы.", fontSize = 13.sp, color = subColor())
    }
}

@Composable
private fun IdeasCard(d: AppData) {
    var text by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Title("💡 БАНК ИДЕЙ · БЫСТРАЯ МЫСЛЬ")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, placeholder = { Text("Запиши мысль, пока не ушла…") }, modifier = Modifier.weight(1f), maxLines = 3)
            Icon(Icons.Rounded.Add, "Добавить", tint = accent(), modifier = Modifier.padding(start = 8.dp).size(30.dp).clickable { Store.addIdea(text); text = "" })
        }
        (if (all) d.ideas else d.ideas.take(5)).forEach { i ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text("• " + i.text, fontSize = 15.sp, color = primaryText(), modifier = Modifier.weight(1f))
                Text("в задачу", fontSize = 13.sp, color = accent(), modifier = Modifier.padding(horizontal = 8.dp).clickable {
                    Store.upsertTask(TaskItem(title = i.text)); Store.deleteIdea(i.id)
                })
                Icon(Icons.Outlined.Delete, "Удалить", tint = subColor(), modifier = Modifier.size(18.dp).clickable { Store.deleteIdea(i.id) })
            }
        }
        if (d.ideas.size > 5) Text(if (all) "Свернуть" else "Все идеи (${d.ideas.size})", fontSize = 14.sp, color = accent(), modifier = Modifier.clickable { all = !all })
    }
}

@Composable
private fun StaleCard(d: AppData) {
    val today = LocalDate.now()
    val stale = d.tasks.filter { !it.done && it.day < today.toString() }.sortedBy { it.day }
    if (stale.isEmpty()) return
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Title("🐌 ЗАВИСШИЕ ЗАДАЧИ · ${stale.size}")
        Text("Не тяни: перенеси на сегодня, начни на 5 минут или удали.", fontSize = 13.sp, color = subColor())
        stale.take(8).forEach { t ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = primaryText())
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("с ${t.day.toDate().dayMonth()}", fontSize = 12.sp, color = OrangeC)
                    Text("На сегодня", fontSize = 13.sp, color = accent(), modifier = Modifier.clickable { Store.moveTask(t.id, today) })
                    Text("5 минут", fontSize = 13.sp, color = accent(), modifier = Modifier.clickable { Store.moveTask(t.id, today); UiState.focusTask.value = t.id })
                    Text("Удалить", fontSize = 13.sp, color = RedC, modifier = Modifier.clickable { Store.deleteTask(t.id) })
                }
            }
        }
        if (stale.size > 1) Pill("Все — на сегодня", filled = false) { stale.forEach { Store.moveTask(it.id, today) } }
    }
}

@Composable
private fun ReviewCard(d: AppData, auto: Boolean) {
    val scope = rememberCoroutineScope()
    val note = d.day(todayKey())
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var tomorrow by remember { mutableStateOf(false) }
    var win by remember { mutableStateOf(false) }
    val undone = d.tasksOn(LocalDate.now()).count { !it.done }
    fun go() {
        if (loading) return
        loading = true; err = null
        scope.launch {
            try {
                val t = NztAI.review(Store.d)
                Store.updDay { it.copy(review = t, reviewDone = true) }
            } catch (e: Exception) { err = e.message ?: "Ошибка сети" }
            loading = false
        }
    }
    LaunchedEffect(auto) { if (auto && note.review.isBlank()) go() }
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("📝 ВЕЧЕРНИЙ РАЗБОР")
        AiText(note.review, loading, err)
        Pill(if (note.review.isBlank()) "Разобрать день с ИИ" else "Обновить разбор", filled = note.review.isBlank()) { go() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("🏆 Победа дня", filled = false) { win = true }
            Pill("🎯 Главная на завтра", filled = false) { tomorrow = true }
        }
        if (undone > 0) Pill("Перенести невыполненное ($undone) на завтра", filled = false, modifier = Modifier.fillMaxWidth()) {
            Store.moveUndoneTo(LocalDate.now(), LocalDate.now().plusDays(1))
        }
    }
    if (win) TextPrompt("Победа дня", "Что получилось сегодня?", onDismiss = { win = false }) { Store.addWin(it) }
    if (tomorrow) TextPrompt("Главная задача на завтра", "Что сделаешь завтра в первую очередь?", onDismiss = { tomorrow = false }) { t ->
        val day = LocalDate.now().plusDays(1)
        val task = TaskItem(title = t, day = day.toString(), important = true)
        Store.upsertTask(task); Store.setMainTask(task.id, day.toString())
    }
}

@Composable
private fun WinsCard(d: AppData) {
    val since = LocalDate.now().minusDays(6).toString()
    val manual = d.wins.filter { it.day >= since }.map { Triple(it.day, "🏆 " + it.text, it.id) }
    val auto = d.tasks.filter { it.done && it.important && it.day >= since }.map { Triple(it.day, "✅ " + it.title, null) }
    val focus = d.focus.filter { it.day >= since && it.minutes >= 50 }.map { Triple(it.day, "🧠 ${it.minutes} мин фокуса: ${it.title}", null) }
    val all = (manual + auto + focus).sortedByDescending { it.first }.take(12)
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Title("🏆 ЛЕНТА ПОБЕД · 7 ДНЕЙ")
        if (all.isEmpty()) Text("Здесь появятся твои победы: важные сделанные задачи, длинные фокус-блоки и то, что запишешь сам.", fontSize = 13.sp, color = subColor())
        all.forEach { (day, text, id) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Text(day.toDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMM", RU)), fontSize = 12.sp, color = subColor(), modifier = Modifier.width(52.dp))
                Text(text, fontSize = 15.sp, color = primaryText(), modifier = Modifier.weight(1f))
                if (id != null) Icon(Icons.Outlined.Delete, "Удалить", tint = subColor(), modifier = Modifier.size(16.dp).clickable { Store.deleteWin(id) })
            }
        }
    }
}

@Composable
private fun WeekCard(d: AppData) {
    val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
    val vals = days.map { Nzt.clarity(d, it).total }
    val focus = days.sumOf { d.focusMinutes(it) }
    val done = days.sumOf { day -> d.tasksOn(day).count { it.done } }
    val bestI = vals.indices.maxByOrNull { vals[it] } ?: 0
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("📊 НЕДЕЛЯ")
        Row(Modifier.fillMaxWidth().height(110.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            vals.forEachIndexed { i, v ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$v", fontSize = 10.sp, color = subColor())
                    Box(Modifier.fillMaxWidth().fillMaxHeight((v / 100f).coerceAtLeast(0.03f)).clip(RoundedCornerShape(4.dp)).background(clarityColor(v)))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) { days.forEach { Text(it.weekdayShort(), fontSize = 11.sp, color = subColor(), textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Средняя ясность", "${vals.average().toInt()}", accent(), Modifier.weight(1f))
            StatTile("Фокус", "${focus / 60} ч ${focus % 60} м", GreenC, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Сделано задач", "$done", primaryText(), Modifier.weight(1f))
            StatTile("Лучший день", days[bestI].weekdayShort() + " · ${vals[bestI]}", YellowC, Modifier.weight(1f))
        }
    }
}

@Composable
private fun NztSettingsCard(d: AppData) {
    val ctx = LocalContext.current
    val n = d.nzt
    Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title("⚙️ НАСТРОЙКИ РЕЖИМА")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Подъём", color = primaryText(), modifier = Modifier.weight(1f))
            Pill(n.wake, filled = false) { pickTime(ctx, n.wake.toTime()) { t -> Store.setNzt { it.copy(wake = t.hm()) } } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Будильник подъёма (на весь экран)", color = primaryText(), modifier = Modifier.weight(1f))
            IosSwitch(n.wakeAlarm, { v -> Store.setNzt { it.copy(wakeAlarm = v) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Вечерний разбор", color = primaryText(), modifier = Modifier.weight(1f))
            Pill(n.review, filled = false) { pickTime(ctx, n.review.toTime()) { t -> Store.setNzt { it.copy(review = t.hm()) } } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Отбой", color = primaryText(), modifier = Modifier.weight(1f))
            Pill(n.bed, filled = false) { pickTime(ctx, n.bed.toTime()) { t -> Store.setNzt { it.copy(bed = t.hm()) } } }
        }
        Text("Напомнить сворачиваться до сна за:", color = primaryText())
        val wd = listOf(15, 30, 60)
        Segmented(wd.map { "$it мин" }, wd.indexOf(n.windDown).coerceAtLeast(0), { i -> Store.setNzt { it.copy(windDown = wd[i]) } }, Modifier.fillMaxWidth())
        Text("Цель фокуса в день:", color = primaryText())
        val ft = listOf(60, 120, 180, 240)
        Segmented(ft.map { "${it / 60} ч" }, ft.indexOf(n.focusTarget).coerceAtLeast(0), { i -> Store.setNzt { it.copy(focusTarget = ft[i]) } }, Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Цветовая тема NZT (тёмно-синяя, неон)", color = primaryText(), modifier = Modifier.weight(1f))
            IosSwitch(isNztTheme(), { v -> Prefs.setTheme(if (v) 3 else 2); Widgets.refresh(ctx) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("«Не беспокоить» в фокусе", color = primaryText(), modifier = Modifier.weight(1f))
            IosSwitch(n.dnd, { v -> Store.setNzt { it.copy(dnd = v) }; if (v && !Dnd.granted(ctx)) Dnd.request(ctx) })
        }
        Text("Выключить режим NZT", color = RedC, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp).clickable { Store.setNzt { it.copy(enabled = false) } })
    }
}

/** Compact NZT card for the Today screen. */
@Composable
fun NztTodayCard(d: AppData) {
    val c = Nzt.clarity(d, LocalDate.now())
    val main = d.day(todayKey()).mainTaskId?.let { id -> d.tasks.firstOrNull { it.id == id } }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cardColor())
            .clickable { UiState.nzt.value = "nzt" }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(clarityColor(c.total).copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Text("${c.total}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = clarityColor(c.total))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("💊 NZT · индекс ясности", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = subColor())
            if (main != null) Row(verticalAlignment = Alignment.CenterVertically) {
                TaskCheck(main.done, 20) { Store.toggleTask(main.id) }
                Spacer(Modifier.width(6.dp))
                Text("🎯 " + main.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    color = if (main.done) subColor() else primaryText(), textDecoration = if (main.done) TextDecoration.LineThrough else null)
            } else Text("Выбери главную задачу дня →", fontSize = 15.sp, color = accent())
            Text("Фокус ${d.focusMinutes(LocalDate.now())}/${d.nzt.focusTarget} мин", fontSize = 12.sp, color = subColor())
        }
    }
}
