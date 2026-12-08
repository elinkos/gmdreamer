package com.example.domain.runtime

import com.example.domain.model.EngineType

enum class ShaderPreset(val wireId: String, val labelZh: String, val descZh: String) {
    NONE("none", "原画直出", "无后处理，原汁原味像素渲染"),
    NEON_BLOOM("neon_bloom", "霓虹辉光", "高亮像素柔和泛光，赛博街机质感"),
    CRT_SCANLINE("crt", "CRT 街机", "复古扫描线 + 轻微暗角 + 荧光微光"),
    WATER_WAVE("water_wave", "水波折射", "动态波纹扭曲与青蓝水光折射"),
    CHROMATIC("chromatic", "故障色散", "RGB 三色通道偏移 + 脉冲闪烁"),
    RETRO_VIGNETTE("vignette_retro", "暖调暗角", "胶片对比度 + 四周柔和暗角")
}

data class CompiledShaderResult(
    val fragmentGlsl: String,
    val uniformDefaults: Map<String, Double>
)

/**
 * Deterministic (zero-AI) 2D Fragment Shader compiler for hardware-accelerated WebGL.
 * Supports:
 * - Godot 4 `.gdshader` (`shader_type canvas_item;`, `UV`, `TIME`, `TEXTURE`, `TEXTURE_PIXEL_SIZE`, `COLOR`)
 * - Defold `.fp` GLSL ES (`var_texcoord0`, `texture_sampler`, `tint`, `time`, `gl_FragColor`)
 * - Standard WebGL GLSL ES (`v_uv`, `u_tex`, `u_time`, `u_resolution`, `gl_FragColor`)
 */
object ShaderCompiler {

    fun presetSource(preset: ShaderPreset, engine: EngineType): String = when (engine) {
        EngineType.GODOT_2D -> godotPreset(preset)
        EngineType.DEFOLD_2D -> defoldPreset(preset)
        EngineType.HTML5_JS -> glslPreset(preset)
    }

    fun compileToWebGlFragment(rawSource: String, engine: EngineType): CompiledShaderResult {
        val trimmed = rawSource.trim()
        if (trimmed.isBlank()) {
            return CompiledShaderResult(passthroughGlsl(), emptyMap())
        }
        return when {
            trimmed.contains("shader_type") || trimmed.contains("void fragment()") || engine == EngineType.GODOT_2D ->
                compileGodotCanvasItem(trimmed)
            trimmed.contains("var_texcoord0") || trimmed.contains("texture_sampler") || engine == EngineType.DEFOLD_2D ->
                compileDefoldFp(trimmed)
            else ->
                compileRawGlsl(trimmed)
        }
    }

