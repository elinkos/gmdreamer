package com.example.domain.runtime

/**
 * Modular JavaScript 2D Engine Runtime core embedded in the WebView preview:
 * - Authentic Defold 2D Bottom-Left Y-Up Coordinate Pipeline & Scene Graph
 * - Genuine 1-Based Lua 5.1 Table Stdlib + `require(...)` Module Loader
 * - Full Official Defold 2D APIs (`go`, `go.animate`, `factory`, `label`, `sprite`,
 *   `tilemap`, `timer`, `msg`, `sound`, `particlefx`, `physics`, `sys`, `vmath`)
 * - 2D TileMap Renderer & Solid/Hazard AABB Collision
 * - 2D Particle System (`particlefx` / `CPUParticles2D`)
 * - 2D Dynamic Lighting (`PointLight2D` + ambient lightmap)
 * - 2D Camera (`camera` smooth follow, zoom, screen shake)
 * - Procedural WebAudio SFX Synthesizer (`sound.play` / `playSfx`)
 * - Legacy Godot 4 / HTML5 JS shims preserved for pre-existing saved projects
 */
object Engine2DJsCore {

    fun buildCoreScript(): String = """
  const rawScene = window.__PF_SCENE_DATA || { world: {}, nodes: [], tileMap: { tileSize: 24, cols: 15, rows: 15, palette: [], grid: [] }, animations: [], sounds: [] };
  const worldCfg = Object.assign({ gravity: 0, bgColorHex: '#090D1A', ambientLight: 1.0, shaderEnabled: false, showPhysicsDebug: false }, rawScene.world || {});
  const isDefoldYUp = (window.__PF_ENGINE_TYPE === 'defold');

  function toCanvasY(y) {
    return isDefoldYUp ? (window.HEIGHT - y) : y;
  }

  const soundMap = {};
  (rawScene.sounds || []).forEach(function(s) { soundMap[s.name] = s; });

  const animMap = {};
  (rawScene.animations || []).forEach(function(a) { animMap[a.name] = a; });

  const tilePaletteList = ((rawScene.tileMap && rawScene.tileMap.palette) || []).slice();
  const tilePaletteMap = {};
  const tileSymbolToIndex = {};
  tilePaletteList.forEach(function(t, idx) {
    tilePaletteMap[t.symbol] = t;
    tileSymbolToIndex[t.symbol] = idx + 1;
  });

  function hasAnySceneContent() {
    if ((rawScene.nodes || []).length > 0) return true;
    const grid = (rawScene.tileMap && rawScene.tileMap.grid) || [];
    for (let r = 0; r < grid.length; r++) {
      const row = grid[r] || '';
      for (let c = 0; c < row.length; c++) {
        if (row[c] !== '.' && row[c] !== ' ') return true;
      }
    }
    return false;
  }

  let audioCtx = null;
  function ensureAudio() {
    if (!audioCtx) audioCtx = new (window.AudioContext || window.webkitAudioContext)();
    if (audioCtx.state === 'suspended') audioCtx.resume();
    return audioCtx;
  }

  window.playTone = function(freq, dur) {
    try {
      const ac = ensureAudio();
      const osc = ac.createOscillator();
      const gain = ac.createGain();
      osc.type = 'square';
      osc.frequency.value = freq || 440;
      gain.gain.setValueAtTime(0.05, ac.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ac.currentTime + (dur || 0.06));
      osc.connect(gain);
      gain.connect(ac.destination);
      osc.start();
      osc.stop(ac.currentTime + (dur || 0.06));
    } catch (_) {}
  };

  window.playSfx = function(name) {
    try {
      const cleanName = String(name || '').replace(/^.*#/, '').replace(/^\/+/, '');
      const def = soundMap[cleanName] || soundMap[cleanName.toLowerCase()];
      if (!def) { window.playTone(520, 0.07); return; }
      const ac = ensureAudio();
      const osc = ac.createOscillator();
      const gain = ac.createGain();
      const dur = Math.max(0.03, Math.min(1.5, Number(def.duration) || 0.1));
      osc.type = def.waveform || 'square';
      osc.frequency.setValueAtTime(Math.max(40, Number(def.freqStart) || 440), ac.currentTime);
      osc.frequency.exponentialRampToValueAtTime(Math.max(40, Number(def.freqEnd) || 220), ac.currentTime + dur);
      const vol = Math.max(0.02, Math.min(0.4, Number(def.volume) || 0.2));
      gain.gain.setValueAtTime(vol * 0.35, ac.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ac.currentTime + dur);
      osc.connect(gain);
      gain.connect(ac.destination);
      osc.start();
      osc.stop(ac.currentTime + dur);
    } catch (_) {}
  };

  const particles = [];
  const activeTweens = [];
  const activeTimers = [];
  const pendingMessages = [];
  const guiNodes = [];
  const guiById = {};
  const activeOverlaps = {};
  let timerIdCounter = 1;
  let factoryIdCounter = 1;
  let guiIdCounter = 1;

  const cameraState = { x: window.WIDTH / 2, y: window.HEIGHT / 2, zoom: 1, shakeTime: 0, shakeMag: 0 };
  const lightCanvas = document.createElement('canvas');
  lightCanvas.width = window.WIDTH;
  lightCanvas.height = window.HEIGHT;
  const lightCtx = lightCanvas.getContext('2d');
  const tintCanvas = document.createElement('canvas');
  tintCanvas.width = 64;
  tintCanvas.height = 64;
  const tintCtx = tintCanvas.getContext('2d');

  const runtimeNodes = [];
  const nodeByName = {};
  const nodeById = {};

  function sanitizeDefoldLookup(raw) {
    if (!raw) return '';
    return String(raw)
      .replace(/#.*$/, '')
      .replace(/^\/+/, '')
      .trim();
  }

  function indexNode(n) {
    nodeByName[n.name] = n;
    nodeByName[n.name.toLowerCase()] = n;
    const snake = n.name.replace(/([a-z0-9])([A-Z])/g, '$1_$2').toLowerCase();
    nodeByName[snake] = n;
    nodeById[n.id] = n;
    nodeById[n.id.replace(/^\/+/, '')] = n;
  }

  function hydrateNode(src) {
    const n = {
      id: src.id || ('n_' + Math.random().toString(36).slice(2, 8)),
      name: src.name || 'Node',
      type: src.type || 'sprite',
      parentId: src.parentId || 'root',
      x: Number(src.x) || 0,
      y: Number(src.y) || 0,
      width: Number(src.width) || 32,
      height: Number(src.height) || 32,
      rotationDeg: Number(src.rotationDeg) || 0,
      scaleX: typeof src.scaleX === 'number' ? src.scaleX : 1,
      scaleY: typeof src.scaleY === 'number' ? src.scaleY : 1,
      zIndex: Number(src.zIndex) || 0,
      visible: src.visible !== false,
      spriteName: src.spriteName || '',
      animName: src.animName || '',
      animTimer: 0,
      tintHex: src.tintHex || '#FFFFFF',
      tintVec: null,
      alpha: typeof src.alpha === 'number' ? src.alpha : 1,
      flipH: !!src.flipH,
      flipV: !!src.flipV,
      groupTag: src.groupTag || '',
      gravityScale: typeof src.gravityScale === 'number' ? src.gravityScale : 1,
      bounce: typeof src.bounce === 'number' ? src.bounce : 0.1,
      isTrigger: !!src.isTrigger,
      vx: 0,
      vy: 0,
      onFloor: false,
      onWall: false,
      onCeiling: false,
      particleColor: src.particleColor || '#38BDF8',
      particleRate: Number(src.particleRate) || 12,
      particleSpeed: Number(src.particleSpeed) || 70,
      particleLife: Number(src.particleLife) || 0.7,
      particleSize: Number(src.particleSize) || 4,
      emitAccum: 0,
      lightColor: src.lightColor || '#FDE047',
      lightRadius: Number(src.lightRadius) || 130,
      lightIntensity: typeof src.lightIntensity === 'number' ? src.lightIntensity : 0.85,
      cameraZoom: Number(src.cameraZoom) || 1,
      followTarget: src.followTarget || 'Player',
      text: src.text || '',
      destroyed: false
    };
    n.position = {
      get x() { return n.x; },
      set x(v) { n.x = v; },
      get y() { return n.y; },
      set y(v) { n.y = v; }
    };
    n.velocity = {
      get x() { return n.vx; },
      set x(v) { n.vx = v; },
      get y() { return n.vy; },
      set y(v) { n.vy = v; }
    };
    n.queue_free = function() { ENGINE.removeNode(n); };
    return n;
  }

  function resetSceneNodes() {
    runtimeNodes.length = 0;
    for (const k in nodeByName) delete nodeByName[k];
    for (const k in nodeById) delete nodeById[k];
    particles.length = 0;
    activeTweens.length = 0;
    activeTimers.length = 0;
    pendingMessages.length = 0;
    guiNodes.length = 0;
    for (const k in guiById) delete guiById[k];
    for (const k in activeOverlaps) delete activeOverlaps[k];
    const srcList = rawScene.nodes || [];
    for (let i = 0; i < srcList.length; i++) {
      const n = hydrateNode(srcList[i]);
      runtimeNodes.push(n);
      indexNode(n);
    }
  }

  function getTileDefAt(col, row) {
    const tm = rawScene.tileMap;
    if (!tm || !tm.grid || row < 0 || row >= tm.rows || col < 0 || col >= tm.cols) return null;
    const line = tm.grid[row] || '';
    const sym = line[col];
    if (!sym || sym === '.' || sym === ' ') return null;
    return tilePaletteMap[sym] || { symbol: sym, colorHex: '#334155', borderHex: '#64748B', solid: true, hazard: false };
  }

  function isSolidAtRect(cx, cy, w, h) {
    const tm = rawScene.tileMap;
    if (!tm || !tm.grid || tm.grid.length === 0) return false;
    const ts = tm.tileSize || 24;
    const canvasY = toCanvasY(cy);
    const halfW = w * 0.44;
    const halfH = h * 0.46;
    const c0 = Math.floor((cx - halfW) / ts);
    const c1 = Math.floor((cx + halfW) / ts);
    const r0 = Math.floor((canvasY - halfH) / ts);
    const r1 = Math.floor((canvasY + halfH) / ts);
    for (let r = r0; r <= r1; r++) {
      for (let c = c0; c <= c1; c++) {
        const def = getTileDefAt(c, r);
        if (def && def.solid) return true;
      }
    }
    return false;
  }

  function isHazardAtRect(cx, cy, w, h) {
    const tm = rawScene.tileMap;
    if (!tm || !tm.grid || tm.grid.length === 0) return false;
    const ts = tm.tileSize || 24;
    const canvasY = toCanvasY(cy);
    const halfW = w * 0.38;
    const halfH = h * 0.40;
    const c0 = Math.floor((cx - halfW) / ts);
    const c1 = Math.floor((cx + halfW) / ts);
    const r0 = Math.floor((canvasY - halfH) / ts);
    const r1 = Math.floor((canvasY + halfH) / ts);
    for (let r = r0; r <= r1; r++) {
      for (let c = c0; c <= c1; c++) {
        const def = getTileDefAt(c, r);
        if (def && def.hazard) return true;
      }
    }
    return false;
  }

  function resolveStaticNodeOverlap(mover, dx, dy) {
    for (let i = 0; i < runtimeNodes.length; i++) {
      const other = runtimeNodes[i];
      if (other === mover || other.destroyed || !other.visible || other.type !== 'static') continue;
      if (Math.abs(mover.x - other.x) < (mover.width + other.width) * 0.48 &&
          Math.abs(mover.y - other.y) < (mover.height + other.height) * 0.48) {
        if (dx !== 0) {
          mover.x = dx > 0 ? other.x - (mover.width + other.width) * 0.48 : other.x + (mover.width + other.width) * 0.48;
          mover.vx = 0;
          mover.onWall = true;
        }
        if (dy !== 0) {
          if (isDefoldYUp) {
            if (dy < 0) {
              mover.y = other.y + (mover.height + other.height) * 0.48;
              mover.onFloor = true;
            } else {
              mover.y = other.y - (mover.height + other.height) * 0.48;
              mover.onCeiling = true;
            }
          } else {
            if (dy > 0) {
              mover.y = other.y - (mover.height + other.height) * 0.48;
              mover.onFloor = true;
            } else {
              mover.y = other.y + (mover.height + other.height) * 0.48;
              mover.onCeiling = true;
            }
          }
          mover.vy = 0;
        }
      }
    }
  }

  function applyEasing(easing, t) {
    const c = Math.max(0, Math.min(1, t));
    if (easing === 'outquad') return 1 - (1 - c) * (1 - c);
    if (easing === 'inquad') return c * c;
    if (easing === 'inoutquad') return c < 0.5 ? 2 * c * c : 1 - Math.pow(-2 * c + 2, 2) / 2;
    if (easing === 'inoutsine') return -(Math.cos(Math.PI * c) - 1) / 2;
    if (easing === 'outback') {
      const c1 = 1.70158;
      const c3 = c1 + 1;
      return 1 + c3 * Math.pow(c - 1, 3) + c1 * Math.pow(c - 1, 2);
    }
    if (easing === 'outbounce') {
      const n1 = 7.5625, d1 = 2.75;
      if (c < 1 / d1) return n1 * c * c;
      if (c < 2 / d1) { const k = c - 1.5 / d1; return n1 * k * k + 0.75; }
      if (c < 2.5 / d1) { const k = c - 2.25 / d1; return n1 * k * k + 0.9375; }
      const k = c - 2.625 / d1; return n1 * k * k + 0.984375;
    }
    return c;
  }

  function readNodeProp(n, prop) {
    if (prop === 'position.x') return n.x;
    if (prop === 'position.y') return n.y;
    if (prop === 'position') return { x: n.x, y: n.y, z: 0 };
    if (prop === 'scale.x') return n.scaleX;
    if (prop === 'scale.y') return n.scaleY;
    if (prop === 'scale') return { x: n.scaleX, y: n.scaleY, z: 1 };
    if (prop === 'euler.z') return n.rotationDeg;
    if (prop === 'tint.w') return n.tintVec ? n.tintVec.w : n.alpha;
    if (prop === 'tint') return n.tintVec ? { x: n.tintVec.x, y: n.tintVec.y, z: n.tintVec.z, w: n.tintVec.w } : { x: 1, y: 1, z: 1, w: n.alpha };
    return 0;
  }

  function writeNodeProp(n, prop, val) {
    if (prop === 'position.x') n.x = Number(val) || 0;
    else if (prop === 'position.y') n.y = Number(val) || 0;
    else if (prop === 'position' && val && typeof val === 'object') { n.x = Number(val.x) || 0; n.y = Number(val.y) || 0; }
    else if (prop === 'scale.x') n.scaleX = Number(val) || 1;
    else if (prop === 'scale.y') n.scaleY = Number(val) || 1;
    else if (prop === 'scale') {
      if (typeof val === 'number') { n.scaleX = val; n.scaleY = val; }
      else if (val && typeof val === 'object') { n.scaleX = Number(val.x) || 1; n.scaleY = Number(val.y) || 1; }
    }
    else if (prop === 'euler.z') n.rotationDeg = Number(val) || 0;
    else if (prop === 'tint.w') {
      const a = Math.max(0, Math.min(1, Number(val)));
      n.alpha = a;
      if (n.tintVec) n.tintVec.w = a;
    }
    else if (prop === 'tint' && val && typeof val === 'object') {
      const r = Math.max(0, Math.min(2, Number(val.x)));
      const g = Math.max(0, Math.min(2, Number(val.y)));
      const b = Math.max(0, Math.min(2, Number(val.z)));
      const a = typeof val.w === 'number' ? Math.max(0, Math.min(1, val.w)) : 1;
      n.tintVec = { x: isNaN(r) ? 1 : r, y: isNaN(g) ? 1 : g, z: isNaN(b) ? 1 : b, w: a };
      n.alpha = a;
    }
  }

  function drawTintedSprite(ctx, spriteName, x, y, w, h, tintVec, tintHex) {
    const hasCustomVec = tintVec && (Math.abs(tintVec.x - 1) > 0.03 || Math.abs(tintVec.y - 1) > 0.03 || Math.abs(tintVec.z - 1) > 0.03);
    const hasCustomHex = !tintVec && tintHex && tintHex.toUpperCase() !== '#FFFFFF';
    if (!hasCustomVec && !hasCustomHex) {
      window.drawSprite(spriteName, x, y, w, h);
      return;
    }
    const tw = Math.max(8, Math.min(128, Math.ceil(w)));
    const th = Math.max(8, Math.min(128, Math.ceil(h)));
    if (tintCanvas.width !== tw || tintCanvas.height !== th) {
      tintCanvas.width = tw;
      tintCanvas.height = th;
    }
    tintCtx.clearRect(0, 0, tw, th);
    tintCtx.imageSmoothingEnabled = false;
    const origCtx = window.ctx;
    window.ctx = tintCtx;
    window.drawSprite(spriteName, 0, 0, tw, th);
    window.ctx = origCtx;

    if (hasCustomVec) {
      const r = Math.min(255, Math.round(tintVec.x * 255));
      const g = Math.min(255, Math.round(tintVec.y * 255));
      const b = Math.min(255, Math.round(tintVec.z * 255));
      const isFlash = tintVec.x > 1.15 || tintVec.y > 1.15 || tintVec.z > 1.15;
      tintCtx.globalCompositeOperation = isFlash ? 'source-atop' : 'multiply';
      tintCtx.fillStyle = isFlash ? 'rgba(' + r + ',' + g + ',' + b + ',0.72)' : ('rgb(' + r + ',' + g + ',' + b + ')');
      tintCtx.fillRect(0, 0, tw, th);
      if (!isFlash) {
        tintCtx.globalCompositeOperation = 'destination-in';
        window.ctx = tintCtx;
        window.drawSprite(spriteName, 0, 0, tw, th);
        window.ctx = origCtx;
      }
      tintCtx.globalCompositeOperation = 'source-over';
    } else if (hasCustomHex) {
      tintCtx.globalCompositeOperation = 'multiply';
      tintCtx.fillStyle = tintHex;
      tintCtx.fillRect(0, 0, tw, th);
      tintCtx.globalCompositeOperation = 'destination-in';
      window.ctx = tintCtx;
      window.drawSprite(spriteName, 0, 0, tw, th);
      window.ctx = origCtx;
      tintCtx.globalCompositeOperation = 'source-over';
    }
    ctx.imageSmoothingEnabled = false;
    ctx.drawImage(tintCanvas, x, y, w, h);
  }

  const ENGINE = {
    world: worldCfg,
    nodes: runtimeNodes,
    camera: cameraState,
    tileMap: rawScene.tileMap,
    hasScene: hasAnySceneContent(),
    resetScene: resetSceneNodes,
    getNode: function(nameOrId) {
      if (!nameOrId || nameOrId === '.') return runtimeNodes[0] || null;
      if (typeof nameOrId === 'object' && nameOrId.id) return nameOrId;
      const clean = sanitizeDefoldLookup(nameOrId);
      if (!clean) return runtimeNodes[0] || null;
      return nodeByName[clean] || nodeByName[clean.toLowerCase()] || nodeById[clean] || nodeById['/' + clean] || null;
    },
    getNodesInGroup: function(tag) {
      return runtimeNodes.filter(function(n) { return !n.destroyed && n.groupTag === tag; });
    },
    spawnNode: function(cfg) {
      const n = hydrateNode(cfg || {});
      runtimeNodes.push(n);
      indexNode(n);
      ENGINE.hasScene = true;
      return n;
    },
    removeNode: function(n) {
      if (!n) return;
      n.destroyed = true;
      const idx = runtimeNodes.indexOf(n);
      if (idx >= 0) runtimeNodes.splice(idx, 1);
      if (nodeByName[n.name] === n) delete nodeByName[n.name];
      if (nodeByName[n.name.toLowerCase()] === n) delete nodeByName[n.name.toLowerCase()];
      if (nodeById[n.id] === n) delete nodeById[n.id];
      if (nodeById[n.id.replace(/^\/+/, '')] === n) delete nodeById[n.id.replace(/^\/+/, '')];
    },
    moveAndSlide: function(node, dt) {
      if (!node) return;
      node.onFloor = false;
      node.onWall = false;
      node.onCeiling = false;
      const stepDt = Math.min(0.05, Math.max(0.001, dt || 0.016));
      const oldX = node.x;
      node.x += node.vx * stepDt;
      if (isSolidAtRect(node.x, node.y, node.width, node.height)) {
        node.x = oldX;
        node.vx = 0;
        node.onWall = true;
      }
      resolveStaticNodeOverlap(node, node.vx, 0);

      const oldY = node.y;
      node.y += node.vy * stepDt;
      if (isSolidAtRect(node.x, node.y, node.width, node.height)) {
        if (isDefoldYUp) {
          if (node.vy < 0) node.onFloor = true;
          else if (node.vy > 0) node.onCeiling = true;
        } else {
          if (node.vy > 0) node.onFloor = true;
          else if (node.vy < 0) node.onCeiling = true;
        }
        node.y = oldY;
        node.vy = 0;
      }
      resolveStaticNodeOverlap(node, 0, node.vy);

      const halfW = node.width * 0.5;
      const halfH = node.height * 0.5;
      if (node.x < halfW) { node.x = halfW; node.onWall = true; }
      if (node.x > window.WIDTH - halfW) { node.x = window.WIDTH - halfW; node.onWall = true; }
      if (isDefoldYUp) {
        if (node.y < halfH) {
          node.y = halfH;
          if (node.vy < 0) node.vy = 0;
          node.onFloor = true;
        }
        if (node.y > window.HEIGHT - halfH) { node.y = window.HEIGHT - halfH; node.onCeiling = true; }
      } else {
        if (node.y < halfH) { node.y = halfH; node.onCeiling = true; }
        if (node.y > window.HEIGHT - halfH) {
          node.y = window.HEIGHT - halfH;
          if (node.vy > 0) node.vy = 0;
          node.onFloor = true;
        }
      }
    },
    overlapsHazard: function(node) {
      return !!node && isHazardAtRect(node.x, node.y, node.width, node.height);
    },
    overlaps: function(a, b) {
      if (!a || !b || a.destroyed || b.destroyed || !a.visible || !b.visible) return false;
      return Math.abs(a.x - b.x) < (a.width + b.width) * 0.45 &&
             Math.abs(a.y - b.y) < (a.height + b.height) * 0.45;
    },
    raycast: function(x1, y1, x2, y2) {
      const steps = Math.max(4, Math.ceil(Math.hypot(x2 - x1, y2 - y1) / 8));
      for (let i = 1; i <= steps; i++) {
        const t = i / steps;
        const px = x1 + (x2 - x1) * t;
        const py = y1 + (y2 - y1) * t;
        if (isSolidAtRect(px, py, 4, 4)) return { hit: true, x: px, y: py, t: t };
      }
      return { hit: false, x: x2, y: y2, t: 1 };
    },
    emitParticles: function(x, y, color, count, speed) {
      const n = Math.min(40, count || 10);
      const sp = speed || 95;
      for (let i = 0; i < n; i++) {
        const ang = Math.random() * Math.PI * 2;
        const spd = sp * (0.35 + Math.random() * 0.85);
        particles.push({
          x: x, y: y,
          vx: Math.cos(ang) * spd,
          vy: Math.sin(ang) * spd,
          life: 0.45 + Math.random() * 0.3,
          maxLife: 0.75,
          size: 2.5 + Math.random() * 2.5,
          color: color || '#38BDF8'
        });
      }
    },
    shakeCamera: function(mag, dur) {
      cameraState.shakeMag = Math.max(cameraState.shakeMag, mag || 6);
      cameraState.shakeTime = Math.max(cameraState.shakeTime, dur || 0.22);
    },
    stepEngine: function(dt) {
      // 1. Dispatch queued Defold messages
      if (pendingMessages.length > 0 && typeof window.__pfDefoldDispatchMessage === 'function') {
        const batch = pendingMessages.splice(0, pendingMessages.length);
        for (let i = 0; i < batch.length; i++) {
          const m = batch[i];
          window.__pfDefoldDispatchMessage(m.msgId, m.data, m.sender);
        }
      }

      // 2. Step Defold timers
      for (let i = activeTimers.length - 1; i >= 0; i--) {
        const tm = activeTimers[i];
        if (tm.cancelled) { activeTimers.splice(i, 1); continue; }
        tm.elapsed += dt;
        if (tm.elapsed >= tm.delay) {
          const cb = tm.callback;
          const handle = tm.id;
          if (tm.repeat) {
            tm.elapsed -= tm.delay;
          } else {
            activeTimers.splice(i, 1);
          }
          if (typeof cb === 'function') cb(window.__defoldSelf || {}, handle, tm.delay);
        }
      }

      // 3. Step Defold go.animate tweens
      for (let i = activeTweens.length - 1; i >= 0; i--) {
        const tw = activeTweens[i];
        if (!tw.node || tw.node.destroyed) { activeTweens.splice(i, 1); continue; }
        if (tw.delay > 0) { tw.delay -= dt; continue; }
        tw.elapsed += dt;
        const dur = Math.max(0.001, tw.duration);
        let rawT = tw.elapsed / dur;
        let done = false;
        let evalT = rawT;

        if (tw.playback === 'once_forward') {
          if (rawT >= 1) { evalT = 1; done = true; }
        } else if (tw.playback === 'once_pingpong') {
          if (rawT >= 1) { evalT = 0; done = true; }
          else evalT = rawT < 0.5 ? rawT * 2 : (1 - rawT) * 2;
        } else if (tw.playback === 'loop_forward') {
          evalT = rawT % 1;
        } else if (tw.playback === 'loop_pingpong') {
          const cyc = rawT % 1;
          evalT = cyc < 0.5 ? cyc * 2 : (1 - cyc) * 2;
        } else {
          if (rawT >= 1) { evalT = 1; done = true; }
        }

        const eased = applyEasing(tw.easing, evalT);
        if (typeof tw.from === 'number' && typeof tw.to === 'number') {
          const val = tw.from + (tw.to - tw.from) * eased;
          if (tw.isGui) writeGuiProp(tw.node, tw.prop, val);
          else writeNodeProp(tw.node, tw.prop, val);
        } else if (tw.from && tw.to && typeof tw.from === 'object') {
          const val = {
            x: (tw.from.x || 0) + ((tw.to.x || 0) - (tw.from.x || 0)) * eased,
            y: (tw.from.y || 0) + ((tw.to.y || 0) - (tw.from.y || 0)) * eased,
            z: (tw.from.z || 0) + ((tw.to.z || 0) - (tw.from.z || 0)) * eased,
            w: (typeof tw.from.w === 'number' ? tw.from.w : 1) + ((typeof tw.to.w === 'number' ? tw.to.w : 1) - (typeof tw.from.w === 'number' ? tw.from.w : 1)) * eased
          };
          if (tw.isGui) writeGuiProp(tw.node, tw.prop, val);
          else writeNodeProp(tw.node, tw.prop, val);
        }

        if (done) {
          activeTweens.splice(i, 1);
          if (typeof tw.complete === 'function') tw.complete(window.__defoldSelf || {}, tw.node.id, tw.prop);
        }
      }

      // 4. RigidBody physics + Particle emitters + Sprite Animations + Camera
      for (let i = 0; i < runtimeNodes.length; i++) {
        const n = runtimeNodes[i];
        if (n.destroyed || !n.visible) continue;
        if (n.type === 'rigid') {
          const g = isDefoldYUp ? -Math.abs(worldCfg.gravity || 0) : (worldCfg.gravity || 0);
          n.vy += g * n.gravityScale * dt;
          const prevVy = n.vy;
          ENGINE.moveAndSlide(n, dt);
          if (n.onFloor && Math.abs(prevVy) > 40 && n.bounce > 0.05) {
            n.vy = -prevVy * n.bounce;
          }
        }
        if (n.type === 'particles') {
          n.emitAccum += (n.particleRate || 10) * dt;
          while (n.emitAccum >= 1) {
            n.emitAccum -= 1;
            const ang = Math.random() * Math.PI * 2;
            const spd = (n.particleSpeed || 60) * (0.4 + Math.random() * 0.6);
            particles.push({
              x: n.x, y: n.y,
              vx: Math.cos(ang) * spd,
              vy: Math.sin(ang) * spd,
              life: n.particleLife || 0.6,
              maxLife: n.particleLife || 0.6,
              size: n.particleSize || 3.5,
              color: n.particleColor || '#38BDF8'
            });
          }
        }
        if (n.animName && animMap[n.animName]) {
          n.animTimer += dt;
        }
        if (n.type === 'camera') {
          cameraState.zoom = Math.max(0.5, Math.min(2.5, n.cameraZoom || 1));
          const target = ENGINE.getNode(n.followTarget);
          if (target) {
            cameraState.x += (target.x - cameraState.x) * Math.min(1, dt * 8);
            cameraState.y += (target.y - cameraState.y) * Math.min(1, dt * 8);
          }
        }
      }
      if (cameraState.shakeTime > 0) {
        cameraState.shakeTime = Math.max(0, cameraState.shakeTime - dt);
        if (cameraState.shakeTime === 0) cameraState.shakeMag = 0;
      }
      for (let i = particles.length - 1; i >= 0; i--) {
        const p = particles[i];
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.life -= dt;
        if (p.life <= 0) particles.splice(i, 1);
      }

      // 5. Automatic Defold CollisionObject detection (trigger_response / collision_response / contact_point_response)
      if (isDefoldYUp && typeof window.__pfDefoldDispatchMessage === 'function') {
        const colliders = [];
        for (let i = 0; i < runtimeNodes.length; i++) {
          const n = runtimeNodes[i];
          if (!n.destroyed && n.visible && (n.type === 'character' || n.type === 'rigid' || n.type === 'static' || n.type === 'area')) {
            colliders.push(n);
          }
        }
        const nextOverlaps = {};
        for (let i = 0; i < colliders.length; i++) {
          const a = colliders[i];
          for (let j = i + 1; j < colliders.length; j++) {
            const b = colliders[j];
            if (a.type === 'static' && b.type === 'static') continue;
            const dx = b.x - a.x;
            const dy = b.y - a.y;
            const overlapX = (a.width + b.width) * 0.45 - Math.abs(dx);
            const overlapY = (a.height + b.height) * 0.45 - Math.abs(dy);
            if (overlapX > 0 && overlapY > 0) {
              const pairKey = a.id + '|' + b.id;
              nextOverlaps[pairKey] = [a, b];
              const isTriggerPair = (a.type === 'area' || b.type === 'area' || a.isTrigger || b.isTrigger);
              if (isTriggerPair) {
                if (!activeOverlaps[pairKey]) {
                  pendingMessages.push({
                    target: '.',
                    msgId: 'trigger_response',
                    data: { enter: true, own_id: '/' + a.name, other_id: '/' + b.name, own_group: a.groupTag || a.type, other_group: b.groupTag || b.type },
                    sender: '/' + b.name
                  });
                }
              } else {
                const nx = overlapX < overlapY ? (dx > 0 ? -1 : 1) : 0;
                const ny = overlapX < overlapY ? 0 : (dy > 0 ? -1 : 1);
                const dist = Math.min(overlapX, overlapY);
                pendingMessages.push({
                  target: '.',
                  msgId: 'collision_response',
                  data: { own_id: '/' + a.name, other_id: '/' + b.name, own_group: a.groupTag || a.type, other_group: b.groupTag || b.type },
                  sender: '/' + b.name
                });
                pendingMessages.push({
                  target: '.',
                  msgId: 'contact_point_response',
                  data: {
                    own_id: '/' + a.name,
                    other_id: '/' + b.name,
                    own_group: a.groupTag || a.type,
                    other_group: b.groupTag || b.type,
                    position: { x: (a.x + b.x) * 0.5, y: (a.y + b.y) * 0.5, z: 0 },
                    normal: { x: nx, y: ny, z: 0 },
                    distance: dist
                  },
                  sender: '/' + b.name
                });
              }
            }
          }
        }
        for (const k in activeOverlaps) {
          if (!nextOverlaps[k]) {
            const pair = activeOverlaps[k];
            const a = pair[0], b = pair[1];
            if (a.type === 'area' || b.type === 'area' || a.isTrigger || b.isTrigger) {
              pendingMessages.push({
                target: '.',
                msgId: 'trigger_response',
                data: { enter: false, own_id: '/' + a.name, other_id: '/' + b.name, own_group: a.groupTag || a.type, other_group: b.groupTag || b.type },
                sender: '/' + b.name
              });
            }
            delete activeOverlaps[k];
          }
        }
        for (const k in nextOverlaps) activeOverlaps[k] = nextOverlaps[k];
      }
    },
    renderScene: function(ctx) {
      if (!ENGINE.hasScene) return;
      ctx.fillStyle = worldCfg.bgColorHex || '#090D1A';
      ctx.fillRect(0, 0, window.WIDTH, window.HEIGHT);

      ctx.save();
      let sx = 0, sy = 0;
      if (cameraState.shakeTime > 0 && cameraState.shakeMag > 0) {
        sx = (Math.random() - 0.5) * 2 * cameraState.shakeMag;
        sy = (Math.random() - 0.5) * 2 * cameraState.shakeMag;
      }
      if (cameraState.zoom !== 1 || sx !== 0 || sy !== 0) {
        ctx.translate(window.WIDTH / 2 + sx, window.HEIGHT / 2 + sy);
        ctx.scale(cameraState.zoom, cameraState.zoom);
        ctx.translate(-window.WIDTH / 2, -window.HEIGHT / 2);
      }

      // 1. TileMap Layer (grid[0] is top row visually in both modes)
      const tm = rawScene.tileMap;
      if (tm && tm.grid && tm.grid.length > 0) {
        const ts = tm.tileSize || 24;
        for (let r = 0; r < tm.rows; r++) {
          const line = tm.grid[r] || '';
          for (let c = 0; c < tm.cols; c++) {
            const sym = line[c];
            if (!sym || sym === '.' || sym === ' ') continue;
            const def = tilePaletteMap[sym] || { colorHex: '#334155', borderHex: '#64748B', hazard: false };
            const tx = c * ts;
            const ty = r * ts;
            if (def.hazard) {
              ctx.fillStyle = def.colorHex;
              ctx.beginPath();
              ctx.moveTo(tx + 2, ty + ts);
              ctx.lineTo(tx + ts * 0.5, ty + 3);
              ctx.lineTo(tx + ts - 2, ty + ts);
              ctx.closePath();
              ctx.fill();
              ctx.strokeStyle = def.borderHex;
              ctx.lineWidth = 1.5;
              ctx.stroke();
            } else {
              ctx.fillStyle = def.colorHex;
              ctx.fillRect(tx, ty, ts, ts);
              ctx.fillStyle = def.borderHex;
              ctx.fillRect(tx, ty, ts, 3);
              ctx.strokeStyle = 'rgba(0,0,0,0.35)';
              ctx.lineWidth = 1;
              ctx.strokeRect(tx + 0.5, ty + 0.5, ts - 1, ts - 1);
            }
          }
        }
      }

      // 2. Scene Nodes sorted by zIndex (labels drawn after lighting for crisp HUD!)
      const ordered = runtimeNodes.slice().sort(function(a, b) { return (a.zIndex || 0) - (b.zIndex || 0); });
      const hudLabels = [];
      for (let i = 0; i < ordered.length; i++) {
        const n = ordered[i];
        if (!n.visible || n.destroyed || n.type === 'light' || n.type === 'camera' || n.type === 'particles') continue;
        if (n.type === 'label') {
          hudLabels.push(n);
          continue;
        }
        const cy = toCanvasY(n.y);
        ctx.save();
        ctx.globalAlpha = n.alpha;
        ctx.translate(n.x, cy);
        if (n.rotationDeg) {
          const rad = (n.rotationDeg * Math.PI) / 180;
          ctx.rotate(isDefoldYUp ? -rad : rad);
        }
        ctx.scale((n.flipH ? -1 : 1) * n.scaleX, (n.flipV ? -1 : 1) * n.scaleY);

        let activeSprite = n.spriteName;
        if (n.animName && animMap[n.animName] && animMap[n.animName].frames.length > 0) {
          const anim = animMap[n.animName];
          const idx = Math.floor(n.animTimer * (anim.fps || 6)) % anim.frames.length;
          activeSprite = anim.frames[idx];
        }
        if (activeSprite && window.__pfHasSprite && window.__pfHasSprite(activeSprite)) {
          drawTintedSprite(ctx, activeSprite, -n.width / 2, -n.height / 2, n.width, n.height, n.tintVec, n.tintHex);
        } else if (n.type !== 'node') {
          ctx.fillStyle = n.tintHex || '#38BDF8';
          ctx.fillRect(-n.width / 2, -n.height / 2, n.width, n.height);
        }
        ctx.restore();

        if (worldCfg.showPhysicsDebug && (n.type === 'character' || n.type === 'rigid' || n.type === 'static' || n.type === 'area')) {
          ctx.save();
          ctx.strokeStyle = n.type === 'area' ? '#FACC15' : '#22C55E';
          ctx.lineWidth = 1.5;
          ctx.strokeRect(n.x - n.width / 2, cy - n.height / 2, n.width, n.height);
          ctx.restore();
        }
      }

      // 3. Particles
      for (let i = 0; i < particles.length; i++) {
        const p = particles[i];
        const py = toCanvasY(p.y);
        ctx.globalAlpha = Math.max(0, Math.min(1, p.life / (p.maxLife || 0.5)));
        ctx.fillStyle = p.color;
        ctx.fillRect(p.x - p.size * 0.5, py - p.size * 0.5, p.size, p.size);
      }
      ctx.globalAlpha = 1;

      // 4. 2D Dynamic Lighting (Ambient darkness + PointLight2D radial cutouts & glow)
      if (worldCfg.ambientLight < 0.98) {
        lightCtx.globalCompositeOperation = 'source-over';
        lightCtx.clearRect(0, 0, window.WIDTH, window.HEIGHT);
        const darkness = Math.max(0, Math.min(0.88, 1.0 - worldCfg.ambientLight));
        lightCtx.fillStyle = 'rgba(4, 7, 18, ' + darkness.toFixed(3) + ')';
        lightCtx.fillRect(0, 0, window.WIDTH, window.HEIGHT);

        lightCtx.globalCompositeOperation = 'destination-out';
        for (let i = 0; i < runtimeNodes.length; i++) {
          const n = runtimeNodes[i];
          if (n.destroyed || !n.visible || n.type !== 'light') continue;
          const ly = toCanvasY(n.y);
          const r = Math.max(24, n.lightRadius || 120);
          const grad = lightCtx.createRadialGradient(n.x, ly, r * 0.08, n.x, ly, r);
          grad.addColorStop(0, 'rgba(0,0,0,' + Math.min(1, n.lightIntensity || 0.9) + ')');
          grad.addColorStop(1, 'rgba(0,0,0,0)');
          lightCtx.fillStyle = grad;
          lightCtx.beginPath();
          lightCtx.arc(n.x, ly, r, 0, Math.PI * 2);
          lightCtx.fill();
        }
        ctx.drawImage(lightCanvas, 0, 0);

        ctx.save();
        ctx.globalCompositeOperation = 'lighter';
        for (let i = 0; i < runtimeNodes.length; i++) {
          const n = runtimeNodes[i];
          if (n.destroyed || !n.visible || n.type !== 'light') continue;
          const ly = toCanvasY(n.y);
          const r = Math.max(24, n.lightRadius || 120);
          const grad = ctx.createRadialGradient(n.x, ly, 2, n.x, ly, r * 0.72);
          grad.addColorStop(0, n.lightColor || '#FDE047');
          grad.addColorStop(1, 'rgba(0,0,0,0)');
          ctx.globalAlpha = 0.22 * (n.lightIntensity || 0.85);
          ctx.fillStyle = grad;
          ctx.beginPath();
          ctx.arc(n.x, ly, r * 0.72, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.restore();
      }

      // 5. Crisp HUD / World Labels rendered on top of lighting
      for (let i = 0; i < hudLabels.length; i++) {
        const n = hudLabels[i];
        const txt = String(n.text || '');
        if (!txt) continue;
        const cy = toCanvasY(n.y);
        const fontPx = Math.max(11, Math.min(26, Math.round(14 * (n.scaleY || 1))));
        ctx.save();
        ctx.globalAlpha = n.alpha;
        ctx.translate(n.x, cy);
        ctx.font = 'bold ' + fontPx + 'px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        const lines = txt.split('\n');
        const lineH = fontPx + 5;
        const startY = -((lines.length - 1) * lineH) * 0.5;
        for (let li = 0; li < lines.length; li++) {
          const ly = startY + li * lineH;
          ctx.fillStyle = 'rgba(2, 6, 23, 0.78)';
          ctx.fillText(lines[li], 1.5, ly + 1.5);
          ctx.fillStyle = n.tintHex || '#F8FAFC';
          ctx.fillText(lines[li], 0, ly);
        }
        ctx.restore();
      }

      ctx.restore();

      // 6. Screen-space Defold GUI Layer (unaffected by camera shake/zoom or world lighting)
      for (let i = 0; i < guiNodes.length; i++) {
        const g = guiNodes[i];
        if (!g.enabled || g.destroyed) continue;
        const gy = toCanvasY(g.y);
        const col = g.color || { x: 1, y: 1, z: 1, w: 1 };
        const cr = Math.max(0, Math.min(255, Math.round((col.x || 0) * 255)));
        const cg = Math.max(0, Math.min(255, Math.round((col.y || 0) * 255)));
        const cb = Math.max(0, Math.min(255, Math.round((col.z || 0) * 255)));
        const ca = typeof col.w === 'number' ? Math.max(0, Math.min(1, col.w)) : 1;
        ctx.save();
        ctx.globalAlpha = ca;
        ctx.translate(g.x, gy);
        ctx.scale(g.scaleX || 1, g.scaleY || 1);
        if (g.kind === 'box') {
          const bw = g.width || 100;
          const bh = g.height || 36;
          ctx.fillStyle = 'rgb(' + cr + ',' + cg + ',' + cb + ')';
          ctx.fillRect(-bw / 2, -bh / 2, bw, bh);
          ctx.strokeStyle = 'rgba(255,255,255,0.22)';
          ctx.lineWidth = 1;
          ctx.strokeRect(-bw / 2, -bh / 2, bw, bh);
        } else if (g.kind === 'text') {
          const txt = String(g.text || '');
          const fontPx = Math.max(10, Math.min(32, Math.round(15 * (g.scaleY || 1))));
          ctx.font = 'bold ' + fontPx + 'px sans-serif';
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillStyle = 'rgba(2, 6, 23, 0.72)';
          ctx.fillText(txt, 1, 1);
          ctx.fillStyle = 'rgb(' + cr + ',' + cg + ',' + cb + ')';
          ctx.fillText(txt, 0, 0);
        }
        ctx.restore();
      }
    }
  };
  window.ENGINE = ENGINE;
  resetSceneNodes();

  // ===== Genuine 1-Based Lua 5.1 Standard Library =====
  window.__luaArr = function(items) {
    const t = {};
    if (Array.isArray(items)) {
      for (let i = 0; i < items.length; i++) t[i + 1] = items[i];
    }
    return t;
  };
  window.__luaLen = function(v) {
    if (v === null || typeof v === 'undefined') return 0;
    if (typeof v === 'string' || Array.isArray(v)) return v.length;
    if (typeof v === 'object') {
      let n = 0;
      while (typeof v[n + 1] !== 'undefined' && v[n + 1] !== null) n++;
      return n;
    }
    return 0;
  };
  window.__luaPairs = function(t) {
    if (!t || typeof t !== 'object') return [];
    return Object.entries(t);
  };
  window.__luaMulti = function(v) {
    return Array.isArray(v) ? v : [v];
  };
  window.table = {
    insert: function(t, posOrVal, maybeVal) {
      if (!t || typeof t !== 'object') return;
      if (Array.isArray(t)) {
        if (arguments.length === 2) t.push(posOrVal);
        else t.splice(Math.max(0, (posOrVal || 1) - 1), 0, maybeVal);
        return;
      }
      const n = window.__luaLen(t);
      if (arguments.length === 2) {
        t[n + 1] = posOrVal;
      } else {
        const pos = Math.max(1, Math.min(n + 1, Number(posOrVal) || (n + 1)));
        for (let i = n; i >= pos; i--) t[i + 1] = t[i];
        t[pos] = maybeVal;
      }
    },
    remove: function(t, pos) {
      if (!t || typeof t !== 'object') return null;
      if (Array.isArray(t)) {
        const idx = typeof pos === 'number' ? pos - 1 : t.length - 1;
        return t.splice(idx, 1)[0];
      }
      const n = window.__luaLen(t);
      if (n === 0) return null;
      const p = typeof pos === 'number' ? pos : n;
      if (p < 1 || p > n) return null;
      const removed = t[p];
      for (let i = p; i < n; i++) t[i] = t[i + 1];
      delete t[n];
      return removed;
    },
    concat: function(t, sep) {
      const s = typeof sep === 'string' ? sep : '';
      const out = [];
      const n = window.__luaLen(t);
      for (let i = 1; i <= n; i++) out.push(String(t[i]));
      return out.join(s);
    },
    sort: function(t, comp) {
      if (!t || typeof t !== 'object') return;
      const n = window.__luaLen(t);
      const arr = [];
      for (let i = 1; i <= n; i++) arr.push(t[i]);
      arr.sort(function(a, b) {
        if (typeof comp === 'function') return comp(a, b) ? -1 : 1;
        return a < b ? -1 : (a > b ? 1 : 0);
      });
      for (let i = 1; i <= n; i++) t[i] = arr[i - 1];
    }
  };
  const __luaMetatables = new WeakMap();
  window.setmetatable = function(t, mt) {
    if (!t || typeof t !== 'object') return t;
    __luaMetatables.set(t, mt || null);
    if (mt && mt.__index && typeof Proxy === 'function') {
      const prox = new Proxy(t, {
        get: function(target, prop, receiver) {
          if (prop in target) return target[prop];
          if (typeof mt.__index === 'function') return mt.__index(receiver, prop);
          if (mt.__index && typeof mt.__index === 'object') return mt.__index[prop];
          return undefined;
        }
      });
      __luaMetatables.set(prox, mt);
      return prox;
    }
    return t;
  };
  window.getmetatable = function(t) {
    return (t && typeof t === 'object') ? (__luaMetatables.get(t) || null) : null;
  };
  window.tostring = function(v) { return String(v === null || typeof v === 'undefined' ? 'nil' : v); };
  window.tonumber = function(v) { const n = Number(v); return isNaN(n) ? null : n; };
  window.type = function(v) {
    if (v === null || typeof v === 'undefined') return 'nil';
    if (typeof v === 'object') return 'table';
    return typeof v;
  };
  window.string = {
    len: function(s) { return String(s || '').length; },
    upper: function(s) { return String(s || '').toUpperCase(); },
    lower: function(s) { return String(s || '').toLowerCase(); },
    rep: function(s, n) { return String(s || '').repeat(Math.max(0, Math.floor(n || 0))); },
    sub: function(s, i, j) {
      const str = String(s || '');
      const len = str.length;
      let a = (i < 0) ? len + i + 1 : i;
      let b = (typeof j === 'undefined') ? len : ((j < 0) ? len + j + 1 : j);
      return str.substring(Math.max(0, a - 1), Math.min(len, b));
    },
    format: function(fmt) {
      let argIdx = 1;
      const args = arguments;
      return String(fmt || '').replace(/%[-+ 0#]*\d*(?:\.(\d+))?([dfisxX%])/g, function(m, prec, spec) {
        if (spec === '%') return '%';
        const val = args[argIdx++];
        if (spec === 'd' || spec === 'i') return String(Math.floor(Number(val) || 0));
        if (spec === 'f') return (Number(val) || 0).toFixed(prec ? Number(prec) : 2);
        if (spec === 'x') return Math.floor(Number(val) || 0).toString(16);
        if (spec === 'X') return Math.floor(Number(val) || 0).toString(16).toUpperCase();
        return String(val === null || typeof val === 'undefined' ? '' : val);
      });
    }
  };
  window.math = {
    abs: Math.abs, sin: Math.sin, cos: Math.cos, tan: Math.tan,
    atan2: Math.atan2, sqrt: Math.sqrt, floor: Math.floor, ceil: Math.ceil,
    min: Math.min, max: Math.max, pi: Math.PI,
    rad: function(d) { return (d * Math.PI) / 180; },
    deg: function(r) { return (r * 180) / Math.PI; },
    fmod: function(a, b) { return a % b; },
    randomseed: function() {},
    random: function(a, b) {
      if (typeof a === 'undefined') return Math.random();
      if (typeof b === 'undefined') return 1 + Math.floor(Math.random() * a);
      return a + Math.floor(Math.random() * (b - a + 1));
    }
  };
  const __luaModuleCache = {};
  window.require = function(modName) {
    const key = String(modName || '').replace(/^\//, '').replace(/\.lua$/, '').replace(/\//g, '.');
    if (key in __luaModuleCache) return __luaModuleCache[key];
    const registry = window.__PF_LUA_MODULES || {};
    const factory = registry[key] || registry[key.replace(/\./g, '/')];
    if (typeof factory === 'function') {
      const mod = factory();
      __luaModuleCache[key] = mod;
      return mod;
    }
    return {};
  };

  // ===== Official Defold 2D Lua APIs =====
  window.hash = function(s) { return String(s); };
  window.sys = {
    get_config_int: function(key, defVal) {
      if (key === 'display.width') return window.WIDTH;
      if (key === 'display.height') return window.HEIGHT;
      if (key === 'physics.gravity_y') return isDefoldYUp ? -Math.abs(worldCfg.gravity || 0) : (worldCfg.gravity || 0);
      return typeof defVal === 'number' ? defVal : 0;
    },
    get_config_number: function(key, defVal) {
      return window.sys.get_config_int(key, defVal);
    },
    get_config: function(key, defVal) {
      if (key === 'display.width') return String(window.WIDTH);
      if (key === 'display.height') return String(window.HEIGHT);
      return typeof defVal !== 'undefined' ? String(defVal) : '';
    },
    get_sys_info: function() { return { system_name: 'Android' }; },
    get_save_file: function(appName, fileName) {
      const pid = window.__PF_PROJECT_ID || 'default';
      return 'pf_defold_save:' + pid + ':' + String(appName || 'app') + ':' + String(fileName || 'data');
    },
    save: function(path, tbl) {
      try {
        const key = String(path || 'pf_defold_save:default');
        const json = JSON.stringify(tbl || {});
        if (window.localStorage) window.localStorage.setItem(key, json);
        else { window.__pfMemSave = window.__pfMemSave || {}; window.__pfMemSave[key] = json; }
        return true;
      } catch (_) { return false; }
    },
    load: function(path) {
      try {
        const key = String(path || 'pf_defold_save:default');
        let raw = null;
        if (window.localStorage) raw = window.localStorage.getItem(key);
        else if (window.__pfMemSave) raw = window.__pfMemSave[key];
        if (!raw) return {};
        const parsed = JSON.parse(raw);
        return (parsed && typeof parsed === 'object') ? parsed : {};
      } catch (_) { return {}; }
    }
  };
  window.vmath = {
    vector3: function(x, y, z) { return { x: Number(x) || 0, y: Number(y) || 0, z: Number(z) || 0 }; },
    vector4: function(x, y, z, w) { return { x: Number(x) || 0, y: Number(y) || 0, z: Number(z) || 0, w: typeof w === 'number' ? w : 1 }; },
    length: function(v) { return Math.hypot((v && v.x) || 0, (v && v.y) || 0); },
    length_sqr: function(v) { const x = (v && v.x) || 0, y = (v && v.y) || 0; return x * x + y * y; },
    normalize: function(v) { const l = Math.hypot((v && v.x) || 0, (v && v.y) || 0) || 1; return { x: ((v && v.x) || 0) / l, y: ((v && v.y) || 0) / l, z: 0 }; },
    dot: function(a, b) { return ((a && a.x) || 0) * ((b && b.x) || 0) + ((a && a.y) || 0) * ((b && b.y) || 0); },
    lerp: function(t, a, b) {
      if (typeof a === 'number') return a + (b - a) * t;
      return { x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t, z: (a.z || 0) + ((b.z || 0) - (a.z || 0)) * t };
    },
    quat_rotation_z: function(rad) { return { deg: (rad * 180) / Math.PI }; }
  };
  window.go = {
    PLAYBACK_ONCE_FORWARD: 'once_forward',
    PLAYBACK_ONCE_PINGPONG: 'once_pingpong',
    PLAYBACK_LOOP_FORWARD: 'loop_forward',
    PLAYBACK_LOOP_PINGPONG: 'loop_pingpong',
    EASING_LINEAR: 'linear',
    EASING_OUTQUAD: 'outquad',
    EASING_INQUAD: 'inquad',
    EASING_INOUTQUAD: 'inoutquad',
    EASING_INOUTSINE: 'inoutsine',
    EASING_OUTBOUNCE: 'outbounce',
    EASING_OUTBACK: 'outback',
    get_position: function(id) {
      const n = ENGINE.getNode(id || 'Player');
      return n ? { x: n.x, y: n.y, z: 0 } : { x: 0, y: 0, z: 0 };
    },
    set_position: function(pos, id) {
      const n = ENGINE.getNode(id || 'Player');
      if (n && pos) { n.x = Number(pos.x) || 0; n.y = Number(pos.y) || 0; }
    },
    get_scale: function(id) {
      const n = ENGINE.getNode(id || 'Player');
      return n ? { x: n.scaleX, y: n.scaleY, z: 1 } : { x: 1, y: 1, z: 1 };
    },
    set_scale: function(scale, id) {
      const n = ENGINE.getNode(id || 'Player');
      if (!n) return;
      if (typeof scale === 'number') { n.scaleX = scale; n.scaleY = scale; }
      else if (scale && typeof scale === 'object') {
        n.scaleX = typeof scale.x === 'number' ? scale.x : 1;
        n.scaleY = typeof scale.y === 'number' ? scale.y : 1;
      }
    },
    get_rotation: function(id) {
      const n = ENGINE.getNode(id || 'Player');
      return { deg: n ? n.rotationDeg : 0 };
    },
    set_rotation: function(rot, id) {
      const n = ENGINE.getNode(id || 'Player');
      if (!n) return;
      if (typeof rot === 'number') n.rotationDeg = rot;
      else if (rot && typeof rot.deg === 'number') n.rotationDeg = rot.deg;
    },
    get: function(id, prop) {
      const n = ENGINE.getNode(id || 'Player');
      return n ? readNodeProp(n, String(prop)) : 0;
    },
    set: function(id, prop, val) {
      const n = ENGINE.getNode(id || 'Player');
      if (n) writeNodeProp(n, String(prop), val);
    },
    exists: function(id) {
      const n = ENGINE.getNode(id);
      return !!(n && !n.destroyed);
    },
    delete: function(id) {
      if (!id) return;
      if (typeof id === 'string' || (typeof id === 'object' && id.id)) {
        const n = ENGINE.getNode(id);
        if (n) ENGINE.removeNode(n);
      } else if (typeof id === 'object') {
        const len = window.__luaLen(id);
        for (let i = 1; i <= len; i++) {
          const n = ENGINE.getNode(id[i]);
          if (n) ENGINE.removeNode(n);
        }
      }
    },
    animate: function(url, prop, playback, to, easing, duration, delay, complete_fn) {
      const n = ENGINE.getNode(url || 'Player');
      if (!n || n.destroyed) return;
      const pName = String(prop);
      // Cancel any existing tween on same node + prop
      for (let i = activeTweens.length - 1; i >= 0; i--) {
        if (activeTweens[i].node === n && activeTweens[i].prop === pName) activeTweens.splice(i, 1);
      }
      let targetVal = to;
      if (pName === 'scale' && typeof to === 'number') targetVal = { x: to, y: to, z: 1 };
      activeTweens.push({
        node: n,
        prop: pName,
        playback: playback || 'once_forward',
        from: readNodeProp(n, pName),
        to: targetVal,
        easing: easing || 'linear',
        duration: Number(duration) || 0.25,
        delay: Number(delay) || 0,
        elapsed: 0,
        complete: typeof complete_fn === 'function' ? complete_fn : null
      });
    },
    cancel_animations: function(url, prop) {
      const n = ENGINE.getNode(url || 'Player');
      if (!n) return;
      for (let i = activeTweens.length - 1; i >= 0; i--) {
        if (activeTweens[i].node === n && (!prop || activeTweens[i].prop === String(prop))) {
          activeTweens.splice(i, 1);
        }
      }
    }
  };
  window.factory = {
    create: function(url, pos, rot, props, scale) {
      const rawUrl = String(url || 'sprite');
      const frag = rawUrl.indexOf('#') >= 0 ? rawUrl.split('#')[1] : rawUrl.replace(/^\/+/, '');
      const inferredSprite = frag.replace(/_factory$/i, '');
      const isLegacyStringSprite = (typeof rot === 'string' && rot.length > 0);
      const spriteName = isLegacyStringSprite ? rot : inferredSprite;
      const isBullet = /bullet|laser|shot|bolt|missile/i.test(spriteName);
      let sx = 1, sy = 1;
      if (typeof scale === 'number') { sx = scale; sy = scale; }
      else if (scale && typeof scale === 'object') { sx = Number(scale.x) || 1; sy = Number(scale.y) || 1; }
      const baseSize = isBullet ? 18 : 32;
      const instanceId = '/instance_' + (factoryIdCounter++);
      ENGINE.spawnNode({
        id: instanceId,
        name: instanceId.replace(/^\//, ''),
        type: 'sprite',
        x: pos ? (Number(pos.x) || 0) : window.WIDTH / 2,
        y: pos ? (Number(pos.y) || 0) : window.HEIGHT / 2,
        width: baseSize,
        height: baseSize,
        scaleX: sx,
        scaleY: sy,
        zIndex: isBullet ? 4 : 5,
        spriteName: spriteName,
        groupTag: (typeof props === 'string' ? props : inferredSprite)
      });
      return instanceId;
    }
  };
  window.label = {
    set_text: function(url, txt) {
      const n = ENGINE.getNode(url);
      if (n) n.text = String(txt === null || typeof txt === 'undefined' ? '' : txt);
    },
    get_text: function(url) {
      const n = ENGINE.getNode(url);
      return n ? String(n.text || '') : '';
    }
  };
  window.sprite = {
    play_flipbook: function(url, anim) {
      const n = ENGINE.getNode(url);
      if (n) { n.animName = String(anim); n.animTimer = 0; }
    },
    set_hflip: function(url, flip) {
      const n = ENGINE.getNode(url);
      if (n) n.flipH = !!flip;
    },
    set_vflip: function(url, flip) {
      const n = ENGINE.getNode(url);
      if (n) n.flipV = !!flip;
    }
  };
  window.tilemap = {
    get_tile: function(url, layer, tx, ty) {
      const tm = rawScene.tileMap;
      if (!tm || !tm.grid) return 0;
      const col = Math.floor(Number(tx)) - 1;
      const row = tm.rows - Math.floor(Number(ty));
      if (row < 0 || row >= tm.rows || col < 0 || col >= tm.cols) return 0;
      const ch = (tm.grid[row] || '')[col];
      if (!ch || ch === '.' || ch === ' ') return 0;
      return tileSymbolToIndex[ch] || 1;
    },
    set_tile: function(url, layer, tx, ty, tileIdx) {
      const tm = rawScene.tileMap;
      if (!tm || !tm.grid) return;
      const col = Math.floor(Number(tx)) - 1;
      const row = tm.rows - Math.floor(Number(ty));
      if (row < 0 || row >= tm.rows || col < 0 || col >= tm.cols) return;
      const idx = Math.floor(Number(tileIdx) || 0);
      const sym = (idx <= 0 || idx > tilePaletteList.length) ? '.' : tilePaletteList[idx - 1].symbol;
      const oldRow = (tm.grid[row] || '').padEnd(tm.cols, '.');
      tm.grid[row] = oldRow.substring(0, col) + sym + oldRow.substring(col + 1);
    },
    get_bounds: function(url) {
      const tm = rawScene.tileMap;
      if (!tm) return [1, 1, 0, 0];
      return [1, 1, tm.cols || 0, tm.rows || 0];
    }
  };
  window.timer = {
    delay: function(sec, repeat, cb) {
      const id = timerIdCounter++;
      activeTimers.push({
        id: id,
        delay: Math.max(0.001, Number(sec) || 0.01),
        repeat: !!repeat,
        elapsed: 0,
        callback: cb,
        cancelled: false
      });
      return id;
    },
    cancel: function(handle) {
      for (let i = 0; i < activeTimers.length; i++) {
        if (activeTimers[i].id === handle) activeTimers[i].cancelled = true;
      }
    }
  };
  window.sound = {
    play: function(url) {
      window.playSfx(String(url || '').replace(/^.*#/, ''));
    },
    stop: function() {}
  };
  window.particlefx = {
    play: function(urlOrX, y, color, count) {
      if (typeof urlOrX === 'string') {
        const n = ENGINE.getNode(urlOrX);
        if (n) ENGINE.emitParticles(n.x, n.y, n.particleColor || '#38BDF8', 16, n.particleSpeed || 95);
      } else if (typeof urlOrX === 'number') {
        ENGINE.emitParticles(urlOrX, Number(y) || 0, color || '#38BDF8', count || 12);
      }
    },
    stop: function() {}
  };
  window.physics = {
    move_and_slide: function(id, vel, dt) {
      const n = ENGINE.getNode(id);
      if (!n) return { x: 0, y: 0, z: 0 };
      n.vx = (vel && vel.x) || 0;
      n.vy = (vel && vel.y) || 0;
      ENGINE.moveAndSlide(n, dt || window.__pfLastDt || 0.016);
      return { x: n.vx, y: n.vy, z: 0 };
    },
    is_on_floor: function(id) {
      const n = ENGINE.getNode(id);
      return !!(n && n.onFloor);
    },
    raycast: function(from, to, groups) {
      if (!from || !to) return null;
      const res = ENGINE.raycast(from.x || 0, from.y || 0, to.x || 0, to.y || 0);
      if (!res.hit) return null;
      return {
        position: { x: res.x, y: res.y, z: 0 },
        fraction: res.t,
        normal: { x: 0, y: 1, z: 0 }
      };
    }
  };
  window.msg = {
    url: function(s) { return String(s || '.'); },
    post: function(target, msgId, data) {
      const mid = String(msgId || '');
      if (mid === 'acquire_input_focus' || mid === 'release_input_focus') return;
      if (mid === 'shake') {
        ENGINE.shakeCamera((data && data.mag) || 6, (data && data.dur) || 0.22);
        return;
      }
      if (mid === 'play_sound') {
        window.sound.play(target);
        return;
      }
      if (mid === 'enable' || mid === 'disable') {
        const n = ENGINE.getNode(target);
        if (n) n.visible = (mid === 'enable');
        return;
      }
      pendingMessages.push({ target: String(target || '.'), msgId: mid, data: data || {}, sender: '.' });
    }
  };

  // ===== Official Defold Screen-Space GUI System (`gui.*`) =====
  function readGuiProp(g, prop) {
    if (prop === 'position.x') return g.x;
    if (prop === 'position.y') return g.y;
    if (prop === 'position') return { x: g.x, y: g.y, z: 0 };
    if (prop === 'scale') return { x: g.scaleX, y: g.scaleY, z: 1 };
    if (prop === 'size') return { x: g.width, y: g.height, z: 0 };
    if (prop === 'color') return g.color ? { x: g.color.x, y: g.color.y, z: g.color.z, w: g.color.w } : { x: 1, y: 1, z: 1, w: 1 };
    if (prop === 'color.w') return g.color ? g.color.w : 1;
    return 0;
  }
  function writeGuiProp(g, prop, val) {
    if (prop === 'position.x') g.x = Number(val) || 0;
    else if (prop === 'position.y') g.y = Number(val) || 0;
    else if (prop === 'position' && val) { g.x = Number(val.x) || 0; g.y = Number(val.y) || 0; }
    else if (prop === 'scale' && val) { g.scaleX = Number(val.x) || 1; g.scaleY = Number(val.y) || 1; }
    else if (prop === 'size' && val) { g.width = Number(val.x) || 0; g.height = Number(val.y) || 0; }
    else if (prop === 'color' && val) {
      g.color = { x: Number(val.x) || 0, y: Number(val.y) || 0, z: Number(val.z) || 0, w: typeof val.w === 'number' ? val.w : 1 };
    } else if (prop === 'color.w') {
      g.color = g.color || { x: 1, y: 1, z: 1, w: 1 };
      g.color.w = Math.max(0, Math.min(1, Number(val)));
    }
  }
  function resolveGuiNode(nodeOrId) {
    if (!nodeOrId) return null;
    if (typeof nodeOrId === 'string') return guiById[nodeOrId] || null;
    return nodeOrId;
  }
  window.gui = {
    PROP_POSITION: 'position',
    PROP_SCALE: 'scale',
    PROP_SIZE: 'size',
    PROP_COLOR: 'color',
    EASING_LINEAR: 'linear',
    EASING_OUTQUAD: 'outquad',
    EASING_INOUTQUAD: 'inoutquad',
    EASING_OUTBACK: 'outback',
    EASING_OUTBOUNCE: 'outbounce',
    new_box_node: function(pos, size) {
      const id = 'gui_box_' + (guiIdCounter++);
      const g = {
        id: id, kind: 'box', enabled: true, destroyed: false,
        x: pos ? (Number(pos.x) || 0) : 0, y: pos ? (Number(pos.y) || 0) : 0,
        width: size ? (Number(size.x) || 80) : 80, height: size ? (Number(size.y) || 32) : 32,
        scaleX: 1, scaleY: 1, text: '',
        color: { x: 0.12, y: 0.18, z: 0.32, w: 0.9 }
      };
      guiNodes.push(g);
      guiById[id] = g;
      ENGINE.hasScene = true;
      return g;
    },
    new_text_node: function(pos, text) {
      const id = 'gui_text_' + (guiIdCounter++);
      const g = {
        id: id, kind: 'text', enabled: true, destroyed: false,
        x: pos ? (Number(pos.x) || 0) : 0, y: pos ? (Number(pos.y) || 0) : 0,
        width: 120, height: 24, scaleX: 1, scaleY: 1,
        text: String(text === null || typeof text === 'undefined' ? '' : text),
        color: { x: 0.97, y: 0.98, z: 1, w: 1 }
      };
      guiNodes.push(g);
      guiById[id] = g;
      ENGINE.hasScene = true;
      return g;
    },
    get_node: function(id) { return guiById[String(id || '')] || null; },
    set_id: function(node, id) {
      const g = resolveGuiNode(node);
      if (!g) return;
      if (g.id && guiById[g.id] === g) delete guiById[g.id];
      g.id = String(id || '');
      guiById[g.id] = g;
    },
    delete_node: function(node) {
      const g = resolveGuiNode(node);
      if (!g) return;
      g.destroyed = true;
      const idx = guiNodes.indexOf(g);
      if (idx >= 0) guiNodes.splice(idx, 1);
      if (g.id && guiById[g.id] === g) delete guiById[g.id];
    },
    set_text: function(node, txt) { const g = resolveGuiNode(node); if (g) g.text = String(txt === null || typeof txt === 'undefined' ? '' : txt); },
    get_text: function(node) { const g = resolveGuiNode(node); return g ? String(g.text || '') : ''; },
    set_color: function(node, col) {
      const g = resolveGuiNode(node);
      if (g && col) g.color = { x: Number(col.x) || 0, y: Number(col.y) || 0, z: Number(col.z) || 0, w: typeof col.w === 'number' ? col.w : 1 };
    },
    get_color: function(node) {
      const g = resolveGuiNode(node);
      return (g && g.color) ? { x: g.color.x, y: g.color.y, z: g.color.z, w: g.color.w } : { x: 1, y: 1, z: 1, w: 1 };
    },
    set_position: function(node, pos) { const g = resolveGuiNode(node); if (g && pos) { g.x = Number(pos.x) || 0; g.y = Number(pos.y) || 0; } },
    get_position: function(node) { const g = resolveGuiNode(node); return g ? { x: g.x, y: g.y, z: 0 } : { x: 0, y: 0, z: 0 }; },
    set_size: function(node, sz) { const g = resolveGuiNode(node); if (g && sz) { g.width = Number(sz.x) || 0; g.height = Number(sz.y) || 0; } },
    get_size: function(node) { const g = resolveGuiNode(node); return g ? { x: g.width, y: g.height, z: 0 } : { x: 0, y: 0, z: 0 }; },
    set_scale: function(node, sc) { const g = resolveGuiNode(node); if (g && sc) { g.scaleX = Number(sc.x) || 1; g.scaleY = Number(sc.y) || 1; } },
    get_scale: function(node) { const g = resolveGuiNode(node); return g ? { x: g.scaleX, y: g.scaleY, z: 1 } : { x: 1, y: 1, z: 1 }; },
    set_enabled: function(node, en) { const g = resolveGuiNode(node); if (g) g.enabled = !!en; },
    is_enabled: function(node) { const g = resolveGuiNode(node); return !!(g && g.enabled && !g.destroyed); },
    pick_node: function(node, x, y) {
      const g = resolveGuiNode(node);
      if (!g || !g.enabled || g.destroyed) return false;
      const hw = (g.width * (g.scaleX || 1)) * 0.5;
      const hh = (g.height * (g.scaleY || 1)) * 0.5;
      return x >= g.x - hw && x <= g.x + hw && y >= g.y - hh && y <= g.y + hh;
    },
    animate: function(node, prop, to, easing, duration, delay, complete_fn) {
      const g = resolveGuiNode(node);
      if (!g || g.destroyed) return;
      activeTweens.push({
        isGui: true, node: g, prop: String(prop), playback: 'once_forward',
        from: readGuiProp(g, String(prop)), to: to,
        easing: easing || 'outquad', duration: Number(duration) || 0.25,
        delay: Number(delay) || 0, elapsed: 0,
        complete: typeof complete_fn === 'function' ? complete_fn : null
      });
    }
  };

  // Live Runtime Debugger Snapshot for Mobile PlayTab Inspector
  window.__pfGetDebugSnapshot = function() {
    const nodesOut = [];
    for (let i = 0; i < Math.min(runtimeNodes.length, 24); i++) {
      const n = runtimeNodes[i];
      if (!n.destroyed) {
        nodesOut.push({
          name: n.name,
          type: n.type,
          x: Math.round(n.x),
          y: Math.round(n.y),
          visible: n.visible
        });
      }
    }
    const selfVars = [];
    const s = window.__defoldSelf;
    if (s && typeof s === 'object') {
      const keys = Object.keys(s);
      for (let i = 0; i < Math.min(keys.length, 16); i++) {
        const k = keys[i];
        const v = s[k];
        if (typeof v === 'number' || typeof v === 'boolean' || typeof v === 'string') {
          selfVars.push({ k: k, v: typeof v === 'number' ? Number(v.toFixed(2)) : String(v) });
        } else if (v && typeof v === 'object') {
          selfVars.push({ k: k, v: 'table(#' + window.__luaLen(v) + ')' });
        }
      }
    }
    return JSON.stringify({
      fps: window.__pfFps || 60,
      paused: !!window.__pfPaused,
      nodeCount: runtimeNodes.length,
      guiCount: guiNodes.length,
      nodes: nodesOut,
      selfVars: selfVars
    });
  };
  // Legacy alias kept only for pre-existing saved scripts
  window.new_list = function() { return {}; };

  // ===== Legacy Godot 4 2D API Shim (for pre-existing saved Godot projects) =====
  window.Vector2 = function(x, y) { return { x: x || 0, y: y || 0 }; };
  const godotActionMap = {
    ui_left: 'left', left: 'left', move_left: 'left',
    ui_right: 'right', right: 'right', move_right: 'right',
    ui_up: 'up', up: 'up', jump: 'a',
    ui_down: 'down', down: 'down',
    ui_accept: 'a', attack: 'a', fire: 'a', a: 'a',
    ui_cancel: 'b', dash: 'b', b: 'b',
    start: 'start'
  };
  window.Input = {
    is_action_pressed: function(act) {
      const k = godotActionMap[act] || act;
      return !!window.INPUT[k];
    },
    is_action_just_pressed: function(act) {
      const k = godotActionMap[act] || act;
      return window.INPUT.justPressed(k);
    },
    get_axis: function(neg, pos) {
      return (window.Input.is_action_pressed(pos) ? 1 : 0) - (window.Input.is_action_pressed(neg) ? 1 : 0);
    },
    is_pointer_pressed: function() { return !!window.INPUT.pointerDown; },
    is_pointer_just_pressed: function() { return !!window.INPUT.pointerJustPressed; },
    get_pointer_position: function() { return { x: window.INPUT.pointerX, y: window.INPUT.pointerY }; }
  };
  window.get_node = function(name) { return ENGINE.getNode(name); };
  window.get_nodes_in_group = function(g) { return ENGINE.getNodesInGroup(g); };
  window.spawn_node = function(cfg) { return ENGINE.spawnNode(cfg); };
  window.GD_SELF = ENGINE.getNode('Player') || ENGINE.nodes[0] || ENGINE.spawnNode({ name: 'Player', type: 'character', x: window.WIDTH / 2, y: window.HEIGHT / 2 });
  Object.defineProperty(window, 'position', {
    get: function() { return window.GD_SELF.position; },
    set: function(v) { if (v) { window.GD_SELF.x = v.x; window.GD_SELF.y = v.y; } }
  });
  Object.defineProperty(window, 'velocity', {
    get: function() { return window.GD_SELF.velocity; },
    set: function(v) { if (v) { window.GD_SELF.vx = v.x; window.GD_SELF.vy = v.y; } }
  });
  window.move_and_slide = function(dt) { ENGINE.moveAndSlide(window.GD_SELF, dt || window.__pfLastDt || 0.016); };
  window.is_on_floor = function() { return !!window.GD_SELF.onFloor; };
  window.is_on_wall = function() { return !!window.GD_SELF.onWall; };
  window.overlaps_hazard = function(node) { return ENGINE.overlapsHazard(node || window.GD_SELF); };
  window.overlaps_node = function(a, b) { return ENGINE.overlaps(a, b); };
  window.draw_sprite = function(name, x, y, w, h) { window.drawSprite(name, x, y, w, h); };
  window.draw_rect = function(x, y, w, h, color) { window.ctx.fillStyle = color || '#38BDF8'; window.ctx.fillRect(x, y, w, h); };
  window.draw_circle = function(x, y, r, color) { window.ctx.fillStyle = color || '#38BDF8'; window.ctx.beginPath(); window.ctx.arc(x, y, r, 0, Math.PI * 2); window.ctx.fill(); };
  window.draw_string = function(txt, x, y, color, size) {
    window.ctx.fillStyle = color || '#F8FAFC';
    window.ctx.font = 'bold ' + (size || 15) + 'px sans-serif';
    window.ctx.fillText(String(txt), x, y);
  };
  window.play_sfx = function(name) { window.playSfx(name); };
  window.emit_particles = function(x, y, color, count) { ENGINE.emitParticles(x, y, color, count); };
  window.camera_shake = function(mag, dur) { ENGINE.shakeCamera(mag, dur); };
  window.randf = function() { return Math.random(); };
  window.randf_range = function(a, b) { return a + Math.random() * (b - a); };
  window.clamp = function(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); };
  window.lerp = function(a, b, t) { return a + (b - a) * t; };
  window.abs = Math.abs;
  window.sin = Math.sin;
  window.cos = Math.cos;
  window.sqrt = Math.sqrt;
  window.min = Math.min;
  window.max = Math.max;
  window.str = String;
  window.print = function(...args) { console.log.apply(console, args); };
    """.trimIndent()
}
