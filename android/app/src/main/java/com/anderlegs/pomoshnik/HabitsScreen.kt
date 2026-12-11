@file:OptIn(ExperimentalFoundationApi::class)

package com.anderlegs.pomoshnik

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val weekdaysFull = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье")

@Composable
fun HabitsScreen() {
    val d by Store.data.collectAsState()
    var editing by remember { mutableStateOf<Habit?>(null) }
    var moodOpen by rememberSaveable { mutableStateOf(true) }
    var dailyOpen by rememberSaveable { mutableStateOf(true) }
    var weeklyOpen by rememberSaveable { mutableStateOf(true) }
    val daily = d.habits.filter { !it.weekly }
    val weekly = d.habits.filter { it.weekly }

    Column(Modifier.fillMaxSize()) {
        LargeTitle("Привычки") {
            IconButton(onClick = { editing = Habit(title = "") }) { Icon(Icons.Rounded.Add, "Добавить", tint = accent()) }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionHeader("ТРЕКЕР НАСТРОЕНИЯ", moodOpen) { moodOpen = !moodOpen } }
            if (moodOpen) item { MoodCard(d) }
            item { SectionHeader("ЕЖЕДНЕВНЫЕ", dailyOpen) { dailyOpen = !dailyOpen } }
            if (dailyOpen) {
                if (daily.isEmpty()) item { EmptyCard("Например: 20 отжиманий, вода, чтение") }
                items(daily, key = { it.id }) { h -> HabitRow(h) { editing = h } }
            }
            item { SectionHeader("ЕЖЕНЕДЕЛЬНЫЕ", weeklyOpen) { weeklyOpen = !weeklyOpen } }
            if (weeklyOpen) {
                if (weekly.isEmpty()) item { EmptyCard("Например: спортзал 3 раза, звонок родителям") }
                items(weekly, key = { it.id }) { h -> HabitRow(h) { editing = h } }
            }
        }
    }
    editing?.let { HabitEditor(it) { editing = null } }
}

@Composable
fun HabitRow(h: Habit, onEdit: (() -> Unit)?) {
    val count = h.count()
    val done = count >= h.target
    val color = if (h.weekly) RedC else GreenC
    val ac = accent()
    val track = subColor().copy(alpha = 0.25f)
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().alpha(if (done) 0.75f else 1f).clip(RoundedCornerShape(18.dp)).background(cardColor())
                .combinedClickable(onClick = { onEdit?.invoke() ?: Store.tapHabit(h.id) }, onLongClick = { menu = true })
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp).clip(CircleShape).clickable { Store.tapHabit(h.id) }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(30.dp)) {
                    val sw = 3.dp.toPx()
                    drawCircle(track, radius = size.minDimension / 2 - sw / 2, style = Stroke(sw))
                    val frac = (count.toFloat() / h.target.coerceAtLeast(1)).coerceAtMost(1f)
                    drawArc(if (done) ac else color, -90f, 360f * frac, false,
                        topLeft = Offset(sw / 2, sw / 2), size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                        style = Stroke(sw, cap = StrokeCap.Round))
                    if (done) drawCircle(ac, radius = size.minDimension / 2 - 4.dp.toPx())
                }
                Icon(Icons.Rounded.Check, null, tint = if (done) Color.White else subColor().copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(h.emoji, fontSize = 20.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(h.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (done) subColor() else primaryText())
                if (h.times.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Notifications, null, tint = OrangeC, modifier = Modifier.size(11.dp)); Spacer(Modifier.width(3.dp))
                    Text(h.times.joinToString(", "), fontSize = 11.sp, color = OrangeC, maxLines = 1)
                }
            }
            Text("$count/${h.target}", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = if (done) ac else if (count > 0) color else subColor())
        }
        DropdownMenu(menu, { menu = false }) {
            if (onEdit != null) DropdownMenuItem(text = { Text("Изменить") }, onClick = { menu = false; onEdit() })
            DropdownMenuItem(text = { Text("Удалить", color = RedC) }, onClick = { menu = false; Store.deleteHabit(h.id) })
        }
    }
}