    private fun compileGodotCanvasItem(src: String): CompiledShaderResult {
        val defaults = LinkedHashMap<String, Double>()
        val extraUniforms = mutableListOf<String>()
        val bodyLines = mutableListOf<String>()

        val uniformRegex = Regex(
            """^\s*uniform\s+(float|int|vec2|vec3|vec4)\s+([a-zA-Z_][a-zA-Z0-9_]*)\s*(?::[^=;]+)?(?:\s*=\s*([^;]+))?\s*;"""
        )

        val lines = src.lines()
        for (line in lines) {
            val trim = line.trim()
            if (trim.startsWith("shader_type") || trim.startsWith("render_mode")) {
                continue
            }
            val uMatch = uniformRegex.find(line)
            if (uMatch != null) {
                val type = uMatch.groupValues[1]
                val name = uMatch.groupValues[2]
                val defaultExpr = uMatch.groupValues[3].trim()
                if (name !in reservedUniformNames) {
                    extraUniforms.add("uniform $type $name;")
                    if (type == "float" || type == "int") {
                        defaultExpr.toDoubleOrNull()?.let { defaults[name] = it }
                    }
                }
                continue
            }
            bodyLines.add(line)
        }

        var code = bodyLines.joinToString("\n")
        // Map Godot 4 canvas_item built-ins to WebGL 1.0 GLSL
        code = code.replace(Regex("""\btexture\s*\(\s*TEXTURE\s*,"""), "texture2D(u_tex,")
        code = code.replace(Regex("""\btexture\s*\(\s*SCREEN_TEXTURE\s*,"""), "texture2D(u_tex,")
        code = code.replace(Regex("""\bTEXTURE_PIXEL_SIZE\b"""), "(1.0 / max(u_resolution, vec2(1.0)))")
        code = code.replace(Regex("""\bSCREEN_PIXEL_SIZE\b"""), "(1.0 / max(u_resolution, vec2(1.0)))")
        code = code.replace(Regex("""\bSCREEN_UV\b"""), "v_uv")
        code = code.replace(Regex("""\bUV\b"""), "v_uv")
        code = code.replace(Regex("""\bTIME\b"""), "u_time")
        code = code.replace(Regex("""\bCOLOR\b"""), "pf_color")
        code = code.replace(Regex("""\bvoid\s+fragment\s*\(\s*\)"""), "void pf_fragment()")

        val hasFragment = code.contains("void pf_fragment()")
        val finalGlsl = buildString {
            appendLine("precision mediump float;")
            appendLine("varying vec2 v_uv;")
            appendLine("uniform sampler2D u_tex;")
            appendLine("uniform float u_time;")
            appendLine("uniform vec2 u_resolution;")
            appendLine("uniform vec2 u_pointer;")
            extraUniforms.forEach { appendLine(it) }
            appendLine("vec4 pf_color;")
            appendLine()
            if (hasFragment) {
                appendLine(code)
                appendLine()
                appendLine("void main() {")
                appendLine("  pf_color = texture2D(u_tex, v_uv);")
                appendLine("  pf_fragment();")
                appendLine("  gl_FragColor = pf_color;")
                appendLine("}")
            } else {
                appendLine("void main() { gl_FragColor = texture2D(u_tex, v_uv); }")
            }
        }
        return CompiledShaderResult(finalGlsl, defaults)
    }

    private fun compileDefoldFp(src: String): CompiledShaderResult {
        val defaults = LinkedHashMap<String, Double>()
        val extraUniforms = mutableListOf<String>()
        val filteredLines = mutableListOf<String>()

        val uniformRegex = Regex(
            """^\s*uniform\s+(?:lowp|mediump|highp)?\s*(float|vec2|vec3|vec4|sampler2D)\s+([a-zA-Z_][a-zA-Z0-9_]*)\s*;"""
        )

        for (line in src.lines()) {
            val t = line.trim()
            if (t.startsWith("precision ") || t.startsWith("varying ")) continue
            val uMatch = uniformRegex.find(line)
            if (uMatch != null) {
                val type = uMatch.groupValues[1]
                val name = uMatch.groupValues[2]
                if (name == "texture_sampler" || name == "tint" || name == "time" || name in reservedUniformNames) {
                    continue
                }
                extraUniforms.add("uniform $type $name;")
                continue
            }
            filteredLines.add(line)
        }

        var body = filteredLines.joinToString("\n")
        body = body.replace(Regex("""\bvar_texcoord0\b"""), "v_uv")
        body = body.replace(Regex("""\btexture_sampler\b"""), "u_tex")
        body = body.replace(Regex("""\btint\b"""), "vec4(1.0, 1.0, 1.0, 1.0)")
        body = body.replace(Regex("""\btime\.x\b"""), "u_time")
        body = body.replace(Regex("""\btime\.y\b"""), "u_resolution.x")
        body = body.replace(Regex("""\btime\.z\b"""), "u_resolution.y")
        body = body.replace(Regex("""\btexture\s*\("""), "texture2D(")

        val finalGlsl = buildString {
            appendLine("precision mediump float;")
            appendLine("varying vec2 v_uv;")
            appendLine("uniform sampler2D u_tex;")
            appendLine("uniform float u_time;")
            appendLine("uniform vec2 u_resolution;")
            appendLine("uniform vec2 u_pointer;")
            extraUniforms.forEach { appendLine(it) }
            appendLine()
            if (body.contains("void main")) {
                appendLine(body)
            } else {
                appendLine("void main() { gl_FragColor = texture2D(u_tex, v_uv); }")
            }
        }
        return CompiledShaderResult(finalGlsl, defaults)
    }

