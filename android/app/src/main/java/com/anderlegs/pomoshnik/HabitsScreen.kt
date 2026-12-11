@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.anderlegs.pomoshnik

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

@Composable
fun HabitsScreen() {
    val d by Store.data.collectAsState()
    var editing by remember { mutableStateOf<Habit?>(null) }
    val accent = MaterialTheme.colorScheme.primary

    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
        item {
            SectionTitle("Привычки") {
                IconButton(onClick = { editing = Habit(title = "") }) { Icon(Icons.Default.Add, "Добавить", tint = accent) }
            }
        }
        if (d.habits.isEmpty()) item { EmptyCard("🔁", "Добавь привычку: вода, зарядка, чтение…") }
        else item {
            val done = d.habits.count { it.isDone() }
            Text("Выполнено $done из ${d.habits.size}", color = subColor(), modifier = Modifier.padding(horizontal = 18.dp))
        }
        items(d.habits, key = { it.id }) { h ->
            val done = h.isDone()
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(cardColor()).clickable { editing = h }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(h.emoji, fontSize = 28.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    val period = if (h.weekly) "в неделю" + (h.weekday?.let { " · ${weekdays[it - 1]}" } ?: "") else "в день"
                    val sub = "${h.count()}/${h.target} $period" + if (h.times.isNotEmpty()) "  ·  🔔 ${h.times.joinToString(", ")}" else ""
                    Text(sub, fontSize = 12.sp, color = subColor())
                    Row(Modifier.padding(top = 6.dp)) {
                        (6 downTo 0).forEach { back ->
                            val day = LocalDate.now().minusDays(back.toLong())
                            val ok = (h.log[day.toString()] ?: 0) > 0
                            Box(
                                Modifier.padding(end = 4.dp).size(10.dp).clip(CircleShape)
                                    .background(if (ok) accent else MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }
                    }
                }
                Box(
                    Modifier.size(46.dp).clip(CircleShape)
                        .background(if (done) accent else accent.copy(alpha = 0.12f))
                        .clickable { Store.tapHabit(h.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (done) "✓" else if (h.target > 1) "${h.count()}" else "+",
                        color = if (done) Color.White else accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item { MoodHistory(d) }
    }
    editing?.let { HabitEditor(it) { editing = null } }
}

@Composable
private fun MoodHistory(d: AppData) {
    SectionTitle("Настроение за 2 недели")
    Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().card(12)) {
        val days = (13 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { day ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val m = d.moods[day.toString()]
                    Box(Modifier.height(60.dp).width(14.dp), contentAlignment = Alignment.BottomCenter) {
                        if (m != null) Box(
                            Modifier.width(10.dp).height((12 + m * 8).dp).clip(RoundedCornerShape(5.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f + m * 0.1f))
                        )
                    }
                    Text(m?.let { Moods.emoji[it] } ?: "·", fontSize = 11.sp)
                    Text("${day.dayOfMonth}", fontSize = 9.sp, color = subColor())
                }
            }
        }
        val vals = days.mapNotNull { d.moods[it.toString()] }
        if (vals.isNotEmpty()) {
            val avg = vals.average().toInt()
            Text("В среднем: ${Moods.emoji[avg]} ${Moods.label[avg]}", fontSize = 13.sp, color = subColor(), modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private val habitEmojis = listOf("✨", "💧", "🏃", "💪", "📚", "🧘", "🥗", "😴", "🚭", "🦷", "💊", "🙏", "✍️", "🇬🇧", "🚶", "🧹")

@Composable
fun HabitEditor(initial: Habit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = Store.d.habits.none { it.id == initial.id }
    var title by remember { mutableStateOf(initial.title) }
    var emoji by remember { mutableStateOf(initial.emoji) }
    var weekly by remember { mutableStateOf(initial.weekly) }
    var target by remember { mutableIntStateOf(initial.target) }
    var weekday by remember { mutableStateOf(initial.weekday) }
    val times = remember { mutableStateListOf(*initial.times.toTypedArray()) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "Новая привычка" else "Привычка", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!isNew) IconButton(onClick = { Store.deleteHabit(initial.id); onDismiss() }) {
                    Icon(Icons.Default.Delete, "Удалить", tint = Color(Palette.red))
                }
            }
            OutlinedTextField(title, { title = it }, label = { Text("Название") }, modifier = Modifier.fillMaxWidth())
            FlowRow(Modifier.padding(top = 8.dp)) {
                habitEmojis.forEach { e ->
                    Box(
                        Modifier.padding(3.dp).size(42.dp).clip(CircleShape)
                            .background(if (e == emoji) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else cardColor())
                            .clickable { emoji = e },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 20.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
            SegmentedTwo("Каждый день", "Раз в неделю", weekly, { weekly = it }, Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().card(8), verticalAlignment = Alignment.CenterVertically) {
                Text(if (weekly) "Сколько раз в неделю" else "Сколько раз в день", Modifier.weight(1f))
                TextButton(onClick = { if (target > 1) target-- }) { Text("−", fontSize = 20.sp) }
                Text("$target", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { if (target < 50) target++ }) { Text("+", fontSize = 20.sp) }
            }
            Text("Напоминания", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            if (weekly) {
                Text("День недели для напоминания", fontSize = 13.sp, color = subColor())
                Row {
                    weekdays.forEachIndexed { i, w -> Chip(w, weekday == i + 1) { weekday = if (weekday == i + 1) null else i + 1 } }
                }
            }
            times.forEachIndexed { i, t ->
                Row(Modifier.padding(vertical = 2.dp).fillMaxWidth().card(6), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pickTime(ctx, t.toTime()) { times[i] = it.hm() } }, modifier = Modifier.weight(1f)) {
                        Text("🔔 $t", fontSize = 16.sp)
                    }
                    IconButton(onClick = { times.removeAt(i) }) { Icon(Icons.Default.Close, "Убрать", tint = subColor()) }
                }
            }
            TextButton(onClick = { pickTime(ctx, null) { if (it.hm() !in times) times.add(it.hm()) } }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Добавить время")
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    Store.upsertHabit(initial.copy(
                        title = title.trim(), emoji = emoji, weekly = weekly, target = target,
                        weekday = if (weekly) weekday else null, times = times.toList().sorted(),
                    ))
                    onDismiss()
                },
                enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
            ) { Text(if (isNew) "Добавить" else "Сохранить", fontSize = 16.sp) }
        }
    }
}
