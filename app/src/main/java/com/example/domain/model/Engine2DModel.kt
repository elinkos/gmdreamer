package com.example.domain.model

enum class EngineType(
    val wireValue: String,
    val labelZh: String,
    val shortBadge: String,
    val scriptExt: String,
    val shaderExt: String,
    val mainScriptPath: String,
    val mainShaderPath: String
) {
    GODOT_2D(
        wireValue = "godot4",
        labelZh = "Godot 4 2D",
        shortBadge = "Godot 4",
        scriptExt = "gd",
        shaderExt = "gdshader",
        mainScriptPath = "scripts/main.gd",
        mainShaderPath = "shaders/screen.gdshader"
    ),
    DEFOLD_2D(
        wireValue = "defold",
        labelZh = "Defold 2D",
        shortBadge = "Defold",
        scriptExt = "script",
        shaderExt = "fp",
        mainScriptPath = "main/game.script",
        mainShaderPath = "materials/screen.fp"
    ),
    HTML5_JS(
        wireValue = "html5",
        labelZh = "2D 引擎 (JS)",
        shortBadge = "2D JS",
        scriptExt = "js",
        shaderExt = "glsl",
        mainScriptPath = "game.js",
        mainShaderPath = "shaders/screen.glsl"
    );

    companion object {
        fun fromWire(raw: String?): EngineType =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: HTML5_JS
    }
}

enum class Node2DType(
    val wireValue: String,
    val godotClass: String,
    val defoldComponent: String,
    val labelZh: String
) {
    CHARACTER_BODY_2D("character", "CharacterBody2D", "go (character)", "角色刚体"),
    RIGID_BODY_2D("rigid", "RigidBody2D", "collisionobject (dynamic)", "物理刚体"),
    STATIC_BODY_2D("static", "StaticBody2D", "collisionobject (static)", "静态碰撞体"),
    AREA_2D("area", "Area2D", "collisionobject (trigger)", "触发区域"),
    SPRITE_2D("sprite", "Sprite2D", "sprite", "2D 精灵"),
    CAMERA_2D("camera", "Camera2D", "camera", "2D 摄像机"),
    PARTICLES_2D("particles", "CPUParticles2D", "particlefx", "粒子发射器"),
    POINT_LIGHT_2D("light", "PointLight2D", "light2d", "2D 点光源"),
    LABEL_UI("label", "Label", "label", "文本标签"),
    NODE_2D("node", "Node2D", "go", "空节点");

    companion object {
        fun fromWire(raw: String?): Node2DType =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: SPRITE_2D
    }
}

data class SceneNode2D(
    val id: String,
    val name: String,
    val type: Node2DType = Node2DType.SPRITE_2D,
    val parentId: String = "root",
    val x: Double = 180.0,
    val y: Double = 180.0,
    val width: Double = 32.0,
    val height: Double = 32.0,
    val rotationDeg: Double = 0.0,
    val scaleX: Double = 1.0,
    val scaleY: Double = 1.0,
    val zIndex: Int = 0,
    val visible: Boolean = true,
    val spriteName: String = "",
    val animName: String = "",
    val tintHex: String = "#FFFFFF",
    val alpha: Double = 1.0,
    val flipH: Boolean = false,
    val groupTag: String = "",
    val gravityScale: Double = 1.0,
    val bounce: Double = 0.1,
    val isTrigger: Boolean = false,
    // Particle properties
    val particleColor: String = "#38BDF8",
    val particleRate: Double = 14.0,
    val particleSpeed: Double = 70.0,
    val particleLife: Double = 0.7,
    val particleSize: Double = 4.0,
    // Light properties
    val lightColor: String = "#FDE047",
    val lightRadius: Double = 130.0,
    val lightIntensity: Double = 0.85,
    // Camera properties
    val cameraZoom: Double = 1.0,
    val followTarget: String = "Player",
    // Label properties
    val text: String = ""
)

data class TileDef(
    val symbol: Char,
    val name: String,
    val colorHex: String,
    val borderHex: String = "#0F172A",
    val solid: Boolean = true,
    val hazard: Boolean = false
)

