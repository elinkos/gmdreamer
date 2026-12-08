package com.example.domain.runtime

import com.example.domain.model.EngineType

/**
 * Deterministic (zero-AI) transpilers that execute genuine Defold Lua 5.1 (`.script` / `.lua`)
 * and legacy Godot 4 GDScript (`.gd`) directly on the PocketForge 2D Engine runtime.
 */
object ScriptTranspiler {

    fun transpileToRuntimeJs(source: String, engineType: EngineType): String = when (engineType) {
        EngineType.HTML5_JS -> source
        EngineType.GODOT_2D -> transpileGdScript(source)
        EngineType.DEFOLD_2D -> transpileDefoldLua(source)
    }

    /**
     * Converts Godot 4 GDScript (`.gd`) into executable JS bound to the `GD` 2D engine shim.
     */
    fun transpileGdScript(gdSource: String): String {
        val out = StringBuilder(gdSource.length + 512)
        val indentStack = ArrayDeque<Int>()
        indentStack.addLast(0)

        val exportVars = mutableListOf<String>()
        val rawLines = gdSource.replace("\r\n", "\n").split('\n')

        fun closeBlocksTo(targetIndent: Int) {
            while (indentStack.size > 1 && indentStack.last() > targetIndent) {
                indentStack.removeLast()
                out.append("  ".repeat(indentStack.size - 1)).append("}\n")
            }
        }

        for (rawLine in rawLines) {
            val cleaned = stripHashComment(rawLine)
            if (cleaned.isBlank()) continue

            val indent = countLeadingSpaces(cleaned)
            val trimmed = cleaned.trim()

            if (trimmed.startsWith("extends ") || trimmed.startsWith("class_name ") || trimmed.startsWith("signal ")) {
                continue
            }

            closeBlocksTo(indent)
            val pad = "  ".repeat(indentStack.size - 1)

            when {
                trimmed == "pass" -> out.append(pad).append("/* pass */\n")
                trimmed.startsWith("@export ") -> {
                    val afterExport = trimmed.removePrefix("@export").trim()
                    val decl = parseGdVarDecl(afterExport, isConst = false, isExport = true)
                    if (decl != null) {
                        exportVars.add(decl.first)
                        out.append(pad).append(decl.second).append('\n')
                    }
                }
                trimmed.startsWith("var ") -> {
                    val decl = parseGdVarDecl(trimmed, isConst = false, isExport = false)
                    if (decl != null) out.append(pad).append(decl.second).append('\n')
                }
                trimmed.startsWith("const ") -> {
                    val decl = parseGdVarDecl(trimmed, isConst = true, isExport = false)
                    if (decl != null) out.append(pad).append(decl.second).append('\n')
                }
                trimmed.startsWith("func ") && trimmed.endsWith(":") -> {
                    val sig = trimmed.removePrefix("func ").removeSuffix(":").trim()
                    val noRet = sig.substringBefore("->").trim()
                    val fnName = noRet.substringBefore("(").trim()
                    val paramsRaw = noRet.substringAfter("(", "").substringBeforeLast(")", "")
                    val paramsClean = paramsRaw.split(",")
                        .mapNotNull { p ->
                            val cleanP = p.trim()
                            if (cleanP.isBlank()) null
                            else {
                                val nameAndType = cleanP.substringBefore("=").trim()
                                val defaultVal = if ('=' in cleanP) " = " + translateGdExpr(cleanP.substringAfter("=").trim()) else ""
                                val pName = nameAndType.substringBefore(":").trim()
                                pName + defaultVal
                            }
                        }.joinToString(", ")
                    out.append(pad).append("function ").append(fnName).append("(").append(paramsClean).append(") {\n")
                    indentStack.addLast(indent + 1)
                }
                trimmed.startsWith("if ") && trimmed.endsWith(":") -> {
                    val cond = translateGdExpr(trimmed.removePrefix("if ").removeSuffix(":").trim())
                    out.append(pad).append("if (").append(cond).append(") {\n")
                    indentStack.addLast(indent + 1)
                }
                trimmed.startsWith("elif ") && trimmed.endsWith(":") -> {
                    val cond = translateGdExpr(trimmed.removePrefix("elif ").removeSuffix(":").trim())
                    out.append(pad).append("else if (").append(cond).append(") {\n")
                    indentStack.addLast(indent + 1)
                }
                trimmed == "else:" -> {
                    out.append(pad).append("else {\n")
                    indentStack.addLast(indent + 1)
                }
                trimmed.startsWith("while ") && trimmed.endsWith(":") -> {
                    val cond = translateGdExpr(trimmed.removePrefix("while ").removeSuffix(":").trim())
                    out.append(pad).append("while (").append(cond).append(") {\n")
                    indentStack.addLast(indent + 1)
                }
                trimmed.startsWith("for ") && trimmed.endsWith(":") -> {
                    val body = trimmed.removePrefix("for ").removeSuffix(":").trim()
                    val varName = body.substringBefore(" in ").trim()
                    val iterable = body.substringAfter(" in ", "").trim()
                    val rangeMatch = Regex("""^range\s*\((.+)\)$""").find(iterable)
                    if (rangeMatch != null) {
                        val args = splitTopLevelArgs(rangeMatch.groupValues[1]).map { translateGdExpr(it) }
                        when (args.size) {
                            1 -> out.append(pad).append("for (let $varName = 0; $varName < (${args[0]}); $varName++) {\n")
                            2 -> out.append(pad).append("for (let $varName = (${args[0]}); $varName < (${args[1]}); $varName++) {\n")
                            else -> out.append(pad).append("for (let $varName = (${args[0]}); ((${args[2]}) > 0 ? $varName < (${args[1]}) : $varName > (${args[1]})); $varName += (${args[2]})) {\n")
                        }
                    } else {
                        out.append(pad).append("for (let $varName of (${translateGdExpr(iterable)})) {\n")
                    }
                    indentStack.addLast(indent + 1)
                }
                trimmed.startsWith("return ") -> {
                    val expr = translateGdExpr(trimmed.removePrefix("return ").trim())
                    out.append(pad).append("return ").append(expr).append(";\n")
                }
                trimmed == "return" -> out.append(pad).append("return;\n")
                else -> out.append(pad).append(translateGdExpr(trimmed)).append(";\n")
            }
        }

        closeBlocksTo(0)

        out.append("\n")
        out.append("function __syncGdExports() {\n")
        for (v in exportVars) {
            out.append("  if (window.PARAMS && typeof window.PARAMS['$v'] === 'number') $v = window.PARAMS['$v'];\n")
        }
        out.append("}\n")
        out.append(
            """
function onInit() {
  if (typeof __syncGdExports === 'function') __syncGdExports();
  if (typeof _ready === 'function') _ready();
}
function onUpdate(dt) {
  if (typeof __syncGdExports === 'function') __syncGdExports();
  if (typeof _physics_process === 'function') _physics_process(dt);
  if (typeof _process === 'function') _process(dt);
}
function onDraw(ctx) {
  if (typeof _draw === 'function') _draw();
}
            """.trimIndent()
        )
        return out.toString()
    }

