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
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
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
            is Connection.Online -> Kinoko.sage
            is Connection.Connecting -> Kinoko.amber
            else -> Kinoko.rust
        },
        label = "connection",
    )
    Box(Modifier.size(8.dp).background(color, CircleShape))
}

@Composable
fun StateDot(state: AgentState) {
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    val color = when (state) {
        AgentState.RUNNING -> Kinoko.brass
        AgentState.IDLE -> Kinoko.sage
        AgentState.STARTING -> Kinoko.amber
        AgentState.EXITED -> Kinoko.faint
    }
    Box(Modifier.size(9.dp).alpha(if (state == AgentState.RUNNING || state == AgentState.STARTING) pulse.value else 1f).background(color, CircleShape))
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
    projectsLoading: Boolean,
    folders: Incoming.Folders?,
    onFolders: (String) -> Unit,
    onOpen: (String) -> Unit,
    onStop: (String) -> Unit,
    onLoadProjects: () -> Unit,
    onStart: (cwd: String, session: String?) -> Unit,
    onForget: () -> Unit,
) {
    var sheet by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val visibleAgents = remember(agents, selectedHostId) {
        if (selectedHostId == null) agents else agents.filter { it.hostId == selectedHostId }
    }
    val multiHost = hosts.size > 1

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Kinoko", fontFamily = StudioSerif, fontSize = 30.sp, color = Kinoko.text)
                                Mushroom(profile, Modifier.padding(start = 6.dp).size(34.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ConnectionDot(connection)
                                Text(
                                    "  " + when (connection) {
                                        is Connection.Online -> if (connection.local) "$host · LAN" else host
                                        is Connection.Connecting -> "connecting…"
                                        Connection.Unpaired -> "this phone is no longer paired"
                                        Connection.Offline -> "offline"
                                    },
                                    fontFamily = StudioMono,
                                    fontSize = 11.sp,
                                    color = Kinoko.muted,
                                )
                            }
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "menu", tint = Kinoko.text2) }
                            DropdownMenu(menu, { menu = false }, containerColor = Kinoko.raised) {
                                DropdownMenuItem(
                                    text = { Text("Add another PC", color = Kinoko.brassHi) },
                                    onClick = { menu = false; onAddHost() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Forget this computer", color = Kinoko.rust) },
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
                HorizontalDivider(color = Kinoko.line, thickness = 0.75.dp)
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { sheet = true; onLoadProjects() },
                containerColor = Kinoko.brass,
                contentColor = Kinoko.night,
                shape = RoundedCornerShape(16.dp),
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text("New session", fontFamily = StudioSans, fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { padding ->
        if (visibleAgents.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("No sessions running", fontFamily = StudioSerif, fontSize = 26.sp, color = Kinoko.text)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Start one in any project or open kinoko in a terminal — every paired PC appears here.",
                    color = Kinoko.muted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(visibleAgents, key = { it.globalKey }) { agent ->
                    var actions by remember { mutableStateOf(false) }
                    Box {
                        AgentCard(
                            agent = agent,
                            showHost = multiHost,
                            modifier = Modifier.animateItem().combinedClickable(
                                onClick = { onOpen(agent.globalKey) },
                                onLongClick = { actions = true },
                            ),
                        )
                        DropdownMenu(actions, { actions = false }, containerColor = Kinoko.raised) {
                            if (agent.terminal) DropdownMenuItem(text = { Text("Runs in a terminal: stop it there", color = Kinoko.muted) }, onClick = { actions = false }, enabled = false)
                            else DropdownMenuItem(text = { Text("Stop this session", color = Kinoko.rust) }, onClick = { actions = false; onStop(agent.globalKey) })
                        }
                    }
                }
            }
        }
    }
    if (sheet) {
        ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = Kinoko.panel) {
            NewAgent(projects, projectsLoading, folders, onFolders) { cwd, session ->
                sheet = false
                onStart(cwd, session)
            }
        }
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
                .background(Kinoko.panel)
                .border(0.75.dp, Kinoko.line2, RoundedCornerShape(999.dp))
                .clickable(onClick = onAddHost)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Add, "add pc", tint = Kinoko.brass, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text("PC", fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.brass)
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
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Kinoko.brassWash else Kinoko.panel)
            .border(0.75.dp, if (selected) Kinoko.brassLine else Kinoko.line, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (connection != null) {
            ConnectionDot(connection)
            Spacer(Modifier.width(6.dp))
        } else {
            Icon(Icons.Outlined.Computer, null, tint = if (selected) Kinoko.brassHi else Kinoko.muted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            label,
            fontFamily = StudioMono,
            fontSize = 11.sp,
            color = if (selected) Kinoko.brassHi else Kinoko.text2,
        )
    }
}

@Composable
private fun AgentCard(agent: AgentInfo, showHost: Boolean, modifier: Modifier) {
    val active = agent.state == AgentState.RUNNING
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Kinoko.panel,
        border = BorderStroke(1.dp, if (active) Kinoko.brassLine else Kinoko.line),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StateDot(agent.state)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            agent.project,
                            fontFamily = StudioSerif,
                            fontSize = 21.sp,
                            color = Kinoko.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (agent.terminal) {
                            Spacer(Modifier.width(7.dp))
                            Icon(Icons.Outlined.Terminal, "in a terminal", tint = Kinoko.brass, modifier = Modifier.size(15.dp))
                        }
                        if (showHost && agent.hostName.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                agent.hostName,
                                fontFamily = StudioMono,
                                fontSize = 10.sp,
                                color = Kinoko.brassHi,
                                modifier = Modifier
                                    .background(Kinoko.brassWash, RoundedCornerShape(5.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    agent.jobs?.let { n ->
                        Text(
                            "⚙ $n",
                            fontFamily = StudioMono,
                            fontSize = 11.sp,
                            color = Kinoko.amber,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(ago(agent.activity), fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.faint)
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    agent.title ?: if (agent.state == AgentState.EXITED) agent.error ?: "exited" else "new conversation",
                    color = if (agent.title != null) Kinoko.text2 else Kinoko.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    listOf(
                        agent.harness ?: if (agent.terminal) "terminal" else "",
                        agent.modelName,
                        when (agent.state) {
                            AgentState.RUNNING -> "working"
                            AgentState.IDLE -> "waiting for you"
                            AgentState.STARTING -> "starting"
                            AgentState.EXITED -> "exited"
                        },
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    fontFamily = StudioMono,
                    fontSize = 11.sp,
                    color = Kinoko.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 5.dp),
                )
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
private fun NewAgent(projects: List<Project>, loading: Boolean, folders: Incoming.Folders?, onFolders: (String) -> Unit, onStart: (String, String?) -> Unit) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf(TextFieldValue("")) }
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
        Text("Start a session in…", fontFamily = StudioSerif, fontSize = 24.sp, color = Kinoko.text, modifier = Modifier.padding(bottom = 12.dp))
        OutlinedTextField(
            query,
            { query = it },
            singleLine = true,
            placeholder = { Text("Search, or a path: ~/Projects/…", color = Kinoko.faint) },
            leadingIcon = { Icon(if (path) Icons.Outlined.Folder else Icons.Outlined.Search, null, tint = Kinoko.muted) },
            trailingIcon = { if (typed.isNotEmpty()) IconButton(onClick = { query = TextFieldValue("") }) { Icon(Icons.Outlined.Close, "clear", tint = Kinoko.muted) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = if (path) ImeAction.Go else ImeAction.Search),
            keyboardActions = KeyboardActions(onGo = { if (isFolder(typed, folders?.folders.orEmpty())) onStart(typed, null) }),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Kinoko.brass, unfocusedBorderColor = Kinoko.line2, cursorColor = Kinoko.brass, focusedTextColor = Kinoko.text, unfocusedTextColor = Kinoko.text),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        if (path) {
            val found = folders?.takeIf { it.path == typed }?.folders.orEmpty()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (folders?.path == typed && isFolder(typed, found)) item(key = "here") {
                    Row(Modifier.fillMaxWidth().background(Kinoko.raised, RoundedCornerShape(14.dp)).border(0.75.dp, Kinoko.brassLine, RoundedCornerShape(14.dp)).clickable { onStart(typed, null) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Kinoko.brass)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Start here", fontWeight = FontWeight.SemiBold, color = Kinoko.text)
                            Text(typed, fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                items(found, key = { it }) { folder ->
                    Row(Modifier.fillMaxWidth().clickable { goTo(folder) }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Folder, null, tint = Kinoko.muted, modifier = Modifier.size(18.dp))
                        Text(folder.substringAfterLast('/'), color = Kinoko.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                        IconButton(onClick = { onStart(folder, null) }) { Icon(Icons.Outlined.PlayArrow, "start in $folder", tint = Kinoko.brass) }
                    }
                }
            }
            return@Column
        }
        if (loading && projects.isEmpty()) CircularProgressIndicator(color = Kinoko.brass, modifier = Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
        val shown = matching(projects, typed)
        if (typed.isNotBlank() && shown.isEmpty()) Text("No project matches. A path starting with / or ~ starts anywhere.", color = Kinoko.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(shown, key = { it.cwd }) { project ->
                Column(Modifier.fillMaxWidth().background(Kinoko.raised, RoundedCornerShape(14.dp)).border(0.75.dp, Kinoko.line, RoundedCornerShape(14.dp))) {
                    Row(Modifier.fillMaxWidth().clickable { onStart(project.cwd, null) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(project.name, fontWeight = FontWeight.SemiBold, color = Kinoko.text)
                            Text(project.cwd, fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (project.sessions.isNotEmpty()) {
                            IconButton(onClick = { expanded = if (expanded == project.cwd) null else project.cwd }) { Icon(Icons.Outlined.History, "resume", tint = Kinoko.muted) }
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = Kinoko.muted)
                    }
                    if (expanded == project.cwd) {
                        for (s in project.sessions) {
                            Row(Modifier.fillMaxWidth().clickable { onStart(project.cwd, s.id) }.padding(horizontal = 18.dp, vertical = 10.dp)) {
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
