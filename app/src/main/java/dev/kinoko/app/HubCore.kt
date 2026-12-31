package dev.kinoko.app

import android.app.Application
import android.os.Build
import dev.kinoko.app.data.AgentInfo
import dev.kinoko.app.data.AgentState
import dev.kinoko.app.data.BackendsState
import dev.kinoko.app.data.BloodCore
import dev.kinoko.app.data.CommandInfo
import dev.kinoko.app.data.CommandResult
import dev.kinoko.app.data.Connection
import dev.kinoko.app.data.Hub
import dev.kinoko.app.data.HubClient
import dev.kinoko.app.data.HubStore
import dev.kinoko.app.data.Incoming
import dev.kinoko.app.data.PairingLink
import dev.kinoko.app.data.Project
import dev.kinoko.app.data.Reading
import dev.kinoko.app.data.Route
import dev.kinoko.app.data.Transcript
import dev.kinoko.app.data.answered
import dev.kinoko.app.data.asking
import dev.kinoko.app.data.ended
import dev.kinoko.app.data.fetchHubFile
import dev.kinoko.app.data.pair
import dev.kinoko.app.data.unpair
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

private const val REFRESH = "refresh"

data class UiState(
    /** Primary paired PC (for backward compatibility); see `hosts` for all paired PCs. */
    val hub: Hub? = null,
    /** All paired PCs registered in Kinoko. */
    val hosts: List<Hub> = emptyList(),
    /** Live connection status per hostId. */
    val connections: Map<String, Connection> = emptyMap(),
    /** Active host filter in AgentsScreen: null = All PCs. */
    val selectedHostId: String? = null,
    /** True when the user opened PairScreen to register an additional PC. */
    val addingHost: Boolean = false,
    /** Merged sessions across all paired PCs, sorted by activity descending. */
    val agents: List<AgentInfo> = emptyList(),
    val profile: String? = null,
    val projects: List<Project> = emptyList(),
    val attachedHarnesses: List<String> = emptyList(),
    val projectsLoading: Boolean = false,
    val folders: Incoming.Folders? = null,
    /** Open agent globalKey (`hostId::agentId`). */
    val open: String? = null,
    val transcripts: Map<String, Transcript> = emptyMap(),
    /** Cached image bytes fetched via `/v1/file` for `read` tool image previews: key = "$globalKey|$path". */
    val toolImages: Map<String, ByteArray> = emptyMap(),
    val pairing: Boolean = false,
    val pairingError: String? = null,
    val commands: Map<String, List<CommandInfo>> = emptyMap(),
    val panel: CommandResult? = null,
    val panelCommand: String? = null,
    val panelArg: String = "",
    val commandBusy: Boolean = false,
    val rendered: Map<String, List<String>> = emptyMap(),
    val speech: Boolean = false,
    val speaker: Boolean = false,
    val backends: BackendsState? = null,
    val backendSwitching: Boolean = false,
    val bloodVersion: String = BloodCore.version,
)

fun blockKey(source: String, width: Int): String = "$width\u0000$source"

fun toolImageKey(agentGlobalKey: String, path: String): String = "$agentGlobalKey|$path"

/**
 * Reconciles hub-reported agent state with local transcript running state.
 * Discovered external/tmux harnesses (like OpenCode) never emit `run_end` or `ended`, so the
 * hub's polled state is authoritative; only native Kinoko agents use transcript running to bridge
 * brief `agents` vs streaming races before `ended` is reported.
 */
internal fun reconcileAgentState(agent: AgentInfo, transcriptRunning: Boolean): AgentInfo =
    if (!agent.discovered && agent.state == AgentState.IDLE && agent.ended == null && transcriptRunning) {
        agent.copy(state = AgentState.RUNNING)
    } else {
        agent
    }

class HubCore(private val app: Application, private val foreground: () -> Boolean) {
    private val viewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = HubStore(app)
    private val notifier = Notifier(app)
    private val prefs = app.getSharedPreferences("voice", android.content.Context.MODE_PRIVATE)

