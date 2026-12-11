package com.anderlegs.pomoshnik

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    var menuProvider by remember { mutableStateOf(false) }
    var menuModel by remember { mutableStateOf(false) }
    var menuMore by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val streaming by ChatEngine.streaming
    val streamText by ChatEngine.streamText
    val list = rememberLazyListState()

    LaunchedEffect(provider, reload) {
        modelsError = null
        try {
            models = AI.models(provider)
            if (models.none { it.id == model }) {
                model = models.firstOrNull { it.id == "openai-fast" }?.id ?: models.firstOrNull()?.id ?: ""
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

    fun send(text: String, speak: Boolean = false) {
        ChatEngine.send(text, provider, model, speak)
        input = ""
    }
    LaunchedEffect(ChatEngine.pendingAsk.value) {
        ChatEngine.pendingAsk.value?.let { ChatEngine.pendingAsk.value = null; send(it) }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) send(text, speak = true)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                TextButton(onClick = { menuProvider = true }) { Text(provider.title.substringBefore(" ("), fontWeight = FontWeight.SemiBold) }
                DropdownMenu(menuProvider, { menuProvider = false }) {
                    AIProvider.entries.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(p.title + if (p.needsKey && AI.key(p).isEmpty()) " 🔑" else "") },
                            onClick = { providerName = p.name; Prefs.put("ai_provider", p.name); menuProvider = false },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { menuModel = true }) {
                    Text(models.firstOrNull { it.id == model }?.name ?: model.ifEmpty { "Модель" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                }
                DropdownMenu(menuModel, { menuModel = false }, modifier = Modifier.heightIn(max = 460.dp)) {
                    modelsError?.let { DropdownMenuItem(text = { Text(it, color = Color(Palette.red), fontSize = 12.sp) }, onClick = {}) }
                    DropdownMenuItem(text = { Text("↻ Обновить список") }, onClick = { reload++; menuModel = false })
                    HorizontalDivider()
                    models.forEach { m ->
                        DropdownMenuItem(
                            text = { Text((if (m.id == model) "✓ " else "") + m.name, fontSize = 14.sp) },
                            onClick = { model = m.id; Prefs.put("ai_model", m.id); menuModel = false },
                        )
                    }
                }
            }
            if (streaming) TextButton(onClick = { ChatEngine.stop() }) { Text("Стоп") }
            Box {
                IconButton(onClick = { menuMore = true }) { Icon(Icons.Default.MoreVert, "Ещё") }
                DropdownMenu(menuMore, { menuMore = false }) {
                    DropdownMenuItem(
                        text = { Text((if (Prefs.speakAll.value) "✓ " else "") + "Озвучивать все ответы") },
                        onClick = { Prefs.setSpeakAll(!Prefs.speakAll.value); menuMore = false },
                    )
                    DropdownMenuItem(text = { Text("🔇 Остановить голос") }, onClick = { Speaker.stop(); menuMore = false })
                    DropdownMenuItem(text = { Text("🔑 Ключи и настройки") }, onClick = { menuMore = false; openSettings() })
                    DropdownMenuItem(text = { Text("🗑 Очистить чат") }, onClick = { Store.mutate { it.copy(chat = emptyList()) }; menuMore = false })
                }
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d.chat.isEmpty() && !streaming) item { AIEmpty { send(it) } }
            itemsIndexed(d.chat, key = { _, m -> m.id }) { i, m -> Bubble(m, i, d.currency) }
            if (streaming) item { Bubble(ChatMessage(role = "assistant", content = streamText.ifEmpty { "…" }), -1, d.currency) }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                    .clickable {
                        try {
                            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Говори…")
                            })
                        } catch (e: ActivityNotFoundException) {
                            Toast.makeText(ctx, "Нет распознавания речи: установи приложение Google", Toast.LENGTH_LONG).show()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Text("🎤", fontSize = 22.sp) }
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                input, { input = it }, placeholder = { Text("Спроси что-нибудь…") },
                modifier = Modifier.weight(1f).heightIn(max = 150.dp), shape = RoundedCornerShape(24.dp),
            )
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(if (input.isBlank() || streaming) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary)
                    .clickable(enabled = input.isNotBlank() && !streaming) { send(input) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Send, "Отправить", tint = Color.White) }
        }
    }
}

@Composable
private fun AIEmpty(onAsk: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🤖", fontSize = 48.sp)
        Text("ИИ-помощник", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Спланирует день, добавит задачи, привычки и расходы", color = subColor(), fontSize = 14.sp, modifier = Modifier.padding(8.dp))
        listOf(
            "Составь план на сегодня",
            "Добавь задачу: завтра в 10:00 позвонить в банк",
            "Потратил 500 сом на еду",
            "Предложи 3 полезные привычки",
        ).forEach { q ->
            Text(
                q, fontSize = 14.sp,
                modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(16.dp)).background(cardColor())
                    .clickable { onAsk(q) }.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage, index: Int, currency: String) {
    val accent = MaterialTheme.colorScheme.primary
    if (m.role == "user") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                m.content, color = Color.White, fontSize = 15.sp,
                modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(accent).padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        return
    }
    Column(
        Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(18.dp)).background(cardColor()).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        parseSegments(m.content).forEach { seg ->
            when (seg) {
                is Segment.Text -> SelectionContainer { Text(seg.text.replace("**", ""), fontSize = 15.sp) }
                is Segment.Action -> {
                    val applied = seg.index in m.applied
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.12f)).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(actionLabel(seg.obj, currency), fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (applied) Text("✓ Готово", color = accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        else if (index >= 0) TextButton(onClick = {
                            Store.apply(seg.obj)
                            Store.mutate { d ->
                                d.copy(chat = d.chat.mapIndexed { i, c -> if (i == index) c.copy(applied = c.applied + seg.index) else c })
                            }
                        }) { Text("Добавить") }
                    }
                }
            }
        }
    }
}
