package dev.kinoko.app.data

import org.json.JSONArray
import org.json.JSONObject

// Conversation state built by the native Blood core (`libkinoko_blood.so`) with a pure-Kotlin
// fallback when running on an ABI without a prebuilt `.so`.

sealed interface Item {
    val key: String
}

data class UserItem(override val key: String, val text: String, val images: Int = 0, val steer: Boolean = false) : Item

data class AssistantItem(override val key: String, val text: String, val thinking: String, val streaming: Boolean) : Item

data class ToolItem(
    override val key: String,
    val name: String,
    val summary: String,
    val output: String?,
    val running: Boolean,
    val kind: String = "other",
    val path: String? = null,
    val lang: String? = null,
    val command: String? = null,
    val pattern: String? = null,
    val code: String? = null,
    val lineCount: Int = 0,
    val diff: String? = null,
    val added: Int = 0,
    val removed: Int = 0,
    val exitCode: Int? = null,
    val images: List<ImageData> = emptyList(),
    val todos: List<TodoEntry> = emptyList(),
    val isImage: Boolean = false,
    val failedFlag: Boolean? = null,
) : Item {
    val failed: Boolean get() = failedFlag ?: (output?.startsWith("ERROR:") == true || (exitCode != null && exitCode != 0))
}

data class NoticeItem(override val key: String, val text: String, val tone: Tone) : Item {
    enum class Tone { INFO, WARN, ERROR }
}