    private val clients = LinkedHashMap<String, HubClient>()
    private val clientJobs = LinkedHashMap<String, List<Job>>()
    private val agentsByHost = LinkedHashMap<String, List<AgentInfo>>()
    private val attachedHarnessesByHost = LinkedHashMap<String, List<String>>()
    private val inflightImages = HashSet<String>()
    @OptIn(ExperimentalCoroutinesApi::class)
    private val transcriptWorker = Dispatchers.Default.limitedParallelism(1)
    private val workingTranscripts = HashMap<String, Transcript>()
    private val dirtyTranscripts = HashSet<String>()
    private var flushJob: Job? = null

    private val _connection = MutableStateFlow<Connection>(Connection.Offline)
    val connection: StateFlow<Connection> = _connection

    private val initialHosts = store.loadAll()
    private val _state = MutableStateFlow(
        UiState(
            hub = initialHosts.firstOrNull(),
            hosts = initialHosts,
            speaker = prefs.getBoolean("speaker", false),
        ),
    )
    val state: StateFlow<UiState> = _state

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val voice = Voice(app, { activeRoute() }) { _messages.trySend(it) }
    private val reading = Reading()

    init {
        for (h in initialHosts) attachHostClient(h)
    }

    private fun hostKey(hostId: String, agentId: String): String = if (hostId.isBlank()) agentId else "$hostId::$agentId"

    private fun splitKey(globalKey: String): Pair<String, String> {
        val idx = globalKey.indexOf("::")
        return if (idx < 0) (_state.value.hub?.id.orEmpty() to globalKey) else (globalKey.substring(0, idx) to globalKey.substring(idx + 2))
    }

    private fun activeHostId(): String? {
        val s = _state.value
        if (s.open != null) return splitKey(s.open).first.takeIf { it.isNotBlank() }
        return s.selectedHostId ?: s.hosts.firstOrNull()?.id
    }

    private fun activeClient(): HubClient? = activeHostId()?.let { clients[it] } ?: clients.values.firstOrNull()

    private fun activeRoute(): Route? = activeClient()?.route

    private fun recomputeConnection() {
        val conns = _state.value.connections
        val picked = activeHostId()?.let { conns[it] }
            ?: conns.values.firstOrNull { it is Connection.Online }
            ?: conns.values.firstOrNull { it is Connection.Connecting }
            ?: conns.values.firstOrNull()
            ?: Connection.Offline
        _connection.value = picked
    }

    private fun attachHostClient(hub: Hub) {
        detachHostClient(hub.id)
        val c = HubClient(viewModelScope)
        clients[hub.id] = c
        val j1 = viewModelScope.launch { c.incoming.collect { receive(hub.id, it) } }
        val j2 = viewModelScope.launch {
            c.connection.collect { conn ->
                _state.update { it.copy(connections = it.connections + (hub.id to conn)) }
                recomputeConnection()
                if (conn is Connection.Online) {
                    val open = _state.value.open
                    if (open != null && splitKey(open).first == hub.id) attach(open)
                    c.route?.let { checkSpeech(it) }
                }
            }
        }
        clientJobs[hub.id] = listOf(j1, j2)
        c.connect(hub)
    }

    private fun detachHostClient(hostId: String) {
        clientJobs.remove(hostId)?.forEach { it.cancel() }
        clients.remove(hostId)?.disconnect()
        agentsByHost.remove(hostId)
        attachedHarnessesByHost.remove(hostId)
        _state.update { it.copy(connections = it.connections - hostId, attachedHarnesses = currentAttachedHarnesses()) }
        recomputeConnection()
    }

    private fun currentAttachedHarnesses(hostId: String? = activeHostId()): List<String> =
        (hostId?.let { attachedHarnessesByHost[it] } ?: attachedHarnessesByHost.values.firstOrNull()).orEmpty()

    private fun mergeAllAgents(): List<AgentInfo> =
        agentsByHost.values.flatten().distinctBy { it.globalKey }.sortedByDescending { it.activity }

    private fun tagAgents(hostId: String, raw: List<AgentInfo>): List<AgentInfo> {
        val hostName = _state.value.hosts.firstOrNull { it.id == hostId }?.displayName ?: hostId
        return raw.distinctBy { it.id }.map { it.copy(hostId = hostId, hostName = hostName) }
    }

    private fun flushTranscriptsSoon() {
        if (flushJob?.isActive == true) return
        flushJob = viewModelScope.launch {
            delay(40L)
            flushTranscriptsNow()
        }
    }

