@file:OptIn(ExperimentalLayoutApi::class)

package com.anderlegs.pomoshnik

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/** Inline speech recognition (like iOS), with live transcript. */
class VoiceIO(private val ctx: Context) {
    val recording = mutableStateOf(false)
    val transcript = mutableStateOf("")
    val error = mutableStateOf<String?>(null)
    private var rec: SpeechRecognizer? = null
    var onFinal: (String) -> Unit = {}

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun start() {
        error.value = null
        transcript.value = ""
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { transcript.value = it }
                }
                override fun onResults(results: Bundle?) {
                    val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: transcript.value
                    recording.value = false
                    if (t.isNotBlank()) onFinal(t)
                }
                override fun onError(code: Int) {
                    recording.value = false
                    val t = transcript.value
                    if (t.isNotBlank()) onFinal(t)
                    else error.value = when (code) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Не расслышал, попробуй ещё раз"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет доступа к микрофону"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Нет сети для распознавания"
                        else -> "Ошибка распознавания ($code)"
                    }
                }
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            })
        }
        recording.value = true
    }

    fun stop() { rec?.stopListening() }
    fun destroy() { rec?.destroy(); rec = null; recording.value = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AIScreen(openSettings: () -> Unit) {
    val ctx = LocalContext.current
    val d by Store.data.collectAsState()
    var providerName by remember { mutableStateOf(Prefs.str("ai_provider", AIProvider.pollinations.name)) }
    val provider = AIProvider.entries.firstOrNull { it.name == providerName } ?: AIProvider.pollinations
    var model by remember { mutableStateOf(Prefs.str("ai_model")) }
    var models by remember { mutableStateOf<List<AIModel>>(emptyList()) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var menuModel by remember { mutableStateOf(false) }
    var menuMore by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val streaming by ChatEngine.streaming
    val streamText by ChatEngine.streamText
    val list = rememberLazyListState()
    val text = primaryText()
    val ac = accent()
    val voice = remember { VoiceIO(ctx) }
    val recording by voice.recording
    val vErr by voice.error

    LaunchedEffect(provider, reload) {
        modelsError = null
        try {
            models = AI.models(provider)
            if (models.none { it.id == model }) {
                val pref = models.firstOrNull { Regex("openrouter/free|gemini-2.5-flash|gemini-flash-latest|llama-3.3|qwen3|kimi|deepseek|openai-fast").containsMatchIn(it.id) }
                model = (pref ?: models.firstOrNull())?.id ?: ""
                Prefs.put("ai_model", model)
            }
        } catch (e: Exception) {
            models = emptyList(); modelsError = e.message
        }
    }
    LaunchedEffect(d.chat.size, streamText.length / 80) {
        val n = d.chat.size + (if (streaming) 1 else 0)
        if (n > 0) list.animateScrollToItem(n - 1, 100000)
    }

    fun send(t: String, speak: Boolean = false) {
        if (provider.needsKey && AI.key(provider).isEmpty()) { openSettings(); return }
        ChatEngine.send(t, provider, model, speak); input = ""
    }
    LaunchedEffect(ChatEngine.pendingAsk.value) { ChatEngine.pendingAsk.value?.let { ChatEngine.pendingAsk.value = null; send(it) } }
    LaunchedEffect(voice.transcript.value) { if (recording) input = voice.transcript.value }
    DisposableEffect(Unit) {
        voice.onFinal = { t -> input = t; send(t, speak = true) }
        onDispose { voice.destroy() }
    }

    val fallbackVoice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!t.isNullOrBlank()) send(t, speak = true)
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) voice.start() else voice.error.value = "Разреши доступ к микрофону" }
    fun toggleMic() {
        if (recording) { voice.stop(); return }
        if (!voice.available) {
            runCatching {
                fallbackVoice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                })
            }.onFailure { voice.error.value = "На телефоне нет распознавания речи (нужно приложение Google)" }
            return
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.start()
        else micPerm.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        // Inline nav bar (iOS style)
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) {
                Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { menuModel = true }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Memory, null, tint = ac, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                    Text(models.firstOrNull { it.id == model }?.name ?: model.ifEmpty { "Модель" }, color = ac, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                }
                DropdownMenu(menuModel, { menuModel = false }, modifier = Modifier.heightIn(max = 480.dp)) {
                    Text("СЕРВИС", fontSize = 12.sp, color = subColor(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    AIProvider.entries.forEach { p ->
                        DropdownMenuItem(
                            text = { Text((if (p == provider) "✓ " else "") + p.title + if (p.needsKey && AI.key(p).isEmpty()) " 🔑" else "") },
                            onClick = { providerName = p.name; Prefs.put("ai_provider", p.name) },
                        )
                    }
                    HorizontalDivider()
                    Text("МОДЕЛЬ", fontSize = 12.sp, color = subColor(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    modelsError?.let { DropdownMenuItem(text = { Text(it, color = RedC, fontSize = 12.sp) }, onClick = {}) }
                    models.forEach { m ->
                        DropdownMenuItem(
                            text = { Text((if (m.id == model) "✓ " else "") + m.name, fontSize = 14.sp) },
                            onClick = { model = m.id; Prefs.put("ai_model", m.id); menuModel = false },
                        )
                    }
                    DropdownMenuItem(text = { Text("↻ Обновить список") }, onClick = { reload++ })
                }
            }
            Text("ИИ-помощник", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, modifier = Modifier.align(Alignment.Center))
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                if (streaming) Text("Стоп", color = ac, fontSize = 15.sp, modifier = Modifier.clickable { ChatEngine.stop() }.padding(8.dp))
                if (Speaker.speaking) IconButton(onClick = { Speaker.stop() }) { Icon(Icons.Filled.VolumeOff, "Стоп голос", tint = ac) }
                Box {
                    IconButton(onClick = { menuMore = true }) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(ac.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MoreHoriz, "Ещё", tint = ac, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(menuMore, { menuMore = false }) {
                        DropdownMenuItem(text = { Text((if (Prefs.speakAll.value) "✓ " else "") + "Озвучивать все ответы") },
                            onClick = { Prefs.setSpeakAll(!Prefs.speakAll.value); menuMore = false })
                        DropdownMenuItem(text = { Text("Ключи и настройки") }, onClick = { menuMore = false; openSettings() })
                        DropdownMenuItem(text = { Text("Очистить чат", color = RedC) }, onClick = { Store.mutate { it.copy(chat = emptyList()) }; menuMore = false })
                    }
                }
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (d.chat.isEmpty() && !streaming) item { AIEmpty(d.name) { send(it) } }
            itemsIndexed(d.chat, key = { _, m -> m.id }) { i, m -> Bubble(m, i, d.currency) }
            if (streaming) item { Bubble(ChatMessage(role = "assistant", content = streamText.ifEmpty { "…" }), -1, d.currency) }
        }

        // Input bar
        Column(Modifier.fillMaxWidth().background(bgColor()).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            vErr?.let { Text(it, fontSize = 12.sp, color = OrangeC) }
            if (recording) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(RedC)); Spacer(Modifier.width(6.dp))
                Text("Слушаю… нажми ⏹, чтобы отправить", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RedC)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(if (recording) RedC else cardColor()).clickable(enabled = !streaming) { toggleMic() },
                    contentAlignment = Alignment.Center) {
                    Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, "Голос", tint = if (recording) Color.White else ac, modifier = Modifier.size(20.dp))
                }
                BasicTextField(
                    input, { input = it }, Modifier.weight(1f).heightIn(min = 40.dp, max = 140.dp).clip(RoundedCornerShape(20.dp)).background(cardColor())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    textStyle = TextStyle(fontSize = 17.sp, color = text), cursorBrush = SolidColor(ac),
                    decorationBox = { inner -> Box { if (input.isEmpty()) Text("Сообщение…", fontSize = 17.sp, color = subColor().copy(alpha = 0.7f)); inner() } },
                )
                val canSend = input.isNotBlank() && !streaming
                Box(Modifier.size(40.dp).clip(CircleShape).background(if (canSend) ac else Color.Gray).clickable(enabled = canSend) { send(input) },
                    contentAlignment = Alignment.Center) {
                    Icon(if (streaming) Icons.Outlined.MoreHoriz else Icons.Rounded.ArrowUpward, "Отправить", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (!WindowInsets.isImeVisible) Spacer(Modifier.navigationBarsPadding().height(70.dp))
        }
    }
}

@Composable
private fun AIEmpty(name: String, onAsk: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Привет${if (name.isBlank()) "" else ", $name"}! 👋", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = primaryText())
        Text("Я вижу твои задачи, цели, привычки и финансы и могу сам их добавлять. Попробуй:", fontSize = 15.sp, color = subColor())
        listOf("Составь мне план на завтра", "Потратил 450 на еду", "Напомни в 18:00 забрать посылку", "Как мне накопить на машину?", "Добавь привычку пить 8 стаканов воды").forEach { q ->
            Text(q, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = primaryText(),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(cardColor()).clickable { onAsk(q) }.padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
}

private fun md(s: String) = buildAnnotatedString {
    val parts = s.split("**")
    parts.forEachIndexed { i, p -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(p) } else append(p) }
}

@Composable
private fun Bubble(m: ChatMessage, index: Int, currency: String) {
    val ac = accent()
    if (m.role == "user") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Spacer(Modifier.width(50.dp))
            Text(m.content, color = Color.White, fontSize = 17.sp,
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(ac).padding(horizontal = 14.dp, vertical = 10.dp))
        }
        return
    }
    Row(Modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f, fill = false).clip(RoundedCornerShape(18.dp)).background(cardColor()).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            parseSegments(m.content).forEach { seg ->
                when (seg) {
                    is Segment.Text -> SelectionContainer { Text(md(seg.text), fontSize = 17.sp, color = primaryText()) }
                    is Segment.Action -> {
                        val applied = seg.index in m.applied
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (applied) Color.Gray else GreenC)
                                .clickable(enabled = !applied && index >= 0) {
                                    Store.apply(seg.obj)
                                    Store.mutate { dd -> dd.copy(chat = dd.chat.mapIndexed { i, c -> if (i == index) c.copy(applied = c.applied + seg.index) else c }) }
                                }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (applied) Icons.Filled.CheckCircle else Icons.Filled.AddCircle, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(actionLabel(seg.obj, currency), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(30.dp))
    }
}
