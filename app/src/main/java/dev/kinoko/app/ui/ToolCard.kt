package dev.kinoko.app.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.kinoko.app.data.ToolItem

/**
 * Rich Kinoko Studio (:4200) tool card: shows the actual code for `write`, colored unified diff for
 * `edit`, inline photo thumbnails + full-screen lightbox for `read` images, `$ command` + exit code
 * for `bash`, grouped matches for `search`, and live checklist for `todo`.
 */
@Composable
fun RichToolCard(
    tool: ToolItem,
    fetchedImageBytes: ByteArray? = null,
    onRequestImage: (path: String) -> Unit = {},
) {
    var open by remember(tool.key) {
        mutableStateOf(
            tool.kind == "edit" || tool.kind == "write" || tool.kind == "todo" || tool.isImage || tool.failed,
        )
    }
    var lightbox by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(tool.key, tool.isImage, tool.path, tool.images.size) {
        if (tool.isImage && tool.images.isEmpty() && !tool.path.isNullOrBlank() && fetchedImageBytes == null) {
            onRequestImage(tool.path)
        }
    }

    val accentLine = when {
        tool.running -> Kinoko.lavenderLine
        tool.failed -> Kinoko.coralLine
        tool.kind == "write" -> Kinoko.mintLine
        tool.kind == "edit" -> Kinoko.honeyLine
        tool.kind == "read" -> Kinoko.cyanLine
        tool.kind == "bash" -> Kinoko.lavenderLine
        tool.kind == "search" -> Kinoko.peachLine
        tool.kind == "todo" -> Kinoko.mintLine
        else -> Kinoko.line
    }
    val cardBg = if (tool.failed) Kinoko.coralWash else Kinoko.card

    val hasBody = !tool.code.isNullOrBlank() ||
        !tool.diff.isNullOrBlank() ||
        !tool.output.isNullOrBlank() ||
        !tool.command.isNullOrBlank() ||
        tool.images.isNotEmpty() ||
        fetchedImageBytes != null ||
        tool.todos.isNotEmpty()

    val copyPayload = when {
        !tool.diff.isNullOrBlank() -> tool.diff
        !tool.code.isNullOrBlank() -> tool.code
        !tool.command.isNullOrBlank() && !tool.output.isNullOrBlank() -> "$ ${tool.command}\n${tool.output}"
        !tool.output.isNullOrBlank() -> tool.output
        else -> tool.summary
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, accentLine),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.fillMaxWidth().clickable(enabled = hasBody) { open = !open }.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                when {
                    tool.running -> CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp, color = Kinoko.lavender)
                    tool.failed -> Icon(Icons.Outlined.Close, null, tint = Kinoko.coral, modifier = Modifier.size(15.dp))
                    else -> Icon(Icons.Outlined.Check, null, tint = Kinoko.mint, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(8.dp))
                ToolBadge(tool.kind, tool.name)
                Spacer(Modifier.width(8.dp))
                Text(
                    tool.summary.ifBlank { tool.path ?: tool.name },
                    fontFamily = StudioMono,
                    fontSize = 12.sp,
                    color = Kinoko.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                ToolMetaPills(tool)
                if (hasBody) {
                    Icon(
                        if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (open) "collapse" else "expand",
                        tint = Kinoko.muted,
                        modifier = Modifier.padding(start = 4.dp).size(18.dp),
                    )
                }
            }

            if (open && hasBody) {
                Spacer(Modifier.size(10.dp))
                when (tool.kind) {
                    "write" -> WriteBody(tool, copyPayload)
                    "edit" -> EditBody(tool, copyPayload)
                    "read" -> ReadBody(tool, fetchedImageBytes, onZoom = { lightbox = it })
                    "bash" -> BashBody(tool, copyPayload)
                    "todo" -> TodoBody(tool)
                    else -> GenericBody(tool, copyPayload)
                }
            }
        }
    }

    lightbox?.let { bmp ->
        Dialog(onDismissRequest = { lightbox = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                Modifier.fillMaxSize().background(Color(0xEB13111C)).clickable { lightbox = null }.padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bmp,
                    contentDescription = tool.path ?: "image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun ToolBadge(kind: String, name: String) {
    val (label, bg, fg) = when (kind) {
        "write" -> Triple("WRITE", Kinoko.mintWash, Kinoko.mint)
        "edit" -> Triple("EDIT", Kinoko.honeyWash, Kinoko.honey)
        "read" -> Triple("READ", Kinoko.cyanWash, Kinoko.cyan)
        "bash" -> Triple("BASH", Kinoko.lavenderWash, Kinoko.lavender)
        "search" -> Triple("SEARCH", Kinoko.peachWash, Kinoko.peach)
        "todo" -> Triple("PLAN", Kinoko.mintWash, Kinoko.mint)
        else -> Triple(name.uppercase().take(8), Kinoko.soft, Kinoko.text2)
    }
    Text(
        label,
        fontFamily = StudioMono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        color = fg,
        modifier = Modifier
            .background(bg, RoundedCornerShape(999.dp))
            .border(0.75.dp, fg.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun ToolMetaPills(tool: ToolItem) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (tool.added > 0 || tool.removed > 0) {
            if (tool.added > 0) {
                Text("+${tool.added}", fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.mint, fontWeight = FontWeight.Bold)
            }
            if (tool.removed > 0) {
                Text("-${tool.removed}", fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.coral, fontWeight = FontWeight.Bold)
            }
        } else if (tool.lineCount > 0) {
            Text("${tool.lineCount}L", fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.muted)
        }
        if (tool.exitCode != null) {
            val ok = tool.exitCode == 0
            Text(
                "exit ${tool.exitCode}",
                fontFamily = StudioMono,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (ok) Kinoko.mint else Kinoko.coral,
            )
        }
        if (tool.isImage) {
            Text("IMG", fontFamily = StudioMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Kinoko.peach)
        }
    }
}

@Composable
private fun WriteBody(tool: ToolItem, copyPayload: String) {
    var showAll by remember(tool.key) { mutableStateOf(false) }
    val code = tool.code.orEmpty()
    if (code.isNotBlank()) {
        val allLines = remember(code) { code.lines() }
        val limit = 16
        val shown = if (showAll || allLines.size <= limit) allLines else allLines.take(limit)
        CodePane(
            title = listOfNotNull(tool.lang?.takeIf { it.isNotBlank() }, "${allLines.size} lines").joinToString(" · "),
            lines = shown,
            lang = tool.lang.orEmpty(),
            copyText = copyPayload,
            moreCount = if (!showAll && allLines.size > limit) allLines.size - limit else 0,
            onShowMore = { showAll = true },
        )
    } else if (!tool.output.isNullOrBlank()) {
        OutputSnippet(tool.output, tool.failed)
    }
}

@Composable
private fun EditBody(tool: ToolItem, copyPayload: String) {
    var showAll by remember(tool.key) { mutableStateOf(false) }
    val diff = tool.diff.orEmpty()
    if (diff.isNotBlank()) {
        val allLines = remember(diff) { diff.trimEnd('\n').lines() }
        val limit = 20
        val shown = if (showAll || allLines.size <= limit) allLines else allLines.take(limit)
        Column(
            Modifier
                .fillMaxWidth()
                .background(Kinoko.codeBg, RoundedCornerShape(12.dp))
                .border(1.dp, Kinoko.line, RoundedCornerShape(12.dp))
                .padding(vertical = 8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    listOfNotNull(tool.lang?.takeIf { it.isNotBlank() }, "+${tool.added} / -${tool.removed}").joinToString(" · "),
                    fontFamily = StudioMono,
                    fontSize = 11.sp,
                    color = Kinoko.muted,
                    modifier = Modifier.weight(1f),
                )
                CopyMark(copyPayload, Modifier.size(22.dp), icon = 13.dp)
            }
            Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                for (line in shown) {
                    val (bg, fg) = when {
                        line.startsWith("+++") || line.startsWith("---") -> Color.Transparent to Kinoko.muted
                        line.startsWith("@@") -> Kinoko.diffHunkBg to Kinoko.lavender
                        line.startsWith("+") -> Kinoko.diffAddBg to Kinoko.mint
                        line.startsWith("-") -> Kinoko.diffDelBg to Kinoko.coral
                        else -> Color.Transparent to Kinoko.text2
                    }
                    Text(
                        line.ifEmpty { " " },
                        fontFamily = StudioMono,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = fg,
                        softWrap = false,
                        modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 10.dp, vertical = 1.dp),
                    )
                }
            }
            if (!showAll && allLines.size > limit) {
                Text(
                    "Show ${allLines.size - limit} more diff lines",
                    fontFamily = StudioMono,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Kinoko.honey,
                    modifier = Modifier.clickable { showAll = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    } else if (!tool.output.isNullOrBlank()) {
        OutputSnippet(tool.output, tool.failed)
    }
}

@Composable
private fun ReadBody(tool: ToolItem, fetchedBytes: ByteArray?, onZoom: (ImageBitmap) -> Unit) {
    val bitmaps = remember(tool.images, fetchedBytes) {
        val list = mutableListOf<ImageBitmap>()
        for (img in tool.images) {
            runCatching {
                val raw = Base64.decode(img.data, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()?.let { list += it }
            }
        }
        if (list.isEmpty() && fetchedBytes != null) {
            runCatching {
                BitmapFactory.decodeByteArray(fetchedBytes, 0, fetchedBytes.size)?.asImageBitmap()?.let { list += it }
            }
        }
        list
    }

    if (bitmaps.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (bmp in bitmaps) {
                Image(
                    bitmap = bmp,
                    contentDescription = tool.path ?: "read image",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 260.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Kinoko.cyanLine, RoundedCornerShape(12.dp))
                        .clickable { onZoom(bmp) },
                )
            }
            Text("Tap image to inspect", fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.cyan)
        }
        return
    }

    if (tool.isImage) {
        Text(
            tool.output ?: "Loading image preview…",
            fontFamily = StudioMono,
            fontSize = 12.sp,
            color = Kinoko.muted,
        )
        return
    }

    val output = tool.output.orEmpty()
    if (output.isNotBlank()) {
        var showAll by remember(tool.key) { mutableStateOf(false) }
        val lines = remember(output) { output.take(24_000).lines() }
        val limit = 12
        val shown = if (showAll || lines.size <= limit) lines else lines.take(limit)
        CodePane(
            title = listOfNotNull(tool.lang?.takeIf { it.isNotBlank() }, "${lines.size} lines").joinToString(" · "),
            lines = shown,
            lang = tool.lang.orEmpty(),
            copyText = output,
            moreCount = if (!showAll && lines.size > limit) lines.size - limit else 0,
            onShowMore = { showAll = true },
            showGutter = false,
        )
    }
}

@Composable
private fun BashBody(tool: ToolItem, copyPayload: String) {
    var showAll by remember(tool.key) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kinoko.codeBg, RoundedCornerShape(12.dp))
            .border(1.dp, Kinoko.line, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!tool.command.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "$ ${tool.command}",
                    fontFamily = StudioMono,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Kinoko.cyan,
                    modifier = Modifier.weight(1f),
                )
                CopyMark(copyPayload, Modifier.size(22.dp), icon = 13.dp)
            }
        }
        val out = tool.output.orEmpty()
        if (out.isNotBlank()) {
            val all = remember(out) { out.take(24_000).lines() }
            val limit = 14
            val shown = if (showAll || all.size <= limit) all else all.take(limit)
            val styled = remember(shown) { ansi(shown, ground = Kinoko.codeBg) }
            Text(
                styled,
                fontFamily = StudioMono,
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp,
                color = if (tool.failed) Kinoko.coral else Kinoko.text2,
                softWrap = false,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            )
            if (!showAll && all.size > limit) {
                Text(
                    "Show ${all.size - limit} more lines",
                    fontFamily = StudioMono,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Kinoko.lavender,
                    modifier = Modifier.clickable { showAll = true }.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun TodoBody(tool: ToolItem) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        for (item in tool.todos) {
            val done = item.status == "done" || item.status == "completed"
            val active = item.status == "in_progress"
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .size(8.dp)
                        .background(
                            when {
                                done -> Kinoko.mint
                                active -> Kinoko.honey
                                else -> Kinoko.faint
                            },
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (done) Kinoko.muted else Kinoko.text,
                    textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                )
            }
        }
    }
}

@Composable
private fun GenericBody(tool: ToolItem, copyPayload: String) {
    val out = tool.output ?: return
    var showAll by remember(tool.key) { mutableStateOf(false) }
    val all = remember(out) { out.take(20_000).lines() }
    val limit = 12
    val shown = if (showAll || all.size <= limit) all else all.take(limit)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kinoko.codeBg, RoundedCornerShape(12.dp))
            .border(1.dp, Kinoko.line, RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tool.pattern?.let { "matches for \"$it\"" } ?: "${all.size} lines",
                fontFamily = StudioMono,
                fontSize = 11.sp,
                color = Kinoko.peach,
                modifier = Modifier.weight(1f),
            )
            CopyMark(copyPayload, Modifier.size(22.dp), icon = 13.dp)
        }
        Text(
            shown.joinToString("\n"),
            fontFamily = StudioMono,
            fontSize = 11.5.sp,
            lineHeight = 16.5.sp,
            color = if (tool.failed) Kinoko.coral else Kinoko.text2,
            softWrap = false,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        )
        if (!showAll && all.size > limit) {
            Text(
                "Show ${all.size - limit} more lines",
                fontFamily = StudioMono,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Kinoko.peach,
                modifier = Modifier.clickable { showAll = true }.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun OutputSnippet(output: String, failed: Boolean) {
    Text(
        output.take(4000),
        fontFamily = StudioMono,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = if (failed) Kinoko.coral else Kinoko.text2,
    )
}

@Composable
private fun CodePane(
    title: String,
    lines: List<String>,
    lang: String,
    copyText: String,
    moreCount: Int,
    onShowMore: () -> Unit,
    showGutter: Boolean = true,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kinoko.codeBg, RoundedCornerShape(12.dp))
            .border(1.dp, Kinoko.line, RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontFamily = StudioMono, fontSize = 11.sp, color = Kinoko.muted, modifier = Modifier.weight(1f))
            CopyMark(copyText, Modifier.size(22.dp), icon = 13.dp)
        }
        val gutterWidth = lines.size.toString().length.coerceAtLeast(2)
        val highlighted = remember(lines, lang, showGutter) {
            buildAnnotatedString {
                lines.forEachIndexed { i, line ->
                    if (i > 0) append('\n')
                    if (showGutter) {
                        withStyle(SpanStyle(color = Kinoko.faint)) {
                            append((i + 1).toString().padStart(gutterWidth))
                            append("  ")
                        }
                    }
                    append(highlightStudioLine(line))
                }
            }
        }
        Text(
            highlighted,
            fontFamily = StudioMono,
            fontSize = 12.sp,
            lineHeight = 17.5.sp,
            softWrap = false,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        )
        if (moreCount > 0) {
            Text(
                "Show $moreCount more lines",
                fontFamily = StudioMono,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Kinoko.mint,
                modifier = Modifier.clickable(onClick = onShowMore).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

private val STUDIO_KEYWORDS = setOf(
    "fn", "pub", "priv", "let", "mut", "move", "struct", "enum", "service", "layer", "provide",
    "needs", "fails", "match", "if", "else", "for", "in", "while", "loop", "return", "break",
    "continue", "try", "catch", "namespace", "const", "type", "import", "package", "fun", "val",
    "var", "class", "object", "interface", "sealed", "data", "override", "when", "def", "async",
    "await", "export", "from", "true", "false", "null", "None", "Some", "Ok", "Err",
)

/** Kinoko Studio (:4200) botanical-psychedelic tokenizer: mint strings, honey numbers, peach keywords, cyan types, lavender annotations. */
private fun highlightStudioLine(line: String): AnnotatedString = buildAnnotatedString {
    val trimmed = line.trimStart()
    if (trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("--")) {
        withStyle(SpanStyle(color = Kinoko.faint, fontStyle = FontStyle.Italic)) { append(line) }
        return@buildAnnotatedString
    }
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            c == '"' || c == '\'' -> {
                var j = i + 1
                while (j < line.length && line[j] != c) {
                    if (line[j] == '\\' && j + 1 < line.length) j += 2 else j++
                }
                val end = (j + 1).coerceAtMost(line.length)
                withStyle(SpanStyle(color = Kinoko.mint)) { append(line.substring(i, end)) }
                i = end
            }
            c == '/' && i + 1 < line.length && line[i + 1] == '/' -> {
                withStyle(SpanStyle(color = Kinoko.faint, fontStyle = FontStyle.Italic)) { append(line.substring(i)) }
                i = line.length
            }
            c.isDigit() && (i == 0 || !line[i - 1].isLetterOrDigit()) -> {
                var j = i
                while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_' || line[j] == '.')) j++
                withStyle(SpanStyle(color = Kinoko.honey)) { append(line.substring(i, j)) }
                i = j
            }
            c.isLetter() || c == '_' || c == '@' -> {
                var j = i + 1
                while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                val word = line.substring(i, j)
                when {
                    word.startsWith("@") -> withStyle(SpanStyle(color = Kinoko.lavender)) { append(word) }
                    word in STUDIO_KEYWORDS -> withStyle(SpanStyle(color = Kinoko.peach, fontWeight = FontWeight.SemiBold)) { append(word) }
                    word[0].isUpperCase() -> withStyle(SpanStyle(color = Kinoko.cyan)) { append(word) }
                    else -> withStyle(SpanStyle(color = Kinoko.text)) { append(word) }
                }
                i = j
            }
            else -> {
                withStyle(SpanStyle(color = Kinoko.text2)) { append(c) }
                i++
            }
        }
    }
}