    private fun compileRawGlsl(src: String): CompiledShaderResult {
        val hasPrecision = src.contains("precision ")
        val hasMain = src.contains("void main")
        val normalized = src.replace(Regex("""\btexture\s*\("""), "texture2D(")
        val glsl = if (hasMain) {
            if (hasPrecision) normalized
            else "precision mediump float;\n$normalized"
        } else {
            passthroughGlsl()
        }
        return CompiledShaderResult(glsl, emptyMap())
    }

    fun passthroughGlsl(): String = """
precision mediump float;
varying vec2 v_uv;
uniform sampler2D u_tex;
uniform float u_time;
uniform vec2 u_resolution;
void main() {
  gl_FragColor = texture2D(u_tex, v_uv);
}
    """.trimIndent()

    private val reservedUniformNames = setOf("u_tex", "u_time", "u_resolution", "u_pointer")

    private fun godotPreset(preset: ShaderPreset): String = when (preset) {
        ShaderPreset.NONE -> """
shader_type canvas_item;

void fragment() {
    COLOR = texture(TEXTURE, UV);
}
        """.trimIndent()

        ShaderPreset.NEON_BLOOM -> """
shader_type canvas_item;

uniform float bloom_strength : hint_range(0.0, 2.0) = 0.65;

void fragment() {
    vec2 px = TEXTURE_PIXEL_SIZE * 2.0;
    vec4 base = texture(TEXTURE, UV);
    vec4 glow = vec4(0.0);
    glow += texture(TEXTURE, UV + vec2(px.x, 0.0));
    glow += texture(TEXTURE, UV - vec2(px.x, 0.0));
    glow += texture(TEXTURE, UV + vec2(0.0, px.y));
    glow += texture(TEXTURE, UV - vec2(0.0, px.y));
    glow *= 0.25;
    float lum = dot(glow.rgb, vec3(0.299, 0.587, 0.114));
    vec3 bloom = glow.rgb * smoothstep(0.32, 0.9, lum) * bloom_strength;
    COLOR = vec4(base.rgb + bloom, base.a);
}
        """.trimIndent()

        ShaderPreset.CRT_SCANLINE -> """
shader_type canvas_item;

uniform float scanline_alpha : hint_range(0.0, 0.5) = 0.22;

void fragment() {
    vec2 uv = UV;
    vec4 col = texture(TEXTURE, uv);
    float scan = sin(uv.y * 540.0 + TIME * 4.0) * 0.5 + 0.5;
    col.rgb *= 1.0 - scan * scanline_alpha;
    vec2 d = uv - 0.5;
    float vig = 1.0 - dot(d, d) * 0.72;
    COLOR = vec4(col.rgb * clamp(vig, 0.45, 1.0), col.a);
}
        """.trimIndent()

        ShaderPreset.WATER_WAVE -> """
shader_type canvas_item;

uniform float wave_amp : hint_range(0.0, 0.03) = 0.006;

void fragment() {
    vec2 uv = UV;
    uv.x += sin(uv.y * 26.0 + TIME * 4.2) * wave_amp;
    uv.y += cos(uv.x * 20.0 + TIME * 3.1) * wave_amp * 0.7;
    vec4 col = texture(TEXTURE, clamp(uv, 0.002, 0.998));
    col.rgb += vec3(0.0, 0.04, 0.08) * (0.5 + 0.5 * sin(uv.y * 18.0 + TIME * 3.0));
    COLOR = col;
}
        """.trimIndent()

        ShaderPreset.CHROMATIC -> """
shader_type canvas_item;

uniform float shift : hint_range(0.0, 0.02) = 0.0045;

void fragment() {
    float pulse = shift * (0.65 + 0.35 * sin(TIME * 8.0));
    float r = texture(TEXTURE, clamp(UV + vec2(pulse, 0.0), 0.0, 1.0)).r;
    float g = texture(TEXTURE, UV).g;
    float b = texture(TEXTURE, clamp(UV - vec2(pulse, 0.0), 0.0, 1.0)).b;
    COLOR = vec4(r, g, b, 1.0);
}
        """.trimIndent()

        ShaderPreset.RETRO_VIGNETTE -> """
shader_type canvas_item;

void fragment() {
    vec4 col = texture(TEXTURE, UV);
    col.rgb = pow(max(col.rgb, vec3(0.0)), vec3(0.95)) * vec3(1.05, 1.0, 0.92);
    float dist = distance(UV, vec2(0.5));
    col.rgb *= smoothstep(0.88, 0.25, dist);
    COLOR = col;
}
        """.trimIndent()
    }

