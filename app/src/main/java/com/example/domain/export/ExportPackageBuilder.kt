package com.example.domain.export

import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.domain.runtime.PocketEngineRuntime
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin ZIP package builder (no Android SDK dependency for KMP portability).
 * Produces a unified package containing:
 * 1) Standalone HTML5 web game (index.html, game.js, assets.js, assets PNG files)
 * 2) Zero-dependency Windows Edge app-mode launcher (启动游戏(Windows).bat)
 * 3) Full Electron desktop wrapper source (desktop/package.json, main.js, build-exe.bat)
 */
object ExportPackageBuilder {

    fun buildZipBytes(project: GameProject): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            when (project.resolvedEngineType) {
                com.example.domain.model.EngineType.GODOT_2D -> writeGodot4Project(zip, project)
                com.example.domain.model.EngineType.DEFOLD_2D -> writeDefoldProject(zip, project)
                com.example.domain.model.EngineType.HTML5_JS -> writeHtml5Project(zip, project)
            }
        }
        return out.toByteArray()
    }

    private fun writeGodot4Project(zip: ZipOutputStream, project: GameProject) {
        val scene = project.parsedScene2D()
        writeTextEntry(zip, "project.godot", com.example.domain.model.Scene2DCodec.generateGodotProjectFile(project, scene))
        writeTextEntry(zip, "scenes/main.tscn", com.example.domain.model.Scene2DCodec.generateGodotTscn(project, scene))
        writeTextEntry(zip, "scripts/main.gd", project.code)
        if (project.shaderCode.isNotBlank()) {
            writeTextEntry(zip, "shaders/screen.gdshader", project.shaderCode)
        }
        for (sprite in project.sprites) {
            val safeName = sanitizeSlug(sprite.name).ifBlank { "sprite" }
            writeBytesEntry(zip, "assets/$safeName.png", encodeSpriteToPng(sprite))
        }
        writeTextEntry(zip, "README.txt", "${project.title}\n原生 Godot 4 2D 工程（零翻译直出）。解压后用 Godot 4 打开 project.godot 即可继续编辑或打包。")
    }

    private fun writeDefoldProject(zip: ZipOutputStream, project: GameProject) {
        val scene = project.parsedScene2D()
        val codec = com.example.domain.model.Scene2DCodec

        // 1. Core Defold project & input bindings
        writeTextEntry(zip, "game.project", codec.generateDefoldGameProject(project, scene))
        writeTextEntry(zip, "input/game.input_binding", codec.generateDefoldInputBinding())

        // 2. Main Collection & Main Script
        writeTextEntry(zip, "main/main.collection", codec.generateDefoldCollection(project, scene))
        writeTextEntry(zip, "main/game.script", project.code)

        // 3. Extra Lua modules (require("..."))
        scene.luaModules.forEach { (modName, modSrc) ->
            val relPath = modName.replace('.', '/').trimStart('/') + ".lua"
            writeTextEntry(zip, relPath, modSrc)
        }

        // 4. Prototypes (.go) for every sprite so factory.create("#<sprite>_factory") works natively in Desktop Defold!
        for (sprite in project.sprites) {
            val slug = codec.sanitizeDefoldId(sprite.name)
            writeTextEntry(zip, "main/prototypes/$slug.go", codec.generateDefoldPrototypeGo(slug))
            writeBytesEntry(zip, "assets/$slug.png", encodeSpriteToPng(sprite))
        }

        // 5. Atlas (images + flipbook animations)
        writeTextEntry(zip, "assets/sprites.atlas", codec.generateDefoldAtlas(project, scene))

        // 6. TileMap + TileSource + Generated Tilesheet PNG
        val hasTiles = scene.tileMap.grid.any { row -> row.any { it != '.' && it != ' ' } }
        if (hasTiles) {
            writeTextEntry(zip, "main/level.tilemap", codec.generateDefoldTilemap(scene))
            writeTextEntry(zip, "assets/tiles.tilesource", codec.generateDefoldTilesource(scene))
            writeBytesEntry(
                zip,
                "assets/tiles.png",
                DefoldAudioAndTileExporter.encodeTilePaletteToPng(scene.tileMap.palette, scene.tileMap.tileSize)
            )
        }

        // 7. Real PCM WAV files synthesized from SynthSound2D bank
        for (sfx in scene.sounds) {
            val slug = codec.sanitizeDefoldId(sfx.name)
            writeBytesEntry(zip, "assets/sfx_$slug.wav", DefoldAudioAndTileExporter.encodeSynthToWav(sfx))
        }

        // 8. Shaders & Material (.fp + .vp + .material)
        if (project.shaderCode.isNotBlank()) {
            writeTextEntry(zip, "materials/screen.fp", project.shaderCode)
            writeTextEntry(zip, "materials/screen.vp", codec.generateDefoldVp())
            writeTextEntry(zip, "materials/screen.material", codec.generateDefoldMaterial())
        }

        writeTextEntry(
            zip,
            "README.txt",
            """
${project.title}
====================================
原生 Defold 2D 工程（由 PocketForge 移动端 Defold 引擎生成）

1. 在电脑端官方 Defold Editor 中打开：
   解压全部文件 -> 启动 Defold Editor -> Open Project -> 选择本目录下的 game.project -> 按 Ctrl+B (macOS Cmd+B) 即可直接构建运行！
2. 也可在手机 PocketForge 首页点击「导入 Defold (.zip)」重新导入编辑。
3. 默认键位：方向键/WASD 移动，Space/Z = action_a，X = action_b，Enter = start，鼠标左键 = touch。
            """.trimIndent()
        )
    }

    private fun writeHtml5Project(zip: ZipOutputStream, project: GameProject) {
        val slug = sanitizeSlug(project.title)
        val orientation = GameOrientation.fromWire(project.orientation)
        val paramsJson = PocketEngineRuntime.buildParamsJson(project.tunableParams)

        // 1. Standalone HTML5 entry point
        writeTextEntry(zip, "index.html", buildExportIndexHtml(project, orientation))

        // 2. User / AI game source code
        writeTextEntry(zip, "game.js", project.code)
        if (project.shaderCode.isNotBlank()) {
            writeTextEntry(zip, "shaders/screen.glsl", project.shaderCode)
        }

        // 3. Asset manifest + default tunable params
        writeTextEntry(zip, "assets.js", buildAssetsJs(project, paramsJson))

        // 4. Real transparent PNG sprite files
        for (sprite in project.sprites) {
            val safeName = sanitizeSlug(sprite.name).ifBlank { "sprite" }
            writeBytesEntry(zip, "assets/$safeName.png", encodeSpriteToPng(sprite))
        }

        // 5. Instant Windows launcher (no Node.js required; opens borderless Edge app window)
        writeTextEntry(zip, "启动游戏(Windows).bat", buildWindowsBatLauncher())

        // 6. Electron desktop source project for native .exe packaging
        writeTextEntry(zip, "desktop/package.json", buildElectronPackageJson(slug, project.title))
        writeTextEntry(zip, "desktop/main.js", buildElectronMainJs(project.title, orientation))
        writeTextEntry(zip, "desktop/build-exe.bat", buildElectronExeScript())

        // 7. README
        writeTextEntry(zip, "README.txt", buildReadme(project))
    }

    private fun writeTextEntry(zip: ZipOutputStream, name: String, content: String) {
        writeBytesEntry(zip, name, content.toByteArray(StandardCharsets.UTF_8))
    }

    private fun writeBytesEntry(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun sanitizeSlug(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9_\\-]"), "_")
            .trim('_')
        return cleaned.ifBlank { "pocketforge_game" }
    }

    private fun buildAssetsJs(project: GameProject, paramsJson: String): String {
        val sb = StringBuilder()
        sb.appendLine("window.PARAMS = $paramsJson;")
        sb.appendLine("window.POCKET_SPRITE_FILES = {")
        project.sprites.forEachIndexed { idx, sprite ->
            val safeName = sanitizeSlug(sprite.name).ifBlank { "sprite" }
            val comma = if (idx < project.sprites.lastIndex) "," else ""
            sb.appendLine("  \"${PocketEngineRuntime.escapeJsonString(sprite.name)}\": \"assets/$safeName.png\"$comma")
        }
        sb.appendLine("};")
        return sb.toString()
    }

    private fun buildExportIndexHtml(project: GameProject, orientation: GameOrientation): String {
        val title = PocketEngineRuntime.escapeHtml(project.title)
        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>$title</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: #070B16; color: #F8FAFC;
    min-height: 100vh; display: flex; flex-direction: column;
    align-items: center; justify-content: center;
    font-family: system-ui, -apple-system, sans-serif;
  }
  canvas {
    max-width: 96vw; max-height: 88vh;
    aspect-ratio: ${orientation.width} / ${orientation.height};
    background: #090D1A; image-rendering: pixelated;
    border-radius: 10px; box-shadow: 0 20px 50px rgba(0, 0, 0, 0.55);
  }
  .hint {
    margin-top: 10px; font-size: 12px; color: #94A3B8; letter-spacing: 0.3px;
  }
