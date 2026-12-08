package com.example.domain.model

object StarterTemplates {

    val presetSprites: List<PixelSprite> = listOf(
        PixelSprite(
            id = "hero_ship",
            name = "hero_ship",
            size = 16L,
            palette = listOf("#38BDF8", "#E0F2FE", "#1D4ED8", "#F59E0B"),
            rows = listOf(
                ".......AA.......",
                ".......AA.......",
                "......ABBA......",
                "......ABBA......",
                ".....AABBAA.....",
                ".....ABCCBA.....",
                "....AABCCCAA....",
                "...AAABCCCBAAA..",
                "..AAAACCCCAAAA..",
                ".AA.AACCCCAA.AA.",
                ".A..AAACCCAA..A.",
                "....AACCCCAA....",
                ".....AC..CA.....",
                ".....DD..DD.....",
                ".....D....D.....",
                "................"
            )
        ),
        PixelSprite(
            id = "alien_ufo",
            name = "alien_ufo",
            size = 16L,
            palette = listOf("#F43F5E", "#FDA4AF", "#881337", "#FACC15"),
            rows = listOf(
                "................",
                ".....AAAAAA.....",
                "...AABBBBBAA....",
                "..AABBBBBBBAA...",
                "..AACCCACCCAA...",
                ".AAACCCACCCAAA..",
                ".AAAAAAAAAAAAA..",
                ".AADAAADAAADAA..",
                "..AAAAAAAAAAA...",
                "...AA.AAA.AA....",
                "..AA..AAA..AA...",
                ".AA....A....AA..",
                "................",
                "................",
                "................",
                "................"
            )
        ),
        PixelSprite(
            id = "gold_coin",
            name = "gold_coin",
            size = 16L,
            palette = listOf("#F59E0B", "#FDE047", "#B45309"),
            rows = listOf(
                "................",
                ".....AAAAAA.....",
                "...AABBBBBBAA...",
                "..AABBBBBBBBAA..",
                "..ABBBBCCBBBBA..",
                ".ABBBBCAACBBBBA.",
                ".ABBBBCBBCBBBBA.",
                ".ABBBBCBBCBBBBA.",
                ".ABBBBCBBCBBBBA.",
                ".ABBBBCBBCBBBBA.",
                ".ABBBBCAACBBBBA.",
                "..ABBBBCCBBBBA..",
                "..AABBBBBBBBAA..",
                "...AACCCCCCAA...",
                ".....CCCCCC.....",
                "................"
            )
        ),
        PixelSprite(
            id = "pixel_hero",
            name = "pixel_hero",
            size = 16L,
            palette = listOf("#2563EB", "#93C5FD", "#FDE68A", "#1E293B"),
            rows = listOf(
                "....AAAAAAAA....",
                "...AAAAAAAAAA...",
                "...AABBBBBBAA...",
                "...CCCCCCCCCC...",
                "...CCDCCCDCCC...",
                "...CCCCCCCCCC...",
                "....CCCCCCCC....",
                "...AAAAAAAAAA...",
                "..AABBBBBBBBAA..",
                "..AACAAAAAAAAC..",
                "..CC.AAAAAA.CC..",
                ".....AAAAAA.....",
                "....AAA..AAA....",
                "....AA....AA....",
                "...DDD....DDD...",
                "................"
            )
        ),
        PixelSprite(
            id = "slime_enemy",
            name = "slime_enemy",
            size = 16L,
            palette = listOf("#10B981", "#6EE7B7", "#065F46", "#FFFFFF"),
            rows = listOf(
                "................",
                "................",
                "......AAAA......",
                "....AABBBBAA....",
                "...AABBBBBBAA...",
                "..AABBBBBBBBAA..",
                "..AABDDDDDBBAA..",
                ".AAADCDDDCDCAAA.",
                ".AAADCDDDCDCAAA.",
                ".AAAAAAAAAAAAAA.",
                ".AAACCCCCCCAAAA.",
                ".AAACCCCCCCAAAA.",
                "..ACCCCCCCCCCA..",
                "...CCCCCCCCCC...",
                "................",
                "................"
            )
        ),
        PixelSprite(
            id = "energy_gem",
            name = "energy_gem",
            size = 16L,
            palette = listOf("#8B5CF6", "#DDD6FE", "#5B21B6"),
            rows = listOf(
                ".......AA.......",
                "......ABBA......",
                ".....ABBBBA.....",
                "....ABBBBBBA....",
                "...ABBBBBBBBA...",
                "..ABBBCCCCBBBA..",
                "..ABBCCCCCCBBA..",
                "..ABCCCCCCCCBA..",
                "...ACCCCCCCCA...",
                "....ACCCCCCA....",
                ".....ACCCCAA....",
                "......ACCAA.....",
                ".......AAA......",
                "........A.......",
                "................",
                "................"
            )
        )
    )

