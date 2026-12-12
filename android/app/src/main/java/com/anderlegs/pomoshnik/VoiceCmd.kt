package com.anderlegs.pomoshnik

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.quicksettings.TileService
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

// MARK: - Command parser

object Commands {
    /** say = what to answer; open = what to open in the app ("nzt", "brief", "review", "focus:25", "tab:N"). */
    data class Res(val say: String, val open: String? = null)

    private val weekdays = listOf("понедельник", "вторник", "сред", "четверг", "пятниц", "суббот", "воскресень")
    private val catSyn = mapOf(
        "Еда" to listOf("ед", "продукт", "обед", "ужин", "завтрак", "кафе", "магазин"),
        "Транспорт" to listOf("транспорт", "такси", "бензин", "проезд", "автобус", "заправ"),
        "Жильё" to listOf("жиль", "квартир", "аренд", "коммунал"),
        "Связь" to listOf("связ", "интернет", "телефон"),
        "Здоровье" to listOf("здоров", "аптек", "лекарств", "врач"),
        "Одежда" to listOf("одежд", "обув"),
        "Развлечения" to listOf("развлеч", "кино", "игр"),
        "Подписки" to listOf("подписк"),
        "Долги" to listOf("долг", "кредит"),
        "Зарплата" to listOf("зарплат", "зп"),
        "Майнинг" to listOf("майнинг", "асик"),
        "Подработка" to listOf("подработк", "заказ", "фриланс", "кворк", "откачк", "ассениз"),
        "Бизнес" to listOf("бизнес"),
    )

    private fun extractDay(s: String): Pair<LocalDate?, String> {
        val now = LocalDate.now()
        Regex("(?iu)(?<![а-яё])(послезавтра|завтра|сегодня)(?![а-яё])").find(s)?.let { m ->
            val d = when (m.value.lowercase()) { "сегодня" -> now; "завтра" -> now.plusDays(1); else -> now.plusDays(2) }
            return d to s.removeRange(m.range)
        }
        Regex("(?iu)(?<![а-яё])во?\\s+(понедельник|вторник|среду|четверг|пятницу|субботу|воскресенье)(?![а-яё])").find(s)?.let { m ->
            val w = m.groupValues[1].lowercase()
            val idx = weekdays.indexOfFirst { w.startsWith(it) } + 1
            if (idx > 0) {
                var d = now.plusDays(1)
                while (d.dayOfWeek.value != idx) d = d.plusDays(1)
                return d to s.removeRange(m.range)
            }
        }
        return null to s
    }

