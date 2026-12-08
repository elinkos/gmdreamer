package com.example.domain.runtime

import com.example.domain.model.EngineType
import com.example.domain.model.GameProject

data class CodeVerificationReport(
    val passed: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val referencedSprites: Set<String>,
    val missingSprites: Set<String>
) {
    fun toAgentObservation(): String = buildString {
        if (passed && warnings.isEmpty()) {
            append("VERIFY_OK: Defold 2D 脚本与 .fp 着色器静态校验全部通过，标准 API 与括号匹配正常，所有工厂/精灵引用均已存在。")
        } else {
            append(if (passed) "VERIFY_WARN:\n" else "VERIFY_FAILED:\n")
            if (errors.isNotEmpty()) {
                append("错误（必须修复）：\n")
                errors.forEach { append("- ").append(it).append('\n') }
            }
            if (warnings.isNotEmpty()) {
                append("建议优化：\n")
                warnings.forEach { append("- ").append(it).append('\n') }
            }
        }
    }
}

/**
 * Pure-Kotlin static verifier for official Defold 2D Lua (`.script` + `.fp`),
 * plus legacy Godot 4 / HTML5 JS projects.
 */
object GameCodeVerifier {

    private val jsLifecycleChecks = listOf(
        "onInit" to Regex("""\bfunction\s+onInit\s*\(|\b(const|let|var)\s+onInit\s*="""),
        "onUpdate" to Regex("""\bfunction\s+onUpdate\s*\(|\b(const|let|var)\s+onUpdate\s*="""),
        "onDraw" to Regex("""\bfunction\s+onDraw\s*\(|\b(const|let|var)\s+onDraw\s*=""")
    )

    private val forbiddenJsGlobals = listOf("WIDTH", "HEIGHT", "ctx", "canvas", "INPUT", "PARAMS")
    private val drawSpriteRegex = Regex("""(?:drawSprite|draw_sprite)\s*\(\s*['"]([a-zA-Z0-9_\-]+)['"]""")
    private val factoryCreateRegex = Regex("""factory\.create\s*\(\s*['"][^'"]*#([a-zA-Z0-9_\-]+)_factory['"]""")
    private val requireLuaRegex = Regex("""\brequire\s*\(\s*['"]([a-zA-Z0-9_./\-]+)['"]\s*\)""")
    private val builtinLuaModules = setOf("math", "string", "table", "os", "io", "coroutine", "bit", "debug", "utf8", "package")

    fun verify(project: GameProject): CodeVerificationReport {
        val code = project.code
        val engine = project.resolvedEngineType
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (code.isBlank()) {
            return CodeVerificationReport(
                passed = false,
                errors = listOf("游戏源码为空，请先调用 write_code 编写完整代码。"),
                warnings = emptyList(),
                referencedSprites = emptySet(),
                missingSprites = emptySet()
            )
        }

        when (engine) {
            EngineType.DEFOLD_2D -> verifyDefoldLua(code, errors, warnings)
            EngineType.GODOT_2D -> verifyGodotGd(code, errors)
            EngineType.HTML5_JS -> verifyJs(code, errors)
        }

        val scene = project.parsedScene2D()
        if (engine == EngineType.DEFOLD_2D) {
            verifyDefoldLuaModules(code, scene.luaModules, errors)
        }
        if (scene.world.shaderEnabled && project.shaderCode.isNotBlank()) {
            verifyShader(project.shaderCode, engine, errors)
        }

        val availableSprites = project.sprites.map { it.name }.toSet()
        val referencedSprites = if (engine == EngineType.DEFOLD_2D) {
            factoryCreateRegex.findAll(code).map { it.groupValues[1] }.toSet()
        } else {
            drawSpriteRegex.findAll(code).map { it.groupValues[1] }.toSet()
        }
        val missingSprites = referencedSprites - availableSprites
        if (missingSprites.isNotEmpty()) {
            errors.add(
                if (engine == EngineType.DEFOLD_2D) {
                    "factory.create 引用了不存在的精灵工厂原型：${missingSprites.joinToString(", ")}。" +
                        "请先调用 create_sprite 创建同名精灵，或改为已有精灵（${availableSprites.joinToString(", ").ifBlank { "无" }}）。"
                } else {
                    "代码调用了不存在的精灵：${missingSprites.joinToString(", ")}。" +
                        "请调用 create_sprite 创建它们，或改为已有精灵（${availableSprites.joinToString(", ").ifBlank { "无" }}）。"
                }
            )
        }

        if (project.tunableParams.isEmpty()) {
            warnings.add("尚未配置任何可调参数滑块，建议调用 update_params 并声明对应的 go.property。")
        } else if (engine == EngineType.HTML5_JS) {
            val unusedParams = project.tunableParams.filter { p ->
                !code.contains("PARAMS.${p.key}") && !code.contains("PARAMS['${p.key}']") && !code.contains("PARAMS[\"${p.key}\"]")
            }
            if (unusedParams.isNotEmpty()) {
                warnings.add("以下滑块参数在代码中未被读取：${unusedParams.joinToString(", ") { it.key }}。")
            }
        }

        return CodeVerificationReport(
            passed = errors.isEmpty(),
            errors = errors,
            warnings = warnings,
            referencedSprites = referencedSprites,
            missingSprites = missingSprites
        )
    }