    private fun defoldPreset(preset: ShaderPreset): String = when (preset) {
        ShaderPreset.NONE -> """
varying mediump vec2 var_texcoord0;
uniform lowp sampler2D texture_sampler;
uniform lowp vec4 tint;

void main() {
    gl_FragColor = texture2D(texture_sampler, var_texcoord0.xy) * tint;
}
        """.trimIndent()

        ShaderPreset.NEON_BLOOM -> """
varying mediump vec2 var_texcoord0;
uniform lowp sampler2D texture_sampler;
uniform lowp vec4 tint;
uniform lowp vec4 time;

void main() {
    vec2 px = vec2(2.0 / max(time.y, 1.0), 2.0 / max(time.z, 1.0));
    vec4 base = texture2D(texture_sampler, var_texcoord0.xy);
    vec4 glow = (
        texture2D(texture_sampler, var_texcoord0.xy + vec2(px.x, 0.0)) +
        texture2D(texture_sampler, var_texcoord0.xy - vec2(px.x, 0.0)) +
        texture2D(texture_sampler, var_texcoord0.xy + vec2(0.0, px.y)) +
        texture2D(texture_sampler, var_texcoord0.xy - vec2(0.0, px.y))
    ) * 0.25;
    float lum = dot(glow.rgb, vec3(0.299, 0.587, 0.114));
    gl_FragColor = vec4(base.rgb + glow.rgb * smoothstep(0.32, 0.9, lum) * 0.65, base.a) * tint;
}
        """.trimIndent()

        ShaderPreset.CRT_SCANLINE -> """
varying mediump vec2 var_texcoord0;
uniform lowp sampler2D texture_sampler;
uniform lowp vec4 tint;
uniform lowp vec4 time;

void main() {
    vec2 uv = var_texcoord0.xy;
    vec4 col = texture2D(texture_sampler, uv);
    float scan = sin(uv.y * 540.0 + time.x * 4.0) * 0.5 + 0.5;
    col.rgb *= 1.0 - scan * 0.22;
    vec2 d = uv - 0.5;
    float vig = 1.0 - dot(d, d) * 0.72;
    gl_FragColor = vec4(col.rgb * clamp(vig, 0.45, 1.0), col.a) * tint;
}
        """.trimIndent()

        ShaderPreset.WATER_WAVE -> """
varying mediump vec2 var_texcoord0;
uniform lowp sampler2D texture_sampler;
uniform lowp vec4 tint;
uniform lowp vec4 time;

void main() {
    vec2 uv = var_texcoord0.xy;
    uv.x += sin(uv.y * 26.0 + time.x * 4.2) * 0.006;
    uv.y += cos(uv.x * 20.0 + time.x * 3.1) * 0.004;
    vec4 col = texture2D(texture_sampler, clamp(uv, 0.002, 0.998));
    col.rgb += vec3(0.0, 0.04, 0.08) * (0.5 + 0.5 * sin(uv.y * 18.0 + time.x * 3.0));
    gl_FragColor = col * tint;
}
        """.trimIndent()

        ShaderPreset.CHROMATIC -> """
varying mediump vec2 var_texcoord0;
uniform lowp sampler2D texture_sampler;
uniform lowp vec4 tint;
uniform lowp vec4 time;

void main() {
    float pulse = 0.0045 * (0.65 + 0.35 * sin(time.x * 8.0));
    float r = texture2D(texture_sampler, clamp(var_texcoord0.xy + vec2(pulse, 0.0), 0.0, 1.0)).r;
    float g = texture2D(texture_sampler, var_texcoord0.xy).g;
    float b = texture2D(texture_sampler, clamp(var_texcoord0.xy - vec2(pulse, 0.0), 0.0, 1.0)).b;
    gl_FragColor = vec4(r, g, b, 1.0) * tint;
}
        """.trimIndent()

        ShaderPreset.RETRO_VIGNETTE -> """
varying mediump vec2 var_texcoord0;
uniform lowp sampler2D texture_sampler;
uniform lowp vec4 tint;

void main() {
    vec4 col = texture2D(texture_sampler, var_texcoord0.xy);
    col.rgb = pow(max(col.rgb, vec3(0.0)), vec3(0.95)) * vec3(1.05, 1.0, 0.92);
    float dist = distance(var_texcoord0.xy, vec2(0.5));
    col.rgb *= smoothstep(0.88, 0.25, dist);
    gl_FragColor = col * tint;
}
        """.trimIndent()
    }

