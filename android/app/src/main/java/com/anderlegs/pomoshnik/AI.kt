package com.anderlegs.pomoshnik

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

enum class AIProvider(val title: String, val needsKey: Boolean, val keyUrl: String) {
    pollinations("Pollinations (без ключа)", false, "https://pollinations.ai"),
    openrouter("OpenRouter (free)", true, "https://openrouter.ai/keys"),
    groq("Groq", true, "https://console.groq.com/keys"),
    gemini("Google Gemini", true, "https://aistudio.google.com/apikey"),
}

data class AIModel(val id: String, val name: String)

class AIException(msg: String) : Exception(msg)

object AI {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .build()
    private val JSON_TYPE = "application/json".toMediaType()

    fun key(p: AIProvider) = Prefs.str("key_${p.name}")
    fun setKey(p: AIProvider, v: String) = Prefs.put("key_${p.name}", v.trim())

    private fun JsonElement?.obj() = this as? JsonObject
    private fun JsonElement?.arr() = this as? JsonArray
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.contentOrNull

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement = withContext(Dispatchers.IO) {
        val rb = Request.Builder().url(url)
        headers.forEach { (k, v) -> rb.header(k, v) }
        http.newCall(rb.build()).execute().use { r ->
            val body = r.body?.string() ?: ""
            if (!r.isSuccessful) throw AIException("Ошибка ${r.code}: ${body.take(200)}")
            AppJson.parseToJsonElement(body)
        }
    }

    suspend fun models(p: AIProvider): List<AIModel> = when (p) {
        AIProvider.pollinations -> {
            val list = runCatching {
                getJson("https://text.pollinations.ai/models").arr()!!.mapNotNull { e ->
                    val m = e.obj() ?: return@mapNotNull null
                    val name = m["name"].str() ?: return@mapNotNull null
                    val tier = m["tier"].str()
                    if (tier != null && tier != "anonymous") return@mapNotNull null
                    if ((m["audio"] as? JsonPrimitive)?.booleanOrNull == true) return@mapNotNull null
                    AIModel(name, m["description"].str() ?: name)
                }
            }.getOrElse { emptyList() }
            list.ifEmpty { listOf(AIModel("openai-fast", "OpenAI fast"), AIModel("openai", "OpenAI")) }
        }
        AIProvider.openrouter -> {
            getJson("https://openrouter.ai/api/v1/models").obj()?.get("data").arr().orEmpty().mapNotNull { e ->
                val m = e.obj() ?: return@mapNotNull null
                val id = m["id"].str() ?: return@mapNotNull null
                val outs = m["architecture"].obj()?.get("output_modalities").arr()?.mapNotNull { it.str() } ?: listOf("text")
                if (!outs.all { it == "text" }) return@mapNotNull null
                val pr = m["pricing"].obj()
                val free = id.endsWith(":free") || (pr?.get("prompt").str() == "0" && pr?.get("completion").str() == "0")
                if (!free) return@mapNotNull null
                AIModel(id, (m["name"].str() ?: id).replace(" (free)", ""))
            }.sortedBy { it.name }
        }
        AIProvider.groq -> {
            if (key(p).isEmpty()) throw AIException("Добавь ключ Groq в настройках")
            getJson("https://api.groq.com/openai/v1/models", mapOf("Authorization" to "Bearer ${key(p)}"))
                .obj()?.get("data").arr().orEmpty().mapNotNull { e ->
                    val id = e.obj()?.get("id").str() ?: return@mapNotNull null
                    if (Regex("whisper|tts|guard|orpheus|playai|distil").containsMatchIn(id)) null else AIModel(id, id)
                }.sortedBy { it.id }
        }
        AIProvider.gemini -> {
            if (key(p).isEmpty()) throw AIException("Добавь ключ Gemini в настройках")
            val k = URLEncoder.encode(key(p), "UTF-8")
            getJson("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200&key=$k")
                .obj()?.get("models").arr().orEmpty().mapNotNull { e ->
                    val m = e.obj() ?: return@mapNotNull null
                    val name = m["name"].str() ?: return@mapNotNull null
                    val methods = m["supportedGenerationMethods"].arr()?.mapNotNull { it.str() } ?: emptyList()
                    if ("generateContent" !in methods) return@mapNotNull null
                    val id = name.removePrefix("models/")
                    if (!Regex("gemini|gemma").containsMatchIn(id) || Regex("embedding|image|tts|audio|live").containsMatchIn(id)) return@mapNotNull null
                    AIModel(id, m["displayName"].str() ?: id)
                }.reversed()
        }
    }