data class Transcript(
    val items: List<Item> = emptyList(),
    val running: Boolean = false,
    /** What the agent is doing right now, in a few words; null when idle. */
    val status: String? = null,
    val queued: List<String> = emptyList(),
    private val seq: Int = 0,
    private val bloodJson: String? = null,
) {
    private fun next(prefix: String): Pair<String, Transcript> = "$prefix${seq + 1}" to copy(seq = seq + 1)

    private fun replaceLast(item: Item): Transcript = copy(items = items.dropLast(1) + item)

    private fun streaming(): Pair<AssistantItem, Transcript> {
        val last = items.lastOrNull()
        if (last is AssistantItem && last.streaming) return last to this
        val (key, t) = next("a")
        val item = AssistantItem(key, "", "", streaming = true)
        return item to t.copy(items = items + item)
    }

    private fun withTool(id: String, name: String, args: JSONObject?, change: (ToolItem) -> ToolItem): Transcript {
        val at = items.indexOfFirst { it is ToolItem && it.key == id }
        if (at < 0) {
            val created = change(ToolItem(id, name, summarize(name, args), null, running = false))
            return copy(items = items + created)
        }
        return copy(items = items.toMutableList().also { it[at] = change(it[at] as ToolItem) })
    }

    fun apply(event: JSONObject): Transcript {
        // Live tmux screen snapshots replace the previous snapshot in place instead of piling up.
        if (event.optString("type") == "message_end") {
            val msg = event.optJSONObject("message")
            val role = msg?.optString("role")
            val content = msg?.optString("content").orEmpty()
            if (role == "assistant" && content.contains("```console\n")) {
                val last = items.lastOrNull()
                if (last is AssistantItem && last.text.contains("```console\n")) {
                    return replaceLast(last.copy(text = content, streaming = false)).copy(bloodJson = null)
                }
            }
        }
        if (BloodCore.available) {
            val stateStr = bloodJson ?: toBloodStateJson()
            val updated = BloodCore.applyEventJson(stateStr, event.toString())
            if (updated != null) return fromBloodJson(updated)
        }
        return applyFallback(event)
    }

    private fun applyFallback(event: JSONObject): Transcript = when (event.optString("type")) {
        "run_start" -> {
            val prompt = event.optString("prompt")
            val last = items.lastOrNull { it is UserItem } as? UserItem
            val base = if (last != null && last.text == prompt && items.lastOrNull() == last) this else {
                val (key, t) = next("u")
                t.copy(items = items + UserItem(key, prompt))
            }
            base.copy(running = true, status = "starting", bloodJson = null)
        }
        "request_start" -> copy(status = "reading the prompt", bloodJson = null)
        "first_token" -> copy(status = "thinking", bloodJson = null)
        "thinking_delta" -> {
            val (item, t) = streaming()
            t.replaceLast(item.copy(thinking = item.thinking + event.optString("delta"))).copy(status = "thinking", bloodJson = null)
        }
        "message_delta" -> {
            val (item, t) = streaming()
            t.replaceLast(item.copy(text = item.text + event.optString("delta"))).copy(status = "writing", bloodJson = null)
        }
        "message_end" -> {
            val m = event.optJSONObject("message")?.let(Message::from)
            if (m == null || m.role != "assistant") this else {
                val last = items.lastOrNull()
                var t = if (last is AssistantItem && last.streaming) {
                    if (m.content.isBlank() && m.thinking.isNullOrBlank()) copy(items = items.dropLast(1))
                    else replaceLast(last.copy(text = m.content, thinking = m.thinking ?: last.thinking, streaming = false))
                } else if (m.content.isNotBlank()) {
                    val (key, n) = next("a")
                    n.copy(items = items + AssistantItem(key, m.content, m.thinking ?: "", streaming = false))
                } else this
                for (call in m.toolCalls) t = t.withTool(call.id, call.name, call.args) { it }
                t.copy(bloodJson = null)
            }
        }
        "tool_pending" -> copy(status = "writing a ${event.optString("name")} call", bloodJson = null)
        "tool_start" -> {
            val call = event.optJSONObject("call")?.let(ToolCall::from)
            if (call == null) this else withTool(call.id, call.name, call.args) { it.copy(running = true) }.copy(status = "running ${call.name}", bloodJson = null)
        }
        "tool_output" -> {
            val call = event.optJSONObject("call")?.let(ToolCall::from)
            if (call == null) this else withTool(call.id, call.name, call.args) {
                it.copy(
                    output = event.optString("output"),
                    diff = event.optStringOrNull("diff") ?: it.diff,
                    code = event.optStringOrNull("code") ?: it.code,
                )
            }.copy(bloodJson = null)
        }
        "tool_end" -> {
            val call = event.optJSONObject("call")?.let(ToolCall::from)
            if (call == null) this else withTool(call.id, call.name, call.args) { it.copy(running = false) }.copy(status = "thinking", bloodJson = null)
        }
        "queue_change" -> copy(queued = strings(event, "steer") + strings(event, "followUp"), bloodJson = null)
        "delivered" -> {
            val (key, t) = next("u")
            t.copy(items = items + UserItem(key, event.optString("text"), steer = true), bloodJson = null)
        }
        "compacting" -> copy(status = "summarising the history", bloodJson = null)
        "compacted" -> notice("the history was summarised to save room", NoticeItem.Tone.INFO)
        "retry" -> notice("retrying (${event.optInt("attempt")}/${event.optInt("of")}): ${event.optString("error")}", NoticeItem.Tone.WARN)
        "run_end" -> {
            val done = finish().copy(running = false, status = null, queued = emptyList(), bloodJson = null)
            when (event.optString("reason")) {
                "aborted" -> done.notice("stopped", NoticeItem.Tone.WARN)
                "error" -> done.notice(event.optString("detail").ifBlank { "the run failed" }, NoticeItem.Tone.ERROR)
                "limit" -> done.notice("stopped at a limit: ${event.optString("detail")}", NoticeItem.Tone.WARN)
                else -> done
            }
        }
        else -> this
    }

    private fun finish(): Transcript = copy(items = items.map {
        when {
            it is AssistantItem && it.streaming -> it.copy(streaming = false)
            it is ToolItem && it.running -> it.copy(running = false)
            else -> it
        }
    })

    private fun notice(text: String, tone: NoticeItem.Tone): Transcript {
        val (key, t) = next("n")
        return t.copy(items = items + NoticeItem(key, text, tone), bloodJson = null)
    }

    private fun toBloodStateJson(): String = JSONObject().apply {
        put("running", running)
        if (status != null) put("status", status)
        put("queued", JSONArray().apply { queued.forEach { put(it) } })
        put("seq", seq)
        put("items", JSONArray().apply {
            for (item in items) {
                when (item) {
                    is UserItem -> put(JSONObject().put("type", "user").put("key", item.key).put("text", item.text).put("images", item.images).put("steer", item.steer))
                    is AssistantItem -> put(JSONObject().put("type", "assistant").put("key", item.key).put("text", item.text).put("thinking", item.thinking).put("streaming", item.streaming))
                    is NoticeItem -> put(JSONObject().put("type", "notice").put("key", item.key).put("text", item.text).put("tone", item.tone.name.lowercase()))
                    is ToolItem -> put(JSONObject().apply {
                        put("type", "tool").put("key", item.key).put("name", item.name).put("kind", item.kind).put("summary", item.summary)
                        if (item.path != null) put("path", item.path)
                        if (item.lang != null) put("lang", item.lang)
                        if (item.command != null) put("command", item.command)
                        if (item.pattern != null) put("pattern", item.pattern)
                        if (item.code != null) put("code", item.code)
                        if (item.diff != null) put("diff", item.diff)
                        put("added", item.added).put("removed", item.removed)
                        if (item.output != null) put("output", item.output)
                        if (item.exitCode != null) put("exitCode", item.exitCode)
                        if (item.images.isNotEmpty()) put("images", JSONArray().apply { item.images.forEach { put(JSONObject().put("mime", it.mime).put("data", it.data)) } })
                        if (item.todos.isNotEmpty()) put("todos", JSONArray().apply { item.todos.forEach { put(JSONObject().put("text", it.text).put("status", it.status)) } })
                        if (item.isImage) put("isImage", true)
                        put("running", item.running).put("failed", item.failed)
                    })
                }
            }
        })
    }.toString()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Transcript) return false
        return items == other.items && running == other.running && status == other.status && queued == other.queued
    }

    override fun hashCode(): Int {
        var r = items.hashCode()
        r = 31 * r + running.hashCode()
        r = 31 * r + (status?.hashCode() ?: 0)
        r = 31 * r + queued.hashCode()
        return r
    }

    companion object {
        /** The conversation as the history gives it, then the run in progress replayed. */
        fun of(messages: List<Message>, live: List<JSONObject>, running: Boolean): Transcript {
            if (BloodCore.available) {
                val payload = JSONObject().apply {
                    put("messages", JSONArray().apply { messages.forEach { put(it.toJson()) } })
                    put("live", JSONArray().apply { live.forEach { put(it) } })
                    put("running", running)
                }.toString()
                val raw = BloodCore.buildTranscriptJson(payload)
                if (raw != null) return fromBloodJson(raw)
            }
            var t = Transcript()
            for (m in messages) {
                t = when (m.role) {
                    "user" -> if (m.content.startsWith("[kinoko]")) t else {
                        val (key, n) = t.next("u")
                        n.copy(items = n.items + UserItem(key, m.content, m.images))
                    }
                    "assistant" -> {
                        var n = t
                        if (m.content.isNotBlank() || !m.thinking.isNullOrBlank()) {
                            val (key, k) = n.next("a")
                            n = k.copy(items = k.items + AssistantItem(key, m.content, m.thinking ?: "", streaming = false))
                        }
                        for (call in m.toolCalls) n = n.withTool(call.id, call.name, call.args) { it }
                        if (m.stop == "aborted") n = n.notice("stopped", NoticeItem.Tone.WARN)
                        n
                    }
                    "tool" -> {
                        val id = m.toolCallId ?: ""
                        t.withTool(id, "tool", null) {
                            it.copy(output = m.content, diff = m.diff ?: it.diff, code = m.code ?: it.code, images = m.imagePayloads.ifEmpty { it.images }, running = false)
                        }
                    }
                    else -> t
                }
            }
            t = t.copy(running = running, status = if (running) "working" else null)
            for (event in live) t = t.applyFallback(event)
            return t
        }

        private fun fromBloodJson(raw: String): Transcript {
            val o = JSONObject(raw)
            val items = o.optJSONArray("items").objects().mapNotNull { it ->
                val key = it.optString("key")
                when (it.optString("type")) {
                    "user" -> UserItem(key, it.optString("text"), it.optInt("images"), it.optBoolean("steer"))
                    "assistant" -> AssistantItem(key, it.optString("text"), it.optString("thinking"), it.optBoolean("streaming"))
                    "notice" -> NoticeItem(
                        key,
                        it.optString("text"),
                        when (it.optString("tone")) {
                            "error" -> NoticeItem.Tone.ERROR
                            "warn" -> NoticeItem.Tone.WARN
                            else -> NoticeItem.Tone.INFO
                        },
                    )
                    "tool" -> ToolItem(
                        key = key,
                        name = it.optString("name", "tool"),
                        summary = it.optString("summary"),
                        output = it.optStringOrNull("output"),
                        running = it.optBoolean("running"),
                        kind = it.optString("kind", "other"),
                        path = it.optStringOrNull("path"),
                        lang = it.optStringOrNull("lang"),
                        command = it.optStringOrNull("command"),
                        pattern = it.optStringOrNull("pattern"),
                        code = it.optStringOrNull("code"),
                        lineCount = it.optInt("lineCount", 0),
                        diff = it.optStringOrNull("diff"),
                        added = it.optInt("added", 0),
                        removed = it.optInt("removed", 0),
                        exitCode = if (it.has("exitCode") && !it.isNull("exitCode")) it.optInt("exitCode") else null,
                        images = it.optJSONArray("images").objects().mapNotNull { im ->
                            val mime = im.optStringOrNull("mime") ?: return@mapNotNull null
                            val data = im.optString("data")
                            if (data.isNotBlank()) ImageData(mime, data) else null
                        },
                        todos = it.optJSONArray("todos").objects().map { td -> TodoEntry(td.optString("text"), td.optString("status", "pending")) },
                        isImage = it.optBoolean("isImage", false),
                        failedFlag = it.optBoolean("failed", false),
                    )
                    else -> null
                }
            }
            return Transcript(
                items = items,
                running = o.optBoolean("running"),
                status = o.optStringOrNull("status"),
                queued = strings(o, "queued"),
                seq = o.optInt("seq"),
                bloodJson = raw,
            )
        }

        private fun strings(o: JSONObject, key: String): List<String> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }
        }

        /** A tool call in one line: its path, command or pattern; the arguments otherwise. */
        fun summarize(name: String, args: JSONObject?): String {
            if (args == null) return ""
            BloodCore.summarizeTool(name, args.toString())?.let { return it }
            val pick = listOf("path", "cmd", "command", "pattern", "query", "url", "action").firstOrNull { args.has(it) && args.optString(it).isNotBlank() }
            val text = if (pick != null) args.optString(pick) else args.toString()
            return text.replace('\n', ' ').let { if (it.length > 160) it.take(159) + "…" else it }
        }
    }
}
