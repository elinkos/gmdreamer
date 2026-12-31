package com.example.ui.studio

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.domain.model.GameProject
import com.example.domain.model.TunableParam
import com.example.domain.runtime.PocketEngineRuntime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

private data class DpadState(
    val left: Boolean = false,
    val right: Boolean = false,
    val up: Boolean = false,
    val down: Boolean = false
)

private data class DebugNodeSummary(
    val name: String,
    val x: Int,
    val y: Int
)

private data class DebugVarSummary(
    val key: String,
    val value: String
)

private data class RuntimeDebugSnapshot(
    val fps: Int = 60,
    val paused: Boolean = false,
    val nodeCount: Int = 0,
    val guiCount: Int = 0,
    val nodes: List<DebugNodeSummary> = emptyList(),
    val selfVars: List<DebugVarSummary> = emptyList()
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PlayTab(
    project: GameProject,
    workspaceState: WorkspaceUiState,
    onRestart: () -> Unit,
    onLog: (String, String) -> Unit,
    onAskAiToFixError: (String) -> Unit,
    onParamChange: (String, Double) -> Unit = { _, _ -> },
    onFullscreenChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val studioColors = LocalStudioColors.current

    var showGamepad by remember { mutableStateOf(true) }
    var useAnalogJoystick by remember { mutableStateOf(true) }
    var isFullscreen by remember { mutableStateOf(false) }
    LaunchedEffect(isFullscreen) {
        onFullscreenChange(isFullscreen)
    }
    var showDebugTools by remember { mutableStateOf(false) }
    var showLiveParams by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    var showDebugger by remember { mutableStateOf(false) }
    var isPaused by remember(project.id, workspaceState.runtimeRunToken) { mutableStateOf(false) }
    var debugSnapshot by remember(project.id, workspaceState.runtimeRunToken) {
        mutableStateOf<RuntimeDebugSnapshot?>(null)
    }

    val initialScene = remember(project.id, project.sceneJson) { project.parsedScene2D() }
    var shaderActive by remember(project.id, initialScene.world.shaderEnabled) {
        mutableStateOf(initialScene.world.shaderEnabled && project.shaderCode.isNotBlank())
    }
    var physicsDebug by remember(project.id) { mutableStateOf(initialScene.world.showPhysicsDebug) }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    val webView = remember(context) {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.parseColor("#050814"))
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = WebView.OVER_SCROLL_NEVER

            settings.javaScriptEnabled = true
            // Enable localStorage so Defold sys.save / sys.load persists per project
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mediaPlaybackRequiresUserGesture = false

            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        val msg = consoleMessage.message().orEmpty()
                        if (msg.isNotBlank()) {
                            post { onLog("ERROR", msg) }
                        }
                    }
                    return super.onConsoleMessage(consoleMessage)
                }
            }
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onLog(level: String, message: String) {
                        post { onLog(level, message) }
                    }
                },
                "PocketBridge"
            )
        }
    }

    DisposableEffect(webView) {
        onDispose {
            webView.removeJavascriptInterface("PocketBridge")
            webView.destroy()
        }
    }

    // Reload HTML only when code, shader, scene, sprites, orientation, or run token changes
    LaunchedEffect(
        workspaceState.runtimeRunToken,
        project.code,
        project.shaderCode,
        project.sceneJson,
        project.orientation,
        project.sprites
    ) {
        isPaused = false
        val html = PocketEngineRuntime.buildPreviewHtml(project)
        webView.loadDataWithBaseURL("https://pocketforge.local/", html, "text/html", "UTF-8", null)
    }

    // Push live parameter slider changes immediately without reloading the canvas
    LaunchedEffect(project.tunableParams) {
        val json = PocketEngineRuntime.buildParamsJson(project.tunableParams)
        webView.evaluateJavascript("if (window.__pfUpdateParams) window.__pfUpdateParams($json);", null)
    }

    LaunchedEffect(shaderActive) {
        webView.evaluateJavascript("if (window.__pfSetShaderEnabled) window.__pfSetShaderEnabled($shaderActive);", null)
    }

    LaunchedEffect(physicsDebug) {
        webView.evaluateJavascript("if (window.__pfSetPhysicsDebug) window.__pfSetPhysicsDebug($physicsDebug);", null)
    }

    LaunchedEffect(isPaused) {
        webView.evaluateJavascript("if (window.__pfSetPaused) window.__pfSetPaused($isPaused);", null)
    }

    // Poll live runtime debugger snapshot when Inspector or Fullscreen HUD is open
    LaunchedEffect(showDebugger, isFullscreen, workspaceState.runtimeRunToken) {
        if (!showDebugger && !isFullscreen) return@LaunchedEffect
        while (true) {
            webView.evaluateJavascript(
                "window.__pfGetDebugSnapshot ? window.__pfGetDebugSnapshot() : null;"
            ) { raw ->
                parseDebugSnapshot(raw)?.let { debugSnapshot = it }
            }
            delay(420L)
        }
    }

    fun sendGamepadInput(key: String, pressed: Boolean) {
        webView.evaluateJavascript("if (window.__pfSetInput) window.__pfSetInput('$key', $pressed);", null)
    }

    fun sendDpadInput(state: DpadState) {
        webView.evaluateJavascript(
            "if (window.__pfSetDpad) window.__pfSetDpad(${state.left}, ${state.right}, ${state.up}, ${state.down});",
            null
        )
    }

    fun sendAnalogInput(dx: Float, dy: Float) {
        webView.evaluateJavascript(
            "if (window.__pfSetAnalog) window.__pfSetAnalog($dx, $dy);",
            null
        )
    }

    fun stepOneFrame() {
        isPaused = true
        webView.evaluateJavascript("if (window.__pfStepOnce) window.__pfStepOnce();", null)
        webView.evaluateJavascript(
            "window.__pfGetDebugSnapshot ? window.__pfGetDebugSnapshot() : null;"
        ) { raw ->
            parseDebugSnapshot(raw)?.let { debugSnapshot = it }
        }
    }

    if (isFullscreen) {
        // Fullscreen Immersive Play Mode with Translucent Floating Controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050814))
        ) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )

            // Top-right floating HUD pill (FPS, Pause, Restart, Exit Fullscreen)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xCC0F172A),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${debugSnapshot?.fps ?: 60} FPS",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = Color(0xFF4ADE80),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    FullscreenHudChip(
                        icon = Icons.Default.Gamepad,
                        contentDesc = if (useAnalogJoystick) "切换十字键" else "切换摇杆",
                        testTag = "fullscreen_joystick_toggle",
                        onClick = { useAnalogJoystick = !useAnalogJoystick }
                    )
                    FullscreenHudChip(
                        icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDesc = if (isPaused) "继续" else "暂停",
                        testTag = "fullscreen_pause_toggle",
                        onClick = { isPaused = !isPaused }
                    )
                    FullscreenHudChip(
                        icon = Icons.Default.Refresh,
                        contentDesc = "重开",
                        testTag = "fullscreen_restart",
                        onClick = {
                            isPaused = false
                            onRestart()
                        }
                    )
                    FullscreenHudChip(
                        icon = Icons.Default.CloseFullscreen,
                        contentDesc = "退出全屏",
                        testTag = "fullscreen_exit_button",
                        onClick = { isFullscreen = false }
                    )
                }
            }

            // Bottom floating translucent virtual controls
            if (showGamepad) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    if (useAnalogJoystick) {
                        VirtualAnalogJoystick(
                            totalSize = 122.dp,
                            translucent = true,
                            onAnalogChange = ::sendAnalogInput
                        )
                    } else {
                        ContinuousDpad(
                            totalSize = 122.dp,
                            translucent = true,
                            onDpadChange = ::sendDpadInput
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        GamepadTextButton(
                            label = "B",
                            inputKey = "b",
                            width = 56.dp,
                            height = 56.dp,
                            isCircle = true,
                            translucent = true,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            onInput = ::sendGamepadInput
                        )
                        GamepadTextButton(
                            label = "A",
                            inputKey = "a",
                            width = 64.dp,
                            height = 64.dp,
                            isCircle = true,
                            translucent = true,
                            accentColor = MaterialTheme.colorScheme.primary,
                            onInput = ::sendGamepadInput,
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Primary Play Controls (high-frequency actions first; debug tools grouped into collapsible drawer)
        val hasRuntimeError = workspaceState.latestRuntimeError != null
        val activeDebugCount = listOf(showDebugger, physicsDebug, showConsole).count { it }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = false,
                    onClick = {
                        isPaused = false
                        onRestart()
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("重开") },
                    modifier = Modifier.testTag("play_restart_button")
                )
                FilterChip(
                    selected = isPaused,
                    onClick = { isPaused = !isPaused },
                    leadingIcon = {
                        Icon(
                            if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (isPaused) "继续" else "暂停") },
                    modifier = Modifier.testTag("play_pause_button")
                )
                FilterChip(
                    selected = isFullscreen,
                    onClick = { isFullscreen = true },
                    leadingIcon = {
                        Icon(Icons.Default.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("全屏") },
                    modifier = Modifier.testTag("play_fullscreen_button")
                )
                FilterChip(
                    selected = showGamepad,
                    onClick = { showGamepad = !showGamepad },
                    leadingIcon = {
                        Icon(Icons.Default.Gamepad, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("手柄") },
                    modifier = Modifier.testTag("play_toggle_gamepad")
                )
                if (showGamepad) {
                    FilterChip(
                        selected = useAnalogJoystick,
                        onClick = { useAnalogJoystick = !useAnalogJoystick },
                        label = { Text(if (useAnalogJoystick) "摇杆" else "十字键") },
                        modifier = Modifier.testTag("play_toggle_joystick_mode")
                    )
                }
                if (project.tunableParams.isNotEmpty()) {
                    FilterChip(
                        selected = showLiveParams,
                        onClick = { showLiveParams = !showLiveParams },
                        leadingIcon = {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("调参") },
                        modifier = Modifier.testTag("play_toggle_live_params")
                    )
                }
                FilterChip(
                    selected = showDebugTools || activeDebugCount > 0,
                    onClick = { showDebugTools = !showDebugTools },
                    leadingIcon = {
                        Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            when {
                                hasRuntimeError -> "调试(!)"
                                activeDebugCount > 0 -> "调试($activeDebugCount)"
                                else -> "调试"
                            }
                        )
                    },
                    colors = if (hasRuntimeError) {
                        FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            labelColor = MaterialTheme.colorScheme.onErrorContainer,
                            iconColor = MaterialTheme.colorScheme.error,
                            selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.error
                        )
                    } else {
                        FilterChipDefaults.filterChipColors()
                    },
                    modifier = Modifier.testTag("play_toggle_debug_drawer")
                )
            }

            Spacer(Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = project.resolvedEngineType.shortBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }

        // Collapsible Secondary Debug Toolbar (Single-Step, Debugger, Hitboxes, Shader, Logs)
        AnimatedVisibility(visible = showDebugTools) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = false,
                    onClick = { stepOneFrame() },
                    leadingIcon = {
                        Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("单步") },
                    modifier = Modifier.testTag("play_step_button")
                )
                FilterChip(
                    selected = showDebugger,
                    onClick = { showDebugger = !showDebugger },
                    leadingIcon = {
                        Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("调试器") },
                    modifier = Modifier.testTag("play_toggle_debugger")
                )
                FilterChip(
                    selected = physicsDebug,
                    onClick = { physicsDebug = !physicsDebug },
                    label = { Text("碰撞框") },
                    modifier = Modifier.testTag("play_toggle_physics_debug")
                )
                if (project.shaderCode.isNotBlank()) {
                    FilterChip(
                        selected = shaderActive,
                        onClick = { shaderActive = !shaderActive },
                        label = { Text("Shader") },
                        modifier = Modifier.testTag("play_toggle_shader")
                    )
                }
                FilterChip(
                    selected = showConsole,
                    onClick = { showConsole = !showConsole },
                    leadingIcon = {
                        Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("日志(${workspaceState.runtimeLogs.size})") },
                    modifier = Modifier.testTag("play_toggle_console")
                )
            }
        }

        // Collapsible Inline Live Parameter Sliders (tune gameplay feel without leaving PlayTab)
        AnimatedVisibility(visible = showLiveParams && project.tunableParams.isNotEmpty()) {
            PlayLiveParamsPanel(
                params = project.tunableParams,
                onParamChange = onParamChange
            )
        }

        // One-tap AI Agent Auto-Fix banner when a JS runtime error occurs
        AnimatedVisibility(visible = workspaceState.latestRuntimeError != null) {
            val errText = workspaceState.latestRuntimeError.orEmpty()
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "检测到运行报错",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = errText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2
                        )
                    }
                    Button(
                        onClick = { onAskAiToFixError(errText) },
                        enabled = !workspaceState.isAiBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("ai_autofix_error_button")
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Agent 修复")
                    }
                }
            }
        }

        // WebView Game Canvas (fills available space; supports direct screen touch & drag)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF050814),
            border = BorderStroke(1.dp, studioColors.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Collapsible Live Runtime Debugger Inspector
        AnimatedVisibility(visible = showDebugger) {
            LiveRuntimeDebuggerPanel(snapshot = debugSnapshot)
        }

        // Collapsible Runtime Console
        AnimatedVisibility(visible = showConsole) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = studioColors.editorBackground,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
            ) {
                if (workspaceState.runtimeLogs.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "暂无 print / console.log 输出或报错",
                            style = MaterialTheme.typography.labelMedium,
                            color = studioColors.editorGutter
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(workspaceState.runtimeLogs) { log ->
                            Text(
                                text = "[${log.level}] ${log.message}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = if (log.level == "ERROR") MaterialTheme.colorScheme.error else studioColors.editorText
                            )
                        }
                    }
                }
            }
        }

        // Responsive Virtual Arcade Gamepad (Analog Joystick or Classic D-Pad + multi-touch A/B/START)
        AnimatedVisibility(visible = showGamepad) {
            VirtualGamepadDeck(
                useAnalogJoystick = useAnalogJoystick,
                onAnalogChange = ::sendAnalogInput,
                onDpadChange = ::sendDpadInput,
                onButtonInput = ::sendGamepadInput
            )
        }
    }
}

