@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.anderlegs.pomoshnik

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlin.math.sin

// MARK: - Today

@Composable
fun TodayScreen(openSettings: () -> Unit) {
    val d by Store.data.collectAsState()
    var dayKey by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val day = dayKey.toDate()
    var editing by remember { mutableStateOf<TaskItem?>(null) }
    var focus by remember { mutableStateOf<TaskItem?>(null) }
    var showCal by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var eventsOpen by rememberSaveable { mutableStateOf(true) }
    var tasksOpen by rememberSaveable { mutableStateOf(true) }
    var habitsOpen by rememberSaveable { mutableStateOf(true) }

    val items = d.tasksOn(day)
    val events = items.filter { it.time != null }
    val tasks = items.filter { it.time == null }
    val daily = d.habits.filter { !it.weekly }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            TodayHeader(day, onSelect = { dayKey = it.toString() }, onCalendar = { showCal = true },
                onStats = { showStats = true }, onSettings = openSettings)
        }
        if (d.nzt.enabled && day == LocalDate.now()) item { NztTodayCard(d) }
        item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("СОБЫТИЯ", eventsOpen) { eventsOpen = !eventsOpen } } }
        if (eventsOpen) {
            if (events.isEmpty()) item { Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { EmptyCard("Нет событий со временем") } }
            items(events, key = { "e" + it.id }) { t -> TaskRow(t, d, onOpen = { editing = t }, onFocus = { focus = t }) }
        }
        item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("ЗАДАЧИ", tasksOpen) { tasksOpen = !tasksOpen } } }
        if (tasksOpen) {
            if (tasks.isEmpty()) item { Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { EmptyCard("Нажми «+», чтобы добавить задачу") } }
            items(tasks, key = { "t" + it.id }) { t -> TaskRow(t, d, onOpen = { editing = t }, onFocus = { focus = t }) }
        }
        if (daily.isNotEmpty() && day == LocalDate.now()) {
            item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("ПРИВЫЧКИ НА СЕГОДНЯ", habitsOpen) { habitsOpen = !habitsOpen } } }
            if (habitsOpen) items(daily, key = { "h" + it.id }) { h ->
                Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { HabitRow(h, onEdit = null) }
            }
        }
    }

    editing?.let { TaskEditor(it) { editing = null } }
    focus?.let { FocusView(it) { focus = null } }
    if (showStats) StatsView { showStats = false }
    if (showCal) CalendarDialog(day, d, onPick = { dayKey = it.toString(); showCal = false }, onDismiss = { showCal = false })
}

