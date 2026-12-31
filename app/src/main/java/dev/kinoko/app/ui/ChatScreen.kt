package dev.kinoko.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import dev.kinoko.app.Attachment
import dev.kinoko.app.data.AgentInfo
import dev.kinoko.app.data.AgentState
import dev.kinoko.app.data.AssistantItem
import dev.kinoko.app.data.BackendsState
import dev.kinoko.app.data.CommandInfo
import dev.kinoko.app.data.CommandResult
import dev.kinoko.app.data.Connection
import dev.kinoko.app.data.Item
import dev.kinoko.app.data.NoticeItem
import dev.kinoko.app.data.ToolItem
import dev.kinoko.app.data.Transcript
import dev.kinoko.app.data.UserItem
import dev.kinoko.app.toolImageKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    agent: AgentInfo?,
    agentKey: String,
    transcript: Transcript?,
    connection: Connection,
    onBack: () -> Unit,
    onSay: (String, List<Attachment>) -> Boolean,
    onFollowUp: (String, List<Attachment>) -> Unit,
    onAbort: () -> Unit,
    onStop: () -> Unit,
    commands: List<CommandInfo> = emptyList(),
    panel: CommandResult? = null,
    panelCommand: String? = null,
    commandBusy: Boolean = false,
    onCommand: (String, String) -> Unit = { _, _ -> },
    onClosePanel: () -> Unit = {},
    onRefreshPanel: () -> Unit = {},
    onLoadCommands: () -> Unit = {},
    onApprove: (request: String, allow: Boolean, remember: Boolean) -> Unit = { _, _, _ -> },
    toolImages: Map<String, ByteArray> = emptyMap(),
    onRequestToolImage: (path: String) -> Unit = {},
    speech: Boolean = false,
    speaker: Boolean = false,
    onSpeaker: () -> Unit = {},
    backends: BackendsState? = null,
    backendSwitching: Boolean = false,
    onRefreshBackends: () -> Unit = {},
    onSwitchBackend: (String, Boolean) -> Unit = { _, _ -> },
    onStopBackend: (Boolean) -> Unit = {},
) {
    BackHandler(enabled = panel != null) { onClosePanel() }
    val keyboard = LocalSoftwareKeyboardController.current
    val t = transcript ?: Transcript()
    val isRunning = t.running || agent?.state == AgentState.RUNNING
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<Attachment>() }
    var refused by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var backendSheet by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false }
    }
    LaunchedEffect(list) {
        snapshotFlow { !list.canScrollForward && !list.isScrollInProgress }.collect { atEnd -> if (atEnd) follow = true }
    }
    LaunchedEffect(list, follow) {
        if (!follow) return@LaunchedEffect
        snapshotFlow {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            Triple(info.totalItemsCount, last?.index ?: -1, (last?.offset ?: 0) + (last?.size ?: 0))
        }.collect { (total, _, _) ->
            if (total > 0 && list.canScrollForward) {
                list.scrollToItem(total - 1, 100_000)
            }
        }
    }
    LaunchedEffect(t.items.size, t.running, follow) {
        if (follow && t.items.isNotEmpty()) list.scrollToItem(t.items.lastIndex, 100_000)
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column(Modifier.background(Kinoko.night.copy(alpha = 0.78f))) {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "back", tint = Kinoko.text2) } },
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (agent != null) {
                                    StateDot(if (isRunning && agent.state != AgentState.EXITED) AgentState.RUNNING else agent.state)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    agent?.project ?: "session",
                                    fontFamily = StudioSans,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    letterSpacing = (-0.3).sp,
                                    color = Kinoko.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                if (connection !is Connection.Online) {
                                    "reconnecting…"
                                } else {
                                    listOfNotNull(
                                        agent?.hostName?.takeIf { it.isNotBlank() },
                                        agent?.modelName?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                },
                                fontFamily = StudioMono,
                                fontSize = 11.sp,
                                color = if (connection !is Connection.Online) Kinoko.honey else Kinoko.lavender,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = {
                        GpuStatusPill(
                            backends = backends,
                            switching = backendSwitching,
                            onClick = { backendSheet = true; onRefreshBackends() },
                            modifier = Modifier.padding(end = 2.dp),
                        )
                        if (agent?.discovered == true) {
                            IconButton(onClick = { onCommand("refresh", "") }) {
                                Icon(Icons.Outlined.Refresh, "refresh terminal", tint = Kinoko.cyan)
                            }
                        }
                        if (speech) IconButton(onClick = onSpeaker) {
                            if (speaker) Icon(Icons.AutoMirrored.Outlined.VolumeUp, "stop reading replies aloud", tint = Kinoko.mint)
                            else Icon(Icons.AutoMirrored.Outlined.VolumeOff, "read replies aloud", tint = Kinoko.muted)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "menu", tint = Kinoko.text2) }
                            DropdownMenu(menu, { menu = false }, containerColor = Kinoko.panel) {
                                if (agent?.kind == "tmux") {
                                    DropdownMenuItem(
                                        text = { Text("Send Ctrl+C", color = Kinoko.coral) },
                                        onClick = { menu = false; onAbort() },
                                    )
                                }
                                if (agent?.terminal == true) DropdownMenuItem(text = { Text("Runs in a terminal: stop it there", color = Kinoko.muted) }, onClick = { menu = false }, enabled = false)
                                else DropdownMenuItem(text = { Text("Stop this agent", color = Kinoko.coral) }, onClick = { menu = false; onStop() })
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
                HorizontalDivider(color = Kinoko.line, thickness = 1.dp)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.weight(1f)) {
                LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(14.dp, 18.dp, 14.dp, 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val h = size.height
                            if (h > 1f) {
                                val fade = (24.dp.toPx() / h).coerceIn(0.01f, 0.12f)
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        fade to Color.Black,
                                        1f - fade to Color.Black,
                                        1f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        },
                ) {
                    items(t.items, key = { it.key }, contentType = { it::class }) { item ->
                        ChatItem(item, agentKey, toolImages, onRequestToolImage)
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    !follow && list.canScrollForward,
                    Modifier.align(Alignment.BottomEnd).padding(end = 15.dp, bottom = 10.dp),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Surface(
                        onClick = {
                            follow = true
                            scope.launch {
                                if (t.items.isNotEmpty()) list.animateScrollToItem(t.items.lastIndex, 100_000)
                            }
                        },
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = Kinoko.panel,
                        contentColor = Kinoko.lavender,
                        border = BorderStroke(1.dp, Kinoko.lavenderLine),
                        shadowElevation = 6.dp,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.KeyboardArrowDown, "to the end", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            val shells = agent?.jobs
            val tps = t.tokPerSec?.takeIf { it > 0.0 }
            val liveStatus = remember(t.status, t.items, isRunning) {
                if (!isRunning) null
                else t.status?.takeIf { it.isNotBlank() }
                    ?: (t.items.lastOrNull { it is ToolItem && it.running } as? ToolItem)?.let { "running ${it.name}" }
                    ?: (t.items.lastOrNull { it is AssistantItem && it.streaming } as? AssistantItem)?.let { if (it.text.isNotBlank()) "writing" else "thinking" }
                    ?: "working"
            }
            AnimatedVisibility(isRunning || shells != null || tps != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) { if (isRunning) Status(liveStatus, t.queued) }
                    if (shells != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Kinoko.honeyWash)
                                .border(1.dp, Kinoko.honeyLine, RoundedCornerShape(999.dp))
                                .clickable {
                                    keyboard?.hide()
                                    if (panel != null && panelCommand == "jobs") onClosePanel() else onCommand("jobs", "")
                                }
                                .padding(horizontal = 8.dp, vertical = 2.5.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Terminal,
                                contentDescription = "background shells",
                                tint = Kinoko.honey,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                "$shells",
                                fontFamily = StudioMono,
                                fontSize = 11.sp,
                                color = Kinoko.honey,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    if (tps != null) {
                        Text(
                            String.format(Locale.US, "%.1f tkn/s", tps),
                            fontFamily = StudioMono,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Kinoko.honey,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            val slash = draft.startsWith("/")
            LaunchedEffect(slash) { if (slash && commands.isEmpty()) onLoadCommands() }
            if (panelCommand == "jobs" && panel != null) {
                val liveJobWindow = panel.items == null && runningShell(panelCommand, panel) != null
                val liveJobList = panel.items != null && panel.items.any { it.current }
                if (liveJobWindow || liveJobList) {
                    LaunchedEffect(panel) {
                        delay(if (liveJobWindow) 1500 else 2000)
                        onRefreshPanel()
                    }
                }
            }
            agent?.approval?.let { ask ->
                ApprovalCard(ask) { allow, remember ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onApprove(ask.id, allow, remember)
                }
            }
            if (panel != null && panelCommand != null) {
                CommandPanel(panel, panelCommand, commandBusy, onAct = { arg -> onCommand(panelCommand, arg) }, onClose = onClosePanel)
            } else if (draft.startsWith("/") && !draft.contains(' ')) {
                CommandSuggestions(commands, draft) { c ->
                    keyboard?.hide()
                    draft = ""
                    onCommand(c.name, "")
                }
            }
            refused?.let { Text(it, color = Kinoko.coral, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
            AttachmentChips(attachments) { attachments.remove(it) }
            if (agent?.interactive == false) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Kinoko.night.copy(alpha = 0.92f))
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Observe-only · run `kinoko attach ${agent.harness ?: "cmd"}` or tmux for remote input",
                        fontFamily = StudioMono,
                        fontSize = 11.sp,
                        color = Kinoko.muted,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Refresh",
                        fontFamily = StudioMono,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Kinoko.cyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Kinoko.cyanWash)
                            .border(1.dp, Kinoko.cyanLine, RoundedCornerShape(999.dp))
                            .clickable { onCommand("refresh", "") }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            } else {
                Composer(
                    attach = {
                        if (agent?.kind != "tmux") {
                            AttachButton(attachments.sumOf { it.size }, onPicked = { refused = null; attachments.add(it) }, onRefused = { refused = it })
                        }
                    },
                    placeholder = if (agent?.kind == "tmux") "Send to ${agent.harness ?: "terminal"}…" else null,
                    ready = draft.isNotBlank() || attachments.isNotEmpty(),
                    draft = draft,
                    onDraft = { draft = it },
                    running = isRunning,
                    onSend = {
                        val text = draft.trim()
                        if (text.startsWith("/")) {
                            onCommand(text.drop(1).substringBefore(' '), text.substringAfter(' ', ""))
                            keyboard?.hide()
                            draft = ""
                        } else if ((text.isNotEmpty() || attachments.isNotEmpty()) && onSay(text, attachments.toList())) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = ""
                            attachments.clear()
                            refused = null
                            follow = true
                        }
                    },
                    onLater = {
                        val text = draft.trim()
                        if (text.isNotEmpty() || attachments.isNotEmpty()) { onFollowUp(text, attachments.toList()); draft = ""; attachments.clear() }
                    },
                    onAbort = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onAbort() },
                )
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
            onThinking = if (agent != null && !agent.discovered) {
                { lvl ->
                    onCommand("thinking", lvl)
                    backendSheet = false
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun ChatItem(
    item: Item,
    agentKey: String,
    toolImages: Map<String, ByteArray>,
    onRequestToolImage: (String) -> Unit,
) {
    when (item) {
        is UserItem -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(horizontalAlignment = Alignment.End) {
                if (item.steer) Text("steered mid-run", style = MaterialTheme.typography.labelSmall, color = Kinoko.honey)
                Surface(
                    shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, Kinoko.honeyLine),
                    modifier = Modifier.widthIn(max = 320.dp),
                ) {
                    Box(Modifier.background(Kinoko.card).background(Kinoko.userBubbleBrush)) {
                        Text(
                            item.text + if (item.images > 0) "  🖼×${item.images}" else "",
                            color = Kinoko.text,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
        is AssistantItem -> Column(Modifier.fillMaxWidth()) {
            if (item.thinking.isNotBlank()) Thinking(item.thinking, item.streaming && item.text.isBlank())
            if (item.thinking.isNotBlank() && item.text.isNotBlank()) Spacer(Modifier.height(8.dp))
            if (item.text.isNotBlank()) Markdown(if (item.streaming) closeOpen(item.text) else item.text, streaming = item.streaming)
        }
        is ToolItem -> {
            val fetched = item.path?.let { toolImages[toolImageKey(agentKey, it)] }
            RichToolCard(item, fetchedImageBytes = fetched, onRequestImage = onRequestToolImage)
        }
        is NoticeItem -> Text(
            item.text,
            fontFamily = StudioMono,
            fontSize = 11.5.sp,
            color = when (item.tone) {
                NoticeItem.Tone.ERROR -> Kinoko.coral
                NoticeItem.Tone.WARN -> Kinoko.honey
                NoticeItem.Tone.INFO -> Kinoko.muted
            },
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        )
    }
}

@Composable
private fun Thinking(text: String, live: Boolean) {
    var open by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Kinoko.lavenderWash)
            .border(1.dp, Kinoko.lavenderLine, RoundedCornerShape(12.dp))
            .clickable { open = !open }
            .padding(horizontal = 11.dp, vertical = 8.dp)
            .then(if (live) Modifier else Modifier.animateContentSize()),
    ) {
        Text(
            if (live) "thinking…" else if (open) "thought ▾" else "thought ▸",
            fontFamily = StudioMono,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Kinoko.lavender,
        )
        if (live) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(247.dp)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        if (scroll.maxValue > 0) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.12f to Color.Black,
                                    1f to Color.Black,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                    .verticalScroll(scroll, reverseScrolling = true),
            ) {
                Text(
                    text,
                    fontFamily = StudioSans,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Kinoko.text2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (open) {
            Text(
                text,
                fontFamily = StudioSans,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = Kinoko.text2,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun Status(status: String?, queued: List<String>) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.8.dp, color = Kinoko.mint)
            Text(
                "  ${status ?: "working"}…",
                fontFamily = StudioMono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Kinoko.mint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        for (q in queued) {
            Text("queued: $q", fontFamily = StudioMono, fontSize = 10.5.sp, color = Kinoko.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Composer(
    attach: @Composable () -> Unit,
    placeholder: String? = null,
    ready: Boolean,
    draft: String,
    onDraft: (String) -> Unit,
    running: Boolean,
    onSend: () -> Unit,
    onLater: () -> Unit,
    onAbort: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Kinoko.night.copy(alpha = 0.90f))) {
        HorizontalDivider(color = Kinoko.line, thickness = 1.dp)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(Modifier.padding(bottom = 4.dp)) { attach() }
            TextField(
                draft,
                onDraft,
                placeholder = { Text(placeholder ?: if (running) "Steer it…" else "Ask Kinoko…", color = Kinoko.faint) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 50.dp, max = 180.dp)
                    .border(1.dp, Kinoko.line2, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Kinoko.inputBg,
                    unfocusedContainerColor = Kinoko.inputBg,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Kinoko.text,
                    unfocusedTextColor = Kinoko.text,
                    cursorColor = Kinoko.lavender,
                ),
            )
            Spacer(Modifier.width(8.dp))
            if (running) {
                Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Kinoko.coral)
                            .clickable(onClick = onAbort),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Kinoko.onAccent),
                        )
                    }
                }
                if (ready) {
                    Spacer(Modifier.width(6.dp))
                    Column {
                        FilledIconButton(
                            onClick = onSend,
                            modifier = Modifier.size(50.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Kinoko.honey),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Send, "steer", tint = Kinoko.night)
                        }
                        Text(
                            "later",
                            fontFamily = StudioMono,
                            fontSize = 10.5.sp,
                            color = Kinoko.muted,
                            modifier = Modifier.clickable(onClick = onLater).padding(top = 2.dp).align(Alignment.CenterHorizontally),
                        )
                    }
                }
            } else {
                Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .then(if (ready) Modifier.background(Kinoko.primaryBrush) else Modifier.background(Kinoko.panel))
                            .clickable(enabled = ready, onClick = onSend),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, "send", tint = if (ready) Kinoko.onAccent else Kinoko.faint)
                    }
                }
            }
        }
    }
}
