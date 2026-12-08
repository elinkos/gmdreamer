package com.example.domain.runtime

import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.domain.model.Scene2DCodec
import com.example.domain.model.TunableParam

object PocketEngineRuntime {

    internal fun escapeJsonString(raw: String): String = buildString(raw.length + 8) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }

    fun buildSpritesDataUrlsJson(sprites: List<PixelSprite>): String = buildString {
        append('{')
        sprites.forEachIndexed { index, sprite ->
            if (index > 0) append(',')
            append('"').append(escapeJsonString(sprite.name)).append("\":{")
            append("\"size\":").append(sprite.size.toInt().coerceIn(8, 32)).append(',')
            append("\"palette\":[")
            sprite.palette.forEachIndexed { pIdx, color ->
                if (pIdx > 0) append(',')
                append('"').append(escapeJsonString(color)).append('"')
            }
            append("],\"rows\":[")
            sprite.rows.forEachIndexed { rIdx, row ->
                if (rIdx > 0) append(',')
                append('"').append(escapeJsonString(row)).append('"')
            }
            append("]}")
        }
        append('}')
    }

    fun buildParamsJson(params: List<TunableParam>): String = buildString {
        append('{')
        params.forEachIndexed { index, p ->
            if (index > 0) append(',')
            val safeNum = if (p.value.isFinite()) p.value else 0.0
            append('"').append(escapeJsonString(p.key)).append("\":").append(safeNum)
        }
        append('}')
    }

    private fun buildUniformDefaultsJson(map: Map<String, Double>): String = buildString {
        append('{')
        map.entries.forEachIndexed { idx, (k, v) ->
            if (idx > 0) append(',')
            append('"').append(escapeJsonString(k)).append("\":").append(if (v.isFinite()) v else 0.0)
        }
        append('}')
    }

    private fun sanitizeInlineScript(code: String): String =
        code.replace("</script", "<\\/script", ignoreCase = true)

    fun buildPreviewHtml(project: GameProject): String {
        val orientation = GameOrientation.fromWire(project.orientation)
        val engineType = project.resolvedEngineType
        val sceneData = project.parsedScene2D()
        val sceneJson = sanitizeInlineScript(Scene2DCodec.toJson(sceneData))
        val paramsJson = buildParamsJson(project.tunableParams)
        val spritesJson = buildSpritesDataUrlsJson(project.sprites)

        val compiledJs = ScriptTranspiler.transpileToRuntimeJs(project.code, engineType)
        val safeCode = sanitizeInlineScript(compiledJs)

        val luaModulesJs = buildString {
            append('{')
            sceneData.luaModules.entries.forEachIndexed { idx, (modKey, modSrc) ->
                if (idx > 0) append(',')
                val transpiledMod = sanitizeInlineScript(ScriptTranspiler.transpileLuaModule(modSrc))
                append('"').append(escapeJsonString(modKey)).append("\":function(){return ")
                append(transpiledMod)
                append(";}")
            }
            append('}')
        }

        val compiledShader = ShaderCompiler.compileToWebGlFragment(project.shaderCode, engineType)
        val shaderGlslJson = "\"${escapeJsonString(compiledShader.fragmentGlsl)}\""
        val uniformDefaultsJson = buildUniformDefaultsJson(compiledShader.uniformDefaults)
        val shaderActiveInitially = sceneData.world.shaderEnabled && project.shaderCode.isNotBlank()

        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
<title>${escapeHtml(project.title)}</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; user-select: none; -webkit-user-select: none; -webkit-touch-callout: none; }
  html, body {
    width: 100%; height: 100%; background: #050814;
    display: flex; align-items: center; justify-content: center;
    overflow: hidden; touch-action: none;
    font-family: system-ui, -apple-system, sans-serif;
  }
  canvas {
    display: block;
    background: #090D1A;
    image-rendering: pixelated;
    touch-action: none;
    border-radius: 6px;
    box-shadow: 0 10px 28px rgba(0, 0, 0, 0.45);
  }
  #gameCanvas.hidden { display: none; }
  #glCanvas.hidden { display: none; }
