@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.anderlegs.pomoshnik

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun TodayScreen(openSettings: () -> Unit) {
    val d by Store.data.collectAsState()
    var dayKey by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val day = dayKey.toDate()
    var editing by remember { mutableStateOf<TaskItem?>(null) }
    var showCal by remember { mutableStateOf(false) }
    val tasks = d.tasksOn(day)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
            item { TodayHeader(d, day, onCalendar = { showCal = true }, onSettings = openSettings) }
            item { WeekStrip(day, d) { dayKey = it.toString() } }
            if (day == LocalDate.now()) item { MoodRow(d) }
            item {
                SectionTitle(if (day == LocalDate.now()) "Задачи на сегодня" else "${day.weekdayFull()}, ${day.dayMonth()}") {
                    if (tasks.isNotEmpty()) Text("${tasks.count { it.done }} из ${tasks.size}", color = subColor(), fontSize = 14.sp)
                }
            }
            if (tasks.isEmpty()) item { EmptyCard("🌤", "Нет задач. Нажми «+», чтобы добавить") }
            items(tasks, key = { it.id }) { t ->
                TaskRow(t, d.goal(t.goalId), onToggle = { Store.toggleTask(t.id) }, onClick = { editing = t })
            }
            if (day == LocalDate.now()) {
                val due = d.habits.filter { !it.weekly || it.weekday == null || it.weekday == day.dayOfWeek.value }
                if (due.isNotEmpty()) {
                    item { SectionTitle("Привычки") }
                    item {
                        FlowRow(Modifier.padding(horizontal = 14.dp)) {
                            due.forEach { h ->
                                val done = h.isDone()
                                Row(
                                    Modifier.padding(4.dp).clip(RoundedCornerShape(50))
                                        .background(if (done) MaterialTheme.colorScheme.primary else cardColor())
                                        .clickable { Store.tapHabit(h.id) }.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(h.emoji, fontSize = 16.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(h.title + if (h.target > 1) " ${h.count()}/${h.target}" else "",
                                        fontSize = 14.sp, color = if (done) Color.White else MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = TaskItem(title = "", day = dayKey) },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
        ) { Icon(Icons.Default.Add, "Добавить") }
    }

    editing?.let { TaskEditor(it) { editing = null } }
    if (showCal) CalendarDialog(day, d, onPick = { dayKey = it.toString(); showCal = false }, onDismiss = { showCal = false })
}

@Composable
fun TodayHeader(d: AppData, day: LocalDate, onCalendar: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val files = remember(Prefs.bgVersion.intValue) { Backgrounds.list(ctx) }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(files) {
        index = 0
        while (files.size > 1) { delay(8000); index = (index + 1) % files.size }
    }
    val accent = MaterialTheme.colorScheme.primary
    val today = d.tasksOn(LocalDate.now())
    Box(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(190.dp).clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.65f))))
    ) {
        if (files.isNotEmpty()) {
            Crossfade(targetState = files.getOrNull(index), animationSpec = tween(1200), label = "bg") { f ->
                if (f != null) BgImage(f)
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.55f)))))
        }
        Row(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
            IconButton(onClick = onCalendar) { Icon(Icons.Default.DateRange, "Календарь", tint = Color.White) }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Настройки", tint = Color.White) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(if (d.name.isBlank()) "Привет! 👋" else "Привет, ${d.name}! 👋", color = Color.White, fontSize = 15.sp)
            Text("${LocalDate.now().weekdayFull()}, ${LocalDate.now().dayMonth()}", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(
                if (today.isEmpty()) "На сегодня задач нет" else "Выполнено ${today.count { it.done }} из ${today.size}",
                color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun BgImage(f: File) {
    val bmp by produceState<Bitmap?>(null, f) { value = Backgrounds.load(f) }
    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

@Composable
fun WeekStrip(selected: LocalDate, d: AppData, onSelect: (LocalDate) -> Unit) {
    val start = selected.weekStart()
    val today = LocalDate.now()
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.padding(horizontal = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onSelect(selected.minusWeeks(1)) }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.KeyboardArrowLeft, null, tint = subColor())
        }
        (0L..6L).map { start.plusDays(it) }.forEach { day ->
            val sel = day == selected
            val has = d.tasks.any { it.day == day.toString() }
            Column(
                Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (sel) accent else Color.Transparent).clickable { onSelect(day) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(day.weekdayShort(), fontSize = 11.sp, color = if (sel) Color.White else subColor())
                Text(
                    "${day.dayOfMonth}", fontSize = 17.sp,
                    fontWeight = if (day == today || sel) FontWeight.Bold else FontWeight.Normal,
                    color = when { sel -> Color.White; day == today -> accent; else -> MaterialTheme.colorScheme.onBackground },
                )
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (has) (if (sel) Color.White else accent) else Color.Transparent))
            }
        }
        IconButton(onClick = { onSelect(selected.plusWeeks(1)) }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.KeyboardArrowRight, null, tint = subColor())
        }
    }
}