    private fun extractTime(s: String): Pair<LocalTime?, String> {
        Regex("(?iu)через\\s+(\\d+)\\s*(минут[уы]?|мин|час(?:а|ов)?)").find(s)?.let { m ->
            val n = m.groupValues[1].toLong()
            val t = if (m.groupValues[2].startsWith("час")) LocalTime.now().plusHours(n) else LocalTime.now().plusMinutes(n)
            return t.withSecond(0).withNano(0) to s.removeRange(m.range)
        }
        Regex("(?iu)(?<![а-яё])(?:в|на|к)\\s+(\\d{1,2})(?:[:.\\s](\\d{2}))?\\s*(?:час(?:а|ов)?)?\\s*(утра|дня|вечера|ночи)?(?![а-яё])").find(s)?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toIntOrNull() ?: 0
            when (m.groupValues[3].lowercase()) {
                "дня", "вечера" -> if (h < 12) h += 12
                "ночи" -> if (h == 12) h = 0
            }
            if (h in 0..23 && min in 0..59) return LocalTime.of(h, min) to s.removeRange(m.range)
        }
        return null to s
    }

    private fun cleanTitle(s: String): String = s.replace(Regex("\\s+"), " ").trim(' ', ',', '.', '!', '?', ':', '-')
        .replace(Regex("(?iu)^(что|чтобы|о том,? что|про)\\s+"), "").capFirst()

    private fun amount(s: String): Double? = Regex("(\\d[\\d\\s]*(?:[.,]\\d+)?)").find(s)?.value?.replace(" ", "")?.replace(",", ".")?.toDoubleOrNull()

    private fun category(low: String, income: Boolean): String {
        val list = if (income) MoneyCats.income else MoneyCats.expense
        for (c in list) {
            val syn = catSyn[c] ?: listOf(c.lowercase().dropLast(1))
            if (syn.any { low.contains(it) }) return c
        }
        return "Другое"
    }

    private fun taskFrom(raw: String, remind: Boolean, important: Boolean = false): TaskItem {
        val (day, r1) = extractDay(raw)
        val (time, r2) = extractTime(r1)
        val title = cleanTitle(r2).ifBlank { "Задача" }
        return TaskItem(title = title, day = (day ?: LocalDate.now()).toString(), time = time?.hm(),
            remind = time != null && (remind || true), important = important)
    }

    private fun when_(t: TaskItem): String {
        val d = t.day.toDate()
        val day = when (d) { LocalDate.now() -> "сегодня"; LocalDate.now().plusDays(1) -> "завтра"; else -> d.dayMonth() }
        return day + (t.time?.let { " в $it" } ?: "")
    }

    suspend fun run(ctx: Context, text: String): Res {
        Store.init(ctx)
        val c = text.trim().replace(Regex("(?iu)^(эй\\s+|окей\\s+)?помощник[,!.\\s]*"), "").trim()
        if (c.isBlank()) return Res("Слушаю. Скажи, например: добавь задачу позвонить маме завтра в 10.")
        val low = c.lowercase()
        fun after(vararg keys: String): String? = keys.firstNotNullOfOrNull { k -> if (low.startsWith(k)) c.substring(k.length).trim() else null }

        after("главная задача", "главной задачей", "сделай главной задачей", "главное на сегодня")?.let { r ->
            val t = taskFrom(r, remind = false, important = true)
            Store.upsertTask(t); Store.setMainTask(t.id, t.day)
            return Res("Главная задача на ${when_(t)}: ${t.title}.")
        }
        after("напомни мне", "напомни", "поставь напоминание", "создай напоминание")?.let { r ->
            val t = taskFrom(r, remind = true)
            Store.upsertTask(t)
            return Res(if (t.time != null) "Напомню ${when_(t)}: ${t.title}." else "Записал на ${when_(t)}: ${t.title}. Время не расслышал — без напоминания.")
        }
        after("добавь задачу", "добавь задача", "создай задачу", "новая задача", "запиши задачу", "добавь в задачи", "задача", "добавь")?.let { r ->
            val t = taskFrom(r, remind = true)
            Store.upsertTask(t)
            return Res("Добавил задачу на ${when_(t)}: ${t.title}.")
        }
        after("запиши идею", "запиши мысль", "идея", "мысль", "сохрани идею")?.let { r ->
            Store.addIdea(cleanTitle(r)); return Res("Идея сохранена.")
        }
        after("запиши победу", "победа")?.let { r -> Store.addWin(cleanTitle(r)); return Res("Отличная победа! Записал.") }
        after("отметь привычку", "привычка выполнена", "выполнил привычку", "отметь")?.let { r ->
            val h = Store.d.habits.firstOrNull { h -> r.lowercase().split(" ").any { it.length > 3 && h.title.lowercase().contains(it.take(it.length - 1)) } }
            return if (h != null) { if (!h.isDone()) Store.tapHabit(h.id); Res("Отметил привычку: ${h.title}.") } else Res("Не нашёл такую привычку.")
        }
        val isOut = listOf("расход", "потратил", "трата", "заплатил", "купил", "запиши расход").any { low.startsWith(it) }
        val isIn = listOf("доход", "получил", "заработал", "запиши доход", "пришло").any { low.startsWith(it) }
        if (isOut || isIn) {
            val a = amount(c) ?: return Res("Не расслышал сумму.")
            val cat = category(low, isIn)
            Store.addTx(Tx(income = isIn, amount = a, category = cat, note = cleanTitle(c.replace(Regex("\\d[\\d\\s.,]*"), " "))))
            return Res("${if (isIn) "Доход" else "Расход"} ${formatMoney(a, Store.d.currency)}, категория $cat.")
        }
        if (listOf("что у меня", "мои задачи", "план на сегодня", "какие задачи", "что сегодня", "что на сегодня").any { low.contains(it) }) {
            val tomorrow = low.contains("завтра")
            val day = if (tomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
            val tasks = Store.d.tasksOn(day).filter { !it.done }
            val main = Store.d.day(day.toString()).mainTaskId?.let { id -> Store.d.tasks.firstOrNull { it.id == id && !it.done } }
            if (tasks.isEmpty()) return Res(if (tomorrow) "На завтра задач нет." else "На сегодня задач не осталось. Красавчик!")
            val list = tasks.take(7).joinToString(". ") { (it.time?.let { t -> "в $t " } ?: "") + it.title }
            return Res((main?.let { "Главное: ${it.title}. " } ?: "") + "${if (tomorrow) "Завтра" else "Сегодня"} ${tasks.size} ${plural(tasks.size)}: $list.")
        }
        if (low.startsWith("фокус") || low.contains("запусти фокус") || low.contains("таймер")) {
            val m = Regex("(\\d+)").find(low)?.value?.toIntOrNull()?.coerceIn(1, 180) ?: 25
            return Res("Запускаю фокус на $m минут.", "focus:$m")
        }
        if (low.contains("брифинг") || low.contains("план дня")) return Res("Открываю брифинг.", "brief")
        if (low.contains("разбор") || low.contains("итоги дня")) return Res("Открываю вечерний разбор.", "review")
        if (low.contains("экранное время") || low.contains("сколько я сижу") || low.contains("соцсет")) {
            if (!ScreenTime.granted(ctx)) return Res("Дай доступ к статистике использования в режиме NZT.")
            val u = ScreenTime.today(ctx)
            val total = u.values.sum()
            return Res("Сегодня в соцсетях $total минут." + (u.maxByOrNull { it.value }?.let { " Больше всего — ${ScreenTime.name(it.key)}, ${it.value} минут." } ?: ""))
        }
        if (low.contains("индекс") || low.contains("ясност")) {
            val v = Nzt.clarity(Store.d, LocalDate.now()).total
            return Res("Индекс ясности сегодня $v из 100.")
        }
        // Smart fallback: ask the AI, apply its actions.
        return try {
            val reply = AI.complete(AI.systemPrompt(Store.d) + "\n\nЭто голосовая команда. Отвечай очень коротко, 1–2 предложения, без markdown. " +
                "Если просят что-то добавить или записать — обязательно добавь action-блоки.", c)
            val segs = parseSegments(reply)
            val acts = segs.filterIsInstance<Segment.Action>()
            acts.forEach { Store.apply(it.obj) }
            val say = segs.filterIsInstance<Segment.Text>().joinToString(" ") { it.text }.trim()
            Res(say.ifBlank { if (acts.isNotEmpty()) "Готово." else "Не понял команду." })
        } catch (e: Exception) {
            Res("Не понял команду, а ИИ недоступен: ${e.message ?: "нет сети"}.")
        }
    }

    private fun plural(n: Int) = when { n % 10 == 1 && n % 100 != 11 -> "задача"; n % 10 in 2..4 && n % 100 !in 12..14 -> "задачи"; else -> "задач" }

    fun openIntent(ctx: Context, open: String): Intent = Intent(ctx, MainActivity::class.java).apply {
        when {
            open.startsWith("focus:") -> putExtra("focusBlock", open.removePrefix("focus:").toIntOrNull() ?: 25)
            else -> putExtra("open", open)
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

abstract class SimpleRecognition : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}
}

fun recognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
}