</style>
</head>
<body>
<canvas id="gameCanvas" width="${orientation.width}" height="${orientation.height}"></canvas>
<canvas id="glCanvas" class="hidden" width="${orientation.width}" height="${orientation.height}"></canvas>
<script>
(function() {
  const canvas = document.getElementById('gameCanvas');
  const glCanvas = document.getElementById('glCanvas');
  const ctx = canvas.getContext('2d');
  ctx.imageSmoothingEnabled = false;

  window.WIDTH = ${orientation.width};
  window.HEIGHT = ${orientation.height};
  window.ctx = ctx;
  window.canvas = canvas;
  window.score = 0;
  window.PARAMS = $paramsJson;
  window.__PF_PROJECT_ID = "${escapeJsonString(project.id.ifBlank { project.title })}";
  window.__PF_SCENE_DATA = $sceneJson;
  window.__PF_ENGINE_TYPE = "${engineType.wireValue}";
  window.__PF_LUA_MODULES = $luaModulesJs;
  window.__PF_SHADER_SRC = $shaderGlslJson;
  window.__PF_SHADER_UNIFORMS = $uniformDefaultsJson;
  window.__PF_SHADER_ENABLED = $shaderActiveInitially;

  function fitCanvas() {
    const vw = Math.max(1, window.innerWidth || document.documentElement.clientWidth || window.WIDTH);
    const vh = Math.max(1, window.innerHeight || document.documentElement.clientHeight || window.HEIGHT);
    const scale = Math.min(vw / window.WIDTH, vh / window.HEIGHT);
    const wPx = Math.max(1, Math.floor(window.WIDTH * scale)) + 'px';
    const hPx = Math.max(1, Math.floor(window.HEIGHT * scale)) + 'px';
    canvas.style.width = wPx;
    canvas.style.height = hPx;
    glCanvas.style.width = wPx;
    glCanvas.style.height = hPx;
  }
  fitCanvas();
  window.addEventListener('resize', fitCanvas);
  setTimeout(fitCanvas, 60);

  const spriteCache = {};
  const rawSprites = $spritesJson;
  function buildSpriteCanvas(def) {
    const size = def.size || 16;
    const c = document.createElement('canvas');
    c.width = size;
    c.height = size;
    const sctx = c.getContext('2d');
    const pal = def.palette || [];
    const rows = def.rows || [];
    for (let y = 0; y < Math.min(size, rows.length); y++) {
      const row = rows[y] || '';
      for (let x = 0; x < Math.min(size, row.length); x++) {
        const ch = row.charCodeAt(x);
        if (ch >= 65 && ch <= 90) {
          const color = pal[ch - 65];
          if (color) {
            sctx.fillStyle = color;
            sctx.fillRect(x, y, 1, 1);
          }
        }
      }
    }
    return c;
  }
  for (const key in rawSprites) {
    spriteCache[key] = buildSpriteCanvas(rawSprites[key]);
  }
  window.__pfHasSprite = function(name) { return !!spriteCache[name]; };
  window.drawSprite = function(name, x, y, w, h) {
    const img = spriteCache[name];
    if (img) {
      ctx.imageSmoothingEnabled = false;
      ctx.drawImage(img, x, y, w || img.width, h || img.height);
    } else {
      ctx.fillStyle = '#38BDF8';
      ctx.fillRect(x, y, w || 24, h || 24);
    }
  };

  function notifyBridge(level, msg) {
    try {
      if (window.PocketBridge && window.PocketBridge.onLog) {
        window.PocketBridge.onLog(level, String(msg));
      }
    } catch (_) {}
  }
  window.__pfNotify = notifyBridge;

  // Input Handling (supports both direct touch on whichever canvas is active AND virtual gamepad)
  const keys = ['left', 'right', 'up', 'down', 'a', 'b', 'start'];
  const prevState = { left: false, right: false, up: false, down: false, a: false, b: false, start: false };
  const latchedPress = { left: false, right: false, up: false, down: false, a: false, b: false, start: false };
  const latchedRelease = { left: false, right: false, up: false, down: false, a: false, b: false, start: false };
  let pointerJustPressedLatch = false;
  let pointerJustReleasedLatch = false;

  window.INPUT = {
    left: false, right: false, up: false, down: false, a: false, b: false, start: false,
    pointerX: window.WIDTH / 2, pointerY: window.HEIGHT / 2, pointerDown: false,
    pointerJustPressed: false,
    pointerJustReleased: false,
    justPressed: function(key) {
      return (!!latchedPress[key]) || (!!window.INPUT[key] && !prevState[key]);
    },
    justReleased: function(key) {
      return (!!latchedRelease[key]) || (!window.INPUT[key] && !!prevState[key]);
    }
  };

  window.__pfSetInput = function(key, pressed) {
    if (key in prevState) {
      const val = !!pressed;
      if (val && !window.INPUT[key]) latchedPress[key] = true;
      if (!val && window.INPUT[key]) latchedRelease[key] = true;
      window.INPUT[key] = val;
    }
  };
  window.__pfSetDpad = function(left, right, up, down) {
    window.__pfSetInput('left', left);
    window.__pfSetInput('right', right);
    window.__pfSetInput('up', up);
    window.__pfSetInput('down', down);
  };
  window.__pfSetAnalog = function(dx, dy) {
    const dead = 0.22;
    window.__pfSetInput('left', dx < -dead);
    window.__pfSetInput('right', dx > dead);
    window.__pfSetInput('up', dy < -dead);
    window.__pfSetInput('down', dy > dead);
  };
  window.__pfUpdateParams = function(newParams) {
    Object.assign(window.PARAMS, newParams || {});
  };
  window.__pfBeginFrameInput = function() {
    window.INPUT.pointerJustPressed = pointerJustPressedLatch;
    window.INPUT.pointerJustReleased = pointerJustReleasedLatch;
    pointerJustPressedLatch = false;
    pointerJustReleasedLatch = false;
  };
  window.__pfEndFrameInput = function() {
    for (let i = 0; i < keys.length; i++) {
      const k = keys[i];
      prevState[k] = !!window.INPUT[k];
      latchedPress[k] = false;
      latchedRelease[k] = false;
    }
    window.INPUT.pointerJustPressed = false;
    window.INPUT.pointerJustReleased = false;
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
    if (k) { window.__pfSetInput(k, true); e.preventDefault(); }
  });
  window.addEventListener('keyup', function(e) {
    const k = keyMap[e.code];
    if (k) { window.__pfSetInput(k, false); e.preventDefault(); }
  });

  function activeDisplayCanvas() {
    return !glCanvas.classList.contains('hidden') ? glCanvas : canvas;
  }
  function updatePointerCoords(clientX, clientY) {
    const rect = activeDisplayCanvas().getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    window.INPUT.pointerX = Math.max(0, Math.min(window.WIDTH, ((clientX - rect.left) / rect.width) * window.WIDTH));
    window.INPUT.pointerY = Math.max(0, Math.min(window.HEIGHT, ((clientY - rect.top) / rect.height) * window.HEIGHT));
  }
  function bindPointerEvents(el) {
    el.addEventListener('touchstart', function(e) {
      e.preventDefault();
      if (e.touches && e.touches.length > 0) {
        updatePointerCoords(e.touches[0].clientX, e.touches[0].clientY);
        if (!window.INPUT.pointerDown) pointerJustPressedLatch = true;
        window.INPUT.pointerDown = true;
      }
    }, { passive: false });
    el.addEventListener('touchmove', function(e) {
      e.preventDefault();
      if (e.touches && e.touches.length > 0) {
        updatePointerCoords(e.touches[0].clientX, e.touches[0].clientY);
        window.INPUT.pointerDown = true;
      }
    }, { passive: false });
    el.addEventListener('touchend', function(e) {
      e.preventDefault();
      if (!e.touches || e.touches.length === 0) {
        if (window.INPUT.pointerDown) pointerJustReleasedLatch = true;
        window.INPUT.pointerDown = false;
      }
    }, { passive: false });
    el.addEventListener('touchcancel', function() {
      if (window.INPUT.pointerDown) pointerJustReleasedLatch = true;
      window.INPUT.pointerDown = false;
    });
    el.addEventListener('mousedown', function(e) {
      updatePointerCoords(e.clientX, e.clientY);
      if (!window.INPUT.pointerDown) pointerJustPressedLatch = true;
      window.INPUT.pointerDown = true;
    });
  }
  bindPointerEvents(canvas);
  bindPointerEvents(glCanvas);
  window.addEventListener('mousemove', function(e) { if (window.INPUT.pointerDown) updatePointerCoords(e.clientX, e.clientY); });
  window.addEventListener('mouseup', function() {
    if (window.INPUT.pointerDown) pointerJustReleasedLatch = true;
    window.INPUT.pointerDown = false;
  });

  // Hardware-Accelerated WebGL 2D Shader Pipeline
  let gl = null, glProg = null, glTex = null, glReady = false;
  function initWebGlShader() {
    try {
      gl = glCanvas.getContext('webgl', { alpha: false, antialias: false }) || glCanvas.getContext('experimental-webgl');
      if (!gl) return false;
      const vsSrc = 'attribute vec2 a_pos; varying vec2 v_uv; void main() { v_uv = vec2(a_pos.x * 0.5 + 0.5, 0.5 - a_pos.y * 0.5); gl_Position = vec4(a_pos, 0.0, 1.0); }';
      const vs = gl.createShader(gl.VERTEX_SHADER);
      gl.shaderSource(vs, vsSrc);
      gl.compileShader(vs);
      const fs = gl.createShader(gl.FRAGMENT_SHADER);
      gl.shaderSource(fs, window.__PF_SHADER_SRC);
      gl.compileShader(fs);
      if (!gl.getShaderParameter(fs, gl.COMPILE_STATUS)) {
        const log = gl.getShaderInfoLog(fs) || 'Unknown GLSL compile error';
        notifyBridge('ERROR', 'Shader 编译报错: ' + log);
        return false;
      }
      glProg = gl.createProgram();
      gl.attachShader(glProg, vs);
      gl.attachShader(glProg, fs);
      gl.linkProgram(glProg);
      if (!gl.getProgramParameter(glProg, gl.LINK_STATUS)) {
        notifyBridge('ERROR', 'Shader 链接失败: ' + (gl.getProgramInfoLog(glProg) || ''));
        return false;
      }
      const buf = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, buf);
      gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1, 1,-1, -1,1, 1,1]), gl.STATIC_DRAW);
      const posLoc = gl.getAttribLocation(glProg, 'a_pos');
      gl.enableVertexAttribArray(posLoc);
      gl.vertexAttribPointer(posLoc, 2, gl.FLOAT, false, 0, 0);

      glTex = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, glTex);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
      glReady = true;
      return true;
    } catch (e) {
      notifyBridge('ERROR', 'WebGL Shader 初始化失败: ' + String(e));
      return false;
    }
  }

  function applyShaderVisibility() {
    if (window.__PF_SHADER_ENABLED && glReady) {
      canvas.classList.add('hidden');
      glCanvas.classList.remove('hidden');
    } else {
      glCanvas.classList.add('hidden');
      canvas.classList.remove('hidden');
    }
    fitCanvas();
  }

  if (window.__PF_SHADER_ENABLED) {
    initWebGlShader();
  }
  applyShaderVisibility();

  window.__pfSetShaderEnabled = function(enabled) {
    window.__PF_SHADER_ENABLED = !!enabled;
    if (window.__PF_SHADER_ENABLED && !glReady) {
      initWebGlShader();
    }
    applyShaderVisibility();
  };

  window.__pfRenderWebGlPass = function(elapsedSec) {
    if (!window.__PF_SHADER_ENABLED || !glReady || !gl || !glProg) return;
    gl.viewport(0, 0, glCanvas.width, glCanvas.height);
    gl.useProgram(glProg);
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, glTex);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, canvas);
    const uTex = gl.getUniformLocation(glProg, 'u_tex');
    if (uTex) gl.uniform1i(uTex, 0);
    const uTime = gl.getUniformLocation(glProg, 'u_time');
    if (uTime) gl.uniform1f(uTime, elapsedSec);
    const uRes = gl.getUniformLocation(glProg, 'u_resolution');
    if (uRes) gl.uniform2f(uRes, window.WIDTH, window.HEIGHT);
    const uPtr = gl.getUniformLocation(glProg, 'u_pointer');
    if (uPtr) gl.uniform2f(uPtr, window.INPUT.pointerX / window.WIDTH, window.INPUT.pointerY / window.HEIGHT);

    // Bind custom shader uniform defaults and live PARAMS overrides
    const defs = window.__PF_SHADER_UNIFORMS || {};
    for (const k in defs) {
      const loc = gl.getUniformLocation(glProg, k);
      if (loc) {
        const val = (window.PARAMS && typeof window.PARAMS[k] === 'number') ? window.PARAMS[k] : defs[k];
        gl.uniform1f(loc, val);
      }
    }
    for (const k in window.PARAMS) {
      if (!(k in defs)) {
        const loc = gl.getUniformLocation(glProg, k);
        if (loc && typeof window.PARAMS[k] === 'number') gl.uniform1f(loc, window.PARAMS[k]);
      }
    }
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  };

  const origLog = console.log;
  console.log = function(...args) { origLog.apply(console, args); notifyBridge('INFO', args.map(String).join(' ')); };
  const origErr = console.error;
  console.error = function(...args) { origErr.apply(console, args); notifyBridge('ERROR', args.map(String).join(' ')); };
  window.onerror = function(message, _src, line, col) {
    notifyBridge('ERROR', message + ' (line ' + line + ':' + col + ')');
    return true;
  };
  window.addEventListener('unhandledrejection', function(e) {
    notifyBridge('ERROR', e.reason ? String(e.reason) : 'Unhandled Promise rejection');
  });

