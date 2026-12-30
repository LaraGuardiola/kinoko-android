package dev.kinoko.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kinoko.app.data.BackendsState
import java.util.Locale

private val THINKING_LEVELS = listOf("off", "low", "medium", "high", "extreme")

@Composable
fun GpuStatusPill(
    backends: BackendsState?,
    switching: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSwitching = switching || backends?.switching != null
    val active = backends?.active
    val dotColor = when {
        isSwitching -> Kinoko.honey
        active != null -> Kinoko.mint
        else -> Kinoko.muted
    }
    val pulse = rememberInfiniteTransition(label = "gpu_pulse").animateFloat(
        0.35f,
        1f,
        infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "gpu_alpha",
    )
    val label = when {
        backends?.switching != null -> "→ ${backends.switching.to}"
        isSwitching -> "switching…"
        active != null -> active
        else -> "GPU"
    }
    val vramSuffix = backends?.gpu?.takeIf { it.vramTotalMb > 0 }?.let { g ->
        String.format(Locale.US, " %.1fG", g.vramUsedMb / 1024.0)
    }.orEmpty()

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (isSwitching) Kinoko.honey.copy(alpha = 0.14f) else Kinoko.panel,
        border = BorderStroke(
            1.dp,
            when {
                isSwitching -> Kinoko.honey.copy(alpha = 0.55f)
                active != null -> Kinoko.mint.copy(alpha = 0.40f)
                else -> Kinoko.line
            },
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .alpha(if (isSwitching) pulse.value else 1f)
                    .background(dotColor, CircleShape),
            )
            Text(
                "$label$vramSuffix",
                fontFamily = StudioMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = if (isSwitching) Kinoko.honey else Kinoko.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendSheet(
    backends: BackendsState?,
    switching: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSwitch: (backendId: String, force: Boolean) -> Unit,
    onStop: (force: Boolean) -> Unit,
    onThinking: ((level: String) -> Unit)? = null,
) {
    var forceNext by remember { mutableStateOf(false) }
    val isSwitching = switching || backends?.switching != null
    val gpu = backends?.gpu
    val ram = backends?.ram
    val vramPct = if (gpu != null && gpu.vramTotalMb > 0) {
        (gpu.vramUsedMb.toFloat() / gpu.vramTotalMb.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val ramPct = if (ram != null && ram.totalMb > 0) {
        (ram.usedMb.toFloat() / ram.totalMb.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Kinoko.night2,
        contentColor = Kinoko.text,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Memory, contentDescription = null, tint = Kinoko.mint, modifier = Modifier.size(20.dp))
                    Text(
                        "Load Balancer",
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Kinoko.text,
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "refresh gpu", tint = Kinoko.text2)
                }
            }

            if ((gpu != null && gpu.vramTotalMb > 0) || (ram != null && ram.totalMb > 0)) {
                val barColor = when {
                    vramPct > 0.88f -> Kinoko.coral
                    vramPct > 0.62f -> Kinoko.honey
                    else -> Kinoko.mint
                }
                val ramBarColor = when {
                    ramPct > 0.88f -> Kinoko.coral
                    ramPct > 0.68f -> Kinoko.honey
                    else -> Kinoko.lavender
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Kinoko.panel)
                        .border(1.dp, Kinoko.line, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (gpu != null && gpu.vramTotalMb > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "VRAM · ${gpu.name.ifBlank { "GPU" }}",
                                    fontFamily = StudioMono,
                                    fontSize = 11.sp,
                                    color = Kinoko.text2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    String.format(Locale.US, "%.1f / %.1f GB · %d°C", gpu.vramUsedMb / 1024.0, gpu.vramTotalMb / 1024.0, gpu.tempC),
                                    fontFamily = StudioMono,
                                    fontSize = 11.sp,
                                    color = barColor,
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Kinoko.night),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(vramPct)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(barColor),
                                )
                            }
                        }
                    }
                    if (ram != null && ram.totalMb > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "RAM",
                                    fontFamily = StudioMono,
                                    fontSize = 11.sp,
                                    color = Kinoko.text2,
                                )
                                Text(
                                    String.format(Locale.US, "%.1f / %.1f GB (%d%%)", ram.usedMb / 1024.0, ram.totalMb / 1024.0, (ramPct * 100).toInt()),
                                    fontFamily = StudioMono,
                                    fontSize = 11.sp,
                                    color = ramBarColor,
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Kinoko.night),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(ramPct)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(ramBarColor),
                                )
                            }
                        }
                    }
                    if (backends?.switching != null) {
                        Text(
                            "Switching → ${backends.switching.to} (${backends.switching.phase})…",
                            fontFamily = StudioMono,
                            fontSize = 11.sp,
                            color = Kinoko.honey,
                        )
                    } else if ((backends?.busy ?: 0) > 0) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${backends?.busy ?: 0} active run(s) — safe switch blocked",
                                fontFamily = StudioMono,
                                fontSize = 11.sp,
                                color = Kinoko.honey,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                onClick = { forceNext = !forceNext },
                                shape = RoundedCornerShape(10.dp),
                                color = if (forceNext) Kinoko.coral.copy(alpha = 0.22f) else Kinoko.night,
                                border = BorderStroke(1.dp, if (forceNext) Kinoko.coral else Kinoko.line),
                            ) {
                                Text(
                                    if (forceNext) "Force ON" else "Allow force",
                                    fontFamily = StudioMono,
                                    fontSize = 10.sp,
                                    color = if (forceNext) Kinoko.coral else Kinoko.text2,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            val list = backends?.backends.orEmpty()
            if (list.isEmpty()) {
                Text(
                    "Loading local GPU backends…",
                    fontFamily = StudioMono,
                    fontSize = 12.sp,
                    color = Kinoko.muted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (b in list) {
                        val accent = when {
                            b.kind == "media" -> Kinoko.honey
                            b.id == "nemochonk" -> Kinoko.lavender
                            else -> Kinoko.mint
                        }
                        val isTarget = backends?.switching?.to == b.id
                        Surface(
                            onClick = {
                                if (!isSwitching) {
                                    onSwitch(b.id, forceNext)
                                    forceNext = false
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                b.active -> accent.copy(alpha = 0.14f)
                                isTarget -> Kinoko.honey.copy(alpha = 0.12f)
                                else -> Kinoko.panel
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    b.active -> accent.copy(alpha = 0.55f)
                                    isTarget -> Kinoko.honey.copy(alpha = 0.55f)
                                    else -> Kinoko.line
                                },
                            ),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 13.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(9.dp)
                                        .background(
                                            when {
                                                b.active -> accent
                                                isTarget -> Kinoko.honey
                                                else -> Kinoko.faint
                                            },
                                            CircleShape,
                                        ),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        b.label,
                                        fontFamily = StudioSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = Kinoko.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildString {
                                        append(b.id)
                                        if (b.port > 0) append(" · :${b.port}")
                                        if (b.slots > 1) append(" · ${b.slots} slots")
                                        if (b.contextWindow > 0) append(" · ${b.contextWindow / 1024}K")
                                    }
                                    Text(
                                        meta,
                                        fontFamily = StudioMono,
                                        fontSize = 11.sp,
                                        color = Kinoko.muted,
                                    )
                                }
                                if (b.active) {
                                    Text(
                                        "LIVE",
                                        fontFamily = StudioMono,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = accent,
                                    )
                                } else if (isTarget) {
                                    Text(
                                        "…",
                                        fontFamily = StudioMono,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = Kinoko.honey,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (onThinking != null) {
                HorizontalDivider(color = Kinoko.line)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Dynamic Thinking (this session & default)",
                        fontFamily = StudioMono,
                        fontSize = 11.sp,
                        color = Kinoko.lavender,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (lvl in THINKING_LEVELS) {
                            Surface(
                                onClick = { onThinking(lvl) },
                                shape = RoundedCornerShape(10.dp),
                                color = Kinoko.panel,
                                border = BorderStroke(1.dp, Kinoko.lavender.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    lvl,
                                    fontFamily = StudioMono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = Kinoko.lavender,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (backends?.active != null) {
                Surface(
                    onClick = {
                        if (!isSwitching) {
                            onStop(forceNext)
                            forceNext = false
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = Kinoko.coral.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Kinoko.coral.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null, tint = Kinoko.coral, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "Stop GPU engine (free VRAM)",
                            fontFamily = StudioSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Kinoko.coral,
                        )
                    }
                }
            }
        }
    }
}
