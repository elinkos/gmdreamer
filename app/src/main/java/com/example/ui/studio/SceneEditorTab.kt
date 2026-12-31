package com.example.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.EngineType
import com.example.domain.model.GameProject
import com.example.domain.model.Node2DType
import com.example.domain.model.Scene2DData
import com.example.domain.model.SceneNode2D
import com.example.domain.runtime.ShaderPreset
import com.example.ui.theme.LocalStudioColors
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class SceneSubMode(val labelZh: String) {
    VIEWPORT("节点视口"),
    TILEMAP("瓦片地图"),
    SHADER("Shader"),
    AUDIO("音效")
}

@Composable
fun SceneEditorTab(
    project: GameProject,
    onUpdateScene: (Scene2DData, Boolean) -> Unit,
    onApplyShaderPreset: (ShaderPreset) -> Unit,
    onOpenShaderInCode: () -> Unit,
    onAskAiForShader: (String) -> Unit,
    onJumpToPlay: () -> Unit
) {
    var subMode by remember(project.id) { mutableStateOf(SceneSubMode.VIEWPORT) }
    val scene = remember(project.sceneJson, project.orientation) { project.parsedScene2D() }
    val engine = project.resolvedEngineType

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Sub-mode switcher + Run button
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
                SceneSubMode.entries.forEach { mode ->
                    FilterChip(
                        selected = subMode == mode,
                        onClick = { subMode = mode },
                        leadingIcon = {
                            val icon = when (mode) {
                                SceneSubMode.VIEWPORT -> Icons.Default.AccountTree
                                SceneSubMode.TILEMAP -> Icons.Default.GridOn
                                SceneSubMode.SHADER -> Icons.Default.AutoAwesome
                                SceneSubMode.AUDIO -> Icons.Default.MusicNote
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(mode.labelZh) },
                        modifier = Modifier.testTag("scene_mode_${mode.name.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = onJumpToPlay,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("scene_quick_play")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("运行", style = MaterialTheme.typography.labelLarge)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (subMode) {
                SceneSubMode.VIEWPORT -> SceneViewportAndInspector(
                    project = project,
                    scene = scene,
                    onUpdateScene = onUpdateScene,
                    onAskAi = onAskAiForShader
                )
                SceneSubMode.TILEMAP -> TileMapPainterPanel(
                    project = project,
                    scene = scene,
                    onUpdateScene = onUpdateScene,
                    onAskAiForTileMap = onAskAiForShader
                )
                SceneSubMode.SHADER -> ShaderLabPanel(
                    project = project,
                    scene = scene,
                    engine = engine,
                    onApplyPreset = onApplyShaderPreset,
                    onToggleShader = { enabled ->
                        onUpdateScene(
                            scene.copy(world = scene.world.copy(shaderEnabled = enabled)),
                            true
                        )
                    },
                    onOpenInCode = onOpenShaderInCode,
                    onAskAiForShader = onAskAiForShader
                )
                SceneSubMode.AUDIO -> AudioSynthPanel(
                    scene = scene,
                    onUpdateScene = onUpdateScene
                )
            }
        }
    }
}

@Composable
private fun SceneViewportAndInspector(
    project: GameProject,
    scene: Scene2DData,
    onUpdateScene: (Scene2DData, Boolean) -> Unit,
    onAskAi: (String) -> Unit
) {
    val studioColors = LocalStudioColors.current
    val haptic = LocalHapticFeedback.current
    val ori = project.gameOrientation
    val isDefoldYUp = project.resolvedEngineType == EngineType.DEFOLD_2D
    var selectedNodeId by remember(project.id) { mutableStateOf(scene.nodes.firstOrNull()?.id) }
    var snapToGrid by remember { mutableStateOf(true) }
    var viewportZoom by remember(project.id) { mutableFloatStateOf(1f) }
    var zoomFocusWorld by remember(project.id, ori) {
        mutableStateOf(Offset(ori.width / 2f, ori.height / 2f))
    }
    var fineNudge by remember { mutableStateOf(false) }
    var showAddNodeDialog by remember { mutableStateOf(false) }
    var isDraggingNode by remember { mutableStateOf(false) }
    var sceneUndoStack by remember(project.id) { mutableStateOf<List<List<SceneNode2D>>>(emptyList()) }
    var sceneRedoStack by remember(project.id) { mutableStateOf<List<List<SceneNode2D>>>(emptyList()) }

    val selectedNode = scene.nodes.firstOrNull { it.id == selectedNodeId } ?: scene.nodes.firstOrNull()

    fun pushSceneUndo(snapshot: List<SceneNode2D> = scene.nodes) {
        sceneUndoStack = (sceneUndoStack + listOf(snapshot)).takeLast(25)
        sceneRedoStack = emptyList()
    }

    fun updateNode(updated: SceneNode2D, recordUndo: Boolean = false) {
        if (recordUndo) pushSceneUndo()
        val nextNodes = scene.nodes.map { if (it.id == updated.id) updated else it }
        onUpdateScene(scene.copy(nodes = nextNodes), false)
    }

    fun duplicateNode(source: SceneNode2D) {
        pushSceneUndo()
        val copyNode = source.copy(
            id = "go_${System.currentTimeMillis()}",
            name = "${source.name}_copy",
            x = (source.x + 16.0).coerceIn(8.0, ori.width - 8.0),
            y = (source.y + if (isDefoldYUp) -16.0 else 16.0).coerceIn(8.0, ori.height - 8.0)
        )
        onUpdateScene(scene.copy(nodes = scene.nodes + copyNode), false)
        selectedNodeId = copyNode.id
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun deleteSelectedNode(target: SceneNode2D) {
        pushSceneUndo()
        val next = scene.nodes.filterNot { it.id == target.id }
        selectedNodeId = next.firstOrNull()?.id
        onUpdateScene(scene.copy(nodes = next), false)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun nudgeSelected(dx: Double, dyScreenUpPositive: Double) {
        val target = selectedNode ?: return
        val dyWorld = if (isDefoldYUp) dyScreenUpPositive else -dyScreenUpPositive
        val nx = (target.x + dx).coerceIn(8.0, ori.width - 8.0)
        val ny = (target.y + dyWorld).coerceIn(8.0, ori.height - 8.0)
        updateNode(target.copy(x = nx, y = ny), recordUndo = true)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    val latestScene by rememberUpdatedState(scene)
    val latestOri by rememberUpdatedState(ori)
    val latestSnap by rememberUpdatedState(snapToGrid)
    val latestYUp by rememberUpdatedState(isDefoldYUp)
    val latestOnUpdateScene by rememberUpdatedState(onUpdateScene)

    fun screenToWorld(pos: Offset, wPx: Float, hPx: Float, zoom: Float, focusWorld: Offset): Pair<Double, Double> {
        val o = latestOri
        val yUp = latestYUp
        val sx = wPx / o.width.toFloat()
        val sy = hPx / o.height.toFloat()
        val rawFx = focusWorld.x * sx
        val rawFy = if (yUp) hPx - focusWorld.y * sy else focusWorld.y * sy
        val minFx = wPx / (2f * zoom)
        val minFy = hPx / (2f * zoom)
        val cFx = if (zoom <= 1f) wPx / 2f else rawFx.coerceIn(minFx, wPx - minFx)
        val cFy = if (zoom <= 1f) hPx / 2f else rawFy.coerceIn(minFy, hPx - minFy)
        val baseX = cFx + (pos.x - wPx / 2f) / zoom
        val baseY = cFy + (pos.y - hPx / 2f) / zoom
        val wx = ((baseX / wPx) * o.width).toDouble()
        val wy = (if (yUp) (1f - baseY / hPx) * o.height else (baseY / hPx) * o.height).toDouble()
        return wx to wy
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        // 1. Touch 2D Viewport Canvas + Zoom + Undo/Redo + Precision Nudge Bar
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = parseComposeColor(scene.world.bgColorHex, Color(0xFF090D1A)),
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isDefoldYUp) {
                                "Defold (${ori.width}×${ori.height})"
                            } else {
                                "${project.resolvedEngineType.shortBadge} (${ori.width}×${ori.height})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                        listOf(1f to "1x", 1.5f to "1.5x", 2f to "2x").forEach { (z, label) ->
                            FilterChip(
                                selected = viewportZoom == z,
                                onClick = {
                                    viewportZoom = z
                                    zoomFocusWorld = if (z > 1f && selectedNode != null) {
                                        Offset(selectedNode.x.toFloat(), selectedNode.y.toFloat())
                                    } else {
                                        Offset(ori.width / 2f, ori.height / 2f)
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("viewport_zoom_${label.replace('.', '_')}")
                            )
                        }
                        FilterChip(
                            selected = snapToGrid,
                            onClick = { snapToGrid = !snapToGrid },
                            label = { Text(if (snapToGrid) "吸附:开" else "吸附:关", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("viewport_snap_toggle")
                        )
                        IconButton(
                            onClick = {
                                val prev = sceneUndoStack.lastOrNull() ?: return@IconButton
                                sceneRedoStack = (sceneRedoStack + listOf(scene.nodes)).takeLast(25)
                                sceneUndoStack = sceneUndoStack.dropLast(1)
                                onUpdateScene(scene.copy(nodes = prev), false)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            enabled = sceneUndoStack.isNotEmpty(),
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("scene_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销场景操作", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                val next = sceneRedoStack.lastOrNull() ?: return@IconButton
                                sceneUndoStack = (sceneUndoStack + listOf(scene.nodes)).takeLast(25)
                                sceneRedoStack = sceneRedoStack.dropLast(1)
                                onUpdateScene(scene.copy(nodes = next), false)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            enabled = sceneRedoStack.isNotEmpty(),
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("scene_redo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "重做场景操作", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))

                    val aspect = ori.width.toFloat() / ori.height.toFloat()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(248.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .aspectRatio(aspect)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(parseComposeColor(scene.world.bgColorHex, Color(0xFF090D1A)))
                                .pointerInput(project.id) {
                                    detectTapGestures(
                                        onDoubleTap = { tap ->
                                            val wPx = size.width.toFloat()
                                            val hPx = size.height.toFloat()
                                            if (viewportZoom > 1f) {
                                                viewportZoom = 1f
                                                zoomFocusWorld = Offset(latestOri.width / 2f, latestOri.height / 2f)
                                            } else {
                                                val (wx, wy) = screenToWorld(tap, wPx, hPx, viewportZoom, zoomFocusWorld)
                                                viewportZoom = 1.5f
                                                zoomFocusWorld = Offset(wx.toFloat(), wy.toFloat())
                                            }
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        },
                                        onTap = { tap ->
                                            val (wx, wy) = screenToWorld(
                                                tap,
                                                size.width.toFloat(),
                                                size.height.toFloat(),
                                                viewportZoom,
                                                zoomFocusWorld
                                            )
                                            val hit = latestScene.nodes.minByOrNull { n ->
                                                hypot(n.x - wx, n.y - wy)
                                            }
                                            if (hit != null && hypot(hit.x - wx, hit.y - wy) <= maxOf(hit.width, 40.0)) {
                                                selectedNodeId = hit.id
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    )
                                }
                                .pointerInput(project.id) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val wPx = size.width.toFloat()
                                        val hPx = size.height.toFloat()
                                        if (wPx <= 0f || hPx <= 0f) return@awaitEachGesture
                                        val (startWx, startWy) = screenToWorld(down.position, wPx, hPx, viewportZoom, zoomFocusWorld)
                                        val nodesAtDown = latestScene.nodes
                                        val hit = nodesAtDown.minByOrNull { hypot(it.x - startWx, it.y - startWy) }
                                        val hitRadius = maxOf(hit?.width ?: 0.0, 44.0) / viewportZoom.coerceAtLeast(1f)
                                        val draggedNode = if (hit != null && hypot(hit.x - startWx, hit.y - startWy) <= maxOf(hitRadius, 32.0)) {
                                            hit
                                        } else {
                                            null
                                        }

                                        if (draggedNode != null) {
                                            selectedNodeId = draggedNode.id
                                        }

                                        var prevPos = down.position
                                        var moved = false
                                        var workingX = draggedNode?.x ?: 0.0
                                        var workingY = draggedNode?.y ?: 0.0
                                        val panEmptySpace = draggedNode == null && viewportZoom > 1f

                                        if (draggedNode != null || panEmptySpace) {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                if (change == null || !change.pressed) break
                                                val delta = change.position - prevPos
                                                if (!moved && hypot(delta.x, delta.y) < 3f) continue
                                                change.consume()
                                                prevPos = change.position

                                                if (draggedNode != null) {
                                                    if (!moved) {
                                                        moved = true
                                                        isDraggingNode = true
                                                        pushSceneUndo(latestScene.nodes)
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    val o = latestOri
                                                    val dxWorld = (delta.x / (wPx * viewportZoom)) * o.width
                                                    val dyWorld = if (latestYUp) -(delta.y / (hPx * viewportZoom)) * o.height else (delta.y / (hPx * viewportZoom)) * o.height
                                                    workingX = (workingX + dxWorld).coerceIn(8.0, o.width - 8.0)
                                                    workingY = (workingY + dyWorld).coerceIn(8.0, o.height - 8.0)
                                                    val finalX = if (latestSnap) ((workingX / 8.0).roundToInt() * 8.0) else workingX
                                                    val finalY = if (latestSnap) ((workingY / 8.0).roundToInt() * 8.0) else workingY
                                                    val curScene = latestScene
                                                    val nextNodes = curScene.nodes.map {
                                                        if (it.id == draggedNode.id) it.copy(x = finalX, y = finalY) else it
                                                    }
                                                    latestOnUpdateScene(curScene.copy(nodes = nextNodes), false)
                                                } else if (panEmptySpace) {
                                                    moved = true
                                                    val o = latestOri
                                                    val dxWorld = (delta.x / (wPx * viewportZoom)) * o.width
                                                    val dyWorld = if (latestYUp) -(delta.y / (hPx * viewportZoom)) * o.height else (delta.y / (hPx * viewportZoom)) * o.height
                                                    val minX = o.width / (2f * viewportZoom)
                                                    val minY = o.height / (2f * viewportZoom)
                                                    zoomFocusWorld = Offset(
                                                        (zoomFocusWorld.x - dxWorld.toFloat()).coerceIn(minX, o.width - minX),
                                                        (zoomFocusWorld.y - dyWorld.toFloat()).coerceIn(minY, o.height - minY)
                                                    )
                                                }
                                            }
                                            isDraggingNode = false
                                        }
                                    }
                                }
                                .testTag("scene_2d_viewport")
                        ) {
                            val sx = size.width / ori.width.toFloat()
                            val sy = size.height / ori.height.toFloat()
                            val rawFx = zoomFocusWorld.x * sx
                            val rawFy = if (isDefoldYUp) size.height - zoomFocusWorld.y * sy else zoomFocusWorld.y * sy
                            val minFx = size.width / (2f * viewportZoom)
                            val minFy = size.height / (2f * viewportZoom)
                            val cFx = if (viewportZoom <= 1f) size.width / 2f else rawFx.coerceIn(minFx, size.width - minFx)
                            val cFy = if (viewportZoom <= 1f) size.height / 2f else rawFy.coerceIn(minFy, size.height - minFy)

                            withTransform({
                                translate(
                                    left = size.width / 2f - cFx * viewportZoom,
                                    top = size.height / 2f - cFy * viewportZoom
                                )
                                scale(scaleX = viewportZoom, scaleY = viewportZoom, pivot = Offset.Zero)
                            }) {
                                // Grid lines
                                val step = scene.tileMap.tileSize.toFloat()
                                val gridColor = Color.White.copy(alpha = 0.06f)
                                var gx = step
                                while (gx < ori.width) {
                                    drawLine(gridColor, Offset(gx * sx, 0f), Offset(gx * sx, size.height), strokeWidth = 1f)
                                    gx += step
                                }
                                var gy = step
                                while (gy < ori.height) {
                                    drawLine(gridColor, Offset(0f, gy * sy), Offset(size.width, gy * sy), strokeWidth = 1f)
                                    gy += step
                                }

                                // TileMap preview
                                val tm = scene.tileMap
                                val palMap = tm.palette.associateBy { it.symbol }
                                val ts = tm.tileSize.toFloat()
                                for (r in 0 until tm.rows) {
                                    val line = tm.grid.getOrNull(r).orEmpty()
                                    for (c in 0 until tm.cols) {
                                        val ch = line.getOrNull(c) ?: '.'
                                        if (ch == '.' || ch == ' ') continue
                                        val def = palMap[ch]
                                        val tileColor = parseComposeColor(def?.colorHex ?: "#334155", Color(0xFF334155))
                                        drawRect(
                                            color = tileColor,
                                            topLeft = Offset(c * ts * sx, r * ts * sy),
                                            size = Size(ts * sx, ts * sy)
                                        )
                                    }
                                }

                                // Nodes preview
                                val spritesByName = project.sprites.associateBy { it.name }
                                for (n in scene.nodes) {
                                    if (!n.visible) continue
                                    val cx = n.x.toFloat() * sx
                                    val cy = if (isDefoldYUp) size.height - n.y.toFloat() * sy else n.y.toFloat() * sy
                                    val nw = (n.width * n.scaleX).toFloat() * sx
                                    val nh = (n.height * n.scaleY).toFloat() * sy
                                    when (n.type) {
                                        Node2DType.POINT_LIGHT_2D -> {
                                            val lc = parseComposeColor(n.lightColor, Color(0xFFFDE047))
                                            drawCircle(
                                                color = lc.copy(alpha = 0.18f),
                                                radius = n.lightRadius.toFloat() * sx,
                                                center = Offset(cx, cy)
                                            )
                                            drawCircle(color = lc, radius = 6f, center = Offset(cx, cy))
                                        }
                                        Node2DType.PARTICLES_2D -> {
                                            val pc = parseComposeColor(n.particleColor, Color(0xFF38BDF8))
                                            drawCircle(
                                                color = pc.copy(alpha = 0.35f),
                                                radius = 12f,
                                                center = Offset(cx, cy),
                                                style = Stroke(width = 2f)
                                            )
                                            drawCircle(color = pc, radius = 4f, center = Offset(cx, cy))
                                        }
                                        Node2DType.CAMERA_2D -> {
                                            drawRect(
                                                color = Color(0xFF38BDF8),
                                                topLeft = Offset(cx - 12f, cy - 8f),
                                                size = Size(24f, 16f),
                                                style = Stroke(width = 2f)
                                            )
                                        }
                                        else -> {
                                            val spr = spritesByName[n.spriteName]
                                            val tintCol = parseComposeColor(n.tintHex, Color.White)
                                            if (spr != null) {
                                                val pxW = nw / spr.size.toFloat().coerceAtLeast(1f)
                                                val pxH = nh / spr.size.toFloat().coerceAtLeast(1f)
                                                val startX = cx - nw / 2f
                                                val startY = cy - nh / 2f
                                                spr.rows.forEachIndexed { rIdx, row ->
                                                    row.forEachIndexed { cIdx, ch ->
                                                        val pIdx = ch - 'A'
                                                        if (pIdx in spr.palette.indices) {
                                                            val drawCol = if (n.flipH) (spr.size.toInt() - 1 - cIdx) else cIdx
                                                            val baseC = parseComposeColor(spr.palette[pIdx], Color.Cyan)
                                                            val finalC = Color(
                                                                red = baseC.red * tintCol.red,
                                                                green = baseC.green * tintCol.green,
                                                                blue = baseC.blue * tintCol.blue,
                                                                alpha = baseC.alpha
                                                            )
                                                            drawRect(
                                                                color = finalC,
                                                                topLeft = Offset(startX + drawCol * pxW, startY + rIdx * pxH),
                                                                size = Size(pxW + 0.5f, pxH + 0.5f)
                                                            )
                                                        }
                                                    }
                                                }
                                            } else {
                                                drawRect(
                                                    color = parseComposeColor(n.tintHex, Color(0xFF38BDF8)),
                                                    topLeft = Offset(cx - nw / 2f, cy - nh / 2f),
                                                    size = Size(nw, nh)
                                                )
                                            }
                                        }
                                    }

                                    if (n.id == selectedNode?.id) {
                                        val boxW = maxOf(nw, 24f) + 6f
                                        val boxH = maxOf(nh, 24f) + 6f
                                        drawRect(
                                            color = Color(0xFF38BDF8),
                                            topLeft = Offset(cx - boxW / 2f, cy - boxH / 2f),
                                            size = Size(boxW, boxH),
                                            style = Stroke(
                                                width = 2.5f / viewportZoom,
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        // Floating coordinate readout pill (prevents thumb occlusion while dragging)
                        if (selectedNode != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isDraggingNode) Color(0xE60284C7) else Color(0xB30F172A),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                            ) {
                                Text(
                                    text = "/${selectedNode.name}  (${selectedNode.x.roundToInt()}, ${selectedNode.y.roundToInt()})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    // Mobile Precision Nudge & Quick Action Bar (avoids fat-finger occlusion)
                    if (selectedNode != null) {
                        val stepPx = if (fineNudge) 1.0 else 8.0
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = fineNudge,
                                onClick = { fineNudge = !fineNudge },
                                label = { Text(if (fineNudge) "微调 1px" else "步长 8px", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("scene_nudge_step_toggle")
                            )
                            NudgeIconButton(
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDesc = "向左微调",
                                testTag = "scene_nudge_left",
                                onClick = { nudgeSelected(-stepPx, 0.0) }
                            )
                            NudgeIconButton(
                                icon = Icons.Default.KeyboardArrowUp,
                                contentDesc = "向上微调",
                                testTag = "scene_nudge_up",
                                onClick = { nudgeSelected(0.0, stepPx) }
                            )
                            NudgeIconButton(
                                icon = Icons.Default.KeyboardArrowDown,
                                contentDesc = "向下微调",
                                testTag = "scene_nudge_down",
                                onClick = { nudgeSelected(0.0, -stepPx) }
                            )
                            NudgeIconButton(
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDesc = "向右微调",
                                testTag = "scene_nudge_right",
                                onClick = { nudgeSelected(stepPx, 0.0) }
                            )
                            NudgeIconButton(
                                icon = Icons.Default.ContentCopy,
                                contentDesc = "复制选中 GO",
                                testTag = "scene_duplicate_node",
                                onClick = { duplicateNode(selectedNode) }
                            )
                            NudgeIconButton(
                                icon = Icons.Default.DeleteOutline,
                                contentDesc = "删除选中 GO",
                                testTag = "scene_quick_delete_node",
                                tint = MaterialTheme.colorScheme.error,
                                onClick = { deleteSelectedNode(selectedNode) }
                            )
                        }
                    }
                }
            }
        }

        // 2. Scene Tree Strip + Add Node button
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isDefoldYUp) "Collection Game Objects (${scene.nodes.size})" else "场景树 (${scene.nodes.size} 节点)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = { showAddNodeDialog = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("scene_add_node_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isDefoldYUp) "添加 GO" else "添加节点", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (scene.nodes.isEmpty()) {
                        Text(
                            text = "当前场景树为空，点击「添加节点」布置角色、光源、粒子或触发器。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            scene.nodes.forEach { n ->
                                FilterChip(
                                    selected = n.id == selectedNode?.id,
                                    onClick = {
                                        selectedNodeId = n.id
                                        if (viewportZoom > 1f) {
                                            zoomFocusWorld = Offset(n.x.toFloat(), n.y.toFloat())
                                        }
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                    label = {
                                        Text(
                                            text = "${n.name} (${n.type.labelZh})",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Selected Node Touch Property Inspector
        if (selectedNode != null) {
            item {
                NodeInspectorCard(
                    node = selectedNode,
                    availableSprites = project.sprites.map { it.name },
                    onUpdate = { updateNode(it) },
                    onAskAi = onAskAi,
                    onDelete = {
                        val next = scene.nodes.filterNot { it.id == selectedNode.id }
                        selectedNodeId = next.firstOrNull()?.id
                        onUpdateScene(scene.copy(nodes = next), false)
                    }
                )
            }
        }

        // 4. World 2D Physics & Ambient Lighting Card
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.LightMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("2D 世界物理与全局光照", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }

                    Text("重力加速度: ${scene.world.gravity.toInt()} px/s²", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = scene.world.gravity.toFloat().coerceIn(0f, 1600f),
                        onValueChange = { g ->
                            onUpdateScene(scene.copy(world = scene.world.copy(gravity = g.toDouble())), false)
                        },
                        valueRange = 0f..1600f
                    )

                    Text("环境光亮度: ${(scene.world.ambientLight * 100).toInt()}%（调暗后 PointLight2D 光晕更明显）", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = scene.world.ambientLight.toFloat().coerceIn(0.15f, 1f),
                        onValueChange = { lum ->
                            onUpdateScene(scene.copy(world = scene.world.copy(ambientLight = lum.toDouble())), false)
                        },
                        valueRange = 0.15f..1f
                    )
                }
            }
        }
    }

    if (showAddNodeDialog) {
        AlertDialog(
            onDismissRequest = { showAddNodeDialog = false },
            title = { Text(if (isDefoldYUp) "添加 Defold Game Object" else "添加 2D 场景节点") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Node2DType.entries.forEach { nodeType ->
                        Surface(
                            onClick = {
                                val nextIdx = scene.nodes.size + 1
                                val newNode = SceneNode2D(
                                    id = "go_${System.currentTimeMillis()}",
                                    name = "${nodeType.wireValue}_$nextIdx",
                                    type = nodeType,
                                    x = ori.width / 2.0,
                                    y = ori.height / 2.0,
                                    spriteName = project.sprites.firstOrNull()?.name.orEmpty(),
                                    groupTag = if (nodeType == Node2DType.CHARACTER_BODY_2D) "player" else ""
                                )
                                pushSceneUndo()
                                onUpdateScene(scene.copy(nodes = scene.nodes + newNode), false)
                                selectedNodeId = newNode.id
                                showAddNodeDialog = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(nodeType.labelZh, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (isDefoldYUp) nodeType.defoldComponent else nodeType.godotClass,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddNodeDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun NodeInspectorCard(
    node: SceneNode2D,
    availableSprites: List<String>,
    onUpdate: (SceneNode2D) -> Unit,
    onAskAi: (String) -> Unit,
    onDelete: () -> Unit
) {
    val studioColors = LocalStudioColors.current
    var showEditIdentityDialog by remember(node.id) { mutableStateOf(false) }
    var showAiNodeDialog by remember(node.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${node.name} · ${node.type.defoldComponent}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { showEditIdentityDialog = true },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("inspector_rename_node")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "重命名或改文本", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { showAiNodeDialog = true },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("inspector_ai_edit_node")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "让 AI 改造此节点", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "删除节点", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (node.type == Node2DType.LABEL_UI) {
                Surface(
                    onClick = { showEditIdentityDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Label 文本：${node.text.ifBlank { "(点击编辑显示文字)" }}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // Position quick nudges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("位置: (${node.x.toInt()}, ${node.y.toInt()})", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallNudgeChip("X-8") { onUpdate(node.copy(x = (node.x - 8).coerceAtLeast(0.0))) }
                    SmallNudgeChip("X+8") { onUpdate(node.copy(x = node.x + 8)) }
                    SmallNudgeChip("Y-8") { onUpdate(node.copy(y = (node.y - 8).coerceAtLeast(0.0))) }
                    SmallNudgeChip("Y+8") { onUpdate(node.copy(y = node.y + 8)) }
                }
            }

            // Sprite selector
            if (node.type !in setOf(Node2DType.POINT_LIGHT_2D, Node2DType.CAMERA_2D, Node2DType.PARTICLES_2D, Node2DType.LABEL_UI)) {
                Text("绑定精灵素材:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = node.spriteName.isBlank(),
                        onClick = { onUpdate(node.copy(spriteName = "")) },
                        label = { Text("纯色方块") }
                    )
                    availableSprites.forEach { spr ->
                        FilterChip(
                            selected = node.spriteName == spr,
                            onClick = { onUpdate(node.copy(spriteName = spr)) },
                            label = { Text(spr) }
                        )
                    }
                }
            }

            // Group Tag selector
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("分组:", style = MaterialTheme.typography.labelSmall)
                listOf("" to "无", "player" to "玩家", "enemy" to "敌人", "coin" to "收集物", "goal" to "终点").forEach { (tag, label) ->
                    FilterChip(
                        selected = node.groupTag == tag,
                        onClick = { onUpdate(node.copy(groupTag = tag)) },
                        label = { Text(label) }
                    )
                }
            }

            // Sprite Tint color swatches & FlipH / Trigger flags
            if (node.type !in setOf(Node2DType.POINT_LIGHT_2D, Node2DType.CAMERA_2D, Node2DType.PARTICLES_2D)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Tint 染色:", style = MaterialTheme.typography.labelSmall)
                    val tintSwatches = listOf(
                        "#FFFFFF" to "原色",
                        "#EF4444" to "赤红",
                        "#38BDF8" to "冰蓝",
                        "#4ADE80" to "翠绿",
                        "#FACC15" to "金黄",
                        "#C084FC" to "星紫",
                        "#FB923C" to "烈橙"
                    )
                    tintSwatches.forEach { (hex, label) ->
                        val isSelected = node.tintHex.equals(hex, ignoreCase = true)
                        Surface(
                            onClick = { onUpdate(node.copy(tintHex = hex)) },
                            shape = CircleShape,
                            color = parseComposeColor(hex, Color.White),
                            border = BorderStroke(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else studioColors.borderSubtle
                            ),
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("inspector_tint_${label}")
                        ) {}
                    }
                }
            }

            // Type-specific controls
            when (node.type) {
                Node2DType.POINT_LIGHT_2D -> {
                    Text("光照半径: ${node.lightRadius.toInt()} px · 强度 ${(node.lightIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = node.lightRadius.toFloat().coerceIn(40f, 300f),
                        onValueChange = { onUpdate(node.copy(lightRadius = it.toDouble())) },
                        valueRange = 40f..300f
                    )
                }
                Node2DType.PARTICLES_2D -> {
                    Text("粒子发射速率: ${node.particleRate.toInt()}/秒 · 速度 ${node.particleSpeed.toInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = node.particleRate.toFloat().coerceIn(2f, 40f),
                        onValueChange = { onUpdate(node.copy(particleRate = it.toDouble())) },
                        valueRange = 2f..40f
                    )
                }
                Node2DType.CAMERA_2D -> {
                    Text("摄像机缩放 Zoom: ${"%.2f".format(node.cameraZoom)}x", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = node.cameraZoom.toFloat().coerceIn(0.6f, 2.0f),
                        onValueChange = { onUpdate(node.copy(cameraZoom = it.toDouble())) },
                        valueRange = 0.6f..2.0f
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("尺寸: ${node.width.toInt()}×${node.height.toInt()} · 可见", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = node.visible, onCheckedChange = { onUpdate(node.copy(visible = it)) })
                    }
                    Slider(
                        value = node.width.toFloat().coerceIn(16f, 96f),
                        onValueChange = { sz -> onUpdate(node.copy(width = sz.toDouble(), height = sz.toDouble())) },
                        valueRange = 16f..96f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("水平翻转", style = MaterialTheme.typography.labelSmall)
                            Switch(checked = node.flipH, onCheckedChange = { onUpdate(node.copy(flipH = it)) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Trigger 触发器", style = MaterialTheme.typography.labelSmall)
                            Switch(checked = node.isTrigger, onCheckedChange = { onUpdate(node.copy(isTrigger = it)) })
                        }
                    }
                }
            }
        }
    }

    if (showEditIdentityDialog) {
        var draftName by remember(node.id) { mutableStateOf(node.name) }
        var draftText by remember(node.id) { mutableStateOf(node.text) }
        AlertDialog(
            onDismissRequest = { showEditIdentityDialog = false },
            title = { Text("编辑 Game Object 信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        label = { Text("GO 节点 ID（如 player、boss）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (node.type == Node2DType.LABEL_UI) {
                        OutlinedTextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            label = { Text("Label 初始文本") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = draftName.trim().replace(Regex("[^a-zA-Z0-9_]"), "_").ifBlank { node.name }.take(32)
                        onUpdate(node.copy(name = cleaned, text = if (node.type == Node2DType.LABEL_UI) draftText.take(80) else node.text))
                        showEditIdentityDialog = false
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showEditIdentityDialog = false }) { Text("取消") }
            }
        )
    }

    if (showAiNodeDialog) {
        var draftGoal by remember(node.id) { mutableStateOf("") }
        val presets = listOf(
            "给 /${node.name} 加上受击闪白(tint)和粒子特效",
            "让 /${node.name} 碰到玩家时通过 trigger_response 触发加分或扣血",
            "给 /${node.name} 加上平滑来回巡逻动画"
        )
        AlertDialog(
            onDismissRequest = { showAiNodeDialog = false },
            title = { Text("让 AI 改造 /${node.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { p ->
                            SuggestionChip(onClick = { draftGoal = p }, label = { Text(p, maxLines = 1) })
                        }
                    }
                    OutlinedTextField(
                        value = draftGoal,
                        onValueChange = { draftGoal = it },
                        label = { Text("用一句话描述你想怎么改这个节点") },
                        placeholder = { Text("例如：给它加血量、自动发射子弹或受击闪红") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val prompt = "针对场景中的 Game Object `/${node.name}`（类型 ${node.type.defoldComponent}）：${draftGoal.trim()}"
                        showAiNodeDialog = false
                        onAskAi(prompt)
                    },
                    enabled = draftGoal.isNotBlank()
                ) { Text("交给 AI 执行") }
            },
            dismissButton = {
                TextButton(onClick = { showAiNodeDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun NudgeIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    testTag: String,
    tint: Color = Color(0xFFE2E8F0),
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF1E293B),
        border = BorderStroke(1.dp, Color(0xFF334155)),
        modifier = Modifier
            .size(44.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SmallNudgeChip(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

internal fun parseComposeColor(hex: String, fallback: Color): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}
