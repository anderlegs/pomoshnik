package com.anderlegs.pomoshnik

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SettingsDialog(onDismiss: () -> Unit, onUpdate: (UpdateInfo) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val d by Store.data.collectAsState()
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var bgBusy by remember { mutableStateOf(false) }
    val bgCount = remember(Prefs.bgVersion.intValue) { Backgrounds.list(ctx).size }
    val text = primaryText()
    val ac = accent()

    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isNotEmpty()) { bgBusy = true; scope.launch { Backgrounds.add(ctx, uris); bgBusy = false } }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val t = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
        val ok = t != null && Store.importJson(t)
        Toast.makeText(ctx, if (ok) "Данные восстановлены" else "Не удалось прочитать файл", Toast.LENGTH_LONG).show()
    }

    IosSheet(onDismiss) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            Text("Настройки", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = text, modifier = Modifier.align(Alignment.Center))
            Text("Готово", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ac,
                modifier = Modifier.align(Alignment.CenterEnd).clickable(onClick = onDismiss).padding(12.dp))
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 30.dp)) {
            FormSection("Профиль") {
                FormRow { FormField(d.name, { v -> Store.mutate { it.copy(name = v) } }, "Как тебя зовут") }
                FormDivider()
                FormRow {
                    Text("Валюта", fontSize = 17.sp, color = text, modifier = Modifier.weight(1f))
                    listOf("сом", "₽", "$", "€", "₸").forEach { c ->
                        Text(c, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (d.currency == c) Color.White else text,
                            modifier = Modifier.padding(start = 4.dp).clip(CircleShape).background(if (d.currency == c) ac else fill(0.06f))
                                .clickable { Store.mutate { it.copy(currency = c) } }.padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }

            FormSection("ИИ: бесплатные модели", "Pollinations работает без ключа. Ключи хранятся только на телефоне.") {
                AIProvider.entries.filter { it.needsKey }.forEachIndexed { i, p ->
                    if (i > 0) FormDivider()
                    var key by remember { mutableStateOf(AI.key(p)) }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(p.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = text)
                        BasicTextField(key, { key = it; AI.setKey(p, it) }, Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = text), cursorBrush = SolidColor(ac),
                            decorationBox = { inner -> Box { if (key.isEmpty()) Text("API-ключ", fontSize = 13.sp, color = subColor()); inner() } })
                        Text("Получить бесплатный ключ →", fontSize = 12.sp, color = ac,
                            modifier = Modifier.clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyUrl))) } })
                    }
                }
            }

            FormSection("Тема") {
                Box(Modifier.padding(12.dp)) {
                    Segmented(listOf("Авто", "Светлая", "Тёмная", "NZT"), Prefs.themeMode.intValue, { Prefs.setTheme(it) }, Modifier.fillMaxWidth())
                }
            }

            VoiceSettings()

            VoiceCommandSettings()

            FormSection("Цвет оформления", "Меняет цвет галочек, кнопок, сообщений и виджетов.") {
                for (row in 0 until 2) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        for (c in 0 until 5) {
                            val i = row * 5 + c
                            val (name, hex) = Palette.accents[i]
                            Column(Modifier.weight(1f).clickable { Prefs.setAccent(i); Widgets.refresh(ctx) }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(hex)), contentAlignment = Alignment.Center) {
                                    if (Prefs.accent.intValue == i) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                Text(name, fontSize = 9.sp, color = subColor(), maxLines = 1)
                            }
                        }
                    }
                }
            }

            FormSection("Фон «Сегодня»", if (bgCount > 0) "Фото: $bgCount. Меняются каждые 8 секунд, нажми на фон — переключится сразу."
                else "Выбери одно или несколько фото из галереи — они будут сменять друг друга.") {
                LinkRow(Icons.Outlined.PhotoLibrary, if (bgBusy) "Загружаю фото…" else "Выбрать фото для фона") {
                    if (!bgBusy) pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (bgCount > 0) { FormDivider(); FormRow(onClick = { Backgrounds.clear(ctx) }) { Text("Убрать все фото (вернуть горы)", color = RedC, fontSize = 17.sp) } }
            }

            FormSection("Виджеты") {
                Text("Зажми пустое место на рабочем столе → «Виджеты» → «Помощник». Виджеты: «Сегодня» (задачи и привычки с галочками), «Финансы», «Настроение».",
                    fontSize = 13.sp, color = text, modifier = Modifier.padding(16.dp))
            }

            FormSection("Будильник задач", "Если у задачи включено «Напомнить», в это время на весь экран, даже заблокированный, появится будильник: «Отложить» на 10 минут или смахни вправо, чтобы начать задачу.") {
                FormRow {
                    Text("Будильник вместо уведомления", fontSize = 17.sp, color = primaryText(), modifier = Modifier.weight(1f))
                    IosSwitch(Prefs.alarmMode.value, { Prefs.setAlarmMode(it) })
                }
                if (Prefs.alarmMode.value && !Notifier.canFullScreen(ctx)) {
                    FormDivider()
                    LinkRow(Icons.Outlined.NotificationsActive, "⚠️ Разрешить показ на весь экран") {
                        runCatching {
                            ctx.startActivity(Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", android.net.Uri.parse("package:${ctx.packageName}")))
                        }
                    }
                }
                FormDivider()
                LinkRow(Icons.Outlined.NotificationsActive, "Проверить будильник") {
                    val t = TaskItem(title = "Проверка будильника", note = "Смахни вправо, чтобы начать")
                    Notifier.showAlarm(ctx, t.id, t.title, t.note)
                }
            }

            FormSection("Уведомления") {
                LinkRow(Icons.Outlined.NotificationsActive, "Проверить уведомление") { Notifier.show(ctx, "test", "Помощник", "Уведомления работают 👍") }
                FormDivider()
                LinkRow(Icons.Outlined.NotificationsActive, "Настройки уведомлений") {
                    runCatching {
                        ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                    }
                }
            }

            FormSection("Обновления", "Версия ${BuildConfig.VERSION_NAME} (сборка ${BuildConfig.VERSION_CODE})" + (updateStatus?.let { " · $it" } ?: "")) {
                LinkRow(Icons.Outlined.SystemUpdate, "Проверить обновления") {
                    updateStatus = "Проверяю…"
                    scope.launch {
                        updateStatus = try {
                            val u = Updater.check()
                            if (u != null) { onUpdate(u); "найдена сборка ${u.build}" } else "у тебя последняя версия ✓"
                        } catch (e: Exception) { "ошибка: ${e.message}" }
                    }
                }
            }

            FormSection("Данные") {
                LinkRow(Icons.Outlined.IosShare, "Экспорт резервной копии") {
                    val out = File(ctx.cacheDir, "pomoshnik-backup.json")
                    Store.exportFile().copyTo(out, overwrite = true)
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", out)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Резервная копия"))
                }
                FormDivider()
                LinkRow(Icons.Outlined.FileDownload, "Восстановить из файла") { importFile.launch(arrayOf("application/json", "text/plain", "*/*")) }
                FormDivider()
                FormRow(onClick = { Store.mutate { it.copy(chat = emptyList()) } }) { Text("Очистить чат", color = RedC, fontSize = 17.sp) }
            }
        }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    FormRow(onClick = onClick) {
        Icon(icon, null, tint = accent(), modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 17.sp, color = accent())
    }
}
