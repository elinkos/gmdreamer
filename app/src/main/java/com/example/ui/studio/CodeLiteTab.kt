package com.example.ui.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.EngineType
import com.example.domain.model.GameProject
import com.example.domain.model.Scene2DCodec
import com.example.domain.runtime.CodeVerificationReport
import com.example.domain.runtime.GameCodeVerifier
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import kotlinx.coroutines.launch

enum class CodeFileSlot {
    MAIN_SCRIPT,
    LUA_MODULE,
    SHADER,
    SCENE_MANIFEST,
    PROJECT_CONFIG,
    INPUT_BINDING,
    ATLAS
}

private enum class AccessoryMode(val labelZh: String) {
    SYMBOLS("符号"),
    SNIPPETS("片段"),
    SPRITES("精灵")
}

private data class CodeInsertAction(
    val label: String,
    val text: String,
    val cursorBackOffset: Int = 0
)

private val mobileSymbolActions = listOf(
    CodeInsertAction("Tab", "    "),
    CodeInsertAction("( )", "()", cursorBackOffset = 1),
    CodeInsertAction("{ }", "{}", cursorBackOffset = 1),
    CodeInsertAction("[ ]", "[]", cursorBackOffset = 1),
    CodeInsertAction(":", ":"),
    CodeInsertAction("=", " = "),
    CodeInsertAction("==", " == "),
    CodeInsertAction("!=", " != "),
    CodeInsertAction("' '", "''", cursorBackOffset = 1),
    CodeInsertAction("\" \"", "\"\"", cursorBackOffset = 1),
    CodeInsertAction("#", "# "),
    CodeInsertAction("--", "-- "),
    CodeInsertAction("//", "// "),
    CodeInsertAction(";", ";")
)

