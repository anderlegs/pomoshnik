package com.anderlegs.pomoshnik

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Free Microsoft Edge neural voices ("Read aloud"). */
object NeuralTts {
    private const val TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    private const val VER = "130.0.2849.68"
    val voices = listOf(
        "ru-RU-SvetlanaNeural" to "Светлана",
        "ru-RU-DmitryNeural" to "Дмитрий",
        "ru-RU-DariyaNeural" to "Дария",
    )

    private fun gec(): String {
        var t = System.currentTimeMillis() / 1000 + 11644473600L
        t -= t % 300
        val ticks = t * 10_000_000L
        val h = MessageDigest.getInstance("SHA-256").digest("$ticks$TOKEN".toByteArray(Charsets.US_ASCII))
        return h.joinToString("") { "%02X".format(it) }
    }

    private fun stamp(): String = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun chunks(text: String, max: Int = 900): List<String> {
        val out = mutableListOf<String>()
        var rest = text.trim()
        while (rest.length > max) {
            var cut = rest.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), max)
            if (cut < max / 3) cut = rest.lastIndexOf(' ', max)
            if (cut <= 0) cut = max
            out += rest.substring(0, cut + 1).trim()
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }

    /** Synthesizes one chunk to MP3 bytes. */
    private suspend fun synth(text: String, voice: String, rate: Int): ByteArray = withTimeout(30_000) {
        suspendCancellableCoroutine<ByteArray> { cont ->
            val conn = UUID.randomUUID().toString().replace("-", "")
            val url = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken=$TOKEN" +
                "&Sec-MS-GEC=${gec()}&Sec-MS-GEC-Version=1-$VER&ConnectionId=$conn"
            val muid = UUID.randomUUID().toString().replace("-", "").uppercase()
            val req = Request.Builder().url(url)
                .header("Pragma", "no-cache").header("Cache-Control", "no-cache")
                .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${VER.substringBefore('.')}.0.0.0 Safari/537.36 Edg/${VER.substringBefore('.')}.0.0.0")
                .header("Cookie", "muid=$muid;")
                .build()
            val audio = ByteArrayOutputStream()
            var done = false
            val ws = AI.http.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val ts = stamp()
                    webSocket.send("X-Timestamp:$ts\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
                        "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"}," +
                        "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n")
                    val name = "Microsoft Server Speech Text to Speech Voice (ru-RU, ${voice.removePrefix("ru-RU-")})"
                    val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='ru-RU'><voice name='$name'>" +
                        "<prosody pitch='+0Hz' rate='${if (rate >= 0) "+" else ""}$rate%' volume='+0%'>${esc(text)}</prosody></voice></speak>"
                    webSocket.send("X-RequestId:$conn\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:${ts}Z\r\nPath:ssml\r\n\r\n$ssml")
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("Path:turn.end") && !done) {
                        done = true
                        webSocket.close(1000, null)
                        if (cont.isActive) {
                            val b = audio.toByteArray()
                            if (b.isEmpty()) cont.resumeWithException(Exception("Пустой ответ голоса")) else cont.resume(b)
                        }
                    }
                }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val b = bytes.toByteArray()
                    if (b.size < 2) return
                    val hl = ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
                    if (b.size < 2 + hl) return
                    val header = String(b, 2, hl, Charsets.UTF_8)
                    if (header.contains("Path:audio")) audio.write(b, 2 + hl, b.size - 2 - hl)
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (!done && cont.isActive) { done = true; cont.resumeWithException(Exception("Нейроголос недоступен: ${response?.code ?: t.message}")) }
                }
            })
            cont.invokeOnCancellation { ws.cancel() }
        }
    }

    suspend fun toFile(ctx: Context, text: String, voice: String, rate: Int): File = withContext(Dispatchers.IO) {
        val out = ByteArrayOutputStream()
        for (c in chunks(text)) out.write(synth(c, voice, rate))
        File(ctx.cacheDir, "voice.mp3").apply { writeBytes(out.toByteArray()) }
    }
}

object Speaker {
    private lateinit var app: Context
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var player: MediaPlayer? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var playing by mutableStateOf(false)
        private set
    var lastError by mutableStateOf<String?>(null)

    // Settings
    val neural = mutableStateOf(true)
    val neuralVoice = mutableStateOf(NeuralTts.voices[0].first)
    val systemVoice = mutableStateOf("")
    val speed = mutableIntStateOf(1) // 0 slow, 1 normal, 2 fast

    private val rates = listOf(-15, 0, 15)
    private val sysRates = listOf(0.85f, 1.0f, 1.2f)

