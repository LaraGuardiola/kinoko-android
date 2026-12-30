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
    /** Live or last measured decode speed in tokens per second; null when unknown. */
    val tokPerSec: Double? = null,
    private val firstTokenMs: Long = 0L,
    private val streamChars: Int = 0,
    private val seq: Int = 0,
) {
    private fun roundTps(v: Double): Double = kotlin.math.round(v * 10.0) / 10.0

    private fun withLiveSpeed(addedChars: Int, nowMs: Long = System.currentTimeMillis()): Transcript {
        if (addedChars <= 0) return this
        if (firstTokenMs == 0L) return copy(firstTokenMs = nowMs, streamChars = addedChars)
        val total = streamChars + addedChars
        val elapsedMs = nowMs - firstTokenMs
        if (elapsedMs < 350L || total < 8) return copy(streamChars = total)
        val est = (total.toDouble() / 3.8) / (elapsedMs.toDouble() / 1000.0)
        return copy(streamChars = total, tokPerSec = if (est > 0.0 && est < 2000.0) roundTps(est) else tokPerSec)
    }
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
        val resolvedId = id.ifBlank { "t${seq + 1}" }
        val at = items.indexOfFirst { it is ToolItem && it.key == resolvedId }
        if (at < 0) {
            val base = buildSingleToolViaBlood(resolvedId, name, args, null)
                ?: ToolItem(resolvedId, name, summarize(name, args), null, running = false)
            val created = change(base)
            return copy(items = items + created, seq = if (id.isBlank()) seq + 1 else seq)
        }
        val prev = items[at] as ToolItem
        val nextItem = change(prev)
        return copy(items = items.toMutableList().also { it[at] = nextItem })
    }

    /**
     * O(1) incremental event application: never re-serializes the full conversation history through
     * JNI per token (avoiding O(N^2) work and 5s ANRs on long sessions). Rich tool metadata is
     * still computed by the native Blood core on just the single affected tool call (~1-4 KB).
     */
    fun apply(event: JSONObject): Transcript = when (event.optString("type")) {
        "run_start" -> {
            val prompt = event.optString("prompt")
            val last = items.lastOrNull { it is UserItem } as? UserItem
            val base = if (last != null && last.text == prompt && items.lastOrNull() == last) this else {
                val (key, t) = next("u")
                t.copy(items = items + UserItem(key, prompt))
            }
            base.copy(running = true, status = "starting")
        }
        "request_start" -> copy(running = true, status = "reading the prompt", firstTokenMs = 0L, streamChars = 0)
        "prefill" -> {
            val done = event.optLong("done", 0L)
            val total = event.optLong("total", 0L)
            val label = if (total > 0L) {
                val pct = ((done * 100L) / total).coerceIn(0L, 100L)
                "reading the prompt ($pct%)"
            } else {
                "reading the prompt"
            }
            copy(running = true, status = label)
        }
        "first_token" -> copy(running = true, status = "thinking", firstTokenMs = System.currentTimeMillis(), streamChars = 0)
        "thinking_delta" -> {
            val delta = event.optString("delta")
            if (delta.isEmpty()) copy(running = true, status = "thinking") else {
                val (item, t) = streaming()
                t.replaceLast(item.copy(thinking = item.thinking + delta))
                    .copy(running = true, status = "thinking")
                    .withLiveSpeed(delta.length)
            }
        }
        "message_delta" -> {
            val delta = event.optString("delta")
            if (delta.isEmpty()) copy(running = true, status = "writing") else {
                val (item, t) = streaming()
                t.replaceLast(item.copy(text = item.text + delta))
                    .copy(running = true, status = "writing")
                    .withLiveSpeed(delta.length)
            }
        }
        "message_end" -> {
            val m = event.optJSONObject("message")?.let(Message::from)
            if (m == null) this
            else if (m.role == "user") {
                if (m.content.startsWith("[kinoko]")) this
                else {
                    val last = items.lastOrNull()
                    if (last is UserItem && last.text == m.content) this
                    else {
                        val (key, n) = next("u")
                        n.copy(items = items + UserItem(key, m.content, m.images))
                    }
                }
            } else if (m.role != "assistant") this else {
                // Live tmux screen snapshots replace the previous snapshot in place instead of piling up.
                val last = items.lastOrNull()
                if (m.content.contains("```console\n") && last is AssistantItem && last.text.contains("```console\n")) {
                    replaceLast(last.copy(text = m.content, streaming = false))
                } else {
                    var t = if (last is AssistantItem && last.streaming) {
                        if (m.content.isBlank() && m.thinking.isNullOrBlank()) copy(items = items.dropLast(1))
                        else replaceLast(last.copy(text = m.content, thinking = m.thinking ?: last.thinking, streaming = false))
                    } else if (m.content.isNotBlank() || !m.thinking.isNullOrBlank()) {
                        val (key, n) = next("a")
                        n.copy(items = items + AssistantItem(key, m.content, m.thinking ?: "", streaming = false))
                    } else this
                    for (call in m.toolCalls) t = t.withTool(call.id, call.name, call.args) { it }
                    val exactTps = m.tokPerSec?.let(::roundTps)
                    t.copy(tokPerSec = exactTps ?: t.tokPerSec, firstTokenMs = 0L, streamChars = 0)
                }
            }
        }
        "tool_pending" -> copy(running = true, status = "writing a ${event.optString("name")} call")
        "tool_start" -> {
            val call = event.optJSONObject("call")?.let(ToolCall::from)
            if (call == null) this else withTool(call.id, call.name, call.args) { prev ->
                val enriched = buildSingleToolViaBlood(prev.key, call.name, call.args, null)
                (enriched ?: prev).copy(
                    output = prev.output,
                    diff = enriched?.diff ?: prev.diff,
                    code = enriched?.code ?: prev.code,
                    running = true,
                )
            }.copy(running = true, status = formatToolStatus(call.name, call.args))
        }
        "tool_output" -> {
            val call = event.optJSONObject("call")?.let(ToolCall::from)
            if (call == null) this else withTool(call.id, call.name, call.args) { prev ->
                val enriched = buildSingleToolViaBlood(prev.key, call.name, call.args, event)
                if (enriched != null) {
                    enriched.copy(
                        summary = enriched.summary.ifBlank { prev.summary },
                        path = enriched.path ?: prev.path,
                        lang = enriched.lang ?: prev.lang,
                        command = enriched.command ?: prev.command,
                        pattern = enriched.pattern ?: prev.pattern,
                        code = enriched.code ?: prev.code,
                        lineCount = if (enriched.lineCount > 0) enriched.lineCount else prev.lineCount,
                        diff = enriched.diff ?: prev.diff,
                        added = if (enriched.added > 0 || enriched.removed > 0) enriched.added else prev.added,
                        removed = if (enriched.added > 0 || enriched.removed > 0) enriched.removed else prev.removed,
                        todos = enriched.todos.ifEmpty { prev.todos },
                        images = enriched.images.ifEmpty { prev.images },
                        isImage = enriched.isImage || prev.isImage,
                        running = prev.running,
                    )
                } else {
                    prev.copy(
                        output = event.optString("output"),
                        diff = event.optStringOrNull("diff") ?: prev.diff,
                        code = event.optStringOrNull("code") ?: prev.code,
                    )
                }
            }.copy(running = true)
        }
        "tool_end" -> {
            val call = event.optJSONObject("call")?.let(ToolCall::from)
            if (call == null) this else withTool(call.id, call.name, call.args) { it.copy(running = false) }.copy(running = true, status = "thinking")
        }
        "queue_change" -> copy(queued = strings(event, "steer") + strings(event, "followUp"))
        "delivered" -> {
            val (key, t) = next("u")
            t.copy(items = items + UserItem(key, event.optString("text"), steer = true), running = true)
        }
        "compacting" -> {
            val done = event.optLong("done", 0L)
            val total = event.optLong("total", 0L)
            val label = if (total > 0L) "summarising the history ($done/$total)" else "summarising the history"
            copy(running = true, status = label)
        }
        "compacted" -> notice("the history was summarised to save room", NoticeItem.Tone.INFO).copy(running = true, status = "thinking")
        "approval_request" -> copy(running = true, status = "waiting for approval")
        "approval_end" -> copy(running = true, status = "thinking")
        "retry" -> notice("retrying (${event.optInt("attempt")}/${event.optInt("of")}): ${event.optString("error")}", NoticeItem.Tone.WARN)
            .copy(running = true, status = "retrying (${event.optInt("attempt")}/${event.optInt("of")})")
        "run_end" -> {
            val done = finish().copy(running = false, status = null, queued = emptyList(), firstTokenMs = 0L, streamChars = 0)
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
        return t.copy(items = items + NoticeItem(key, text, tone))
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Transcript) return false
        return items == other.items && running == other.running && status == other.status && queued == other.queued && tokPerSec == other.tokPerSec
    }

    override fun hashCode(): Int {
        var r = items.hashCode()
        r = 31 * r + running.hashCode()
        r = 31 * r + (status?.hashCode() ?: 0)
        r = 31 * r + queued.hashCode()
        r = 31 * r + (tokPerSec?.hashCode() ?: 0)
        return r
    }

    companion object {
        /** Ensures LazyColumn keys are strictly unique even if an upstream server repeats a toolCallId. */
        private fun ensureUniqueKeys(items: List<Item>): List<Item> {
            val seen = HashSet<String>(items.size)
            var changed = false
            val out = ArrayList<Item>(items.size)
            for (i in items.indices) {
                val item = items[i]
                val base = item.key.ifBlank { "item_$i" }
                if (seen.add(base)) {
                    if (base == item.key) out.add(item) else {
                        changed = true
                        out.add(rekey(item, base))
                    }
                } else {
                    changed = true
                    var n = 2
                    var candidate = "${base}#$n"
                    while (!seen.add(candidate)) {
                        n++
                        candidate = "${base}#$n"
                    }
                    out.add(rekey(item, candidate))
                }
            }
            return if (changed) out else items
        }

        private fun rekey(item: Item, key: String): Item = when (item) {
            is UserItem -> item.copy(key = key)
            is AssistantItem -> item.copy(key = key)
            is ToolItem -> item.copy(key = key)
            is NoticeItem -> item.copy(key = key)
        }

        /** Runs the native Blood core on a tiny single-tool slice so live tool cards get full rich metadata in <0.1ms. */
        private fun buildSingleToolViaBlood(id: String, name: String, args: JSONObject?, outputEvent: JSONObject?): ToolItem? {
            if (!BloodCore.available) return null
            val callObj = JSONObject().put("id", id).put("name", name).put("args", args ?: JSONObject())
            val msgs = JSONArray()
            msgs.put(JSONObject().put("id", "m1").put("role", "assistant").put("content", "").put("toolCalls", JSONArray().put(callObj)))
            if (outputEvent != null) {
                val tm = JSONObject()
                    .put("id", "m2")
                    .put("role", "tool")
                    .put("toolCallId", id)
                    .put("content", outputEvent.optString("output"))
                outputEvent.optStringOrNull("diff")?.let { tm.put("diff", it) }
                outputEvent.optStringOrNull("code")?.let { tm.put("code", it) }
                outputEvent.optJSONArray("images")?.let { tm.put("images", it) }
                msgs.put(tm)
            }
            val payload = JSONObject().put("messages", msgs).put("live", JSONArray()).put("running", false).toString()
            val raw = BloodCore.buildTranscriptJson(payload) ?: return null
            return runCatching { fromBloodJson(raw).items.filterIsInstance<ToolItem>().firstOrNull() }.getOrNull()
        }

        /** The conversation as the history gives it, then the run in progress replayed. */
        fun of(messages: List<Message>, live: List<JSONObject>, running: Boolean): Transcript {
            val liveTps = live.lastOrNull {
                it.optString("type") == "message_end" &&
                    (it.optJSONObject("message")?.optJSONObject("usage")?.optDouble("tokPerSec", Double.NaN)?.let { v -> !v.isNaN() && v > 0.0 } == true)
            }?.optJSONObject("message")?.optJSONObject("usage")?.optDouble("tokPerSec", Double.NaN)
            val histTps = liveTps ?: messages.lastOrNull { it.role == "assistant" && it.tokPerSec != null }?.tokPerSec
            val roundedHistTps = histTps?.takeIf { !it.isNaN() && it > 0.0 }?.let { kotlin.math.round(it * 10.0) / 10.0 }
            if (BloodCore.available) {
                val payload = JSONObject().apply {
                    put("messages", JSONArray().apply { messages.forEach { put(it.toJson()) } })
                    put("live", JSONArray().apply { live.forEach { put(it) } })
                    put("running", running)
                }.toString()
                val raw = BloodCore.buildTranscriptJson(payload)
                if (raw != null) {
                    val parsed = runCatching { fromBloodJson(raw) }.getOrNull()
                    if (parsed != null) return parsed.copy(tokPerSec = roundedHistTps ?: parsed.tokPerSec)
                }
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
                        if (m.tokPerSec != null && m.tokPerSec > 0.0) n = n.copy(tokPerSec = kotlin.math.round(m.tokPerSec * 10.0) / 10.0)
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
            t = t.copy(running = running, status = if (running) "working" else null, tokPerSec = roundedHistTps ?: t.tokPerSec)
            for (event in live) t = t.apply(event)
            return t.copy(items = ensureUniqueKeys(t.items))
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
                items = ensureUniqueKeys(items),
                running = o.optBoolean("running"),
                status = o.optStringOrNull("status"),
                queued = strings(o, "queued"),
                seq = o.optInt("seq"),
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

        fun formatToolStatus(name: String, args: JSONObject?): String {
            val lower = name.lowercase()
            val path = args?.optString("path").orEmpty().ifBlank { args?.optString("file").orEmpty() }
            val leaf = path.substringAfterLast('/').take(28)
            fun clip(s: String, n: Int): String = s.replace('\n', ' ').trim().let { if (it.length <= n) it else it.take(n - 1) + "…" }
            return when {
                lower == "read" -> if (leaf.isNotBlank()) "reading $leaf" else "running read"
                lower == "edit" -> if (leaf.isNotBlank()) "editing $leaf" else "running edit"
                lower == "write" -> if (leaf.isNotBlank()) "writing $leaf" else "running write"
                lower == "search" || lower == "grep" || lower == "find" -> {
                    val q = args?.optString("pattern").orEmpty().ifBlank { args?.optString("query").orEmpty() }
                    if (q.isNotBlank()) "searching ${clip(q, 24)}" else "running search"
                }
                lower == "bash" || lower == "shell" -> {
                    val cmd = args?.optString("command").orEmpty().ifBlank { args?.optString("cmd").orEmpty() }
                    if (cmd.isNotBlank()) "running bash · ${clip(cmd, 26)}" else "running bash"
                }
                lower == "todo" || lower == "plan" -> "updating plan"
                else -> "running $name"
            }
        }
    }
}
