package com.example.platform.ai

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class GameSkillCategory(val wireValue: String, val labelZh: String) {
    GAMEPLAY("gameplay", "核心玩法"),
    FEEL("feel", "手感演出"),
    VISUAL("visual", "美术关卡"),
    MOBILE_ARCH("mobile_arch", "触屏架构"),
    CUSTOM("custom", "自定义");

    companion object {
        fun fromWire(raw: String?): GameSkillCategory =
            entries.firstOrNull { it.wireValue == raw } ?: CUSTOM
    }
}

data class GameSkill(
    val id: String = "skill_custom_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val shortLabel: String,
    val summary: String,
    val category: GameSkillCategory,
    val promptInstructions: String,
    val isBuiltIn: Boolean = false
)

data class GameSkillComboPreset(
    val id: String,
    val labelZh: String,
    val skillIds: Set<String>
)

data class GameSkillState(
    val enabledIds: Set<String> = BuiltInGameSkills.defaultEnabledIds,
    val customSkills: List<GameSkill> = emptyList()
) {
    val allSkills: List<GameSkill>
        get() = BuiltInGameSkills.all + customSkills

    val activeSkills: List<GameSkill>
        get() = allSkills.filter { it.id in enabledIds }
}

object BuiltInGameSkills {
    const val ID_GAME_JUICE = "skill_game_juice"
    const val ID_PLATFORMER = "skill_platformer"
    const val ID_BULLET_HELL = "skill_bullet_hell"
    const val ID_ROGUELIKE = "skill_roguelike"
    const val ID_MOBILE_UI = "skill_mobile_ui"
    const val ID_LEVEL_DESIGN = "skill_level_design"
    const val ID_PIXEL_SHADER = "skill_pixel_shader"
    const val ID_DEFOLD_ARCH = "skill_defold_arch"

    val defaultEnabledIds: Set<String> = setOf(ID_GAME_JUICE, ID_MOBILE_UI)

