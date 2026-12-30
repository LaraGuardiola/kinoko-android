package dev.kinoko.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kinoko.app.data.CommandInfo
import dev.kinoko.app.data.CommandItem
import dev.kinoko.app.data.CommandResult

// The slash menu, above the input: the commands matching what was typed after "/", and the panel a
// listing command opens (thinking profiles, extensions, skills) to act on its items. Both stay
// within a third of the screen or so, so the conversation stays in sight.

private val PANEL_MAX = 340.dp

@Composable
fun CommandSuggestions(commands: List<CommandInfo>, typed: String, onPick: (CommandInfo) -> Unit) {
    val query = typed.removePrefix("/").substringBefore(' ').lowercase()
    val matching = commands.filter { it.name.startsWith(query) }
    if (matching.isEmpty()) return
    LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = PANEL_MAX).padding(horizontal = 10.dp).background(Kinoko.panel, RoundedCornerShape(16.dp)).padding(vertical = 6.dp),
    ) {
        items(matching, key = { it.name }) { c ->
            Row(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("/${c.name}", fontFamily = Mono, color = Kinoko.cream, fontSize = 15.sp, modifier = Modifier.width(118.dp))
                Text(c.description, color = Kinoko.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** What a tap on an item asks of its command: the profile chosen, an extension on, off or installed. */
/** A list to pick one from (a thinking level, a model, a profile), not a catalog to install from. */
fun picksOne(command: String): Boolean = command == "thinking" || command == "models" || command == "profile" || command == "jobs"

/** The shell a /jobs window shows ("#3"), while it still runs: it can be stopped from here. */
fun runningShell(command: String, result: CommandResult): String? =
    if (command != "jobs" || result.items != null) null else Regex("^(#\\d+) · running").find(result.title ?: "")?.groupValues?.get(1)

fun tapArg(command: String, item: CommandItem): String = when {
    picksOne(command) -> item.name
    !item.installed -> "install ${item.name}"
    item.current -> "off ${item.name}"
    else -> "on ${item.name}"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommandPanel(result: CommandResult, command: String, busy: Boolean, onAct: (String) -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp).background(Kinoko.panel, RoundedCornerShape(16.dp)).padding(vertical = 6.dp)) {
        // A shell's window: back to the list of them.
        val window = command == "jobs" && result.items == null
        Row(Modifier.fillMaxWidth().padding(start = if (window) 4.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (window) IconButton(onClick = { onAct("") }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "the shells", tint = Kinoko.muted) }
            Text(result.title ?: "/$command", fontWeight = FontWeight.SemiBold, color = Kinoko.cream, modifier = Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Kinoko.cream)
            // A running shell: stopped with two taps, as the terminal's Del twice (it ends what it started too).
            runningShell(command, result)?.let { shell ->
                var armed by remember(shell) { mutableStateOf(false) }
                Text(
                    if (armed) "Tap again to stop" else "Stop",
                    color = Kinoko.softRed,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (armed) onAct("stop $shell") else armed = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "close", tint = Kinoko.muted) }
        }
        val reading = result.items == null
        // Something to read (help, session): the text itself, scrolling; above a list: what was done.
        result.text?.let {
            val rows = it.lines()
            if (reading && rows.all { r -> r.startsWith("/") }) {
                // The commands (help): a name and what it does, as in the suggestions.
                Column(Modifier.heightIn(max = PANEL_MAX).verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                    for (r in rows) Row(Modifier.padding(horizontal = 16.dp, vertical = 7.dp)) {
                        Text(r.substringBefore("  "), fontFamily = Mono, color = Kinoko.cream, fontSize = 14.sp, modifier = Modifier.width(118.dp))
                        Text(r.substringAfter("  ", ""), color = Kinoko.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else if (reading) {
                val scroll = rememberScrollState()
                // A shell's output: its end in sight, as it grows.
                if (window) LaunchedEffect(scroll) { snapshotFlow { scroll.maxValue }.collect { end -> scroll.scrollTo(end) } }
                Text(it, fontFamily = Mono, fontSize = if (window) 12.sp else 13.sp, lineHeight = if (window) 17.sp else 20.sp, color = Kinoko.text, modifier = Modifier.heightIn(max = PANEL_MAX).verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 6.dp))
            }
            else Text(it, color = Kinoko.cream, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        }
        val uniqueItems = remember(result.items) { result.items.orEmpty().distinctBy { it.name } }
        LazyColumn(Modifier.heightIn(max = PANEL_MAX)) {
            items(uniqueItems, key = { it.name }) { item ->
                var menu by remember { mutableStateOf(false) }
                var armed by remember { mutableStateOf(false) }
                var stopArmed by remember(item.name) { mutableStateOf(false) }
                Box {
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(enabled = !busy, onClick = { onAct(tapArg(command, item)) }, onLongClick = { if (item.installed && !picksOne(command)) menu = true })
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // ● in effect, ○ installed but off, nothing: not installed.
                        Box(Modifier.size(10.dp).background(if (item.current) Kinoko.softRed else if (item.off) Kinoko.line else Kinoko.panel, CircleShape))
                        Spacer(Modifier.width(12.dp))
                        // Each profile's own mushroom.
                        if (command == "profile") {
                            Mushroom(item.name, Modifier.size(44.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            // A model's id may be a whole path to a .gguf: its name is enough to choose.
                            val shown = if (command == "models") item.name.substringAfterLast('/').removeSuffix(".gguf") else item.name
                            Text(shown, color = if (item.installed || picksOne(command)) Kinoko.text else Kinoko.muted, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(if (item.off) "off" else null, if (item.shared) "shared" else null, item.description.ifBlank { null }).joinToString(" · "),
                                color = Kinoko.muted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (command == "jobs" && item.current) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (stopArmed) "Tap again" else "Stop",
                                color = Kinoko.softRed,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !busy) { if (stopArmed) onAct("stop ${item.name}") else stopArmed = true }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                        if (!picksOne(command) && !item.installed) Text("install", style = MaterialTheme.typography.labelSmall, color = Kinoko.blue)
                    }
                    DropdownMenu(menu, { menu = false; armed = false }) {
                        DropdownMenuItem(text = { Text("Update") }, onClick = { menu = false; onAct("update ${item.name}") }, enabled = !item.shared)
                        DropdownMenuItem(
                            text = { Text(if (armed) "Tap again to remove" else "Remove", color = if (armed) Kinoko.softRed else Kinoko.text) },
                            onClick = { if (armed) { menu = false; armed = false; onAct("remove ${item.name}") } else armed = true },
                            enabled = !item.shared,
                        )
                    }
                }
            }
        }
        result.hint?.let {
            Text(
                it,
                color = Kinoko.muted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}