private fun snippetsFor(engine: EngineType, slot: CodeFileSlot): List<CodeInsertAction> {
    if (slot == CodeFileSlot.SHADER) {
        return when (engine) {
            EngineType.GODOT_2D -> listOf(
                CodeInsertAction("texture()", "texture(TEXTURE, UV)"),
                CodeInsertAction("TIME", "TIME"),
                CodeInsertAction("uniform float", "uniform float power : hint_range(0.0, 2.0) = 0.6;\n"),
                CodeInsertAction("COLOR =", "COLOR = vec4(col.rgb, col.a);\n"),
                CodeInsertAction("sin(TIME)", "sin(TIME * 4.0)")
            )
            EngineType.DEFOLD_2D -> listOf(
                CodeInsertAction("texture2D", "texture2D(texture_sampler, var_texcoord0.xy)"),
                CodeInsertAction("time.x", "time.x"),
                CodeInsertAction("gl_FragColor", "gl_FragColor = col * tint;\n"),
                CodeInsertAction("sin(time.x)", "sin(time.x * 4.0)")
            )
            EngineType.HTML5_JS -> listOf(
                CodeInsertAction("texture2D", "texture2D(u_tex, v_uv)"),
                CodeInsertAction("u_time", "u_time"),
                CodeInsertAction("gl_FragColor", "gl_FragColor = col;\n"),
                CodeInsertAction("sin(u_time)", "sin(u_time * 4.0)")
            )
        }
    }
    return when (engine) {
        EngineType.GODOT_2D -> listOf(
            CodeInsertAction("move_and_slide", "move_and_slide(delta)\n"),
            CodeInsertAction("Input.pressed", "Input.is_action_pressed(\"ui_right\")"),
            CodeInsertAction("is_on_floor()", "if is_on_floor():\n    "),
            CodeInsertAction("get_node", "var node = get_node(\"Player\")\n"),
            CodeInsertAction("play_sfx", "play_sfx(\"jump\")\n"),
            CodeInsertAction("emit_particles", "emit_particles(position.x, position.y, \"#38BDF8\", 10)\n"),
            CodeInsertAction("@export var", "@export var speed: float = 200.0\n"),
            CodeInsertAction("Vector2()", "Vector2(0, 0)")
        )
        EngineType.DEFOLD_2D -> listOf(
            CodeInsertAction("go.get_position", "local p = go.get_position(\"/player\")\n"),
            CodeInsertAction("go.set_position", "go.set_position(p, \"/player\")\n"),
            CodeInsertAction("go.animate", "go.animate(\"/player\", \"scale\", go.PLAYBACK_ONCE_PINGPONG, vmath.vector3(1.2, 0.85, 1), go.EASING_OUTQUAD, 0.2)\n"),
            CodeInsertAction("受击闪白(tint)", "go.animate(\"/player#sprite\", \"tint\", go.PLAYBACK_ONCE_PINGPONG, vmath.vector4(2, 2, 2, 1), go.EASING_OUTQUAD, 0.16)\n"),
            CodeInsertAction("factory.create", "local id = factory.create(\"#alien_ufo_factory\", vmath.vector3(x, y, 0))\n"),
            CodeInsertAction("gui.new_box", "local btn = gui.new_box_node(vmath.vector3(180, 320, 0), vmath.vector3(140, 44, 0))\n"),
            CodeInsertAction("gui.pick_node", "if gui.pick_node(self.btn, action.x, action.y) and action.pressed then\n    \nend\n", cursorBackOffset = 5),
            CodeInsertAction("sys.save/load", "local path = sys.get_save_file(\"my_game\", \"save\")\nsys.save(path, { best = self.score })\n"),
            CodeInsertAction("on_message", "function on_message(self, message_id, message, sender)\n    if message_id == hash(\"trigger_response\") and message.enter then\n        \n    end\nend\n", cursorBackOffset = 13),
            CodeInsertAction("require模块", "local mod = require(\"main.helpers\")\n"),
            CodeInsertAction("label.set_text", "label.set_text(\"/hud_score#label\", \"得分: \" .. self.score)\n"),
            CodeInsertAction("tilemap.get_tile", "local t = tilemap.get_tile(\"/level#tilemap\", \"layer1\", tx, ty)\n"),
            CodeInsertAction("timer.delay", "timer.delay(1.0, false, function(self)\n    \nend)\n", cursorBackOffset = 6),
            CodeInsertAction("sound.play", "sound.play(\"#shoot\")\n"),
            CodeInsertAction("particlefx.play", "particlefx.play(\"/burst_fx#particlefx\")\n"),
            CodeInsertAction("msg.post", "msg.post(\"camera\", \"shake\", { mag = 6, dur = 0.2 })\n"),
            CodeInsertAction("vmath.vector3", "vmath.vector3(x, y, 0)"),
            CodeInsertAction("if..then..end", "if  then\n    \nend", cursorBackOffset = 14)
        )
        EngineType.HTML5_JS -> listOf(
            CodeInsertAction("drawSprite", "drawSprite('', x, y, 36, 36);", cursorBackOffset = 17),
            CodeInsertAction("PARAMS.", "PARAMS."),
            CodeInsertAction("INPUT.justPressed", "INPUT.justPressed('a')", cursorBackOffset = 2),
            CodeInsertAction("playSfx", "playSfx('jump');"),
            CodeInsertAction("emitParticles", "ENGINE.emitParticles(x, y, '#38BDF8', 10);"),
            CodeInsertAction("if () {}", "if () {\n  \n}", cursorBackOffset = 8)
        )
    }
}

private val multiLangKeywords = setOf(
    // JS
    "function", "let", "const", "var", "if", "else", "for", "while", "return", "break", "continue", "true", "false", "null", "new", "of", "in",
    // GDScript
    "extends", "func", "elif", "pass", "and", "or", "not", "float", "int", "bool", "void", "self",
    // Lua
    "local", "then", "elseif", "end", "do", "repeat", "until", "ipairs", "pairs", "nil",
    // GLSL / GDShader
    "shader_type", "canvas_item", "uniform", "varying", "precision", "mediump", "lowp", "highp", "vec2", "vec3", "vec4", "sampler2D"
)