    fun neonSpaceShooter(userId: String): GameProject = GameProject(
        userId = userId,
        title = "霓虹太空防线",
        description = "经典竖屏街机弹幕射击模板，支持虚拟手柄、连击计分与 AI 一键改造。",
        orientation = GameOrientation.PORTRAIT.wireValue,
        aiSummary = "已初始化「霓虹太空防线」模板，可直接在试玩页操控或让 AI 添加 Boss 与道具。",
        tunableParams = listOf(
            TunableParam("playerSpeed", "飞船移速", 100.0, 420.0, 10.0, 230.0),
            TunableParam("fireInterval", "射击间隔(秒)", 0.08, 0.45, 0.02, 0.18),
            TunableParam("enemySpeed", "敌机速度", 60.0, 260.0, 10.0, 115.0),
            TunableParam("spawnRate", "刷怪频率", 0.4, 2.5, 0.1, 1.1)
        ),
        sprites = listOf(presetSprites[0], presetSprites[1], presetSprites[2]),
        code = """
// 霓虹太空防线 — PocketEngine 示例工程
let player = { x: 180, y: 540, w: 38, h: 38, cooldown: 0, hp: 3 };
let bullets = [];
let enemies = [];
let coins = [];
let particles = [];
let stars = [];
let spawnTimer = 0;
let gameOver = false;

function onInit() {
  stars = [];
  for (let i = 0; i < 42; i++) {
    stars.push({
      x: Math.random() * WIDTH,
      y: Math.random() * HEIGHT,
      s: 1 + Math.random() * 2,
      v: 30 + Math.random() * 90
    });
  }
  resetGame();
}

function resetGame() {
  player = { x: WIDTH / 2, y: HEIGHT - 90, w: 38, h: 38, cooldown: 0, hp: 3 };
  bullets = [];
  enemies = [];
  coins = [];
  particles = [];
  spawnTimer = 0;
  score = 0;
  gameOver = false;
}

function addBurst(x, y, color, count) {
  for (let i = 0; i < count; i++) {
    const a = Math.random() * Math.PI * 2;
    const sp = 40 + Math.random() * 140;
    particles.push({ x, y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp, life: 0.45, color });
  }
}

function onUpdate(dt) {
  for (const st of stars) {
    st.y += st.v * dt;
    if (st.y > HEIGHT) { st.y = 0; st.x = Math.random() * WIDTH; }
  }

  if (gameOver) {
    if (INPUT.justPressed('a') || INPUT.justPressed('start') || INPUT.pointerJustPressed) resetGame();
    return;
  }

  const spd = PARAMS.playerSpeed || 230;
  if (INPUT.left) player.x -= spd * dt;
  if (INPUT.right) player.x += spd * dt;
  if (INPUT.up) player.y -= spd * dt;
  if (INPUT.down) player.y += spd * dt;
  if (INPUT.pointerDown) {
    const dx = INPUT.pointerX - player.x;
    const dy = (INPUT.pointerY - 26) - player.y;
    const dist = Math.hypot(dx, dy);
    if (dist > 3) {
      const step = Math.min(dist, spd * 1.45 * dt);
      player.x += (dx / dist) * step;
      player.y += (dy / dist) * step;
    }
  }
  player.x = Math.max(22, Math.min(WIDTH - 22, player.x));
  player.y = Math.max(80, Math.min(HEIGHT - 28, player.y));

  player.cooldown -= dt;
  if ((INPUT.a || INPUT.b || INPUT.pointerDown) && player.cooldown <= 0) {
    bullets.push({ x: player.x, y: player.y - 20, vy: -460 });
    player.cooldown = PARAMS.fireInterval || 0.18;
    playTone(620, 0.04);
  }

  spawnTimer += dt * (PARAMS.spawnRate || 1.1);
  if (spawnTimer >= 1.0) {
    spawnTimer = 0;
    enemies.push({
      x: 24 + Math.random() * (WIDTH - 48),
      y: -24,
      w: 34,
      h: 34,
      vy: (PARAMS.enemySpeed || 115) + Math.random() * 45
    });
  }

  for (let i = bullets.length - 1; i >= 0; i--) {
    bullets[i].y += bullets[i].vy * dt;
    if (bullets[i].y < -20) bullets.splice(i, 1);
  }

  for (let i = enemies.length - 1; i >= 0; i--) {
    const e = enemies[i];
    e.y += e.vy * dt;

    let hit = false;
    for (let j = bullets.length - 1; j >= 0; j--) {
      const b = bullets[j];
      if (Math.abs(b.x - e.x) < 20 && Math.abs(b.y - e.y) < 20) {
        bullets.splice(j, 1);
        enemies.splice(i, 1);
        score += 10;
        addBurst(e.x, e.y, '#F43F5E', 10);
        playTone(260, 0.07);
        if (Math.random() < 0.28) {
          coins.push({ x: e.x, y: e.y, vy: 95 });
        }
        hit = true;
        break;
      }
    }
    if (hit) continue;

    if (Math.abs(player.x - e.x) < 24 && Math.abs(player.y - e.y) < 24) {
      enemies.splice(i, 1);
      player.hp -= 1;
      addBurst(player.x, player.y, '#FACC15', 14);
      playTone(130, 0.14);
      if (player.hp <= 0) gameOver = true;
    } else if (e.y > HEIGHT + 30) {
      enemies.splice(i, 1);
    }
  }

  for (let i = coins.length - 1; i >= 0; i--) {
    const c = coins[i];
    c.y += c.vy * dt;
    if (Math.abs(c.x - player.x) < 26 && Math.abs(c.y - player.y) < 26) {
      score += 25;
      coins.splice(i, 1);
      playTone(880, 0.06);
    } else if (c.y > HEIGHT + 20) {
      coins.splice(i, 1);
    }
  }

  for (let i = particles.length - 1; i >= 0; i--) {
    const p = particles[i];
    p.x += p.vx * dt;
    p.y += p.vy * dt;
    p.life -= dt;
    if (p.life <= 0) particles.splice(i, 1);
  }
}

function onDraw(ctx) {
  ctx.fillStyle = '#090D1A';
  ctx.fillRect(0, 0, WIDTH, HEIGHT);

  ctx.fillStyle = 'rgba(226, 232, 240, 0.65)';
  for (const st of stars) ctx.fillRect(st.x, st.y, st.s, st.s);

  for (const c of coins) drawSprite('gold_coin', c.x - 12, c.y - 12, 24, 24);
  for (const e of enemies) drawSprite('alien_ufo', e.x - 17, e.y - 17, 34, 34);

  ctx.fillStyle = '#38BDF8';
  for (const b of bullets) ctx.fillRect(b.x - 2, b.y - 8, 4, 14);

  drawSprite('hero_ship', player.x - 19, player.y - 19, 38, 38);

  for (const p of particles) {
    ctx.globalAlpha = Math.max(0, p.life * 2);
    ctx.fillStyle = p.color;
    ctx.fillRect(p.x - 2, p.y - 2, 4, 4);
  }
  ctx.globalAlpha = 1;

  ctx.fillStyle = '#F8FAFC';
  ctx.font = 'bold 16px sans-serif';
  ctx.fillText('得分: ' + score, 16, 30);
  ctx.fillText('生命: ' + '♥'.repeat(Math.max(0, player.hp)), WIDTH - 108, 30);
  ctx.fillStyle = 'rgba(148, 163, 184, 0.85)';
  ctx.font = '12px sans-serif';
  ctx.fillText('滑屏/方向键移动 · 触摸或A键射击', 16, HEIGHT - 12);

  if (gameOver) {
    ctx.fillStyle = 'rgba(15, 23, 42, 0.84)';
    ctx.fillRect(36, HEIGHT / 2 - 68, WIDTH - 72, 136);
    ctx.fillStyle = '#F8FAFC';
    ctx.font = 'bold 24px sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('任务结束', WIDTH / 2, HEIGHT / 2 - 20);
    ctx.font = '15px sans-serif';
    ctx.fillStyle = '#93C5FD';
    ctx.fillText('最终得分: ' + score + ' · 点击画面或按A重开', WIDTH / 2, HEIGHT / 2 + 18);
    ctx.textAlign = 'left';
  }
}
""".trimIndent()
    )