${Engine2DJsCore.buildCoreScript()}

  window.__pfSetPhysicsDebug = function(enabled) {
    if (window.ENGINE && window.ENGINE.world) {
      window.ENGINE.world.showPhysicsDebug = !!enabled;
    }
  };
})();
</script>
<script>
$safeCode
</script>
<script>
(function() {
  try {
    if (typeof onInit === 'function') onInit();
  } catch (err) {
    if (window.__pfNotify) window.__pfNotify('ERROR', 'onInit error: ' + (err && err.message ? err.message : String(err)));
  }

  window.__pfPaused = false;
  window.__pfStepRequested = false;
  window.__pfFps = 60;
  window.__pfSetPaused = function(p) { window.__pfPaused = !!p; };
  window.__pfStepOnce = function() { window.__pfPaused = true; window.__pfStepRequested = true; };

  let startTime = performance.now();
  let lastTime = startTime;
  let fpsAccum = 0;
  let fpsFrames = 0;
  function frame(now) {
    const rawDt = (now - lastTime) / 1000;
    const dt = Math.min(0.05, Math.max(0.001, rawDt));
    lastTime = now;
    fpsAccum += rawDt;
    fpsFrames++;
    if (fpsAccum >= 0.45) {
      window.__pfFps = Math.max(1, Math.min(120, Math.round(fpsFrames / fpsAccum)));
      fpsAccum = 0;
      fpsFrames = 0;
    }

    const shouldStep = !window.__pfPaused || window.__pfStepRequested;
    const stepDt = window.__pfStepRequested ? 0.0167 : dt;
    window.__pfStepRequested = false;
    window.__pfLastDt = stepDt;
    try {
      if (shouldStep) {
        if (window.__pfBeginFrameInput) window.__pfBeginFrameInput();
        if (typeof onUpdate === 'function') onUpdate(stepDt);
        if (window.ENGINE) window.ENGINE.stepEngine(stepDt);
      }
      if (window.ENGINE && window.ENGINE.hasScene) window.ENGINE.renderScene(window.ctx);
      if (typeof onDraw === 'function') onDraw(window.ctx);
      if (window.__pfRenderWebGlPass) window.__pfRenderWebGlPass((now - startTime) / 1000);
      if (shouldStep && window.__pfEndFrameInput) window.__pfEndFrameInput();
    } catch (err) {
      if (window.__pfNotify) window.__pfNotify('ERROR', err && err.message ? err.message : String(err));
      return;
    }
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
})();
</script>
</body>
</html>
        """.trimIndent()
    }

    internal fun escapeHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