@Composable
fun MoodRow(d: AppData) {
    val key = todayKey()
    val cur = d.moods[key]
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().card(12)) {
        Text(cur?.let { "Настроение: ${Moods.label[it]}" } ?: "Как настроение сегодня?", fontSize = 14.sp, color = subColor())
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Moods.emoji.forEachIndexed { i, e ->
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (cur == i) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
                        .clickable { Store.setMood(key, if (cur == i) null else i) },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = if (cur == i) 26.sp else 22.sp) }
            }
        }
    }
}

@Composable
fun TaskRow(t: TaskItem, goal: Goal?, onToggle: () -> Unit, onClick: () -> Unit) {
    val color = Color(goal?.let { Palette.goal(it.color) } ?: Prefs.accentColor)
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(cardColor()).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckCircle(t.done, color, onClick = onToggle)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.title, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                color = if (t.done) subColor() else MaterialTheme.colorScheme.onSurface,
            )
            val meta = listOfNotNull(
                t.time?.let { (if (t.remind) "🔔 " else "🕒 ") + it },
                goal?.let { "${it.emoji} ${it.title}" },
                if (t.subtasks.isNotEmpty()) "☑ ${t.subtasks.count { it.done }}/${t.subtasks.size}" else null,
            )
            if (meta.isNotEmpty()) Text(meta.joinToString("  ·  "), fontSize = 12.sp, color = subColor(), maxLines = 1)
        }
        if (t.important) Text("⭐", fontSize = 16.sp)
    }
}