data class TileMap2D(
    val tileSize: Int = 24,
    val cols: Int = 15,
    val rows: Int = 15,
    val palette: List<TileDef> = defaultTilePalette(),
    val grid: List<String> = emptyList()
) {
    fun tileAt(col: Int, row: Int): Char {
        if (row !in grid.indices) return '.'
        val line = grid[row]
        return if (col in line.indices) line[col] else '.'
    }

    fun withTile(col: Int, row: Int, symbol: Char): TileMap2D {
        if (col !in 0 until cols || row !in 0 until rows) return this
        val normalized = (0 until rows).map { r ->
            val raw = grid.getOrNull(r).orEmpty()
            if (raw.length >= cols) raw.substring(0, cols)
            else raw.padEnd(cols, '.')
        }.toMutableList()
        val chars = normalized[row].toCharArray()
        chars[col] = symbol
        normalized[row] = String(chars)
        return copy(grid = normalized)
    }

    companion object {
        fun defaultTilePalette(): List<TileDef> = listOf(
            TileDef('1', "金属地砖", "#334155", "#64748B", solid = true, hazard = false),
            TileDef('2', "霓虹能量墙", "#1D4ED8", "#38BDF8", solid = true, hazard = false),
            TileDef('3', "草地平台", "#15803D", "#4ADE80", solid = true, hazard = false),
            TileDef('4', "尖刺陷阱", "#BE123C", "#FB7185", solid = false, hazard = true),
            TileDef('5', "发光砖块", "#7C3AED", "#C4B5FD", solid = true, hazard = false),
            TileDef('6', "加速跳板", "#D97706", "#FDE047", solid = true, hazard = false)
        )

        fun empty(cols: Int, rows: Int, tileSize: Int = 24): TileMap2D = TileMap2D(
            tileSize = tileSize,
            cols = cols,
            rows = rows,
            palette = defaultTilePalette(),
            grid = List(rows) { ".".repeat(cols) }
        )
    }
}

data class SpriteAnimation2D(
    val id: String,
    val name: String,
    val frames: List<String>,
    val fps: Double = 6.0,
    val loop: Boolean = true
)

data class SynthSound2D(
    val id: String,
    val name: String,
    val waveform: String = "square", // square, sawtooth, triangle, sine
    val freqStart: Double = 520.0,
    val freqEnd: Double = 240.0,
    val duration: Double = 0.12,
    val volume: Double = 0.25
) {
    companion object {
        fun defaultBank(): List<SynthSound2D> = listOf(
            SynthSound2D("sfx_jump", "jump", "square", 320.0, 680.0, 0.11, 0.22),
            SynthSound2D("sfx_shoot", "shoot", "sawtooth", 760.0, 220.0, 0.08, 0.20),
            SynthSound2D("sfx_coin", "coin", "triangle", 740.0, 1180.0, 0.10, 0.25),
            SynthSound2D("sfx_hit", "hit", "sawtooth", 190.0, 75.0, 0.16, 0.28),
            SynthSound2D("sfx_power", "powerup", "sine", 420.0, 960.0, 0.22, 0.24)
        )
    }
}

data class World2DSettings(
    val gravity: Double = 0.0,
    val bgColorHex: String = "#090D1A",
    val ambientLight: Double = 1.0,
    val shaderEnabled: Boolean = false,
    val shaderPreset: String = "none",
    val showPhysicsDebug: Boolean = false
)

data class Scene2DData(
    val world: World2DSettings = World2DSettings(),
    val nodes: List<SceneNode2D> = emptyList(),
    val tileMap: TileMap2D = TileMap2D.empty(15, 15, 24),
    val animations: List<SpriteAnimation2D> = emptyList(),
    val sounds: List<SynthSound2D> = SynthSound2D.defaultBank(),
    val luaModules: Map<String, String> = emptyMap()
)

/**
 * Pure-Kotlin JSON codec & official Defold Protobuf-text serializer
 * (`.collection`, `game.project`, `.atlas`, `.tilemap`, `.tilesource`, `.input_binding`, `.go`, `.material`, `.vp`)
 * plus legacy Godot 4 read-only compatibility.
 */
object Scene2DCodec {

    fun defaultSceneFor(orientation: GameOrientation): Scene2DData {
        val tileSize = 24
        val cols = (orientation.width / tileSize).coerceIn(10, 32)
        val rows = (orientation.height / tileSize).coerceIn(10, 32)
        return Scene2DData(
            world = World2DSettings(),
            nodes = emptyList(),
            tileMap = TileMap2D.empty(cols, rows, tileSize),
            animations = emptyList(),
            sounds = SynthSound2D.defaultBank(),
            luaModules = emptyMap()
        )
    }

