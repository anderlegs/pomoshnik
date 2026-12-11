package com.anderlegs.pomoshnik

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.roundToInt

/** Full-screen task alarm: "Отложить" + swipe right to start the task. */
class AlarmActivity : ComponentActivity() {
    private var taskId = ""
    private var title = ""
    private var text = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Store.init(this)
        handle(intent)
        setContent { AlarmScreen(title, text, onSnooze = ::snooze, onStart = ::start) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        taskId = i?.getStringExtra("taskId") ?: taskId
        title = i?.getStringExtra("title") ?: title
        text = i?.getStringExtra("text") ?: text
        when (i?.getStringExtra("action")) {
            "snooze" -> snooze()
            "start" -> start()
        }
    }

    private fun snooze() {
        Notifier.snooze(this, taskId, title, text)
        finish()
    }

    private fun start() {
        Notifier.stopAlarm(this, taskId)
        val km = getSystemService(KeyguardManager::class.java)
        val open = {
            startActivity(Intent(this, MainActivity::class.java).apply { if (taskId == "wake") putExtra("open", "brief") else putExtra("focusTask", taskId) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        }
        if (Build.VERSION.SDK_INT >= 26 && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { open() }
                override fun onDismissCancelled() { finish() }
                override fun onDismissError() { open() }
            })
        } else open()
    }
}

@Composable
private fun AlarmScreen(title: String, text: String, onSnooze: () -> Unit, onStart: () -> Unit) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1000) } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.6f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Alarm, null, tint = Color(0xFF9A9AA0), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Будильник", color = Color(0xFF9A9AA0), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
            Text(now.hm(), color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp))
            if (text.isNotBlank()) Text(text, color = Color(0xFF9A9AA0), fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF3B30)).clickable(onClick = onSnooze),
                contentAlignment = Alignment.Center,
            ) { Text("Отложить", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(14.dp))
            SwipeToStart(onStart)
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun SwipeToStart(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val shimmer = rememberInfiniteTransition(label = "sh").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(50)).background(Color(0xFF1F1F22))) {
        val thumb = 56.dp
        val maxPx = with(LocalDensity.current) { (maxWidth - thumb - 8.dp).toPx() }
        Text(
            "смахните, чтобы начать", color = Color.White, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.Center).padding(start = 40.dp).alpha(shimmer.value * (1f - offset.value / maxPx.coerceAtLeast(1f))),
        )
        Box(
            Modifier.padding(4.dp).offset { IntOffset(offset.value.roundToInt(), 0) }.size(thumb).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color.White, Color(0xFFE8E8E8))))
                .pointerInput(maxPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offset.value > maxPx * 0.8f) { offset.animateTo(maxPx); onDone() }
                                else offset.animateTo(0f)
                            }
                        },
                        onHorizontalDrag = { change, drag ->
                            change.consume()
                            scope.launch { offset.snapTo((offset.value + drag).coerceIn(0f, maxPx)) }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.PlayArrow, "Начать", tint = Color.Black, modifier = Modifier.size(30.dp)) }
    }
}
