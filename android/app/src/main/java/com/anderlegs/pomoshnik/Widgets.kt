package com.anderlegs.pomoshnik

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import androidx.glance.color.ColorProvider as DayNight

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    fun refresh(ctx: Context) {
        val c = ctx.applicationContext
        scope.launch {
            runCatching { TodayWidget().updateAll(c) }
            runCatching { MoneyWidget().updateAll(c) }
            runCatching { MoodWidget().updateAll(c) }
        }
    }
}

private val idKey = ActionParameters.Key<String>("id")
private val tabKey = ActionParameters.Key<Int>("tab")
private val wBg = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF1C1C1E))
private val wText = DayNight(day = Color(0xFF000000), night = Color(0xFFFFFFFF))
private val wSub = DayNight(day = Color(0xFF8E8E93), night = Color(0xFF8E8E93))
private val wRing = DayNight(day = Color(0xFFC7C7CC), night = Color(0xFF636366))

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context); parameters[idKey]?.let { Store.toggleTask(it) }
    }
}

class TapHabitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context); parameters[idKey]?.let { Store.tapHabit(it) }
    }
}

@Composable
private fun WCheck(done: Boolean, accent: Color, size: Int) {
    if (done) {
        Box(GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(ColorProvider(accent)), contentAlignment = Alignment.Center) {
            Image(ImageProvider(R.drawable.ic_w_tick), null, GlanceModifier.size((size * 0.7).toInt().dp))
        }
    } else {
        Image(ImageProvider(R.drawable.ic_w_ring), null, GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(wRing))
    }
}

@Composable
private fun WTaskRow(t: TaskItem, d: AppData, accent: Color, compact: Boolean) {
    val g = d.goal(t.goalId)
    val bar = g?.let { Color(Palette.goal(it.color)) } ?: Color(0x598E8E93)
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(idKey to t.id))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.width(3.dp).height(14.dp).cornerRadius(1.dp).background(ColorProvider(bar))) {}
        Spacer(GlanceModifier.width(6.dp))
        WCheck(t.done, accent, if (compact) 14 else 16)
        Spacer(GlanceModifier.width(6.dp))
        Text(
            (g?.emoji?.plus(" ") ?: "") + t.title, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = if (t.done) wSub else wText, fontSize = if (compact) 12.sp else 13.sp, fontWeight = FontWeight.Medium,
                textDecoration = if (t.done) TextDecoration.LineThrough else TextDecoration.None),
        )
        if (t.important) Text("★", style = TextStyle(color = ColorProvider(Color(Palette.yellow)), fontSize = 10.sp))
    }
}

