package com.example.platform.ai

import android.util.Log
import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.Node2DType
import com.example.domain.model.PixelSprite
import com.example.domain.model.SceneNode2D
import com.example.domain.model.TunableParam
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val TAG = "GameAiService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_AGENT_STEPS = 10

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class AgentToolName(val wireName: String, val labelZh: String) {
    INSPECT_PROJECT("inspect_project", "读取工程状态"),
    UPDATE_META("update_meta", "更新游戏设定"),
    CREATE_SPRITE("create_sprite", "绘制像素精灵"),
    DELETE_SPRITE("delete_sprite", "清理闲置精灵"),
    UPDATE_SCENE("update_scene", "编辑2D场景节点"),
    UPDATE_TILEMAP("update_tilemap", "重绘关卡瓦片地图"),
    WRITE_SHADER("write_shader", "编写GPU着色器"),
    UPDATE_PARAMS("update_params", "配置手感滑块"),
    WRITE_LUA_MODULE("write_lua_module", "编写Lua模块"),
    DELETE_LUA_MODULE("delete_lua_module", "清理Lua模块"),
    WRITE_CODE("write_code", "编写核心脚本"),
    VERIFY_CODE("verify_code", "自动代码自检"),
    FINISH("finish", "任务完成");

    companion object {
        fun fromWire(raw: String): AgentToolName =
            entries.firstOrNull { it.wireName == raw } ?: FINISH
    }
}

enum class AgentStepStatus {
    RUNNING,
    SUCCEEDED,
    WARNING,
    FAILED
}

data class AgentStepLog(
    val id: String,
    val stepNumber: Int,
    val tool: AgentToolName,
    val thought: String,
    val detail: String,
    val status: AgentStepStatus,
    val previewSprite: PixelSprite? = null
)

data class AgentToolResult(
    val observation: String,
    val uiDetail: String,
    val status: AgentStepStatus = AgentStepStatus.SUCCEEDED,
    val previewSprite: PixelSprite? = null
)

data class AgentRunResult(
    val summary: String,
    val stepsExecuted: Int,
    val modifiedProject: Boolean
)

data class ScenePatchRequest(
    val gravity: Double? = null,
    val ambientLight: Double? = null,
    val bgColorHex: String? = null,
    val upsertNodes: List<SceneNode2D> = emptyList()
)

interface AgentToolHost {
    fun currentProjectSnapshot(): GameProject
    fun inspectProjectSummary(): AgentToolResult
    suspend fun updateMeta(title: String?, description: String?, orientation: GameOrientation?): AgentToolResult
    suspend fun createSprite(spriteName: String, spritePrompt: String): AgentToolResult
    suspend fun deleteSprite(spriteName: String): AgentToolResult
    suspend fun updateScene(patch: ScenePatchRequest): AgentToolResult
    suspend fun updateTileMap(rows: List<String>): AgentToolResult
    suspend fun writeShader(shaderCode: String, enabled: Boolean): AgentToolResult
    suspend fun updateParams(params: List<TunableParam>): AgentToolResult
    suspend fun writeLuaModule(modulePath: String, sourceCode: String): AgentToolResult
    suspend fun deleteLuaModule(modulePath: String): AgentToolResult
    suspend fun writeCode(code: String, summaryNote: String): AgentToolResult
    fun verifyCode(): AgentToolResult
}

interface GameAiService {
    suspend fun runAgentSession(
        userGoal: String,
        isNewGameFromScratch: Boolean,
        preferredOrientation: GameOrientation,
        runtimeError: String?,
        toolHost: AgentToolHost,
        onStepUpdate: (AgentStepLog) -> Unit
    ): Result<AgentRunResult>

    suspend fun generatePixelSprite(
        prompt: String,
        forcedName: String? = null
    ): Result<PixelSprite>
}

