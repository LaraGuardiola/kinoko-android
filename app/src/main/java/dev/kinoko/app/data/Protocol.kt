package dev.kinoko.app.data

import org.json.JSONArray
import org.json.JSONObject

// The shapes of kinoko serve's protocol (kinoko/docs/protocol.md), read loosely: a field the
// computer adds later is ignored, a missing one gets a default.

enum class AgentState { STARTING, IDLE, RUNNING, EXITED;
    companion object {
        fun of(text: String): AgentState = when (text) {
            "idle" -> IDLE
            "running" -> RUNNING
            "exited" -> EXITED
            else -> STARTING
        }
    }
}

data class ImageData(val mime: String, val data: String)

data class TodoEntry(val text: String, val status: String)

data class AgentInfo(
    val id: String,
    /** "app": started from here (or another device); "terminal": a kinoko TUI linked to the hub. */
    val origin: String,
    val cwd: String,
    val project: String,
    val model: String,
    val state: AgentState,
    val session: String?,
    val title: String?,
    val started: Long,
    val activity: Long,
    val error: String?,
    /** How its last run ended: done, aborted, error, limit; null while one runs. */
    val ended: String? = null,
    /** The start of its last reply, one line. */
    val last: String? = null,
    /** A tool call waiting for the user's answer (Allow / Deny / For this session). */
    val approval: Approval? = null,
    /** Background shells running in it; null when none. */
    val jobs: Int? = null,
    /** Session driver kind ("kinoko" | "tmux" | "external" | "pty"). */
    val kind: String = "kinoko",
    /** Harness label ("kinoko", "opencode", "claude", "codex", "gemini", "bash", "tmux", ...). */
    val harness: String? = null,
    /** Whether remote input (`prompt`/`abort`) is supported (false for observe-only external PTYs). */
    val interactive: Boolean = true,
    val pid: Long? = null,
    val tty: String? = null,
    val pane: String? = null,
    /** Which paired PC owns this agent (populated client-side for multi-PC views). */
    val hostId: String = "",
    val hostName: String = "",
) {
    val terminal: Boolean get() = origin == "terminal" || origin == "discovered"
    val discovered: Boolean get() = origin == "discovered" || kind != "kinoko"

    /** Global unique key across multiple paired PCs. */
    val globalKey: String get() = if (hostId.isBlank()) id else "$hostId::$id"

    /** The model's name without its path and file extension. */
    val modelName: String get() = model.substringAfterLast('/').removeSuffix(".gguf")

    companion object {
        fun from(o: JSONObject, hostId: String = "", hostName: String = "") = AgentInfo(
            id = o.optString("id"),
            origin = o.optString("origin", "app"),
            cwd = o.optString("cwd"),
            project = o.optString("project"),
            model = o.optString("model"),
            state = AgentState.of(o.optString("state")),
            session = o.optStringOrNull("session"),
            title = o.optStringOrNull("title"),
            started = o.optLong("started"),
            activity = o.optLong("activity"),
            error = o.optStringOrNull("error"),
            ended = o.optStringOrNull("ended"),
            last = o.optStringOrNull("last"),
            approval = o.optJSONObject("approval")?.let(Approval::from),
            jobs = o.optInt("jobs", 0).takeIf { it > 0 },
            kind = o.optString("kind", "kinoko").ifBlank { "kinoko" },
            harness = o.optStringOrNull("harness"),
            interactive = o.optBoolean("interactive", true),
            pid = o.optLong("pid", 0L).takeIf { it > 0L },
            tty = o.optStringOrNull("tty"),
            pane = o.optStringOrNull("pane"),
            hostId = hostId,
            hostName = hostName,
        )
    }
}

data class ToolCall(val id: String, val name: String, val args: JSONObject) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("args", args)

    companion object {
        fun from(o: JSONObject) = ToolCall(o.optString("id"), o.optString("name"), o.optJSONObject("args") ?: JSONObject())
    }
}

/** A call an extension asked about: the agent waits until a client answers with `approve`. */
data class Approval(val id: String, val call: ToolCall, val reason: String) {
    /** What the user reads: a shell command as it is, any other tool by name and args. */
    val command: String get() {
        val shell = call.args.optStringOrNull("command") ?: call.args.optStringOrNull("cmd")
        return if (call.name == "bash" && shell != null) "$ $shell" else "${call.name} ${call.args}"
    }