@Composable
fun TodayHeader(selected: LocalDate, onSelect: (LocalDate) -> Unit, onCalendar: () -> Unit, onStats: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val files = remember(Prefs.bgVersion.intValue) { Backgrounds.list(ctx) }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(files) {
        index = 0
        while (files.size > 1) { delay(8000); index = (index + 1) % files.size }
    }
    val hour = LocalTime.now().hour
    val night = hour >= 19 || hour < 6
    val isToday = selected == LocalDate.now()

    Box(Modifier.fillMaxWidth().height(330.dp)) {
        if (files.isEmpty()) {
            Landscape(night, Modifier.fillMaxSize())
        } else {
            Crossfade(targetState = files.getOrNull(index), animationSpec = tween(1200), label = "bg",
                modifier = Modifier.fillMaxSize().clickable { if (files.size > 1) index = (index + 1) % files.size }) { f ->
                if (f != null) BgImage(f)
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.4f)))))
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 18.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (isToday) "Сегодня" else selected.weekdayFull(),
                        fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clickable { onSelect(LocalDate.now()) },
                    )
                    Text(selected.dayMonth(), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.7f))
                }
                IconButton(onClick = { UiState.nzt.value = "nzt" }) { Icon(Icons.Outlined.Bolt, "Режим NZT", tint = Color.White) }
                IconButton(onClick = onCalendar) { Icon(Icons.Outlined.CalendarMonth, "Календарь", tint = Color.White) }
                IconButton(onClick = onStats) { Icon(Icons.Outlined.BarChart, "Итоги", tint = Color.White) }
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Настройки", tint = Color.White) }
            }
            Spacer(Modifier.weight(1f))
            WeekStrip(selected, onSelect)
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun BgImage(f: File) {
    val bmp by produceState<Bitmap?>(null, f) { value = Backgrounds.load(f) }
    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

@Composable
fun Landscape(night: Boolean, modifier: Modifier = Modifier) {
    val sky = if (night) listOf(Color(0xFF4B3DB5), Color(0xFF9C82E6)) else listOf(Color(0xFF16A9EC), Color(0xFF86DBFB))
    val far = if (night) Color(0xFFC2B3F2) else Color(0xFFC9EEFC)
    val mid = if (night) Color(0xFF8770D3) else Color(0xFF62C0E8)
    val near = if (night) Color(0xFF3E3277) else Color(0xFF2C7FA6)
    val trees = if (night) Color(0xFF1F1940) else Color(0xFF1B5875)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(sky))
        if (night) for (i in 0 until 28) {
            drawCircle(
                Color.White.copy(alpha = if (i % 3 == 0) 0.9f else 0.5f), radius = (if (i % 4 == 0) 2.5f else 1.5f) * density / 2 * 2,
                center = Offset(((i * 137) % 400) / 400f * w, (((i * 89) % 160) + 20) * density),
            )
        }
        val moon = Offset(w * 0.58f, 200 * density)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), center = moon, radius = 60 * density), 60 * density, moon)
        drawCircle(if (night) Color(0xFFF4F1FF) else Color(0xFFFFF6C8), 32 * density, moon)
        fun ridge(points: List<Double>, height: Float, color: Color) {
            val top = h - height * density
            val p = Path().apply {
                moveTo(0f, h)
                points.forEachIndexed { i, v -> lineTo(w * i / (points.size - 1), top + height * density * v.toFloat()) }
                lineTo(w, h); close()
            }
            drawPath(p, color)
        }
        ridge(listOf(0.75, 0.45, 0.6, 0.3, 0.55, 0.25, 0.5, 0.4, 0.7), 170f, far)
        ridge(listOf(0.8, 0.5, 0.65, 0.4, 0.75, 0.45, 0.6, 0.5, 0.8), 120f, mid)
        ridge(listOf(0.6, 0.55, 0.7, 0.5, 0.65, 0.6, 0.45, 0.65, 0.55), 80f, near)
        ridge((0..40).map { i -> if (i % 2 == 0) 0.25 + ((i * 7) % 5) * 0.08 else 0.75 }, 46f, trees)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)), startY = h / 2, endY = h))
    }
}

@Composable
fun WeekStrip(selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    val days = remember { (-21L..21L).map { today.plusDays(it) } }
    val idx = days.indexOf(selected).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (idx - 3).coerceAtLeast(0))
    LaunchedEffect(selected) { if (days.contains(selected)) state.animateScrollToItem((idx - 3).coerceAtLeast(0)) }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(days) { d ->
            val on = d == selected
            Box(
                Modifier.size(48.dp, 58.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) Color.White else Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = if (on) 0f else 0.35f), RoundedCornerShape(12.dp))
                    .clickable { onSelect(d) },
            ) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.weekdayShort(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.Black else Color.White.copy(alpha = 0.85f))
                    Text("${d.dayOfMonth}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (on) Color.Black else Color.White.copy(alpha = 0.85f))
                }
                if (d == today && !on) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(4.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

// MARK: - Task row

@Composable
fun TaskRow(t: TaskItem, d: AppData, onOpen: () -> Unit, onFocus: () -> Unit) {
    val goal = d.goal(t.goalId)
    val bar = goal?.let { goalColor(it.color) } ?: subColor().copy(alpha = 0.3f)
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(18.dp)).background(cardColor())
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }).padding(14.dp),
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(bar))
            Spacer(Modifier.width(12.dp))
            TaskCheck(t.done) { Store.toggleTask(t.id) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    t.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    color = if (t.done) subColor() else primaryText(),
                )
                if (t.note.isNotEmpty()) Text(t.note, fontSize = 13.sp, color = subColor(), maxLines = 2)
                if (t.time != null || goal != null || t.remind) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        t.time?.let { IChip(it, icon = Icons.Outlined.Schedule) }
                        goal?.let { IChip("${it.emoji} ${it.title}", goalColor(it.color)) }
                        if (t.remind) Icon(Icons.Filled.Notifications, null, tint = OrangeC, modifier = Modifier.size(13.dp))
                    }
                }
                t.subtasks.forEach { s ->
                    Row(Modifier.clickable { Store.toggleSubtask(t.id, s.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (s.done) Icons.Filled.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null,
                            tint = if (s.done) RedC else subColor(), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s.title, fontSize = 15.sp, textDecoration = if (s.done) TextDecoration.LineThrough else null,
                            color = if (s.done) subColor() else primaryText())
                    }
                }
            }
            Icon(
                if (t.important) Icons.Filled.Star else Icons.Outlined.StarOutline, "Важная",
                tint = if (t.important) YellowC else subColor().copy(alpha = 0.5f),
                modifier = Modifier.size(22.dp).clickable { Store.toggleStar(t.id) },
            )
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Фокус-таймер") }, onClick = { menu = false; onFocus() })
            DropdownMenuItem(text = { Text("🎯 Главная задача дня") }, onClick = { menu = false; Store.setMainTask(t.id, t.day) })
            DropdownMenuItem(text = { Text("Не могу начать · 5 мин") }, onClick = { menu = false; UiState.focusTask.value = t.id; UiState.focusMinutes.value = 5 })
            DropdownMenuItem(text = { Text(if (t.done) "Вернуть" else "Выполнено") }, onClick = { menu = false; Store.toggleTask(t.id) })
            DropdownMenuItem(text = { Text("Удалить", color = RedC) }, onClick = { menu = false; Store.deleteTask(t.id) })
        }
    }
}