    private fun parseGdVarDecl(line: String, isConst: Boolean, isExport: Boolean): Pair<String, String>? {
        val stripped = line.removePrefix("var ").removePrefix("const ").trim()
        val hasEq = '=' in stripped
        val left = if (hasEq) stripped.substringBefore("=").trim() else stripped
        val right = if (hasEq) translateGdExpr(stripped.substringAfter("=").trim()) else "null"
        val name = left.substringBefore(":").trim()
        if (name.isBlank()) return null
        val kw = if (isConst) "const" else "let"
        val initExpr = if (isExport) {
            "(window.PARAMS && typeof window.PARAMS['$name'] === 'number') ? window.PARAMS['$name'] : ($right)"
        } else {
            right
        }
        return name to "$kw $name = $initExpr;"
    }

    private fun translateGdExpr(expr: String): String {
        var s = replaceOutsideStrings(expr) { segment ->
            var r = segment
            r = r.replace(Regex("""\band\b"""), "&&")
            r = r.replace(Regex("""\bor\b"""), "||")
            r = r.replace(Regex("""\bnot\b"""), "!")
            r = r.replace(Regex("""\bPI\b"""), "Math.PI")
            r = r.replace(Regex("""\bTAU\b"""), "(Math.PI * 2)")
            r = r.replace(Regex("""\bVector2\.ZERO\b"""), "Vector2(0, 0)")
            r = r.replace(Regex("""\bVector2\.UP\b"""), "Vector2(0, -1)")
            r = r.replace(Regex("""\bVector2\.DOWN\b"""), "Vector2(0, 1)")
            r = r.replace(Regex("""\bVector2\.LEFT\b"""), "Vector2(-1, 0)")
            r = r.replace(Regex("""\bVector2\.RIGHT\b"""), "Vector2(1, 0)")
            r = r.replace(Regex("""\.append\s*\("""), ".push(")
            r = r.replace(Regex("""\.size\s*\(\s*\)"""), ".length")
            r = r.replace(Regex("""\.is_empty\s*\(\s*\)"""), ".length === 0")
            r = r.replace(Regex("""\.remove_at\s*\(([^)]+)\)"""), ".splice($1, 1)")
            r = r.replace(Regex("""\.pop_back\s*\(\s*\)"""), ".pop()")
            r = r.replace(Regex("""\bself\."""), "GD_SELF.")
            r
        }
        val ternary = Regex("""^(.+?)\s+if\s+(.+?)\s+else\s+(.+)$""").find(s.trim())
        if (ternary != null && !s.contains("?") && !s.startsWith("return ")) {
            val lhs = ternary.groupValues[1].trim()
            if (!lhs.contains("=")) {
                s = "((${ternary.groupValues[2].trim()}) ? ($lhs) : (${ternary.groupValues[3].trim()}))"
            }
        }
        return s
    }