    fun toJson(scene: Scene2DData): String = buildString(2048) {
        append("{")
        append("\"world\":{")
        append("\"gravity\":").append(fmtNum(scene.world.gravity)).append(',')
        append("\"bgColorHex\":\"").append(esc(scene.world.bgColorHex)).append("\",")
        append("\"ambientLight\":").append(fmtNum(scene.world.ambientLight)).append(',')
        append("\"shaderEnabled\":").append(scene.world.shaderEnabled).append(',')
        append("\"shaderPreset\":\"").append(esc(scene.world.shaderPreset)).append("\",")
        append("\"showPhysicsDebug\":").append(scene.world.showPhysicsDebug)
        append("},\"nodes\":[")
        scene.nodes.forEachIndexed { idx, n ->
            if (idx > 0) append(',')
            append('{')
            append("\"id\":\"").append(esc(n.id)).append("\",")
            append("\"name\":\"").append(esc(n.name)).append("\",")
            append("\"type\":\"").append(esc(n.type.wireValue)).append("\",")
            append("\"parentId\":\"").append(esc(n.parentId)).append("\",")
            append("\"x\":").append(fmtNum(n.x)).append(',')
            append("\"y\":").append(fmtNum(n.y)).append(',')
            append("\"width\":").append(fmtNum(n.width)).append(',')
            append("\"height\":").append(fmtNum(n.height)).append(',')
            append("\"rotationDeg\":").append(fmtNum(n.rotationDeg)).append(',')
            append("\"scaleX\":").append(fmtNum(n.scaleX)).append(',')
            append("\"scaleY\":").append(fmtNum(n.scaleY)).append(',')
            append("\"zIndex\":").append(n.zIndex).append(',')
            append("\"visible\":").append(n.visible).append(',')
            append("\"spriteName\":\"").append(esc(n.spriteName)).append("\",")
            append("\"animName\":\"").append(esc(n.animName)).append("\",")
            append("\"tintHex\":\"").append(esc(n.tintHex)).append("\",")
            append("\"alpha\":").append(fmtNum(n.alpha)).append(',')
            append("\"flipH\":").append(n.flipH).append(',')
            append("\"groupTag\":\"").append(esc(n.groupTag)).append("\",")
            append("\"gravityScale\":").append(fmtNum(n.gravityScale)).append(',')
            append("\"bounce\":").append(fmtNum(n.bounce)).append(',')
            append("\"isTrigger\":").append(n.isTrigger).append(',')
            append("\"particleColor\":\"").append(esc(n.particleColor)).append("\",")
            append("\"particleRate\":").append(fmtNum(n.particleRate)).append(',')
            append("\"particleSpeed\":").append(fmtNum(n.particleSpeed)).append(',')
            append("\"particleLife\":").append(fmtNum(n.particleLife)).append(',')
            append("\"particleSize\":").append(fmtNum(n.particleSize)).append(',')
            append("\"lightColor\":\"").append(esc(n.lightColor)).append("\",")
            append("\"lightRadius\":").append(fmtNum(n.lightRadius)).append(',')
            append("\"lightIntensity\":").append(fmtNum(n.lightIntensity)).append(',')
            append("\"cameraZoom\":").append(fmtNum(n.cameraZoom)).append(',')
            append("\"followTarget\":\"").append(esc(n.followTarget)).append("\",")
            append("\"text\":\"").append(esc(n.text)).append("\"")
            append('}')
        }
        append("],\"tileMap\":{")
        append("\"tileSize\":").append(scene.tileMap.tileSize).append(',')
        append("\"cols\":").append(scene.tileMap.cols).append(',')
        append("\"rows\":").append(scene.tileMap.rows).append(',')
        append("\"palette\":[")
        scene.tileMap.palette.forEachIndexed { idx, t ->
            if (idx > 0) append(',')
            append('{')
            append("\"symbol\":\"").append(esc(t.symbol.toString())).append("\",")
            append("\"name\":\"").append(esc(t.name)).append("\",")
            append("\"colorHex\":\"").append(esc(t.colorHex)).append("\",")
            append("\"borderHex\":\"").append(esc(t.borderHex)).append("\",")
            append("\"solid\":").append(t.solid).append(',')
            append("\"hazard\":").append(t.hazard)
            append('}')
        }
        append("],\"grid\":[")
        scene.tileMap.grid.forEachIndexed { idx, row ->
            if (idx > 0) append(',')
            append('"').append(esc(row)).append('"')
        }
        append("]},\"animations\":[")
        scene.animations.forEachIndexed { idx, a ->
            if (idx > 0) append(',')
            append('{')
            append("\"id\":\"").append(esc(a.id)).append("\",")
            append("\"name\":\"").append(esc(a.name)).append("\",")
            append("\"fps\":").append(fmtNum(a.fps)).append(',')
            append("\"loop\":").append(a.loop).append(',')
            append("\"frames\":[")
            a.frames.forEachIndexed { fIdx, frame ->
                if (fIdx > 0) append(',')
                append('"').append(esc(frame)).append('"')
            }
            append("]}")
        }
        append("],\"sounds\":[")
        scene.sounds.forEachIndexed { idx, s ->
            if (idx > 0) append(',')
            append('{')
            append("\"id\":\"").append(esc(s.id)).append("\",")
            append("\"name\":\"").append(esc(s.name)).append("\",")
            append("\"waveform\":\"").append(esc(s.waveform)).append("\",")
            append("\"freqStart\":").append(fmtNum(s.freqStart)).append(',')
            append("\"freqEnd\":").append(fmtNum(s.freqEnd)).append(',')
            append("\"duration\":").append(fmtNum(s.duration)).append(',')
            append("\"volume\":").append(fmtNum(s.volume))
            append('}')
        }
        append("],\"luaModules\":{")
        scene.luaModules.entries.forEachIndexed { idx, (modPath, modSrc) ->
            if (idx > 0) append(',')
            append('"').append(esc(modPath)).append("\":\"").append(esc(modSrc)).append('"')
        }
        append("}}")
    }

