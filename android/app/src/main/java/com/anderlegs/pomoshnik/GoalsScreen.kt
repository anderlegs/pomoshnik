@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.anderlegs.pomoshnik

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun GoalsScreen() {
    val d by Store.data.collectAsState()
    var editGoal by remember { mutableStateOf<Goal?>(null) }
    var openGoal by rememberSaveable { mutableStateOf<String?>(null) }

    val open = openGoal?.let { id -> d.goals.firstOrNull { it.id == id } }
    if (open != null) {
        BackHandler { openGoal = null }
        GoalDetail(open, d, onBack = { openGoal = null }, onEdit = { editGoal = open })
    } else {
        Column(Modifier.fillMaxSize()) {
            LargeTitle("Цели") {
                IconButton(onClick = { editGoal = Goal(title = "", color = d.goals.size) }) { Icon(Icons.Rounded.Add, "Добавить", tint = accent()) }
            }
            if (d.goals.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(30.dp).padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("🎯", fontSize = 60.sp)
                    Text("Запиши цели на жизнь", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = primaryText())
                    Text("Работа, здоровье, деньги, семья… Привязывай к ним задачи и следи за прогрессом.",
                        fontSize = 15.sp, color = subColor(), textAlign = TextAlign.Center)
                    Box(Modifier.clip(RoundedCornerShape(50)).background(accent()).clickable { Store.addSampleGoals() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Text("Добавить базовые цели", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { editGoal = Goal(title = "") }) { Text("Создать свою", color = accent(), fontSize = 15.sp) }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(d.goals.chunked(2)) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            row.forEach { g ->
                                GoalTile(g, d, Modifier.weight(1f), onOpen = { openGoal = g.id }, onEdit = { editGoal = g })
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    editGoal?.let { GoalEditor(it) { editGoal = null } }
}

@Composable
private fun GoalTile(g: Goal, d: AppData, modifier: Modifier, onOpen: () -> Unit, onEdit: () -> Unit) {
    val all = d.tasks.filter { it.goalId == g.id }
    val done = all.count { it.done }
    val c = goalColor(g.color)
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(c.copy(alpha = 0.85f), c)))
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${g.title} ${g.emoji}", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(if (all.isEmpty()) "Нет задач" else "$done/${all.size} задач", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                if (all.isNotEmpty()) {
                    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                        Box(Modifier.fillMaxWidth(done.toFloat() / all.size).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
                    }
                }
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Изменить") }, onClick = { menu = false; onEdit() })
            DropdownMenuItem(text = { Text("Удалить", color = RedC) }, onClick = { menu = false; Store.deleteGoal(g.id) })
        }
    }
}

@Composable
private fun GoalDetail(goal: Goal, d: AppData, onBack: () -> Unit, onEdit: () -> Unit) {
    var editing by remember { mutableStateOf<TaskItem?>(null) }
    var focus by remember { mutableStateOf<TaskItem?>(null) }
    val tasks = d.tasks.filter { it.goalId == goal.id }.sortedWith(compareBy<TaskItem>({ it.done }, { it.day }))
    val done = tasks.count { it.done }
    val c = goalColor(goal.color)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clickable(onClick = onBack).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ChevronLeft, null, tint = accent(), modifier = Modifier.size(28.dp))
                Text("Цели", color = accent(), fontSize = 17.sp)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onEdit) { Text("Изменить", color = accent(), fontSize = 17.sp) }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
            item {
                Column(
                    Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(Brush.verticalGradient(listOf(c.copy(alpha = 0.85f), c))).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("${goal.emoji} ${goal.title}", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    goal.deadline?.let { Text("Срок: ${it.toDate().dayMonth()}", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp) }
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                        Box(Modifier.fillMaxWidth(if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
                    }
                    Text("Выполнено $done из ${tasks.size}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(accent().copy(alpha = 0.15f))
                        .clickable { editing = TaskItem(title = "", goalId = goal.id) }.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Add, null, tint = accent(), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                        Text("Задача", color = accent(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(accent())
                        .clickable { ChatEngine.ask("Помоги достичь цели «${goal.title}». Разбей её на конкретные шаги и добавь задачи на ближайшую неделю (с привязкой к цели «${goal.title}»).") }
                        .padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                        Text("План от ИИ", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                VSpace(6)
            }
            if (tasks.isEmpty()) item { Box(Modifier.padding(16.dp)) { EmptyCard("Пока нет задач для этой цели") } }
            items(tasks, key = { it.id }) { t -> TaskRow(t, d, onOpen = { editing = t }, onFocus = { focus = t }) }
        }
    }
    editing?.let { TaskEditor(it) { editing = null } }
    focus?.let { FocusView(it) { focus = null } }
}

private val goalEmojis = listOf("🎯", "💼", "💪", "🏃", "📚", "💰", "🏠", "🏡", "❤️", "🙋", "🎾", "✈️", "🧘", "🎨", "🚗", "🧠", "⛏️", "👨‍👩‍👧")

@Composable
fun GoalEditor(initial: Goal, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = remember { Store.d.goals.none { it.id == initial.id } }
    var title by remember { mutableStateOf(initial.title) }
    var emoji by remember { mutableStateOf(initial.emoji) }
    var color by remember { mutableStateOf(initial.color) }
    var hasDeadline by remember { mutableStateOf(initial.deadline != null) }
    var deadline by remember { mutableStateOf(initial.deadline?.toDate() ?: LocalDate.now().plusDays(30)) }
    val text = primaryText()

    IosSheet(onDismiss) {
        SheetBar(if (title.isBlank()) "Новая цель" else title, onCancel = onDismiss, doneEnabled = title.isNotBlank(), onDone = {
            Store.upsertGoal(initial.copy(title = title.trim(), emoji = emoji, color = color, deadline = if (hasDeadline) deadline.toString() else null))
            onDismiss()
        })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 30.dp)) {
            FormSection {
                FormRow { FormField(title, { title = it }, "Название цели") }
                FormDivider()
                FormRow { FormField(emoji, { v -> if (v.isNotBlank()) emoji = v.trim().let { if (it.length > 4) it.substring(it.length - 2) else it } }, "Эмодзи") }
            }
            FormSection("Значок") {
                FlowRow(Modifier.padding(8.dp)) {
                    goalEmojis.forEach { e ->
                        Box(Modifier.padding(3.dp).size(42.dp).clip(CircleShape).background(if (e == emoji) accent().copy(alpha = 0.25f) else fill(0.05f))
                            .clickable { emoji = e }, contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                    }
                }
            }
            FormSection("Цвет") {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Palette.goals.indices.forEach { i ->
                        Box(Modifier.size(30.dp).clip(CircleShape).background(goalColor(i))
                            .then(if (color == i) Modifier.border(3.dp, text, CircleShape) else Modifier).clickable { color = i })
                    }
                }
            }
            FormSection {
                FormRow { Text("Срок", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f)); IosSwitch(hasDeadline, { hasDeadline = it }) }
                if (hasDeadline) {
                    FormDivider()
                    FormRow(onClick = { pickDate(ctx, deadline) { deadline = it } }) {
                        Text("Дата", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f))
                        IChip("${deadline.dayMonth()} ${deadline.year}", accent())
                    }
                }
            }
            if (!isNew) FormSection {
                FormRow(onClick = { Store.deleteGoal(initial.id); onDismiss() }) { Text("Удалить цель", color = RedC, fontSize = 17.sp) }
            }
        }
    }
}

@Composable
fun FormField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    BasicTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = singleLine,
        textStyle = TextStyle(fontSize = 17.sp, color = primaryText()), cursorBrush = SolidColor(accent()),
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(placeholder, fontSize = 17.sp, color = subColor().copy(alpha = 0.7f)); inner() } },
    )
}