// MARK: - Voice command screen (from tile, shortcut, widget)

class VoiceActivity : ComponentActivity() {
    private var sr: SpeechRecognizer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val phase = mutableStateOf(0) // 0 idle, 1 listening, 2 thinking, 3 answered
    private val heard = mutableStateOf("")
    private val reply = mutableStateOf("")
    private val perm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listen() else { reply.value = "Нужно разрешение на микрофон"; phase.value = 3 }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Speaker.init(this)
        setContent { PomoTheme { VoiceSheet(phase.value, heard.value, reply.value, onMic = { start() }, onClose = { finish() }) } }
        start()
    }

    private fun start() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else perm.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun listen() {
        Speaker.stop()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { reply.value = "Распознавание речи недоступно. Установи приложение Google."; phase.value = 3; return }
        sr?.destroy()
        heard.value = ""; reply.value = ""
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : SimpleRecognition() {
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard.value = it }
                }
                override fun onResults(results: Bundle?) {
                    val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (t.isBlank()) { phase.value = 3; reply.value = "Не расслышал. Нажми на микрофон и повтори." } else handle(t)
                }
                override fun onError(error: Int) {
                    phase.value = 3
                    reply.value = if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        "Не расслышал. Нажми на микрофон и повтори." else "Ошибка распознавания ($error)."
                }
            })
            startListening(recognizerIntent())
        }
        phase.value = 1
    }

    private fun handle(t: String) {
        heard.value = t
        phase.value = 2
        scope.launch {
            val r = Commands.run(this@VoiceActivity, t)
            reply.value = r.say
            phase.value = 3
            Speaker.speak(r.say)
            r.open?.let {
                delay(900)
                startActivity(Commands.openIntent(this@VoiceActivity, it))
                finish()
            }
        }
    }

    override fun onDestroy() {
        sr?.destroy()
        scope.cancel()
        super.onDestroy()
    }
}