</style>
</head>
<body>
<canvas id="gameCanvas" width="${orientation.width}" height="${orientation.height}"></canvas>
<div class="hint">操作提示：方向键 / WASD 移动 · 空格 / Z 为 A 键 · X 为 B 键 · Enter 为 Start</div>
<script src="assets.js"></script>
<script>
(function() {
  const canvas = document.getElementById('gameCanvas');
  const ctx = canvas.getContext('2d');
  ctx.imageSmoothingEnabled = false;
  window.WIDTH = ${orientation.width};
  window.HEIGHT = ${orientation.height};
  window.ctx = ctx;
  window.canvas = canvas;
  window.score = 0;

  const loadedSprites = {};
  const files = window.POCKET_SPRITE_FILES || {};
  for (const name in files) {
    const img = new Image();
    img.src = files[name];
    loadedSprites[name] = img;
  }
  window.drawSprite = function(name, x, y, w, h) {
    const img = loadedSprites[name];
    if (img && img.complete && img.naturalWidth > 0) {
      ctx.imageSmoothingEnabled = false;
      ctx.drawImage(img, x, y, w || img.naturalWidth, h || img.naturalHeight);
    } else {
      ctx.fillStyle = '#38BDF8';
      ctx.fillRect(x, y, w || 24, h || 24);
    }
  };

  let audioCtx = null;
  window.playTone = function(freq, dur) {
    try {
      if (!audioCtx) audioCtx = new (window.AudioContext || window.webkitAudioContext)();
      if (audioCtx.state === 'suspended') audioCtx.resume();
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = 'square';
      osc.frequency.value = freq || 440;
      gain.gain.setValueAtTime(0.06, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, audioCtx.currentTime + (dur || 0.06));
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start();
      osc.stop(audioCtx.currentTime + (dur || 0.06));
    } catch (_) {}
  };

  const keys = ['left', 'right', 'up', 'down', 'a', 'b', 'start'];
  const prevState = { left: false, right: false, up: false, down: false, a: false, b: false, start: false };
  const latchedPress = { left: false, right: false, up: false, down: false, a: false, b: false, start: false };
  let pointerJustPressedLatch = false;
  window.INPUT = {
    left: false, right: false, up: false, down: false, a: false, b: false, start: false,
    pointerX: WIDTH / 2, pointerY: HEIGHT / 2, pointerDown: false,
    pointerJustPressed: false,
    justPressed: function(key) { return (!!latchedPress[key]) || (!!window.INPUT[key] && !prevState[key]); }
  };
  const keyMap = {
    ArrowLeft: 'left', KeyA: 'left',
    ArrowRight: 'right', KeyD: 'right',
    ArrowUp: 'up', KeyW: 'up',
    ArrowDown: 'down', KeyS: 'down',
    Space: 'a', KeyZ: 'a', KeyJ: 'a',
    KeyX: 'b', KeyK: 'b',
    Enter: 'start'
  };
  window.addEventListener('keydown', function(e) {
    const k = keyMap[e.code];
    if (k) {
      if (!window.INPUT[k]) latchedPress[k] = true;
      window.INPUT[k] = true;
      e.preventDefault();
    }
  });
  window.addEventListener('keyup', function(e) {
    const k = keyMap[e.code];
    if (k) { window.INPUT[k] = false; e.preventDefault(); }
  });
  function updatePtr(clientX, clientY) {
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    window.INPUT.pointerX = Math.max(0, Math.min(WIDTH, ((clientX - rect.left) / rect.width) * WIDTH));
    window.INPUT.pointerY = Math.max(0, Math.min(HEIGHT, ((clientY - rect.top) / rect.height) * HEIGHT));
  }
  canvas.addEventListener('mousedown', function(e) {
    updatePtr(e.clientX, e.clientY);
    if (!window.INPUT.pointerDown) pointerJustPressedLatch = true;
    window.INPUT.pointerDown = true;
  });
  window.addEventListener('mousemove', function(e) { if (window.INPUT.pointerDown) updatePtr(e.clientX, e.clientY); });
  window.addEventListener('mouseup', function() { window.INPUT.pointerDown = false; });
  canvas.addEventListener('touchstart', function(e) {
    e.preventDefault();
    if (e.touches && e.touches.length > 0) {
      updatePtr(e.touches[0].clientX, e.touches[0].clientY);
      if (!window.INPUT.pointerDown) pointerJustPressedLatch = true;
      window.INPUT.pointerDown = true;
    }
  }, { passive: false });
  canvas.addEventListener('touchmove', function(e) {
    e.preventDefault();
    if (e.touches && e.touches.length > 0) updatePtr(e.touches[0].clientX, e.touches[0].clientY);
  }, { passive: false });
  canvas.addEventListener('touchend', function(e) {
    e.preventDefault();
    if (!e.touches || e.touches.length === 0) window.INPUT.pointerDown = false;
  }, { passive: false });
  window.__pfBeginInput = function() {
    window.INPUT.pointerJustPressed = pointerJustPressedLatch;
    pointerJustPressedLatch = false;
  };
  window.__pfTickInput = function() {
    for (let i = 0; i < keys.length; i++) {
      const k = keys[i];
      prevState[k] = !!window.INPUT[k];
      latchedPress[k] = false;
    }
    window.INPUT.pointerJustPressed = false;
  };
})();
</script>
<script src="game.js"></script>
<script>
(function() {
  if (typeof onInit === 'function') onInit();
  let last = performance.now();
  function loop(now) {
    const dt = Math.min(0.05, Math.max(0.001, (now - last) / 1000));
    last = now;
    if (typeof window.__pfBeginInput === 'function') window.__pfBeginInput();
    if (typeof onUpdate === 'function') onUpdate(dt);
    if (typeof onDraw === 'function') onDraw(window.ctx);
    if (typeof window.__pfTickInput === 'function') window.__pfTickInput();
    requestAnimationFrame(loop);
  }
  requestAnimationFrame(loop);
})();
</script>
</body>
</html>
        """.trimIndent()
    }

    private fun buildWindowsBatLauncher(): String = """