    @Suppress("UNCHECKED_CAST")
    fun fromJson(raw: String?, orientation: GameOrientation = GameOrientation.PORTRAIT): Scene2DData {
        if (raw.isNullOrBlank()) return defaultSceneFor(orientation)
        return try {
            val root = MiniJsonParser(raw).parseValue() as? Map<String, Any?> ?: return defaultSceneFor(orientation)
            val wMap = root["world"] as? Map<String, Any?> ?: emptyMap()
            val world = World2DSettings(
                gravity = num(wMap["gravity"], 0.0),
                bgColorHex = str(wMap["bgColorHex"], "#090D1A"),
                ambientLight = num(wMap["ambientLight"], 1.0).coerceIn(0.05, 1.0),
                shaderEnabled = bool(wMap["shaderEnabled"], false),
                shaderPreset = str(wMap["shaderPreset"], "none"),
                showPhysicsDebug = bool(wMap["showPhysicsDebug"], false)
            )
            val rawNodes = root["nodes"] as? List<Any?> ?: emptyList()
            val nodes = rawNodes.mapIndexedNotNull { idx, item ->
                val m = item as? Map<String, Any?> ?: return@mapIndexedNotNull null
                SceneNode2D(
                    id = str(m["id"], "node_$idx"),
                    name = str(m["name"], "Node_$idx"),
                    type = Node2DType.fromWire(str(m["type"], "sprite")),
                    parentId = str(m["parentId"], "root"),
                    x = num(m["x"], 180.0),
                    y = num(m["y"], 180.0),
                    width = num(m["width"], 32.0).coerceIn(8.0, 512.0),
                    height = num(m["height"], 32.0).coerceIn(8.0, 512.0),
                    rotationDeg = num(m["rotationDeg"], 0.0),
                    scaleX = num(m["scaleX"], 1.0),
                    scaleY = num(m["scaleY"], 1.0),
                    zIndex = num(m["zIndex"], 0.0).toInt(),
                    visible = bool(m["visible"], true),
                    spriteName = str(m["spriteName"], ""),
                    animName = str(m["animName"], ""),
                    tintHex = str(m["tintHex"], "#FFFFFF"),
                    alpha = num(m["alpha"], 1.0).coerceIn(0.0, 1.0),
                    flipH = bool(m["flipH"], false),
                    groupTag = str(m["groupTag"], ""),
                    gravityScale = num(m["gravityScale"], 1.0),
                    bounce = num(m["bounce"], 0.1),
                    isTrigger = bool(m["isTrigger"], false),
                    particleColor = str(m["particleColor"], "#38BDF8"),
                    particleRate = num(m["particleRate"], 14.0),
                    particleSpeed = num(m["particleSpeed"], 70.0),
                    particleLife = num(m["particleLife"], 0.7),
                    particleSize = num(m["particleSize"], 4.0),
                    lightColor = str(m["lightColor"], "#FDE047"),
                    lightRadius = num(m["lightRadius"], 130.0),
                    lightIntensity = num(m["lightIntensity"], 0.85),
                    cameraZoom = num(m["cameraZoom"], 1.0),
                    followTarget = str(m["followTarget"], "Player"),
                    text = str(m["text"], "")
                )
            }
            val tmMap = root["tileMap"] as? Map<String, Any?>
            val defaultTm = defaultSceneFor(orientation).tileMap
            val tileMap = if (tmMap != null) {
                val palList = (tmMap["palette"] as? List<Any?>)?.mapNotNull { p ->
                    val pm = p as? Map<String, Any?> ?: return@mapNotNull null
                    val sym = str(pm["symbol"], "1").firstOrNull() ?: '1'
                    TileDef(
                        symbol = sym,
                        name = str(pm["name"], "砖块"),
                        colorHex = str(pm["colorHex"], "#334155"),
                        borderHex = str(pm["borderHex"], "#64748B"),
                        solid = bool(pm["solid"], true),
                        hazard = bool(pm["hazard"], false)
                    )
                }.orEmpty().ifEmpty { TileMap2D.defaultTilePalette() }
                val cols = num(tmMap["cols"], defaultTm.cols.toDouble()).toInt().coerceIn(6, 48)
                val rows = num(tmMap["rows"], defaultTm.rows.toDouble()).toInt().coerceIn(6, 48)
                val tileSize = num(tmMap["tileSize"], 24.0).toInt().coerceIn(12, 64)
                val grid = (tmMap["grid"] as? List<Any?>)?.map { it?.toString().orEmpty() }
                    ?.takeIf { it.isNotEmpty() }
                    ?: List(rows) { ".".repeat(cols) }
                TileMap2D(tileSize = tileSize, cols = cols, rows = rows, palette = palList, grid = grid)
            } else {
                defaultTm
            }

            val anims = (root["animations"] as? List<Any?>)?.mapIndexedNotNull { idx, item ->
                val am = item as? Map<String, Any?> ?: return@mapIndexedNotNull null
                val frames = (am["frames"] as? List<Any?>)?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }.orEmpty()
                SpriteAnimation2D(
                    id = str(am["id"], "anim_$idx"),
                    name = str(am["name"], "anim_$idx"),
                    frames = frames,
                    fps = num(am["fps"], 6.0).coerceIn(1.0, 30.0),
                    loop = bool(am["loop"], true)
                )
            }.orEmpty()

            val sounds = (root["sounds"] as? List<Any?>)?.mapIndexedNotNull { idx, item ->
                val sm = item as? Map<String, Any?> ?: return@mapIndexedNotNull null
                SynthSound2D(
                    id = str(sm["id"], "sfx_$idx"),
                    name = str(sm["name"], "sfx_$idx"),
                    waveform = str(sm["waveform"], "square"),
                    freqStart = num(sm["freqStart"], 440.0),
                    freqEnd = num(sm["freqEnd"], 220.0),
                    duration = num(sm["duration"], 0.1),
                    volume = num(sm["volume"], 0.22)
                )
            }.orEmpty().ifEmpty { SynthSound2D.defaultBank() }

            val luaModules = (root["luaModules"] as? Map<String, Any?>)
                ?.entries
                ?.associate { (k, v) -> k to (v?.toString().orEmpty()) }
                ?: emptyMap()

            Scene2DData(
                world = world,
                nodes = nodes,
                tileMap = tileMap,
                animations = anims,
                sounds = sounds,
                luaModules = luaModules
            )
        } catch (_: Exception) {
            defaultSceneFor(orientation)
        }
    }

    fun generateGodotTscn(project: GameProject, scene: Scene2DData): String = buildString {
        val hasShader = project.shaderCode.isNotBlank()
        var extId = 1
        appendLine("[gd_scene load_steps=${if (hasShader) 4 else 3} format=3]")
        appendLine()
        appendLine("[ext_resource type=\"Script\" path=\"res://scripts/main.gd\" id=\"${extId++}_main\"]")
        if (hasShader) {
            appendLine("[ext_resource type=\"Shader\" path=\"res://shaders/screen.gdshader\" id=\"${extId++}_shader\"]")
        }
        project.sprites.forEachIndexed { idx, spr ->
            appendLine("[ext_resource type=\"Texture2D\" path=\"res://assets/${spr.name}.png\" id=\"tex_${idx}_${spr.name}\"]")
        }
        appendLine()
        appendLine("[node name=\"Main\" type=\"Node2D\"]")
        appendLine("script = ExtResource(\"1_main\")")
        appendLine()
        scene.nodes.forEach { n ->
            val parentAttr = if (n.parentId == "root" || n.parentId.isBlank()) "." else n.parentId
            appendLine("[node name=\"${n.name}\" type=\"${n.type.godotClass}\" parent=\"$parentAttr\"]")
            appendLine("position = Vector2(${fmtNum(n.x)}, ${fmtNum(n.y)})")
            appendLine()
        }
    }

    fun generateGodotProjectFile(project: GameProject, scene: Scene2DData): String {
        val ori = project.gameOrientation
        return """
; Godot 4 project config
config_version=5
[application]
config/name="${esc(project.title)}"
run/main_scene="res://scenes/main.tscn"
[display]
window/size/viewport_width=${ori.width}
window/size/viewport_height=${ori.height}
[physics]
2d/default_gravity=${fmtNum(scene.world.gravity)}
        """.trimIndent()
    }

    /**
     * Generates an official Desktop-Defold-compliant `main/main.collection` Protobuf-text scene:
     * - `controller` GO with `/main/game.script`, embedded `#<sprite>_factory` factories, and `#<sfx>` sounds
     * - `level` GO with `/main/level.tilemap` whenever tiles exist
     * - Every SceneNode2D as a genuine Defold Game Object with embedded `sprite`, `label`, `camera`, etc.
     * - Uses authentic Defold bottom-left Y-up coordinates!
     */
    fun generateDefoldCollection(project: GameProject, scene: Scene2DData): String = buildString {
        appendLine("name: \"main\"")
        appendLine("scale_along_z: 0")

        // 1. Controller Game Object: hosts main/game.script + factories + sounds
        val ctrlData = buildString {
            appendLine("components {")
            appendLine("  id: \"script\"")
            appendLine("  component: \"/main/game.script\"")
            appendLine("}")
            project.sprites.forEach { spr ->
                val slug = sanitizeDefoldId(spr.name)
                appendLine("embedded_components {")
                appendLine("  id: \"${slug}_factory\"")
                appendLine("  type: \"factory\"")
                appendLine("  data: \"prototype: \\\"/main/prototypes/$slug.go\\\"\\n\"")
                appendLine("}")
            }
            scene.sounds.forEach { sfx ->
                val slug = sanitizeDefoldId(sfx.name)
                appendLine("embedded_components {")
                appendLine("  id: \"$slug\"")
                appendLine("  type: \"sound\"")
                appendLine("  data: \"sound: \\\"/assets/sfx_$slug.wav\\\"\\ngain: ${fmtNum(sfx.volume * 2.5)}\\n\"")
                appendLine("}")
            }
        }
        appendLine("embedded_instances {")
        appendLine("  id: \"controller\"")
        appendLine("  data: \"${esc(ctrlData)}\"")
        appendLine("  position { x: 0.0 y: 0.0 z: 0.0 }")
        appendLine("}")

        // 2. TileMap Game Object if any tiles are painted
        val hasTiles = scene.tileMap.grid.any { row -> row.any { it != '.' && it != ' ' } }
        if (hasTiles) {
            val tmData = "components {\n  id: \"tilemap\"\n  component: \"/main/level.tilemap\"\n}\n"
            appendLine("embedded_instances {")
            appendLine("  id: \"level\"")
            appendLine("  data: \"${esc(tmData)}\"")
            appendLine("  position { x: 0.0 y: 0.0 z: -0.2 }")
            appendLine("}")
        }

        // 3. Scene Game Objects (Authentic Defold Y-up coordinates)
        scene.nodes.forEach { n ->
            val goId = sanitizeDefoldId(n.name)
            val goData = buildDefoldGoEmbeddedData(project, n)
            val zVal = (n.zIndex.toDouble() * 0.05).coerceIn(-0.9, 0.9)
            val sx = if (n.spriteName.isNotBlank() && n.type != Node2DType.LABEL_UI) {
                (n.width / 16.0) * n.scaleX
            } else {
                n.scaleX
            }
            val sy = if (n.spriteName.isNotBlank() && n.type != Node2DType.LABEL_UI) {
                (n.height / 16.0) * n.scaleY
            } else {
                n.scaleY
            }
            appendLine("embedded_instances {")
            appendLine("  id: \"$goId\"")
            appendLine("  data: \"${esc(goData)}\"")
            appendLine("  position { x: ${fmtNum(n.x)} y: ${fmtNum(n.y)} z: ${fmtNum(zVal)} }")
            if (sx != 1.0 || sy != 1.0) {
                appendLine("  scale3 { x: ${fmtNum(sx)} y: ${fmtNum(sy)} z: 1.0 }")
            }
            appendLine("}")
        }
    }

    private fun buildDefoldGoEmbeddedData(project: GameProject, n: SceneNode2D): String = buildString {
        when (n.type) {
            Node2DType.LABEL_UI -> {
                val (r, g, b) = hexToRgbFloats(n.tintHex)
                val labelData = buildString {
                    appendLine("size { x: 240.0 y: 32.0 z: 0.0 w: 0.0 }")
                    appendLine("color { x: ${fmtNum(r)} y: ${fmtNum(g)} z: ${fmtNum(b)} w: ${fmtNum(n.alpha)} }")
                    appendLine("text: \"${esc(n.text.ifBlank { n.name })}\"")
                    appendLine("font: \"/builtins/fonts/default.font\"")
                    appendLine("material: \"/builtins/fonts/label-df.material\"")
                }
                appendLine("embedded_components {")
                appendLine("  id: \"label\"")
                appendLine("  type: \"label\"")
                appendLine("  data: \"${esc(labelData)}\"")
                appendLine("}")
            }
            Node2DType.CAMERA_2D -> {
                val camData = "aspect_ratio: 1.0\nfov: 0.7854\nnear_z: -1.0\nfar_z: 100.0\northographic_projection: 1\northographic_zoom: ${fmtNum(n.cameraZoom)}\n"
                appendLine("embedded_components {")
                appendLine("  id: \"camera\"")
                appendLine("  type: \"camera\"")
                appendLine("  data: \"${esc(camData)}\"")
                appendLine("}")
            }
            Node2DType.PARTICLES_2D -> {
                // Keep valid metadata comment & lightweight visual anchor
                val spr = n.spriteName.ifBlank { project.sprites.firstOrNull()?.name.orEmpty() }
                if (spr.isNotBlank()) {
                    val sprData = "default_animation: \"${sanitizeDefoldId(spr)}\"\nmaterial: \"/builtins/materials/sprite.material\"\ntextures {\n  sampler: \"texture_sampler\"\n  texture: \"/assets/sprites.atlas\"\n}\n"
                    appendLine("embedded_components {")
                    appendLine("  id: \"particlefx\"")
                    appendLine("  type: \"sprite\"")
                    appendLine("  data: \"${esc(sprData)}\"")
                    appendLine("}")
                }
            }
            Node2DType.POINT_LIGHT_2D -> {
                // Lightweight GO anchor for 2D lighting in PocketForge
                appendLine("embedded_components {")
                appendLine("  id: \"light_label\"")
                appendLine("  type: \"label\"")
                appendLine("  data: \"text: \\\"\\\"\\nfont: \\\"/builtins/fonts/default.font\\\"\\nmaterial: \\\"/builtins/fonts/label-df.material\\\"\\n\"")
                appendLine("}")
            }
            else -> {
                val animId = n.spriteName.ifBlank { project.sprites.firstOrNull()?.name.orEmpty() }
                if (animId.isNotBlank()) {
                    val sprData = buildString {
                        appendLine("default_animation: \"${sanitizeDefoldId(animId)}\"")
                        appendLine("material: \"/builtins/materials/sprite.material\"")
                        appendLine("textures {")
                        appendLine("  sampler: \"texture_sampler\"")
                        appendLine("  texture: \"/assets/sprites.atlas\"")
                        appendLine("}")
                    }
                    appendLine("embedded_components {")
                    appendLine("  id: \"sprite\"")
                    appendLine("  type: \"sprite\"")
                    appendLine("  data: \"${esc(sprData)}\"")
                    appendLine("}")
                }
            }
        }
    }

    fun generateDefoldPrototypeGo(spriteName: String, width: Double = 32.0, height: Double = 32.0): String {
        val slug = sanitizeDefoldId(spriteName)
        val sprData = buildString {
            appendLine("default_animation: \"$slug\"")
            appendLine("material: \"/builtins/materials/sprite.material\"")
            appendLine("textures {")
            appendLine("  sampler: \"texture_sampler\"")
            appendLine("  texture: \"/assets/sprites.atlas\"")
            appendLine("}")
        }
        val sx = (width / 16.0).coerceIn(0.5, 6.0)
        val sy = (height / 16.0).coerceIn(0.5, 6.0)
        return buildString {
            appendLine("embedded_components {")
            appendLine("  id: \"sprite\"")
            appendLine("  type: \"sprite\"")
            appendLine("  data: \"${esc(sprData)}\"")
            appendLine("  scale { x: ${fmtNum(sx)} y: ${fmtNum(sy)} z: 1.0 }")
            appendLine("}")
        }
    }

    fun generateDefoldGameProject(project: GameProject, scene: Scene2DData): String {
        val ori = project.gameOrientation
        val (r, g, b) = hexToRgbFloats(scene.world.bgColorHex)
        return """
[project]
title = ${project.title}
version = 1.0

[bootstrap]
main_collection = /main/main.collectionc

[display]
width = ${ori.width}
height = ${ori.height}
high_dpi = 1

[graphics]
default_texture_min_filter = nearest
default_texture_mag_filter = nearest

[render]
clear_color_red = ${fmtNum(r)}
clear_color_green = ${fmtNum(g)}
clear_color_blue = ${fmtNum(b)}
clear_color_alpha = 1.0

[physics]
type = 2D
gravity_y = ${fmtNum(-scene.world.gravity)}

[input]
game_binding = /input/game.input_bindingc
        """.trimIndent()
    }

    fun generateDefoldInputBinding(): String = """
key_trigger {
  input: KEY_LEFT
  action: "left"
}
key_trigger {
  input: KEY_A
  action: "left"
}
key_trigger {
  input: KEY_RIGHT
  action: "right"
}
key_trigger {
  input: KEY_D
  action: "right"
}
key_trigger {
  input: KEY_UP
  action: "up"
}
key_trigger {
  input: KEY_W
  action: "up"
}
key_trigger {
  input: KEY_DOWN
  action: "down"
}
key_trigger {
  input: KEY_S
  action: "down"
}
key_trigger {
  input: KEY_SPACE
  action: "action_a"
}
key_trigger {
  input: KEY_Z
  action: "action_a"
}
key_trigger {
  input: KEY_X
  action: "action_b"
}
key_trigger {
  input: KEY_ENTER
  action: "start"
}
mouse_trigger {
  input: MOUSE_BUTTON_LEFT
  action: "touch"
}
    """.trimIndent()

    fun generateDefoldAtlas(project: GameProject, scene: Scene2DData = project.parsedScene2D()): String = buildString {
        project.sprites.forEach { spr ->
            val slug = sanitizeDefoldId(spr.name)
            appendLine("images {")
            appendLine("  image: \"/assets/$slug.png\"")
            appendLine("}")
        }
        scene.animations.forEach { anim ->
            if (anim.frames.isNotEmpty()) {
                appendLine("animations {")
                appendLine("  id: \"${sanitizeDefoldId(anim.name)}\"")
                anim.frames.forEach { frame ->
                    appendLine("  images { image: \"/assets/${sanitizeDefoldId(frame)}.png\" }")
                }
                appendLine("  playback: ${if (anim.loop) "PLAYBACK_LOOP_FORWARD" else "PLAYBACK_ONCE_FORWARD"}")
                appendLine("  fps: ${anim.fps.toInt().coerceIn(1, 30)}")
                appendLine("}")
            }
        }
        appendLine("margin: 0")
        appendLine("extrude_borders: 2")
        appendLine("inner_padding: 0")
    }

    fun generateDefoldTilesource(scene: Scene2DData): String {
        val ts = scene.tileMap.tileSize.coerceIn(12, 64)
        return """
image: "/assets/tiles.png"
tile_width: $ts
tile_height: $ts
tile_margin: 0
tile_spacing: 0
collision: "/assets/tiles.png"
material_tag: "tile"
collision_groups: "solid"
extrude_borders: 1
inner_padding: 0
        """.trimIndent()
    }

    /**
     * Official Defold `.tilemap` Protobuf-text:
     * Uses Defold 1-based bottom-up coordinates: x in 1..cols, y in 1..rows (y=1 is bottom row).
     */
    fun generateDefoldTilemap(scene: Scene2DData): String = buildString {
        val tm = scene.tileMap
        val symToIndex = tm.palette.mapIndexed { idx, def -> def.symbol to (idx + 1) }.toMap()
        appendLine("tile_set: \"/assets/tiles.tilesource\"")
        appendLine("layers {")
        appendLine("  id: \"layer1\"")
        appendLine("  z: 0.0")
        appendLine("  is_visible: 1")
        for (row in 0 until tm.rows) {
            val line = tm.grid.getOrNull(row).orEmpty()
            val defoldY = tm.rows - row // Bottom row = 1, Top row = rows
            for (col in 0 until tm.cols) {
                val ch = line.getOrNull(col) ?: '.'
                val tileIdx = symToIndex[ch] ?: continue
                appendLine("  cell {")
                appendLine("    x: ${col + 1}")
                appendLine("    y: $defoldY")
                appendLine("    tile: $tileIdx")
                appendLine("  }")
            }
        }
        appendLine("}")
        appendLine("material: \"/builtins/materials/tile_map.material\"")
    }

    fun generateDefoldVp(): String = """
uniform highp mat4 view_proj;
attribute highp vec4 position;
attribute mediump vec2 texcoord0;
varying mediump vec2 var_texcoord0;

void main() {
    gl_Position = view_proj * vec4(position.xyz, 1.0);
    var_texcoord0 = texcoord0;
}
    """.trimIndent()

    fun generateDefoldMaterial(): String = """
name: "screen_fx"
tags: "tile"
vertex_program: "/materials/screen.vp"
fragment_program: "/materials/screen.fp"
vertex_space: VERTEX_SPACE_WORLD
vertex_constants {
  name: "view_proj"
  type: CONSTANT_TYPE_VIEWPROJ
}
fragment_constants {
  name: "tint"
  type: CONSTANT_TYPE_USER
  value { x: 1.0 y: 1.0 z: 1.0 w: 1.0 }
}
fragment_constants {
  name: "time"
  type: CONSTANT_TYPE_USER
  value { x: 0.0 y: 360.0 z: 640.0 w: 0.0 }
}
samplers {
  name: "texture_sampler"
  wrap_u: WRAP_MODE_CLAMP_TO_EDGE
  wrap_v: WRAP_MODE_CLAMP_TO_EDGE
  filter_min: FILTER_MODE_MIN_NEAREST
  filter_mag: FILTER_MODE_MAG_NEAREST
}
    """.trimIndent()

    fun sanitizeDefoldId(raw: String): String = raw.trim().lowercase()
        .replace(Regex("[^a-z0-9_]"), "_")
        .trim('_')
        .ifBlank { "go_node" }

    private fun hexToRgbFloats(hex: String): Triple<Double, Double, Double> {
        val clean = hex.trim().removePrefix("#")
        return try {
            if (clean.length == 6) {
                Triple(
                    clean.substring(0, 2).toInt(16) / 255.0,
                    clean.substring(2, 4).toInt(16) / 255.0,
                    clean.substring(4, 6).toInt(16) / 255.0
                )
            } else {
                Triple(0.035, 0.051, 0.102)
            }
        } catch (_: Exception) {
            Triple(0.035, 0.051, 0.102)
        }
    }

    private fun fmtNum(v: Double): String {
        if (!v.isFinite()) return "0"
        val rounded = v.toLong().toDouble()
        return if (kotlin.math.abs(v - rounded) < 1e-6) rounded.toLong().toString()
        else "%.3f".format(java.util.Locale.US, v).trimEnd('0').trimEnd('.')
    }

    private fun esc(s: String): String = buildString(s.length + 4) {
        for (c in s) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
    }

    private fun str(v: Any?, default: String): String = (v as? String) ?: default
    private fun bool(v: Any?, default: Boolean): Boolean = (v as? Boolean) ?: default
    private fun num(v: Any?, default: Double): Double = when (v) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: default
        else -> default
    }

    private class MiniJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { pos += 4; true }
                'f' -> { pos += 5; false }
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return map }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == '}') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') { pos++; return list }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == ']') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            if (pos < src.length && src[pos] == '"') pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') break
                if (c == '\\' && pos < src.length) {
                    when (val e = src[pos++]) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= src.length) {
                            val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: 32
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(e)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): Double {
            val start = pos
            while (pos < src.length && src[pos] in "0123456789.-+eE") pos++
            return src.substring(start, pos).toDoubleOrNull() ?: 0.0
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
