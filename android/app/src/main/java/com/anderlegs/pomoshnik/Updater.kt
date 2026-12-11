package com.anderlegs.pomoshnik

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import java.io.File
import java.util.Locale

data class UpdateInfo(val build: Int, val apkUrl: String, val notes: String)

object Updater {
    private const val API = "https://api.github.com/repos/anderlegs/pomoshnik/releases/tags/android"

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val j = AI.getJson(API, mapOf("Accept" to "application/vnd.github+json")) as? JsonObject ?: return@withContext null
        val name = (j["name"] as? JsonPrimitive)?.contentOrNull ?: ""
        val build = Regex("(\\d+)\\)?\\s*$").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: return@withContext null
        val url = (j["assets"] as? JsonArray)?.mapNotNull { a ->
            ((a as? JsonObject)?.get("browser_download_url") as? JsonPrimitive)?.contentOrNull
        }?.firstOrNull { it.endsWith(".apk") } ?: return@withContext null
        val notes = (j["body"] as? JsonPrimitive)?.contentOrNull ?: ""
        if (build > BuildConfig.VERSION_CODE) UpdateInfo(build, url, notes) else null
    }

    suspend fun download(ctx: Context, info: UpdateInfo, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val f = File(ctx.cacheDir, "update.apk")
        AI.http.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) throw AIException("Ошибка загрузки ${r.code}")
            val body = r.body ?: throw AIException("Пустой файл")
            val total = body.contentLength().coerceAtLeast(1)
            body.byteStream().use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        progress((read.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        }
        f
    }

    /** Returns false if the user first has to allow installing from this app. */
    fun install(ctx: Context, f: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}

object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                ready = true
                pending?.let { speak(it) }
                pending = null
            }
        }
    }

    fun speak(text: String) {
        val clean = text.replace(Regex("```[\\s\\S]*?```"), " ").replace(Regex("[*_#`>]"), "").take(3900)
        if (!ready) { pending = clean; return }
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "pomo")
    }

    fun stop() { tts?.stop() }
    val speaking: Boolean get() = tts?.isSpeaking == true
}