    fun init(ctx: Context) {
        if (tts != null) return
        app = ctx.applicationContext
        Prefs.init(app)
        neural.value = Prefs.sp.getBoolean("voice_neural", true)
        neuralVoice.value = Prefs.str("voice_neural_name", NeuralTts.voices[0].first)
        systemVoice.value = Prefs.str("voice_system_name")
        speed.intValue = Prefs.sp.getInt("voice_speed", 1)
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                applySystemVoice()
                ready = true
                pending?.let { speakSystem(it) }
                pending = null
            }
        }
    }

    fun save() {
        Prefs.sp.edit().putBoolean("voice_neural", neural.value).putString("voice_neural_name", neuralVoice.value)
            .putString("voice_system_name", systemVoice.value).putInt("voice_speed", speed.intValue).apply()
        applySystemVoice()
    }

    private fun applySystemVoice() {
        val t = tts ?: return
        runCatching {
            t.voices?.firstOrNull { it.name == systemVoice.value }?.let { t.voice = it }
            t.setSpeechRate(sysRates[speed.intValue.coerceIn(0, 2)])
        }
    }

    fun systemVoices(): List<Voice> = runCatching {
        tts?.voices?.filter { it.locale.language == "ru" }?.sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.isNetworkConnectionRequired })
    }.getOrNull() ?: emptyList()

    private fun clean(text: String) = text.replace(Regex("```[\\s\\S]*?```"), " ").replace(Regex("[*_#`>]"), "")
        .replace(Regex("[\\p{So}\\p{Cn}\\uFE0F\\u200D]"), "").replace(Regex("\\s+"), " ").trim().take(3900)

    fun speak(text: String) {
        stop()
        val c = clean(text)
        if (c.isEmpty()) return
        if (!neural.value || !::app.isInitialized) { speakSystem(c); return }
        playing = true
        job = scope.launch {
            try {
                val f = NeuralTts.toFile(app, c, neuralVoice.value, rates[speed.intValue.coerceIn(0, 2)])
                lastError = null
                player = MediaPlayer().apply {
                    setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    setDataSource(f.path)
                    setOnCompletionListener { playing = false; it.release(); if (player === it) player = null }
                    prepare()
                    start()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e.message
                playing = false
                speakSystem(c) // fallback
            }
        }
    }

    private fun speakSystem(text: String) {
        if (!ready) { pending = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pomo")
    }

    fun stop() {
        job?.cancel(); job = null
        runCatching { player?.stop(); player?.release() }
        player = null
        playing = false
        tts?.stop()
    }

    val speaking: Boolean get() = playing || tts?.isSpeaking == true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceSettings() {
    val ctx = LocalContext.current
    var neural by Speaker.neural
    var nv by Speaker.neuralVoice
    var sv by Speaker.systemVoice
    var speed by Speaker.speed
    val sys = remember(neural) { Speaker.systemVoices() }
    fun test() { Speaker.save(); Speaker.speak("Привет! Я твой помощник. Сегодня отличный день, чтобы сделать главное.") }
    FormSection("Голос помощника", if (neural) "Нейроголос звучит как живой человек, нужен интернет. Без сети включится системный." +
        (Speaker.lastError?.let { "\n⚠️ $it" } ?: "") else "Голос из настроек Android. Лучше всего звучат голоса Google с пометкой «сеть».") {
        Box(Modifier.padding(12.dp)) {
            Segmented(listOf("Нейроголос", "Системный"), if (neural) 0 else 1, { neural = it == 0; Speaker.save() }, Modifier.fillMaxWidth())
        }
        FormDivider()
        FlowRow(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (neural) NeuralTts.voices.forEach { (id, name) ->
                Chip(name, nv == id, accent()) { nv = id; test() }
            } else {
                if (sys.isEmpty()) Text("Нет русских голосов. Установи «Синтезатор речи Google».", fontSize = 14.sp, color = subColor())
                sys.take(12).forEachIndexed { i, v ->
                    val label = "Голос ${i + 1}" + (if (v.isNetworkConnectionRequired) " · сеть" else "") + (if (v.quality >= Voice.QUALITY_HIGH) " ★" else "")
                    Chip(label, sv == v.name, accent()) { sv = v.name; test() }
                }
            }
        }
        FormDivider()
        Box(Modifier.padding(12.dp)) {
            Segmented(listOf("Медленнее", "Обычно", "Быстрее"), speed, { speed = it; Speaker.save() }, Modifier.fillMaxWidth())
        }
        FormDivider()
        FormRow(onClick = { if (Speaker.speaking) Speaker.stop() else test() }) {
            Text(if (Speaker.playing) "■ Остановить" else "▶ Прослушать", fontSize = 17.sp, color = accent())
        }
        if (!neural) {
            FormDivider()
            FormRow(onClick = { runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                Text("Настройки синтеза речи Android", fontSize = 17.sp, color = accent())
            }
        }
    }
}