private val engineGlobals = setOf(
    "WIDTH", "HEIGHT", "ctx", "canvas", "score", "PARAMS", "INPUT", "ENGINE", "drawSprite", "playTone", "playSfx",
    "onInit", "onUpdate", "onDraw", "_ready", "_process", "_physics_process", "_draw",
    "Input", "Vector2", "GD_SELF", "position", "velocity", "move_and_slide", "is_on_floor", "get_node", "play_sfx", "emit_particles",
    "go", "gui", "vmath", "msg", "hash", "physics", "particlefx", "sound", "sprite", "factory", "label", "tilemap", "timer", "sys",
    "table", "math", "string", "require", "setmetatable", "getmetatable", "init", "update", "on_input", "on_message", "final",
    "UV", "TIME", "TEXTURE", "TEXTURE_PIXEL_SIZE", "COLOR", "gl_FragColor", "texture2D", "texture", "u_time", "u_tex", "v_uv"
)

private val tokenRegex = Regex(
    """(//[^\n]*|#[^\n]*|--[^\n]*)|('(?:\\.|[^'\\])*'|"(?:\\.|[^"\\])*")|(\b\d+(?:\.\d+)?\b)|(\b[A-Za-z_][A-Za-z0-9_]*\b)"""
)

private val outlineDeclRegex = Regex("""(?:function|func|void)\s+([a-zA-Z_][a-zA-Z0-9_]*)\s*\(""")