    val all: List<GameSkill> = listOf(
        GameSkill(
            id = ID_GAME_JUICE,
            name = "打击感与演出",
            shortLabel = "打击感",
            summary = "顿帧、受击闪白(tint)、镜头震动、挤压拉伸、粒子爆发与连击反馈",
            category = GameSkillCategory.FEEL,
            isBuiltIn = true,
            promptInstructions = """
- Implement crisp **Game Juice**:
  1. **Hitstop**: Maintain `self.hitstop = 0`; on heavy hits/kills set `self.hitstop = 0.04` and skip movement updates while `self.hitstop > 0` (`self.hitstop = self.hitstop - dt`).
  2. **Hit Flash**: Flash sprites white/red via `go.animate(url, "tint", go.PLAYBACK_ONCE_PINGPONG, vmath.vector4(2, 2, 2, 1), go.EASING_OUTQUAD, 0.14)`.
  3. **Camera Shake & Particles**: Pair impacts with `msg.post("camera", "shake", { mag = 6, dur = 0.18 })`, `particlefx.play("/burst_fx#particlefx")`, and `sound.play("#hit")` / `"#coin"`.
  4. **Squash & Stretch**: Animate jump/landing/pickup with `go.animate("/player", "scale", go.PLAYBACK_ONCE_PINGPONG, vmath.vector3(1.22, 0.82, 1), go.EASING_OUTQUAD, 0.16)`.
  5. **Combo Feedback**: Track streak timer (`self.combo`, `self.combo_timer`) and update HUD score/combo immediately on every hit.
            """.trimIndent()
        ),
        GameSkill(
            id = ID_PLATFORMER,
            name = "平台跳跃手感",
            shortLabel = "平台跳跃",
            summary = "土狼时间、跳跃缓冲、可变跳高、二段跳冲刺与瓦片防卡墙碰撞",
            category = GameSkillCategory.GAMEPLAY,
            isBuiltIn = true,
            promptInstructions = """
- Implement responsive **Platformer Physics** in Defold Y-up coordinates (`+y` is up, gravity subtracts `vy = vy - gravity * dt`):
  1. **Coyote Time (`0.12s`)**: Keep `self.coyote = 0.12` while grounded; allow jumping while `self.coyote > 0`.
  2. **Jump Buffer (`0.12s`)**: Record `self.jump_buf = 0.12` on jump press; trigger jump immediately when landing if `self.jump_buf > 0`.
  3. **Variable Jump Height**: On jump button release (`action.released`), if `self.vy > 120`, multiply `self.vy = self.vy * 0.5`.
  4. **Axis-Separated TileMap Collision**: Resolve horizontal movement (`x`) against solid tiles (`tilemap.get_tile`) first, then vertical (`y`) separately to avoid corner snagging.
  5. **Extra Mobility**: Support double-jump (`self.air_jumps`) or short invincible dash with visible cooldown indicator.
            """.trimIndent()
        ),
        GameSkill(
            id = ID_BULLET_HELL,
            name = "弹幕与 Boss 战",
            shortLabel = "弹幕Boss",
            summary = "环形弹/扇形弹/自机狙、激光预警、Boss 多阶段状态机与顶部血条",
            category = GameSkillCategory.GAMEPLAY,
            isBuiltIn = true,
            promptInstructions = """
- Implement structured **Bullet Hell & Multi-Phase Boss AI**:
  1. **Bullet Patterns**: Support aimed fan spreads (3–5 bullets with angle offset), radial ring bursts (`2 * math.pi * i / count`), and rotating spiral streams spawned via `factory.create`.
  2. **Telegraphed Attacks**: Before high-speed dashes or laser beams, show a clear 0.5–0.8s warning indicator (tinted node or `gui.new_box_node` line) before activating damage.
  3. **Boss Phases**: Drive Boss behavior by HP ratio (`>60%` Phase 1 pattern, `30%–60%` Phase 2 faster spread + adds, `<30%` Phase 3 rage ring + camera shake).
  4. **Boss HP Bar**: Render a crisp screen-top Boss HP bar using `gui.new_box_node` background + foreground width scaling + Boss phase label.
  5. **Fair Hitbox**: Make the player's damage hitbox slightly smaller than the visual sprite (grazing feel) and grant 0.8s invulnerability blink after damage.
            """.trimIndent()
        ),
        GameSkill(
            id = ID_ROGUELIKE,
            name = "俯视角地牢与肉鸽",
            shortLabel = "地牢肉鸽",
            summary = "八向防斜向加速移动、波次刷怪、击退反馈与三选一肉鸽升级卡",
            category = GameSkillCategory.GAMEPLAY,
            isBuiltIn = true,
            promptInstructions = """
- Implement **Top-Down Action / Roguelike** architecture (`gravity = 0`):
  1. **Normalized 8-Way Movement**: Normalize diagonal input `(dx, dy)` by `math.sqrt(dx*dx + dy*dy)` so diagonal speed never exceeds cardinal speed; flip sprite with `sprite.set_hflip`.
  2. **Enemy FSM & Knockback**: Track enemy state (`chase`, `telegraph`, `knockback`), apply impulse velocity away from player on hit, and prevent enemies overlapping completely via soft separation.
  3. **Wave / Room Progression**: Escalate enemy count and variants per wave, spawning pickups (HP orb, XP gem, magnet/shield) on defeat.
  4. **3-Choice Roguelike Upgrade UI**: On level-up, pause combat (`self.choosing_upgrade = true`) and display 3 tappable upgrade cards built with `gui.new_box_node` + `gui.new_text_node`, selected via `gui.pick_node(card, action.x, action.y)` on `hash("touch")` (or `left/right/action_a`).
            """.trimIndent()
        ),
        GameSkill(
            id = ID_MOBILE_UI,
            name = "手机触屏交互与 UI",
            shortLabel = "触屏UI",
            summary = "gui.* 触屏技能键与冷却遮罩、单指滑屏/拖拽操作、清晰大热区 HUD",
            category = GameSkillCategory.MOBILE_ARCH,
            isBuiltIn = true,
            promptInstructions = """
- Optimize **Mobile-First Touch Controls & HUD**:
  1. **Dual Input Support**: Always support both virtual joystick/D-pad (`left/right/up/down/action_a/action_b`) AND direct `hash("touch")` input (`action.x`, `action.y` Y-up, `action.pressed`, `action.released`).
  2. **Clickable GUI Skill Buttons**: Create thumb-reachable skill/dash/restart buttons via `gui.new_box_node` + `gui.new_text_node` (at least `54x44` logical px) and detect taps with `gui.pick_node(btn, action.x, action.y)`.
  3. **Readable HUD**: Read `self.w = sys.get_config_int("display.width", 360)` and `self.h = sys.get_config_int("display.height", 640)`; place HP bar & score cleanly near top (`y = self.h - 24`) without obstructing central gameplay.
  4. **Zero-Friction Restart**: On Game Over, display a prominent restart prompt/button that immediately restarts via `touch`, `action_a`, or `start`.
            """.trimIndent()
        ),
        GameSkill(
            id = ID_LEVEL_DESIGN,
            name = "关卡与瓦片地形",
            shortLabel = "关卡地形",
            summary = "起手安全区、节奏递进平台、风险收益分支、陷阱与终点清晰引导",
            category = GameSkillCategory.VISUAL,
            isBuiltIn = true,
            promptInstructions = """
- Apply **2D Level & TileMap Design** principles (use `update_tilemap` when building or revising terrain):
  1. **Safe Onboarding**: Leave a clear, hazard-free landing area around player spawn so the player never takes instant damage.
  2. **Reachable Geometry**: Ensure vertical/horizontal gaps between platforms (`1`, `2`, `3`) are comfortably traversable by the player's jump height and speed.
  3. **Risk-Reward & Pacing**: Alternate safe zones, moving/hazard sections (`4` spikes), elevated bonus routes (coins/powerups), and a landmark goal (`5`).
  4. **Environmental Atmosphere**: Pair terrain with `light` nodes (torches/beacons) and cohesive `bgColorHex` + `ambientLight` in `update_scene`.
            """.trimIndent()
        ),
        GameSkill(
            id = ID_PIXEL_SHADER,
            name = "像素美术与着色器",
            shortLabel = "像素Shader",
            summary = "16×16 高辨识度轮廓与配色规范，以及霓虹/CRT/水波/暗角 .fp 特效",
            category = GameSkillCategory.VISUAL,
            isBuiltIn = true,
            promptInstructions = """
- Apply **Crisp 16x16 Pixel Art & Defold `.fp` Shader Polish**:
  1. **Sprite Readability**: Design 16x16 sprites with bold silhouettes, dark outline contrast against the scene background, and 1–2 bright highlight accents.
  2. **Defold `.fp` GLSL ES Shader**: When adding atmosphere (`write_shader`), keep gameplay crisp and bright—use subtle neon rim bloom, scanlines, underwater ripple, or vignette driven by `time.x`, avoiding overly dark or blurry output.
  3. **Synced Uniforms**: Expose shader intensity as a `tunableParams` slider when appropriate so the user can fine-tune visuals live on phone.
            """.trimIndent()
        ),
        GameSkill(
            id = ID_DEFOLD_ARCH,
            name = "Defold 模块架构与存档",
            shortLabel = "架构存档",
            summary = "拆分独立 .lua 模块、对象池/回收防泄漏、sys.save/load 高分与进度持久化",
            category = GameSkillCategory.MOBILE_ARCH,
            isBuiltIn = true,
            promptInstructions = """
- Apply **Clean Defold Architecture & Persistence**:
  1. **Modular `.lua` Files**: For non-trivial systems (enemy patterns, wave tables, math/upgrade helpers), extract reusable modules via `write_lua_module` (e.g. `main.helpers` returning `M`) and import with `require("main.helpers")`.
  2. **Safe Entity Lifecycle**: Always remove off-screen or destroyed objects with `go.delete(id)` and iterate backward (`for i = #list, 1, -1 do`) when calling `table.remove(list, i)` to prevent memory leaks or skipped items.
  3. **Persistent Save/Load**: Persist best score, unlocked stages, or upgrades using `local path = sys.get_save_file("pocketforge_game", "save")`, `local data = sys.load(path)`, and `sys.save(path, { best = self.best })`.
  4. **Mandatory Verification**: Always run `verify_code` after writing `.script` or `.lua` modules to confirm zero missing `require` targets or syntax issues.
            """.trimIndent()
        )
    )

