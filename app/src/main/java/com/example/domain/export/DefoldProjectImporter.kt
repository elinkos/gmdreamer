package com.example.domain.export

import com.example.domain.model.EngineType
import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.Node2DType
import com.example.domain.model.PixelSprite
import com.example.domain.model.Scene2DCodec
import com.example.domain.model.Scene2DData
import com.example.domain.model.SceneNode2D
import com.example.domain.model.SpriteAnimation2D
import com.example.domain.model.StarterTemplates
import com.example.domain.model.SynthSound2D
import com.example.domain.model.TileMap2D
import com.example.domain.model.TunableParam
import com.example.domain.model.World2DSettings
import com.example.domain.runtime.ShaderCompiler
import com.example.domain.runtime.ShaderPreset
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.abs

data class DefoldImportReport(
    val project: GameProject,
    val summaryZh: String,
    val warnings: List<String> = emptyList()
)

/**
 * Pure-Kotlin bidirectional Defold 2D ZIP importer.
 * Parses official Defold project files:
 * - `game.project` (INI: title, display.width/height, physics.gravity_y, render.clear_color_*, bootstrap.main_collection)
 * - `*.collection` (Protobuf-text `embedded_instances` & `instances` with positions, scales, embedded sprite/label/camera/tilemap)
 * - `*.go` (Game Object prototypes referenced by collection `instances`)
 * - `*.tilemap` & `*.tilesource` (1-based bottom-up Defold tile cells -> `TileMap2D`)
 * - `*.atlas` (sprite image references & flipbook animations)
 * - `*.script` (main Lua script + `go.property(...)` auto-extracted into live sliders!)
 * - `*.lua` (extra Lua modules stored for `require(...)`)
 * - `*.fp` (fragment shader)
 * - `*.png` (converted to `PixelSprite` via platform bitmap decoder callback)
 */
object DefoldProjectImporter {

    private const val MAX_ZIP_ENTRIES = 256
    private const val MAX_ENTRY_BYTES = 2 * 1024 * 1024 // 2 MB safety guard per entry

