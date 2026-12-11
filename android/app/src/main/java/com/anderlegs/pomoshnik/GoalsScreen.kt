@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.anderlegs.pomoshnik

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import java.time.temporal.ChronoUnit

@Composable
fun GoalsScreen() {
    val d by Store.data.collectAsState()
    var editGoal by remember { mutableStateOf<Goal?>(null) }
    var openGoal by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
        item {
            SectionTitle("Цели на жизнь") {
                IconButton(onClick = { editGoal = Goal(title = "", color = d.goals.size) }) {
                    Icon(Icons.Default.Add, "Добавить", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (d.goals.isEmpty()) item { EmptyCard("🎯", "Добавь первую цель — например «Здоровье» или «Работа»") }
        items(d.goals, key = { it.id }) { g ->
            val all = d.tasks.filter { it.goalId == g.id }
            val done = all.count { it.done }
            val color = Color(Palette.goal(g.color))
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(cardColor()).clickable { openGoal = g.id }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(50.dp).clip(CircleShape).background(color.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Text(g.emoji, fontSize = 26.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$done из ${all.size} задач" + (g.deadline?.let { " · до ${it.toDate().dayMonth()}" } ?: ""),
                        fontSize = 13.sp, color = subColor(),
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { if (all.isEmpty()) 0f else done.toFloat() / all.size },
                        color = color, trackColor = color.copy(alpha = 0.15f),
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
    }

    openGoal?.let { id ->
        d.goals.firstOrNull { it.id == id }?.let { g ->
            GoalSheet(g, d, onEdit = { openGoal = null; editGoal = g }) { openGoal = null }
        } ?: run { openGoal = null }
    }
    editGoal?.let { GoalEditor(it) { editGoal = null } }
}

@Composable
private fun GoalSheet(g: Goal, d: AppData, onEdit: () -> Unit, onDismiss: () -> Unit) {
    var newTask by remember { mutableStateOf<TaskItem?>(null) }
    val color = Color(Palette.goal(g.color))
    val tasks = d.tasks.filter { it.goalId == g.id }.sortedWith(compareBy<TaskItem>({ it.done }, { it.day }, { it.time ?: "" }))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${g.emoji} ${g.title}", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Изменить") }
            }
            g.deadline?.let {
                val left = ChronoUnit.DAYS.between(LocalDate.now(), it.toDate())
                Text("Срок: ${it.toDate().dayMonth()} ${it.toDate().year}" + if (left >= 0) " · осталось $left дн." else " · срок прошёл", color = subColor())
            }
            Spacer(Modifier.height(10.dp))
            if (tasks.isEmpty()) Text("Пока нет задач по этой цели", color = subColor(), modifier = Modifier.padding(vertical = 10.dp))
            tasks.forEach { t ->
                Row(
                    Modifier.padding(vertical = 3.dp).fillMaxWidth().card(12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckCircle(t.done, color, 24) { Store.toggleTask(t.id) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, fontSize = 15.sp)
                        Text(t.day.toDate().dayMonth() + (t.time?.let { " · $it" } ?: ""), fontSize = 12.sp, color = subColor())
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { newTask = TaskItem(title = "", goalId = g.id) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            ) { Text("Добавить задачу к цели") }
        }
    }
    newTask?.let { TaskEditor(it) { newTask = null } }
}

private val goalEmojis = listOf("🎯", "💼", "💪", "🏃", "📚", "💰", "🏠", "❤️", "👨‍👩‍👧", "✈️", "🧘", "🎨", "🚗", "🧠", "🍎", "⛏️")

@Composable
fun GoalEditor(initial: Goal, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = Store.d.goals.none { it.id == initial.id }
    var title by remember { mutableStateOf(initial.title) }
    var emoji by remember { mutableStateOf(initial.emoji) }
    var color by remember { mutableStateOf(initial.color) }
    var deadline by remember { mutableStateOf(initial.deadline) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "Новая цель" else "Цель", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!isNew) IconButton(onClick = { Store.deleteGoal(initial.id); onDismiss() }) {
                    Icon(Icons.Default.Delete, "Удалить", tint = Color(Palette.red))
                }
            }
            OutlinedTextField(title, { title = it }, label = { Text("Название") }, modifier = Modifier.fillMaxWidth())
            Text("Значок", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            FlowRow {
                goalEmojis.forEach { e ->
                    Box(
                        Modifier.padding(3.dp).size(44.dp).clip(CircleShape)
                            .background(if (e == emoji) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else cardColor())
                            .clickable { emoji = e },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 22.sp) }
                }
            }
            OutlinedTextField(emoji, { if (it.isNotBlank()) emoji = it.trim().take(8) }, label = { Text("Свой смайлик") },
                singleLine = true, modifier = Modifier.padding(top = 4.dp).width(160.dp))
            Text("Цвет", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.padding(vertical = 6.dp)) {
                Palette.goals.indices.forEach { i ->
                    Box(
                        Modifier.padding(3.dp).size(34.dp).clip(CircleShape).background(Color(Palette.goals[i]))
                            .then(if (color == i) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier)
                            .clickable { color = i }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { pickDate(ctx, deadline?.toDate() ?: LocalDate.now().plusMonths(3)) { deadline = it.toString() } }) {
                    Text("🏁 " + (deadline?.let { "Срок: ${it.toDate().dayMonth()} ${it.toDate().year}" } ?: "Указать срок"))
                }
                if (deadline != null) IconButton(onClick = { deadline = null }) { Icon(Icons.Default.Close, null, tint = subColor()) }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    Store.upsertGoal(initial.copy(title = title.trim(), emoji = emoji, color = color, deadline = deadline)); onDismiss()
                },
                enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
            ) { Text(if (isNew) "Добавить" else "Сохранить", fontSize = 16.sp) }
        }
    }
}