    /**
     * Converts genuine Defold Lua 5.1 (`.script`) into executable JS bound to the official
     * Defold 2D Engine API shim with true 1-based Lua tables, Y-up input coordinates,
     * `go.property`, `init`, `update`, `on_input`, `on_message`, and `final`.
     */
    fun transpileDefoldLua(luaSource: String): String {
        val properties = mutableListOf<Pair<String, String>>()
        val body = transpileLuaBody(luaSource, properties)
        val out = StringBuilder(body.length + 1024)
        out.append(body)

        out.append("\nconst __defoldSelf = {};\nwindow.__defoldSelf = __defoldSelf;\n")
        out.append("function __syncDefoldProps() {\n")
        for ((propName, defaultExpr) in properties) {
            out.append("  if (window.PARAMS && typeof window.PARAMS['$propName'] === 'number') __defoldSelf.$propName = window.PARAMS['$propName'];\n")
            out.append("  else if (typeof __defoldSelf.$propName === 'undefined') __defoldSelf.$propName = ($defaultExpr);\n")
        }
        out.append("}\n")
        out.append(
            """
window.__pfDefoldDispatchMessage = function(msgId, msg, sender) {
  if (typeof on_message === 'function') {
    on_message(__defoldSelf, hash(msgId), msg || {}, sender || '');
  }
};
const __defoldActionBindings = [
  ['left', ['left']],
  ['right', ['right']],
  ['up', ['up']],
  ['down', ['down']],
  ['a', ['action_a', 'a']],
  ['b', ['action_b', 'b']],
  ['start', ['start']]
];
function onInit() {
  __syncDefoldProps();
  if (typeof init === 'function') init(__defoldSelf);
}
function onUpdate(dt) {
  __syncDefoldProps();
  if (typeof on_input === 'function') {
    for (let i = 0; i < __defoldActionBindings.length; i++) {
      const k = __defoldActionBindings[i][0];
      const names = __defoldActionBindings[i][1];
      const jp = INPUT.justPressed(k);
      const jr = INPUT.justReleased ? INPUT.justReleased(k) : false;
      const held = !!INPUT[k];
      if (jp || held || jr) {
        const act = { pressed: jp, released: jr, repeated: held && !jp, value: held || jp ? 1 : 0 };
        for (let j = 0; j < names.length; j++) {
          on_input(__defoldSelf, hash(names[j]), act);
        }
      }
    }
    const ptrJustRel = !!INPUT.pointerJustReleased;
    if (INPUT.pointerDown || INPUT.pointerJustPressed || ptrJustRel) {
      const defoldY = window.HEIGHT - INPUT.pointerY;
      on_input(__defoldSelf, hash('touch'), {
        pressed: !!INPUT.pointerJustPressed,
        released: ptrJustRel,
        repeated: !!INPUT.pointerDown && !INPUT.pointerJustPressed,
        x: INPUT.pointerX,
        y: defoldY,
        screen_x: INPUT.pointerX,
        screen_y: defoldY,
        value: INPUT.pointerDown || INPUT.pointerJustPressed ? 1 : 0
      });
    }
  }
  if (typeof update === 'function') update(__defoldSelf, dt);
}
function onDraw(ctx) {
  if (typeof draw === 'function') draw(__defoldSelf);
}
            """.trimIndent()
        )
        return out.toString()
    }