    fun importFromZipBytes(
        zipBytes: ByteArray,
        userId: String,
        pngDecoder: (spriteName: String, pngBytes: ByteArray) -> PixelSprite? = { _, _ -> null }
    ): Result<DefoldImportReport> {
        return try {
            val files = readZipEntries(zipBytes)
            if (files.isEmpty()) {
                return Result.failure(IllegalArgumentException("ZIP 压缩包为空或不是有效的 Defold 工程。"))
            }

            // Strip common top-level wrapper folder if GitHub/Desktop zipped a folder (e.g. "my-game/game.project")
            val normalized = stripRootPrefix(files)
            val warnings = mutableListOf<String>()

            // 1. Parse game.project
            val gameProjectText = normalized["game.project"]?.toString(StandardCharsets.UTF_8).orEmpty()
            val ini = parseIni(gameProjectText)
            val rawTitle = ini["project.title"].orEmpty().ifBlank { "导入的 Defold 工程" }
            val dispW = ini["display.width"]?.toIntOrNull() ?: 360
            val dispH = ini["display.height"]?.toIntOrNull() ?: 640
            val orientation = if (dispW > dispH) GameOrientation.LANDSCAPE else GameOrientation.PORTRAIT
            val gravityY = ini["physics.gravity_y"]?.toDoubleOrNull() ?: 0.0
            val gravityMag = abs(gravityY)
            val bgHex = parseClearColorHex(
                ini["render.clear_color_red"]?.toDoubleOrNull(),
                ini["render.clear_color_green"]?.toDoubleOrNull(),
                ini["render.clear_color_blue"]?.toDoubleOrNull()
            ) ?: "#090D1A"

            // 2. Locate main .collection
            val bootstrapColl = ini["bootstrap.main_collection"]
                ?.trim()
                ?.removePrefix("/")
                ?.replace(".collectionc", ".collection")
            val collectionPath = when {
                bootstrapColl != null && normalized.containsKey(bootstrapColl) -> bootstrapColl
                normalized.containsKey("main/main.collection") -> "main/main.collection"
                else -> normalized.keys.firstOrNull { it.endsWith(".collection") }
            }
            val collectionText = collectionPath?.let { normalized[it]?.toString(StandardCharsets.UTF_8) }.orEmpty()

            // 3. Locate main .script & extra .lua modules
            val scriptRefsInCollection = Regex("""component:\s*"/([^"]+\.script)"""").findAll(collectionText)
                .map { it.groupValues[1] }
                .toList()
            val mainScriptPath = scriptRefsInCollection.firstOrNull { normalized.containsKey(it) }
                ?: normalized.keys.firstOrNull { it == "main/game.script" }
                ?: normalized.keys.firstOrNull { it.endsWith(".script") }
            val mainScript = mainScriptPath?.let { normalized[it]?.toString(StandardCharsets.UTF_8) }
                ?: defaultImportedScript()

            val luaModules = LinkedHashMap<String, String>()
            normalized.forEach { (path, bytes) ->
                if (path.endsWith(".lua") && bytes.size <= 64_000) {
                    val modKey = path.removeSuffix(".lua").replace('/', '.')
                    luaModules[modKey] = bytes.toString(StandardCharsets.UTF_8)
                }
            }

            // 4. Locate .fp fragment shader
            val fpPath = normalized.keys.firstOrNull { it == "materials/screen.fp" }
                ?: normalized.keys.firstOrNull { it.endsWith(".fp") && !it.startsWith("builtins/") }
            val shaderCode = fpPath?.let { normalized[it]?.toString(StandardCharsets.UTF_8) }
                ?: ShaderCompiler.presetSource(ShaderPreset.NONE, EngineType.DEFOLD_2D)
            val hasCustomShader = fpPath != null && shaderCode.isNotBlank()

            // 5. Decode PNG sprites (excluding tiles.png)
            val sprites = mutableListOf<PixelSprite>()
            val seenSpriteNames = mutableSetOf<String>()
            val pngPaths = normalized.keys.filter { it.endsWith(".png", ignoreCase = true) && !it.endsWith("tiles.png", ignoreCase = true) }
            for (pngPath in pngPaths.take(24)) {
                val baseName = pngPath.substringAfterLast('/').substringBeforeLast('.')
                    .lowercase().replace(Regex("[^a-z0-9_]"), "_").trim('_').ifBlank { "sprite" }
                if (!seenSpriteNames.add(baseName)) continue
                val decoded = pngDecoder(baseName, normalized[pngPath]!!)
                if (decoded != null) {
                    sprites.add(decoded)
                } else {
                    // Fallback placeholder pixel sprite so collection references stay valid even in JVM tests
                    sprites.add(makeFallbackPixelSprite(baseName))
                }
            }
            if (sprites.isEmpty()) {
                sprites.add(StarterTemplates.presetSprites[0])
                warnings.add("未在压缩包中找到 PNG 精灵图，已自动附带默认像素精灵。")
            }

            // 6. Parse .atlas flipbook animations
            val animations = mutableListOf<SpriteAnimation2D>()
            normalized.entries.filter { it.key.endsWith(".atlas") }.forEach { (_, bytes) ->
                animations.addAll(parseAtlasAnimations(bytes.toString(StandardCharsets.UTF_8)))
            }

            // 7. Parse .tilemap & .tilesource
            val tilemapPath = normalized.keys.firstOrNull { it.endsWith(".tilemap") }
            val tilesourcePath = normalized.keys.firstOrNull { it.endsWith(".tilesource") }
            val tileSize = tilesourcePath?.let { path ->
                val tsText = normalized[path]?.toString(StandardCharsets.UTF_8).orEmpty()
                Regex("""tile_width:\s*(\d+)""").find(tsText)?.groupValues?.get(1)?.toIntOrNull()
            }?.coerceIn(12, 64) ?: 24
            val tileMap = if (tilemapPath != null) {
                parseDefoldTilemap(
                    normalized[tilemapPath]!!.toString(StandardCharsets.UTF_8),
                    orientation,
                    tileSize
                )
            } else {
                Scene2DCodec.defaultSceneFor(orientation).tileMap
            }

            // 8. Parse .collection instances into SceneNode2D list
            val nodes = parseCollectionNodes(collectionText, normalized, sprites.map { it.name }.toSet())

            // 9. Extract `go.property("key", defaultVal)` into live tunable sliders
            val tunableParams = extractGoProperties(mainScript)

            val sceneData = Scene2DData(
                world = World2DSettings(
                    gravity = gravityMag,
                    bgColorHex = bgHex,
                    ambientLight = if (nodes.any { it.type == Node2DType.POINT_LIGHT_2D }) 0.55 else 1.0,
                    shaderEnabled = hasCustomShader,
                    shaderPreset = if (hasCustomShader) "custom" else ShaderPreset.NONE.wireId
                ),
                nodes = nodes,
                tileMap = tileMap,
                animations = animations,
                sounds = SynthSound2D.defaultBank(),
                luaModules = luaModules
            )

            val project = GameProject(
                userId = userId,
                title = rawTitle.take(72),
                description = "已从 Defold ZIP 导入（${nodes.size} 个 Game Object · ${sprites.size} 张精灵 · ${luaModules.size} 个 Lua 模块）",
                orientation = orientation.wireValue,
                engineType = EngineType.DEFOLD_2D.wireValue,
                code = mainScript.take(120_000),
                shaderCode = shaderCode.take(30_000),
                sceneJson = Scene2DCodec.toJson(sceneData),
                aiSummary = "已导入原生 Defold 2D 工程「$rawTitle」，可以直接运行试玩、在场景视口调整 Game Object 或让 AI Agent 继续扩展。",
                tunableParams = tunableParams,
                sprites = sprites
            )

            val summary = buildString {
                append("导入成功「$rawTitle」：")
                append("${nodes.size} 个 GO、${sprites.size} 张精灵")
                if (tilemapPath != null) append("、1 张 TileMap")
                if (hasCustomShader) append("、1 个 .fp 着色器")
                if (luaModules.isNotEmpty()) append("、${luaModules.size} 个 Lua 模块")
            }

            Result.success(DefoldImportReport(project = project, summaryZh = summary, warnings = warnings))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("导入 Defold ZIP 失败：${e.message}"))
        }
    }

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null && count < MAX_ZIP_ENTRIES) {
                if (!entry.isDirectory) {
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (!name.contains("..") && !name.startsWith("__MACOSX/")) {
                        val data = zis.readBytes()
                        if (data.size <= MAX_ENTRY_BYTES) {
                            map[name] = data
                        }
                    }
                    count++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun stripRootPrefix(files: Map<String, ByteArray>): Map<String, ByteArray> {
        val gpKey = files.keys.firstOrNull { it == "game.project" || it.endsWith("/game.project") }
        val prefix = if (gpKey != null && '/' in gpKey) gpKey.substringBeforeLast('/') + "/" else ""
        if (prefix.isEmpty()) return files
        return files.entries.mapNotNull { (k, v) ->
            if (k.startsWith(prefix)) k.removePrefix(prefix) to v else null
        }.toMap()
    }

    private fun parseIni(text: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var section = ""
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
            } else if ('=' in line) {
                val key = line.substringBefore('=').trim().lowercase()
                val value = line.substringAfter('=').trim()
                val fullKey = if (section.isNotEmpty()) "$section.$key" else key
                result[fullKey] = value
            }
        }
        return result
    }

    private fun parseClearColorHex(r: Double?, g: Double?, b: Double?): String? {
        if (r == null || g == null || b == null) return null
        val ri = (r.coerceIn(0.0, 1.0) * 255.0).toInt()
        val gi = (g.coerceIn(0.0, 1.0) * 255.0).toInt()
        val bi = (b.coerceIn(0.0, 1.0) * 255.0).toInt()
        return "#%02X%02X%02X".format(ri, gi, bi)
    }

    private fun parseCollectionNodes(
        collectionText: String,
        files: Map<String, ByteArray>,
        spriteNames: Set<String>
    ): List<SceneNode2D> {
        val nodes = mutableListOf<SceneNode2D>()
        if (collectionText.isBlank()) return nodes

        // Extract top-level blocks: `embedded_instances { ... }` and `instances { ... }`
        val blocks = extractNamedBlocks(collectionText, setOf("embedded_instances", "instances"))
        for ((kind, body) in blocks) {
            val id = Regex("""\bid:\s*"([^"]+)"""").find(body)?.groupValues?.get(1) ?: continue
            // Skip controller & level meta Game Objects (they hold script/factories/tilemap)
            if (id == "controller" || id == "level") continue

            val posBlock = extractNamedBlocks(body, setOf("position")).firstOrNull()?.second.orEmpty()
            val x = Regex("""\bx:\s*([-\d.]+)""").find(posBlock)?.groupValues?.get(1)?.toDoubleOrNull() ?: 180.0
            val y = Regex("""\by:\s*([-\d.]+)""").find(posBlock)?.groupValues?.get(1)?.toDoubleOrNull() ?: 180.0
            val z = Regex("""\bz:\s*([-\d.]+)""").find(posBlock)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

            val scaleBlock = extractNamedBlocks(body, setOf("scale3", "scale")).firstOrNull()?.second.orEmpty()
            val sx = Regex("""\bx:\s*([-\d.]+)""").find(scaleBlock)?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.0
            val sy = Regex("""\by:\s*([-\d.]+)""").find(scaleBlock)?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.0

            val goData = if (kind == "embedded_instances") {
                unescapeProtoString(extractProtoStringField(body, "data").orEmpty())
            } else {
                val protoPath = Regex("""prototype:\s*"/([^"]+)"""").find(body)?.groupValues?.get(1)
                protoPath?.let { files[it]?.toString(StandardCharsets.UTF_8) }.orEmpty()
            }

            val compType = Regex("""\btype:\s*"([^"]+)"""").find(goData)?.groupValues?.get(1).orEmpty()
            val compId = Regex("""\bid:\s*"([^"]+)"""").find(goData)?.groupValues?.get(1).orEmpty()
            val innerData = unescapeProtoString(extractProtoStringField(goData, "data").orEmpty())
            val defaultAnim = Regex("""default_animation:\s*"([^"]+)"""").find(innerData)?.groupValues?.get(1).orEmpty()
            val labelText = Regex("""\btext:\s*"((?:\\.|[^"\\])*)"""").find(innerData)?.groupValues?.get(1)?.let { unescapeProtoString(it) }.orEmpty()
            val camZoom = Regex("""orthographic_zoom:\s*([-\d.]+)""").find(innerData)?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.0

            val nodeType = when {
                compId == "light_label" || id.contains("light", ignoreCase = true) -> Node2DType.POINT_LIGHT_2D
                compId == "particlefx" || compType == "particlefx" -> Node2DType.PARTICLES_2D
                compType == "label" -> Node2DType.LABEL_UI
                compType == "camera" -> Node2DType.CAMERA_2D
                id.equals("player", ignoreCase = true) -> Node2DType.CHARACTER_BODY_2D
                else -> Node2DType.SPRITE_2D
            }

            val resolvedSprite = when {
                defaultAnim in spriteNames -> defaultAnim
                nodeType == Node2DType.CHARACTER_BODY_2D || nodeType == Node2DType.SPRITE_2D -> defaultAnim
                else -> ""
            }
            val width = if (resolvedSprite.isNotBlank() && sx > 0.1) (16.0 * sx).coerceIn(14.0, 128.0) else 32.0
            val height = if (resolvedSprite.isNotBlank() && sy > 0.1) (16.0 * sy).coerceIn(14.0, 128.0) else 32.0

            nodes.add(
                SceneNode2D(
                    id = "go_$id",
                    name = id,
                    type = nodeType,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    scaleX = 1.0,
                    scaleY = 1.0,
                    zIndex = (z * 20.0).toInt(),
                    spriteName = resolvedSprite,
                    groupTag = when {
                        id.contains("player", ignoreCase = true) -> "player"
                        id.contains("enemy", ignoreCase = true) || id.contains("slime", ignoreCase = true) -> "enemy"
                        id.contains("coin", ignoreCase = true) || id.contains("gem", ignoreCase = true) -> "coin"
                        else -> ""
                    },
                    cameraZoom = camZoom,
                    text = labelText
                )
            )
        }
        return nodes
    }

    private fun parseDefoldTilemap(
        tilemapText: String,
        orientation: GameOrientation,
        tileSize: Int
    ): TileMap2D {
        val defaultTm = Scene2DCodec.defaultSceneFor(orientation).tileMap
        val cols = (orientation.width / tileSize).coerceIn(10, 40)
        val rows = (orientation.height / tileSize).coerceIn(10, 40)
        val palette = TileMap2D.defaultTilePalette()
        val grid = MutableList(rows) { CharArray(cols) { '.' } }

        val cells = extractNamedBlocks(tilemapText, setOf("cell"))
        for ((_, cellBody) in cells) {
            val tx = Regex("""\bx:\s*(-?\d+)""").find(cellBody)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val ty = Regex("""\by:\s*(-?\d+)""").find(cellBody)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val tileIdx = Regex("""\btile:\s*(\d+)""").find(cellBody)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (tileIdx <= 0) continue
            val col = tx - 1
            val row = rows - ty // Defold y=1 is bottom row (row = rows - 1)
            if (col in 0 until cols && row in 0 until rows) {
                val sym = palette.getOrNull((tileIdx - 1) % palette.size)?.symbol ?: '1'
                grid[row][col] = sym
            }
        }
        return TileMap2D(
            tileSize = tileSize,
            cols = cols,
            rows = rows,
            palette = defaultTm.palette,
            grid = grid.map { String(it) }
        )
    }

    private fun parseAtlasAnimations(atlasText: String): List<SpriteAnimation2D> {
        val out = mutableListOf<SpriteAnimation2D>()
        val animBlocks = extractNamedBlocks(atlasText, setOf("animations"))
        animBlocks.forEachIndexed { idx, (_, body) ->
            val id = Regex("""\bid:\s*"([^"]+)"""").find(body)?.groupValues?.get(1) ?: return@forEachIndexed
            val fps = Regex("""\bfps:\s*([\d.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 6.0
            val frames = Regex("""image:\s*"/[^"]*?([^/"]+)\.png"""").findAll(body)
                .map { it.groupValues[1].lowercase().replace(Regex("[^a-z0-9_]"), "_") }
                .toList()
            if (frames.isNotEmpty()) {
                out.add(SpriteAnimation2D(id = "anim_$idx", name = id, frames = frames, fps = fps, loop = true))
            }
        }
        return out
    }

    private fun extractGoProperties(luaCode: String): List<TunableParam> {
        val list = mutableListOf<TunableParam>()
        val propRegex = Regex("""go\.property\s*\(\s*["']([a-zA-Z_][a-zA-Z0-9_]*)["']\s*,\s*([-\d.]+)\s*\)""")
        for (m in propRegex.findAll(luaCode)) {
            val key = m.groupValues[1]
            val value = m.groupValues[2].toDoubleOrNull() ?: continue
            val min = if (value >= 0.0) (value * 0.25) else (value * 2.0)
            val max = if (value > 0.0) (value * 2.2) else 10.0
            val step = when {
                abs(value) < 1.0 -> 0.02
                abs(value) < 20.0 -> 1.0
                else -> 10.0
            }
            list.add(TunableParam(key = key, label = key, min = min, max = max, step = step, value = value))
        }
        return list.take(12)
    }

    private fun extractNamedBlocks(text: String, blockNames: Set<String>): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val headerRegex = Regex("""\b(${blockNames.joinToString("|")})\s*\{""")
        var idx = 0
        while (idx < text.length) {
            val m = headerRegex.find(text, idx) ?: break
            val name = m.groupValues[1]
            val openBrace = m.range.last
            var depth = 1
            var i = openBrace + 1
            var inStr = false
            while (i < text.length && depth > 0) {
                val c = text[i]
                if (c == '"' && (i == 0 || text[i - 1] != '\\')) {
                    inStr = !inStr
                } else if (!inStr) {
                    if (c == '{') depth++
                    else if (c == '}') depth--
                }
                i++
            }
            if (depth == 0) {
                out.add(name to text.substring(openBrace + 1, i - 1))
                idx = i
            } else {
                break
            }
        }
        return out
    }

    private fun extractProtoStringField(text: String, fieldName: String): String? {
        val m = Regex("""\b$fieldName:\s*"((?:\\.|[^"\\])*)"""").find(text) ?: return null
        return m.groupValues[1]
    }

    private fun unescapeProtoString(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun makeFallbackPixelSprite(name: String): PixelSprite = PixelSprite(
        id = "spr_${UUID.randomUUID().toString().take(8)}",
        name = name,
        size = 16L,
        palette = listOf("#38BDF8", "#E0F2FE", "#0F172A"),
        rows = List(16) { y ->
            if (y in 2..13) "..CCCCCCCCCCCC..".let {
                if (y in 3..12) "..CAAAAAAAAAAC.." else it
            } else "................"
        }
    )

    private fun defaultImportedScript(): String = """
function init(self)
    msg.post(".", "acquire_input_focus")
end

function update(self, dt)
end

function on_input(self, action_id, action)
end
    """.trimIndent()
}