    private fun flushTranscriptsNow() {
        flushJob?.cancel()
        flushJob = null
        val snapshot: Map<String, Transcript> = synchronized(workingTranscripts) {
            if (dirtyTranscripts.isEmpty()) return
            val map = HashMap<String, Transcript>(dirtyTranscripts.size)
            for (k in dirtyTranscripts) workingTranscripts[k]?.let { map[k] = it }
            dirtyTranscripts.clear()
            map
        }
        if (snapshot.isNotEmpty()) {
            _state.update { it.copy(transcripts = it.transcripts + snapshot) }
        }
    }

    private fun clearStaleTranscriptRunning(agents: List<AgentInfo>): Map<String, Transcript> {
        val cleared = HashMap<String, Transcript>()
        synchronized(workingTranscripts) {
            for (a in agents) {
                val shouldClear = (a.discovered && a.state != AgentState.RUNNING) ||
                    (!a.discovered && a.state == AgentState.IDLE && a.ended != null)
                if (!shouldClear) continue
                val cur = workingTranscripts[a.globalKey]
                if (cur != null && cur.running) {
                    val idle = cur.copy(running = false, status = null)
                    workingTranscripts[a.globalKey] = idle
                    dirtyTranscripts.remove(a.globalKey)
                    cleared[a.globalKey] = idle
                }
            }
        }
        return cleared
    }

