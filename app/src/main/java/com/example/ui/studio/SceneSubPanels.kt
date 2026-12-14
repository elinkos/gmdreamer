package com.example.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.OpenWith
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.EngineType
import com.example.domain.model.GameProject
import com.example.domain.model.Scene2DData
import com.example.domain.model.SynthSound2D
import com.example.domain.model.TileMap2D
import com.example.domain.runtime.ShaderPreset
import com.example.platform.audio.AndroidSynthPlayer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import kotlinx.coroutines.launch

private enum class TileToolMode(val labelZh: String) {
    BRUSH("画笔"),
    FILL("油漆桶"),
    PAN("平移")
}

private fun floodFillTileMap(tm: TileMap2D, startCol: Int, startRow: Int, replacement: Char): TileMap2D {
    val target = tm.tileAt(startCol, startRow)
    if (target == replacement) return tm
    val grid = Array(tm.rows) { r ->
        tm.grid.getOrNull(r).orEmpty().padEnd(tm.cols, '.').take(tm.cols).toCharArray()
    }
    val queue = ArrayDeque<Pair<Int, Int>>()
    queue.addLast(startCol to startRow)
    while (queue.isNotEmpty()) {
        val (c, r) = queue.removeFirst()
        if (c !in 0 until tm.cols || r !in 0 until tm.rows) continue
        if (grid[r][c] != target) continue
        grid[r][c] = replacement
        queue.addLast((c + 1) to r)
        queue.addLast((c - 1) to r)
        queue.addLast(c to (r + 1))
        queue.addLast(c to (r - 1))
    }
    return tm.copy(grid = grid.map { String(it) })
}