    fun stream(p: AIProvider, model: String, messages: List<Pair<String, String>>): Flow<String> = flow {
        val req: Request
        if (p == AIProvider.gemini) {
            val k = URLEncoder.encode(key(p), "UTF-8")
            val sys = messages.firstOrNull { it.first == "system" }?.second ?: ""
            val body = buildJsonObject {
                putJsonArray("contents") {
                    messages.filter { it.first != "system" }.forEach { (role, text) ->
                        add(buildJsonObject {
                            put("role", if (role == "assistant") "model" else "user")
                            putJsonArray("parts") { add(buildJsonObject { put("text", text) }) }
                        })
                    }
                }
                putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", sys) }) } }
            }
            req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse&key=$k")
                .post(body.toString().toRequestBody(JSON_TYPE)).build()
        } else {
            val url = when (p) {
                AIProvider.openrouter -> "https://openrouter.ai/api/v1/chat/completions"
                AIProvider.groq -> "https://api.groq.com/openai/v1/chat/completions"
                else -> "https://text.pollinations.ai/openai"
            }
            val body = buildJsonObject {
                put("model", model)
                put("stream", true)
                put("messages", buildJsonArray {
                    messages.forEach { (role, text) -> add(buildJsonObject { put("role", role); put("content", text) }) }
                })
            }
            val rb = Request.Builder().url(url).post(body.toString().toRequestBody(JSON_TYPE))
            if (p.needsKey) rb.header("Authorization", "Bearer ${key(p)}")
            if (p == AIProvider.openrouter) {
                rb.header("HTTP-Referer", "https://anderlegs.github.io/pomoshnik")
                rb.header("X-Title", "Pomoshnik")
            }
            req = rb.build()
        }
        http.newCall(req).execute().use { r ->
            val src = r.body?.source() ?: throw AIException("Пустой ответ")
            if (!r.isSuccessful) throw AIException("Ошибка ${r.code}: ${src.readUtf8().take(300)}")
            while (true) {
                val line = src.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val d = line.removePrefix("data:").trim()
                if (d == "[DONE]") break
                val j = runCatching { AppJson.parseToJsonElement(d).obj() }.getOrNull() ?: continue
                j["error"].obj()?.let { throw AIException(it["message"].str() ?: "Ошибка модели") }
                val text = if (p == AIProvider.gemini) {
                    j["candidates"].arr()?.firstOrNull().obj()?.get("content").obj()?.get("parts").arr().orEmpty()
                        .filter { (it.obj()?.get("thought") as? JsonPrimitive)?.booleanOrNull != true }
                        .mapNotNull { it.obj()?.get("text").str() }.joinToString("")
                } else {
                    j["choices"].arr()?.firstOrNull().obj()?.get("delta").obj()?.get("content").str() ?: ""
                }
                if (text.isNotEmpty()) emit(text)
            }
        }
    }.flowOn(Dispatchers.IO)

    /** One-shot completion with the provider/model chosen on the AI tab. */
    suspend fun complete(system: String, user: String): String {
        val p = AIProvider.entries.firstOrNull { it.name == Prefs.str("ai_provider", AIProvider.pollinations.name) } ?: AIProvider.pollinations
        if (p.needsKey && key(p).isEmpty()) throw AIException("Добавь ключ ${p.title} в настройках или выбери Pollinations на вкладке ИИ")
        val m = Prefs.str("ai_model").ifEmpty { "openai-fast" }
        val sb = StringBuilder()
        stream(p, m, listOf("system" to system, "user" to user)).collect { sb.append(it) }
        return sb.toString().replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
    }