    fun pixelPlatformer(userId: String): GameProject = GameProject(
        userId = userId,
        title = "像素跃迁冒险",
        description = "横版/竖屏跑酷跳跃模板，含重力物理、二段跳与金币收集。",
        orientation = GameOrientation.LANDSCAPE.wireValue,
        aiSummary = "已初始化「像素跃迁冒险」横版平台模板。",
        tunableParams = listOf(
            TunableParam("runSpeed", "跑酷速度", 120.0, 420.0, 10.0, 210.0),
            TunableParam("gravity", "重力加速度", 500.0, 1600.0, 50.0, 980.0),
            TunableParam("jumpPower", "跳跃力度", 260.0, 620.0, 20.0, 410.0)
        ),
        sprites = listOf(presetSprites[3], presetSprites[4], presetSprites[2]),
        code = """
// 像素跃迁冒险 — 横版跑酷跳跃
let hero = { x: 96, y: 260, vy: 0, jumps: 0 };
let groundY = 308;
let obstacles = [];
let coins = [];
let timer = 0;
let dead = false;

function onInit() {
  resetRun();
}

function resetRun() {
  hero = { x: 96, y: groundY - 34, vy: 0, jumps: 0 };
  obstacles = [];
  coins = [];
  timer = 0;
  score = 0;
  dead = false;
}

function onUpdate(dt) {
  if (dead) {
    if (INPUT.justPressed('a') || INPUT.justPressed('start') || INPUT.pointerJustPressed) resetRun();
    return;
  }

  const speed = PARAMS.runSpeed || 210;
  const g = PARAMS.gravity || 980;
  const jump = PARAMS.jumpPower || 410;

  if ((INPUT.justPressed('a') || INPUT.justPressed('up') || INPUT.pointerJustPressed) && hero.jumps < 2) {
    hero.vy = -jump;
    hero.jumps++;
    playTone(hero.jumps === 1 ? 480 : 660, 0.06);
  }

  hero.vy += g * dt;
  hero.y += hero.vy * dt;
  if (hero.y >= groundY - 34) {
    hero.y = groundY - 34;
    hero.vy = 0;
    hero.jumps = 0;
  }

  timer += dt;
  if (timer > 1.25) {
    timer = 0;
    obstacles.push({ x: WIDTH + 30, y: groundY - 30 });
    if (Math.random() < 0.7) {
      coins.push({ x: WIDTH + 95, y: groundY - 95 - Math.random() * 65 });
    }
  }

  for (let i = obstacles.length - 1; i >= 0; i--) {
    const o = obstacles[i];
    o.x -= speed * dt;
    if (Math.abs(o.x - hero.x) < 22 && Math.abs(o.y - hero.y) < 24) {
      dead = true;
      playTone(140, 0.18);
    } else if (o.x < -40) {
      obstacles.splice(i, 1);
      score += 5;
    }
  }

  for (let i = coins.length - 1; i >= 0; i--) {
    const c = coins[i];
    c.x -= speed * dt;
    if (Math.abs(c.x - hero.x) < 24 && Math.abs(c.y - hero.y) < 24) {
      score += 20;
      coins.splice(i, 1);
      playTone(840, 0.05);
    } else if (c.x < -30) {
      coins.splice(i, 1);
    }
  }
}

function onDraw(ctx) {
  ctx.fillStyle = '#0F172A';
  ctx.fillRect(0, 0, WIDTH, HEIGHT);

  ctx.fillStyle = '#1E293B';
  ctx.fillRect(0, groundY, WIDTH, HEIGHT - groundY);
  ctx.fillStyle = '#38BDF8';
  ctx.fillRect(0, groundY, WIDTH, 4);

  for (const c of coins) drawSprite('gold_coin', c.x - 12, c.y - 12, 24, 24);
  for (const o of obstacles) drawSprite('slime_enemy', o.x - 16, o.y - 16, 32, 32);
  drawSprite('pixel_hero', hero.x - 18, hero.y - 18, 36, 36);

  ctx.fillStyle = '#F8FAFC';
  ctx.font = 'bold 18px sans-serif';
  ctx.fillText('得分: ' + score, 20, 32);
  ctx.font = '13px sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText('点屏幕 / A 键 二段跳', WIDTH - 156, 32);

  if (dead) {
    ctx.fillStyle = 'rgba(15, 23, 42, 0.85)';
    ctx.fillRect(WIDTH / 2 - 140, HEIGHT / 2 - 55, 280, 110);
    ctx.fillStyle = '#F8FAFC';
    ctx.textAlign = 'center';
    ctx.font = 'bold 22px sans-serif';
    ctx.fillText('挑战结束 · 得分 ' + score, WIDTH / 2, HEIGHT / 2 - 8);
    ctx.font = '14px sans-serif';
    ctx.fillStyle = '#38BDF8';
    ctx.fillText('点击屏幕或按 A 键重新出发', WIDTH / 2, HEIGHT / 2 + 26);
    ctx.textAlign = 'left';
  }
}
""".trimIndent()
    )
}
