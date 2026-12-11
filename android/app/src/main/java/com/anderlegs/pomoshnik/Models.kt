package com.anderlegs.pomoshnik

import kotlinx.serialization.Serializable
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

val RU: Locale = Locale("ru", "RU")

fun newId(): String = UUID.randomUUID().toString()
fun todayKey(): String = LocalDate.now().toString()
fun String.toDate(): LocalDate = runCatching { LocalDate.parse(this) }.getOrElse { LocalDate.now() }
fun String.toTime(): LocalTime? = runCatching { LocalTime.parse(this) }.getOrNull()
fun LocalTime.hm(): String = format(DateTimeFormatter.ofPattern("HH:mm"))
fun String.capFirst(): String = replaceFirstChar { it.titlecase(RU) }

fun LocalDate.dayMonth(): String = format(DateTimeFormatter.ofPattern("d MMMM", RU))
fun LocalDate.weekdayFull(): String = dayOfWeek.getDisplayName(TextStyle.FULL, RU).capFirst()
fun LocalDate.weekdayShort(): String = dayOfWeek.getDisplayName(TextStyle.SHORT, RU).capFirst()
fun LocalDate.monthYear(): String = format(DateTimeFormatter.ofPattern("LLLL yyyy", RU)).capFirst()
fun LocalDate.monthName(): String = format(DateTimeFormatter.ofPattern("LLLL", RU)).capFirst()
fun LocalDate.weekStart(): LocalDate = with(DayOfWeek.MONDAY)

fun formatMoney(v: Double, currency: String): String {
    val sym = DecimalFormatSymbols(RU).apply { groupingSeparator = ' ' }
    val f = DecimalFormat(if (v % 1.0 == 0.0) "#,##0" else "#,##0.00", sym)
    return f.format(v) + " " + currency
}

@Serializable
data class Subtask(val id: String = newId(), val title: String, val done: Boolean = false)

@Serializable
data class TaskItem(
    val id: String = newId(),
    val title: String,
    val note: String = "",
    val day: String = todayKey(),
    val time: String? = null,
    val goalId: String? = null,
    val important: Boolean = false,
    val remind: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val subtasks: List<Subtask> = emptyList(),
)

@Serializable
data class Goal(
    val id: String = newId(),
    val title: String,
    val emoji: String = "🎯",
    val color: Int = 0,
    val deadline: String? = null,
)

@Serializable
data class Habit(
    val id: String = newId(),
    val title: String,
    val emoji: String = "✨",
    val weekly: Boolean = false,
    val target: Int = 1,
    val log: Map<String, Int> = emptyMap(),
    val times: List<String> = emptyList(),
    val weekday: Int? = null, // 1 = Пн … 7 = Вс (для еженедельных)
) {
    fun periodDays(date: LocalDate): List<LocalDate> =
        if (!weekly) listOf(date) else date.weekStart().let { s -> (0L..6L).map { s.plusDays(it) } }

    fun count(date: LocalDate = LocalDate.now()): Int = periodDays(date).sumOf { log[it.toString()] ?: 0 }
    fun isDone(date: LocalDate = LocalDate.now()): Boolean = count(date) >= target

    fun tapped(date: LocalDate = LocalDate.now()): Habit =
        if (isDone(date)) copy(log = log - periodDays(date).map { it.toString() }.toSet())
        else copy(log = log + (date.toString() to (log[date.toString()] ?: 0) + 1))
}

@Serializable
data class Tx(
    val id: String = newId(),
    val income: Boolean,
    val amount: Double,
    val category: String,
    val note: String = "",
    val date: String = todayKey(),
)

@Serializable
data class ChatMessage(
    val id: String = newId(),
    val role: String,
    val content: String,
    val applied: List<Int> = emptyList(),
)