private class MultiLangSyntaxTransformation(private val isDark: Boolean) : VisualTransformation {
    private val commentColor = if (isDark) Color(0xFF8B949E) else Color(0xFF64748B)
    private val stringColor = if (isDark) Color(0xFFA5D6FF) else Color(0xFF047857)
    private val numberColor = if (isDark) Color(0xFFF2CC60) else Color(0xFFB45309)
    private val keywordColor = if (isDark) Color(0xFFFF7B72) else Color(0xFF7C3AED)
    private val globalColor = if (isDark) Color(0xFF79C0FF) else Color(0xFF1D4ED8)

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val highlighted = buildAnnotatedString {
            append(raw)
            tokenRegex.findAll(raw).forEach { match ->
                val start = match.range.first
                val end = match.range.last + 1
                when {
                    match.groups[1] != null -> addStyle(SpanStyle(color = commentColor), start, end)
                    match.groups[2] != null -> addStyle(SpanStyle(color = stringColor), start, end)
                    match.groups[3] != null -> addStyle(SpanStyle(color = numberColor), start, end)
                    match.groups[4] != null -> {
                        val word = match.value
                        when {
                            word in multiLangKeywords -> addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold), start, end)
                            word in engineGlobals -> addStyle(SpanStyle(color = globalColor, fontWeight = FontWeight.SemiBold), start, end)
                        }
                    }
                }
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

@Composable
fun CodeLiteTab(
    project: GameProject,
    activeFileSlot: CodeFileSlot,
    onSelectFileSlot: (CodeFileSlot) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    isSaving: Boolean,
    onCodeChange: (String) -> Unit,
    onShaderCodeChange: (String) -> Unit,
    onAddLuaModule: (String) -> String? = { null },
    onUpdateLuaModule: (String, String) -> Unit = { _, _ -> },
    onDeleteLuaModule: (String) -> Unit = {},
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveAndPlay: () -> Unit,
    onAskAgentToFix: (String) -> Unit,
    onAskAiToEditCode: (String) -> Unit = onAskAgentToFix,
    onCopied: () -> Unit
) {
    val context = LocalContext.current
    val studioColors = LocalStudioColors.current
    val clipboard = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val engine = project.resolvedEngineType
    val scene = remember(project.sceneJson, project.orientation) { project.parsedScene2D() }

    var activeLuaModuleKey by remember(project.id) { mutableStateOf<String?>(null) }
    var showNewModuleDialog by remember { mutableStateOf(false) }
    var showAiCodeDialog by remember { mutableStateOf(false) }

    val availableTabs = remember(engine) {
        when (engine) {
            EngineType.GODOT_2D -> listOf(
                CodeFileSlot.MAIN_SCRIPT to "main.gd",
                CodeFileSlot.SHADER to "screen.gdshader",
                CodeFileSlot.SCENE_MANIFEST to "main.tscn",
                CodeFileSlot.PROJECT_CONFIG to "project.godot"
            )
            EngineType.DEFOLD_2D -> listOf(
                CodeFileSlot.MAIN_SCRIPT to "game.script",
                CodeFileSlot.SHADER to "screen.fp",
                CodeFileSlot.SCENE_MANIFEST to "main.collection",
                CodeFileSlot.PROJECT_CONFIG to "game.project",
                CodeFileSlot.INPUT_BINDING to "game.input_binding",
                CodeFileSlot.ATLAS to "sprites.atlas"
            )
            EngineType.HTML5_JS -> listOf(
                CodeFileSlot.MAIN_SCRIPT to "game.js",
                CodeFileSlot.SHADER to "screen.glsl"
            )
        }
    }

    val validLuaModuleKey = activeLuaModuleKey?.takeIf { scene.luaModules.containsKey(it) }
    val effectiveSlot = when {
        activeFileSlot == CodeFileSlot.LUA_MODULE && validLuaModuleKey != null -> CodeFileSlot.LUA_MODULE
        availableTabs.any { it.first == activeFileSlot } -> activeFileSlot
        else -> CodeFileSlot.MAIN_SCRIPT
    }
    val isEditable = effectiveSlot == CodeFileSlot.MAIN_SCRIPT ||
        effectiveSlot == CodeFileSlot.SHADER ||
        effectiveSlot == CodeFileSlot.LUA_MODULE

    val currentExternalText = remember(project, effectiveSlot, validLuaModuleKey, scene) {
        when (effectiveSlot) {
            CodeFileSlot.MAIN_SCRIPT -> project.code
            CodeFileSlot.LUA_MODULE -> validLuaModuleKey?.let { scene.luaModules[it] }.orEmpty()
            CodeFileSlot.SHADER -> project.shaderCode
            CodeFileSlot.SCENE_MANIFEST -> when (engine) {
                EngineType.GODOT_2D -> Scene2DCodec.generateGodotTscn(project, scene)
                EngineType.DEFOLD_2D -> Scene2DCodec.generateDefoldCollection(project, scene)
                EngineType.HTML5_JS -> project.sceneJson
            }
            CodeFileSlot.PROJECT_CONFIG -> when (engine) {
                EngineType.GODOT_2D -> Scene2DCodec.generateGodotProjectFile(project, scene)
                EngineType.DEFOLD_2D -> Scene2DCodec.generateDefoldGameProject(project, scene)
                EngineType.HTML5_JS -> ""
            }
            CodeFileSlot.INPUT_BINDING -> Scene2DCodec.generateDefoldInputBinding()
            CodeFileSlot.ATLAS -> Scene2DCodec.generateDefoldAtlas(project, scene)
        }
    }

    // Key by project.id + effectiveSlot + validLuaModuleKey so switching files loads cleanly while typing NEVER resets cursor!
    var fieldValue by remember(project.id, effectiveSlot, validLuaModuleKey) {
        mutableStateOf(TextFieldValue(text = currentExternalText, selection = TextRange(0)))
    }

    LaunchedEffect(currentExternalText, effectiveSlot, validLuaModuleKey) {
        if (currentExternalText != fieldValue.text) {
            val safeCursor = fieldValue.selection.start.coerceIn(0, currentExternalText.length)
            fieldValue = TextFieldValue(text = currentExternalText, selection = TextRange(safeCursor))
        }
    }

    var fontSizeSp by remember { mutableIntStateOf(13) }
    var softWrap by remember { mutableStateOf(true) }
    var accessoryMode by remember { mutableStateOf(AccessoryMode.SNIPPETS) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var verificationReport by remember(project.id) { mutableStateOf<CodeVerificationReport?>(null) }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    val lineCount = remember(fieldValue.text) { maxOf(1, fieldValue.text.count { it == '\n' } + 1) }
    val currentLine = remember(fieldValue.text, fieldValue.selection) {
        val pos = fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
        fieldValue.text.substring(0, pos).count { it == '\n' } + 1
    }
    val functions = remember(fieldValue.text) {
        outlineDeclRegex.findAll(fieldValue.text).map { it.groupValues[1] to it.range.first }.toList()
    }
    val syntaxTransformation = remember(studioColors.isDark) { MultiLangSyntaxTransformation(studioColors.isDark) }
    val snippets = remember(engine, effectiveSlot) { snippetsFor(engine, effectiveSlot) }

    fun emitEdit(newText: String) {
        when (effectiveSlot) {
            CodeFileSlot.MAIN_SCRIPT -> onCodeChange(newText)
            CodeFileSlot.SHADER -> onShaderCodeChange(newText)
            CodeFileSlot.LUA_MODULE -> validLuaModuleKey?.let { onUpdateLuaModule(it, newText) }
            else -> Unit
        }
    }

    fun jumpToIndex(index: Int) {
        val safeIdx = index.coerceIn(0, fieldValue.text.length)
        fieldValue = fieldValue.copy(selection = TextRange(safeIdx))
        val targetLine = fieldValue.text.substring(0, safeIdx).count { it == '\n' }
        val ratio = (targetLine.toFloat() / lineCount.toFloat()).coerceIn(0f, 1f)
        coroutineScope.launch { verticalScroll.animateScrollTo((verticalScroll.maxValue * ratio).toInt()) }
    }

    fun nudgeCursor(delta: Int) {
        val nextPos = (fieldValue.selection.start + delta).coerceIn(0, fieldValue.text.length)
        fieldValue = fieldValue.copy(selection = TextRange(nextPos))
    }

    fun insertAction(action: CodeInsertAction) {
        if (!isEditable) return
        val text = fieldValue.text
        val start = fieldValue.selection.start.coerceIn(0, text.length)
        val end = fieldValue.selection.end.coerceIn(0, text.length)
        val minIdx = minOf(start, end)
        val maxIdx = maxOf(start, end)
        val nextText = text.substring(0, minIdx) + action.text + text.substring(maxIdx)
        val newCursor = (minIdx + action.text.length - action.cursorBackOffset).coerceIn(0, nextText.length)
        fieldValue = TextFieldValue(nextText, TextRange(newCursor))
        emitEdit(nextText)
    }

    fun findNextOccurrence() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        val startSearch = fieldValue.selection.end.coerceIn(0, fieldValue.text.length)
        var found = fieldValue.text.indexOf(q, startIndex = startSearch, ignoreCase = true)
        if (found < 0) found = fieldValue.text.indexOf(q, startIndex = 0, ignoreCase = true)
        if (found >= 0) {
            fieldValue = fieldValue.copy(selection = TextRange(found, found + q.length))
            val targetLine = fieldValue.text.substring(0, found).count { it == '\n' }
            val ratio = (targetLine.toFloat() / lineCount.toFloat()).coerceIn(0f, 1f)
            coroutineScope.launch { verticalScroll.animateScrollTo((verticalScroll.maxValue * ratio).toInt()) }
        } else {
            android.widget.Toast.makeText(context, "未找到「$q」", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Multi-file Switcher Bar + Editor Actions
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, studioColors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                // File Tabs Row (Core files + editable .lua modules + Add Module button)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    availableTabs.forEach { (slot, fileName) ->
                        FilterChip(
                            selected = effectiveSlot == slot,
                            onClick = { onSelectFileSlot(slot) },
                            label = {
                                Text(
                                    text = fileName,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("code_file_tab_${slot.name.lowercase()}")
                        )
                    }
                    if (engine == EngineType.DEFOLD_2D) {
                        scene.luaModules.keys.forEach { modKey ->
                            val display = modKey.replace('.', '/') + ".lua"
                            FilterChip(
                                selected = effectiveSlot == CodeFileSlot.LUA_MODULE && validLuaModuleKey == modKey,
                                onClick = {
                                    activeLuaModuleKey = modKey
                                    onSelectFileSlot(CodeFileSlot.LUA_MODULE)
                                },
                                label = {
                                    Text(
                                        text = display,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("code_lua_module_$modKey")
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { showNewModuleDialog = true },
                            leadingIcon = {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                            },
                            label = {
                                Text("新建 .lua", style = MaterialTheme.typography.labelSmall)
                            },
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("code_add_lua_module_button")
                        )
                    }
                }

                // Primary Toolbar Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                    ) {
                        if (effectiveSlot == CodeFileSlot.MAIN_SCRIPT) {
                            IconButton(onClick = onUndo, enabled = canUndo) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销")
                            }
                            IconButton(onClick = onRedo, enabled = canRedo) {
                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "重做")
                            }
                        }
                        if (effectiveSlot == CodeFileSlot.LUA_MODULE && validLuaModuleKey != null) {
                            IconButton(onClick = {
                                val toDel = validLuaModuleKey
                                activeLuaModuleKey = null
                                onSelectFileSlot(CodeFileSlot.MAIN_SCRIPT)
                                onDeleteLuaModule(toDel)
                            }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "删除此 Lua 模块",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        IconButton(
                            onClick = { showAiCodeDialog = true },
                            modifier = Modifier.testTag("code_ai_assist_button")
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = "AI 帮改代码",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "查找代码",
                                tint = if (showSearchBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = {
                            val checkProject = when (effectiveSlot) {
                                CodeFileSlot.MAIN_SCRIPT -> project.copy(code = fieldValue.text)
                                CodeFileSlot.SHADER -> project.copy(shaderCode = fieldValue.text)
                                CodeFileSlot.LUA_MODULE -> if (validLuaModuleKey != null) {
                                    project.withScene2D(
                                        scene.copy(luaModules = scene.luaModules + (validLuaModuleKey to fieldValue.text))
                                    )
                                } else {
                                    project
                                }
                                else -> project
                            }
                            verificationReport = GameCodeVerifier.verify(checkProject)
                        }) {
                            Icon(Icons.Default.Verified, contentDescription = "语法自检", tint = MaterialTheme.colorScheme.secondary)
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp - 1).coerceAtLeast(11) }) {
                            Icon(Icons.Default.TextDecrease, contentDescription = "缩小字号")
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp + 1).coerceAtMost(18) }) {
                            Icon(Icons.Default.TextIncrease, contentDescription = "放大字号")
                        }
                        IconButton(onClick = { softWrap = !softWrap }) {
                            Icon(
                                Icons.AutoMirrored.Filled.WrapText,
                                contentDescription = "切换自动换行",
                                tint = if (softWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(fieldValue.text))
                            android.widget.Toast.makeText(context, "已复制当前文件", android.widget.Toast.LENGTH_SHORT).show()
                            onCopied()
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "复制源码")
                        }
                    }

                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = {
                            if (isEditable) emitEdit(fieldValue.text)
                            onSaveAndPlay()
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("code_save_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("保存试玩", style = MaterialTheme.typography.labelLarge)
                    }
                }

                // Function Outline Jump Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isEditable) "L$currentLine/$lineCount" else "自动同步只读 · L$currentLine/$lineCount",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    functions.forEach { (fnName, offset) ->
                        Surface(
                            onClick = { jumpToIndex(offset) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, studioColors.borderSubtle)
                        ) {
                            Text(
                                text = "$fnName()",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showSearchBar) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("查找变量或函数名...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { findNextOccurrence() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(44.dp)
                    ) { Text("下一个") }
                    IconButton(onClick = { showSearchBar = false }) {
                        Icon(Icons.Default.Close, contentDescription = "关闭查找")
                    }
                }
            }
        }

        AnimatedVisibility(visible = verificationReport != null) {
            val report = verificationReport
            if (report != null) {
                val ok = report.passed
                Surface(
                    color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (ok) "代码与 Shader 静态自检通过" else (report.errors.firstOrNull() ?: "检测到语法问题"),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (!ok) {
                            TextButton(onClick = {
                                val summary = report.errors.joinToString("; ")
                                verificationReport = null
                                onAskAgentToFix(summary)
                            }) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("Agent 修")
                            }
                        }
                        IconButton(onClick = { verificationReport = null }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "关闭提示", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Main Syntax-Highlighted Editor
        Surface(
            color = studioColors.editorBackground,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val editorLineHeight = (fontSizeSp * 1.55f).sp
            val rowMod = if (softWrap) {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
                    .padding(horizontal = 10.dp, vertical = 12.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
                    .horizontalScroll(horizontalScroll)
                    .padding(horizontal = 10.dp, vertical = 12.dp)
            }

            Row(modifier = rowMod) {
                if (!softWrap) {
                    val gutterText = remember(lineCount) { (1..lineCount).joinToString("\n") }
                    Text(
                        text = gutterText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = editorLineHeight,
                        color = studioColors.editorGutter,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }

                BasicTextField(
                    value = fieldValue,
                    readOnly = !isEditable,
                    onValueChange = { updated ->
                        if (!isEditable) {
                            fieldValue = fieldValue.copy(selection = updated.selection)
                            return@BasicTextField
                        }
                        val textChanged = updated.text != fieldValue.text
                        fieldValue = updated
                        if (textChanged) emitEdit(updated.text)
                    },
                    visualTransformation = syntaxTransformation,
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = editorLineHeight,
                        color = studioColors.editorText
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = if (softWrap) {
                        Modifier
                            .fillMaxWidth()
                            .testTag("code_lite_editor")
                    } else {
                        Modifier
                            .width(720.dp)
                            .testTag("code_lite_editor")
                    }
                )
            }
        }

        // Mobile Ergonomic Accessory Bar (only when editing script or shader)
        if (isEditable) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, studioColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = { nudgeCursor(-1) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, studioColors.borderSubtle),
                                modifier = Modifier.size(width = 42.dp, height = 34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "光标左移", modifier = Modifier.size(20.dp))
                                }
                            }
                            Surface(
                                onClick = { nudgeCursor(1) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, studioColors.borderSubtle),
                                modifier = Modifier.size(width = 42.dp, height = 34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "光标右移", modifier = Modifier.size(20.dp))
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AccessoryMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = accessoryMode == mode,
                                    onClick = { accessoryMode = mode },
                                    label = { Text(mode.labelZh, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.height(32.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (accessoryMode) {
                            AccessoryMode.SYMBOLS -> mobileSymbolActions.forEach { action ->
                                AccessoryChip(action.label, studioColors.borderSubtle) { insertAction(action) }
                            }
                            AccessoryMode.SNIPPETS -> snippets.forEach { action ->
                                AccessoryChip(action.label, studioColors.borderSubtle) { insertAction(action) }
                            }
                            AccessoryMode.SPRITES -> {
                                if (project.sprites.isEmpty()) {
                                    Text("暂无精灵素材", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                                } else {
                                    project.sprites.forEach { spr ->
                                        val callText = when (engine) {
                                            EngineType.DEFOLD_2D -> "local id = factory.create(\"#${spr.name}_factory\", vmath.vector3(x, y, 0))\n"
                                            EngineType.HTML5_JS -> "drawSprite('${spr.name}', x, y, 36, 36);"
                                            EngineType.GODOT_2D -> "draw_sprite(\"${spr.name}\", x, y, 36, 36)"
                                        }
                                        AccessoryChip(spr.name, studioColors.borderSubtle) {
                                            insertAction(CodeInsertAction(spr.name, callText))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewModuleDialog) {
        var modInput by remember { mutableStateOf("main/helpers.lua") }
        AlertDialog(
            onDismissRequest = { showNewModuleDialog = false },
            title = { Text("新建 Defold Lua 模块") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "创建独立的 .lua 模块文件后，可在 game.script 中用 require(...) 引入，并随 ZIP 工程一并导出。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = modInput,
                        onValueChange = { modInput = it },
                        label = { Text("模块路径（如 main/utils.lua）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val createdKey = onAddLuaModule(modInput)
                        if (createdKey != null) {
                            activeLuaModuleKey = createdKey
                            onSelectFileSlot(CodeFileSlot.LUA_MODULE)
                        }
                        showNewModuleDialog = false
                    },
                    enabled = modInput.isNotBlank()
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewModuleDialog = false }) { Text("取消") }
            }
        )
    }

    if (showAiCodeDialog) {
        val activeFileLabel = when (effectiveSlot) {
            CodeFileSlot.LUA_MODULE -> (validLuaModuleKey?.replace('.', '/') ?: "module") + ".lua"
            else -> availableTabs.firstOrNull { it.first == effectiveSlot }?.second ?: "game.script"
        }
        var draftPrompt by remember { mutableStateOf("") }
        val presets = remember(engine) {
            when (engine) {
                EngineType.DEFOLD_2D -> listOf(
                    "把辅助逻辑拆分到独立 .lua 模块（write_lua_module）并用 require 引入",
                    "加上 gui.new_box_node 触屏技能按钮与血条 HUD",
                    "用 sys.get_save_file/sys.save/sys.load 持久化最高分与关卡进度",
                    "给主角和敌人加上受击闪白（tint 动画）与屏幕震动反馈"
                )
                EngineType.GODOT_2D -> listOf(
                    "增加二段跳、土狼时间与缓冲跳跃手感",
                    "增加连击计分、受击闪烁与屏幕震动",
                    "添加自动波次刷怪与 Boss 阶段机制"
                )
                EngineType.HTML5_JS -> listOf(
                    "优化触屏虚拟按键响应与打击感粒子",
                    "加入连击系统与本地最高分保存",
                    "加入更多敌人波次与掉落道具"
                )
            }
        }
        AlertDialog(
            onDismissRequest = { showAiCodeDialog = false },
            title = { Text("让 AI 帮改 $activeFileLabel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "无需在手机上长篇手打代码，点选快捷指令或用自然语言告诉 AI 你想改动的功能：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            SuggestionChip(
                                onClick = { draftPrompt = preset },
                                label = { Text(preset, maxLines = 1) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = draftPrompt,
                        onValueChange = { draftPrompt = it },
                        label = { Text("描述想修改或新增的逻辑") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isEditable) emitEdit(fieldValue.text)
                        val prompt = "当前正在编辑文件 `$activeFileLabel`，请直接帮我修改代码并自检：${draftPrompt.trim()}"
                        showAiCodeDialog = false
                        onAskAiToEditCode(prompt)
                    },
                    enabled = draftPrompt.isNotBlank()
                ) { Text("交给 AI 改代码") }
            },
            dismissButton = {
                TextButton(onClick = { showAiCodeDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun AccessoryChip(label: String, borderColor: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.height(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
            Text(label, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