// MARK: - Task editor

@Composable
fun TaskEditor(initial: TaskItem, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val d by Store.data.collectAsState()
    val isNew = remember { Store.d.tasks.none { it.id == initial.id } }
    var title by remember { mutableStateOf(initial.title) }
    var note by remember { mutableStateOf(initial.note) }
    var done by remember { mutableStateOf(initial.done) }
    var important by remember { mutableStateOf(initial.important) }
    var day by remember { mutableStateOf(initial.day.toDate()) }
    var hasTime by remember { mutableStateOf(initial.time != null) }
    var time by remember { mutableStateOf(initial.time?.toTime() ?: LocalTime.now().plusHours(1).withMinute(0)) }
    var remind by remember { mutableStateOf(initial.remind) }
    var goalId by remember { mutableStateOf(initial.goalId) }
    val subs = remember { mutableStateListOf(*initial.subtasks.toTypedArray()) }
    var newSub by remember { mutableStateOf("") }
    var goalMenu by remember { mutableStateOf(false) }
    val text = primaryText()

    fun save() {
        if (title.isBlank()) return
        val extra = if (newSub.isNotBlank()) listOf(Subtask(title = newSub.trim())) else emptyList()
        Store.upsertTask(initial.copy(
            title = title.trim(), note = note.trim(), day = day.toString(), time = if (hasTime) time.hm() else null,
            goalId = goalId, important = important, remind = hasTime && remind, done = done,
            doneAt = if (done) (initial.doneAt ?: System.currentTimeMillis()) else null,
            subtasks = subs.filter { it.title.isNotBlank() } + extra,
        ))
        onDismiss()
    }

    IosSheet(onDismiss) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(fill(0.07f)).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Закрыть", tint = text, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.weight(1f))
            if (!isNew) IconButton(onClick = { Store.deleteTask(initial.id); onDismiss() }) { Icon(Icons.Outlined.Delete, "Удалить", tint = RedC) }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (title.isBlank()) subColor() else text)
                    .clickable(enabled = title.isNotBlank()) { save() }.padding(horizontal = 16.dp, vertical = 9.dp)
            ) { Text("Сохранить", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = bgOn(text)) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TaskCheck(done) { done = !done }
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    title, { title = it }, Modifier.weight(1f),
                    textStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = text),
                    cursorBrush = SolidColor(accent()),
                    decorationBox = { inner -> Box { if (title.isEmpty()) Text("Что нужно сделать?", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = subColor().copy(alpha = 0.6f)); inner() } },
                )
                Icon(if (important) Icons.Filled.Star else Icons.Outlined.StarOutline, "Важная",
                    tint = if (important) YellowC else subColor(), modifier = Modifier.size(26.dp).clickable { important = !important })
            }
            BasicTextField(
                note, { note = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(fill(0.05f)).padding(12.dp),
                textStyle = TextStyle(fontSize = 15.sp, color = text), cursorBrush = SolidColor(accent()),
                decorationBox = { inner -> Box { if (note.isEmpty()) Text("Заметка", fontSize = 15.sp, color = subColor().copy(alpha = 0.7f)); inner() } },
            )
            subs.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (s.done) Icons.Filled.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null,
                        tint = if (s.done) RedC else subColor(), modifier = Modifier.size(22.dp).clickable { subs[i] = s.copy(done = !s.done) })
                    Spacer(Modifier.width(10.dp))
                    BasicTextField(s.title, { subs[i] = s.copy(title = it) }, Modifier.weight(1f),
                        textStyle = TextStyle(fontSize = 16.sp, color = text), cursorBrush = SolidColor(accent()), singleLine = true)
                    Icon(Icons.Rounded.Close, "Убрать", tint = subColor(), modifier = Modifier.size(18.dp).clickable { subs.removeAt(i) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AddBox, null, tint = subColor(), modifier = Modifier.size(22.dp).clickable {
                    if (newSub.isNotBlank()) { subs.add(Subtask(title = newSub.trim())); newSub = "" }
                })
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    newSub, { v ->
                        if (v.endsWith("\n")) { if (newSub.isNotBlank()) subs.add(Subtask(title = newSub.trim())); newSub = "" } else newSub = v
                    }, Modifier.weight(1f),
                    textStyle = TextStyle(fontSize = 15.sp, color = text), cursorBrush = SolidColor(accent()),
                    decorationBox = { inner -> Box { if (newSub.isEmpty()) Text("Добавить подзадачу", fontSize = 15.sp, color = subColor()); inner() } },
                )
            }
            HorizontalDivider(color = fill(0.12f))
            EditorRow(Icons.Outlined.CalendarToday, "Дата") {
                IChip(if (day == LocalDate.now()) "Сегодня" else "${day.dayMonth()} ${day.year}", accent()) { pickDate(ctx, day) { day = it } }
            }
            EditorRow(Icons.Outlined.Schedule, "Время") { IosSwitch(hasTime, { hasTime = it }) }
            if (hasTime) {
                EditorRow(Icons.Outlined.Schedule, "Во сколько") { IChip(time.hm(), accent()) { pickTime(ctx, time) { time = it } } }
                EditorRow(Icons.Outlined.Notifications, "Напомнить") { IosSwitch(remind, { remind = it }) }
            }
            EditorRow(Icons.Outlined.Folder, "Цель") {
                Box {
                    val g = d.goal(goalId)
                    if (g != null) IChip("${g.emoji} ${g.title}", goalColor(g.color)) { goalMenu = true }
                    else IChip("Выбрать", subColor()) { goalMenu = true }
                    DropdownMenu(goalMenu, { goalMenu = false }) {
                        DropdownMenuItem(text = { Text("Без цели") }, onClick = { goalId = null; goalMenu = false })
                        d.goals.forEach { gg -> DropdownMenuItem(text = { Text("${gg.emoji} ${gg.title}") }, onClick = { goalId = gg.id; goalMenu = false }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun bgOn(c: Color): Color = if (c == Color.White) Color.Black else Color.White

@Composable
private fun EditorRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = accent(), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 17.sp, color = primaryText(), modifier = Modifier.weight(1f))
        trailing()
    }
}

// MARK: - Focus timer

@Composable
fun FocusView(task: TaskItem, minutes: Int = 25, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val goal = Store.d.goal(task.goalId)
    val isTask = Store.d.tasks.any { it.id == task.id }
    var total by remember { mutableIntStateOf(minutes * 60) }
    var left by remember { mutableIntStateOf(minutes * 60) }
    var running by remember { mutableStateOf(false) }
    var endAt by remember { mutableLongStateOf(0L) }
    var phase by remember { mutableStateOf(0.0) }
    var runStart by remember { mutableLongStateOf(0L) }
    var focused by remember { mutableLongStateOf(0L) }

    fun log() {
        if (runStart > 0) { focused += System.currentTimeMillis() - runStart; runStart = 0 }
        val m = (focused / 60000).toInt()
        if (m >= 1) Store.addFocus(m, task.title)
        focused = 0
    }

    LaunchedEffect(Unit) { while (true) { withFrameMillis { phase = it / 1000.0 } } }
    LaunchedEffect(running, endAt) {
        while (running) {
            left = ((endAt - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0)
            if (left == 0) { running = false; Notifier.cancelOne(ctx, "focus"); Dnd.off(ctx); log() }
            delay(250)
        }
    }
    fun start() {
        if (left == 0) left = total
        endAt = System.currentTimeMillis() + left * 1000L
        running = true
        runStart = System.currentTimeMillis()
        Dnd.on(ctx)
        Notifier.scheduleOne(ctx, "focus", endAt, "⏰ Фокус завершён", task.title)
    }
    fun pause() {
        if (running && runStart > 0) { focused += System.currentTimeMillis() - runStart; runStart = 0 }
        running = false; Notifier.cancelOne(ctx, "focus"); Dnd.off(ctx)
    }
    fun close() { pause(); log(); onClose() }
    fun adjust(m: Int) {
        total = (total + m * 60).coerceAtLeast(60); left = (left + m * 60).coerceAtLeast(60)
        if (running) { pause(); start() }
    }
    val progress = 1f - left.toFloat() / total.coerceAtLeast(1)

    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Canvas(Modifier.fillMaxSize()) {
                fun wave(ph: Double, amp: Float, level: Float, color: Color) {
                    val base = size.height - size.height * level.coerceIn(0f, 1f)
                    val p = Path().apply {
                        moveTo(0f, size.height)
                        var x = 0f
                        while (x <= size.width) {
                            lineTo(x, base + (sin(x / size.width * 2 * Math.PI * 1.2 + ph) * amp * density).toFloat()); x += 8f
                        }
                        lineTo(size.width, size.height); close()
                    }
                    drawPath(p, color)
                }
                wave(phase * 1.3, 14f, 0.25f + 0.6f * progress, GreenC.copy(alpha = 0.55f))
                wave(phase * 0.9 + 1, 18f, 0.22f + 0.6f * progress, GreenC)
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f)).clickable { close() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = Color.White)
                    }
                    Text(if (Dnd.active) "Фокус · не беспокоить" else "Фокус-таймер", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    Spacer(Modifier.size(40.dp))
                }
                Spacer(Modifier.weight(1f))
                goal?.let {
                    Text("${it.emoji} ${it.title}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 5.dp))
                    Spacer(Modifier.height(18.dp))
                }
                Text(task.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 30.dp))
                Text("%02d:%02d".format(left / 60, left % 60), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp), modifier = Modifier.padding(top = 10.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "−5", tint = Color.White, modifier = Modifier.size(34.dp).clickable { adjust(-5) })
                    Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White).clickable { if (running) pause() else start() }, contentAlignment = Alignment.Center) {
                        Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(36.dp))
                    }
                    Icon(Icons.Filled.SkipNext, "+5", tint = Color.White, modifier = Modifier.size(34.dp).clickable { adjust(5) })
                }
                Text("−5 / +5 минут", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.padding(bottom = 30.dp).clip(RoundedCornerShape(50)).background(Color.White)
                        .clickable { pause(); if (isTask && !task.done) Store.toggleTask(task.id); close() }.padding(horizontal = 26.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = Color.Black)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isTask) "Задача выполнена" else "Завершить блок", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// MARK: - Stats («Итоги»)