    fun systemPrompt(d: AppData): String {
        val now = LocalDateTime.now()
        val today = LocalDate.now()
        val f = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm", RU)
        val sb = StringBuilder("Сейчас: ${now.format(f)} (дата $today).")
        val tt = d.tasksOn(today)
        sb.append("\nЗадачи на сегодня: ").append(if (tt.isEmpty()) "нет" else tt.joinToString("; ") { "${it.time?.plus(" ") ?: ""}${it.title}${if (it.done) " (сделано)" else ""}" })
        val up = d.tasks.filter { !it.done && it.day > today.toString() }.sortedBy { it.day }.take(10)
        if (up.isNotEmpty()) sb.append("\nБлижайшие задачи: ").append(up.joinToString("; ") { "${it.day} ${it.title}" })
        sb.append("\nЦели: ").append(if (d.goals.isEmpty()) "нет" else d.goals.joinToString("; ") { g ->
            val all = d.tasks.filter { it.goalId == g.id }
            "${g.emoji} ${g.title} (${all.count { it.done }}/${all.size} задач)"
        })
        sb.append("\nПривычки: ").append(if (d.habits.isEmpty()) "нет" else d.habits.joinToString("; ") { "${it.title} ${it.count()}/${it.target} за ${if (it.weekly) "неделю" else "день"}" })
        d.moods[today.toString()]?.let { sb.append("\nНастроение сегодня: ${Moods.label.getOrElse(it) { "" }}") }
        val (inc, out) = d.monthTotals(today)
        sb.append("\nФинансы за месяц (${d.currency}): доход ${inc.toLong()}, расход ${out.toLong()}, остаток ${(inc - out).toLong()}.")
        val q = "```"
        return """
Ты — личный ИИ-помощник${if (d.name.isEmpty()) "" else " пользователя по имени ${d.name}"} в Android-приложении «Помощник». Помогаешь с рутиной, планированием дня, целями на жизнь, привычками, настроением и личными финансами. Отвечай по-русски, коротко, по делу и дружелюбно.
$sb

Ты можешь добавлять данные в приложение. Когда пользователь просит что-то добавить или ты предлагаешь план, вставь блоки строго в формате (один JSON на блок):
${q}action
{"type":"task","title":"Позвонить маме","date":"YYYY-MM-DD","time":"HH:MM","remind":true}
$q
Типы:
- task: {"type":"task","title":"...","date":"YYYY-MM-DD","time":"HH:MM","remind":true,"important":false,"goal":"название существующей цели","subtasks":["..."]} (time и goal необязательны)
- goal: {"type":"goal","title":"...","emoji":"💪"}
- habit: {"type":"habit","title":"...","emoji":"💧","weekly":false,"target":1}
- tx: {"type":"tx","kind":"in|out","amount":1000,"category":"...","note":"..."}
Категории расходов: ${MoneyCats.expense.joinToString(", ")}. Категории доходов: ${MoneyCats.income.joinToString(", ")}.
Пользователь сам нажмёт кнопку, чтобы подтвердить. Даты считай от текущей даты.
""".trim()
    }
}

sealed class Segment {
    data class Text(val text: String) : Segment()
    data class Action(val index: Int, val obj: JsonObject) : Segment()
}

fun parseSegments(s: String): List<Segment> {
    val out = mutableListOf<Segment>()
    var ai = 0
    s.split("```").forEachIndexed { i, p ->
        if (i % 2 == 1) {
            val lang = p.substringBefore('\n').trim()
            val body = if (p.contains('\n')) p.substringAfter('\n') else ""
            val obj = if (lang == "action") runCatching { AppJson.parseToJsonElement(body.trim()) as? JsonObject }.getOrNull() else null
            if (obj != null) out += Segment.Action(ai++, obj) else out += Segment.Text(body.trim('\n'))
        } else {
            val t = p.trim()
            if (t.isNotEmpty()) out += Segment.Text(t)
        }
    }
    return out
}

fun actionLabel(a: JsonObject, currency: String): String {
    fun s(k: String) = (a[k] as? JsonPrimitive)?.contentOrNull
    val title = s("title") ?: ""
    return when (s("type")) {
        "task" -> "Задача: $title" + (s("date")?.let { " · $it" } ?: "") + (s("time")?.let { " $it" } ?: "")
        "goal" -> "Цель: ${s("emoji") ?: "🎯"} $title"
        "habit" -> "Привычка: ${s("emoji") ?: "✨"} $title"
        "tx" -> "${if (s("kind") == "in") "Доход" else "Расход"}: ${formatMoney(s("amount")?.toDoubleOrNull() ?: 0.0, currency)} · ${s("category") ?: ""}"
        else -> "Действие"
    }
}