    private fun verifyDefoldLua(
        code: String,
        errors: MutableList<String>,
        warnings: MutableList<String>
    ) {
        val hasUpdate = Regex("""\bfunction\s+update\s*\(""").containsMatchIn(code)
        if (!hasUpdate) {
            errors.add("Defold Lua 脚本缺少 `function update(self, dt)` 主循环。")
        }

        val nonOfficialCalls = listOf(
            Regex("""\bfunction\s+draw\s*\(""") to "`function draw(self)`",
            Regex("""\bdraw_rect\s*\(""") to "`draw_rect()`",
            Regex("""\bdraw_sprite\s*\(""") to "`draw_sprite()`",
            Regex("""\bdraw_string\s*\(""") to "`draw_string()`",
            Regex("""\bnew_list\s*\(""") to "`new_list()`"
        )
        for ((regex, label) in nonOfficialCalls) {
            if (regex.containsMatchIn(code)) {
                errors.add(
                    "检测到非官方 Defold API $label！请使用纯正 Defold 官方 API（用 `{}` 替代 new_list，用 `factory.create` + `go.set_position` 替代 draw_sprite/draw_rect，用 `label.set_text` 替代 draw_string），确保导出到桌面版 Defold 可直接运行。"
                )
            }
        }

        if (Regex("""\bWIDTH\b|\bHEIGHT\b""").containsMatchIn(code)) {
            warnings.add("建议使用官方 `sys.get_config_int(\"display.width\", 360)` 与 `display.height` 获取画幅尺寸，而非全局变量 WIDTH/HEIGHT。")
        }

        val transpiled = ScriptTranspiler.transpileDefoldLua(code)
        checkBracketBalance(transpiled)?.let {
            errors.add("Defold Lua 块结构（if/for/function 与 end）不匹配：$it")
        }
    }

    private fun verifyDefoldLuaModules(
        mainCode: String,
        luaModules: Map<String, String>,
        errors: MutableList<String>
    ) {
        val normalizedKeys = luaModules.keys.map { it.removePrefix("/").removeSuffix(".lua").replace('/', '.') }.toSet()

        fun checkRequiresIn(sourceLabel: String, src: String) {
            for (m in requireLuaRegex.findAll(src)) {
                val reqKey = m.groupValues[1].removePrefix("/").removeSuffix(".lua").replace('/', '.')
                if (reqKey in builtinLuaModules) continue
                if (reqKey !in normalizedKeys) {
                    errors.add(
                        "$sourceLabel 中 require(\"$reqKey\") 引用了不存在的 Lua 模块。请调用 write_lua_module 创建 `$reqKey`（已有模块：${normalizedKeys.joinToString(", ").ifBlank { "无" }}）。"
                    )
                }
            }
        }

        checkRequiresIn("main/game.script", mainCode)
        for ((modKey, modSrc) in luaModules) {
            val fileLabel = "${modKey.replace('.', '/')}.lua"
            val transpiled = ScriptTranspiler.transpileLuaModule(modSrc)
            checkBracketBalance(transpiled)?.let {
                errors.add("Lua 模块 `$fileLabel` 语法块结构不匹配：$it")
            }
            checkRequiresIn(fileLabel, modSrc)
        }
    }

