package com.anderlegs.pomoshnik

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        Notifier.createChannel(this)
        Notifier.rescheduleAll(this)
        Speaker.init(this)
        setContent { PomoTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        Widgets.refresh(this)
    }
}

/** Chat state lives outside the screen so streaming continues when switching tabs. */
object ChatEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val streaming = mutableStateOf(false)
    val streamText = mutableStateOf("")
    val pendingAsk = mutableStateOf<String?>(null)
    private var job: Job? = null

    fun send(text: String, provider: AIProvider, model: String, speak: Boolean) {
        val t = text.trim()
        if (t.isEmpty() || streaming.value) return
        Store.mutate { it.copy(chat = it.chat + ChatMessage(role = "user", content = t)) }
        streaming.value = true
        streamText.value = ""
        val msgs = listOf("system" to AI.systemPrompt(Store.d)) + Store.d.chat.takeLast(20).map { it.role to it.content }
        job = scope.launch {
            try {
                AI.stream(provider, model.ifEmpty { "openai-fast" }, msgs).collect { streamText.value += it }
            } catch (e: Exception) {
                streamText.value += (if (streamText.value.isEmpty()) "" else "\n\n") +
                    "⚠️ ${e.message ?: "Ошибка сети"}\n\nПопробуй другую модель: бесплатные иногда перегружены."
            }
            var final = streamText.value.replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
            if (final.isEmpty()) final = "(пустой ответ — попробуй другую модель)"
            Store.mutate { it.copy(chat = it.chat + ChatMessage(role = "assistant", content = final)) }
            streaming.value = false
            streamText.value = ""
            if (speak || Prefs.speakAll.value) Speaker.speak(final)
        }
    }

    fun stop() { job?.cancel(); streaming.value = false; streamText.value = "" }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Root() {
    var tab by rememberSaveable { mutableIntStateOf(1) }
    var showSettings by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        update = runCatching { Updater.check() }.getOrNull()
    }
    LaunchedEffect(ChatEngine.pendingAsk.value) { if (ChatEngine.pendingAsk.value != null) tab = 4 }

    val imeVisible = WindowInsets.isImeVisible
    val tabs = listOf("🎯" to "Цели", "📅" to "Сегодня", "🔁" to "Привычки", "💰" to "Деньги", "🤖" to "ИИ")
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!imeVisible) NavigationBar(containerColor = cardColor()) {
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icon, fontSize = 22.sp) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedTextColor = Color.Gray,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
            when (tab) {
                0 -> GoalsScreen()
                1 -> TodayScreen(openSettings = { showSettings = true })
                2 -> HabitsScreen()
                3 -> MoneyScreen()
                else -> AIScreen(openSettings = { showSettings = true })
            }
        }
    }
    if (showSettings) SettingsDialog(onDismiss = { showSettings = false }, onUpdate = { update = it })
    update?.let { UpdateDialog(it) { update = null } }
}
