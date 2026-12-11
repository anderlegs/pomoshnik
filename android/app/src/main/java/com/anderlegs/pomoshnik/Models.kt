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
) {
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