@Composable
fun TaskEditor(initial: TaskItem, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val d by Store.data.collectAsState()
    val isNew = d.tasks.none { it.id == initial.id }
    var title by remember { mutableStateOf(initial.title) }
    var note by remember { mutableStateOf(initial.note) }
    var day by remember { mutableStateOf(initial.day.toDate()) }
    var time by remember { mutableStateOf(initial.time) }
    var goalId by remember { mutableStateOf(initial.goalId) }
    var important by remember { mutableStateOf(initial.important) }
    var remind by remember { mutableStateOf(initial.remind || isNew) }
    val subs = remember { mutableStateListOf(*initial.subtasks.toTypedArray()) }
    var newSub by remember { mutableStateOf("") }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun save() {
        if (title.isBlank()) return
        val extra = if (newSub.isNotBlank()) listOf(Subtask(title = newSub.trim())) else emptyList()
        Store.upsertTask(initial.copy(
            title = title.trim(), note = note.trim(), day = day.toString(), time = time, goalId = goalId,
            important = important, remind = time != null && remind, subtasks = subs.toList() + extra,
        ))
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "Новая задача" else "Задача", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!isNew) IconButton(onClick = { Store.deleteTask(initial.id); onDismiss() }) {
                    Icon(Icons.Default.Delete, "Удалить", tint = Color(Palette.red))
                }
            }
            OutlinedTextField(title, { title = it }, label = { Text("Что сделать?") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().card(4), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { pickDate(ctx, day) { day = it } }, modifier = Modifier.weight(1f)) {
                    Text("📅 ${if (day == LocalDate.now()) "Сегодня" else day.dayMonth()}")
                }
                TextButton(onClick = { pickTime(ctx, time?.toTime()) { time = it.hm() } }, modifier = Modifier.weight(1f)) {
                    Text("🕒 ${time ?: "Без времени"}")
                }
                if (time != null) IconButton(onClick = { time = null }) { Icon(Icons.Default.Close, "Убрать время", tint = subColor()) }
            }
            Row(Modifier.padding(top = 8.dp)) {
                listOf("Сегодня" to 0L, "Завтра" to 1L, "Через неделю" to 7L).forEach { (l, n) ->
                    Chip(l, day == LocalDate.now().plusDays(n)) { day = LocalDate.now().plusDays(n) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().card(12)) {
                SwitchRow("🔔 Напомнить", remind && time != null, enabled = time != null) { remind = it }
                SwitchRow("⭐ Важная", important) { important = it }
            }
            if (d.goals.isNotEmpty()) {
                Text("Цель", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                FlowRow {
                    Chip("Без цели", goalId == null) { goalId = null }
                    d.goals.forEach { g -> Chip("${g.emoji} ${g.title}", goalId == g.id, Color(Palette.goal(g.color))) { goalId = g.id } }
                }
            }
            Text("Подзадачи", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            subs.forEachIndexed { i, s ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckCircle(s.done, MaterialTheme.colorScheme.primary, 22) { subs[i] = s.copy(done = !s.done) }
                    Spacer(Modifier.width(10.dp))
                    Text(s.title, Modifier.weight(1f))
                    IconButton(onClick = { subs.removeAt(i) }) { Icon(Icons.Default.Close, null, tint = subColor()) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newSub, { newSub = it }, placeholder = { Text("Новая подзадача") }, modifier = Modifier.weight(1f), singleLine = true)
                IconButton(onClick = { if (newSub.isNotBlank()) { subs.add(Subtask(title = newSub.trim())); newSub = "" } }) {
                    Icon(Icons.Default.Add, "Добавить")
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { save() }, enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
                Text(if (isNew) "Добавить" else "Сохранить", fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = if (enabled) MaterialTheme.colorScheme.onSurface else subColor())
        Switch(checked, onChange, enabled = enabled)
    }
}

// MARK: Calendar

@Composable
fun CalendarDialog(selected: LocalDate, d: AppData, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    var yearMode by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    var year by remember { mutableIntStateOf(selected.year) }
    val taskDays = remember(d.tasks) { d.tasks.groupingBy { it.day }.eachCount() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрыть") }
                    SegmentedTwo("Месяц", "Все месяцы", yearMode, { yearMode = it; year = month.year }, Modifier.weight(1f))
                    TextButton(onClick = { onPick(LocalDate.now()) }) { Text("Сегодня") }
                }
                Spacer(Modifier.height(8.dp))
                if (!yearMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Default.KeyboardArrowLeft, null) }
                        Text(month.atDay(1).monthYear(), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Default.KeyboardArrowRight, null) }
                    }
                    MonthGrid(month, selected, taskDays, big = true, onPick = onPick)
                    val list = d.tasks.filter { it.day.startsWith(month.toString()) }.sortedWith(compareBy<TaskItem>({ it.day }, { it.time ?: "" }))
                    Text("Задачи месяца: ${list.size}", color = subColor(), modifier = Modifier.padding(8.dp))
                    LazyColumn {
                        items(list, key = { it.id }) { t ->
                            Row(Modifier.fillMaxWidth().clickable { onPick(t.day.toDate()) }.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(t.day.toDate().dayMonth(), color = subColor(), fontSize = 13.sp, modifier = Modifier.width(90.dp))
                                Text((d.goal(t.goalId)?.emoji?.plus(" ") ?: "") + t.title, fontSize = 14.sp,
                                    textDecoration = if (t.done) TextDecoration.LineThrough else null, maxLines = 1)
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { year-- }) { Icon(Icons.Default.KeyboardArrowLeft, null) }
                        Text("$year", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        IconButton(onClick = { year++ }) { Icon(Icons.Default.KeyboardArrowRight, null) }
                    }
                    Column(Modifier.fillMaxSize()) {
                        for (r in 0 until 4) {
                            Row(Modifier.weight(1f).fillMaxWidth()) {
                                for (c in 0 until 3) {
                                    val ym = YearMonth.of(year, r * 3 + c + 1)
                                    Column(
                                        Modifier.weight(1f).fillMaxSize().padding(3.dp).clip(RoundedCornerShape(12.dp))
                                            .background(cardColor()).clickable { month = ym; yearMode = false }.padding(4.dp)
                                    ) {
                                        Text(
                                            ym.atDay(1).monthName(), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                            color = if (ym == YearMonth.now()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        )
                                        MonthGrid(ym, selected, taskDays, big = false, onPick = null)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MonthGrid(ym: YearMonth, selected: LocalDate, taskDays: Map<String, Int>, big: Boolean, onPick: ((LocalDate) -> Unit)?) {
    val first = ym.atDay(1)
    val offset = first.dayOfWeek.value - 1
    val days = ym.lengthOfMonth()
    val rows = (offset + days + 6) / 7
    val today = LocalDate.now()
    val accent = MaterialTheme.colorScheme.primary
    Column {
        if (big) Row {
            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = subColor())
            }
        }
        for (r in 0 until rows) {
            Row {
                for (c in 0 until 7) {
                    val n = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).then(if (big) Modifier.aspectRatio(1f) else Modifier), contentAlignment = Alignment.Center) {
                        if (n in 1..days) {
                            val date = ym.atDay(n)
                            val count = taskDays[date.toString()] ?: 0
                            val isToday = date == today
                            val isSel = big && date == selected
                            if (big) {
                                Column(
                                    Modifier.fillMaxSize().padding(2.dp).clip(CircleShape)
                                        .background(when { isSel -> accent; isToday -> accent.copy(alpha = 0.18f); else -> Color.Transparent })
                                        .clickable { onPick?.invoke(date) },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                ) {
                                    Text("$n", fontSize = 16.sp, fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface)
                                    if (count > 0) Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) Color.White else accent))
                                }
                            } else {
                                Box(
                                    Modifier.size(15.dp).clip(CircleShape).background(if (isToday) accent else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "$n", fontSize = 8.sp, lineHeight = 9.sp,
                                        fontWeight = if (count > 0 || isToday) FontWeight.Bold else FontWeight.Normal,
                                        color = when { isToday -> Color.White; count > 0 -> accent; else -> MaterialTheme.colorScheme.onSurface },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