    companion object {
        fun from(o: JSONObject): Approval? {
            val id = o.optStringOrNull("id") ?: return null
            return Approval(id, ToolCall.from(o.optJSONObject("call") ?: JSONObject()), o.optString("reason"))
        }
    }
}

data class Message(
    val id: String,
    val role: String,
    val content: String,
    val thinking: String?,
    val toolCalls: List<ToolCall>,
    val toolCallId: String?,
    val images: Int,
    val stop: String?,
    val diff: String? = null,
    val code: String? = null,
    val imagePayloads: List<ImageData> = emptyList(),
    val tokPerSec: Double? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("role", role)
        put("content", content)
        if (thinking != null) put("thinking", thinking)
        if (toolCalls.isNotEmpty()) put("toolCalls", JSONArray().apply { toolCalls.forEach { put(it.toJson()) } })
        if (toolCallId != null) put("toolCallId", toolCallId)
        if (imagePayloads.isNotEmpty()) {
            put("images", JSONArray().apply { imagePayloads.forEach { put(JSONObject().put("mime", it.mime).put("data", it.data)) } })
        } else if (images > 0) {
            put("images", JSONArray().apply { repeat(images) { put(JSONObject().put("mime", "image/png").put("data", "")) } })
        }
        if (diff != null) put("diff", diff)
        if (code != null) put("code", code)
        if (stop != null) put("stop", stop)
        if (tokPerSec != null && tokPerSec > 0.0) put("usage", JSONObject().put("tokPerSec", tokPerSec))
    }

    companion object {
        fun from(o: JSONObject): Message {
            val imgArr = o.optJSONArray("images").objects()
            val payloads = imgArr.mapNotNull { im ->
                val mime = im.optStringOrNull("mime") ?: return@mapNotNull null
                val data = im.optString("data")
                if (data.isNotBlank()) ImageData(mime, data) else null
            }
            return Message(
                id = o.optString("id"),
                role = o.optString("role"),
                content = o.optString("content"),
                thinking = o.optStringOrNull("thinking"),
                toolCalls = o.optJSONArray("toolCalls").objects().map(ToolCall::from),
                toolCallId = o.optStringOrNull("toolCallId"),
                images = imgArr.size,
                stop = o.optStringOrNull("stop"),
                diff = o.optStringOrNull("diff"),
                code = o.optStringOrNull("code"),
                imagePayloads = payloads,
                tokPerSec = o.optJSONObject("usage")
                    ?.optDouble("tokPerSec", Double.NaN)
                    ?.takeIf { !it.isNaN() && it > 0.0 },
            )
        }
    }
}

data class SessionSummary(val id: String, val title: String, val updated: Long)

data class Project(val cwd: String, val name: String, val updated: Long, val sessions: List<SessionSummary>) {
    companion object {
        fun from(o: JSONObject) = Project(
            cwd = o.optString("cwd"),
            name = o.optString("name"),
            updated = o.optLong("updated"),
            sessions = o.optJSONArray("sessions").objects().map { SessionSummary(it.optString("id"), it.optString("title"), it.optLong("updated")) },
        )
    }
}

/** A slash command the agent takes: "list" answers with items to act on, "run" does it at once. */
data class CommandInfo(val name: String, val description: String, val kind: String) {
    val lists: Boolean get() = kind == "list"
}

data class CommandItem(val name: String, val description: String, val current: Boolean, val off: Boolean, val installed: Boolean, val shared: Boolean)

data class CommandResult(val title: String?, val text: String?, val items: List<CommandItem>?, val hint: String?, val reset: Boolean, val clear: Boolean = false) {
    companion object {
        fun from(o: JSONObject) = CommandResult(
            title = o.optStringOrNull("title"),
            text = o.optStringOrNull("text"),
            items = o.optJSONArray("items")?.objects()?.map {
                CommandItem(it.optString("name"), it.optString("description"), it.optBoolean("current"), it.optBoolean("off"), it.optBoolean("installed"), it.optBoolean("shared"))
            },
            hint = o.optStringOrNull("hint"),
            reset = o.optBoolean("reset"),
            clear = o.optBoolean("clear"),
        )
    }
}

data class GpuInfo(
    val name: String,
    val vramUsedMb: Int,
    val vramTotalMb: Int,
    val utilPct: Int,
    val tempC: Int,
) {
    companion object {
        fun from(o: JSONObject?) = o?.let {
            GpuInfo(
                name = it.optString("name"),
                vramUsedMb = it.optInt("vramUsedMb", 0),
                vramTotalMb = it.optInt("vramTotalMb", 0),
                utilPct = it.optInt("utilPct", 0),
                tempC = it.optInt("tempC", 0),
            )
        }
    }
}

