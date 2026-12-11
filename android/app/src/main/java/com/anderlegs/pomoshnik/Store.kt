package com.anderlegs.pomoshnik

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true; isLenient = true }

object Prefs {
    lateinit var sp: SharedPreferences
    val accent = mutableIntStateOf(0)
    val bgVersion = mutableIntStateOf(0)
    val speakAll = mutableStateOf(false)
    val themeMode = mutableIntStateOf(0) // 0 = как в системе, 1 = светлая, 2 = тёмная
    val alarmMode = mutableStateOf(true)

    fun init(ctx: Context) {
        if (::sp.isInitialized) return
        sp = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        accent.intValue = sp.getInt("accent", 0).coerceIn(0, Palette.accents.lastIndex)
        speakAll.value = sp.getBoolean("speak_all", false)
        themeMode.intValue = sp.getInt("theme_mode", 0)
        alarmMode.value = sp.getBoolean("alarm_mode", true)
    }

    fun str(k: String, def: String = ""): String = sp.getString(k, def) ?: def
    fun put(k: String, v: String) = sp.edit().putString(k, v).apply()
    fun setAccent(i: Int) { accent.intValue = i; sp.edit().putInt("accent", i).apply() }
    fun setTheme(m: Int) { themeMode.intValue = m; sp.edit().putInt("theme_mode", m).apply() }
    fun setAlarmMode(v: Boolean) { alarmMode.value = v; sp.edit().putBoolean("alarm_mode", v).apply() }
    fun setSpeakAll(v: Boolean) { speakAll.value = v; sp.edit().putBoolean("speak_all", v).apply() }
    val accentColor: Long get() = Palette.accents[accent.intValue].second
}

object Store {
    private lateinit var app: Context
    private lateinit var file: File
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    val d: AppData get() = _data.value

    fun init(ctx: Context) {
        Prefs.init(ctx)
        if (::app.isInitialized) return
        app = ctx.applicationContext
        file = File(app.filesDir, "data.json")
        _data.value = load()
    }

    private fun load(): AppData = try {
        if (file.exists()) AppJson.decodeFromString(AppData.serializer(), file.readText()) else AppData()
    } catch (e: Exception) {
        AppData()
    }

    fun exportFile(): File = file

    fun importJson(text: String): Boolean = try {
        val a = AppJson.decodeFromString(AppData.serializer(), text)
        mutate { a }
        true
    } catch (e: Exception) { false }

    @Synchronized
    fun mutate(f: (AppData) -> AppData) {
        val n = f(_data.value)
        _data.value = n
        try {
            val tmp = File(file.parentFile, "data.json.tmp")
            tmp.writeText(AppJson.encodeToString(AppData.serializer(), n))
            tmp.renameTo(file)
        } catch (_: Exception) {}
        Notifier.rescheduleAll(app)
        Widgets.refresh(app)
    }

    // Tasks
    fun upsertTask(t: TaskItem) = mutate { d ->
        d.copy(tasks = if (d.tasks.any { it.id == t.id }) d.tasks.map { if (it.id == t.id) t else it } else d.tasks + t)
    }
    fun deleteTask(id: String) = mutate { d -> d.copy(tasks = d.tasks.filter { it.id != id }) }
    fun toggleTask(id: String) = mutate { d ->
        d.copy(tasks = d.tasks.map { if (it.id == id) it.copy(done = !it.done, doneAt = if (!it.done) System.currentTimeMillis() else null) else it })
    }
    fun toggleStar(id: String) = mutate { d -> d.copy(tasks = d.tasks.map { if (it.id == id) it.copy(important = !it.important) else it }) }
    fun addSampleGoals() = mutate { d ->
        val s = listOf("Работа" to "💼", "Личное" to "🙋", "Здоровье" to "🎾", "Деньги" to "💰", "Обучение" to "📚", "Семья" to "🏡")
        d.copy(goals = d.goals + s.mapIndexed { i, (t, e) -> Goal(title = t, emoji = e, color = i) })
    }
    fun toggleSubtask(taskId: String, subId: String) = mutate { d ->
        d.copy(tasks = d.tasks.map { t ->
            if (t.id != taskId) t else t.copy(subtasks = t.subtasks.map { if (it.id == subId) it.copy(done = !it.done) else it })
        })
    }

    // Goals
    fun upsertGoal(g: Goal) = mutate { d ->
        d.copy(goals = if (d.goals.any { it.id == g.id }) d.goals.map { if (it.id == g.id) g else it } else d.goals + g)
    }
    fun deleteGoal(id: String) = mutate { d ->
        d.copy(goals = d.goals.filter { it.id != id }, tasks = d.tasks.map { if (it.goalId == id) it.copy(goalId = null) else it })
    }

    // Habits
    fun upsertHabit(h: Habit) = mutate { d ->
        d.copy(habits = if (d.habits.any { it.id == h.id }) d.habits.map { if (it.id == h.id) h else it } else d.habits + h)
    }
    fun deleteHabit(id: String) = mutate { d -> d.copy(habits = d.habits.filter { it.id != id }) }
    fun tapHabit(id: String) = mutate { d -> d.copy(habits = d.habits.map { if (it.id == id) it.tapped() else it }) }

    // Mood / money / profile
    fun setMood(day: String, v: Int?) = mutate { d -> d.copy(moods = if (v == null) d.moods - day else d.moods + (day to v)) }
    fun addTx(t: Tx) = mutate { d -> d.copy(txs = d.txs + t) }
    fun deleteTx(id: String) = mutate { d -> d.copy(txs = d.txs.filter { it.id != id }) }

    // AI actions
    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull

    fun apply(a: JsonObject): String {
        val title = a.s("title") ?: ""
        return when (a.s("type")) {
            "task" -> {
                val day = a.s("date")?.let { runCatching { java.time.LocalDate.parse(it).toString() }.getOrNull() } ?: todayKey()
                val time = a.s("time")?.toTime()?.hm()
                val goal = a.s("goal")?.let { n -> d.goals.firstOrNull { it.title.equals(n, true) } }
                val subs = runCatching { a["subtasks"]!!.jsonArray.map { Subtask(title = it.jsonPrimitive.content) } }.getOrElse { emptyList() }
                upsertTask(
                    TaskItem(
                        title = title, note = a.s("note") ?: "", day = day, time = time, goalId = goal?.id,
                        important = (a["important"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        remind = time != null && ((a["remind"] as? JsonPrimitive)?.booleanOrNull ?: true),
                        subtasks = subs,
                    )
                )
                "Задача добавлена"
            }
            "goal" -> { upsertGoal(Goal(title = title, emoji = a.s("emoji") ?: "🎯", color = d.goals.size)); "Цель добавлена" }
            "habit" -> {
                val target = (a["target"] as? JsonPrimitive)?.intOrNull ?: 1
                upsertHabit(Habit(title = title, emoji = a.s("emoji") ?: "✨",
                    weekly = (a["weekly"] as? JsonPrimitive)?.booleanOrNull ?: false, target = target.coerceAtLeast(1)))
                "Привычка добавлена"
            }
            "tx" -> {
                val amount = (a["amount"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                addTx(Tx(income = a.s("kind") == "in", amount = amount, category = a.s("category") ?: "Другое", note = a.s("note") ?: ""))
                "Записано"
            }
            else -> "Неизвестное действие"
        }
    }
}
