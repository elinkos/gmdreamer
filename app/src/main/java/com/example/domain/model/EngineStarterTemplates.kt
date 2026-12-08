package com.example.domain.model

import com.example.domain.runtime.ShaderCompiler
import com.example.domain.runtime.ShaderPreset

object EngineStarterTemplates {

    val laserBoltSprite = PixelSprite(
        id = "laser_bolt",
        name = "laser_bolt",
        size = 16L,
        palette = listOf("#38BDF8", "#E0F2FE", "#0284C7"),
        rows = listOf(
            ".......AA.......",
            "......ABBA......",
            "......ABBA......",
            "......ABBA......",
            "......ABBA......",
            "......ABBA......",
            "......ACBA......",
            "......ACCA......",
            "......ACCA......",
            "......ACCA......",
            ".......CC.......",
            ".......CC.......",
            ".......C........",
            "................",
            "................",
            "................"
        )
    )

    /**
     * 100% Pure Official Defold 2D Showcase #1: Portrait Arcade Shooter
     * - Authentic Defold bottom-left Y-up coordinates (360x640)
     * - Uses ONLY official Defold Lua 5.1 APIs:
     *   `go.property`, `sys.get_config_int`, `msg.post(".", "acquire_input_focus")`,
     *   `factory.create`, `go.get_position`/`go.set_position`/`go.delete`/`go.animate`,
     *   `label.set_text`, `sound.play`, `particlefx.play`, 1-based Lua tables `{}`
     * - Live Defold `.fp` CRT Retro Scanline hardware WebGL Shader
     * - Opens & runs cleanly in Desktop Defold Editor (Ctrl+B) after ZIP export!
     */
    fun defoldStarPulse(userId: String): GameProject {
        val orientation = GameOrientation.PORTRAIT
        val scene = Scene2DData(
            world = World2DSettings(
                gravity = 0.0,
                bgColorHex = "#070B19",
                ambientLight = 0.78,
                shaderEnabled = true,
                shaderPreset = ShaderPreset.CRT_SCANLINE.wireId
            ),
            tileMap = TileMap2D.empty(15, 26, 24),
            nodes = listOf(
                SceneNode2D(
                    id = "go_player",
                    name = "player",
                    type = Node2DType.CHARACTER_BODY_2D,
                    x = 180.0,
                    y = 104.0,
                    width = 38.0,
                    height = 38.0,
                    zIndex = 6,
                    spriteName = "hero_ship",
                    groupTag = "player"
                ),
                SceneNode2D(
                    id = "go_thruster",
                    name = "thruster",
                    type = Node2DType.PARTICLES_2D,
                    x = 180.0,
                    y = 82.0,
                    particleColor = "#38BDF8",
                    particleRate = 18.0,
                    particleSpeed = 55.0,
                    particleLife = 0.35,
                    particleSize = 3.0
                ),
                SceneNode2D(
                    id = "go_burst",
                    name = "burst_fx",
                    type = Node2DType.PARTICLES_2D,
                    x = 180.0,
                    y = 320.0,
                    visible = false,
                    particleColor = "#F43F5E",
                    particleRate = 0.0,
                    particleSpeed = 110.0,
                    particleLife = 0.45,
                    particleSize = 3.5
                ),
                SceneNode2D(
                    id = "go_ship_light",
                    name = "ship_light",
                    type = Node2DType.POINT_LIGHT_2D,
                    x = 180.0,
                    y = 104.0,
                    lightColor = "#38BDF8",
                    lightRadius = 155.0,
                    lightIntensity = 0.9
                ),
                SceneNode2D(
                    id = "go_hud_score",
                    name = "hud_score",
                    type = Node2DType.LABEL_UI,
                    x = 180.0,
                    y = 612.0,
                    zIndex = 20,
                    tintHex = "#F8FAFC",
                    text = "Defold 2D · 得分: 0  生命: 3"
                ),
                SceneNode2D(
                    id = "go_hud_hint",
                    name = "hud_hint",
                    type = Node2DType.LABEL_UI,
                    x = 180.0,
                    y = 18.0,
                    scaleX = 0.8,
                    scaleY = 0.8,
                    zIndex = 20,
                    tintHex = "#94A3B8",
                    text = "滑屏/方向键移动 · A键发射脉冲"
                ),
                SceneNode2D(
                    id = "go_hud_banner",
                    name = "hud_banner",
                    type = Node2DType.LABEL_UI,
                    x = 180.0,
                    y = 340.0,
                    scaleX = 1.25,
                    scaleY = 1.25,
                    zIndex = 25,
                    tintHex = "#38BDF8",
                    text = ""
                )
            ),
            animations = emptyList(),
            sounds = SynthSound2D.defaultBank()
        )

        val luaCode = """
-- 星际脉冲战机 — 纯正官方 Defold 2D Lua (.script)
-- 严格使用官方 Defold Y-up 坐标系与标准 API，导出后可在桌面版 Defold 直接运行 (Ctrl+B)

go.property("shipSpeed", 240)
go.property("fireRate", 0.16)
go.property("enemySpeed", 130)

local function update_hud(self)
    label.set_text("/hud_score#label", "Defold 2D · 得分: " .. self.score .. "  生命: " .. self.hp)
    if self.dead then
        label.set_text("/hud_banner#label", "战机失联 · 最终得分 " .. self.score .. "\n按 A 键或点击画面重开任务")
    else
        label.set_text("/hud_banner#label", "")
    end
end

local function clear_entities(self)
    for i = #self.bullets, 1, -1 do
        go.delete(self.bullets[i].id)
        table.remove(self.bullets, i)
    end
    for i = #self.enemies, 1, -1 do
        go.delete(self.enemies[i].id)
        table.remove(self.enemies, i)
    end
end

local function reset_mission(self)
    clear_entities(self)
    self.score = 0
    self.hp = 3
    self.dead = false
    self.fire_cd = 0
    self.spawn_t = 0
    self.move_x = 0
    self.move_y = 0
    self.firing = false
    go.set_position(vmath.vector3(self.w * 0.5, 104, 0), "/player")
    go.set_scale(vmath.vector3(1, 1, 1), "/player")
    update_hud(self)
end

function init(self)
    msg.post(".", "acquire_input_focus")
    self.w = sys.get_config_int("display.width", 360)
    self.h = sys.get_config_int("display.height", 640)
    self.bullets = {}
    self.enemies = {}
    reset_mission(self)
end

function on_input(self, action_id, action)
    if self.dead then
        if (action_id == hash("action_a") or action_id == hash("start") or action_id == hash("touch")) and action.pressed then
            reset_mission(self)
        end
        return
    end

    if action_id == hash("left") and action.value > 0 then self.move_x = -1 end
    if action_id == hash("right") and action.value > 0 then self.move_x = 1 end
    if action_id == hash("up") and action.value > 0 then self.move_y = 1 end
    if action_id == hash("down") and action.value > 0 then self.move_y = -1 end
    if (action_id == hash("action_a") or action_id == hash("action_b")) and action.value > 0 then
        self.firing = true
    end

    if action_id == hash("touch") and action.value > 0 then
        local p = go.get_position("/player")
        p.x = p.x + (action.x - p.x) * 0.25
        p.y = p.y + ((action.y + 26) - p.y) * 0.25
        go.set_position(p, "/player")
        self.firing = true
    end
end

function update(self, dt)
    if self.dead then return end

    local p = go.get_position("/player")
    p.x = p.x + self.move_x * self.shipSpeed * dt
    p.y = p.y + self.move_y * self.shipSpeed * dt
    if p.x < 24 then p.x = 24 end
    if p.x > self.w - 24 then p.x = self.w - 24 end
    if p.y < 42 then p.y = 42 end
    if p.y > self.h - 90 then p.y = self.h - 90 end
    go.set_position(p, "/player")

    go.set_position(vmath.vector3(p.x, p.y - 20, 0), "/thruster")
    go.set_position(vmath.vector3(p.x, p.y, 0), "/ship_light")

    self.fire_cd = self.fire_cd - dt
    if self.firing and self.fire_cd <= 0 then
        local bpos = vmath.vector3(p.x, p.y + 22, 0)
        local bid = factory.create("#laser_bolt_factory", bpos)
        table.insert(self.bullets, { id = bid, vy = 480 })
        self.fire_cd = self.fireRate
        sound.play("#shoot")
    end
    self.move_x = 0
    self.move_y = 0
    self.firing = false

    self.spawn_t = self.spawn_t + dt
    if self.spawn_t >= 0.85 then
        self.spawn_t = 0
        local epos = vmath.vector3(math.random(28, self.w - 28), self.h + 24, 0)
        local eid = factory.create("#alien_ufo_factory", epos)
        table.insert(self.enemies, {
            id = eid,
            vy = self.enemySpeed + math.random(0, 50)
        })
    end

    for i = #self.bullets, 1, -1 do
        local b = self.bullets[i]
        local bp = go.get_position(b.id)
        bp.y = bp.y + b.vy * dt
        go.set_position(bp, b.id)
        if bp.y > self.h + 24 then
            go.delete(b.id)
            table.remove(self.bullets, i)
        end
    end

    for i = #self.enemies, 1, -1 do
        local e = self.enemies[i]
        local ep = go.get_position(e.id)
        ep.y = ep.y - e.vy * dt
        go.set_position(ep, e.id)

        local hit = false
        for j = #self.bullets, 1, -1 do
            local b = self.bullets[j]
            local bp = go.get_position(b.id)
            if math.abs(bp.x - ep.x) < 22 and math.abs(bp.y - ep.y) < 22 then
                go.delete(b.id)
                table.remove(self.bullets, j)
                go.delete(e.id)
                table.remove(self.enemies, i)
                self.score = self.score + 15
                go.set_position(ep, "/burst_fx")
                particlefx.play("/burst_fx#particlefx")
                sound.play("#coin")
                update_hud(self)
                hit = true
                break
            end
        end

        if not hit then
            if math.abs(ep.x - p.x) < 26 and math.abs(ep.y - p.y) < 26 then
                go.delete(e.id)
                table.remove(self.enemies, i)
                self.hp = self.hp - 1
                msg.post("camera", "shake", { mag = 8, dur = 0.25 })
                go.animate("/player", "scale", go.PLAYBACK_ONCE_PINGPONG, vmath.vector3(1.3, 0.75, 1), go.EASING_OUTQUAD, 0.22)
                go.set_position(p, "/burst_fx")
                particlefx.play("/burst_fx#particlefx")
                sound.play("#hit")
                if self.hp <= 0 then self.dead = true end
                update_hud(self)
            elseif ep.y < -28 then
                go.delete(e.id)
                table.remove(self.enemies, i)
            end
        end
    end
end
        """.trimIndent()

        return GameProject(
            userId = userId,
            title = "星际脉冲战机",
            description = "纯正 Defold 2D 竖屏射击工程：采用官方 Y-up 坐标系、factory.create、go.animate、label 与 .fp CRT 扫描线着色器。",
            orientation = orientation.wireValue,
            engineType = EngineType.DEFOLD_2D.wireValue,
            code = luaCode,
            shaderCode = ShaderCompiler.presetSource(ShaderPreset.CRT_SCANLINE, EngineType.DEFOLD_2D),
            sceneJson = Scene2DCodec.toJson(scene),
            aiSummary = "已创建纯正 Defold 2D 工程「星际脉冲战机」，导出 ZIP 可直接在桌面版 Defold 打开运行。",
            tunableParams = listOf(
                TunableParam("shipSpeed", "战机移速", 120.0, 420.0, 10.0, 240.0),
                TunableParam("fireRate", "射击间隔", 0.08, 0.40, 0.02, 0.16),
                TunableParam("enemySpeed", "敌机速度", 70.0, 260.0, 10.0, 130.0)
            ),
            sprites = listOf(
                StarterTemplates.presetSprites[0], // hero_ship
                StarterTemplates.presetSprites[1], // alien_ufo
                laserBoltSprite,                   // laser_bolt
                StarterTemplates.presetSprites[2]  // gold_coin
            )
        )
    }