data class RamInfo(
    val usedMb: Int,
    val totalMb: Int,
) {
    companion object {
        fun from(o: JSONObject?) = o?.let {
            val total = it.optInt("totalMb", 0)
            if (total > 0) RamInfo(usedMb = it.optInt("usedMb", 0), totalMb = total) else null
        }
    }
}

data class SwitchingInfo(val to: String, val phase: String, val since: Long) {
    companion object {
        fun from(o: JSONObject?): SwitchingInfo? {
            if (o == null) return null
            val to = o.optString("to")
            val phase = o.optString("phase")
            if (to.isBlank() && phase.isBlank()) return null
            return SwitchingInfo(to, phase, o.optLong("since", 0L))
        }
    }
}

data class BackendInfo(
    val id: String,
    val label: String,
    val kind: String,
    val model: String,
    val baseUrl: String,
    val port: Int,
    val slots: Int,
    val contextWindow: Int,
    val gpuExclusive: Boolean,
    val active: Boolean,
    val loadedModel: String? = null,
    val loadedContext: Int = 0,
    val loadedSlots: Int = 0,
) {
    companion object {
        fun from(o: JSONObject) = BackendInfo(
            id = o.optString("id"),
            label = o.optString("label"),
            kind = o.optString("kind", "llm"),
            model = o.optString("model"),
            baseUrl = o.optString("baseUrl"),
            port = o.optInt("port", 0),
            slots = o.optInt("slots", 1),
            contextWindow = o.optInt("contextWindow", 0),
            gpuExclusive = o.optBoolean("gpuExclusive", true),
            active = o.optBoolean("active", false),
            loadedModel = o.optStringOrNull("loadedModel"),
            loadedContext = o.optInt("loadedContext", 0),
            loadedSlots = o.optInt("loadedSlots", 0),
        )
    }
}

data class BackendsState(
    val gpu: GpuInfo?,
    val ram: RamInfo? = null,
    val active: String?,
    val busy: Int,
    val switching: SwitchingInfo?,
    val backends: List<BackendInfo>,
) {
    companion object {
        fun from(o: JSONObject) = BackendsState(
            gpu = GpuInfo.from(o.optJSONObject("gpu")),
            ram = RamInfo.from(o.optJSONObject("ram")),
            active = o.optStringOrNull("active")?.takeIf { it.isNotBlank() },
            busy = o.optInt("busy", 0),
            switching = SwitchingInfo.from(o.optJSONObject("switching")),
            backends = o.optJSONArray("backends").objects().map(BackendInfo::from),
        )
    }
}

/** What the computer sends over the WebSocket. */
sealed interface Incoming {
    data class Hello(
        val version: String,
        val device: String,
        val agents: List<AgentInfo>,
        val lan: Lan? = null,
        val profile: String? = null,
        val hostName: String? = null,
        val attachedHarnesses: List<String> = emptyList(),
    ) : Incoming
    /** The profile in use changed on the computer: its mushroom. */
    data class Profile(val name: String?) : Incoming
    data class Agents(val agents: List<AgentInfo>) : Incoming
    data class Projects(val projects: List<Project>, val harnesses: List<String> = emptyList()) : Incoming
    /** The folders that complete a typed path. */
    data class Folders(val path: String, val folders: List<String>) : Incoming
    data class History(val agent: String, val info: AgentInfo?, val messages: List<Message>, val live: List<JSONObject>) : Incoming
    data class Event(val agent: String, val event: JSONObject) : Incoming
    data class Ok(val id: String?, val agent: AgentInfo?, val text: String?) : Incoming
    data class Commands(val agent: String, val commands: List<CommandInfo>) : Incoming
    data class Ran(val id: String?, val agent: String, val result: CommandResult) : Incoming
    data class Rendered(val id: String?, val lines: List<String>) : Incoming
    data class Backends(val state: BackendsState) : Incoming
    data class Error(val id: String?, val detail: String) : Incoming