    private fun glslPreset(preset: ShaderPreset): String = when (preset) {
        ShaderPreset.NONE -> passthroughGlsl()
        ShaderPreset.NEON_BLOOM -> """
precision mediump float;
varying vec2 v_uv;
uniform sampler2D u_tex;
uniform float u_time;
uniform vec2 u_resolution;

void main() {
    vec2 px = 2.0 / max(u_resolution, vec2(1.0));
    vec4 base = texture2D(u_tex, v_uv);
    vec4 glow = (
        texture2D(u_tex, v_uv + vec2(px.x, 0.0)) +
        texture2D(u_tex, v_uv - vec2(px.x, 0.0)) +
        texture2D(u_tex, v_uv + vec2(0.0, px.y)) +
        texture2D(u_tex, v_uv - vec2(0.0, px.y))
    ) * 0.25;
    float lum = dot(glow.rgb, vec3(0.299, 0.587, 0.114));
    gl_FragColor = vec4(base.rgb + glow.rgb * smoothstep(0.32, 0.9, lum) * 0.65, base.a);
}
        """.trimIndent()

        ShaderPreset.CRT_SCANLINE -> """
precision mediump float;
varying vec2 v_uv;
uniform sampler2D u_tex;
uniform float u_time;
uniform vec2 u_resolution;

void main() {
    vec4 col = texture2D(u_tex, v_uv);
    float scan = sin(v_uv.y * 540.0 + u_time * 4.0) * 0.5 + 0.5;
    col.rgb *= 1.0 - scan * 0.22;
    vec2 d = v_uv - 0.5;
    float vig = 1.0 - dot(d, d) * 0.72;
    gl_FragColor = vec4(col.rgb * clamp(vig, 0.45, 1.0), col.a);
}
        """.trimIndent()

        ShaderPreset.WATER_WAVE -> """
precision mediump float;
varying vec2 v_uv;
uniform sampler2D u_tex;
uniform float u_time;
uniform vec2 u_resolution;

void main() {
    vec2 uv = v_uv;
    uv.x += sin(uv.y * 26.0 + u_time * 4.2) * 0.006;
    uv.y += cos(uv.x * 20.0 + u_time * 3.1) * 0.004;
    vec4 col = texture2D(u_tex, clamp(uv, 0.002, 0.998));
    col.rgb += vec3(0.0, 0.04, 0.08) * (0.5 + 0.5 * sin(uv.y * 18.0 + u_time * 3.0));
    gl_FragColor = col;
}
        """.trimIndent()

        ShaderPreset.CHROMATIC -> """
precision mediump float;
varying vec2 v_uv;
uniform sampler2D u_tex;
uniform float u_time;
uniform vec2 u_resolution;

void main() {
    float pulse = 0.0045 * (0.65 + 0.35 * sin(u_time * 8.0));
    float r = texture2D(u_tex, clamp(v_uv + vec2(pulse, 0.0), 0.0, 1.0)).r;
    float g = texture2D(u_tex, v_uv).g;
    float b = texture2D(u_tex, clamp(v_uv - vec2(pulse, 0.0), 0.0, 1.0)).b;
    gl_FragColor = vec4(r, g, b, 1.0);
}
        """.trimIndent()

        ShaderPreset.RETRO_VIGNETTE -> """
precision mediump float;
varying vec2 v_uv;
uniform sampler2D u_tex;
uniform float u_time;
uniform vec2 u_resolution;

void main() {
    vec4 col = texture2D(u_tex, v_uv);
    col.rgb = pow(max(col.rgb, vec3(0.0)), vec3(0.95)) * vec3(1.05, 1.0, 0.92);
    float dist = distance(v_uv, vec2(0.5));
    col.rgb *= smoothstep(0.88, 0.25, dist);
    gl_FragColor = col;
}
        """.trimIndent()
    }
}