@Composable
fun MoodCard(d: AppData) {
    var weekOffset by remember { mutableIntStateOf(0) }
    val today = LocalDate.now()
    val cur = d.moods[today.toString()]
    val weekStart = today.weekStart().plusWeeks(weekOffset.toLong())
    val days = (0L..6L).map { weekStart.plusDays(it) }
    val levels = days.map { d.moods[it.toString()] }

    Column(Modifier.fillMaxWidth().card(16), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Как ты себя чувствуешь?", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = primaryText())
        Text("Сегодня, ${today.dayMonth()}", fontSize = 12.sp, color = subColor())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Moods.emoji.forEachIndexed { i, e ->
                val sel = cur == i
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(if (sel) YellowC.copy(alpha = 0.35f) else fill(0.05f))
                        .clickable { Store.setMood(today.toString(), if (sel) null else i) },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = if (sel) 28.sp else 21.sp, modifier = Modifier.alpha(if (cur == null || sel) 1f else 0.45f)) }
            }
        }
        cur?.let { Text(Moods.label[it], fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = OrangeC) }
        HorizontalDivider(color = fill(0.1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { weekOffset-- }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = accent()) }
            Text("${weekStart.dayOfMonth}–${weekStart.plusDays(6).dayMonth()}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = primaryText(), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = { if (weekOffset < 0) weekOffset++ }, enabled = weekOffset < 0) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = if (weekOffset < 0) accent() else subColor())
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(150.dp)) {
            val w = maxWidth; val h = maxHeight - 20.dp
            val step = w / 7
            fun y(l: Int) = h - (h * ((l + 0.5f) / 7f))
            Canvas(Modifier.fillMaxSize()) {
                val pts = levels.mapIndexedNotNull { i, l -> l?.let { Offset((step * i + step / 2).toPx(), y(it).toPx()) } }
                if (pts.size > 1) {
                    val p = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(p, YellowC, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            levels.forEachIndexed { i, l ->
                if (l != null) Text(Moods.emoji[l], fontSize = 20.sp, modifier = Modifier.offset(x = step * i + step / 2 - 12.dp, y = y(l) - 14.dp))
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                days.forEach { day ->
                    Text(day.weekdayShort(), fontSize = 11.sp, color = if (day == today) accent() else subColor(),
                        fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(YellowC.copy(alpha = 0.22f)).clickable {
                val summary = days.zip(levels).mapNotNull { (dd, l) -> l?.let { "${dd.weekdayShort()}: ${Moods.label[it]}" } }.joinToString("; ")
                ChatEngine.ask("Вот моё настроение за неделю: ${summary.ifEmpty { "нет записей" }}. Дай короткие практичные советы, что мне сделать, чтобы чувствовать себя лучше.")
            }.padding(12.dp),
            contentAlignment = Alignment.Center,
        ) { Text("✨ Советы, что делать", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = OrangeC) }
    }
}

@Composable
fun HabitEditor(initial: Habit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = remember { Store.d.habits.none { it.id == initial.id } }
    var title by remember { mutableStateOf(initial.title) }
    var emoji by remember { mutableStateOf(initial.emoji) }
    var weekly by remember { mutableStateOf(initial.weekly) }
    var target by remember { mutableIntStateOf(initial.target) }
    var weekday by remember { mutableStateOf(initial.weekday ?: 1) }
    val times = remember { mutableStateListOf(*initial.times.toTypedArray()) }
    var wdMenu by remember { mutableStateOf(false) }
    val text = primaryText()

    IosSheet(onDismiss) {
        SheetBar(if (title.isBlank()) "Новая привычка" else title, onCancel = onDismiss, doneEnabled = title.isNotBlank(), onDone = {
            Store.upsertHabit(initial.copy(title = title.trim(), emoji = emoji, weekly = weekly, target = target,
                weekday = if (weekly && times.isNotEmpty()) weekday else null, times = times.toList().sorted()))
            onDismiss()
        })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 30.dp)) {
            FormSection {
                FormRow { FormField(title, { title = it }, "Название") }
                FormDivider()
                FormRow { FormField(emoji, { v -> if (v.isNotBlank()) emoji = v.trim().let { if (it.length > 4) it.substring(it.length - 2) else it } }, "Эмодзи") }
            }
            FormSection {
                Box(Modifier.padding(12.dp)) { Segmented(listOf("Каждый день", "Каждую неделю"), if (weekly) 1 else 0, { weekly = it == 1 }, Modifier.fillMaxWidth()) }
                FormDivider()
                FormRow {
                    Text("Сколько раз: $target", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f))
                    Row(Modifier.clip(RoundedCornerShape(8.dp)).background(fill(0.07f))) {
                        Text("−", fontSize = 20.sp, color = text, modifier = Modifier.clickable { if (target > 1) target-- }.padding(horizontal = 16.dp, vertical = 4.dp))
                        Text("+", fontSize = 20.sp, color = text, modifier = Modifier.clickable { if (target < 20) target++ }.padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                }
            }
            FormSection(footer = if (times.isEmpty()) null else if (weekly) "Уведомления раз в неделю" else "Уведомления каждый день: ${times.size} раз(а)") {
                FormRow {
                    Icon(Icons.Filled.Notifications, null, tint = accent(), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                    Text("Напоминание", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f))
                    IosSwitch(times.isNotEmpty(), { on -> times.clear(); if (on) times.add("09:00") })
                }
                times.forEachIndexed { i, t ->
                    FormDivider()
                    FormRow {
                        Text("Время ${i + 1}", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f))
                        IChip(t, accent()) { pickTime(ctx, t.toTime()) { times[i] = it.hm() } }
                        if (times.size > 1) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Rounded.RemoveCircle, "Убрать", tint = RedC, modifier = Modifier.size(22.dp).clickable { times.removeAt(i) })
                        }
                    }
                }
                if (times.isNotEmpty()) {
                    FormDivider()
                    FormRow(onClick = {
                        val last = times.lastOrNull()?.toTime() ?: java.time.LocalTime.of(9, 0)
                        val n = last.plusHours(3).hm(); if (n !in times) times.add(n)
                    }) {
                        Icon(Icons.Rounded.AddCircle, null, tint = accent(), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                        Text("Добавить время", fontSize = 17.sp, color = accent())
                    }
                    if (weekly) {
                        FormDivider()
                        FormRow(onClick = { wdMenu = true }) {
                            Text("День недели", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f))
                            Box {
                                Text(weekdaysFull[(weekday - 1).coerceIn(0, 6)], fontSize = 17.sp, color = subColor())
                                DropdownMenu(wdMenu, { wdMenu = false }) {
                                    weekdaysFull.forEachIndexed { i, n -> DropdownMenuItem(text = { Text(n) }, onClick = { weekday = i + 1; wdMenu = false }) }
                                }
                            }
                        }
                    }
                }
            }
            if (!isNew) FormSection {
                FormRow(onClick = { Store.deleteHabit(initial.id); onDismiss() }) { Text("Удалить привычку", color = RedC, fontSize = 17.sp) }
            }
        }
    }
}
