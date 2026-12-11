package com.anderlegs.pomoshnik

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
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
            runCatching { HabitsWidget().updateAll(c) }
            runCatching { MoneyWidget().updateAll(c) }
        }
    }
}

private val idKey = ActionParameters.Key<String>("id")
private val wBg = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF1C1E24))
private val wText = DayNight(day = Color(0xFF1A1C20), night = Color(0xFFF2F3F5))
private val wSub = DayNight(day = Color(0xFF8A9099), night = Color(0xFF9AA0AA))
private val wLine = DayNight(day = Color(0xFFF1F3F6), night = Color(0xFF262932))

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context)
        parameters[idKey]?.let { Store.toggleTask(it) }
    }
}

class TapHabitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context)
        parameters[idKey]?.let { Store.tapHabit(it) }
    }
}

@Composable
private fun Check(done: Boolean, color: Color, modifier: GlanceModifier = GlanceModifier) {
    Box(
        modifier = modifier.size(22.dp).cornerRadius(11.dp)
            .background(if (done) ColorProvider(color) else DayNight(Color(0xFFE6E9EE), Color(0xFF3A3E48))),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Text("✓", style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun Header(title: String, right: String, accent: Color) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp).clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = TextStyle(color = ColorProvider(accent), fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
        Text(right, style = TextStyle(color = wSub, fontSize = 12.sp))
    }
}

class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent {
            val d by Store.data.collectAsState()
            val accent = Color(Prefs.accentColor)
            val today = LocalDate.now()
            val tasks = d.tasksOn(today)
            Column(modifier = GlanceModifier.fillMaxSize().background(wBg).cornerRadius(22.dp).padding(12.dp)) {
                Header("Сегодня, ${today.dayMonth()}", "${tasks.count { it.done }}/${tasks.size}", accent)
                if (tasks.isEmpty()) {
                    Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.Center) {
                        Text("Задач нет — отдыхай 🌿", style = TextStyle(color = wSub, fontSize = 13.sp))
                    }
                } else {
                    LazyColumn {
                        items(tasks, itemId = { it.id.hashCode().toLong() }) { t ->
                            val g = d.goal(t.goalId)
                            val color = Color(g?.let { Palette.goal(it.color) } ?: Prefs.accentColor)
                            Column {
                                Row(
                                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 5.dp)
                                        .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(idKey to t.id))),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Check(t.done, color)
                                    Spacer(GlanceModifier.width(8.dp))
                                    Text(
                                        (g?.emoji?.plus(" ") ?: "") + t.title,
                                        maxLines = 1,
                                        style = TextStyle(color = if (t.done) wSub else wText, fontSize = 14.sp),
                                        modifier = GlanceModifier.defaultWeight(),
                                    )
                                    t.time?.let { Text(it, style = TextStyle(color = wSub, fontSize = 12.sp)) }
                                }
                                Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(wLine))
                            }
                        }
                    }
                }
            }
        }
    }
}

class HabitsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent {
            val d by Store.data.collectAsState()
            val accent = Color(Prefs.accentColor)
            Column(modifier = GlanceModifier.fillMaxSize().background(wBg).cornerRadius(22.dp).padding(12.dp)) {
                Header("Привычки", "${d.habits.count { it.isDone() }}/${d.habits.size}", accent)
                if (d.habits.isEmpty()) {
                    Text("Добавь привычки в приложении", style = TextStyle(color = wSub, fontSize = 13.sp))
                } else {
                    LazyColumn {
                        items(d.habits, itemId = { it.id.hashCode().toLong() }) { h ->
                            Row(
                                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 5.dp)
                                    .clickable(actionRunCallback<TapHabitAction>(actionParametersOf(idKey to h.id))),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(h.emoji, style = TextStyle(fontSize = 16.sp))
                                Spacer(GlanceModifier.width(6.dp))
                                Text(h.title, maxLines = 1, style = TextStyle(color = wText, fontSize = 14.sp), modifier = GlanceModifier.defaultWeight())
                                if (h.target > 1) Text("${h.count()}/${h.target} ", style = TextStyle(color = wSub, fontSize = 12.sp))
                                Check(h.isDone(), accent)
                            }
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
            Column(
                modifier = GlanceModifier.fillMaxSize().background(wBg).cornerRadius(22.dp).padding(12.dp)
                    .clickable(actionStartActivity<MainActivity>()),
            ) {
                Header("💰 ${today.monthName()}", "", accent)
                Text("Остаток", style = TextStyle(color = wSub, fontSize = 12.sp))
                Text(formatMoney(inc - out, d.currency), style = TextStyle(color = wText, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(6.dp))
                Text("▲ " + formatMoney(inc, d.currency), style = TextStyle(color = ColorProvider(Color(Palette.green)), fontSize = 13.sp))
                Text("▼ " + formatMoney(out, d.currency), style = TextStyle(color = ColorProvider(Color(Palette.red)), fontSize = 13.sp))
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
class HabitsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HabitsWidget() }
class MoneyWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MoneyWidget() }