@Composable
fun StatsView(onClose: () -> Unit) {
    val d by Store.data.collectAsState()
    var period by remember { mutableIntStateOf(1) }
    var anchor by remember { mutableStateOf(LocalDate.now()) }

    fun range(a: LocalDate): Pair<LocalDate, LocalDate> = when (period) {
        0 -> a.weekStart().let { it to it.plusDays(7) }
        1 -> a.withDayOfMonth(1).let { it to it.plusMonths(1) }
        else -> a.withDayOfYear(1).let { it to it.plusYears(1) }
    }
    fun shift(a: LocalDate, n: Long) = when (period) { 0 -> a.plusWeeks(n); 1 -> a.plusMonths(n); else -> a.plusYears(n) }
    fun doneDay(t: TaskItem): LocalDate = t.doneAt?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() } ?: t.day.toDate()
    val (s, e) = range(anchor)
    val (ps, pe) = range(shift(anchor, -1))
    val done = d.tasks.filter { it.done && doneDay(it).let { x -> !x.isBefore(s) && x.isBefore(e) } }
    val prevDone = d.tasks.count { it.done && doneDay(it).let { x -> !x.isBefore(ps) && x.isBefore(pe) } }
    val change = if (prevDone == 0) null else ((done.size - prevDone) * 100.0 / prevDone).toInt()
    val buckets: List<Pair<String, (LocalDate) -> Boolean>> = if (period == 2) (0 until 12).map { m ->
        val ms = s.plusMonths(m.toLong()); ms.format(java.time.format.DateTimeFormatter.ofPattern("LLL", RU)).capFirst().take(3) to { x: LocalDate -> x.year == ms.year && x.month == ms.month }
    } else generateSequence(s) { it.plusDays(1) }.takeWhile { it.isBefore(e) }.map { day ->
        (if (period == 0) day.weekdayShort() else "${day.dayOfMonth}") to { x: LocalDate -> x == day }
    }.toList()
    val byGoal = done.groupBy { it.goalId }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
    val title = when (period) {
        0 -> "${s.dayOfMonth}–${e.minusDays(1).dayMonth()}"
        1 -> s.monthYear()
        else -> "${s.year}"
    }

    IosSheet(onClose) {
        SheetBar("Итоги", onCancel = onClose, onDone = onClose, cancel = "")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Segmented(listOf("Неделя", "Месяц", "Год"), period, { period = it; anchor = LocalDate.now() }, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { anchor = shift(anchor, -1) }) { Icon(Icons.Rounded.ChevronLeft, null, tint = primaryText()) }
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = accent(), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                IconButton(onClick = { anchor = shift(anchor, 1) }) { Icon(Icons.Rounded.ChevronRight, null, tint = primaryText()) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("✅ Выполнено", "${done.size}", primaryText(), Modifier.weight(1f))
                StatTile("⭐ Важных", "${done.count { it.important }}", primaryText(), Modifier.weight(1f))
            }
            Column(Modifier.fillMaxWidth().card(16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallCaps("ВЫПОЛНЕННЫЕ ЗАДАЧИ")
                val stacks = buckets.map { (_, f) -> done.filter { f(doneDay(it)) }.groupBy { it.goalId }.mapValues { it.value.size } }
                val max = (stacks.maxOfOrNull { it.values.sum() } ?: 0).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(170.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    stacks.forEach { st ->
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                            st.forEach { (gid, c) ->
                                Box(Modifier.fillMaxWidth().fillMaxHeight(c.toFloat() / max)
                                    .clip(RoundedCornerShape(3.dp)).background(d.goal(gid)?.let { goalColor(it.color) } ?: Color.Gray.copy(alpha = 0.5f)))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    buckets.forEachIndexed { i, (label, _) ->
                        val show = period != 1 || i % 5 == 0
                        Text(if (show) label else "", fontSize = 9.sp, color = subColor(), textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("К прошлому периоду", change?.let { (if (it >= 0) "▲ " else "▼ ") + "${kotlin.math.abs(it)}%" } ?: "—",
                        if ((change ?: 0) >= 0) GreenC else RedC, Modifier.weight(1f))
                    StatTile("Привычек сегодня", "${d.habits.count { it.isDone() }}/${d.habits.size}", accent(), Modifier.weight(1f))
                }
            }
            Column(Modifier.fillMaxWidth().card(16)) {
                SmallCaps("ПО ЦЕЛЯМ", Modifier.padding(bottom = 6.dp))
                if (byGoal.isEmpty()) Text("Пока ничего не выполнено", fontSize = 15.sp, color = subColor(), modifier = Modifier.padding(vertical = 8.dp))
                byGoal.forEach { (gid, c) ->
                    val g = d.goal(gid)
                    Row(Modifier.padding(vertical = 10.dp)) {
                        Text(g?.let { "${it.title} ${it.emoji}" } ?: "Без цели", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = primaryText(), modifier = Modifier.weight(1f))
                        Text("$c", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = g?.let { goalColor(it.color) } ?: subColor())
                    }
                    HorizontalDivider(color = fill(0.1f))
                }
            }
        }
    }
}

// MARK: - Calendar

@Composable
fun CalendarDialog(selected: LocalDate, d: AppData, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    var yearMode by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    var year by remember { mutableIntStateOf(selected.year) }
    val taskDays = remember(d.tasks) { d.tasks.groupingBy { it.day }.eachCount() }

    IosSheet(onDismiss) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Закрыть", tint = primaryText()) }
                Segmented(listOf("Месяц", "Все месяцы"), if (yearMode) 1 else 0, { yearMode = it == 1; year = month.year }, Modifier.weight(1f))
                TextButton(onClick = { onPick(LocalDate.now()) }) { Text("Сегодня", color = accent()) }
            }
            VSpace(8)
            if (!yearMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Rounded.ChevronLeft, null, tint = primaryText()) }
                    Text(month.atDay(1).monthYear(), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = primaryText(), modifier = Modifier.weight(1f))
                    IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Rounded.ChevronRight, null, tint = primaryText()) }
                }
                Box(Modifier.card(8)) { MonthGrid(month, selected, taskDays, big = true, onPick = onPick) }
                val list = d.tasks.filter { it.day.startsWith(month.toString()) }.sortedWith(compareBy<TaskItem>({ it.day }, { it.time ?: "" }))
                SmallCaps("ЗАДАЧИ МЕСЯЦА: ${list.size}", Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp))
                LazyColumn {
                    items(list, key = { it.id }) { t ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(t.day.toDate()) }.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(t.day.toDate().dayMonth(), color = subColor(), fontSize = 13.sp, modifier = Modifier.width(90.dp))
                            Text((d.goal(t.goalId)?.emoji?.plus(" ") ?: "") + t.title, fontSize = 15.sp, color = primaryText(),
                                textDecoration = if (t.done) TextDecoration.LineThrough else null, maxLines = 1)
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { year-- }) { Icon(Icons.Rounded.ChevronLeft, null, tint = primaryText()) }
                    Text("$year", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = primaryText(), modifier = Modifier.weight(1f))
                    IconButton(onClick = { year++ }) { Icon(Icons.Rounded.ChevronRight, null, tint = primaryText()) }
                }
                Column(Modifier.fillMaxSize().padding(bottom = 8.dp)) {
                    for (r in 0 until 4) {
                        Row(Modifier.weight(1f).fillMaxWidth()) {
                            for (c in 0 until 3) {
                                val ym = YearMonth.of(year, r * 3 + c + 1)
                                Column(
                                    Modifier.weight(1f).fillMaxSize().padding(3.dp).clip(RoundedCornerShape(12.dp))
                                        .background(cardColor()).clickable { month = ym; yearMode = false }.padding(5.dp)
                                ) {
                                    Text(ym.atDay(1).monthName(), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                        color = if (ym == YearMonth.now()) accent() else primaryText())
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

@Composable
fun MonthGrid(ym: YearMonth, selected: LocalDate, taskDays: Map<String, Int>, big: Boolean, onPick: ((LocalDate) -> Unit)?) {
    val first = ym.atDay(1)
    val offset = first.dayOfWeek.value - 1
    val days = ym.lengthOfMonth()
    val rows = (offset + days + 6) / 7
    val today = LocalDate.now()
    val ac = accent()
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
                                        .background(when { isSel -> ac; isToday -> ac.copy(alpha = 0.18f); else -> Color.Transparent })
                                        .clickable { onPick?.invoke(date) },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                ) {
                                    Text("$n", fontSize = 16.sp, fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSel) Color.White else primaryText())
                                    if (count > 0) Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) Color.White else ac))
                                }
                            } else {
                                Box(Modifier.size(15.dp).clip(CircleShape).background(if (isToday) ac else Color.Transparent), contentAlignment = Alignment.Center) {
                                    Text("$n", fontSize = 8.sp, lineHeight = 9.sp,
                                        fontWeight = if (count > 0 || isToday) FontWeight.Bold else FontWeight.Normal,
                                        color = when { isToday -> Color.White; count > 0 -> ac; else -> primaryText() })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