@Serializable
data class AppData(
    val tasks: List<TaskItem> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val moods: Map<String, Int> = emptyMap(),
    val txs: List<Tx> = emptyList(),
    val chat: List<ChatMessage> = emptyList(),
    val name: String = "",
    val currency: String = "сом",
    // NZT
    val nzt: NztSettings = NztSettings(),
    val protocol: List<ProtocolItem> = emptyList(),
    val days: Map<String, DayNote> = emptyMap(),
    val focus: List<FocusSession> = emptyList(),
    val sleep: Map<String, SleepLog> = emptyMap(),
    val ideas: List<Idea> = emptyList(),
    val wins: List<Win> = emptyList(),
    val energy: Map<String, Map<String, Int>> = emptyMap(), // day -> hour -> 1..5
) {
    fun day(k: String): DayNote = days[k] ?: DayNote()
    fun focusMinutes(day: LocalDate): Int = focus.filter { it.day == day.toString() }.sumOf { it.minutes }

    fun goal(id: String?): Goal? = id?.let { g -> goals.firstOrNull { it.id == g } }

    fun tasksOn(day: LocalDate): List<TaskItem> {
        val k = day.toString()
        return tasks.filter { it.day == k }.sortedWith(
            compareBy<TaskItem>({ it.time == null }, { it.time ?: "" }, { !it.important }, { it.title })
        )
    }

    fun monthTxs(month: LocalDate): List<Tx> {
        val p = month.toString().take(7)
        return txs.filter { it.date.startsWith(p) }
    }

    fun monthTotals(month: LocalDate): Pair<Double, Double> {
        val l = monthTxs(month)
        return l.filter { it.income }.sumOf { it.amount } to l.filter { !it.income }.sumOf { it.amount }
    }
}

object Moods {
    val emoji = listOf("😞", "😨", "😠", "😐", "🙂", "😎", "🤩")
    val label = listOf(
        "Грустно, подавленно", "Тревожно, страшно", "Злость, раздражение", "Нейтрально",
        "Спокойно, нормально", "Уверенно, оптимистично", "Восторг, полон энергии",
    )
}

object MoneyCats {
    val expense = listOf("Еда", "Транспорт", "Жильё", "Связь", "Здоровье", "Одежда", "Развлечения", "Подписки", "Долги", "Другое")
    val income = listOf("Зарплата", "Бизнес", "Майнинг", "Подработка", "Инвестиции", "Подарок", "Другое")
}

object Palette {
    val accents = listOf(
        "Голубой" to 0xFF1EB8F5, "Синий" to 0xFF3B6FE0, "Фиолетовый" to 0xFF8E6CF0, "Розовый" to 0xFFF0609E,
        "Красный" to 0xFFF05A5A, "Оранжевый" to 0xFFFF8A3D, "Жёлтый" to 0xFFE0A800, "Зелёный" to 0xFF34C27A,
        "Бирюзовый" to 0xFF18B8A8, "Графит" to 0xFF6B7686,
    )
    val goals = listOf(0xFF1EB8F5, 0xFFF9D45C, 0xFF66D35E, 0xFFDE9BE6, 0xFFF66BA8, 0xFFA9B6BE, 0xFF4F6573, 0xFFFF8A4C)
    fun goal(i: Int): Long = goals[((i % goals.size) + goals.size) % goals.size]
    const val green = 0xFF5FCF5A
    const val red = 0xFFF0605D
    const val yellow = 0xFFF7C948
    const val orange = 0xFFFF9500
}

// MARK: - NZT

@Serializable
data class NztSettings(
    val enabled: Boolean = false,
    val wake: String = "07:00",
    val bed: String = "23:00",
    val windDown: Int = 30,
    val wakeAlarm: Boolean = true,
    val briefing: Boolean = true,
    val review: String = "21:30",
    val dnd: Boolean = true,
    val focusTarget: Int = 120,
)

@Serializable
data class ProtocolItem(val id: String = newId(), val time: String, val title: String, val emoji: String = "✨", val notify: Boolean = true)

@Serializable
data class DayNote(
    val mainTaskId: String? = null,
    val protocolDone: List<String> = emptyList(),
    val briefing: String = "",
    val review: String = "",
    val reviewDone: Boolean = false,
)

@Serializable
data class FocusSession(val id: String = newId(), val day: String = todayKey(), val start: Long = System.currentTimeMillis(), val minutes: Int, val title: String = "")

