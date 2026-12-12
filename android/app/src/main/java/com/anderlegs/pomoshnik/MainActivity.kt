package com.anderlegs.pomoshnik

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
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
        readTab(intent)
        if (Prefs.sp.getBoolean("hotword", false)) HotwordService.start(this)
        ScreenTime.schedule(this)
        setContent { PomoTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readTab(intent)
    }

    private fun readTab(i: Intent?) {
        val t = i?.getIntExtra("tab", -1) ?: -1
        if (t in 0..4) UiState.tab.intValue = t
        i?.getStringExtra("focusTask")?.let { UiState.tab.intValue = 1; UiState.focusTask.value = it }
        i?.getStringExtra("open")?.let { UiState.tab.intValue = 1; UiState.nzt.value = it }
        i?.getIntExtra("focusBlock", 0)?.takeIf { it > 0 }?.let { UiState.tab.intValue = 1; UiState.focusBlock.value = it }
        i?.removeExtra("open"); i?.removeExtra("focusTask"); i?.removeExtra("focusBlock")
    }

    override fun onResume() {
        super.onResume()
        UiState.resumes.intValue++
        Widgets.refresh(this)
    }
}

object UiState {
    val tab = mutableIntStateOf(1)
    val newTask = mutableStateOf<TaskItem?>(null)
    val focusTask = mutableStateOf<String?>(null)
    /** "nzt" | "brief" | "review" — opens the NZT screen (optionally a section). */
    val nzt = mutableStateOf<String?>(null)
    /** Free focus block (no task): minutes. */
    val focusBlock = mutableStateOf<Int?>(null)
    val focusMinutes = mutableStateOf(25)
    val resumes = mutableIntStateOf(0)
    var lastUpdateCheck = 0L
}

/** Chat state lives outside the screen so streaming continues when switching tabs. */
object ChatEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val streaming = mutableStateOf(false)
    val streamText = mutableStateOf("")
    val pendingAsk = mutableStateOf<String?>(null)
    private var job: Job? = null

    fun ask(text: String) { pendingAsk.value = text; UiState.tab.intValue = 4 }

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

private data class TabDef(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    TabDef("Цели", Icons.Outlined.Folder),
    TabDef("Сегодня", Icons.Outlined.CalendarToday),
    TabDef("Привычки", Icons.Outlined.GridView),
    TabDef("Деньги", Icons.Outlined.CreditCard),
    TabDef("ИИ", Icons.Outlined.AutoAwesome),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Root() {
    var tab by UiState.tab
    var showSettings by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    val dark = isDark()
    val view = LocalView.current

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(UiState.resumes.intValue) {
        val now = System.currentTimeMillis()
        if (now - UiState.lastUpdateCheck > 10 * 60_000L) {
            UiState.lastUpdateCheck = now
            runCatching { Updater.check() }.getOrNull()?.let { if (it.build > BuildConfig.VERSION_CODE) update = it }
        }
    }
    // Status bar icons: light on the Today header, otherwise follow theme.
    LaunchedEffect(tab, dark) {
        val activity = view.context as? android.app.Activity ?: return@LaunchedEffect
        WindowCompat.getInsetsController(activity.window, view).isAppearanceLightStatusBars = !dark && tab != 1
    }

    val imeVisible = WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize().background(bgColor())) {
        when (tab) {
            0 -> GoalsScreen()
            1 -> TodayScreen(openSettings = { showSettings = true })
            2 -> HabitsScreen()
            3 -> MoneyScreen()
            else -> AIScreen(openSettings = { showSettings = true })
        }
        if (!imeVisible) {
            TabBar(tab, { tab = it }, { UiState.newTask.value = TaskItem(title = "") }, Modifier.align(Alignment.BottomCenter))
        }
    }
    UiState.newTask.value?.let { t -> TaskEditor(t) { UiState.newTask.value = null } }
    UiState.focusTask.value?.let { id -> Store.d.tasks.firstOrNull { it.id == id } }?.let { t -> FocusView(t, minutes = UiState.focusMinutes.value) { UiState.focusTask.value = null; UiState.focusMinutes.value = 25 } }
    UiState.focusBlock.value?.let { m -> FocusView(TaskItem(id = "focus-block", title = if (m <= 5) "Просто начни — 5 минут" else "Глубокая работа"), minutes = m) { UiState.focusBlock.value = null } }
    UiState.nzt.value?.let { NztScreen(it) { UiState.nzt.value = null } }
    if (showSettings) SettingsDialog(onDismiss = { showSettings = false }, onUpdate = { update = it })
    update?.let { UpdateDialog(it) { update = null } }
}

@Composable
private fun TabBar(tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val dark = isDark()
    val barBg = if (dark) Color(0xF21C1C1E) else Color(0xF2FAFAFC)
    val stroke = primaryText().copy(alpha = 0.08f)
    Row(
        modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.weight(1f).shadow(12.dp, RoundedCornerShape(50), ambientColor = Color.Black.copy(alpha = 0.25f))
                .clip(RoundedCornerShape(50)).background(barBg).border(1.dp, stroke, RoundedCornerShape(50)).padding(5.dp),
        ) {
            tabs.forEachIndexed { i, t ->
                val sel = i == tab
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(if (sel) primaryText().copy(alpha = 0.1f) else Color.Transparent)
                        .clickable { onTab(i) }.padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val c = if (sel) primaryText() else subColor()
                    Icon(t.icon, t.title, tint = c, modifier = Modifier.size(21.dp))
                    Text(t.title, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1)
                }
            }
        }
        Box(
            Modifier.size(58.dp).shadow(12.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.25f))
                .clip(CircleShape).background(barBg).border(1.dp, stroke, CircleShape).clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, "Добавить задачу", tint = primaryText(), modifier = Modifier.size(28.dp)) }
    }
}