@Composable
private fun VoiceSheet(phase: Int, heard: String, reply: String, onMic: () -> Unit, onClose: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "p").animateFloat(1f, 1.18f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "s")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(cardColor())
                .clickable(remember { MutableInteractionSource() }, null) {}.navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(when (phase) { 1 -> "Говори…"; 2 -> "Выполняю…"; 3 -> "Помощник"; else -> "Голосовая команда" },
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = subColor())
            if (heard.isNotBlank()) Text("«$heard»", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = primaryText(), textAlign = TextAlign.Center)
            if (reply.isNotBlank()) Text(reply, fontSize = 17.sp, color = accent(), textAlign = TextAlign.Center)
            if (phase == 1 && heard.isBlank()) Text("Например: «добавь задачу позвонить маме завтра в 10», «потратил 500 на еду», «что у меня сегодня»",
                fontSize = 14.sp, color = subColor(), textAlign = TextAlign.Center)
            Box(Modifier.size(78.dp).scale(if (phase == 1) pulse else 1f).clip(CircleShape)
                .background(if (phase == 1) RedC else accent()).clickable(onClick = onMic), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Mic, "Говорить", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

// MARK: - Quick Settings tile

class VoiceTileService : TileService() {
    override fun onClick() {
        super.onClick()
        val i = Intent(this, VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }
}

// MARK: - Always listening for the word «Помощник» (beta)

class HotwordService : Service() {
    companion object {
        val running = mutableStateOf(false)
        private const val CH = "hotword"
        fun start(ctx: Context) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, HotwordService::class.java)) }
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, HotwordService::class.java)) }
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var sr: SpeechRecognizer? = null
    private var awaiting = false
    private var busy = false
    private var screenOn = true
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            if (screenOn) restart(500) else { sr?.cancel() }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Speaker.init(this)
        Notifier.createChannel(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Голосовое слово «Помощник»", NotificationManager.IMPORTANCE_LOW))
        val stopPi = PendingIntent.getService(this, 1, Intent(this, HotwordService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Слушаю слово «Помощник»").setContentText("Скажи: «Помощник, добавь задачу…»")
            .setOngoing(true).addAction(0, "Выключить", stopPi).build()
        val ok = runCatching {
            ServiceCompat.startForeground(this, 77, n, if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        }.isSuccess
        if (!ok) { stopSelf(); return }
        ContextCompat.registerReceiver(this, screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) },
            ContextCompat.RECEIVER_NOT_EXPORTED)
        running.value = true
        restart(300)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            Prefs.sp.edit().putBoolean("hotword", false).apply()
            stopSelf()
        }
        return START_STICKY
    }

    private fun restart(delayMs: Long = 400) {
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ listen() }, delayMs)
    }

    private fun listen() {
        if (!screenOn || busy) return
        if (Speaker.speaking) { restart(700); return }
        runCatching {
            if (sr == null) {
                sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : SimpleRecognition() {
                        override fun onResults(results: Bundle?) {
                            val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            onHeard(t)
                        }
                        override fun onError(error: Int) { restart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 300) }
                    })
                }
            }
            sr?.startListening(recognizerIntent().putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
        }.onFailure { restart(2000) }
    }

    private fun onHeard(t: String) {
        val low = t.lowercase()
        val i = low.indexOf("помощник")
        val cmd = when {
            i >= 0 -> t.substring(i + "помощник".length).trim(' ', ',', '.', '!')
            awaiting -> t
            else -> null
        }
        if (cmd == null) { restart(); return }
        if (cmd.length < 3 && !awaiting) {
            awaiting = true
            Speaker.speak("Слушаю")
            restart(900)
            return
        }
        awaiting = false
        busy = true
        scope.launch {
            val r = Commands.run(this@HotwordService, cmd)
            Speaker.speak(r.say)
            val open = r.open?.let { PendingIntent.getActivity(this@HotwordService, 2, Commands.openIntent(this@HotwordService, it), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
            val n = NotificationCompat.Builder(this@HotwordService, Notifier.CHANNEL).setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("«$cmd»").setContentText(r.say).setStyle(NotificationCompat.BigTextStyle().bigText(r.say))
                .setAutoCancel(true).apply { if (open != null) setContentIntent(open) }.build()
            runCatching { NotificationManagerCompat.from(this@HotwordService).notify(78, n) }
            delay(600)
            busy = false
            restart(800)
        }
    }

    override fun onDestroy() {
        running.value = false
        main.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screen) }
        sr?.destroy(); sr = null
        scope.cancel()
        super.onDestroy()
    }
}

