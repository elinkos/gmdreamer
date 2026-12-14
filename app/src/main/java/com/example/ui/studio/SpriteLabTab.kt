package com.example.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.EngineType
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.domain.model.StarterTemplates
import com.example.ui.components.SpriteThumbnailCanvas
import com.example.ui.components.parseHexColorSafe
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors

private enum class SpritePaintTool {
    BRUSH,
    FILL,
    EYEDROPPER,
    ERASER
}

private val spriteAiPresets = listOf(
    "戴墨镜的赛博朋克像素小猫",
    "发光的蓝紫色能量水晶",
    "像素火焰魔法剑",
    "红色像素宝箱",
    "可爱绿色史莱姆怪物"
)

@Composable
fun SpriteLabTab(
    project: GameProject,
    workspaceState: WorkspaceUiState,
    onGenerateSpriteWithAi: (String) -> Unit,
    onImportSpriteFromGallery: () -> Unit = {},
    onSelectSprite: (String) -> Unit,
    onAddPresetSprite: (PixelSprite) -> Unit,
    onUpdateSprite: (PixelSprite) -> Unit,
    onDeleteSprite: (String) -> Unit,
    onShowMessage: () -> Unit
) {
    var spritePrompt by remember { mutableStateOf("") }
    var selectedPaletteIndex by remember { mutableIntStateOf(0) }
    var paintTool by remember { mutableStateOf(SpritePaintTool.BRUSH) }
    var mirrorX by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val studioColors = LocalStudioColors.current

    val activeSprite = project.sprites.firstOrNull { it.id == workspaceState.selectedSpriteId }
        ?: project.sprites.firstOrNull()

    // Per-sprite Undo/Redo history for smooth mobile finger painting
    var undoHistory by remember(activeSprite?.id) { mutableStateOf<List<List<String>>>(emptyList()) }
    var redoHistory by remember(activeSprite?.id) { mutableStateOf<List<List<String>>>(emptyList()) }

    val latestSprite by rememberUpdatedState(activeSprite)
    val latestPaletteIndex by rememberUpdatedState(selectedPaletteIndex)
    val latestTool by rememberUpdatedState(paintTool)
    val latestMirrorX by rememberUpdatedState(mirrorX)
    val latestOnUpdateSprite by rememberUpdatedState(onUpdateSprite)

    fun paintCellOnSprite(
        sprite: PixelSprite,
        cellX: Int,
        cellY: Int,
        ch: Char,
        useMirrorX: Boolean
    ): PixelSprite? {
        val gridSize = sprite.size.toInt().coerceIn(8, 24)
        val updatedRows = sprite.rows.toMutableList()
        while (updatedRows.size < gridSize) updatedRows.add(".".repeat(gridSize))
        val rowChars = updatedRows[cellY].padEnd(gridSize, '.').toCharArray()
        var changed = false
        if (rowChars[cellX] != ch) {
            rowChars[cellX] = ch
            changed = true
        }
        if (useMirrorX) {
            val mx = (gridSize - 1) - cellX
            if (mx in 0 until gridSize && rowChars[mx] != ch) {
                rowChars[mx] = ch
                changed = true
            }
        }
        if (!changed) return null
        updatedRows[cellY] = String(rowChars)
        return sprite.copy(rows = updatedRows)
    }

    fun floodFillSprite(
        sprite: PixelSprite,
        startX: Int,
        startY: Int,
        replacement: Char
    ): PixelSprite? {
        val gridSize = sprite.size.toInt().coerceIn(8, 24)
        val grid = Array(gridSize) { r ->
            sprite.rows.getOrNull(r).orEmpty().padEnd(gridSize, '.').take(gridSize).toCharArray()
        }
        val target = grid[startY][startX]
        if (target == replacement) return null
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(startX to startY)
        val visited = HashSet<Int>()
        while (queue.isNotEmpty()) {
            val (x, y) = queue.removeFirst()
            if (x !in 0 until gridSize || y !in 0 until gridSize) continue
            val key = y * gridSize + x
            if (!visited.add(key)) continue
            if (grid[y][x] != target) continue
            grid[y][x] = replacement
            queue.add(x + 1 to y)
            queue.add(x - 1 to y)
            queue.add(x to y + 1)
            queue.add(x to y - 1)
        }
        return sprite.copy(rows = grid.map { String(it) })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // AI Sprite Generator + Zero-Permission Photo Picker Import Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "AI 生成 / 相册导入精灵",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = onImportSpriteFromGallery,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("sprite_import_gallery_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("相册导入", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Text(
                    text = "描述角色让 AI 绘制，或直接从手机相册挑选 PNG/图片自动去背转像素精灵。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    spriteAiPresets.forEach { preset ->
                        SuggestionChip(
                            onClick = { spritePrompt = preset },
                            label = { Text(preset, maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = spritePrompt,
                        onValueChange = { spritePrompt = it },
                        placeholder = { Text("输入精灵描述，如：赛博小猫") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_sprite_prompt_input")
                    )
                    Button(
                        onClick = {
                            val p = spritePrompt
                            spritePrompt = ""
                            onGenerateSpriteWithAi(p)
                        },
                        enabled = spritePrompt.isNotBlank() && !workspaceState.isSpriteAiBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("ai_sprite_generate_button")
                    ) {
                        if (workspaceState.isSpriteAiBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("AI 绘制")
                        }
                    }
                }

                if (workspaceState.spriteAiError != null) {
                    Text(
                        text = workspaceState.spriteAiError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Project Sprites Strip
        Text(
            text = "项目精灵素材 (${project.sprites.size}/24)",
            style = MaterialTheme.typography.titleMedium
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            project.sprites.forEach { spr ->
                val isSelected = spr.id == activeSprite?.id
                Surface(
                    onClick = { onSelectSprite(spr.id) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else studioColors.borderSubtle
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SpriteThumbnailCanvas(sprite = spr, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = spr.name,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Mobile-Optimized Continuous Finger-Painting Pixel Grid
        if (activeSprite != null) {
            val copyCodeSnippet = when (project.resolvedEngineType) {
                EngineType.DEFOLD_2D -> "factory.create(\"#${activeSprite.name}_factory\", vmath.vector3(x, y, 0))"
                EngineType.GODOT_2D -> "draw_sprite(\"${activeSprite.name}\", x, y, 36, 36)"
                EngineType.HTML5_JS -> "drawSprite('${activeSprite.name}', x, y, 36, 36)"
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "手指滑动画板：${activeSprite.name}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = copyCodeSnippet,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(copyCodeSnippet))
                                    android.widget.Toast.makeText(context, "已复制 Defold 调用代码", android.widget.Toast.LENGTH_SHORT).show()
                                    onShowMessage()
                                }
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "复制调用代码")
                            }
                            IconButton(onClick = { onDeleteSprite(activeSprite.id) }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "删除精灵",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    // Mobile Painting Tools: Brush / Fill / Eyedropper / Eraser / Mirror X / Undo / Redo
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = paintTool == SpritePaintTool.BRUSH,
                            onClick = { paintTool = SpritePaintTool.BRUSH },
                            leadingIcon = {
                                Icon(Icons.Default.Brush, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("画笔", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("sprite_tool_brush")
                        )
                        FilterChip(
                            selected = paintTool == SpritePaintTool.FILL,
                            onClick = { paintTool = SpritePaintTool.FILL },
                            leadingIcon = {
                                Icon(Icons.Default.FormatColorFill, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("填充", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("sprite_tool_fill")
                        )
                        FilterChip(
                            selected = paintTool == SpritePaintTool.EYEDROPPER,
                            onClick = { paintTool = SpritePaintTool.EYEDROPPER },
                            leadingIcon = {
                                Icon(Icons.Default.Colorize, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("吸色", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("sprite_tool_eyedropper")
                        )
                        FilterChip(
                            selected = paintTool == SpritePaintTool.ERASER,
                            onClick = { paintTool = SpritePaintTool.ERASER },
                            leadingIcon = {
                                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("擦除", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("sprite_tool_eraser")
                        )
                        FilterChip(
                            selected = mirrorX,
                            onClick = {
                                mirrorX = !mirrorX
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("对称", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("sprite_mirror_x_toggle")
                        )
                        IconButton(
                            onClick = {
                                val prev = undoHistory.lastOrNull() ?: return@IconButton
                                redoHistory = (redoHistory + listOf(activeSprite.rows)).takeLast(25)
                                undoHistory = undoHistory.dropLast(1)
                                onUpdateSprite(activeSprite.copy(rows = prev))
                            },
                            enabled = undoHistory.isNotEmpty()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销一笔")
                        }
                        IconButton(
                            onClick = {
                                val next = redoHistory.lastOrNull() ?: return@IconButton
                                undoHistory = (undoHistory + listOf(activeSprite.rows)).takeLast(25)
                                redoHistory = redoHistory.dropLast(1)
                                onUpdateSprite(activeSprite.copy(rows = next))
                            },
                            enabled = redoHistory.isNotEmpty()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "重做一笔")
                        }
                    }

                    // Color Swatches
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        activeSprite.palette.forEachIndexed { index, hex ->
                            val color = parseHexColorSafe(hex)
                            val isSelected = selectedPaletteIndex == index && paintTool != SpritePaintTool.ERASER
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else studioColors.borderSubtle,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        selectedPaletteIndex = index
                                        if (paintTool == SpritePaintTool.ERASER || paintTool == SpritePaintTool.EYEDROPPER) {
                                            paintTool = SpritePaintTool.BRUSH
                                        }
                                    }
                            )
                        }
                    }

                    // Interactive 16x16 Continuous Finger-Painting Canvas (never cancels mid-stroke!)
                    val gridSize = activeSprite.size.toInt().coerceIn(8, 24)
                    val paletteColors = activeSprite.palette.map { parseHexColorSafe(it) }

                    Box(
                        modifier = Modifier
                            .widthIn(max = 310.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, studioColors.borderSubtle, RoundedCornerShape(10.dp))
                            .pointerInput(activeSprite.id) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    val startSprite = latestSprite ?: return@awaitEachGesture
                                    val gSize = startSprite.size.toInt().coerceIn(8, 24)
                                    val wPx = size.width.toFloat()
                                    val hPx = size.height.toFloat()
                                    if (wPx <= 0f || hPx <= 0f) return@awaitEachGesture

                                    fun posToCell(pos: Offset): Pair<Int, Int> {
                                        val cx = ((pos.x / wPx) * gSize).toInt().coerceIn(0, gSize - 1)
                                        val cy = ((pos.y / hPx) * gSize).toInt().coerceIn(0, gSize - 1)
                                        return cx to cy
                                    }

                                    val tool = latestTool
                                    val (startX, startY) = posToCell(down.position)

                                    if (tool == SpritePaintTool.EYEDROPPER) {
                                        val pickedCh = startSprite.rows.getOrNull(startY)?.getOrNull(startX) ?: '.'
                                        if (pickedCh in 'A'..'Z') {
                                            val idx = (pickedCh - 'A').coerceIn(0, startSprite.palette.lastIndex.coerceAtLeast(0))
                                            selectedPaletteIndex = idx
                                            paintTool = SpritePaintTool.BRUSH
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } else {
                                            paintTool = SpritePaintTool.ERASER
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        return@awaitEachGesture
                                    }

                                    val safeIdx = latestPaletteIndex.coerceIn(0, startSprite.palette.lastIndex.coerceAtLeast(0))
                                    val drawChar = if (tool == SpritePaintTool.ERASER) '.' else ('A' + safeIdx)

                                    if (tool == SpritePaintTool.FILL) {
                                        val filled = floodFillSprite(startSprite, startX, startY, drawChar)
                                        if (filled != null) {
                                            undoHistory = (undoHistory + listOf(startSprite.rows)).takeLast(25)
                                            redoHistory = emptyList()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnUpdateSprite(filled)
                                        }
                                        return@awaitEachGesture
                                    }

                                    // Brush / Eraser continuous stroke
                                    var working = startSprite
                                    var undoRecorded = false
                                    val existingAtStart = working.rows.getOrNull(startY)?.getOrNull(startX) ?: '.'
                                    var draggedToAnotherCell = false
                                    var lastCell = startX to startY

                                    // Paint first cell immediately unless tapping same color (wait to see if user drags or releases)
                                    if (existingAtStart != drawChar) {
                                        val next = paintCellOnSprite(working, startX, startY, drawChar, latestMirrorX)
                                        if (next != null) {
                                            undoHistory = (undoHistory + listOf(working.rows)).takeLast(25)
                                            redoHistory = emptyList()
                                            undoRecorded = true
                                            working = next
                                            latestOnUpdateSprite(working)
                                        }
                                    }

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) break
                                        change.consume()
                                        val cell = posToCell(change.position)
                                        if (cell != lastCell) {
                                            draggedToAnotherCell = true
                                            lastCell = cell
                                            val next = paintCellOnSprite(working, cell.first, cell.second, drawChar, latestMirrorX)
                                            if (next != null) {
                                                if (!undoRecorded) {
                                                    undoHistory = (undoHistory + listOf(working.rows)).takeLast(25)
                                                    redoHistory = emptyList()
                                                    undoRecorded = true
                                                }
                                                working = next
                                                latestOnUpdateSprite(working)
                                            }
                                        }
                                    }

                                    // Single tap on an already-painted same-color pixel toggles it transparent for quick touch fixes
                                    if (!draggedToAnotherCell && !undoRecorded && existingAtStart == drawChar && drawChar != '.') {
                                        val toggled = paintCellOnSprite(working, startX, startY, '.', latestMirrorX)
                                        if (toggled != null) {
                                            undoHistory = (undoHistory + listOf(working.rows)).takeLast(25)
                                            redoHistory = emptyList()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnUpdateSprite(toggled)
                                        }
                                    }
                                }
                            }
                            .testTag("sprite_pixel_canvas")
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cellW = size.width / gridSize
                            val cellH = size.height / gridSize
                            for (y in 0 until gridSize) {
                                for (x in 0 until gridSize) {
                                    val checker = if ((x + y) % 2 == 0) {
                                        if (studioColors.isDark) Color(0xFF161B22) else Color(0xFFF1F5F9)
                                    } else {
                                        if (studioColors.isDark) Color(0xFF0D1117) else Color(0xFFE2E8F0)
                                    }
                                    drawRect(
                                        color = checker,
                                        topLeft = Offset(x * cellW, y * cellH),
                                        size = Size(cellW, cellH)
                                    )
                                    val rowCh = activeSprite.rows.getOrNull(y)?.getOrNull(x) ?: '.'
                                    if (rowCh in 'A'..'Z') {
                                        val pIdx = rowCh - 'A'
                                        if (pIdx in paletteColors.indices) {
                                            drawRect(
                                                color = paletteColors[pIdx],
                                                topLeft = Offset(x * cellW, y * cellH),
                                                size = Size(cellW, cellH)
                                            )
                                        }
                                    }
                                }
                            }
                            val gridColor = studioColors.borderSubtle.copy(alpha = 0.45f)
                            for (i in 1 until gridSize) {
                                drawLine(gridColor, Offset(i * cellW, 0f), Offset(i * cellW, size.height), 1f)
                                drawLine(gridColor, Offset(0f, i * cellH), Offset(size.width, i * cellH), 1f)
                            }
                            if (mirrorX) {
                                drawLine(
                                    color = Color(0xFF38BDF8).copy(alpha = 0.7f),
                                    start = Offset(size.width * 0.5f, 0f),
                                    end = Offset(size.width * 0.5f, size.height),
                                    strokeWidth = 2.5f
                                )
                            }
                        }
                    }
                }
            }
        }

        // Built-in Preset Sprite Library
        Text(
            text = "内置即用素材库（点击加入工程）",
            style = MaterialTheme.typography.titleMedium
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StarterTemplates.presetSprites.forEach { preset ->
                Surface(
                    onClick = { onAddPresetSprite(preset) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, studioColors.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SpriteThumbnailCanvas(sprite = preset, modifier = Modifier.size(32.dp))
                        Text(preset.name, style = MaterialTheme.typography.labelMedium)
                        Icon(Icons.Default.Add, contentDescription = "添加预设精灵", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