    private fun verifyJs(code: String, errors: MutableList<String>) {
        val stripped = stripStringsAndComments(code)
        for ((fnName, regex) in jsLifecycleChecks) {
            if (!regex.containsMatchIn(stripped)) {
                errors.add("缺少必需的引擎生命周期函数 `$fnName`。")
            }
        }
        for (globalName in forbiddenJsGlobals) {
            val redeclareRegex = Regex("""\b(let|const|var)\s+$globalName\b""")
            if (redeclareRegex.containsMatchIn(stripped)) {
                errors.add("禁止重新声明引擎内置全局变量 `$globalName`，请直接使用它。")
            }
        }
        if (Regex("""\b(alert|confirm|prompt)\s*\(""").containsMatchIn(stripped)) {
            errors.add("禁止调用 alert/confirm/prompt，请使用 ctx.fillText 在画布中绘制提示。")
        }
        if (Regex("""\blocalStorage\b""").containsMatchIn(stripped)) {
            errors.add("禁止使用 localStorage（沙盒 WebView 中可能报错），请改用内存变量。")
        }
        checkBracketBalance(code)?.let { errors.add(it) }
    }

    private fun verifyGodotGd(code: String, errors: MutableList<String>) {
        val hasLoop = Regex("""\bfunc\s+(_process|_physics_process)\s*\(""").containsMatchIn(code)
        if (!hasLoop) {
            errors.add("Godot 4 GDScript 缺少 `func _physics_process(delta):` 或 `func _process(delta):` 主循环。")
        }
        val transpiled = ScriptTranspiler.transpileGdScript(code)
        checkBracketBalance(transpiled)?.let {
            errors.add("GDScript 缩进或括号结构异常：$it")
        }
    }

    private fun verifyShader(shaderCode: String, engine: EngineType, errors: MutableList<String>) {
        checkBracketBalance(shaderCode)?.let {
            errors.add("Shader 着色器括号不匹配：$it")
        }
        when (engine) {
            EngineType.GODOT_2D -> {
                if (!shaderCode.contains("void fragment()")) {
                    errors.add("Godot `.gdshader` 缺少 `void fragment()` 入口函数。")
                }
            }
            EngineType.DEFOLD_2D, EngineType.HTML5_JS -> {
                if (!shaderCode.contains("void main")) {
                    errors.add("Defold `.fp` 着色器缺少 `void main()` 入口函数。")
                }
            }
        }
    }

    private fun stripStringsAndComments(code: String): String {
        val sb = StringBuilder(code.length)
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            val next = if (i + 1 < n) code[i + 1] else '\u0000'
            when {
                c == '/' && next == '/' -> {
                    i += 2
                    while (i < n && code[i] != '\n') i++
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) i++
                    i += 2
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val quote = c
                    sb.append(' ')
                    i++
                    while (i < n && code[i] != quote) {
                        if (code[i] == '\\') i++
                        i++
                    }
                    if (i < n) i++
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun checkBracketBalance(code: String): String? {
        val stack = ArrayDeque<Char>()
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            val next = if (i + 1 < n) code[i + 1] else '\u0000'
            when {
                c == '/' && next == '/' -> {
                    i += 2
                    while (i < n && code[i] != '\n') i++
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) i++
                    i += 2
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val quote = c
                    i++
                    while (i < n && code[i] != quote) {
                        if (code[i] == '\\') i++
                        i++
                    }
                    if (i >= n) return "存在未闭合的字符串引号 ($quote)。"
                    i++
                }
                c == '{' || c == '(' || c == '[' -> {
                    stack.addLast(c)
                    i++
                }
                c == '}' || c == ')' || c == ']' -> {
                    val expected = when (c) {
                        '}' -> '{'
                        ')' -> '('
                        else -> '['
                    }
                    if (stack.isEmpty() || stack.removeLast() != expected) {
                        return "检测到多余或错配的闭合符号 `$c`，请检查代码语法。"
                    }
                    i++
                }
                else -> i++
            }
        }
        return if (stack.isNotEmpty()) {
            "检测到未闭合的符号 `${stack.last()}`，请检查代码是否被截断或缺少括号。"
        } else {
            null
        }
    }
}