    private fun receive(hostId: String, msg: Incoming) {
        when (msg) {
            is Incoming.Hello -> {
                val hosts = _state.value.hosts
                val cur = hosts.firstOrNull { it.id == hostId }
                if (cur != null) {
                    val nextLan = msg.lan ?: cur.lan
                    val nextLabel = msg.hostName?.takeIf { it.isNotBlank() } ?: cur.label
                    if (nextLan != cur.lan || nextLabel != cur.label) {
                        val moved = cur.copy(lan = nextLan, label = nextLabel)
                        val updatedHosts = hosts.map { if (it.id == hostId) moved else it }
                        store.saveAll(updatedHosts)
                        clients[hostId]?.update(moved)
                        _state.update { it.copy(hosts = updatedHosts, hub = updatedHosts.firstOrNull()) }
                    }
                }
                agentsByHost[hostId] = tagAgents(hostId, msg.agents)
                attachedHarnessesByHost[hostId] = msg.attachedHarnesses
                val mergedHello = mergeAllAgents()
                val clearedHello = clearStaleTranscriptRunning(mergedHello)
                _state.update {
                    it.copy(
                        agents = mergedHello,
                        transcripts = if (clearedHello.isEmpty()) it.transcripts else it.transcripts + clearedHello,
                        profile = msg.profile ?: it.profile,
                        attachedHarnesses = currentAttachedHarnesses(),
                    )
                }
                sendTo(hostId, "backends") {}
            }
            is Incoming.Profile -> _state.update { it.copy(profile = msg.name) }
            is Incoming.Backends -> {
                _state.update { it.copy(backends = msg.state, backendSwitching = msg.state.switching != null) }
            }
            is Incoming.Agents -> {
                val prev = _state.value.agents
                agentsByHost[hostId] = tagAgents(hostId, msg.agents)
                val rawMerged = mergeAllAgents()
                val cleared = clearStaleTranscriptRunning(rawMerged)
                val merged = rawMerged.map { a ->
                    val trRun = synchronized(workingTranscripts) { workingTranscripts[a.globalKey]?.running == true }
                    reconcileAgentState(a, trRun)
                }
                if (!foreground()) ended(prev, merged).forEach(notifier::finished)
                if (!foreground()) asking(prev, merged).forEach(notifier::approval)
                answered(prev, merged).forEach(notifier::answered)
                _state.update {
                    it.copy(
                        agents = merged,
                        transcripts = if (cleared.isEmpty()) it.transcripts else it.transcripts + cleared,
                    )
                }
            }
            is Incoming.Projects -> {
                attachedHarnessesByHost[hostId] = msg.harnesses
                _state.update {
                    it.copy(
                        projects = msg.projects,
                        attachedHarnesses = currentAttachedHarnesses(hostId),
                        projectsLoading = false,
                    )
                }
            }
            is Incoming.Folders -> _state.update { it.copy(folders = msg) }
            is Incoming.History -> {
                val gk = hostKey(hostId, msg.agent)
                val infoState = msg.info?.state
                val running = infoState == AgentState.RUNNING
                viewModelScope.launch(transcriptWorker) {
                    val built = Transcript.of(msg.messages, msg.live, running)
                    synchronized(workingTranscripts) {
                        workingTranscripts[gk] = built
                        dirtyTranscripts.remove(gk)
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (infoState != null) {
                            agentsByHost[hostId] = agentsByHost[hostId].orEmpty().map {
                                if (it.globalKey == gk && it.state != AgentState.EXITED) it.copy(state = infoState) else it
                            }
                        }
                        _state.update { st ->
                            val nextAgents = if (infoState != null) {
                                st.agents.map { if (it.globalKey == gk && it.state != AgentState.EXITED) it.copy(state = infoState) else it }
                            } else st.agents
                            st.copy(agents = nextAgents, transcripts = st.transcripts + (gk to built))
                        }
                    }
                }
            }
            is Incoming.Event -> {
                val gk = hostKey(hostId, msg.agent)
                val s = _state.value
                if (s.speaker && s.speech && gk == s.open) reading.apply(msg.event).forEach(voice::read)
                val evType = msg.event.optString("type")
                val isDelta = evType == "message_delta" || evType == "thinking_delta"
                viewModelScope.launch(transcriptWorker) {
                    val updated = synchronized(workingTranscripts) {
                        val cur = workingTranscripts[gk] ?: _state.value.transcripts[gk] ?: Transcript()
                        val next = cur.apply(msg.event)
                        workingTranscripts[gk] = next
                        dirtyTranscripts.add(gk)
                        next
                    }
                    withContext(Dispatchers.Main.immediate) {
                        val syncedState = when {
                            evType == "run_end" -> AgentState.IDLE
                            updated.running -> AgentState.RUNNING
                            else -> null
                        }
                        if (isDelta) {
                            flushTranscriptsSoon()
                            if (syncedState != null) {
                                _state.update { st ->
                                    val curA = st.agents.firstOrNull { it.globalKey == gk }
                                    if (curA != null && curA.state != syncedState && curA.state != AgentState.EXITED) {
                                        st.copy(agents = st.agents.map { if (it.globalKey == gk) it.copy(state = syncedState) else it })
                                    } else st
                                }
                            }
                        } else {
                            synchronized(workingTranscripts) { dirtyTranscripts.remove(gk) }
                            _state.update { st ->
                                val nextAgents = if (syncedState != null) {
                                    st.agents.map { if (it.globalKey == gk && it.state != AgentState.EXITED) it.copy(state = syncedState) else it }
                                } else st.agents
                                st.copy(agents = nextAgents, transcripts = st.transcripts + (gk to updated))
                            }
                        }
                    }
                }
            }
            is Incoming.Ok -> msg.agent?.let { started ->
                val gk = hostKey(hostId, started.id)
                synchronized(workingTranscripts) { workingTranscripts[gk] = Transcript() }
                _state.update { it.copy(open = gk, transcripts = it.transcripts + (gk to Transcript())) }
                if (started.discovered) {
                    attach(gk)
                    loadCommands()
                }
            }
            is Incoming.Commands -> {
                val gk = hostKey(hostId, msg.agent)
                _state.update { it.copy(commands = it.commands + (gk to msg.commands)) }
            }
            is Incoming.Ran -> {
                val gk = hostKey(hostId, msg.agent)
                if (msg.id == REFRESH && _state.value.panel == null) return
                val r = msg.result
                _state.update { it.copy(commandBusy = false) }
                if (r.reset) {
                    synchronized(workingTranscripts) { workingTranscripts.remove(gk); dirtyTranscripts.remove(gk) }
                    _state.update { it.copy(transcripts = it.transcripts - gk, panel = null, panelCommand = null) }
                    attach(gk)
                }
                if (r.clear) {
                    synchronized(workingTranscripts) { workingTranscripts[gk] = Transcript(); dirtyTranscripts.remove(gk) }
                    _state.update { it.copy(transcripts = it.transcripts + (gk to Transcript())) }
                }
                if ((r.items != null || r.title != null) && !r.reset) {
                    _state.update { it.copy(panel = r) }
                } else if (_state.value.panelCommand == "jobs" && !r.reset && r.text != null) {
                    _state.update { it.copy(panel = r.copy(title = "Shells")) }
                } else {
                    _state.update { it.copy(panel = null, panelCommand = null) }
                    r.text?.let { _messages.trySend(it) }
                }
            }
            is Incoming.Rendered -> {
                val key = asked.remove(msg.id) ?: return
                _state.update { it.copy(rendered = it.rendered + (key to msg.lines)) }
            }
            is Incoming.Error -> {
                _state.update { st -> st.copy(commandBusy = false, backendSwitching = false, panelCommand = if (st.panel == null) null else st.panelCommand) }
                val key = asked.remove(msg.id)
                when {
                    key != null -> _state.update { it.copy(rendered = it.rendered + (key to emptyList())) }
                    msg.id?.startsWith("commands:") != true -> _messages.trySend(msg.detail)
                }
            }
        }
    }