    val comboPresets: List<GameSkillComboPreset> = listOf(
        GameSkillComboPreset(
            id = "combo_platformer",
            labelZh = "平台动作套装",
            skillIds = setOf(ID_PLATFORMER, ID_GAME_JUICE, ID_LEVEL_DESIGN, ID_MOBILE_UI)
        ),
        GameSkillComboPreset(
            id = "combo_shmup",
            labelZh = "弹幕射击套装",
            skillIds = setOf(ID_BULLET_HELL, ID_GAME_JUICE, ID_PIXEL_SHADER, ID_MOBILE_UI)
        ),
        GameSkillComboPreset(
            id = "combo_roguelike",
            labelZh = "地牢肉鸽套装",
            skillIds = setOf(ID_ROGUELIKE, ID_GAME_JUICE, ID_DEFOLD_ARCH, ID_MOBILE_UI)
        )
    )
}

object GameSkillCodec {
    fun encodeCustomSkills(skills: List<GameSkill>): String {
        val arr = JSONArray()
        skills.filterNot { it.isBuiltIn }.forEach { sk ->
            arr.put(
                JSONObject().apply {
                    put("id", sk.id)
                    put("name", sk.name)
                    put("shortLabel", sk.shortLabel)
                    put("summary", sk.summary)
                    put("category", sk.category.wireValue)
                    put("promptInstructions", sk.promptInstructions)
                }
            )
        }
        return arr.toString()
    }