@Composable
private fun WHabitRow(h: Habit, accent: Color) {
    val done = h.isDone()
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(actionRunCallback<TapHabitAction>(actionParametersOf(idKey to h.id))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.width(3.dp).height(14.dp).cornerRadius(1.dp).background(ColorProvider(Color(if (h.weekly) Palette.red else Palette.green)))) {}
        Spacer(GlanceModifier.width(6.dp))
        WCheck(done, accent, 14)
        Spacer(GlanceModifier.width(6.dp))
        Text("${h.emoji} ${h.title}" + if (h.target > 1) " ${h.count()}/${h.target}" else "", maxLines = 1,
            style = TextStyle(color = if (done) wSub else wText, fontSize = 13.sp, fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun Caps(t: String) = Text(t, style = TextStyle(color = wSub, fontSize = 10.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.padding(top = 4.dp, bottom = 2.dp))

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 250.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent {
            val d by Store.data.collectAsState()
            val accent = Color(Prefs.accentColor)
            val size = LocalSize.current
            val main = d.day(todayKey()).mainTaskId?.let { mid -> d.tasks.firstOrNull { it.id == mid } }
            val tasks = d.tasksOn(LocalDate.now()).filter { it.id != main?.id }
            val habits = d.habits.filter { !it.weekly } + d.habits.filter { it.weekly }
            val doneAll = tasks.count { it.done } + d.habits.count { it.isDone() }
            val totalAll = tasks.size + d.habits.size
            Column(GlanceModifier.fillMaxSize().background(wBg).cornerRadius(22.dp).padding(14.dp)) {
                Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp).clickable(actionStartActivity<MainActivity>(actionParametersOf(tabKey to 1))),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Сегодня", style = TextStyle(color = wText, fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                    WCheck(true, accent, 14)
                    Spacer(GlanceModifier.width(3.dp))
                    Text("$doneAll/$totalAll", style = TextStyle(color = wText, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.width(8.dp))
                    Text("🎙", style = TextStyle(fontSize = 15.sp), modifier = GlanceModifier.clickable(actionStartActivity<VoiceActivity>()))
                }
                if (main != null) {
                    Row(
                        GlanceModifier.fillMaxWidth().cornerRadius(10.dp).background(ColorProvider(accent.copy(alpha = 0.16f))).padding(horizontal = 8.dp, vertical = 5.dp)
                            .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(idKey to main.id))),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WCheck(main.done, accent, 16)
                        Spacer(GlanceModifier.width(6.dp))
                        Text("🎯 " + main.title, maxLines = 2, modifier = GlanceModifier.defaultWeight(),
                            style = TextStyle(color = if (main.done) wSub else wText, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                textDecoration = if (main.done) TextDecoration.LineThrough else TextDecoration.None))
                    }
                    Spacer(GlanceModifier.height(4.dp))
                }
                when {
                    size.width < 200.dp -> {
                        if (tasks.isEmpty() && habits.isEmpty()) Text("Нет задач 🎉", style = TextStyle(color = wSub, fontSize = 13.sp))
                        tasks.take(4).forEach { WTaskRow(it, d, accent, true) }
                        if (tasks.size < 4) habits.take(4 - tasks.size).forEach { WHabitRow(it, accent) }
                    }
                    size.height < 200.dp -> Row(GlanceModifier.fillMaxWidth()) {
                        Column(GlanceModifier.defaultWeight()) {
                            if (tasks.isEmpty()) Text("Нет задач", style = TextStyle(color = wSub, fontSize = 13.sp))
                            tasks.take(5).forEach { WTaskRow(it, d, accent, true) }
                        }
                        Spacer(GlanceModifier.width(12.dp))
                        Column(GlanceModifier.defaultWeight()) {
                            if (habits.isEmpty()) Text("Нет привычек", style = TextStyle(color = wSub, fontSize = 13.sp))
                            habits.take(5).forEach { WHabitRow(it, accent) }
                        }
                    }
                    else -> Column(GlanceModifier.fillMaxWidth()) {
                        Caps("ЗАДАЧИ")
                        if (tasks.isEmpty()) Text("Нет задач на сегодня", style = TextStyle(color = wSub, fontSize = 13.sp))
                        tasks.take(7).forEach { WTaskRow(it, d, accent, false) }
                        if (habits.isNotEmpty()) {
                            Caps("ПРИВЫЧКИ")
                            habits.take(5).forEach { WHabitRow(it, accent) }
                        }
                    }
                }
            }
        }
    }
}

class MoneyWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent {
            val d by Store.data.collectAsState()
            val accent = Color(Prefs.accentColor)
            val today = LocalDate.now()
            val (inc, out) = d.monthTotals(today)
            val bal = inc - out
            Column(GlanceModifier.fillMaxSize().background(wBg).cornerRadius(22.dp).padding(14.dp)
                .clickable(actionStartActivity<MainActivity>(actionParametersOf(tabKey to 3)))) {
                Text(today.monthYear(), style = TextStyle(color = wSub, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(4.dp))
                Text(formatMoney(bal, d.currency), maxLines = 1,
                    style = TextStyle(color = ColorProvider(if (bal >= 0) accent else Color(Palette.red)), fontSize = 22.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("↓ ", style = TextStyle(color = ColorProvider(Color(Palette.green)), fontSize = 13.sp, fontWeight = FontWeight.Bold))
                    Text(formatMoney(inc, d.currency), maxLines = 1, style = TextStyle(color = wText, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("↑ ", style = TextStyle(color = ColorProvider(Color(Palette.red)), fontSize = 13.sp, fontWeight = FontWeight.Bold))
                    Text(formatMoney(out, d.currency), maxLines = 1, style = TextStyle(color = wText, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
            }
        }
    }
}

class MoodWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent {
            val d by Store.data.collectAsState()
            val m = d.moods[LocalDate.now().toString()]
            Column(GlanceModifier.fillMaxSize().background(wBg).cornerRadius(22.dp).padding(12.dp)
                .clickable(actionStartActivity<MainActivity>(actionParametersOf(tabKey to 2))),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Text("Настроение", style = TextStyle(color = wSub, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                Text(m?.let { Moods.emoji[it] } ?: "🫥", style = TextStyle(fontSize = 44.sp))
                Text(m?.let { Moods.label[it] } ?: "Отметь в приложении", maxLines = 2,
                    style = TextStyle(color = ColorProvider(Color(Palette.orange)), fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        textAlign = androidx.glance.text.TextAlign.Center))
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
class MoneyWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MoneyWidget() }
class MoodWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MoodWidget() }