@Composable
fun VoiceCommandSettings() {
    val ctx = LocalContext.current
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { Prefs.sp.edit().putBoolean("hotword", true).apply(); HotwordService.start(ctx) }
    }
    FormSection("Голосовые команды", "Команды: «добавь задачу позвонить маме завтра в 10», «напомни через 20 минут выключить плиту», «потратил 500 на еду», " +
        "«идея …», «главная задача …», «что у меня сегодня», «фокус 50». Остальное поймёт ИИ.\n" +
        "Быстрый запуск: плитка «Помощник» в шторке (добавь её через карандаш), долгое нажатие на иконку или кнопка 🎙 на виджете.\n" +
        "«Слушать всегда» работает при включённом экране, тратит батарею и может пищать — это бета.") {
        FormRow(onClick = { ctx.startActivity(Intent(ctx, VoiceActivity::class.java)) }) {
            Text("🎙 Сказать команду", fontSize = 17.sp, color = accent())
        }
        FormDivider()
        FormRow {
            Text("Слушать слово «Помощник»", fontSize = 17.sp, color = primaryText(), modifier = Modifier.weight(1f))
            IosSwitch(HotwordService.running.value, { on ->
                if (on) {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        Prefs.sp.edit().putBoolean("hotword", true).apply(); HotwordService.start(ctx)
                    } else perm.launch(Manifest.permission.RECORD_AUDIO)
                } else { Prefs.sp.edit().putBoolean("hotword", false).apply(); HotwordService.stop(ctx) }
            })
        }
    }
}