    /**
     * 100% Pure Official Defold 2D Showcase #2: Landscape TileMap Platformer
     * - Authentic Defold bottom-left Y-up coordinates (640x360)
     * - Pure official `tilemap.get_tile("/level#tilemap", "layer1", tx, ty)` solid & spike collision
     * - `go.property`, `sprite.set_hflip`, `go.animate` squash/stretch, `PointLight2D`,
     *   `particlefx.play`, `sound.play`, `label.set_text`, and Neon Bloom `.fp` shader!
     */
    fun defoldDungeonKnight(userId: String): GameProject {
        val orientation = GameOrientation.LANDSCAPE
        // 640x360 with 24px tiles -> 26 cols x 15 rows (top row = ty 15, bottom row = ty 1)
        val grid = listOf(
            "22222222222222222222222222",
            "2........................2",
            "2........................2",
            "2..................3333..2",
            "2........................2",
            "2......3333..............2",
            "2........................2",
            "2.............5555.......2",
            "2........................2",
            "2..333...................2",
            "2........................2",
            "2........3333.....3333...2",
            "2........................2",
            "2...........44...........2",
            "11111111111111111111111111"
        )
        val scene = Scene2DData(
            world = World2DSettings(
                gravity = 960.0,
                bgColorHex = "#0B1024",
                ambientLight = 0.50,
                shaderEnabled = true,
                shaderPreset = ShaderPreset.NEON_BLOOM.wireId
            ),
            tileMap = TileMap2D(
                tileSize = 24,
                cols = 26,
                rows = 15,
                palette = TileMap2D.defaultTilePalette(),
                grid = grid
            ),
            nodes = listOf(
                SceneNode2D(
                    id = "go_player",
                    name = "player",
                    type = Node2DType.CHARACTER_BODY_2D,
                    x = 76.0,
                    y = 42.0,
                    width = 28.0,
                    height = 28.0,
                    zIndex = 6,
                    spriteName = "pixel_hero",
                    groupTag = "player"
                ),
                SceneNode2D(
                    id = "go_hero_light",
                    name = "hero_light",
                    type = Node2DType.POINT_LIGHT_2D,
                    x = 76.0,
                    y = 42.0,
                    lightColor = "#38BDF8",
                    lightRadius = 155.0,
                    lightIntensity = 0.92
                ),
                SceneNode2D(
                    id = "go_gem_light",
                    name = "gem_light",
                    type = Node2DType.POINT_LIGHT_2D,
                    x = 504.0,
                    y = 308.0,
                    lightColor = "#C084FC",
                    lightRadius = 140.0,
                    lightIntensity = 0.9
                ),
                SceneNode2D(
                    id = "go_embers",
                    name = "magic_embers",
                    type = Node2DType.PARTICLES_2D,
                    x = 504.0,
                    y = 300.0,
                    particleColor = "#C084FC",
                    particleRate = 10.0,
                    particleSpeed = 46.0,
                    particleLife = 0.85,
                    particleSize = 3.5
                ),
                SceneNode2D(
                    id = "go_burst",
                    name = "burst_fx",
                    type = Node2DType.PARTICLES_2D,
                    x = 76.0,
                    y = 42.0,
                    visible = false,
                    particleColor = "#FDE047",
                    particleRate = 0.0,
                    particleSpeed = 100.0,
                    particleLife = 0.45,
                    particleSize = 3.5
                ),
                SceneNode2D(
                    id = "go_slime",
                    name = "slime_patrol",
                    type = Node2DType.AREA_2D,
                    x = 384.0,
                    y = 206.0,
                    width = 28.0,
                    height = 28.0,
                    zIndex = 5,
                    spriteName = "slime_enemy",
                    groupTag = "enemy"
                ),
                SceneNode2D(
                    id = "go_coin_1",
                    name = "coin_1",
                    type = Node2DType.AREA_2D,
                    x = 216.0,
                    y = 260.0,
                    width = 22.0,
                    height = 22.0,
                    zIndex = 4,
                    spriteName = "gold_coin",
                    groupTag = "coin"
                ),
                SceneNode2D(
                    id = "go_coin_2",
                    name = "coin_2",
                    type = Node2DType.AREA_2D,
                    x = 384.0,
                    y = 212.0,
                    width = 22.0,
                    height = 22.0,
                    zIndex = 4,
                    spriteName = "gold_coin",
                    groupTag = "coin"
                ),
                SceneNode2D(
                    id = "go_gem",
                    name = "energy_gem",
                    type = Node2DType.AREA_2D,
                    x = 504.0,
                    y = 308.0,
                    width = 26.0,
                    height = 26.0,
                    zIndex = 5,
                    spriteName = "energy_gem",
                    groupTag = "coin"
                ),
                SceneNode2D(
                    id = "go_hud_score",
                    name = "hud_score",
                    type = Node2DType.LABEL_UI,
                    x = 190.0,
                    y = 342.0,
                    zIndex = 20,
                    tintHex = "#F8FAFC",
                    text = "Defold 地牢 · 得分: 0  生命: 3"
                ),
                SceneNode2D(
                    id = "go_hud_hint",
                    name = "hud_hint",
                    type = Node2DType.LABEL_UI,
                    x = 320.0,
                    y = 12.0,
                    scaleX = 0.78,
                    scaleY = 0.78,
                    zIndex = 20,
                    tintHex = "#CBD5E1",
                    text = "方向键移动 · A键/点屏二段跳 · 收集全部金币与宝石"
                ),
                SceneNode2D(
                    id = "go_hud_banner",
                    name = "hud_banner",
                    type = Node2DType.LABEL_UI,
                    x = 320.0,
                    y = 190.0,
                    scaleX = 1.35,
                    scaleY = 1.35,
                    zIndex = 25,
                    tintHex = "#4ADE80",
                    text = ""
                )
            ),
            animations = listOf(
                SpriteAnimation2D("anim_coin", "coin_spin", listOf("gold_coin", "energy_gem"), fps = 4.0, loop = true)
            ),
            sounds = SynthSound2D.defaultBank()
        )

        val luaCode = """
-- 霓虹地牢骑士 — 纯正官方 Defold 2D Lua (.script)
-- 使用官方 tilemap.get_tile 碰撞、Y-up 重力、go.animate 弹性形变与动态光源

go.property("moveSpeed", 210)
go.property("jumpForce", 435)
go.property("gravity", 960)

local TILE_SIZE = 24
local HALF_W = 11
local HALF_H = 13

local function tile_at_world(wx, wy)
    local tx = math.floor(wx / TILE_SIZE) + 1
    local ty = math.floor(wy / TILE_SIZE) + 1
    return tilemap.get_tile("/level#tilemap", "layer1", tx, ty)
end

local function is_solid_box(cx, cy)
    local t1 = tile_at_world(cx - HALF_W, cy - HALF_H)
    local t2 = tile_at_world(cx + HALF_W, cy - HALF_H)
    local t3 = tile_at_world(cx - HALF_W, cy + HALF_H)
    local t4 = tile_at_world(cx + HALF_W, cy + HALF_H)
    return (t1 > 0 and t1 ~= 4) or (t2 > 0 and t2 ~= 4) or (t3 > 0 and t3 ~= 4) or (t4 > 0 and t4 ~= 4)
end

local function is_spike_box(cx, cy)
    local t1 = tile_at_world(cx - 8, cy - 10)
    local t2 = tile_at_world(cx + 8, cy - 10)
    return t1 == 4 or t2 == 4
end

local function update_hud(self)
    label.set_text("/hud_score#label", "Defold 地牢 · 得分: " .. self.score .. "  生命: " .. self.hp)
    if self.victory then
        label.set_text("/hud_banner#label", "地牢通关！得分 " .. self.score .. "\n按 A 键或点击画面再闯一次")
    elseif self.game_over then
        label.set_text("/hud_banner#label", "挑战失败 · 得分 " .. self.score .. "\n按 A 键或点击画面重新出发")
    else
        label.set_text("/hud_banner#label", "")
    end
end

local function reset_level(self)
    self.score = 0
    self.hp = 3
    self.vx = 0
    self.vy = 0
    self.jumps_left = 2
    self.hurt_cd = 0
    self.slime_dir = 1
    self.move_dir = 0
    self.want_jump = false
    self.victory = false
    self.game_over = false
    self.collected = { false, false, false }
    go.set_position(vmath.vector3(76, 42, 0), "/player")
    go.set_position(vmath.vector3(384, 206, 0), "/slime_patrol")
    msg.post("/coin_1", "enable")
    msg.post("/coin_2", "enable")
    msg.post("/energy_gem", "enable")
    update_hud(self)
end

function init(self)
    msg.post(".", "acquire_input_focus")
    self.pickups = { "/coin_1", "/coin_2", "/energy_gem" }
    reset_level(self)
end

function on_input(self, action_id, action)
    if self.game_over or self.victory then
        if (action_id == hash("action_a") or action_id == hash("start") or action_id == hash("touch")) and action.pressed then
            reset_level(self)
        end
        return
    end

    if action_id == hash("left") and action.value > 0 then self.move_dir = -1 end
    if action_id == hash("right") and action.value > 0 then self.move_dir = 1 end
    if (action_id == hash("action_a") or action_id == hash("up")) and action.pressed then
        self.want_jump = true
    end
    if action_id == hash("touch") then
        local p = go.get_position("/player")
        if action.value > 0 then
            if action.x < p.x - 20 then self.move_dir = -1
            elseif action.x > p.x + 20 then self.move_dir = 1 end
        end
        if action.pressed then self.want_jump = true end
    end
end

local function take_damage(self, p)
    self.hp = self.hp - 1
    self.hurt_cd = 0.9
    self.vy = 250
    sound.play("#hit")
    msg.post("camera", "shake", { mag = 7, dur = 0.25 })
    go.set_position(p, "/burst_fx")
    particlefx.play("/burst_fx#particlefx")
    if self.hp <= 0 then self.game_over = true end
    update_hud(self)
end

function update(self, dt)
    if self.game_over or self.victory then return end
    if self.hurt_cd > 0 then self.hurt_cd = self.hurt_cd - dt end

    local p = go.get_position("/player")
    self.vx = self.move_dir * self.moveSpeed
    if self.move_dir < 0 then sprite.set_hflip("/player#sprite", true)
    elseif self.move_dir > 0 then sprite.set_hflip("/player#sprite", false) end

    if self.want_jump and self.jumps_left > 0 then
        self.vy = self.jumpForce
        self.jumps_left = self.jumps_left - 1
        sound.play("#jump")
        go.animate("/player", "scale", go.PLAYBACK_ONCE_PINGPONG, vmath.vector3(0.82, 1.24, 1), go.EASING_OUTQUAD, 0.18)
        go.set_position(vmath.vector3(p.x, p.y - 12, 0), "/burst_fx")
        particlefx.play("/burst_fx#particlefx")
    end
    self.move_dir = 0
    self.want_jump = false

    -- Defold Y-up gravity (negative Y is down)
    self.vy = self.vy - self.gravity * dt

    -- Horizontal tile collision
    local next_x = p.x + self.vx * dt
    if not is_solid_box(next_x, p.y) then
        p.x = next_x
    else
        self.vx = 0
    end

    -- Vertical tile collision
    local next_y = p.y + self.vy * dt
    if not is_solid_box(p.x, next_y) then
        p.y = next_y
    else
        if self.vy < 0 then
            self.jumps_left = 2
        end
        self.vy = 0
    end

    go.set_position(p, "/player")
    go.set_position(p, "/hero_light")

    -- Patrol slime enemy
    local sp = go.get_position("/slime_patrol")
    sp.x = sp.x + self.slime_dir * 70 * dt
    if sp.x > 420 then self.slime_dir = -1
    elseif sp.x < 344 then self.slime_dir = 1 end
    go.set_position(sp, "/slime_patrol")

    if math.abs(p.x - sp.x) < 24 and math.abs(p.y - sp.y) < 24 and self.hurt_cd <= 0 then
        take_damage(self, p)
    end

    -- Spike tile hazard check
    if is_spike_box(p.x, p.y) and self.hurt_cd <= 0 then
        take_damage(self, p)
    end

    -- Collect coins & energy gem
    local remaining = 0
    for i = 1, #self.pickups do
        if not self.collected[i] then
            local cid = self.pickups[i]
            local cp = go.get_position(cid)
            if math.abs(p.x - cp.x) < 24 and math.abs(p.y - cp.y) < 24 then
                self.collected[i] = true
                msg.post(cid, "disable")
                self.score = self.score + 50
                sound.play("#coin")
                go.set_position(cp, "/burst_fx")
                particlefx.play("/burst_fx#particlefx")
                update_hud(self)
            else
                remaining = remaining + 1
            end
        end
    end

    if remaining == 0 and not self.victory then
        self.victory = true
        sound.play("#powerup")
        update_hud(self)
    end
end
        """.trimIndent()

        return GameProject(
            userId = userId,
            title = "霓虹地牢骑士",
            description = "纯正 Defold 2D 横版 TileMap 平台跳跃工程：含 tilemap.get_tile 碰撞、二段跳形变动画、动态点光源与 .fp 霓虹辉光。",
            orientation = orientation.wireValue,
            engineType = EngineType.DEFOLD_2D.wireValue,
            code = luaCode,
            shaderCode = ShaderCompiler.presetSource(ShaderPreset.NEON_BLOOM, EngineType.DEFOLD_2D),
            sceneJson = Scene2DCodec.toJson(scene),
            aiSummary = "已创建纯正 Defold 2D 地牢工程「霓虹地牢骑士」，支持 TileMap 涂鸦、动态光源与桌面 Defold 双向导入导出。",
            tunableParams = listOf(
                TunableParam("moveSpeed", "移动速度", 100.0, 380.0, 10.0, 210.0),
                TunableParam("jumpForce", "跳跃力度", 260.0, 620.0, 15.0, 435.0),
                TunableParam("gravity", "世界重力", 450.0, 1500.0, 30.0, 960.0),
                TunableParam("bloom_strength", "辉光强度(Shader)", 0.0, 1.8, 0.05, 0.65)
            ),
            sprites = listOf(
                StarterTemplates.presetSprites[3], // pixel_hero
                StarterTemplates.presetSprites[4], // slime_enemy
                StarterTemplates.presetSprites[2], // gold_coin
                StarterTemplates.presetSprites[5]  // energy_gem
            )
        )
    }
}