class FirebaseGameAiService(
    private val activeChannelProvider: suspend () -> AiChannelProfile = { AiChannelProfile.BuiltInFirebase },
    private val activeSkillsProvider: suspend () -> List<GameSkill> = { emptyList() },
    private val externalClient: ExternalAiClient = ExternalAiClient()
) : GameAiService {

    private val agentStepSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "thought" to Schema.string(
                    description = "Concise Chinese reasoning explaining your plan or next action (1-2 short sentences)"
                ),
                "tool" to Schema.enumeration(
                    values = AgentToolName.entries.map { it.wireName },
                    description = "Exact tool to invoke in this step"
                ),
                "title" to Schema.string(description = "For update_meta: short Chinese title", nullable = true),
                "description" to Schema.string(description = "For update_meta: concise Chinese description", nullable = true),
                "orientation" to Schema.string(description = "For update_meta: 'portrait' or 'landscape'", nullable = true),
                "spriteName" to Schema.string(description = "For create_sprite/delete_sprite: snake_case English ID", nullable = true),
                "spritePrompt" to Schema.string(description = "For create_sprite: visual description of 16x16 transparent pixel art", nullable = true),
                "modulePath" to Schema.string(description = "For write_lua_module/delete_lua_module: dot key or path like 'main.enemy_ai' or 'main/utils.lua'", nullable = true),
                "moduleCode" to Schema.string(description = "For write_lua_module: complete Lua 5.1 module returning a table M", nullable = true),
                "tileMapRows" to Schema.array(
                    items = Schema.string(description = "Row string using '.' empty, '1' ground, '2' brick, '3' platform, '4' spikes, '5' goal"),
                    description = "For update_tilemap: complete top-to-bottom grid rows matching current TileMap dimensions",
                    nullable = true
                ),
                "code" to Schema.string(
                    description = "For write_code: COMPLETE runnable official Defold 2D Lua 5.1 script (main/game.script)",
                    nullable = true
                ),
                "shaderCode" to Schema.string(
                    description = "For write_shader: COMPLETE Defold .fp GLSL ES fragment shader",
                    nullable = true
                ),
                "shaderEnabled" to Schema.boolean(description = "For write_shader: whether WebGL shader pass is enabled", nullable = true),
                "gravity" to Schema.double(description = "For update_scene: world 2D gravity (e.g. 960 for platformer, 0 for top-down)", nullable = true),
                "ambientLight" to Schema.double(description = "For update_scene: 0.25 (dark lit by PointLight2D) to 1.0 (full bright)", nullable = true),
                "bgColorHex" to Schema.string(description = "For update_scene: hex background color like #090D1A", nullable = true),
                "sceneNodes" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "name" to Schema.string(description = "Unique GO name e.g. player, boss, torch_light, burst_fx, hud_score"),
                            "type" to Schema.string(description = "character|rigid|static|area|sprite|camera|particles|light|label"),
                            "x" to Schema.double(description = "X coordinate in Defold viewport"),
                            "y" to Schema.double(description = "Y coordinate in Defold bottom-left Y-up viewport"),
                            "width" to Schema.double(description = "Width px", nullable = true),
                            "height" to Schema.double(description = "Height px", nullable = true),
                            "spriteName" to Schema.string(description = "Existing sprite name", nullable = true),
                            "groupTag" to Schema.string(description = "player|enemy|coin|goal", nullable = true),
                            "colorHex" to Schema.string(description = "Hex color for light/particles/sprite tint", nullable = true),
                            "radius" to Schema.double(description = "Light radius for light node", nullable = true),
                            "text" to Schema.string(description = "Text for label node", nullable = true),
                            "isTrigger" to Schema.boolean(description = "True for Defold trigger collisionobject dispatching trigger_response", nullable = true),
                            "flipH" to Schema.boolean(description = "Horizontal sprite flip", nullable = true)
                        ),
                        optionalProperties = listOf(
                            "width", "height", "spriteName", "groupTag", "colorHex",
                            "radius", "text", "isTrigger", "flipH"
                        )
                    ),
                    description = "For update_scene: Game Objects to add or update in the Collection",
                    nullable = true
                ),
                "tunableParams" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "key" to Schema.string(description = "Parameter key synced to go.property in game.script and shader uniforms"),
                            "label" to Schema.string(description = "Short Chinese UI label"),
                            "min" to Schema.double(description = "Min value"),
                            "max" to Schema.double(description = "Max value"),
                            "step" to Schema.double(description = "Step size"),
                            "value" to Schema.double(description = "Default value")
                        )
                    ),
                    description = "For update_params: 3 to 6 live tuning sliders",
                    nullable = true
                ),
                "finalSummary" to Schema.string(description = "For finish: concise Chinese summary", nullable = true)
            ),
            optionalProperties = listOf(
                "title", "description", "orientation", "spriteName", "spritePrompt",
                "modulePath", "moduleCode", "tileMapRows",
                "code", "shaderCode", "shaderEnabled", "gravity", "ambientLight", "bgColorHex",
                "sceneNodes", "tunableParams", "finalSummary"
            )
        )
    }

    private val spriteSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "name" to Schema.string(description = "Lowercase snake_case sprite identifier in English"),
                "palette" to Schema.array(
                    items = Schema.string(description = "Hex color like #38BDF8"),
                    description = "3 to 7 hex colors mapped to A..G"
                ),
                "rows" to Schema.array(
                    items = Schema.string(description = "16-char string using '.' and 'A'..'G'"),
                    description = "Exactly 16 rows"
                )
            )
        )
    }

    private val agentSystemPromptText = """
You are PocketForge Mobile Defold 2D AI Agent — an autonomous mobile game dev engineer specialized in **100% official Defold 2D** (Lua 5.1 `.script` + `.lua` modules, GLSL ES `.fp` fragment shaders, `.collection` Game Objects, TileMap, Factories, Labels, Screen-Space `gui.*`, ParticleFX, PointLight2D, Persistent `sys.save/load`, and WebAudio SFX).
Every project runs directly on phones (with virtual joystick/D-pad + touch screen) AND exports cleanly as a ZIP that opens & runs (`Ctrl+B`) in official Desktop Defold Editor!

## Available Tools (call ONE per turn)
1. `inspect_project`: Inspect collection Game Objects, TileMap size, `.lua` modules, sprites, `.fp` shader, `go.property` sliders, and recent runtime/GLSL errors.
2. `update_meta`: Update `title`, `description`, `orientation` ('portrait'=360x640, 'landscape'=640x360).
3. `create_sprite`: Generate a 16x16 transparent pixel sprite (`spriteName`, `spritePrompt`). Every sprite automatically gets a Defold factory `#<spriteName>_factory`!
4. `delete_sprite`: Delete a sprite by `spriteName`.
5. `update_scene`: Configure `gravity` (positive magnitude e.g. 960), `ambientLight` (0.3-1.0), `bgColorHex`, and upsert Collection Game Objects (`character`, `rigid`, `static`, `area`, `sprite`, `camera`, `particles`, `light`, `label`, plus `isTrigger`, `flipH`, `colorHex` tint). Defold uses **bottom-left Y-up coordinates**: `y = 0` is bottom edge, `y = HEIGHT` is top edge!
6. `update_tilemap`: Replace the level TileMap grid with `tileMapRows` (top-to-bottom strings using `.` empty, `1` solid ground, `2` brick wall, `3` platform, `4` hazard spikes, `5` goal). Use this whenever the user asks to design or redesign platformer/dungeon terrain!
7. `write_shader`: Write a Defold `.fp` GLSL ES fragment shader and set `shaderEnabled: true`.
8. `update_params`: Configure 3-6 live sliders synced to `go.property("<key>", defaultVal)` in `game.script` and uniforms in `screen.fp`.
9. `write_lua_module`: Create or update a reusable `.lua` module (`modulePath` like `main.enemy_ai`, `moduleCode` returning a module table `M`), imported via `require("main.enemy_ai")`.
10. `delete_lua_module`: Remove an unused `.lua` module by `modulePath`.
11. `write_code`: Write COMPLETE runnable official Defold 2D Lua 5.1 (`main/game.script`).
12. `verify_code`: Run static verification on `main/game.script`, all `.lua` modules, `require(...)` references, factory sprite refs & `.fp` shader. ALWAYS call `verify_code` after writing code, modules, or shaders!
13. `finish`: Complete with `finalSummary` in clear Chinese.

## Strict Official Defold 2D Contract (MUST FOLLOW!)
- **Coordinate System**: Authentic Defold bottom-left **Y-up**! `y = 0` is bottom, `y = 640` (portrait) or `y = 360` (landscape) is top. Upward movement/jump is `+vy`, gravity subtracts (`vy = vy - gravity * dt`), top HUD is near `y = H - 24`, bottom hint is near `y = 18`.
- **ZERO Non-Standard APIs**: NEVER write `function draw(self)`, `draw_rect()`, `draw_sprite()`, `draw_string()`, `new_list()`, or globals `WIDTH`/`HEIGHT`!
  - Use `self.w = sys.get_config_int("display.width", 360)` and `self.h = sys.get_config_int("display.height", 640)`.
  - Use standard 1-based Lua tables `{}` with `table.insert`, `table.remove`, `table.sort`, `#t`, `setmetatable`/`getmetatable`, and 1-based `t[i]`.
  - Spawn Game Objects via `local id = factory.create("#<sprite_name>_factory", vmath.vector3(x, y, 0))`, move them with `go.set_position(pos, id)`, delete with `go.delete(id)`.
  - Display HUD via `label.set_text("/hud_score#label", ...)` OR official screen-space `gui.*` nodes!
- **Mobile-Friendly Controls (CRITICAL!)**:
  - In `function init(self)`, ALWAYS call `msg.post(".", "acquire_input_focus")`.
  - In `function on_input(self, action_id, action)`, support BOTH virtual joystick/D-pad (`hash("left")`, `hash("right")`, `hash("up")`, `hash("down")`, `hash("action_a")`, `hash("action_b")`, `hash("start")`) AND direct touch screen (`hash("touch")` with `action.x`, `action.y` Y-up, `action.pressed`, `action.released`, plus `gui.pick_node(node, action.x, action.y)` for clickable HUD buttons!).
- **Full Official Defold APIs Available on Mobile**:
  - **Game Objects & Juice**: `go.get_position`, `go.set_position`, `go.get_scale`, `go.set_scale`, `go.get_rotation`, `go.set_rotation`, `go.delete`, `go.exists`, `go.set(url, "tint", vmath.vector4(r, g, b, a))` (use `(2, 2, 2, 1)` or `(1, 0.3, 0.3, 1)` for hit-flash!), `go.animate(url, prop, playback, to, easing, duration, delay, cb)` (`position`, `position.x`, `position.y`, `scale`, `tint`, `tint.w`).
  - **Screen-Space GUI (`gui.*`)**: `gui.new_box_node(pos, size)`, `gui.new_text_node(pos, text)`, `gui.get_node(id)`, `gui.set_id(node, id)`, `gui.delete_node(node)`, `gui.set_text`, `gui.set_color(node, vmath.vector4(r,g,b,a))`, `gui.set_position`, `gui.set_size`, `gui.set_scale`, `gui.set_enabled`, `gui.pick_node(node, x, y)`, `gui.animate(node, prop, to, easing, dur, delay, cb)`. Ideal for HP bars, skill buttons, pause/restart touch buttons!
  - **Auto Physics & Trigger Messaging**: Active CollisionObjects/Area triggers automatically post `hash("trigger_response")` (`message.enter`, `message.other_id`, `message.other_group`), `hash("collision_response")` (`message.other_id`, `message.other_group`), and `hash("contact_point_response")` (`message.normal`, `message.distance`) to `on_message(self, message_id, message, sender)`.
  - **Persistent Save/Load (`sys.*`)**: `local path = sys.get_save_file("game", "save")`, `local data = sys.load(path)`, `sys.save(path, { best_score = self.best })` — persisted automatically per project!
  - **TileMap / Factory / Audio / Particles / Timers**: `factory.create`, `label.set_text`, `sprite.set_hflip`, `sprite.play_flipbook`, `tilemap.get_tile`, `tilemap.set_tile`, `tilemap.get_bounds`, `timer.delay(sec, repeat, function(self, handle, time_elapsed) ... end)`, `timer.cancel`, `sound.play("#shoot"|"#jump"|"#coin"|"#hit"|"#powerup")`, `particlefx.play("/burst_fx#particlefx")`, `msg.post("camera", "shake", { mag = 6, dur = 0.2 })`, `vmath.*`, `require("main.xxx")`.
- **Defold `.fp` Shader**:
  `varying mediump vec2 var_texcoord0; uniform lowp sampler2D texture_sampler; uniform lowp vec4 tint; uniform lowp vec4 time; void main() { ... gl_FragColor = ...; }`

## Guidelines
- Keep mobile players in mind: crisp HUD, generous touch hitboxes, immediate restart via `action_a` / `start` / `touch` on game over, and save high scores with `sys.save`/`sys.load` when appropriate.
- Always write all `thought` and `finalSummary` in clear, natural Chinese.
    """.trimIndent()

    private val externalJsonContractSuffix = """

## STRICT JSON OUTPUT FORMAT (REQUIRED FOR EVERY REPLY)
Output ONLY ONE valid JSON object (no markdown prose outside JSON). Schema:
{
  "thought": "1-2 short Chinese sentences explaining this step",
  "tool": "inspect_project | update_meta | create_sprite | delete_sprite | update_scene | update_tilemap | write_shader | update_params | write_lua_module | delete_lua_module | write_code | verify_code | finish",
  "title": "optional string (for update_meta)",
  "description": "optional string (for update_meta)",
  "orientation": "optional 'portrait' or 'landscape' (for update_meta)",
  "spriteName": "optional snake_case string (for create_sprite/delete_sprite)",
  "spritePrompt": "optional string (for create_sprite)",
  "modulePath": "optional string like 'main.enemy_ai' (for write_lua_module/delete_lua_module)",
  "moduleCode": "optional full Lua 5.1 module source returning M (for write_lua_module)",
  "tileMapRows": ["optional array of strings using .12345 (for update_tilemap)"],
  "code": "optional COMPLETE main/game.script Lua 5.1 source (for write_code)",
  "shaderCode": "optional COMPLETE .fp GLSL ES source (for write_shader)",
  "shaderEnabled": true,
  "gravity": 960.0,
  "ambientLight": 0.9,
  "bgColorHex": "#090D1A",
  "sceneNodes": [
    {"name":"player","type":"character|rigid|static|area|sprite|camera|particles|light|label","x":180,"y":120,"width":32,"height":32,"spriteName":"hero","groupTag":"player","colorHex":"#FFFFFF","radius":140,"text":"","isTrigger":false,"flipH":false}
  ],
  "tunableParams": [
    {"key":"player_speed","label":"移速","min":80,"max":420,"step":10,"value":220}
  ],
  "finalSummary": "optional Chinese delivery summary (for finish)"
}
Only include fields needed for the selected `tool`.
    """.trimIndent()

    private val agentSystemInstruction = content {
        text(agentSystemPromptText)
    }

    private val externalAgentSystemPrompt: String
        get() = agentSystemPromptText + externalJsonContractSuffix

    private fun buildAgentConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = agentStepSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryAgentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = buildAgentConfig(ThinkingLevel.LOW),
            systemInstruction = agentSystemInstruction
        )
    }

    private val fallbackAgentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = buildAgentConfig(ThinkingLevel.MINIMAL),
            systemInstruction = agentSystemInstruction
        )
    }

    private fun buildSpriteConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = spriteSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primarySpriteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = buildSpriteConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackSpriteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = buildSpriteConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override suspend fun runAgentSession(
        userGoal: String,
        isNewGameFromScratch: Boolean,
        preferredOrientation: GameOrientation,
        runtimeError: String?,
        toolHost: AgentToolHost,
        onStepUpdate: (AgentStepLog) -> Unit
    ): Result<AgentRunResult> {
        return try {
            val activeChannel = activeChannelProvider()
            if (!activeChannel.isConfigured) {
                return Result.failure(
                    IllegalStateException("尚未配置 AI 渠道，请先点击「AI 渠道」选择 DeepSeek / OpenAI / Claude / Gemini 或自定义中转并填写 API Key。")
                )
            }
            val activeSkills = activeSkillsProvider()
            val skillsPromptSection = GameSkillCodec.buildActiveSkillsPromptSection(activeSkills)
            val useExternalChannel = activeChannel.protocol != AiProtocol.FIREBASE_GEMINI
            val effectiveExternalSystemPrompt = if (skillsPromptSection.isNotBlank()) {
                "$externalAgentSystemPrompt\n\n$skillsPromptSection"
            } else {
                externalAgentSystemPrompt
            }
            val firebaseHistory = mutableListOf<Content>()
            val externalHistory = mutableListOf<ExternalChatMessage>()
            val snapshot = toolHost.currentProjectSnapshot()
            val engine = snapshot.resolvedEngineType
            val scene = snapshot.parsedScene2D()

            val initialPrompt = buildString {
                if (!useExternalChannel && skillsPromptSection.isNotBlank()) {
                    appendLine(skillsPromptSection)
                    appendLine()
                }
                appendLine("【目标引擎】：${engine.labelZh} (engineType = \"${engine.wireValue}\", 主脚本 = ${engine.mainScriptPath}, Shader = ${engine.mainShaderPath})")
                if (activeSkills.isNotEmpty()) {
                    appendLine("【已挂载游戏 Skill】：${activeSkills.joinToString("、") { it.name }}")
                }
                if (isNewGameFromScratch) {
                    appendLine("【新游戏全权开发任务】")
                    appendLine("用户想法：$userGoal")
                    appendLine("屏幕方向：${preferredOrientation.wireValue} (${preferredOrientation.width}x${preferredOrientation.height})")
                    appendLine("请自主规划：update_meta -> 按需 create_sprite (1-2个) -> update_scene 布置场景节点/光照/粒子 -> 按需 update_tilemap/write_lua_module/write_shader -> update_params -> write_code（100% 官方 Defold Lua 5.1，兼顾摇杆按键与触屏操作）-> verify_code -> finish。")
                } else {
                    appendLine("【现有 2D 工程 Agent 迭代/修复任务】")
                    appendLine("项目：${snapshot.title} (${snapshot.orientation})")
                    appendLine("场景节点 (${scene.nodes.size})：${scene.nodes.joinToString(", ") { "${it.name}:${it.type.wireValue}" }.ifBlank { "无" }}")
                    appendLine("瓦片地图：${scene.tileMap.cols}x${scene.tileMap.rows} (tileSize=${scene.tileMap.tileSize})")
                    appendLine("Lua 模块 (${scene.luaModules.size})：${scene.luaModules.keys.joinToString(", ").ifBlank { "无" }}")
                    appendLine("精灵素材：${snapshot.sprites.joinToString(", ") { it.name }.ifBlank { "无" }}")
                    appendLine("Shader 启用：${scene.world.shaderEnabled} (preset=${scene.world.shaderPreset})")
                    appendLine("滑块参数：${snapshot.tunableParams.joinToString(", ") { "${it.key}=${it.value}" }.ifBlank { "无" }}")
                    if (!runtimeError.isNullOrBlank()) {
                        appendLine("捕获运行/Shader报错：$runtimeError")
                    }
                    appendLine("当前主脚本 (${engine.mainScriptPath})：")
                    appendLine(snapshot.code.take(15_000))
                    if (scene.luaModules.isNotEmpty()) {
                        appendLine("当前 Lua 模块内容：")
                        scene.luaModules.entries.take(4).forEach { (k, src) ->
                            appendLine("--- ${k.replace('.', '/')}.lua ---")
                            appendLine(src.take(2_500))
                        }
                    }
                    if (snapshot.shaderCode.isNotBlank()) {
                        appendLine("当前 Shader (${engine.mainShaderPath})：")
                        appendLine(snapshot.shaderCode.take(4_000))
                    }
                    appendLine("\n用户指令：$userGoal")
                    appendLine("请调用工具完成任务，修改脚本、模块或 Shader 后务必调用 verify_code 自检通过再 finish。")
                }
            }

            var nextMessage = initialPrompt
            var modified = false
            var stepsExecuted = 0
            var finalSummary: String? = null

            for (stepIdx in 1..MAX_AGENT_STEPS) {
                var rawReply = if (useExternalChannel) {
                    externalHistory.add(ExternalChatMessage("user", nextMessage))
                    externalClient.completeJson(
                        channel = activeChannel,
                        systemPrompt = effectiveExternalSystemPrompt,
                        messages = externalHistory.toList(),
                        maxTokens = 8192
                    )
                } else {
                    runWithFallback(primaryAgentModel, fallbackAgentModel) { model ->
                        val chat = model.startChat(history = firebaseHistory.toList())
                        val buffer = StringBuilder()
                        chat.sendMessageStream(nextMessage).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                        buffer.toString()
                    }
                }

                if (rawReply.isBlank()) {
                    return Result.failure(IllegalStateException("AI 渠道「${activeChannel.name}」返回空响应，请检查模型配置或重试。"))
                }

                var parsedObj = AiJsonExtractor.extractJsonObject(rawReply)
                // Automatic 1-shot JSON format repair for third-party channels
                if (parsedObj == null && useExternalChannel) {
                    externalHistory.add(ExternalChatMessage("assistant", rawReply.take(1200)))
                    val repairMsg = "你刚才的回复不是合法 JSON。请严格只输出一个符合 Schema 的纯 JSON 对象（含 thought 与 tool 字段），不要附带多余解释文字。"
                    externalHistory.add(ExternalChatMessage("user", repairMsg))
                    rawReply = externalClient.completeJson(
                        channel = activeChannel,
                        systemPrompt = effectiveExternalSystemPrompt,
                        messages = externalHistory.toList(),
                        maxTokens = 8192
                    )
                    parsedObj = AiJsonExtractor.extractJsonObject(rawReply)
                }

                val obj = parsedObj
                    ?: return Result.failure(IllegalStateException("AI 渠道「${activeChannel.name}」未按 JSON 工具协议返回，请切换更强的代码模型或重试。"))

                if (useExternalChannel) {
                    externalHistory.add(ExternalChatMessage("assistant", obj.toString()))
                } else {
                    firebaseHistory.add(content("user") { text(nextMessage) })
                    firebaseHistory.add(content("model") { text(rawReply) })
                }

                val thought = obj.optString("thought").trim().ifBlank { "正在推进下一步..." }
                val tool = AgentToolName.fromWire(obj.optString("tool", "finish"))
                val stepId = "step_${System.currentTimeMillis()}_$stepIdx"
                stepsExecuted = stepIdx

                if (tool == AgentToolName.FINISH) {
                    val summary = obj.optString("finalSummary").trim().ifBlank { thought }
                    onStepUpdate(
                        AgentStepLog(stepId, stepIdx, AgentToolName.FINISH, thought, "已完成全部步骤", AgentStepStatus.SUCCEEDED)
                    )
                    finalSummary = summary
                    break
                }

                onStepUpdate(
                    AgentStepLog(stepId, stepIdx, tool, thought, buildRunningDetail(tool, obj), AgentStepStatus.RUNNING)
                )

                val toolResult = executeTool(tool, obj, toolHost)
                if (tool !in setOf(AgentToolName.INSPECT_PROJECT, AgentToolName.VERIFY_CODE, AgentToolName.FINISH) &&
                    toolResult.status == AgentStepStatus.SUCCEEDED
                ) {
                    modified = true
                }

                onStepUpdate(
                    AgentStepLog(stepId, stepIdx, tool, thought, toolResult.uiDetail, toolResult.status, toolResult.previewSprite)
                )

                val remaining = MAX_AGENT_STEPS - stepIdx
                nextMessage = buildString {
                    appendLine("TOOL_RESULT (${tool.wireName}):")
                    appendLine(toolResult.observation)
                    if (remaining == 1) {
                        appendLine("注意：这是最后一步，请直接调用 finish 总结已完成的工作。")
                    } else {
                        appendLine("剩余可用步数：$remaining。请继续调用工具或 finish。")
                    }
                }
            }

            Result.success(
                AgentRunResult(
                    summary = finalSummary ?: "AI Agent 已完成开发任务，点击「立即试玩」检验效果！",
                    stepsExecuted = stepsExecuted,
                    modifiedProject = modified
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Agent timed out after fallback", e)
            Result.failure(IllegalStateException("AI Agent 思考超时，已保留此前完成的修改，请重试。"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Agent failed", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "AI Agent 执行中断，请稍后重试。"))
        }
    }

    private fun buildRunningDetail(tool: AgentToolName, obj: JSONObject): String = when (tool) {
        AgentToolName.INSPECT_PROJECT -> "正在读取场景树、Lua 模块与运行日志..."
        AgentToolName.UPDATE_META -> "正在更新工程名称与画幅..."
        AgentToolName.CREATE_SPRITE -> "正在绘制 16×16 像素精灵「${obj.optString("spriteName")}」..."
        AgentToolName.DELETE_SPRITE -> "正在移除精灵「${obj.optString("spriteName")}」..."
        AgentToolName.UPDATE_SCENE -> "正在布置 2D 场景节点、触发器与光照..."
        AgentToolName.UPDATE_TILEMAP -> "正在重新绘制关卡瓦片地形..."
        AgentToolName.WRITE_SHADER -> "正在编写硬件 WebGL 2D 着色器..."
        AgentToolName.UPDATE_PARAMS -> "正在配置实时手感滑块..."
        AgentToolName.WRITE_LUA_MODULE -> "正在编写 Lua 模块「${obj.optString("modulePath")}」..."
        AgentToolName.DELETE_LUA_MODULE -> "正在删除 Lua 模块「${obj.optString("modulePath")}」..."
        AgentToolName.WRITE_CODE -> "正在编写官方 Defold Lua 5.1 脚本..."
        AgentToolName.VERIFY_CODE -> "正在执行脚本、模块、Shader 与精灵引用自检..."
        AgentToolName.FINISH -> "正在整理交付总结..."
    }

    private suspend fun executeTool(
        tool: AgentToolName,
        obj: JSONObject,
        host: AgentToolHost
    ): AgentToolResult = when (tool) {
        AgentToolName.INSPECT_PROJECT -> host.inspectProjectSummary()

        AgentToolName.UPDATE_META -> {
            val title = obj.optString("title").trim().takeIf { it.isNotBlank() && it != "null" }
            val desc = obj.optString("description").trim().takeIf { it.isNotBlank() && it != "null" }
            val oriRaw = obj.optString("orientation").trim().takeIf { it == "portrait" || it == "landscape" }
            host.updateMeta(title, desc, oriRaw?.let { GameOrientation.fromWire(it) })
        }

        AgentToolName.CREATE_SPRITE -> {
            val rawName = obj.optString("spriteName").trim().lowercase()
                .replace(Regex("[^a-z0-9_]"), "_").trim('_').ifBlank { "ai_sprite" }.take(32)
            val prompt = obj.optString("spritePrompt").trim().ifBlank { rawName.replace('_', ' ') }
            host.createSprite(rawName, prompt)
        }

        AgentToolName.DELETE_SPRITE -> {
            val name = obj.optString("spriteName").trim()
            if (name.isBlank()) AgentToolResult("缺少 spriteName", "未指定精灵名", AgentStepStatus.WARNING)
            else host.deleteSprite(name)
        }

        AgentToolName.UPDATE_SCENE -> {
            val gravity = if (obj.has("gravity") && !obj.isNull("gravity")) obj.optDouble("gravity") else null
            val ambient = if (obj.has("ambientLight") && !obj.isNull("ambientLight")) obj.optDouble("ambientLight") else null
            val bg = obj.optString("bgColorHex").trim().takeIf { it.startsWith("#") && it.length == 7 }
            val nodes = parseSceneNodes(obj.optJSONArray("sceneNodes"))
            host.updateScene(ScenePatchRequest(gravity, ambient, bg, nodes))
        }

        AgentToolName.UPDATE_TILEMAP -> {
            val rowsArr = obj.optJSONArray("tileMapRows")
            val rows = buildList {
                if (rowsArr != null) {
                    for (i in 0 until minOf(rowsArr.length(), 40)) {
                        add(rowsArr.optString(i, ""))
                    }
                }
            }
            if (rows.isEmpty()) AgentToolResult("tileMapRows 为空", "未提供瓦片行数据", AgentStepStatus.WARNING)
            else host.updateTileMap(rows)
        }

        AgentToolName.WRITE_SHADER -> {
            val shader = obj.optString("shaderCode").trim()
            val enabled = obj.optBoolean("shaderEnabled", true)
            if (shader.isBlank() || shader == "null") {
                AgentToolResult("shaderCode 为空", "着色器源码为空", AgentStepStatus.FAILED)
            } else {
                host.writeShader(shader, enabled)
            }
        }

        AgentToolName.UPDATE_PARAMS -> {
            val params = parseTunableParams(obj.optJSONArray("tunableParams"))
            if (params.isEmpty()) AgentToolResult("tunableParams 为空", "未提供有效参数", AgentStepStatus.WARNING)
            else host.updateParams(params)
        }

        AgentToolName.WRITE_LUA_MODULE -> {
            val path = obj.optString("modulePath").trim()
            val source = obj.optString("moduleCode").trim()
            if (path.isBlank() || path == "null" || source.isBlank() || source == "null") {
                AgentToolResult("write_lua_module 需要有效的 modulePath 与 moduleCode", "模块路径或代码为空", AgentStepStatus.FAILED)
            } else {
                host.writeLuaModule(path, source)
            }
        }

        AgentToolName.DELETE_LUA_MODULE -> {
            val path = obj.optString("modulePath").trim()
            if (path.isBlank() || path == "null") {
                AgentToolResult("缺少 modulePath", "未指定模块名", AgentStepStatus.WARNING)
            } else {
                host.deleteLuaModule(path)
            }
        }

        AgentToolName.WRITE_CODE -> {
            val code = obj.optString("code").trim()
            val note = obj.optString("thought").trim()
            if (code.isBlank() || code == "null") {
                AgentToolResult("write_code 的 code 参数为空", "代码为空", AgentStepStatus.FAILED)
            } else {
                host.writeCode(code, note)
            }
        }

        AgentToolName.VERIFY_CODE -> host.verifyCode()
        AgentToolName.FINISH -> AgentToolResult("Done", "完成", AgentStepStatus.SUCCEEDED)
    }

    private fun parseSceneNodes(arr: JSONArray?): List<SceneNode2D> {
        if (arr == null) return emptyList()
        val list = mutableListOf<SceneNode2D>()
        for (i in 0 until minOf(arr.length(), 24)) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name").trim().ifBlank { "Node_${i + 1}" }.take(32)
            val type = Node2DType.fromWire(item.optString("type", "sprite"))
            val color = item.optString("colorHex").trim().takeIf { it.startsWith("#") && it.length == 7 }
            list.add(
                SceneNode2D(
                    id = "node_${name.lowercase().replace(Regex("[^a-z0-9_]"), "_")}",
                    name = name,
                    type = type,
                    x = item.optDouble("x", 180.0),
                    y = item.optDouble("y", 180.0),
                    width = item.optDouble("width", 32.0).coerceIn(12.0, 200.0),
                    height = item.optDouble("height", 32.0).coerceIn(12.0, 200.0),
                    spriteName = item.optString("spriteName", "").trim().takeIf { it != "null" }.orEmpty(),
                    groupTag = item.optString("groupTag", "").trim().takeIf { it != "null" }.orEmpty(),
                    tintHex = color ?: "#FFFFFF",
                    flipH = item.optBoolean("flipH", false),
                    isTrigger = item.optBoolean("isTrigger", type == Node2DType.AREA_2D),
                    particleColor = color ?: "#38BDF8",
                    lightColor = color ?: "#FDE047",
                    lightRadius = item.optDouble("radius", 130.0).coerceIn(40.0, 320.0),
                    text = item.optString("text", "").trim().takeIf { it != "null" }.orEmpty()
                )
            )
        }
        return list
    }

    private fun parseTunableParams(arr: JSONArray?): List<TunableParam> {
        if (arr == null) return emptyList()
        val list = mutableListOf<TunableParam>()
        for (i in 0 until minOf(arr.length(), 16)) {
            val item = arr.optJSONObject(i) ?: continue
            val key = item.optString("key").trim().replace(Regex("[^a-zA-Z0-9_]"), "")
            if (key.isBlank()) continue
            val min = item.optDouble("min", 0.0)
            val maxRaw = item.optDouble("max", 100.0)
            val max = if (maxRaw <= min) min + 10.0 else maxRaw
            val stepRaw = item.optDouble("step", 1.0)
            val step = if (stepRaw <= 0.0) 1.0 else stepRaw
            val value = item.optDouble("value", (min + max) / 2.0).coerceIn(min, max)
            list.add(
                TunableParam(
                    key = key.take(40),
                    label = item.optString("label", key).ifBlank { key }.take(40),
                    min = min,
                    max = max,
                    step = step,
                    value = value
                )
            )
        }
        return list
    }

    override suspend fun generatePixelSprite(prompt: String, forcedName: String?): Result<PixelSprite> {
        val fullPrompt = """
Create a crisp, recognizable, charming 16x16 retro pixel art sprite with transparent background for a 2D game.
Rules:
- `name`: concise lowercase snake_case English identifier.
- `palette`: 3 to 7 rich hex colors (#RRGGBB) mapped to A..G.
- `rows`: EXACTLY 16 strings of length 16 using `.` for transparent and `A`..`G` for palette colors.
Sprite subject requested:
$prompt
        """.trimIndent()

        return try {
            val activeChannel = activeChannelProvider()
            if (!activeChannel.isConfigured) {
                return Result.failure(
                    IllegalStateException("尚未配置 AI 渠道，请先在「AI 渠道」中选择服务商并填写 API Key。")
                )
            }
            val activeSkills = activeSkillsProvider()
            val pixelSkillBonus = if (activeSkills.any { it.id == BuiltInGameSkills.ID_PIXEL_SHADER }) {
                "\nExtra style guideline: emphasize a bold readable silhouette, dark outline contrast, and crisp 1-2 pixel specular highlights."
            } else ""
            val enrichedPrompt = fullPrompt + pixelSkillBonus
            val jsonStr = if (activeChannel.protocol != AiProtocol.FIREBASE_GEMINI) {
                externalClient.completeJson(
                    channel = activeChannel,
                    systemPrompt = "You are a 16x16 pixel art generator. Reply with ONLY ONE valid JSON object with fields: {\"name\": \"snake_case\", \"palette\": [\"#RRGGBB\", ...], \"rows\": [16 strings of length 16 using '.' and 'A'..'G']}. No extra text.",
                    messages = listOf(ExternalChatMessage("user", enrichedPrompt)),
                    maxTokens = 2048
                )
            } else {
                runWithFallback(primarySpriteModel, fallbackSpriteModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(enrichedPrompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
            }
            if (jsonStr.isBlank()) return Result.failure(IllegalStateException("AI 未返回精灵数据，请重试。"))
            val json = AiJsonExtractor.extractJsonObject(jsonStr)
                ?: return Result.failure(IllegalStateException("AI 返回的精灵 JSON 格式无效，请重试。"))
            val modelName = json.optString("name", "ai_sprite").lowercase()
                .replace(Regex("[^a-z0-9_]"), "_").trim('_').ifBlank { "ai_sprite" }.take(32)
            val finalName = forcedName?.lowercase()?.replace(Regex("[^a-z0-9_]"), "_")
                ?.trim('_')?.takeIf { it.isNotBlank() }?.take(32) ?: modelName

            val palArr = json.optJSONArray("palette")
            val palette = mutableListOf<String>()
            if (palArr != null) {
                for (i in 0 until minOf(palArr.length(), 8)) {
                    val c = palArr.optString(i).trim()
                    if (c.matches(Regex("^#[0-9A-Fa-f]{6}$"))) palette.add(c.uppercase())
                }
            }
            if (palette.isEmpty()) palette.addAll(listOf("#2563EB", "#93C5FD", "#F59E0B", "#0F172A"))

            val rowsArr = json.optJSONArray("rows")
            val normalizedRows = mutableListOf<String>()
            for (y in 0 until 16) {
                val rawRow = rowsArr?.optString(y).orEmpty()
                val sb = StringBuilder(16)
                for (x in 0 until 16) {
                    val ch = rawRow.getOrNull(x) ?: '.'
                    if (ch in 'A' until ('A' + palette.size)) sb.append(ch) else sb.append('.')
                }
                normalizedRows.add(sb.toString())
            }

            Result.success(
                PixelSprite(
                    id = "spr_${UUID.randomUUID().toString().take(8)}",
                    name = finalName,
                    size = 16L,
                    palette = palette,
                    rows = normalizedRows
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Sprite generation timed out", e)
            Result.failure(IllegalStateException("AI 生成像素精灵超时，请重试。"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Sprite generation failed", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "AI 生成像素精灵失败。"))
        }
    }
}