@echo off
chcp 65001 >nul
setlocal
set "GAME_HTML=%~dp0index.html"
set "EDGE_X86=%ProgramFiles(x86)%\Microsoft\Edge\Application\msedge.exe"
set "EDGE_X64=%ProgramFiles%\Microsoft\Edge\Application\msedge.exe"

if exist "%EDGE_X86%" (
  start "" "%EDGE_X86%" --app="file:///%GAME_HTML:\=/%"
  exit /b 0
)
if exist "%EDGE_X64%" (
  start "" "%EDGE_X64%" --app="file:///%GAME_HTML:\=/%"
  exit /b 0
)
start "" "%GAME_HTML%"
""".trimIndent().replace("\n", "\r\n")

    private fun buildElectronPackageJson(slug: String, title: String): String {
        val escapedTitle = PocketEngineRuntime.escapeJsonString(title)
        return """
{
  "name": "$slug",
  "version": "1.0.0",
  "description": "$escapedTitle - Exported from PocketForge",
  "main": "main.js",
  "scripts": {
    "start": "electron .",
    "build-win": "electron-builder --win portable"
  },
  "devDependencies": {
    "electron": "^31.0.0",
    "electron-builder": "^24.13.3"
  },
  "build": {
    "appId": "com.pocketforge.game.$slug",
    "productName": "$escapedTitle",
    "files": ["main.js", "package.json", "../index.html", "../game.js", "../assets.js", "../assets/**/*"],
    "win": { "target": "portable" }
  }
}
""".trimIndent()
    }

    private fun buildElectronMainJs(title: String, orientation: GameOrientation): String {
        val winW = if (orientation == GameOrientation.LANDSCAPE) 960 else 480
        val winH = if (orientation == GameOrientation.LANDSCAPE) 600 else 820
        val escapedTitle = PocketEngineRuntime.escapeJsonString(title)
        return """