    fun decodeCustomSkills(rawJson: String?): List<GameSkill> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim().ifBlank { continue }
                    val name = obj.optString("name").trim().ifBlank { continue }
                    val instructions = obj.optString("promptInstructions").trim().ifBlank { continue }
                    add(
                        GameSkill(
                            id = id,
                            name = name.take(32),
                            shortLabel = obj.optString("shortLabel").trim().ifBlank { name }.take(10),
                            summary = obj.optString("summary").trim().ifBlank { "自定义游戏开发规范" }.take(80),
                            category = GameSkillCategory.fromWire(obj.optString("category")),
                            promptInstructions = instructions.take(2500),
                            isBuiltIn = false
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeEnabledIds(ids: Set<String>): String = JSONArray(ids.toList()).toString()

    fun decodeEnabledIds(rawJson: String?): Set<String>? {
        if (rawJson == null) return null
        return try {
            val arr = JSONArray(rawJson)
            buildSet {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotEmpty()) add(id)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun buildActiveSkillsPromptSection(activeSkills: List<GameSkill>): String {
        if (activeSkills.isEmpty()) return ""
        return buildString {
            appendLine("## ACTIVE GAME DEV SKILLS (FOLLOW THESE SPECIALIZED GUIDELINES)")
            activeSkills.forEachIndexed { idx, skill ->
                appendLine("### ${idx + 1}. ${skill.name}")
                appendLine(skill.promptInstructions.trim())
                appendLine()
            }
        }.trim()
    }
}
