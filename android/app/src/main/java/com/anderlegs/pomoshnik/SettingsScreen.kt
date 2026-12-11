package com.anderlegs.pomoshnik

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isNotEmpty()) {
            bgBusy = true
            scope.launch { Backgrounds.add(ctx, uris); bgBusy = false }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
        val ok = text != null && Store.importJson(text)
        Toast.makeText(ctx, if (ok) "Данные восстановлены" else "Не удалось прочитать файл", Toast.LENGTH_LONG).show()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Настройки", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрыть") }
                }

                Group("Профиль") {
                    OutlinedTextField(d.name, { v -> Store.mutate { it.copy(name = v) } }, label = { Text("Как тебя зовут") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(d.currency, { v -> Store.mutate { it.copy(currency = v) } }, label = { Text("Валюта") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                }

                Group("Цвет оформления") {
                    for (row in 0 until 2) {
                        Row(Modifier.fillMaxWidth()) {
                            for (c in 0 until 5) {
                                val i = row * 5 + c
                                val (name, hex) = Palette.accents[i]
                                Column(
                                    Modifier.weight(1f).clickable { Prefs.setAccent(i); Widgets.refresh(ctx) }.padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        Modifier.size(38.dp).clip(CircleShape).background(Color(hex))
                                            .then(if (Prefs.accent.intValue == i) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier),
                                        contentAlignment = Alignment.Center,
                                    ) { if (Prefs.accent.intValue == i) Text("✓", color = Color.White, fontWeight = FontWeight.Bold) }
                                    Text(name, fontSize = 10.sp, color = subColor(), textAlign = TextAlign.Center, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                Group("Фон «Сегодня»") {
                    Text(if (bgCount == 0) "Сейчас: цветной фон" else "Фото: $bgCount (меняются каждые 8 секунд)", color = subColor(), fontSize = 13.sp)
                    TextButton(onClick = {
                        pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, enabled = !bgBusy) { Text(if (bgBusy) "Загружаю фото…" else "🖼 Добавить фото") }
                    if (bgCount > 0) TextButton(onClick = { Backgrounds.clear(ctx) }) { Text("Убрать все фото", color = Color(Palette.red)) }
                }

                Group("Ключи ИИ (бесплатные)") {
                    Text("Pollinations работает без ключа. Для других сервисов вставь бесплатный ключ.", fontSize = 13.sp, color = subColor())
                    AIProvider.entries.filter { it.needsKey }.forEach { p ->
                        var key by remember { mutableStateOf(AI.key(p)) }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(key, { key = it; AI.setKey(p, it) }, label = { Text(p.title) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyUrl))) }
                        }) { Text("Получить ключ ${p.title.substringBefore(" (")} →", fontSize = 13.sp) }
                    }
                }

                Group("Обновления") {
                    Text("Версия ${BuildConfig.VERSION_NAME} (сборка ${BuildConfig.VERSION_CODE})", fontSize = 14.sp)
                    TextButton(onClick = {
                        updateStatus = "Проверяю…"
                        scope.launch {
                            updateStatus = try {
                                val u = Updater.check()
                                if (u != null) { onUpdate(u); "Найдена сборка ${u.build}" } else "У тебя последняя версия ✓"
                            } catch (e: Exception) { "Ошибка: ${e.message}" }
                        }
                    }) { Text("🔄 Проверить обновления") }
                    updateStatus?.let { Text(it, fontSize = 13.sp, color = subColor()) }
                }

                Group("Уведомления") {
                    TextButton(onClick = { Notifier.show(ctx, "test", "Помощник", "Уведомления работают 👍") }) { Text("🔔 Проверить уведомление") }
                    TextButton(onClick = {
                        runCatching {
                            ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                    }) { Text("⚙️ Настройки уведомлений") }
                }

                Group("Данные") {
                    TextButton(onClick = {
                        val out = File(ctx.cacheDir, "pomoshnik-backup.json")
                        Store.exportFile().copyTo(out, overwrite = true)
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", out)
                        ctx.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Резервная копия"))
                    }) { Text("📤 Экспорт резервной копии") }
                    TextButton(onClick = { importFile.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("📥 Восстановить из файла") }
                    TextButton(onClick = { Store.mutate { it.copy(chat = emptyList()) } }) { Text("🗑 Очистить чат с ИИ", color = Color(Palette.red)) }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = subColor(), modifier = Modifier.padding(top = 18.dp, bottom = 6.dp, start = 4.dp))
    Column(Modifier.fillMaxWidth().card(14)) { content() }
}
