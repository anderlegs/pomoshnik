@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

// MARK: - Theme (iOS-like)

@Composable
fun PomoTheme(content: @Composable () -> Unit) {
    val accent = accent()
    val dark = isDark()
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        background = bgColor(), onBackground = Color.White,
        surface = cardColor(), onSurface = Color.White, surfaceVariant = Color(0xFF2C2C2E),
        surfaceContainer = cardColor(), surfaceContainerHigh = Color(0xFF2C2C2E), surfaceContainerLow = cardColor(),
        surfaceContainerHighest = Color(0xFF2C2C2E), outline = Color(0xFF48484A),
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        background = Color(0xFFF2F2F7), onBackground = Color.Black,
        surface = Color.White, onSurface = Color.Black, surfaceVariant = Color(0xFFE5E5EA),
        surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerLow = Color(0xFFF2F2F7),
        surfaceContainerHighest = Color(0xFFE5E5EA), outline = Color(0xFFC7C7CC),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable fun isDark(): Boolean = when (Prefs.themeMode.intValue) { 1 -> false; 2, 3 -> true; else -> isSystemInDarkTheme() }
fun isNztTheme(): Boolean = Prefs.themeMode.intValue == 3
@Composable fun accent(): Color = if (isNztTheme()) Color(0xFF00E5FF) else Color(Palette.accents[Prefs.accent.intValue].second)
@Composable fun bgColor(): Color = if (isNztTheme()) Color(0xFF03060D) else if (isDark()) Color.Black else Color(0xFFF2F2F7)
@Composable fun cardColor(): Color = if (isNztTheme()) Color(0xFF0B1424) else if (isDark()) Color(0xFF1C1C1E) else Color.White
@Composable fun primaryText(): Color = if (isDark()) Color.White else Color.Black
@Composable fun subColor(): Color = Color(0xFF8E8E93)
@Composable fun fill(alpha: Float): Color = primaryText().copy(alpha = alpha)

val GreenC = Color(Palette.green)
val RedC = Color(Palette.red)
val YellowC = Color(Palette.yellow)
val OrangeC = Color(Palette.orange)
fun goalColor(i: Int) = Color(Palette.goal(i))

@Composable
fun Modifier.card(pad: Int = 14, radius: Int = 18): Modifier =
    this.clip(RoundedCornerShape(radius.dp)).background(cardColor()).padding(pad.dp)

// MARK: - Building blocks

@Composable
fun LargeTitle(title: String, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), color = primaryText())
        actions()
    }
}

@Composable
fun SectionHeader(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = subColor(), modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.KeyboardArrowDown, null, tint = subColor(), modifier = Modifier.size(20.dp).rotate(if (open) 0f else -90f))
    }
}

@Composable
fun SmallCaps(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = subColor(), modifier = modifier)
}

@Composable
fun IChip(text: String, color: Color = subColor(), icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(fill(0.06f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color, maxLines = 1)
    }
}

@Composable
fun EmptyCard(text: String) {
    Text(
        text, fontSize = 15.sp, color = subColor(), textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor()).padding(18.dp),
    )
}

/** Choice chip used in editors (selected = filled). */
@Composable
fun Chip(text: String, selected: Boolean, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    Box(
        Modifier.padding(3.dp).clip(RoundedCornerShape(50))
            .background(if (selected) color else fill(0.06f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, fontSize = 14.sp, color = if (selected) Color.White else primaryText())
    }
}

@Composable
fun TaskCheck(done: Boolean, size: Int = 26, onClick: () -> Unit) {
    Icon(
        if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, "Выполнено",
        tint = if (done) accent() else subColor().copy(alpha = 0.7f),
        modifier = Modifier.size(size.dp).clip(CircleShape).clickable(onClick = onClick),
    )
}

/** Old helper kept for subtasks etc. */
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

/** iOS-style segmented control. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(9.dp)).background(fill(0.07f)).padding(2.dp)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f)
                    .then(if (sel) Modifier.shadow(2.dp, RoundedCornerShape(7.dp)) else Modifier)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (sel) (if (isDark()) Color(0xFF636366) else Color.White) else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium, color = primaryText()) }
        }
    }
}

@Composable
fun SegmentedTwo(left: String, right: String, rightSelected: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    Segmented(listOf(left, right), if (rightSelected) 1 else 0, { onChange(it == 1) }, modifier)

@Composable
fun IosSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Switch(
        checked, onChange, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = fill(0.12f), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
        ),
    )
}

// MARK: - iOS Form

@Composable
fun FormSection(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (header != null) Text(header.uppercase(), fontSize = 13.sp, color = subColor(), modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardColor()), content = content)
        if (footer != null) Text(footer, fontSize = 13.sp, color = subColor(), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
    }
}

@Composable
fun FormRow(onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun FormDivider() = HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = fill(0.12f))

/** iOS-like large sheet (bottom sheet, nearly full height). */
@Composable
fun IosSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = bgColor(),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        dragHandle = { Box(Modifier.padding(top = 6.dp).size(36.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(fill(0.2f))) },
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding().navigationBarsPadding(), content = content)
    }
}

@Composable
fun SheetBar(title: String, onCancel: () -> Unit, onDone: () -> Unit, doneEnabled: Boolean = true, cancel: String = "Отмена", done: String = "Готово") {
    Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
        TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterStart)) { Text(cancel, fontSize = 17.sp, color = accent()) }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = primaryText(),
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 90.dp))
        TextButton(onClick = onDone, enabled = doneEnabled, modifier = Modifier.align(Alignment.CenterEnd)) {
            Text(done, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (doneEnabled) accent() else subColor())
        }
    }
}

@Composable
fun StatTile(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.card(14), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = subColor())
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
    }
}

// MARK: - Pickers

fun pickDate(ctx: Context, initial: LocalDate, onPick: (LocalDate) -> Unit) {
    DatePickerDialog(ctx, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        .apply { datePicker.firstDayOfWeek = java.util.Calendar.MONDAY }.show()
}

fun pickTime(ctx: Context, initial: LocalTime?, onPick: (LocalTime) -> Unit) {
    val t = initial ?: LocalTime.now().plusHours(1).withMinute(0)
    TimePickerDialog(ctx, { _, h, m -> onPick(LocalTime.of(h, m)) }, t.hour, t.minute, true).show()
}

// MARK: - Background photos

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

// MARK: - Update dialog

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
                error?.let { Text(it, color = RedC) }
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

@Composable
fun VSpace(h: Int) = Spacer(Modifier.height(h.dp))
