package dev.kinoko.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinoko.app.data.Connection
import dev.kinoko.app.ui.AgentsScreen
import dev.kinoko.app.ui.Blocks
import dev.kinoko.app.ui.ChatScreen
import dev.kinoko.app.ui.Kinoko
import dev.kinoko.app.ui.KinokoTheme
import dev.kinoko.app.ui.LocalBlocks
import dev.kinoko.app.ui.PairScreen

class MainActivity : ComponentActivity() {
    private val vm: HubCore by lazy { (application as KinokoApp).core }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        handle(intent)
        setContent { KinokoTheme { App(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.resume()
        vm.nudge()
        if (vm.paired) {
            HubService.start(this)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun handle(intent: Intent?) {
        intent?.getStringExtra(Notifier.EXTRA_AGENT)?.let { vm.open(it) }
        val link = intent?.data?.toString() ?: return
        if (link.startsWith("kinoko://pair")) vm.pairWith(link)
    }
}

private enum class Screen { PAIR, AGENTS, CHAT }

@Composable
fun App(vm: HubCore) {
    val state by vm.state.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }

    val activeHub = state.hosts.firstOrNull { it.id == state.selectedHostId } ?: state.hub
    val screen = when {
        state.addingHost || state.hosts.isEmpty() || (state.hosts.size == 1 && connection == Connection.Unpaired && state.agents.isEmpty()) -> Screen.PAIR
        state.open != null -> Screen.CHAT
        else -> Screen.AGENTS
    }
    BackHandler(screen == Screen.CHAT) { vm.close() }
    BackHandler(screen == Screen.PAIR && state.addingHost) { vm.cancelAddHost() }
    val blocks = remember(state.rendered) { Blocks(state.rendered, vm::render) }
    CompositionLocalProvider(LocalBlocks provides blocks) {
        Box(Modifier.fillMaxSize().background(Kinoko.night)) {
            // Kinoko Studio (:4200) ambient botanical radial auras: coral, lavender, mint, honey.
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0x29FF5A5F), Color.Transparent),
                        center = Offset(w * 0.14f, h * 0.10f),
                        radius = w * 0.85f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0x26C09EFF), Color.Transparent),
                        center = Offset(w * 0.88f, h * 0.18f),
                        radius = w * 0.90f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0x216EE7A8), Color.Transparent),
                        center = Offset(w * 0.80f, h * 0.85f),
                        radius = w * 0.85f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0x1AFFD75F), Color.Transparent),
                        center = Offset(w * 0.22f, h * 0.88f),
                        radius = w * 0.78f,
                    ),
                )
            }
            AnimatedContent(
                screen,
                transitionSpec = {
                    if (targetState == Screen.CHAT) slideInHorizontally { it / 3 } + fadeIn() togetherWith slideOutHorizontally { -it / 6 } + fadeOut()
                    else slideInHorizontally { -it / 6 } + fadeIn() togetherWith slideOutHorizontally { it / 3 } + fadeOut()
                },
                label = "screen",
            ) { target ->
                when (target) {
                    Screen.PAIR -> PairScreen(
                        busy = state.pairing,
                        error = state.pairingError ?: if (!state.addingHost && connection == Connection.Unpaired) "This phone is no longer paired with the computer: pair it again." else null,
                        onLink = vm::pairWith,
                        onCancel = if (state.addingHost) vm::cancelAddHost else null,
                    )
                    Screen.AGENTS -> AgentsScreen(
                        host = (if ((connection as? Connection.Online)?.local == true) activeHub?.lan?.host else null) ?: activeHub?.displayName ?: "",
                        connection = connection,
                        hosts = state.hosts,
                        connections = state.connections,
                        selectedHostId = state.selectedHostId,
                        onSelectHost = vm::selectHost,
                        onAddHost = vm::startAddHost,
                        bloodVersion = state.bloodVersion,
                        agents = state.agents,
                        profile = state.profile,
                        projects = state.projects,
                        attachedHarnesses = state.attachedHarnesses,
                        projectsLoading = state.projectsLoading,
                        folders = state.folders,
                        onFolders = { vm.findFolders(it) },
                        onOpen = vm::open,
                        onOpenJobs = vm::openJobs,
                        onStop = vm::stop,
                        onLoadProjects = { vm.loadProjects() },
                        onStart = { cwd, session, harness -> vm.start(cwd, session, harness) },
                        onForget = { vm.forget() },
                        backends = state.backends,
                        backendSwitching = state.backendSwitching,
                        onRefreshBackends = vm::loadBackends,
                        onSwitchBackend = vm::switchBackend,
                        onStopBackend = vm::stopBackend,
                    )
                    Screen.CHAT -> {
                        val key = state.open.orEmpty()
                        ChatScreen(
                            agent = state.agents.firstOrNull { it.globalKey == key },
                            agentKey = key,
                            transcript = key.takeIf { it.isNotBlank() }?.let { state.transcripts[it] },
                            connection = connection,
                            onBack = vm::close,
                            onSay = vm::say,
                            onFollowUp = vm::followUp,
                            onAbort = vm::abort,
                            onStop = { key.takeIf { it.isNotBlank() }?.let(vm::stop) },
                            commands = key.takeIf { it.isNotBlank() }?.let { state.commands[it] }.orEmpty(),
                            panel = state.panel,
                            panelCommand = state.panelCommand,
                            commandBusy = state.commandBusy,
                            onClosePanel = vm::closePanel,
                            onRefreshPanel = vm::refreshPanel,
                            onLoadCommands = vm::loadCommands,
                            onCommand = { name, arg -> vm.command(name, arg) },
                            onApprove = { request, allow, remember -> key.takeIf { it.isNotBlank() }?.let { vm.approve(it, request, allow, remember) } },
                            toolImages = state.toolImages,
                            onRequestToolImage = vm::loadToolImage,
                            speech = state.speech,
                            speaker = state.speaker,
                            onSpeaker = vm::toggleSpeaker,
                            backends = state.backends,
                            backendSwitching = state.backendSwitching,
                            onRefreshBackends = vm::loadBackends,
                            onSwitchBackend = vm::switchBackend,
                            onStopBackend = vm::stopBackend,
                        )
                    }
                }
            }
        }
    }
}
