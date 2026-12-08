package com.example

import com.example.domain.export.DefoldProjectImporter
import com.example.domain.export.ExportPackageBuilder
import com.example.domain.model.EngineStarterTemplates
import com.example.domain.model.EngineType
import com.example.domain.model.GameOrientation
import com.example.domain.model.Scene2DCodec
import com.example.domain.model.StarterTemplates
import com.example.domain.runtime.GameCodeVerifier
import com.example.domain.runtime.PocketEngineRuntime
import com.example.domain.runtime.ScriptTranspiler
import com.example.domain.runtime.ShaderCompiler
import com.example.domain.runtime.ShaderPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class PocketForgeDomainTest {

    @Test
    fun pureDefoldStartersPassVerificationAndUseOfficialApisOnly() {
        val shooter = EngineStarterTemplates.defoldStarPulse("user_abc")
        val dungeon = EngineStarterTemplates.defoldDungeonKnight("user_abc")

        for (project in listOf(shooter, dungeon)) {
            assertEquals(EngineType.DEFOLD_2D, project.resolvedEngineType)
            val report = GameCodeVerifier.verify(project)
            assertTrue("${project.title} failed verify: ${report.errors}", report.passed)
            assertFalse("${project.title} must not use non-official draw()", project.code.contains("function draw("))
            assertFalse("${project.title} must not use non-official new_list()", project.code.contains("new_list("))
            assertTrue("${project.title} should call acquire_input_focus", project.code.contains("acquire_input_focus"))

            val transpiled = ScriptTranspiler.transpileDefoldLua(project.code)
            assertTrue(transpiled.contains("function init(self)"))
            assertTrue(transpiled.contains("function update(self, dt)"))
            assertTrue(transpiled.contains("function on_input(self, action_id, action)"))
            assertFalse("${project.title} leaked raw Lua 'then'", Regex("""\bthen\b""").containsMatchIn(transpiled))
            assertFalse("${project.title} leaked raw Lua 'elseif'", Regex("""\belseif\b""").containsMatchIn(transpiled))
            assertEquals("Balanced curly braces in ${project.title}", transpiled.count { it == '{' }, transpiled.count { it == '}' })
            assertEquals("Balanced parens in ${project.title}", transpiled.count { it == '(' }, transpiled.count { it == ')' })

            val compiledShader = ShaderCompiler.compileToWebGlFragment(project.shaderCode, EngineType.DEFOLD_2D)
            assertTrue(compiledShader.fragmentGlsl.contains("texture2D(u_tex"))
            assertTrue(compiledShader.fragmentGlsl.contains("u_time"))
        }
    }

    @Test
    fun defoldTranspilerHandlesLua51TablesLoopsMultiReturnAndModules() {
        val lua = """
            local M = {}
            function M.compute(t)
                local x, y, w, h = tilemap.get_bounds("/level#tilemap")
                local sum = 0
                local items = { 10, 20, 30 }
                for i, v in ipairs(items) do
                    sum = sum + v
                end
                for k, v in pairs(t) do
                    sum = sum + 1
                end
                repeat
                    sum = sum - 1
                until sum <= 50
                return sum + w + h
            end
            return M
        """.trimIndent()

        val js = ScriptTranspiler.transpileLuaModule(lua)
        assertTrue(js.contains("let M = {};"))
        assertTrue(js.contains("M.compute = function(t) {"))
        assertTrue(js.contains("let [x, y, w, h] = __luaMulti(tilemap.get_bounds(\"/level#tilemap\"));"))
        assertTrue(js.contains("__luaArr([10, 20, 30])"))
        assertTrue(js.contains("for (let [k, v] of __luaPairs(t))"))
        assertTrue(js.contains("do {"))
        assertTrue(js.contains("} while (!(sum <= 50));"))
        assertEquals("Balanced curly braces in Lua module", js.count { it == '{' }, js.count { it == '}' })
        assertEquals("Balanced parens in Lua module", js.count { it == '(' }, js.count { it == ')' })
    }

    @Test
    fun defoldExportZipContainsCompleteDesktopRunnableProjectAndRoundTripsViaImporter() {
        val baseDungeon = EngineStarterTemplates.defoldDungeonKnight("user_abc")
        val sceneWithMod = baseDungeon.parsedScene2D().copy(
            luaModules = mapOf(
                "main.helpers" to "local M = {}\nfunction M.double(x)\n    return x * 2\nend\nreturn M\n"
            )
        )
        val project = baseDungeon.withScene2D(sceneWithMod)

        val zipBytes = ExportPackageBuilder.buildZipBytes(project)
        val entries = unzipEntries(zipBytes)

        // 1. Verify all official Desktop Defold files exist
        assertTrue(entries.containsKey("game.project"))
        assertTrue(entries.containsKey("input/game.input_binding"))
        assertTrue(entries.containsKey("main/main.collection"))
        assertTrue(entries.containsKey("main/game.script"))
        assertTrue(entries.containsKey("main/helpers.lua"))
        assertTrue(entries.containsKey("main/level.tilemap"))
        assertTrue(entries.containsKey("assets/tiles.tilesource"))
        assertTrue(entries.containsKey("assets/tiles.png"))
        assertTrue(entries.containsKey("assets/sprites.atlas"))
        assertTrue(entries.containsKey("assets/pixel_hero.png"))
        assertTrue(entries.containsKey("main/prototypes/pixel_hero.go"))
        assertTrue(entries.containsKey("assets/sfx_jump.wav"))
        assertTrue(entries.containsKey("materials/screen.fp"))
        assertTrue(entries.containsKey("materials/screen.vp"))
        assertTrue(entries.containsKey("materials/screen.material"))

        // 2. Verify PNG magic header on exported sprite & tilesheet
        val tilesPng = entries["assets/tiles.png"]!!
        assertEquals(0x89.toByte(), tilesPng[0])
        assertEquals(0x50.toByte(), tilesPng[1])
        assertEquals(0x4E.toByte(), tilesPng[2])
        assertEquals(0x47.toByte(), tilesPng[3])

        // 3. Verify valid PCM RIFF/WAVE header on exported SFX
        val wavBytes = entries["assets/sfx_jump.wav"]!!
        assertEquals("RIFF", String(wavBytes, 0, 4, StandardCharsets.US_ASCII))
        assertEquals("WAVE", String(wavBytes, 8, 4, StandardCharsets.US_ASCII))
        assertTrue("WAV file should contain PCM audio samples", wavBytes.size > 1000)

        // 4. Full Bidirectional Round-Trip: Import the exported ZIP straight back!
        val importRes = DefoldProjectImporter.importFromZipBytes(zipBytes, "user_imported")
        assertTrue("Defold ZIP round-trip import failed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
        val imported = importRes.getOrThrow().project
        assertEquals(EngineType.DEFOLD_2D, imported.resolvedEngineType)
        assertEquals(GameOrientation.LANDSCAPE, imported.gameOrientation)
        assertEquals(project.title, imported.title)
        assertTrue(imported.code.contains("tilemap.get_tile"))
        assertTrue(imported.shaderCode.contains("gl_FragColor"))

        // Extracted go.property sliders
        assertTrue(imported.tunableParams.any { it.key == "moveSpeed" })
        assertTrue(imported.tunableParams.any { it.key == "jumpForce" })
        assertTrue(imported.tunableParams.any { it.key == "gravity" })

        val importedScene = imported.parsedScene2D()
        assertEquals(960.0, importedScene.world.gravity, 1.0)
        assertTrue("Expected player GO imported", importedScene.nodes.any { it.name == "player" })
        assertTrue("Expected hud_score label imported", importedScene.nodes.any { it.name == "hud_score" })
        assertEquals(15, importedScene.tileMap.rows)
        assertEquals(26, importedScene.tileMap.cols)
        assertEquals('1', importedScene.tileMap.tileAt(0, 14))
        assertEquals('2', importedScene.tileMap.tileAt(0, 0))
        assertEquals('4', importedScene.tileMap.tileAt(12, 13))
        assertEquals('4', importedScene.tileMap.tileAt(13, 13))
        assertEquals('5', importedScene.tileMap.tileAt(14, 7))
        assertTrue("Expected Lua module round-tripped", importedScene.luaModules.containsKey("main.helpers"))
    }

    @Test
    fun runtimeHtmlContainsAuthenticDefoldApisAndLuaModules() {
        val base = EngineStarterTemplates.defoldStarPulse("user_abc")
        val sceneWithMod = base.parsedScene2D().copy(
            luaModules = mapOf("main.math_ext" to "local M = {}\nfunction M.add(a, b)\n return a + b\nend\nreturn M")
        )
        val project = base.withScene2D(sceneWithMod)
        val html = PocketEngineRuntime.buildPreviewHtml(project)
        assertEquals(GameOrientation.PORTRAIT, project.gameOrientation)
        assertTrue(html.contains("window.WIDTH = 360;"))
        assertTrue(html.contains("window.HEIGHT = 640;"))
        assertTrue(html.contains("window.__PF_ENGINE_TYPE = \"defold\";"))
        assertTrue(html.contains("window.__PF_LUA_MODULES = "))
        assertTrue(html.contains("main.math_ext"))
        assertTrue(html.contains("isDefoldYUp"))
        assertTrue(html.contains("window.factory = {"))
        assertTrue(html.contains("window.tilemap = {"))
        assertTrue(html.contains("window.timer = {"))
        assertTrue(html.contains("window.sys = {"))
        assertTrue(html.contains("window.gui = {"))
        assertTrue(html.contains("get_save_file"))
        assertTrue(html.contains("setmetatable"))
        assertTrue(html.contains("trigger_response"))
        assertTrue(html.contains("drawTintedSprite"))
        assertTrue(html.contains("__pfSetPaused"))
        assertTrue(html.contains("__pfStepOnce"))
        assertTrue(html.contains("__pfGetDebugSnapshot"))
        assertTrue(html.contains("__pfSetAnalog"))
        assertTrue(html.contains("animate: function"))
    }

    @Test
    fun defoldTranspilerHandlesInlineAnonymousCallbacksAndMetatables() {
        val lua = """
            function init(self)
                local items = { 3, 1, 2 }
                table.sort(items, function(a, b) return a < b end)
                timer.delay(0.5, false, function(self, handle, time_elapsed)
                    go.set("#sprite", "tint", vmath.vector4(1, 1, 1, 1))
                end)
                local base = { hp = 10 }
                local hero = setmetatable({}, { __index = base })
                self.hp = hero.hp
            end
        """.trimIndent()

        val js = ScriptTranspiler.transpileDefoldLua(lua)
        assertTrue("Expected inline comparator callback", js.contains("function(a, b) { return a < b; }"))
        assertTrue("Expected multiline timer.delay callback", js.contains("timer.delay(0.5, false, function(self, handle, time_elapsed) {"))
        assertTrue("Expected closing callback paren", js.contains("});"))
        assertTrue("Expected __defoldSelf exposed for debugger", js.contains("window.__defoldSelf = __defoldSelf;"))
        assertFalse("Should not leak raw Lua 'end'", Regex("""\bend\b""").containsMatchIn(js))
        assertEquals("Balanced curly braces", js.count { it == '{' }, js.count { it == '}' })
        assertEquals("Balanced parens", js.count { it == '(' }, js.count { it == ')' })
    }

    @Test
    fun verifierRejectsNonOfficialDefoldApisAndMissingFactorySprites() {
        val base = EngineStarterTemplates.defoldStarPulse("uid_123")
        val nonOfficial = base.copy(
            code = """
                function init(self)
                    self.list = new_list()
                end
                function update(self, dt)
                    factory.create("#ghost_boss_factory", vmath.vector3(100, 100, 0))
                end
                function draw(self)
                    draw_rect(0, 0, 10, 10, "#fff")
                end
            """.trimIndent()
        )
        val report = GameCodeVerifier.verify(nonOfficial)
        assertFalse(report.passed)
        assertTrue(report.missingSprites.contains("ghost_boss"))
        assertTrue(report.errors.any { it.contains("function draw") })
        assertTrue(report.errors.any { it.contains("new_list") })
        assertTrue(report.errors.any { it.contains("draw_rect") })
    }

    @Test
    fun verifierChecksLuaModuleSyntaxAndRequireTargets() {
        val base = EngineStarterTemplates.defoldStarPulse("uid_123")
        val missingModProject = base.copy(
            code = """
                local ai = require("main.enemy_ai")
                function init(self)
                    msg.post(".", "acquire_input_focus")
                end
                function update(self, dt)
                end
            """.trimIndent()
        )
        val missingReport = GameCodeVerifier.verify(missingModProject)
        assertFalse(missingReport.passed)
        assertTrue(missingReport.errors.any { it.contains("main.enemy_ai") })

        val validScene = base.parsedScene2D().copy(
            luaModules = mapOf(
                "main.enemy_ai" to "local M = {}\nfunction M.step(x)\n    return x + 1\nend\nreturn M"
            )
        )
        val validProject = missingModProject.withScene2D(validScene)
        val validReport = GameCodeVerifier.verify(validProject)
        assertTrue("Expected valid Lua module require to pass: ${validReport.errors}", validReport.passed)
    }

    @Test
    fun createMapMatchesFirestoreSchemaAndAllShaderPresetsCompile() {
        val project = EngineStarterTemplates.defoldDungeonKnight("uid_123").copy(id = "doc_999")
        val createMap = project.toCreateMap("uid_123")
        assertFalse(createMap.containsKey("id"))
        assertEquals("uid_123", createMap["userId"])
        assertEquals("defold", createMap["engineType"])
        assertTrue(createMap.containsKey("shaderCode"))
        assertTrue(createMap.containsKey("sceneJson"))
        assertTrue(createMap.containsKey("createdAt"))
        assertTrue(createMap.containsKey("updatedAt"))

        // Legacy HTML5 export still works cleanly
        val legacyHtml5 = StarterTemplates.neonSpaceShooter("uid_123")
        val entries = unzipEntries(ExportPackageBuilder.buildZipBytes(legacyHtml5))
        assertTrue(entries.containsKey("index.html"))
        assertTrue(entries.containsKey("game.js"))

        // All shader presets compile cleanly for all engines
        for (engine in EngineType.entries) {
            for (preset in ShaderPreset.entries) {
                val src = ShaderCompiler.presetSource(preset, engine)
                val out = ShaderCompiler.compileToWebGlFragment(src, engine)
                assertTrue(out.fragmentGlsl.contains("gl_FragColor"))
            }
        }
    }

    private fun unzipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }
}