    fun startAddHost() = _state.update { it.copy(addingHost = true, pairingError = null) }

    fun cancelAddHost() = _state.update { it.copy(addingHost = false, pairingError = null) }

    fun selectHost(hostId: String?) {
        _state.update { it.copy(selectedHostId = hostId, attachedHarnesses = currentAttachedHarnesses(hostId ?: it.hosts.firstOrNull()?.id)) }
        recomputeConnection()
    }

    fun pairWith(text: String) {
        val link = PairingLink.parse(text)
        if (link == null) {
            _state.update { it.copy(pairingError = "That is not a kinoko pairing code. Run `kinoko serve pair` on the computer.") }
            return
        }
        _state.update { it.copy(pairing = true, pairingError = null) }
        viewModelScope.launch {
            val name = "${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} ${Build.MODEL}".trim()
            pair(link, name).fold(
                onSuccess = { hub ->
                    val updated = (_state.value.hosts.filterNot { it.id == hub.id }) + hub
                    store.saveAll(updated)
                    _state.update {
                        it.copy(
                            hub = updated.firstOrNull(),
                            hosts = updated,
                            selectedHostId = if (updated.size > 1) hub.id else null,
                            addingHost = false,
                            pairing = false,
                        )
                    }
                    attachHostClient(hub)
                    HubService.start(app)
                },
                onFailure = { e -> _state.update { it.copy(pairing = false, pairingError = e.message ?: "could not reach ${link.url}") } },
            )
        }
    }

    fun pause() {
        clients.values.forEach { it.disconnect() }
    }

    fun resume() {
        for (h in _state.value.hosts) {
            val c = clients[h.id]
            if (c == null) attachHostClient(h)
            else if (c.connection.value is Connection.Offline) c.connect(h)
        }
    }

    val paired: Boolean get() = _state.value.hosts.isNotEmpty()

    fun forget(hostId: String? = null) {
        val targetId = hostId ?: activeHostId() ?: _state.value.hosts.firstOrNull()?.id ?: return
        val target = _state.value.hosts.firstOrNull { it.id == targetId } ?: return
        val remaining = _state.value.hosts.filterNot { it.id == targetId }
        detachHostClient(targetId)
        hush()
        if (remaining.isEmpty()) {
            HubService.stop(app)
            store.clear()
            _state.value = UiState(speaker = _state.value.speaker)
        } else {
            store.saveAll(remaining)
            _state.update {
                it.copy(
                    hub = remaining.firstOrNull(),
                    hosts = remaining,
                    selectedHostId = if (it.selectedHostId == targetId) null else it.selectedHostId,
                    open = if (it.open != null && splitKey(it.open).first == targetId) null else it.open,
                    agents = mergeAllAgents(),
                )
            }
        }
        viewModelScope.launch {
            val told = unpair(target)
            _messages.trySend(if (told) "${target.displayName} forgot this device too" else "Forgotten here. ${target.displayName} still lists it: kinoko serve revoke there")
        }
    }

    fun nudge() {
        clients.values.forEach { it.nudge() }
    }

    private fun sendTo(hostId: String?, type: String, build: JSONObject.() -> Unit = {}): Boolean {
        val c = hostId?.let { clients[it] } ?: activeClient()
        val sent = c?.send(JSONObject().put("type", type).apply(build)) != null
        if (!sent) _messages.trySend("Not connected to the computer")
        return sent
    }

    fun loadProjects(hostId: String? = null) {
        val target = hostId ?: activeHostId()
        _state.update { it.copy(projectsLoading = true) }
        if (!sendTo(target, "projects")) _state.update { it.copy(projectsLoading = false) }
    }

    fun findFolders(path: String, hostId: String? = null) = sendTo(hostId ?: activeHostId(), "folders") { put("path", path) }

    fun start(cwd: String, session: String? = null, harness: String? = null, hostId: String? = null) = sendTo(hostId ?: activeHostId(), "start") {
        put("cwd", cwd)
        if (session != null) put("session", session)
        if (!harness.isNullOrBlank() && harness != "kinoko") put("harness", harness)
    }

    fun open(agentGlobalKey: String) {
        hush()
        val normalized = if (agentGlobalKey.contains("::")) agentGlobalKey else {
            _state.value.agents.firstOrNull { it.id == agentGlobalKey }?.globalKey ?: hostKey(_state.value.hub?.id.orEmpty(), agentGlobalKey)
        }
        _state.update { it.copy(open = normalized, panel = null, panelCommand = null) }
        recomputeConnection()
        attach(normalized)
        loadCommands()
    }

    fun openJobs(agentGlobalKey: String) {
        open(agentGlobalKey)
        command("jobs", "")
    }

    fun loadCommands() {
        val open = _state.value.open ?: return
        val (hid, aid) = splitKey(open)
        sendTo(hid, "commands") {
            put("id", "commands:$aid")
            put("agent", aid)
        }
    }

    fun command(name: String, arg: String = "") {
        val open = _state.value.open ?: return
        val (hid, aid) = splitKey(open)
        val follow = if (name == "jobs") arg.removePrefix("stop ") else arg
        _state.update { it.copy(commandBusy = true, panelCommand = name, panelArg = follow) }
        val sent = sendTo(hid, "command") {
            put("agent", aid)
            put("name", name)
            put("arg", arg)
        }
        if (!sent) _state.update { it.copy(commandBusy = false) }
    }

    fun refreshPanel() {
        val s = _state.value
        val open = s.open ?: return
        val name = s.panelCommand ?: return
        val (hid, aid) = splitKey(open)
        clients[hid]?.send(JSONObject().put("type", "command").put("id", REFRESH).put("agent", aid).put("name", name).put("arg", s.panelArg))
    }

    fun closePanel() = _state.update { it.copy(panel = null, panelCommand = null) }

    private val asked = HashMap<String, String>()
    private var renders = 0

    fun render(source: String, width: Int) {
        val key = blockKey(source, width)
        if (key in _state.value.rendered || key in asked.values) return
        val id = "render:${++renders}"
        asked[id] = key
        val c = activeClient()
        if (c?.send(JSONObject().put("id", id).put("type", "render").put("text", source).put("width", width)) == null) asked.remove(id)
    }

    /** Fetches an image read by a tool from `/v1/file` so photos show in resumed history too. */
    fun loadToolImage(path: String) {
        val open = _state.value.open ?: return
        val key = toolImageKey(open, path)
        if (key in _state.value.toolImages || !inflightImages.add(key)) return
        val (hid, aid) = splitKey(open)
        val route = clients[hid]?.route ?: activeRoute()
        if (route == null) {
            inflightImages.remove(key)
            return
        }
        viewModelScope.launch {
            try {
                val bytes = fetchHubFile(route, aid, path)
                if (bytes != null) {
                    _state.update { it.copy(toolImages = it.toolImages + (key to bytes)) }
                }
            } finally {
                inflightImages.remove(key)
            }
        }
    }

    private fun attach(globalKey: String) {
        val (hid, aid) = splitKey(globalKey)
        sendTo(hid, "attach") { put("agent", aid) }
    }

    fun close() {
        hush()
        val open = _state.value.open ?: return
        val (hid, aid) = splitKey(open)
        _state.update { it.copy(open = null) }
        recomputeConnection()
        sendTo(hid, "detach") { put("agent", aid) }
    }

    fun say(text: String, files: List<Attachment> = emptyList()): Boolean {
        val open = _state.value.open ?: return false
        val (hid, aid) = splitKey(open)
        val running = _state.value.transcripts[open]?.running == true
        hush()
        val agent = _state.value.agents.firstOrNull { it.globalKey == open }
        val sent = sendTo(hid, if (running) "steer" else "prompt") {
            put("agent", aid)
            put("text", text)
            if (files.isNotEmpty()) put("files", filesJson(files))
        }
        if (sent && !running && agent?.discovered != true) {
            val nextTr = synchronized(workingTranscripts) {
                val cur = workingTranscripts[open] ?: _state.value.transcripts[open] ?: Transcript()
                val n = cur.copy(running = true, status = cur.status ?: "starting")
                workingTranscripts[open] = n
                n
            }
            _state.update { st ->
                st.copy(
                    agents = st.agents.map { if (it.globalKey == open && it.state != AgentState.EXITED) it.copy(state = AgentState.RUNNING) else it },
                    transcripts = st.transcripts + (open to nextTr),
                )
            }
        }
        return sent
    }

    fun followUp(text: String, files: List<Attachment> = emptyList()) {
        val open = _state.value.open ?: return
        val (hid, aid) = splitKey(open)
        hush()
        sendTo(hid, "follow_up") {
            put("agent", aid)
            put("text", text)
            if (files.isNotEmpty()) put("files", filesJson(files))
        }
    }

    private fun filesJson(files: List<Attachment>) = org.json.JSONArray().apply {
        for (f in files) put(JSONObject().put("name", f.name).put("mime", f.mime).put("data", android.util.Base64.encodeToString(f.bytes, android.util.Base64.NO_WRAP)))
    }

    fun abort() {
        hush()
        val open = _state.value.open ?: return
        val (hid, aid) = splitKey(open)
        sendTo(hid, "abort") { put("agent", aid) }
    }

    fun approve(agentGlobalKey: String, request: String, allow: Boolean, remember: Boolean = false): Boolean {
        val (hid, aid) = splitKey(agentGlobalKey)
        return sendTo(hid, "approve") {
            put("agent", aid)
            put("request", request)
            put("allow", allow)
            put("remember", remember)
        }
    }

    fun toggleSpeaker() {
        val on = !_state.value.speaker
        prefs.edit().putBoolean("speaker", on).apply()
        _state.update { it.copy(speaker = on) }
        if (!on) hush()
    }

    private fun hush() {
        voice.stop()
        reading.reset()
    }

    private fun checkSpeech(route: Route) {
        viewModelScope.launch {
            val can = withContext(Dispatchers.IO) {
                runCatching {
                    val request = Request.Builder().url("${route.url}/v1/speech").header("Authorization", "Bearer ${route.token}").build()
                    route.client.newCall(request).execute().use { res -> res.isSuccessful && JSONObject(res.body?.string().orEmpty()).optBoolean("available") }
                }.getOrDefault(false)
            }
            _state.update { it.copy(speech = can) }
        }
    }

    fun stop(agentGlobalKey: String) {
        val (hid, aid) = splitKey(agentGlobalKey)
        if (_state.value.open == agentGlobalKey) hush()
        if (sendTo(hid, "stop") { put("agent", aid) } && _state.value.open == agentGlobalKey) _state.update { it.copy(open = null) }
    }

    fun loadBackends() {
        val hid = activeHostId() ?: return
        sendTo(hid, "backends") {}
    }

    fun switchBackend(backendId: String, force: Boolean = false) {
        val open = _state.value.open
        val hid = if (open != null) splitKey(open).first else (activeHostId() ?: return)
        val aid = if (open != null) splitKey(open).second else null
        _state.update { it.copy(backendSwitching = true) }
        val sent = sendTo(hid, "backend_switch") {
            put("backend", backendId)
            put("force", force)
            put("waitMs", 25_000)
            put("updateDefault", true)
            if (!aid.isNullOrBlank()) put("agent", aid)
        }
        if (!sent) _state.update { it.copy(backendSwitching = false) }
    }

    fun stopBackend(force: Boolean = false) {
        val hid = activeHostId() ?: return
        _state.update { it.copy(backendSwitching = true) }
        val sent = sendTo(hid, "backend_stop") {
            put("force", force)
            put("waitMs", 15_000)
        }
        if (!sent) _state.update { it.copy(backendSwitching = false) }
    }
}
