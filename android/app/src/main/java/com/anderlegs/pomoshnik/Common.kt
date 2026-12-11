package com.anderlegs.pomoshnik

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun PomoTheme(content: @Composable () -> Unit) {
    val accent = Color(Palette.accents[Prefs.accent.intValue].second)
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        background = Color(0xFF0F1115), surface = Color(0xFF16181D), surfaceVariant = Color(0xFF22252C),
        surfaceContainer = Color(0xFF1C1E24), surfaceContainerHigh = Color(0xFF22252C), surfaceContainerLow = Color(0xFF16181D),
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        background = Color(0xFFF2F3F7), surface = Color(0xFFF7F8FA), surfaceVariant = Color(0xFFE9ECF1),
        surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerLow = Color(0xFFF7F8FA),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun cardColor(): Color = if (isSystemInDarkTheme()) Color(0xFF1C1E24) else Color.White

@Composable
fun subColor(): Color = if (isSystemInDarkTheme()) Color(0xFF9AA0AA) else Color(0xFF8A9099)

@Composable
fun Modifier.card(pad: Int = 14): Modifier =
    this.clip(RoundedCornerShape(18.dp)).background(cardColor()).padding(pad.dp)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun EmptyCard(emoji: String, text: String) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().card(22),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 34.sp)
        Spacer(Modifier.height(6.dp))
        Text(text, color = subColor(), fontSize = 14.sp)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    Box(
        Modifier.padding(3.dp).clip(RoundedCornerShape(50))
            .background(if (selected) color else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, fontSize = 13.sp, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun CheckCircle(done: Boolean, color: Color, size: Int = 26, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .then(if (done) Modifier.background(color) else Modifier.border(2.dp, color, CircleShape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Text("✓", color = Color.White, fontSize = (size * 0.55).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SegmentedTwo(left: String, right: String, rightSelected: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
        listOf(false to left, true to right).forEach { (v, label) ->
            val sel = v == rightSelected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (sel) cardColor() else Color.Transparent)
                    .clickable { onChange(v) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
}

fun pickDate(ctx: Context, initial: LocalDate, onPick: (LocalDate) -> Unit) {
    DatePickerDialog(ctx, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        .apply { datePicker.firstDayOfWeek = java.util.Calendar.MONDAY }.show()
}

fun pickTime(ctx: Context, initial: LocalTime?, onPick: (LocalTime) -> Unit) {
    val t = initial ?: LocalTime.now().plusHours(1).withMinute(0)
    TimePickerDialog(ctx, { _, h, m -> onPick(LocalTime.of(h, m)) }, t.hour, t.minute, true).show()
}

object Backgrounds {
    private fun dir(ctx: Context) = File(ctx.filesDir, "backgrounds").apply { mkdirs() }
    fun list(ctx: Context): List<File> = dir(ctx).listFiles()?.filter { it.extension == "jpg" }?.sortedBy { it.name } ?: emptyList()

    suspend fun add(ctx: Context, uris: List<Uri>) = withContext(Dispatchers.IO) {
        val base = System.currentTimeMillis()
        uris.forEachIndexed { i, uri ->
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1400) sample *= 2
                val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@runCatching
                File(dir(ctx), "bg_${base}_$i.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            }
        }
        Prefs.bgVersion.intValue++
    }

    fun clear(ctx: Context) {
        dir(ctx).listFiles()?.forEach { it.delete() }
        Prefs.bgVersion.intValue++
    }

    suspend fun load(f: File): Bitmap? = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() }
}

/** Shows "update available" dialog, downloads and launches installer. */
@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(-1f) }
    var error by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    AlertDialog(
        onDismissRequest = { if (progress < 0f || file != null) onDismiss() },
        title = { Text("Доступно обновление") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Сборка ${info.build} (у тебя ${BuildConfig.VERSION_CODE}).")
                if (info.notes.isNotBlank()) Text(info.notes.take(600), fontSize = 13.sp, color = subColor())
                if (progress >= 0f && file == null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                if (file != null) Text("Если открылись настройки — разреши установку из «Помощника», вернись и нажми «Установить» ещё раз.", fontSize = 13.sp)
                error?.let { Text(it, color = Color(Palette.red)) }
            }
        },
        confirmButton = {
            TextButton(enabled = progress < 0f || file != null, onClick = {
                val f = file
                if (f != null) { Updater.install(ctx, f); return@TextButton }
                progress = 0f; error = null
                scope.launch {
                    try {
                        val dl = Updater.download(ctx, info) { p -> progress = p }
                        file = dl
                        Updater.install(ctx, dl)
                    } catch (e: Exception) {
                        error = e.message ?: "Ошибка"; progress = -1f
                    }
                }
            }) { Text(if (file != null) "Установить" else "Обновить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Позже") } },
    )
}