    companion object {
        fun parse(text: String): Incoming? {
            val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
            val agents = { o.optJSONArray("agents").objects().map { AgentInfo.from(it) } }
            return when (o.optString("type")) {
                "hello" -> Hello(
                    o.optString("version"),
                    o.optJSONObject("device")?.optString("name") ?: "",
                    agents(),
                    Lan.from(o.optJSONObject("lan")),
                    o.optStringOrNull("profile"),
                    o.optJSONObject("host")?.optStringOrNull("name"),
                    o.optJSONArray("attachedHarnesses").strings(),
                )
                "profile" -> Profile(o.optStringOrNull("profile"))
                "agents" -> Agents(agents())
                "projects" -> Projects(
                    o.optJSONArray("projects").objects().map(Project::from),
                    o.optJSONArray("harnesses").strings(),
                )
                "folders" -> Folders(o.optString("path"), o.optJSONArray("folders")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList())
                "history" -> History(
                    o.optString("agent"),
                    o.optJSONObject("info")?.let { AgentInfo.from(it) },
                    o.optJSONArray("messages").objects().map(Message::from),
                    o.optJSONArray("live").objects(),
                )
                "event" -> o.optJSONObject("event")?.let { Event(o.optString("agent"), it) }
                "commands" -> Commands(o.optString("agent"), o.optJSONArray("commands").objects().map { CommandInfo(it.optString("name"), it.optString("description"), it.optString("kind")) })
                "rendered" -> Rendered(o.optStringOrNull("id"), o.optJSONArray("lines")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList())
                "backends" -> Backends(BackendsState.from(o))
                "command_result" -> Ran(o.optStringOrNull("id"), o.optString("agent"), CommandResult.from(o.optJSONObject("result") ?: JSONObject()))
                "ok" -> Ok(o.optStringOrNull("id"), o.optJSONObject("agent")?.let { AgentInfo.from(it) }, o.optStringOrNull("text"))
                "error" -> Error(o.optStringOrNull("id"), o.optString("detail", "refused"))
                else -> null
            }
        }
    }
}

/** The agents whose run ended between two lists: working before, not any more (or gone). */
fun ended(before: List<AgentInfo>, after: List<AgentInfo>): List<AgentInfo> {
    val was = before.associateBy { it.globalKey }
    return after.filter { was[it.globalKey]?.state == AgentState.RUNNING && it.state != AgentState.RUNNING }
}

/** The agents that started waiting for an answer between two lists (a new request, not one already seen). */
fun asking(before: List<AgentInfo>, after: List<AgentInfo>): List<AgentInfo> {
    val was = before.associate { it.globalKey to it.approval?.id }
    return after.filter { it.approval != null && was[it.globalKey] != it.approval.id }
}

/** The requests answered (or gone) between two lists: their ids. */
fun answered(before: List<AgentInfo>, after: List<AgentInfo>): List<String> {
    val now = after.mapNotNull { it.approval?.id }.toSet()
    return before.mapNotNull { it.approval?.id }.filter { it !in now }
}

/** The computer on the local network: its https address and its certificate's fingerprint (pinned). */
data class Lan(val url: String, val pin: String) {
    val ws: String get() = url.replaceFirst("https://", "wss://") + "/v1/ws"
    val host: String get() = url.substringAfter("://").substringBefore('/').substringBefore(':')

    companion object {
        /** `{"urls": [...], "fingerprint": "..."}` as hello and pairing send it. */
        fun from(o: JSONObject?): Lan? {
            val url = o?.optJSONArray("urls")?.optString(0)?.takeIf { it.startsWith("https://") } ?: return null
            val pin = o.optString("fingerprint").takeIf { it.isNotBlank() } ?: return null
            return Lan(url.trimEnd('/'), pin)
        }
    }
}

data class PairingLink(val url: String, val code: String, val lan: Lan? = null) {
    companion object {
        fun parse(text: String): PairingLink? {
            val trimmed = text.trim()
            if (!trimmed.startsWith("kinoko://pair?")) return null
            val params = trimmed.substringAfter('?').split('&').mapNotNull {
                val (k, v) = it.split('=', limit = 2).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
                k to java.net.URLDecoder.decode(v, "UTF-8")
            }.toMap()
            val url = params["u"]?.trimEnd('/') ?: return null
            val code = params["c"] ?: return null
            if (!url.startsWith("http://") && !url.startsWith("https://")) return null
            // The local network rides along when the computer listens there: its address and pin.
            val lan = params["l"]?.trimEnd('/')?.takeIf { it.startsWith("https://") }?.let { l -> params["f"]?.takeIf { it.isNotBlank() }?.let { Lan(l, it) } }
            return PairingLink(url, code, lan)
        }
    }
}

fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null

fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }
