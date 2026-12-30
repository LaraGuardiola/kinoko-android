package dev.kinoko.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kinoko.app.data.AgentInfo
import dev.kinoko.app.data.AgentState
import dev.kinoko.app.data.BackendsState
import dev.kinoko.app.data.Connection
import dev.kinoko.app.data.Hub
import dev.kinoko.app.data.Incoming
import dev.kinoko.app.data.Project
import kotlinx.coroutines.delay

fun ago(ms: Long): String {
    if (ms <= 0) return ""
    val s = (System.currentTimeMillis() - ms) / 1000
    return when {
        s < 45 -> "now"
        s < 3600 -> "${s / 60 + if (s % 60 >= 30) 1 else 0}m"
        s < 86_400 -> "${s / 3600}h"
        else -> "${s / 86_400}d"
    }
}

@Composable
fun ConnectionDot(connection: Connection) {
    val color by animateColorAsState(
        when (connection) {
            is Connection.Online -> Kinoko.mint
            is Connection.Connecting -> Kinoko.honey
            else -> Kinoko.coral
        },
        label = "connection",
    )
    Box(
        Modifier
            .size(12.dp)
            .background(color.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
    }
}

@Composable
fun StateDot(state: AgentState) {
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(0.4f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
    val color = when (state) {
        AgentState.RUNNING -> Kinoko.coral
        AgentState.IDLE -> Kinoko.mint
        AgentState.STARTING -> Kinoko.honey
        AgentState.EXITED -> Kinoko.faint
    }
    Box(
        Modifier
            .size(14.dp)
            .alpha(if (state == AgentState.RUNNING || state == AgentState.STARTING) pulse.value else 1f)
            .background(color.copy(alpha = if (state == AgentState.EXITED) 0.12f else 0.24f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AgentsScreen(
    host: String,
    connection: Connection,
    hosts: List<Hub> = emptyList(),
    connections: Map<String, Connection> = emptyMap(),
    selectedHostId: String? = null,
    onSelectHost: (String?) -> Unit = {},
    onAddHost: () -> Unit = {},
    bloodVersion: String = "",
    agents: List<AgentInfo>,
    profile: String?,
    projects: List<Project>,
    attachedHarnesses: List<String> = emptyList(),
    projectsLoading: Boolean,
    folders: Incoming.Folders?,
    onFolders: (String) -> Unit,
    onOpen: (String) -> Unit,
    onOpenJobs: (String) -> Unit = onOpen,
    onStop: (String) -> Unit,
    onLoadProjects: () -> Unit,
    onStart: (cwd: String, session: String?, harness: String?) -> Unit,
    onForget: () -> Unit,
    backends: BackendsState? = null,
    backendSwitching: Boolean = false,
    onRefreshBackends: () -> Unit = {},
    onSwitchBackend: (String, Boolean) -> Unit = { _, _ -> },
    onStopBackend: (Boolean) -> Unit = {},
) {
    var sheet by remember { mutableStateOf(false) }
    var backendSheet by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var selectedHarness by remember { mutableStateOf<String?>(null) }
    val hostAgents = remember(agents, selectedHostId) {
        if (selectedHostId == null) agents else agents.filter { it.hostId == selectedHostId }
    }
    val harnesses = remember(hostAgents) {
        hostAgents.mapNotNull { it.harness?.lowercase()?.takeIf { h -> h.isNotBlank() } }.distinct()
    }
    LaunchedEffect(harnesses) {
        if (selectedHarness != null && selectedHarness !in harnesses) selectedHarness = null
    }
    val visibleAgents = remember(hostAgents, selectedHarness) {
        if (selectedHarness == null) hostAgents else hostAgents.filter { it.harness?.equals(selectedHarness, ignoreCase = true) == true }
    }
    val multiHost = hosts.size > 1

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column(Modifier.background(Kinoko.night.copy(alpha = 0.72f))) {
                TopAppBar(
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Kinoko",
                                    style = TextStyle(
                                        fontFamily = StudioSans,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 26.sp,
                                        letterSpacing = (-0.7).sp,
                                        brush = Kinoko.brandBrush,
                                    ),
                                )
                                Mushroom(profile, Modifier.padding(start = 6.dp).size(32.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ConnectionDot(connection)
                                Text(
                                    " " + when (connection) {
                                        is Connection.Online -> if (connection.local) "$host · LAN" else host
                                        is Connection.Connecting -> "connecting…"
                                        Connection.Unpaired -> "this phone is no longer paired"
                                        Connection.Offline -> "offline"
                                    },
                                    fontFamily = StudioMono,
                                    fontSize = 11.sp,
                                    color = if (connection is Connection.Online) Kinoko.mint else Kinoko.muted,
                                )
                            }
                        }
                    },
                    actions = {
                        GpuStatusPill(
                            backends = backends,
                            switching = backendSwitching,
                            onClick = { backendSheet = true; onRefreshBackends() },
                            modifier = Modifier.padding(end = 2.dp),
                        )
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "menu", tint = Kinoko.text2) }
                            DropdownMenu(menu, { menu = false }, containerColor = Kinoko.panel) {
                                DropdownMenuItem(
                                    text = { Text("Add another PC", color = Kinoko.lavender, fontWeight = FontWeight.SemiBold) },
                                    onClick = { menu = false; onAddHost() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Forget this computer", color = Kinoko.coral) },
                                    onClick = { menu = false; onForget() },
                                )
                                if (bloodVersion.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(bloodVersion, fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.faint) },
                                        onClick = { menu = false },
                                        enabled = false,
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
                if (hosts.isNotEmpty()) {
                    HostStrip(hosts, connections, selectedHostId, onSelectHost, onAddHost)
                }
                if (harnesses.size > 1) {
                    HarnessStrip(harnesses, selectedHarness) { selectedHarness = it }
                }
                HorizontalDivider(color = Kinoko.line, thickness = 1.dp)
            }
        },
        floatingActionButton = {
            Row(
                Modifier
                    .shadow(14.dp, RoundedCornerShape(16.dp), ambientColor = Kinoko.coral, spotColor = Kinoko.coral)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Kinoko.primaryBrush)
                    .clickable { sheet = true; onLoadProjects() }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Add, null, tint = Kinoko.onAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "New session",
                    fontFamily = StudioSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Kinoko.onAccent,
                )
            }
        },
    ) { padding ->
        if (visibleAgents.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Kinoko.card)
                        .background(Kinoko.heroBrush)
                        .border(1.dp, Kinoko.line2, RoundedCornerShape(22.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "No sessions running",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Kinoko.text,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Start one in any project or open kinoko in a terminal — every paired PC appears here.",
                        color = Kinoko.text2,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                items(visibleAgents, key = { it.globalKey }) { agent ->
                    var actions by remember { mutableStateOf(false) }
                    Box {
                        AgentCard(
                            agent = agent,
                            showHost = multiHost,
                            onOpenJobs = { onOpenJobs(agent.globalKey) },
                            modifier = Modifier.animateItem().combinedClickable(
                                onClick = { onOpen(agent.globalKey) },
                                onLongClick = { actions = true },
                            ),
                        )
                        DropdownMenu(actions, { actions = false }, containerColor = Kinoko.panel) {
                            if (agent.terminal) DropdownMenuItem(text = { Text("Runs in a terminal: stop it there", color = Kinoko.muted) }, onClick = { actions = false }, enabled = false)
                            else DropdownMenuItem(text = { Text("Stop this session", color = Kinoko.coral) }, onClick = { actions = false; onStop(agent.globalKey) })
                        }
                    }
                }
            }
        }
    }
    if (sheet) {
        ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = Kinoko.night2) {
            NewAgent(projects, attachedHarnesses, projectsLoading, folders, onFolders) { cwd, session, harness ->
                sheet = false
                onStart(cwd, session, harness)
            }
        }
    }
    if (backendSheet) {
        BackendSheet(
            backends = backends,
            switching = backendSwitching,
            onDismiss = { backendSheet = false },
            onRefresh = onRefreshBackends,
            onSwitch = { id, force -> onSwitchBackend(id, force) },
            onStop = { force -> onStopBackend(force) },
        )
    }
}

@Composable
private fun HostStrip(
    hosts: List<Hub>,
    connections: Map<String, Connection>,
    selectedHostId: String?,
    onSelectHost: (String?) -> Unit,
    onAddHost: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hosts.size > 1) {
            HostChip(
                label = "All PCs",
                selected = selectedHostId == null,
                connection = null,
                onClick = { onSelectHost(null) },
            )
        }
        for (h in hosts) {
            val conn = connections[h.id] ?: Connection.Offline
            val suffix = if ((conn as? Connection.Online)?.local == true) " · LAN" else ""
            HostChip(
                label = h.displayName + suffix,
                selected = selectedHostId == h.id || (hosts.size == 1 && selectedHostId == null),
                connection = conn,
                onClick = { onSelectHost(if (hosts.size == 1) null else h.id) },
            )
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Kinoko.lavenderWash)
                .border(1.dp, Kinoko.lavenderLine, RoundedCornerShape(999.dp))
                .clickable(onClick = onAddHost)
                .padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Add, "add pc", tint = Kinoko.lavender, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text("PC", fontFamily = StudioMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Kinoko.lavender)
        }
    }
}

@Composable
private fun HostChip(
    label: String,
    selected: Boolean,
    connection: Connection?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    val base = Modifier
        .clip(shape)
        .then(
            if (selected) Modifier.background(Kinoko.activeNavBrush).border(1.dp, Kinoko.coralLine, shape)
            else Modifier.background(Kinoko.card).border(1.dp, Kinoko.line, shape),
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 11.dp, vertical = 5.dp)
    val textColor = when (connection) {
        is Connection.Online -> if (selected) Kinoko.text else Kinoko.mint
        is Connection.Connecting -> Kinoko.honey
        Connection.Offline, Connection.Unpaired -> Kinoko.coral
        null -> if (selected) Kinoko.text else Kinoko.text2
    }
    Row(base, verticalAlignment = Alignment.CenterVertically) {
        if (connection == null) {
            Icon(Icons.Outlined.Computer, null, tint = if (selected) Kinoko.coral else Kinoko.muted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            label,
            fontFamily = StudioMono,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = textColor,
        )
    }
}

private fun harnessColors(harness: String): Triple<Color, Color, Color> = when (harness.lowercase()) {
    "opencode" -> Triple(Kinoko.mint, Kinoko.mintWash, Kinoko.mintLine)
    "claude" -> Triple(Kinoko.coral, Kinoko.coralWash, Kinoko.coralLine)
    "codex" -> Triple(Kinoko.lavender, Kinoko.lavenderWash, Kinoko.lavenderLine)
    "gemini" -> Triple(Kinoko.honey, Kinoko.honeyWash, Kinoko.honeyLine)
    "copilot", "crush", "pi", "aider" -> Triple(Kinoko.peach, Kinoko.peachWash, Kinoko.peachLine)
    "bash", "zsh", "fish", "sh", "tmux" -> Triple(Kinoko.honey, Kinoko.honeyWash, Kinoko.honeyLine)
    else -> Triple(Kinoko.cyan, Kinoko.cyanWash, Kinoko.cyanLine)
}

@Composable
private fun HarnessStrip(
    harnesses: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val allShape = RoundedCornerShape(999.dp)
        Text(
            "all",
            fontFamily = StudioMono,
            fontSize = 10.5.sp,
            fontWeight = if (selected == null) FontWeight.Bold else FontWeight.Normal,
            color = if (selected == null) Kinoko.text else Kinoko.muted,
            modifier = Modifier
                .clip(allShape)
                .background(if (selected == null) Kinoko.soft else Color.Transparent)
                .border(0.75.dp, if (selected == null) Kinoko.line2 else Kinoko.line, allShape)
                .clickable { onSelect(null) }
                .padding(horizontal = 10.dp, vertical = 3.dp),
        )
        for (h in harnesses) {
            val isSel = selected == h
            val (fg, bg, line) = harnessColors(h)
            val shape = RoundedCornerShape(999.dp)
            Text(
                h,
                fontFamily = StudioMono,
                fontSize = 10.5.sp,
                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                color = if (isSel) fg else fg.copy(alpha = 0.78f),
                modifier = Modifier
                    .clip(shape)
                    .background(if (isSel) bg else Color.Transparent)
                    .border(if (isSel) 1.dp else 0.75.dp, if (isSel) line else Kinoko.line, shape)
                    .clickable { onSelect(if (isSel) null else h) }
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun AgentCard(agent: AgentInfo, showHost: Boolean, onOpenJobs: () -> Unit, modifier: Modifier) {
    val active = agent.state == AgentState.RUNNING
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = Kinoko.card,
        border = BorderStroke(1.dp, if (active) Kinoko.coralLine else Kinoko.line),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (active) Modifier.background(Kinoko.activeSessionBrush) else Modifier)
                .padding(15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            agent.project,
                            fontFamily = StudioSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            letterSpacing = (-0.3).sp,
                            color = Kinoko.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (agent.terminal) {
                            Spacer(Modifier.width(7.dp))
                            Icon(Icons.Outlined.Terminal, "in a terminal", tint = Kinoko.cyan, modifier = Modifier.size(15.dp))
                        }
                        if (showHost && agent.hostName.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                agent.hostName,
                                fontFamily = StudioMono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Kinoko.lavender,
                                modifier = Modifier
                                    .background(Kinoko.lavenderWash, RoundedCornerShape(999.dp))
                                    .border(0.75.dp, Kinoko.lavenderLine, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 7.dp, vertical = 1.dp),
                            )
                        }
                    }
                    agent.jobs?.let { n ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Kinoko.honeyWash)
                                .border(0.75.dp, Kinoko.honeyLine, RoundedCornerShape(999.dp))
                                .clickable(onClick = onOpenJobs)
                                .padding(horizontal = 6.dp, vertical = 1.5.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Terminal,
                                contentDescription = "background shells",
                                tint = Kinoko.honey,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                "$n",
                                fontFamily = StudioMono,
                                fontSize = 11.sp,
                                color = Kinoko.honey,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(ago(agent.activity), fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.faint)
                    Spacer(Modifier.width(6.dp))
                    StateDot(agent.state)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    agent.title ?: if (agent.state == AgentState.EXITED) agent.error ?: "exited" else "new conversation",
                    color = if (agent.title != null) Kinoko.text2 else Kinoko.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    Modifier.padding(top = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val harnessLabel = agent.harness ?: if (agent.terminal) "terminal" else null
                    if (!harnessLabel.isNullOrBlank()) {
                        val (hFg, hBg, hLine) = harnessColors(harnessLabel)
                        Text(
                            harnessLabel,
                            fontFamily = StudioMono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = hFg,
                            modifier = Modifier
                                .background(hBg, RoundedCornerShape(999.dp))
                                .border(0.75.dp, hLine, RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                    if (!agent.interactive) {
                        Text(
                            "OBS",
                            fontFamily = StudioMono,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Kinoko.faint,
                            modifier = Modifier
                                .background(Kinoko.soft, RoundedCornerShape(999.dp))
                                .border(0.75.dp, Kinoko.line, RoundedCornerShape(999.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    val statusLabel = when (agent.state) {
                        AgentState.RUNNING -> "working"
                        AgentState.IDLE -> "waiting"
                        AgentState.STARTING -> "starting"
                        AgentState.EXITED -> "exited"
                    }
                    val statusColor = when (agent.state) {
                        AgentState.RUNNING -> Kinoko.coral
                        AgentState.IDLE -> Kinoko.mint
                        AgentState.STARTING -> Kinoko.honey
                        AgentState.EXITED -> Kinoko.faint
                    }
                    val modelText = agent.modelName.takeUnless { it.equals(harnessLabel, ignoreCase = true) }.orEmpty()
                    Text(
                        listOf(modelText, statusLabel).filter { it.isNotBlank() }.joinToString(" · "),
                        fontFamily = StudioMono,
                        fontSize = 11.sp,
                        color = if (active) statusColor else Kinoko.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal fun isPath(query: String): Boolean = query.startsWith("/") || query.startsWith("~")

internal fun isFolder(typed: String, folders: List<String>): Boolean {
    val bare = typed.trimEnd('/')
    return typed.endsWith("/") || typed == "~" || folders.any { it == bare || (bare.startsWith("~/") && it.endsWith(bare.drop(1))) }
}

internal fun matching(projects: List<Project>, query: String): List<Project> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    return projects.filter { p -> words.all { w -> p.name.lowercase().contains(w) || p.cwd.lowercase().contains(w) } }
}

@Composable
private fun NewAgent(
    projects: List<Project>,
    attachedHarnesses: List<String>,
    loading: Boolean,
    folders: Incoming.Folders?,
    onFolders: (String) -> Unit,
    onStart: (String, String?, String?) -> Unit,
) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf(TextFieldValue("")) }
    var selectedHarness by remember { mutableStateOf("kinoko") }
    LaunchedEffect(attachedHarnesses) {
        if (selectedHarness != "kinoko" && selectedHarness !in attachedHarnesses) {
            selectedHarness = "kinoko"
        }
    }
    val harnessOptions = remember(attachedHarnesses) { listOf("kinoko") + attachedHarnesses }
    val launch: (String, String?) -> Unit = { cwd, session ->
        onStart(cwd, if (selectedHarness == "kinoko") session else null, selectedHarness)
    }
    val typed = query.text
    val path = isPath(typed)
    LaunchedEffect(typed) {
        if (path) {
            delay(150)
            onFolders(typed)
        }
    }
    val goTo = { folder: String -> query = TextFieldValue("$folder/", TextRange(folder.length + 1)) }
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text(
            if (selectedHarness == "kinoko") "Start a session in…" else "Start $selectedHarness in…",
            style = MaterialTheme.typography.titleLarge,
            color = Kinoko.text,
            modifier = Modifier.padding(bottom = if (attachedHarnesses.isNotEmpty()) 10.dp else 12.dp),
        )
        if (attachedHarnesses.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (h in harnessOptions) {
                    val isSel = selectedHarness == h
                    val (fg, bg, line) = harnessColors(h)
                    val shape = RoundedCornerShape(999.dp)
                    Text(
                        h,
                        fontFamily = StudioMono,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) fg else Kinoko.muted,
                        modifier = Modifier
                            .clip(shape)
                            .background(if (isSel) bg else Kinoko.card)
                            .border(if (isSel) 1.dp else 0.75.dp, if (isSel) line else Kinoko.line, shape)
                            .clickable {
                                selectedHarness = h
                                if (h != "kinoko") expanded = null
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        }
        OutlinedTextField(
            query,
            { query = it },
            singleLine = true,
            placeholder = { Text("Search, or a path: ~/Projects/…", color = Kinoko.faint) },
            leadingIcon = { Icon(if (path) Icons.Outlined.Folder else Icons.Outlined.Search, null, tint = Kinoko.lavender) },
            trailingIcon = { if (typed.isNotEmpty()) IconButton(onClick = { query = TextFieldValue("") }) { Icon(Icons.Outlined.Close, "clear", tint = Kinoko.muted) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = if (path) ImeAction.Go else ImeAction.Search),
            keyboardActions = KeyboardActions(onGo = { if (isFolder(typed, folders?.folders.orEmpty())) launch(typed, null) }),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Kinoko.inputBg,
                unfocusedContainerColor = Kinoko.inputBg,
                focusedBorderColor = Kinoko.lavender,
                unfocusedBorderColor = Kinoko.line2,
                cursorColor = Kinoko.lavender,
                focusedTextColor = Kinoko.text,
                unfocusedTextColor = Kinoko.text,
            ),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        if (path) {
            val found = folders?.takeIf { it.path == typed }?.folders.orEmpty().distinct()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (folders?.path == typed && isFolder(typed, found)) item(key = "here") {
                    Row(Modifier.fillMaxWidth().background(Kinoko.panel, RoundedCornerShape(14.dp)).border(1.dp, Kinoko.coralLine, RoundedCornerShape(14.dp)).clickable { launch(typed, null) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Kinoko.coral)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Start $selectedHarness here", fontWeight = FontWeight.Bold, color = Kinoko.text)
                            Text(typed, fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                items(found, key = { it }) { folder ->
                    Row(Modifier.fillMaxWidth().clickable { goTo(folder) }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Folder, null, tint = Kinoko.honey, modifier = Modifier.size(18.dp))
                        Text(folder.substringAfterLast('/'), color = Kinoko.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                        IconButton(onClick = { launch(folder, null) }) { Icon(Icons.Outlined.PlayArrow, "start $selectedHarness in $folder", tint = Kinoko.mint) }
                    }
                }
            }
            return@Column
        }
        if (loading && projects.isEmpty()) CircularProgressIndicator(color = Kinoko.lavender, modifier = Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
        val shown = matching(projects, typed).distinctBy { it.cwd }
        if (typed.isNotBlank() && shown.isEmpty()) Text("No project matches. A path starting with / or ~ starts anywhere.", color = Kinoko.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(shown, key = { it.cwd }) { project ->
                Column(Modifier.fillMaxWidth().background(Kinoko.panel, RoundedCornerShape(15.dp)).border(1.dp, Kinoko.line, RoundedCornerShape(15.dp))) {
                    Row(Modifier.fillMaxWidth().clickable { launch(project.cwd, null) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(project.name, fontWeight = FontWeight.Bold, color = Kinoko.text)
                            Text(project.cwd, fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (selectedHarness == "kinoko" && project.sessions.isNotEmpty()) {
                            IconButton(onClick = { expanded = if (expanded == project.cwd) null else project.cwd }) { Icon(Icons.Outlined.History, "resume", tint = Kinoko.lavender) }
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = Kinoko.muted)
                    }
                    if (selectedHarness == "kinoko" && expanded == project.cwd) {
                        for (s in project.sessions) {
                            Row(Modifier.fillMaxWidth().clickable { launch(project.cwd, s.id) }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                                Text(s.title, color = Kinoko.text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(ago(s.updated), fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.faint)
                            }
                        }
                    }
                }
            }
        }
    }
}