@Serializable
data class SleepLog(val bed: String, val wake: String, val quality: Int = 3) {
    fun hours(): Double {
        val b = bed.toTime() ?: return 0.0
        val w = wake.toTime() ?: return 0.0
        var m = w.toSecondOfDay() / 60 - b.toSecondOfDay() / 60
        if (m <= 0) m += 24 * 60
        return m / 60.0
    }
}

@Serializable
data class Idea(val id: String = newId(), val text: String, val at: Long = System.currentTimeMillis())

@Serializable
data class Win(val id: String = newId(), val text: String, val day: String = todayKey())

object Nzt {
    val defaultProtocol = listOf(
        ProtocolItem(time = "07:00", title = "Подъём без телефона", emoji = "☀️"),
        ProtocolItem(time = "07:05", title = "Стакан воды", emoji = "💧"),
        ProtocolItem(time = "07:15", title = "Зарядка 10 минут", emoji = "🤸"),
        ProtocolItem(time = "07:40", title = "Брифинг и главная задача дня", emoji = "🎯"),
        ProtocolItem(time = "09:00", title = "Фокус-блок №1 (90 мин)", emoji = "🧠"),
        ProtocolItem(time = "13:00", title = "Обед и прогулка", emoji = "🚶"),
        ProtocolItem(time = "15:00", title = "Фокус-блок №2", emoji = "🧠"),
        ProtocolItem(time = "21:30", title = "Вечерний разбор", emoji = "📝"),
        ProtocolItem(time = "22:30", title = "Без экранов, подготовка ко сну", emoji = "🌙"),
    )

    data class Clarity(val total: Int, val parts: List<Triple<String, Int, Int>>) // label, got, max

    /** Индекс ясности 0–100 за день. */
    fun clarity(d: AppData, day: LocalDate): Clarity {
        val k = day.toString()
        val tasks = d.tasksOn(day)
        val note = d.day(k)
        val parts = mutableListOf<Triple<String, Int, Int>>()
        val tRatio = if (tasks.isEmpty()) 0.0 else tasks.count { it.done } / tasks.size.toDouble()
        parts += Triple("Задачи", (tRatio * 25).toInt(), 25)
        val main = note.mainTaskId?.let { id -> d.tasks.firstOrNull { it.id == id } }
        parts += Triple("Главная задача", if (main?.done == true) 15 else 0, 15)
        val fm = d.focusMinutes(day)
        parts += Triple("Фокус", ((fm.toDouble() / d.nzt.focusTarget.coerceAtLeast(1)).coerceAtMost(1.0) * 20).toInt(), 20)
        val pr = if (d.protocol.isEmpty()) 0.0 else note.protocolDone.count { id -> d.protocol.any { it.id == id } } / d.protocol.size.toDouble()
        parts += Triple("Протокол", (pr * 15).toInt(), 15)
        val daily = d.habits.filter { !it.weekly }
        val hr = if (daily.isEmpty()) 0.0 else daily.count { it.isDone(day) } / daily.size.toDouble()
        parts += Triple("Привычки", (hr * 10).toInt(), 10)
        val sl = d.sleep[k]?.hours() ?: 0.0
        parts += Triple("Сон", when { sl >= 7 -> 10; sl >= 6 -> 6; sl > 0 -> 3; else -> 0 }, 10)
        val mood = d.moods[k]
        parts += Triple("Настроение", when { mood == null -> 0; mood >= 4 -> 5; else -> 2 }, 5)
        return Clarity(parts.sumOf { it.second }.coerceIn(0, 100), parts)
    }

    fun streak(d: AppData, min: Int = 60): Int {
        var n = 0
        var day = LocalDate.now().minusDays(1)
        if (clarity(d, LocalDate.now()).total >= min) n++
        while (clarity(d, day).total >= min) { n++; day = day.minusDays(1) }
        return n
    }

    /** XP и уровень: 1 очко ясности = 1 XP, уровень каждые 500 XP. */
    fun xp(d: AppData): Int {
        val days = (d.days.keys + d.focus.map { it.day } + d.tasks.filter { it.done }.map { it.day }).toSet()
        return days.sumOf { clarity(d, it.toDate()).total }
    }
}