const { app, BrowserWindow } = require('electron');
const path = require('path');

function createWindow() {
  const win = new BrowserWindow({
    width: $winW,
    height: $winH,
    title: "$escapedTitle",
    autoHideMenuBar: true,
    backgroundColor: '#070B16',
    webPreferences: { contextIsolation: true }
  });
  win.loadFile(path.join(__dirname, '..', 'index.html'));
}

app.whenReady().then(createWindow);
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
""".trimIndent()
    }

    private fun buildElectronExeScript(): String = """
@echo off
chcp 65001 >nul
echo Installing Electron dependencies and building portable Windows .exe...
call npm install
call npm run build-win
echo Done! Check the desktop\dist\ folder for your .exe file.
pause
""".trimIndent().replace("\n", "\r\n")

    private fun buildReadme(project: GameProject): String = """
${project.title}
====================================
由 PocketForge 导出

1. Windows 免安装直接游玩：
   解压全部文件后，直接双击运行「启动游戏(Windows).bat」，将自动以独立无框桌面窗口运行游戏。

2. 浏览器游玩（Windows / macOS / Linux）：
   直接用任意现代浏览器打开 index.html（若浏览器限制本地文件加载图片，可用任意本地静态服务器如 npx serve .）。

3. 打包为独立 Windows .exe 安装包：
   进入 desktop/ 目录，确保电脑已安装 Node.js，双击运行 build-exe.bat 即可在 desktop/dist/ 生成绿色免安装 .exe。