@Composable
internal fun TileMapPainterPanel(
    project: GameProject,
    scene: Scene2DData,
    onUpdateScene: (Scene2DData, Boolean) -> Unit,
    onAskAiForTileMap: (String) -> Unit = {}
) {
    val studioColors = LocalStudioColors.current
    val haptic = LocalHapticFeedback.current
    var activeBrush by remember { mutableStateOf('1') } // '.' means eraser
    var toolMode by remember { mutableStateOf(TileToolMode.BRUSH) }
    var tileZoom by remember(project.id) { mutableFloatStateOf(1f) }
    var panNormX by remember(project.id) { mutableFloatStateOf(0.5f) }
    var panNormY by remember(project.id) { mutableFloatStateOf(0.5f) }
    var undoStack by remember(project.id) { mutableStateOf<List<List<String>>>(emptyList()) }
    var redoStack by remember(project.id) { mutableStateOf<List<List<String>>>(emptyList()) }
    var showAiTileDialog by remember { mutableStateOf(false) }
    val tm = scene.tileMap
    val palMap = remember(tm.palette) { tm.palette.associateBy { it.symbol } }

    val latestScene by rememberUpdatedState(scene)
    val latestOnUpdateScene by rememberUpdatedState(onUpdateScene)
    val latestActiveBrush by rememberUpdatedState(activeBrush)
    val latestToolMode by rememberUpdatedState(toolMode)

    fun pushUndo(gridSnapshot: List<String> = latestScene.tileMap.grid) {
        undoStack = (undoStack + listOf(gridSnapshot)).takeLast(20)
        redoStack = emptyList()
    }

    fun clampedFocus(wPx: Float, hPx: Float, zoom: Float): Offset {
        if (zoom <= 1f) return Offset(wPx / 2f, hPx / 2f)
        val minFx = wPx / (2f * zoom)
        val minFy = hPx / (2f * zoom)
        return Offset(
            (panNormX * wPx).coerceIn(minFx, wPx - minFx),
            (panNormY * hPx).coerceIn(minFy, hPx - minFy)
        )
    }

    fun offsetToCell(offset: Offset, widthPx: Float, heightPx: Float, targetTm: TileMap2D): Pair<Int, Int> {
        val focus = clampedFocus(widthPx, heightPx, tileZoom)
        val baseX = focus.x + (offset.x - widthPx / 2f) / tileZoom
        val baseY = focus.y + (offset.y - heightPx / 2f) / tileZoom
        val col = ((baseX / widthPx) * targetTm.cols).toInt().coerceIn(0, targetTm.cols - 1)
        val row = ((baseY / heightPx) * targetTm.rows).toInt().coerceIn(0, targetTm.rows - 1)
        return col to row
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = parseComposeColor(scene.world.bgColorHex, Color(0xFF090D1A)),
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (toolMode) {
                                TileToolMode.FILL -> "点区域填充 (${tm.cols}×${tm.rows})"
                                TileToolMode.PAN -> "拖动平移视角 (${tm.cols}×${tm.rows})"
                                TileToolMode.BRUSH -> "滑动绘瓦片 (${tm.cols}×${tm.rows})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                        listOf(1f to "1x", 1.5f to "1.5x", 2f to "2x").forEach { (z, label) ->
                            FilterChip(
                                selected = tileZoom == z,
                                onClick = {
                                    tileZoom = z
                                    if (z <= 1f) {
                                        panNormX = 0.5f
                                        panNormY = 0.5f
                                        if (toolMode == TileToolMode.PAN) toolMode = TileToolMode.BRUSH
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .height(28.dp)
                                    .testTag("tilemap_zoom_${label.replace('.', '_')}")
                            )
                        }
                        IconButton(
                            onClick = {
                                val prev = undoStack.lastOrNull() ?: return@IconButton
                                redoStack = (redoStack + listOf(tm.grid)).takeLast(20)
                                undoStack = undoStack.dropLast(1)
                                onUpdateScene(scene.copy(tileMap = tm.copy(grid = prev)), false)
                            },
                            enabled = undoStack.isNotEmpty(),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销瓦片", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                val next = redoStack.lastOrNull() ?: return@IconButton
                                undoStack = (undoStack + listOf(tm.grid)).takeLast(20)
                                redoStack = redoStack.dropLast(1)
                                onUpdateScene(scene.copy(tileMap = tm.copy(grid = next)), false)
                            },
                            enabled = redoStack.isNotEmpty(),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "重做瓦片", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                        }
                        Surface(
                            onClick = { showAiTileDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.testTag("tilemap_ai_generate_button")
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("AI 建图", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8))
                            }
                        }
                        Surface(
                            onClick = {
                                pushUndo()
                                val rows = (0 until tm.rows).map { r ->
                                    if (r == tm.rows - 1) "1".repeat(tm.cols)
                                    else tm.grid.getOrNull(r).orEmpty().padEnd(tm.cols, '.').take(tm.cols)
                                }
                                onUpdateScene(scene.copy(tileMap = tm.copy(grid = rows)), false)
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1E293B)
                        ) {
                            Text("铺底板", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        Surface(
                            onClick = {
                                pushUndo()
                                onUpdateScene(scene.copy(tileMap = TileMap2D.empty(tm.cols, tm.rows, tm.tileSize)), false)
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1E293B)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = Color(0xFFFB7185), modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("清空", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFB7185))
                            }
                        }
                    }

                    val aspect = tm.cols.toFloat() / tm.rows.toFloat().coerceAtLeast(1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .aspectRatio(aspect)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF090D1A))
                                .pointerInput(project.id) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        val wPx = size.width.toFloat()
                                        val hPx = size.height.toFloat()
                                        if (wPx <= 0f || hPx <= 0f) return@awaitEachGesture

                                        val mode = latestToolMode
                                        val brush = latestActiveBrush
                                        var workingTm = latestScene.tileMap
                                        var undoRecorded = false
                                        var prevPos = down.position

                                        if (mode == TileToolMode.FILL) {
                                            val (col, row) = offsetToCell(down.position, wPx, hPx, workingTm)
                                            if (workingTm.tileAt(col, row) != brush) {
                                                pushUndo(workingTm.grid)
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                latestOnUpdateScene(
                                                    latestScene.copy(tileMap = floodFillTileMap(workingTm, col, row, brush)),
                                                    false
                                                )
                                            }
                                            return@awaitEachGesture
                                        }

                                        if (mode == TileToolMode.BRUSH) {
                                            val (col, row) = offsetToCell(down.position, wPx, hPx, workingTm)
                                            if (workingTm.tileAt(col, row) != brush) {
                                                pushUndo(workingTm.grid)
                                                undoRecorded = true
                                                workingTm = workingTm.withTile(col, row, brush)
                                                latestOnUpdateScene(latestScene.copy(tileMap = workingTm), false)
                                            }
                                        }

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) break
                                            val delta = change.position - prevPos
                                            prevPos = change.position
                                            change.consume()

                                            if (mode == TileToolMode.PAN && tileZoom > 1f) {
                                                val minN = 1f / (2f * tileZoom)
                                                panNormX = (panNormX - delta.x / (wPx * tileZoom)).coerceIn(minN, 1f - minN)
                                                panNormY = (panNormY - delta.y / (hPx * tileZoom)).coerceIn(minN, 1f - minN)
                                            } else if (mode == TileToolMode.BRUSH) {
                                                val (col, row) = offsetToCell(change.position, wPx, hPx, workingTm)
                                                if (workingTm.tileAt(col, row) != brush) {
                                                    if (!undoRecorded) {
                                                        pushUndo(workingTm.grid)
                                                        undoRecorded = true
                                                    }
                                                    workingTm = workingTm.withTile(col, row, brush)
                                                    latestOnUpdateScene(latestScene.copy(tileMap = workingTm), false)
                                                }
                                            }
                                        }
                                    }
                                }
                                .testTag("tilemap_paint_canvas")
                        ) {
                            val focus = clampedFocus(size.width, size.height, tileZoom)
                            withTransform({
                                translate(
                                    left = size.width / 2f - focus.x * tileZoom,
                                    top = size.height / 2f - focus.y * tileZoom
                                )
                                scale(scaleX = tileZoom, scaleY = tileZoom, pivot = Offset.Zero)
                            }) {
                                val cellW = size.width / tm.cols.toFloat()
                                val cellH = size.height / tm.rows.toFloat()
                                for (r in 0 until tm.rows) {
                                    for (c in 0 until tm.cols) {
                                        val ch = tm.tileAt(c, r)
                                        val x = c * cellW
                                        val y = r * cellH
                                        if (ch != '.' && ch != ' ') {
                                            val def = palMap[ch]
                                            val fill = parseComposeColor(def?.colorHex ?: "#334155", Color(0xFF334155))
                                            drawRect(fill, Offset(x, y), Size(cellW, cellH))
                                            val topAccent = parseComposeColor(def?.borderHex ?: "#64748B", Color(0xFF64748B))
                                            drawRect(topAccent, Offset(x, y), Size(cellW, maxOf(2f, cellH * 0.18f)))
                                        }
                                        drawLine(Color.White.copy(alpha = 0.08f), Offset(x, y), Offset(x + cellW, y), 1f / tileZoom)
                                        drawLine(Color.White.copy(alpha = 0.08f), Offset(x, y), Offset(x, y + cellH), 1f / tileZoom)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("工具:", style = MaterialTheme.typography.labelMedium)
                        FilterChip(
                            selected = toolMode == TileToolMode.BRUSH,
                            onClick = { toolMode = TileToolMode.BRUSH },
                            leadingIcon = { Icon(Icons.Default.Brush, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("画笔", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(30.dp)
                        )
                        FilterChip(
                            selected = toolMode == TileToolMode.FILL,
                            onClick = { toolMode = TileToolMode.FILL },
                            leadingIcon = { Icon(Icons.Default.FormatColorFill, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("油漆桶", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(30.dp)
                        )
                        if (tileZoom > 1f) {
                            FilterChip(
                                selected = toolMode == TileToolMode.PAN,
                                onClick = { toolMode = TileToolMode.PAN },
                                leadingIcon = { Icon(Icons.Default.OpenWith, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("平移视角", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .height(30.dp)
                                    .testTag("tilemap_pan_tool")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeBrush == '.',
                            onClick = { activeBrush = '.' },
                            label = { Text("橡皮擦") }
                        )
                        tm.palette.forEach { def ->
                            FilterChip(
                                selected = activeBrush == def.symbol,
                                onClick = { activeBrush = def.symbol },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(parseComposeColor(def.colorHex, Color.Gray))
                                    )
                                },
                                label = {
                                    val tag = if (def.hazard) "伤害" else if (def.solid) "碰撞" else ""
                                    Text("${def.name}($tag)")
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAiTileDialog) {
        var draftPrompt by remember { mutableStateOf("") }
        val presets = listOf(
            "设计一个三层阶梯平台跳跃关卡，中间有尖刺陷阱，右上角放终点",
            "设计一个俯视角地牢砖墙迷宫，留出中央房间和多个通道",
            "设计一个高速跑酷关卡，带连续空中跳台和高低落差"
        )
        AlertDialog(
            onDismissRequest = { showAiTileDialog = false },
            title = { Text("AI 一键生成关卡瓦片地形") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { p ->
                            SuggestionChip(onClick = { draftPrompt = p }, label = { Text(p, maxLines = 1) })
                        }
                    }
                    OutlinedTextField(
                        value = draftPrompt,
                        onValueChange = { draftPrompt = it },
                        label = { Text("描述想要的地形布局") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val goal = "请使用 update_tilemap 工具重绘当前 ${tm.cols}×${tm.rows} 瓦片地图：${draftPrompt.trim()}"
                        showAiTileDialog = false
                        onAskAiForTileMap(goal)
                    },
                    enabled = draftPrompt.isNotBlank()
                ) { Text("交给 AI 建图") }
            },
            dismissButton = {
                TextButton(onClick = { showAiTileDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
internal fun ShaderLabPanel(
    project: GameProject,
    scene: Scene2DData,
    engine: EngineType,
    onApplyPreset: (ShaderPreset) -> Unit,
    onToggleShader: (Boolean) -> Unit,
    onOpenInCode: () -> Unit,
    onAskAiForShader: (String) -> Unit
) {
    val studioColors = LocalStudioColors.current
    val aiShaderPrompts = remember(engine) {
        listOf(
            "帮我写一个像素火焰热浪扭曲的 ${engine.shaderExt} 着色器",
            "帮我写一个复古 GameBoy 绿屏四色滤镜 Shader",
            "帮我写一个赛博朋克故障闪烁 + 霓虹辉光 Shader"
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("硬件 WebGL 2D Shader 管线", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "当前原生格式：${engine.mainShaderPath}（零翻译实时 GPU 渲染）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = scene.world.shaderEnabled,
                            onCheckedChange = onToggleShader,
                            modifier = Modifier.testTag("shader_master_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShaderPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = scene.world.shaderPreset == preset.wireId,
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.labelZh) },
                                modifier = Modifier.testTag("shader_preset_${preset.wireId}")
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenInCode,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("手写 ${engine.shaderExt}")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Text("让 AI Agent 编写定制 GPU Shader", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        aiShaderPrompts.forEach { prompt ->
                            SuggestionChip(
                                onClick = { onAskAiForShader(prompt) },
                                label = { Text(prompt, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = studioColors.editorBackground,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = project.shaderCode.ifBlank { "// 尚未编写 Shader，可点击上方预设或让 AI 生成" },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    color = studioColors.editorText,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
internal fun AudioSynthPanel(
    scene: Scene2DData,
    onUpdateScene: (Scene2DData, Boolean) -> Unit
) {
    val studioColors = LocalStudioColors.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "内置 8-bit 合成器音效库（脚本中直接调用）",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(
                    onClick = {
                        val idx = scene.sounds.size + 1
                        val added = SynthSound2D(
                            id = "sfx_${System.currentTimeMillis()}",
                            name = "sfx_$idx",
                            waveform = "square",
                            freqStart = 580.0,
                            freqEnd = 260.0,
                            duration = 0.12,
                            volume = 0.24
                        )
                        onUpdateScene(scene.copy(sounds = scene.sounds + added), false)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("新增", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        items(scene.sounds, key = { it.id }) { sfx ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(sfx.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${sfx.waveform} · ${sfx.freqStart.toInt()}Hz → ${sfx.freqEnd.toInt()}Hz · ${"%.2f".format(sfx.duration)}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { scope.launch { AndroidSynthPlayer.play(sfx) } },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("试听")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("square" to "方波", "sawtooth" to "锯齿", "triangle" to "三角", "sine" to "正弦").forEach { (w, lbl) ->
                            FilterChip(
                                selected = sfx.waveform == w,
                                onClick = {
                                    val next = scene.sounds.map { if (it.id == sfx.id) it.copy(waveform = w) else it }
                                    onUpdateScene(scene.copy(sounds = next), false)
                                },
                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Text("起始频率: ${sfx.freqStart.toInt()} Hz", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = sfx.freqStart.toFloat().coerceIn(80f, 1600f),
                        onValueChange = { f ->
                            val next = scene.sounds.map { if (it.id == sfx.id) it.copy(freqStart = f.toDouble()) else it }
                            onUpdateScene(scene.copy(sounds = next), false)
                        },
                        valueRange = 80f..1600f
                    )
                }
            }
        }
    }
}