@Composable
private fun FullscreenHudChip(
    icon: ImageVector,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.12f),
        modifier = Modifier
            .size(36.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDesc, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun LiveRuntimeDebuggerPanel(snapshot: RuntimeDebugSnapshot?) {
    val studioColors = LocalStudioColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = studioColors.editorBackground,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .testTag("live_runtime_debugger_panel")
    ) {
        if (snapshot == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "正在读取运行时状态...",
                    style = MaterialTheme.typography.labelMedium,
                    color = studioColors.editorGutter
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FPS: ${snapshot.fps} · ${if (snapshot.paused) "已暂停" else "运行中"}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (snapshot.paused) Color(0xFFFACC15) else Color(0xFF4ADE80)
                    )
                    Text(
                        text = "GO: ${snapshot.nodeCount} · GUI: ${snapshot.guiCount}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = studioColors.editorText
                    )
                }

                // self.* variables strip
                if (snapshot.selfVars.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        snapshot.selfVars.forEach { v ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            ) {
                                Text(
                                    text = "self.${v.key}=${v.value}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = studioColors.editorText,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Active GO positions list
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(snapshot.nodes) { n ->
                        Text(
                            text = "GO /${n.name}  pos=(${n.x}, ${n.y})",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = studioColors.editorGutter,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun parseDebugSnapshot(raw: String?): RuntimeDebugSnapshot? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return try {
        val unwrapped = if (raw.startsWith("\"")) {
            JSONTokener(raw).nextValue() as? String ?: return null
        } else {
            raw
        }
        val obj = JSONObject(unwrapped)
        val nodesArr = obj.optJSONArray("nodes")
        val nodes = buildList {
            if (nodesArr != null) {
                for (i in 0 until nodesArr.length()) {
                    val item = nodesArr.optJSONObject(i) ?: continue
                    add(
                        DebugNodeSummary(
                            name = item.optString("name", "go"),
                            x = item.optInt("x", 0),
                            y = item.optInt("y", 0)
                        )
                    )
                }
            }
        }
        val varsArr = obj.optJSONArray("selfVars")
        val selfVars = buildList {
            if (varsArr != null) {
                for (i in 0 until varsArr.length()) {
                    val item = varsArr.optJSONObject(i) ?: continue
                    add(
                        DebugVarSummary(
                            key = item.optString("k", ""),
                            value = item.optString("v", "")
                        )
                    )
                }
            }
        }
        RuntimeDebugSnapshot(
            fps = obj.optInt("fps", 60),
            paused = obj.optBoolean("paused", false),
            nodeCount = obj.optInt("nodeCount", nodes.size),
            guiCount = obj.optInt("guiCount", 0),
            nodes = nodes,
            selfVars = selfVars
        )
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun VirtualGamepadDeck(
    useAnalogJoystick: Boolean,
    onAnalogChange: (Float, Float) -> Unit,
    onDpadChange: (DpadState) -> Unit,
    onButtonInput: (String, Boolean) -> Unit
) {
    val studioColors = LocalStudioColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = studioColors.gamepadDeck,
        border = BorderStroke(1.dp, studioColors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            val isCompactPhone = maxWidth < 340.dp
            val dpadTotalSize = if (isCompactPhone) 114.dp else 128.dp
            val bSize = if (isCompactPhone) 48.dp else 54.dp
            val aSize = if (isCompactPhone) 54.dp else 60.dp
            val startW = if (isCompactPhone) 52.dp else 62.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Smooth Virtual Analog Joystick or Unified Slide D-Pad
                if (useAnalogJoystick) {
                    VirtualAnalogJoystick(
                        totalSize = dpadTotalSize,
                        translucent = false,
                        onAnalogChange = onAnalogChange
                    )
                } else {
                    ContinuousDpad(
                        totalSize = dpadTotalSize,
                        translucent = false,
                        onDpadChange = onDpadChange
                    )
                }

                // Center: Start button
                GamepadTextButton(
                    label = "START",
                    inputKey = "start",
                    width = startW,
                    height = 36.dp,
                    isCircle = false,
                    translucent = false,
                    onInput = onButtonInput
                )

                // Right: B & A Action Buttons (diagonally staggered like classic handhelds for thumb arc)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (isCompactPhone) 8.dp else 12.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    GamepadTextButton(
                        label = "B",
                        inputKey = "b",
                        width = bSize,
                        height = bSize,
                        isCircle = true,
                        translucent = false,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onInput = onButtonInput,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                    GamepadTextButton(
                        label = "A",
                        inputKey = "a",
                        width = aSize,
                        height = aSize,
                        isCircle = true,
                        translucent = false,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onInput = onButtonInput,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayLiveParamsPanel(
    params: List<TunableParam>,
    onParamChange: (String, Double) -> Unit
) {
    val studioColors = LocalStudioColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, studioColors.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 156.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            params.forEach { param ->
                val range = (param.max - param.min).coerceAtLeast(0.001)
                val formattedValue = if (param.step >= 1.0) {
                    param.value.toInt().toString()
                } else {
                    String.format(Locale.US, "%.2f", param.value)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = param.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = formattedValue,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = param.value.toFloat().coerceIn(param.min.toFloat(), param.max.toFloat()),
                    onValueChange = { raw ->
                        val snapped = if (param.step > 0.0) {
                            kotlin.math.round(raw / param.step) * param.step
                        } else {
                            raw.toDouble()
                        }
                        onParamChange(param.key, snapped.coerceIn(param.min, param.max))
                    },
                    valueRange = param.min.toFloat()..(param.min + range).toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("play_live_param_${param.key}")
                )
            }
        }
    }
}

@Composable
private fun VirtualAnalogJoystick(
    totalSize: Dp,
    translucent: Boolean,
    onAnalogChange: (Float, Float) -> Unit
) {
    val studioColors = LocalStudioColors.current
    val haptic = LocalHapticFeedback.current
    val primaryColor = MaterialTheme.colorScheme.primary
    var knobNorm by remember { mutableStateOf(Offset.Zero) }
    var active by remember { mutableStateOf(false) }

    fun computeNormalized(pos: Offset, widthPx: Float, heightPx: Float): Offset {
        val cx = widthPx / 2f
        val cy = heightPx / 2f
        val maxR = minOf(widthPx, heightPx) * 0.38f
        if (maxR <= 1f) return Offset.Zero
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy)
        val clamped = if (dist > maxR) maxR / dist else 1f
        return Offset((dx * clamped) / maxR, (dy * clamped) / maxR)
    }

    Box(
        modifier = Modifier
            .size(totalSize)
            .clip(CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    active = true
                    val startNorm = computeNormalized(down.position, size.width.toFloat(), size.height.toFloat())
                    knobNorm = startNorm
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAnalogChange(startNorm.x, startNorm.y)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) break
                        val next = computeNormalized(change.position, size.width.toFloat(), size.height.toFloat())
                        knobNorm = next
                        onAnalogChange(next.x, next.y)
                    }

                    active = false
                    knobNorm = Offset.Zero
                    onAnalogChange(0f, 0f)
                }
            }
            .testTag("gamepad_analog_joystick")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = minOf(size.width, size.height) * 0.46f
            val travelR = minOf(size.width, size.height) * 0.32f
            val knobR = minOf(size.width, size.height) * 0.20f

            val baseFill = if (translucent) Color(0x660F172A) else studioColors.gamepadButton
            val ringColor = if (active) primaryColor else studioColors.borderSubtle

            drawCircle(color = baseFill, radius = outerR, center = center)
            drawCircle(color = ringColor, radius = outerR, center = center, style = Stroke(width = 3f))

            // Subtle cross guide
            val guideColor = Color.White.copy(alpha = if (translucent) 0.16f else 0.10f)
            drawLine(guideColor, Offset(center.x - outerR * 0.55f, center.y), Offset(center.x + outerR * 0.55f, center.y), strokeWidth = 2f)
            drawLine(guideColor, Offset(center.x, center.y - outerR * 0.55f), Offset(center.x, center.y + outerR * 0.55f), strokeWidth = 2f)

            val knobCenter = Offset(
                center.x + knobNorm.x * travelR,
                center.y + knobNorm.y * travelR
            )
            drawCircle(
                color = if (active) primaryColor.copy(alpha = 0.88f) else primaryColor.copy(alpha = if (translucent) 0.58f else 0.72f),
                radius = knobR,
                center = knobCenter
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.45f),
                radius = knobR,
                center = knobCenter,
                style = Stroke(width = 2.5f)
            )
        }
    }
}

@Composable
private fun ContinuousDpad(
    totalSize: Dp,
    translucent: Boolean,
    onDpadChange: (DpadState) -> Unit
) {
    val studioColors = LocalStudioColors.current
    val haptic = LocalHapticFeedback.current
    var state by remember { mutableStateOf(DpadState()) }

    fun computeDirection(pos: Offset, widthPx: Float, heightPx: Float): DpadState {
        val cx = widthPx / 2f
        val cy = heightPx / 2f
        val dx = pos.x - cx
        val dy = pos.y - cy
        val deadZone = minOf(widthPx, heightPx) * 0.12f
        if (abs(dx) < deadZone && abs(dy) < deadZone) return DpadState()
        val threshold = minOf(widthPx, heightPx) * 0.16f
        return DpadState(
            left = dx < -threshold,
            right = dx > threshold,
            up = dy < -threshold,
            down = dy > threshold
        )
    }

    val cellSize = totalSize / 3f

    Box(
        modifier = Modifier
            .size(totalSize)
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var current = computeDirection(down.position, size.width.toFloat(), size.height.toFloat())
                    state = current
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDpadChange(current)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            break
                        }
                        val next = computeDirection(change.position, size.width.toFloat(), size.height.toFloat())
                        if (next != current) {
                            current = next
                            state = next
                            onDpadChange(next)
                        }
                    }

                    state = DpadState()
                    onDpadChange(DpadState())
                }
            }
            .testTag("gamepad_dpad")
    ) {
        DpadArmCell(
            icon = Icons.Default.KeyboardArrowUp,
            contentDesc = "方向上",
            pressed = state.up,
            translucent = translucent,
            size = cellSize,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        DpadArmCell(
            icon = Icons.Default.KeyboardArrowDown,
            contentDesc = "方向下",
            pressed = state.down,
            translucent = translucent,
            size = cellSize,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
        DpadArmCell(
            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDesc = "方向左",
            pressed = state.left,
            translucent = translucent,
            size = cellSize,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        DpadArmCell(
            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDesc = "方向右",
            pressed = state.right,
            translucent = translucent,
            size = cellSize,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(cellSize * 0.72f)
                .clip(CircleShape)
                .background(if (translucent) Color(0x660F172A) else studioColors.gamepadButton)
        )
    }
}

@Composable
private fun DpadArmCell(
    icon: ImageVector,
    contentDesc: String,
    pressed: Boolean,
    translucent: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    val baseColor = if (translucent) Color(0x770F172A) else studioColors.gamepadButton
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (pressed) MaterialTheme.colorScheme.primary.copy(alpha = 0.36f) else baseColor,
        border = BorderStroke(
            1.dp,
            if (pressed) MaterialTheme.colorScheme.primary else studioColors.borderSubtle
        ),
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (pressed) MaterialTheme.colorScheme.primary else if (translucent) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun GamepadTextButton(
    label: String,
    inputKey: String,
    width: Dp,
    height: Dp,
    isCircle: Boolean,
    translucent: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.onSurface,
    onInput: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val shape = if (isCircle) CircleShape else RoundedCornerShape(18.dp)
    val baseColor = if (translucent) Color(0x770F172A) else studioColors.gamepadButton

    Surface(
        shape = shape,
        color = if (pressed) accentColor.copy(alpha = 0.36f) else baseColor,
        border = BorderStroke(1.5.dp, if (pressed) accentColor else if (translucent) accentColor.copy(alpha = 0.55f) else studioColors.borderSubtle),
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .pointerInput(inputKey) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onInput(inputKey, true)
                    waitForUpOrCancellation()
                    pressed = false
                    onInput(inputKey, false)
                }
            }
            .testTag("gamepad_$inputKey")
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = if (isCircle) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
        }
    }
}