4. 键盘操作映射：
   方向键 / WASD = 移动
   空格 / Z = A 键
   X = B 键
   Enter = Start
""".trimIndent()

    /**
     * Pure-Kotlin RGBA PNG encoder (zero Android Bitmap dependency).
     */
    fun encodeSpriteToPng(sprite: PixelSprite): ByteArray {
        val size = sprite.size.toInt().coerceIn(8, 32)
        val paletteRgba = sprite.palette.map { parseHexRgba(it) }
        val rawScanlines = ByteArray(size * (1 + size * 4))
        var offset = 0
        for (y in 0 until size) {
            rawScanlines[offset++] = 0 // Filter type 0 (None)
            val row = sprite.rows.getOrNull(y).orEmpty()
            for (x in 0 until size) {
                val ch = row.getOrNull(x) ?: '.'
                val idx = if (ch in 'A'..'Z') ch - 'A' else -1
                val rgba = if (idx in paletteRgba.indices) paletteRgba[idx] else intArrayOf(0, 0, 0, 0)
                rawScanlines[offset++] = rgba[0].toByte()
                rawScanlines[offset++] = rgba[1].toByte()
                rawScanlines[offset++] = rgba[2].toByte()
                rawScanlines[offset++] = rgba[3].toByte()
            }
        }

        val compressed = ByteArrayOutputStream().apply {
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
            deflater.setInput(rawScanlines)
            deflater.finish()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                write(buf, 0, count)
            }
            deflater.end()
        }.toByteArray()

        val png = ByteArrayOutputStream()
        png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteBuffer.allocate(13).apply {
            putInt(size)
            putInt(size)
            put(8) // bit depth
            put(6) // color type RGBA
            put(0) // compression
            put(0) // filter
            put(0) // interlace
        }.array()
        writePngChunk(png, "IHDR", ihdr)
        writePngChunk(png, "IDAT", compressed)
        writePngChunk(png, "IEND", ByteArray(0))
        return png.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(StandardCharsets.US_ASCII)
        out.write(ByteBuffer.allocate(4).putInt(data.size).array())
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value
        out.write(ByteBuffer.allocate(4).putInt(crc.toInt()).array())
    }

    private fun parseHexRgba(hex: String): IntArray {
        val clean = hex.trim().removePrefix("#")
        return try {
            when (clean.length) {
                6 -> intArrayOf(
                    clean.substring(0, 2).toInt(16),
                    clean.substring(2, 4).toInt(16),
                    clean.substring(4, 6).toInt(16),
                    255
                )
                8 -> intArrayOf(
                    clean.substring(2, 4).toInt(16),
                    clean.substring(4, 6).toInt(16),
                    clean.substring(6, 8).toInt(16),
                    clean.substring(0, 2).toInt(16)
                )
                else -> intArrayOf(56, 189, 248, 255)
            }
        } catch (_: Exception) {
            intArrayOf(56, 189, 248, 255)
        }
    }
}