    /**
     * Transpiles a standalone `.lua` module (e.g. `main/utils.lua`) into an IIFE for `require(...)`.
     */
    fun transpileLuaModule(luaSource: String): String {
        val body = transpileLuaBody(luaSource, mutableListOf())
        return "(function() {\n$body\n})()"
    }

    private fun transpileLuaBody(
        luaSource: String,
        propertiesOut: MutableList<Pair<String, String>>
    ): String {
        val out = StringBuilder(luaSource.length + 256)
        val lines = joinMultilineLuaLines(luaSource.replace("\r\n", "\n").split('\n'))
        val blockStack = ArrayDeque<String>()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isBlank()) continue

            // Capture go.property("name", defaultVal)
            val propMatch = Regex("""^go\.property\s*\(\s*["']([a-zA-Z_][a-zA-Z0-9_]*)["']\s*,\s*(.+)\)$""").find(trimmed)
            if (propMatch != null) {
                propertiesOut.add(propMatch.groupValues[1] to translateLuaExpr(propMatch.groupValues[2].trim()))
                continue
            }

            when {
                trimmed == "end" -> {
                    val closed = if (blockStack.isNotEmpty()) blockStack.removeLast() else ""
                    out.append(if (closed == "assign_func") "};\n" else "}\n")
                }
                Regex("""^end\s*\)+$""").matches(trimmed) -> {
                    if (blockStack.isNotEmpty()) blockStack.removeLast()
                    val tailParens = trimmed.removePrefix("end").trim()
                    out.append("}").append(tailParens).append(";\n")
                }
                Regex("""^(.+?)function\s*\(([^)]*)\)\s*$""").matches(trimmed) && !trimmed.startsWith("local function ") && !trimmed.startsWith("function ") -> {
                    val m = Regex("""^(.+?)function\s*\(([^)]*)\)\s*$""").find(trimmed)!!
                    val prefix = translateLuaExpr(m.groupValues[1].trimEnd())
                    val sep = if (prefix.endsWith("(") || prefix.endsWith("[") || prefix.endsWith("{")) "" else " "
                    val params = m.groupValues[2].trim()
                    out.append(prefix).append(sep).append("function(").append(params).append(") {\n")
                    blockStack.addLast("inline_func")
                }
                trimmed == "else" -> {
                    out.append("} else {\n")
                }
                trimmed == "repeat" -> {
                    out.append("do {\n")
                    blockStack.addLast("repeat")
                }
                trimmed.startsWith("until ") -> {
                    if (blockStack.isNotEmpty() && blockStack.last() == "repeat") blockStack.removeLast()
                    val cond = translateLuaExpr(trimmed.removePrefix("until ").trim())
                    out.append("} while (!(").append(cond).append("));\n")
                }
                trimmed.startsWith("else ") && trimmed.endsWith(" end") -> {
                    val body = translateLuaStatement(trimmed.removePrefix("else ").removeSuffix(" end").trim())
                    if (blockStack.isNotEmpty()) blockStack.removeLast()
                    out.append("} else { ").append(body).append(" }\n")
                }
                trimmed.startsWith("else ") -> {
                    val body = translateLuaStatement(trimmed.removePrefix("else ").trim())
                    out.append("} else {\n").append(body).append('\n')
                }
                trimmed.startsWith("elseif ") && trimmed.endsWith(" then") -> {
                    val cond = translateLuaExpr(trimmed.removePrefix("elseif ").removeSuffix(" then").trim())
                    out.append("} else if (").append(cond).append(") {\n")
                }
                trimmed.startsWith("elseif ") && trimmed.contains(" then ") && trimmed.endsWith(" end") -> {
                    val cond = translateLuaExpr(trimmed.substringAfter("elseif ").substringBefore(" then ").trim())
                    val body = translateLuaStatement(trimmed.substringAfter(" then ").substringBeforeLast(" end").trim())
                    if (blockStack.isNotEmpty()) blockStack.removeLast()
                    out.append("} else if (").append(cond).append(") { ").append(body).append(" }\n")
                }
                trimmed.startsWith("elseif ") && trimmed.contains(" then ") -> {
                    val cond = translateLuaExpr(trimmed.substringAfter("elseif ").substringBefore(" then ").trim())
                    val body = translateLuaStatement(trimmed.substringAfter(" then ").trim())
                    out.append("} else if (").append(cond).append(") {\n").append(body).append('\n')
                }
                trimmed.startsWith("local function ") || trimmed.startsWith("function ") -> {
                    val sig = trimmed.removePrefix("local ").removePrefix("function ").trim()
                    val rawName = sig.substringBefore("(").trim()
                    val params = sig.substringAfter("(", "").substringBeforeLast(")", "").trim()
                    when {
                        ':' in rawName -> {
                            val obj = rawName.substringBefore(":").trim()
                            val method = rawName.substringAfter(":").trim()
                            val selfParams = if (params.isBlank()) "self" else "self, $params"
                            out.append("$obj.$method = function($selfParams) {\n")
                            blockStack.addLast("assign_func")
                        }
                        '.' in rawName -> {
                            out.append("$rawName = function($params) {\n")
                            blockStack.addLast("assign_func")
                        }
                        else -> {
                            out.append("function $rawName($params) {\n")
                            blockStack.addLast("func")
                        }
                    }
                }
                trimmed.startsWith("if ") && trimmed.endsWith(" then") -> {
                    val cond = translateLuaExpr(trimmed.removePrefix("if ").removeSuffix(" then").trim())
                    out.append("if (").append(cond).append(") {\n")
                    blockStack.addLast("if")
                }
                trimmed.startsWith("if ") && trimmed.contains(" then ") && trimmed.endsWith(" end") -> {
                    val cond = translateLuaExpr(trimmed.substringAfter("if ").substringBefore(" then ").trim())
                    val afterThen = trimmed.substringAfter(" then ").substringBeforeLast(" end").trim()
                    val elseIdx = findTopLevelKeyword(afterThen, "else")
                    if (elseIdx >= 0) {
                        val thenBody = translateLuaStatement(afterThen.substring(0, elseIdx).trim())
                        val elseBody = translateLuaStatement(afterThen.substring(elseIdx + 4).trim())
                        out.append("if (").append(cond).append(") { ").append(thenBody).append(" } else { ").append(elseBody).append(" }\n")
                    } else {
                        val body = translateLuaStatement(afterThen)
                        out.append("if (").append(cond).append(") { ").append(body).append(" }\n")
                    }
                }
                trimmed.startsWith("if ") && trimmed.contains(" then ") -> {
                    val cond = translateLuaExpr(trimmed.substringAfter("if ").substringBefore(" then ").trim())
                    val body = translateLuaStatement(trimmed.substringAfter(" then ").trim())
                    out.append("if (").append(cond).append(") {\n").append(body).append('\n')
                    blockStack.addLast("if")
                }
                trimmed.startsWith("while ") && trimmed.endsWith(" do") -> {
                    val cond = translateLuaExpr(trimmed.removePrefix("while ").removeSuffix(" do").trim())
                    out.append("while (").append(cond).append(") {\n")
                    blockStack.addLast("while")
                }
                trimmed.startsWith("for ") && trimmed.endsWith(" do") -> {
                    val header = trimmed.removePrefix("for ").removeSuffix(" do").trim()
                    val ipairsFor = Regex("""^([a-zA-Z_][a-zA-Z0-9_]*)\s*,\s*([a-zA-Z_][a-zA-Z0-9_]*)\s+in\s+ipairs\s*\((.+)\)$""").find(header)
                    val pairsFor = Regex("""^([a-zA-Z_][a-zA-Z0-9_]*)\s*,\s*([a-zA-Z_][a-zA-Z0-9_]*)\s+in\s+pairs\s*\((.+)\)$""").find(header)
                    val numFor = Regex("""^([a-zA-Z_][a-zA-Z0-9_]*)\s*=\s*(.+)$""").find(header)
                    when {
                        ipairsFor != null -> {
                            val idxVar = ipairsFor.groupValues[1]
                            val valVar = ipairsFor.groupValues[2]
                            val tbl = translateLuaExpr(ipairsFor.groupValues[3].trim())
                            out.append("for (let $idxVar = 1, __t = ($tbl); __t && __t[$idxVar] !== undefined; $idxVar++) { let $valVar = __t[$idxVar];\n")
                        }
                        pairsFor != null -> {
                            val kVar = pairsFor.groupValues[1]
                            val vVar = pairsFor.groupValues[2]
                            val tbl = translateLuaExpr(pairsFor.groupValues[3].trim())
                            out.append("for (let [$kVar, $vVar] of __luaPairs($tbl)) {\n")
                        }
                        numFor != null -> {
                            val v = numFor.groupValues[1]
                            val rangeArgs = splitTopLevelArgs(numFor.groupValues[2])
                            val startE = translateLuaExpr(rangeArgs.getOrNull(0) ?: "1")
                            val endE = translateLuaExpr(rangeArgs.getOrNull(1) ?: "0")
                            val stepE = rangeArgs.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { translateLuaExpr(it) } ?: "1"
                            out.append("for (let $v = ($startE); (($stepE) >= 0 ? $v <= ($endE) : $v >= ($endE)); $v += ($stepE)) {\n")
                        }
                        else -> {
                            out.append("for (let __k of []) {\n")
                        }
                    }
                    blockStack.addLast("for")
                }
                else -> {
                    out.append(translateLuaStatement(trimmed)).append('\n')
                }
            }
        }
        while (blockStack.isNotEmpty()) {
            val closed = blockStack.removeLast()
            out.append(if (closed == "assign_func") "};\n" else "}\n")
        }
        return out.toString()
    }

    private fun translateLuaStatement(stmt: String): String {
        if (stmt.startsWith("local ")) {
            val rest = stmt.removePrefix("local ").trim()
            val eqIdx = findTopLevelSingleEquals(rest)
            return if (eqIdx >= 0) {
                val lhsNames = splitTopLevelArgs(rest.substring(0, eqIdx)).map { it.trim() }
                val rhsRaw = rest.substring(eqIdx + 1).trim()
                val rhsParts = splitTopLevelArgs(rhsRaw)
                when {
                    lhsNames.size == 1 -> "let ${lhsNames[0]} = ${translateLuaExpr(rhsRaw)};"
                    rhsParts.size == 1 -> "let [${lhsNames.joinToString(", ")}] = __luaMulti(${translateLuaExpr(rhsRaw)});"
                    else -> {
                        val decls = lhsNames.mapIndexed { idx, name ->
                            val rExpr = rhsParts.getOrNull(idx)?.let { translateLuaExpr(it) } ?: "null"
                            "$name = $rExpr"
                        }
                        "let ${decls.joinToString(", ")};"
                    }
                }
            } else {
                val lhsNames = splitTopLevelArgs(rest).map { "${it.trim()} = null" }
                "let ${lhsNames.joinToString(", ")};"
            }
        }
        if (stmt.startsWith("return ")) {
            val retRaw = stmt.removePrefix("return ").trim()
            val retParts = splitTopLevelArgs(retRaw)
            return if (retParts.size > 1) {
                "return [${retParts.joinToString(", ") { translateLuaExpr(it) }}];"
            } else {
                "return ${translateLuaExpr(retRaw)};"
            }
        }
        if (stmt == "return") return "return;"
        if (stmt == "break") return "break;"
        return "${translateLuaExpr(stmt)};"
    }

    private fun translateLuaExpr(expr: String): String {
        val inlineFnPlaceholders = mutableListOf<String>()
        val withPlaceholders = extractInlineLuaFunctions(expr, inlineFnPlaceholders)
        val withTables = convertLuaTables(withPlaceholders)
        var translated = replaceOutsideStrings(withTables) { segment ->
            var r = segment
            r = r.replace("~=", "!==")
            r = r.replace("..", " + ")
            r = r.replace(Regex("""\band\b"""), "&&")
            r = r.replace(Regex("""\bor\b"""), "||")
            r = r.replace(Regex("""\bnot\b"""), "!")
            r = r.replace(Regex("""\bnil\b"""), "null")
            // `#expr` length operator -> `__luaLen(expr)`
            r = r.replace(Regex("""#([a-zA-Z_][a-zA-Z0-9_.\[\]]*)"""), "__luaLen($1)")
            r
        }
        inlineFnPlaceholders.forEachIndexed { idx, fnJs ->
            translated = translated.replace("__PF_INLINE_FN_${idx}__", fnJs)
        }
        return translated
    }

    private fun extractInlineLuaFunctions(input: String, outFns: MutableList<String>): String {
        val inlineFn = Regex("""\bfunction\s*\(([^)]*)\)\s+(.+?)\s+\bend\b""")
        return inlineFn.replace(input) { m ->
            val params = m.groupValues[1].trim()
            val body = translateLuaStatement(m.groupValues[2].trim())
            val idx = outFns.size
            outFns.add("function($params) { $body }")
            "__PF_INLINE_FN_${idx}__"
        }
    }

    /**
     * Joins multi-line Lua calls / table literals where `(`, `{`, or `[` remain unclosed,
     * while preserving multiline anonymous `function(...)` callback headers on their own line.
     */
    private fun joinMultilineLuaLines(rawLines: List<String>): List<String> {
        val result = mutableListOf<String>()
        val buf = StringBuilder()
        var parenDepth = 0
        var braceDepth = 0
        var bracketDepth = 0
        val multilineCallbackHeader = Regex("""\bfunction\s*\([^)]*\)\s*$""")

        for (raw in rawLines) {
            val cleaned = stripLuaComment(raw).trim()
            if (cleaned.isBlank()) continue
            if (buf.isNotEmpty()) buf.append(' ')
            buf.append(cleaned)

            if (multilineCallbackHeader.containsMatchIn(cleaned)) {
                result.add(buf.toString())
                buf.clear()
                parenDepth = 0
                braceDepth = 0
                bracketDepth = 0
                continue
            }

            var inSingle = false
            var inDouble = false
            var i = 0
            while (i < cleaned.length) {
                val c = cleaned[i]
                val prev = if (i > 0) cleaned[i - 1] else '\u0000'
                when {
                    c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                    c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                    !inSingle && !inDouble -> when (c) {
                        '(' -> parenDepth++
                        ')' -> parenDepth = (parenDepth - 1).coerceAtLeast(0)
                        '{' -> braceDepth++
                        '}' -> braceDepth = (braceDepth - 1).coerceAtLeast(0)
                        '[' -> bracketDepth++
                        ']' -> bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
                    }
                }
                i++
            }
            if (parenDepth == 0 && braceDepth == 0 && bracketDepth == 0) {
                result.add(buf.toString())
                buf.clear()
            }
        }
        if (buf.isNotEmpty()) result.add(buf.toString())
        return result
    }

    /**
     * Converts Lua 5.1 table literals with genuine 1-based semantics:
     * - `{}` -> `{}` (supports BOTH map keys AND 1-based `table.insert` / `t[1]` / `#t`)
     * - `{ x = 1, y = 2 }` -> `{ x: 1, y: 2 }`
     * - `{ 10, 20, 30 }` -> `__luaArr([10, 20, 30])` (indexed 1..3!)
     */
    private fun convertLuaTables(input: String): String {
        val out = StringBuilder(input.length)
        var i = 0
        var inSingle = false
        var inDouble = false
        while (i < input.length) {
            val c = input[i]
            val prev = if (i > 0) input[i - 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> {
                    inSingle = !inSingle
                    out.append(c)
                    i++
                }
                c == '"' && !inSingle && prev != '\\' -> {
                    inDouble = !inDouble
                    out.append(c)
                    i++
                }
                c == '{' && !inSingle && !inDouble -> {
                    val closeIdx = findMatchingBrace(input, i)
                    if (closeIdx < 0) {
                        out.append(c)
                        i++
                    } else {
                        val inner = input.substring(i + 1, closeIdx).trim()
                        if (inner.isEmpty()) {
                            out.append("{}")
                        } else {
                            val parts = splitTopLevelArgs(inner)
                            val keyValRegex = Regex("""^([a-zA-Z_][a-zA-Z0-9_]*)\s*=(?!=)\s*(.+)$""")
                            val bracketKeyRegex = Regex("""^\[(.+?)\]\s*=(?!=)\s*(.+)$""")
                            val hasNamedKeys = parts.any { keyValRegex.matches(it) || bracketKeyRegex.matches(it) }
                            if (hasNamedKeys) {
                                var posIdx = 1
                                val converted = parts.joinToString(", ") { part ->
                                    val m = keyValRegex.find(part)
                                    val bm = bracketKeyRegex.find(part)
                                    when {
                                        m != null -> "${m.groupValues[1]}: ${convertLuaTables(m.groupValues[2].trim())}"
                                        bm != null -> "[${convertLuaTables(bm.groupValues[1].trim())}]: ${convertLuaTables(bm.groupValues[2].trim())}"
                                        else -> "${posIdx++}: ${convertLuaTables(part)}"
                                    }
                                }
                                out.append("{ ").append(converted).append(" }")
                            } else {
                                val converted = parts.joinToString(", ") { convertLuaTables(it) }
                                out.append("__luaArr([").append(converted).append("])")
                            }
                        }
                        i = closeIdx + 1
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun findMatchingBrace(s: String, openIdx: Int): Int {
        var depth = 0
        var inSingle = false
        var inDouble = false
        for (i in openIdx until s.length) {
            val c = s[i]
            val prev = if (i > 0) s[i - 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                !inSingle && !inDouble -> when (c) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
        }
        return -1
    }

    private fun findTopLevelSingleEquals(s: String): Int {
        var depth = 0
        var inSingle = false
        var inDouble = false
        for (i in s.indices) {
            val c = s[i]
            val prev = if (i > 0) s[i - 1] else '\u0000'
            val next = if (i + 1 < s.length) s[i + 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                !inSingle && !inDouble -> when (c) {
                    '(', '[', '{' -> depth++
                    ')', ']', '}' -> depth = (depth - 1).coerceAtLeast(0)
                    '=' -> if (depth == 0 && prev != '=' && prev != '~' && prev != '<' && prev != '>' && next != '=') return i
                }
            }
        }
        return -1
    }

    private fun stripHashComment(line: String): String {
        var inSingle = false
        var inDouble = false
        for (i in line.indices) {
            val c = line[i]
            val prev = if (i > 0) line[i - 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                c == '#' && !inSingle && !inDouble -> return line.substring(0, i)
            }
        }
        return line
    }

    private fun stripLuaComment(line: String): String {
        var inSingle = false
        var inDouble = false
        for (i in 0 until line.length) {
            val c = line[i]
            val prev = if (i > 0) line[i - 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                c == '-' && i + 1 < line.length && line[i + 1] == '-' && !inSingle && !inDouble ->
                    return line.substring(0, i)
            }
        }
        return line
    }

    private fun countLeadingSpaces(line: String): Int {
        var count = 0
        for (c in line) {
            when (c) {
                ' ' -> count++
                '\t' -> count += 4
                else -> break
            }
        }
        return count
    }

    private fun splitTopLevelArgs(raw: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var start = 0
        var inSingle = false
        var inDouble = false
        for (i in raw.indices) {
            val c = raw[i]
            val prev = if (i > 0) raw[i - 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                !inSingle && !inDouble -> when (c) {
                    '(', '[', '{' -> depth++
                    ')', ']', '}' -> depth = (depth - 1).coerceAtLeast(0)
                    ',' -> if (depth == 0) {
                        result.add(raw.substring(start, i).trim())
                        start = i + 1
                    }
                }
            }
        }
        val tail = raw.substring(start).trim()
        if (tail.isNotBlank()) result.add(tail)
        return result
    }

    private fun replaceOutsideStrings(input: String, transform: (String) -> String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        var segStart = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '\'' || c == '"') {
                if (i > segStart) sb.append(transform(input.substring(segStart, i)))
                val quote = c
                val strStart = i
                i++
                while (i < input.length && input[i] != quote) {
                    if (input[i] == '\\') i++
                    i++
                }
                if (i < input.length) i++
                sb.append(input.substring(strStart, i))
                segStart = i
            } else {
                i++
            }
        }
        if (segStart < input.length) sb.append(transform(input.substring(segStart)))
        return sb.toString()
    }

    private fun findTopLevelKeyword(input: String, keyword: String): Int {
        var depth = 0
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i <= input.length - keyword.length) {
            val c = input[i]
            val prev = if (i > 0) input[i - 1] else '\u0000'
            when {
                c == '\'' && !inDouble && prev != '\\' -> inSingle = !inSingle
                c == '"' && !inSingle && prev != '\\' -> inDouble = !inDouble
                !inSingle && !inDouble -> {
                    when (c) {
                        '(', '[', '{' -> depth++
                        ')', ']', '}' -> depth = (depth - 1).coerceAtLeast(0)
                    }
                    if (depth == 0 && input.startsWith(keyword, i)) {
                        val beforeOk = i == 0 || !input[i - 1].isLetterOrDigit() && input[i - 1] != '_'
                        val afterIdx = i + keyword.length
                        val afterOk = afterIdx >= input.length || !input[afterIdx].isLetterOrDigit() && input[afterIdx] != '_'
                        if (beforeOk && afterOk) return i
                    }
                }
            }
            i++
        }
        return -1
    }
}
