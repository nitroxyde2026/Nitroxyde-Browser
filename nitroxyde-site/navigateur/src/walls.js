// Fonds animés dessinés sur canvas : TRON, Matrix, Outrun « Nightcall », Égaliseur.
// Chacun réagit à la musique (pouls envoyé par l'interface : 16 bandes, basses, coups de grosse caisse).
// Performances : couches fixes et halos pré-dessinés, dégradés créés une seule fois par redimensionnement,
// résolution adaptative (baisse seule si la machine peine), 30 i/s en mode Gaming, arrêt total quand l'onglet est caché.
const WALLS = (() => {
  const beat = { bands: new Array(16).fill(0), bass: 0, mid: 0, high: 0, kick: 0, playing: false, at: 0 };
  const S = { bands: new Float32Array(16), bass: 0, mid: 0, high: 0, kick: 0, live: false };
  let colors = { bg: '#050506', ac: '#ffffff', gl: '#a9c8ff' };

  const feed = d => { Object.assign(beat, d); beat.at = Date.now(); };
  function smooth(dt) {
    const live = beat.playing && Date.now() - beat.at < 600, up = 1 - Math.exp(-dt * 16), down = 1 - Math.exp(-dt * 4.5);
    for (let i = 0; i < 16; i++) { const v = live ? beat.bands[i] || 0 : 0; S.bands[i] += (v - S.bands[i]) * (v > S.bands[i] ? up : down); }
    for (const k of ['bass', 'mid', 'high']) { const v = live ? beat[k] || 0 : 0; S[k] += (v - S[k]) * (v > S[k] ? up : down); }
    S.kick = Math.max(S.kick * Math.exp(-dt * 6), live ? beat.kick || 0 : 0);
    S.live = live;
  }
  const rgba = (hex, a) => { const n = parseInt(hex.slice(1, 7), 16); return `rgba(${n >> 16},${(n >> 8) & 255},${n & 255},${a})`; };
  const rnd = (a, b) => a + Math.random() * (b - a);
  const layer = (W, H, r) => { const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(W * r)); c.height = Math.max(1, Math.round(H * r)); const g = c.getContext('2d'); g.setTransform(r, 0, 0, r, 0, 0); return [c, g]; };
  // Halo lumineux pré-dessiné (cœur blanc, couronne colorée) : un simple drawImage par image au lieu d'un dégradé
  const glow = (color, core = 1) => {
    const [c, g] = layer(64, 64, 1), gr = g.createRadialGradient(32, 32, 0, 32, 32, 32);
    gr.addColorStop(0, `rgba(255,255,255,${core})`); gr.addColorStop(.16, rgba(color, .9)); gr.addColorStop(.45, rgba(color, .25)); gr.addColorStop(1, rgba(color, 0));
    g.fillStyle = gr; g.fillRect(0, 0, 64, 64);
    return c;
  };
  // Relief : somme de sinus, stable d'un affichage à l'autre (graine)
  const ridge = (seed, x) => Math.sin(x * 7.1 + seed) * .45 + Math.sin(x * 17.3 + seed * 2.1) * .3 + Math.sin(x * 41.7 + seed * 3.7) * .15 + Math.sin(x * 89 + seed * 5.3) * .1;

  // ---- Sol quadrillé en perspective (TRON, Outrun) ----
  // y > 0 : sol sous l'horizon ; y < 0 : plafond. Le dégradé (transparent à l'horizon) est créé une fois : o.grad
  const gridGrad = (g, hz, end, color) => { const gr = g.createLinearGradient(0, hz, 0, end); gr.addColorStop(0, rgba(color, 0)); gr.addColorStop(.12, rgba(color, .35)); gr.addColorStop(1, rgba(color, 1)); return gr; };
  function grid(g, o) {
    const { W, H, hz, f, camZ, sp, near, far, X, y, grad, alpha, width = 1, ox = 0 } = o;
    g.strokeStyle = grad;
    g.beginPath();   // lignes fuyantes : un seul tracé
    for (let x = Math.floor((ox - X) / sp) * sp; x <= ox + X; x += sp) {
      const s1 = f / near, s2 = f / far, xx = x - ox;
      g.moveTo(W / 2 + xx * s1, hz + y * s1); g.lineTo(W / 2 + xx * s2, hz + y * s2);
    }
    g.lineWidth = width * 3; g.globalAlpha = alpha * .22; g.stroke();
    g.lineWidth = width; g.globalAlpha = alpha; g.stroke();
    for (let z = Math.ceil((camZ + near) / sp) * sp; z < camZ + far; z += sp) {   // lignes transversales, plus épaisses de près
      const s = f / (z - camZ), yy = hz + y * s;
      if (y > 0 ? yy > H + 4 : yy < -4) continue;
      g.lineWidth = Math.min(4, Math.max(.6, s * .022 * width));
      g.beginPath(); g.moveTo(0, yy); g.lineTo(W, yy); g.stroke();
    }
    g.globalAlpha = 1;
  }

  // =================== TRON ===================
  function tron() {
    const C = '#00e5ff', O = '#ff9a1f', SP = 2, NEAR = .5, FAR = 70, CAMH = 1, WALLH = .55, TRAIL = 34;
    const DIRS = [[0, 1], [1, 0], [0, -1], [-1, 0]];
    const LIGHT = { [C]: '#dffcff', [O]: '#ffe2bd' };
    let W, H, hz, f, X, back, front, gFloor, gCeil, gRefl, gHz, sprites = {}, camZ = 0, bikes = [], pulses = [], cool = 0;
    const P = (x, z, y = 0) => { const s = f / (z - camZ); return [W / 2 + x * s, hz + (CAMH - y) * s, s]; };

    function resize(w, h, r) {
      W = w; H = h; hz = Math.round(H * .56); f = H * .95;
      X = Math.ceil(W * FAR / (2 * f) / SP) * SP + SP * 2;
      let g; [back, g] = layer(W, H, r);
      g.fillStyle = '#000'; g.fillRect(0, 0, W, H);
      let gr = g.createLinearGradient(0, 0, 0, hz);
      gr.addColorStop(0, '#000'); gr.addColorStop(.7, '#010a10'); gr.addColorStop(1, '#03202b');
      g.fillStyle = gr; g.fillRect(0, 0, W, hz);
      gr = g.createRadialGradient(W / 2, hz, 0, W / 2, hz, W * .55);
      gr.addColorStop(0, 'rgba(0,184,255,.20)'); gr.addColorStop(1, 'rgba(0,184,255,0)');
      g.fillStyle = gr; g.fillRect(0, 0, W, H);
      const range = (seed, amp, rim, fill, gap) => {
        g.beginPath(); g.moveTo(0, hz);
        for (let x = 0; x <= W; x += 6) { const u = x / W, c = gap ? Math.min(1, Math.abs(u - .5) * 4.5) : 1; g.lineTo(x, hz - (Math.max(0, ridge(seed, u)) * .7 + .25) * amp * H * c); }
        g.lineTo(W, hz); g.closePath(); g.fillStyle = fill; g.fill();
        g.strokeStyle = rim; g.lineWidth = 1.2; g.stroke();
      };
      range(1.3, .11, 'rgba(0,229,255,.22)', '#00070b', false);
      // Ville de la Grille : tours sombres aux arêtes lumineuses, balises orange
      let x = W * .36;
      while (x < W * .64) {
        const bw = rnd(6, 20), d = 1 - Math.abs((x - W / 2) / (W * .14)), bh = (rnd(.03, .07) + Math.max(0, d) * rnd(.05, .13)) * H;
        g.fillStyle = '#000'; g.fillRect(x, hz - bh, bw, bh);
        g.strokeStyle = 'rgba(0,229,255,.45)'; g.lineWidth = .8; g.strokeRect(x + .5, hz - bh + .5, bw - 1, bh);
        g.fillStyle = 'rgba(160,245,255,.55)';
        for (let wy = hz - bh + 5; wy < hz - 3; wy += 6) if (Math.random() < .35) g.fillRect(x + 2 + Math.floor(Math.random() * Math.max(1, bw - 5)), wy, 1.5, 1.5);
        if (bh > H * .14) { g.fillStyle = O; g.fillRect(x + bw / 2 - 1, hz - bh - 3, 2, 2); }
        x += bw + rnd(1, 5);
      }
      range(4.2, .07, 'rgba(0,229,255,.6)', '#000', true);
      [front, g] = layer(W, H, r);   // vignette
      gr = g.createRadialGradient(W / 2, H * .55, H * .35, W / 2, H * .55, Math.max(W, H) * .8);
      gr.addColorStop(0, 'rgba(0,0,0,0)'); gr.addColorStop(1, 'rgba(0,0,0,.75)');
      g.fillStyle = gr; g.fillRect(0, 0, W, H);
      // Dégradés réutilisés à chaque image (l'intensité passe par globalAlpha)
      const m = this.g;
      gFloor = gridGrad(m, hz, H, C); gCeil = gridGrad(m, hz, 0, C);
      gRefl = m.createLinearGradient(0, hz, 0, hz + H * .22); gRefl.addColorStop(0, rgba('#00b8ff', 1)); gRefl.addColorStop(1, rgba('#00b8ff', 0));
      gHz = m.createLinearGradient(0, hz - 30, 0, hz + 30); gHz.addColorStop(0, rgba(C, 0)); gHz.addColorStop(.5, rgba(C, 1)); gHz.addColorStop(1, rgba(C, 0));
      sprites = { [C]: glow(C), [O]: glow(O) };
      if (!bikes.length) bikes = [C, O, C].map((c, i) => spawn(c, i));
    }

    function spawn(color, i) {
      const x = (Math.round(rnd(-5, 5)) || 1) * SP, z = Math.round((camZ + 12 + i * 7) / SP) * SP;
      return { color, x, z, d: i === 1 ? 3 : 0, v: rnd(13, 16), trail: [[x, z]] };
    }
    function decide(b) {
      const rz = b.z - camZ, lateral = b.d % 2 === 1;
      let must = false;
      if (b.d === 0 && rz > 40) must = true;
      if (b.d === 2 && rz < 12) must = true;
      if (lateral && (Math.abs(b.x) > 16 || rz < 7)) must = true;
      if (!must && Math.random() > .14) return b.d;
      const score = d => d === 1 ? -b.x : d === 3 ? b.x : d === 0 ? 28 - rz : rz - 26;
      const [a, c] = lateral ? [0, 2] : [1, 3];
      return score(a) + rnd(0, 10) > score(c) + rnd(0, 10) ? a : c;
    }
    function move(b, dt) {   // déplacement sur les lignes de la grille, virages à 90° aux intersections
      const [dx, dz] = DIRS[b.d], sign = dx || dz, a0 = dx ? b.x : b.z, a1 = a0 + sign * b.v * dt;
      let c = null;
      if (sign > 0) { const k = Math.floor(a0 / SP) + 1; if (k * SP <= a1) c = k * SP; }
      else { const k = Math.ceil(a0 / SP) - 1; if (k * SP >= a1) c = k * SP; }
      if (c !== null) {
 if (dx) b.x = c; else b.z = c;
        const nd = decide(b);
 if (nd !== b.d) { b.trail.push([b.x, b.z]); b.d = nd; return; }
      }
      if (dx) b.x = a1; else b.z = a1;
    }
    function trim(b) {
      let rem = TRAIL, px = b.x, pz = b.z;
      for (let i = b.trail.length - 1; i >= 0; i--) {
 const [tx, tz] = b.trail[i], seg = Math.abs(tx - px) + Math.abs(tz - pz);
 if (seg >= rem) { const k = rem / seg; b.trail[i] = [px + (tx - px) * k, pz + (tz - pz) * k]; b.trail.splice(0, i); return; }
        rem -= seg; px = tx; pz = tz;
      }
    }
    // Mur de lumière : découpé en tronçons de 3 unités dont l'opacité baisse avec la distance à la moto (aucun dégradé par image)
    function drawBike(g, b) {
      const pts = [...b.trail, [b.x, b.z]], zmin = camZ + NEAR + .05, light = LIGHT[b.color];
      let dist = 0;
      g.fillStyle = b.color; g.strokeStyle = light;
      for (let i = pts.length - 1; i > 0; i--) {
        const [hx, hz2] = pts[i], [tx, tz] = pts[i - 1], len = Math.abs(hx - tx) + Math.abs(hz2 - tz), n = Math.max(1, Math.ceil(len / 3));
        for (let k = 0; k < n; k++) {
          let x2 = hx + (tx - hx) * k / n, z2 = hz2 + (tz - hz2) * k / n, x1 = hx + (tx - hx) * (k + 1) / n, z1 = hz2 + (tz - hz2) * (k + 1) / n;
          const a = Math.max(0, 1 - (dist + len * (k + .5) / n) / TRAIL);
   if (a <= 0 || (z1 < zmin && z2 < zmin)) continue;
   if (z1 < zmin) { x1 = x2 + (x1 - x2) * (z2 - zmin) / (z2 - z1); z1 = zmin; }
          if (z2 < zmin) { x2 = x1 + (x2 - x1) * (z1 - zmin) / (z1 - z2); z2 = zmin; }
   const A = P(x2, z2), B = P(x1, z1), Ct = P(x1, z1, WALLH), D = P(x2, z2, WALLH);
   g.globalAlpha = .4 * a;
   g.beginPath(); g.moveTo(A[0], A[1]); g.lineTo(B[0], B[1]); g.lineTo(Ct[0], Ct[1]); g.lineTo(D[0], D[1]); g.closePath(); g.fill();
          g.globalAlpha = .95 * a; g.lineWidth = Math.max(1, A[2] * .03);
   g.beginPath(); g.moveTo(D[0], D[1]); g.lineTo(Ct[0], Ct[1]); g.stroke();
 }
        dist += len;
      }
      g.globalAlpha = 1;
      if (b.z > zmin) {   // la moto : point de lumière blanche cerclé de sa couleur
 const [hx, hy, s] = P(b.x, b.z, WALLH * .4), r = Math.max(9, s * 1.2);
        g.drawImage(sprites[b.color], hx - r, hy - r, r * 2, r * 2);
      }
    }

    function frame(t, dt, A) {
      const g = this.g;
      camZ += (7 + A.bass * 9) * dt;
      g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
      g.drawImage(back, 0, 0, W, H);
      g.globalCompositeOperation = 'lighter';
      g.globalAlpha = .16 + A.bass * .25; g.fillStyle = gRefl; g.fillRect(0, hz, W, H * .22);   // reflet bleu sur le sol
      grid(g, { W, H, hz, f, camZ, sp: SP, near: NEAR, far: FAR, X, y: CAMH, grad: gFloor, alpha: .55 + A.bass * .45, width: 1 + A.kick * .8 });
      grid(g, { W, H, hz, f, camZ: camZ * .5, sp: SP * 1.5, near: NEAR, far: FAR, X: X * 1.5, y: -2.6, grad: gCeil, alpha: .11 + A.mid * .12 });
      // ondes : chaque coup de basse envoie une ligne lumineuse de l'horizon vers nous
      cool -= dt;
      if (A.kick > .45 && cool <= 0) { pulses.push(camZ + FAR * .9); cool = .22; }
      pulses = pulses.filter(z => z > camZ + NEAR + .2);
      for (let i = 0; i < pulses.length; i++) {
        pulses[i] -= 38 * dt;
 const s = f / (pulses[i] - camZ), yy = hz + CAMH * s;
 if (yy > H) continue;
        const a = Math.min(1, (1 - (pulses[i] - camZ) / FAR) * 1.6);
        g.fillStyle = rgba('#8ff4ff', .55 * a); g.fillRect(0, yy - 1, W, 2);
        g.fillStyle = rgba(C, .12 * a); g.fillRect(0, yy - Math.max(3, s * .06), W, Math.max(6, s * .12));
      }
      for (const b of bikes) {
 move(b, dt); trim(b);
        if (b.z - camZ < -2 || Math.abs(b.x) > 40 || b.z - camZ > FAR) Object.assign(b, spawn(b.color, bikes.indexOf(b)));
 drawBike(g, b);
      }
      g.globalAlpha = Math.min(1, .22 + A.bass * .35 + A.kick * .25); g.fillStyle = gHz; g.fillRect(0, hz - 30, W, 60);   // halo d'horizon
      g.globalAlpha = .85; g.fillStyle = '#d6fbff'; g.fillRect(0, hz - 1, W, 1.5);
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      g.drawImage(front, 0, 0, W, H);
    }
    return { resize, frame };
  }

  // =================== MATRIX ===================
  // Pluie de code nette (redessinée à chaque image, sans traînée grise) : katakana en miroir comme dans le film,
  // tête blanche lumineuse, traîne verte dégradée, caractères qui changent sur place, trois profondeurs (flou au premier plan).
  // Les glyphes sont pré-dessinés une fois (atlas) : des milliers de caractères par image restent légers.
  function matrix() {
    const CH = 'ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜｦﾝ0123456789Z:."=*+-<>|';
    const N = [...CH].length, GLYPHS = [...CH], AC = 16, AR = Math.ceil(N / AC);
    // couleurs : 0 tête blanche, 1 vert clair (juste derrière la tête), 2 vert
    const TINTS = [['#f4fff6', '#9dffb4', 14], ['#b9ffc9', '#2dff6a', 8], ['#1fe35a', '#0b8f33', 4]];
    let W, H, R = 1, layers = [], bg = null;

    // Atlas en grille compacte (16 glyphes par ligne, un bloc de lignes par teinte) : il reste sous la taille de texture
    // maximale des téléphones (une bande trop large passait en mémoire logicielle : plusieurs secondes par image sur Android)
    function atlas(fs, blur) {
      const cell = Math.ceil(fs * 1.5), [c, g] = layer(cell * AC, cell * AR * 3, R);
      g.font = `${fs}px "MS Gothic","Yu Gothic","Noto Sans JP",Consolas,monospace`;
      g.textAlign = 'center'; g.textBaseline = 'middle';
      if (blur) g.filter = `blur(${Math.round(fs * .12)}px)`;
      TINTS.forEach(([col, glow, sh], row) => {
 g.fillStyle = col; g.shadowColor = glow; g.shadowBlur = sh * fs / 20;
        for (let i = 0; i < N; i++) {
   g.save(); g.translate((i % AC) * cell + cell / 2, (row * AR + Math.floor(i / AC)) * cell + cell / 2); g.scale(-1, 1);   // en miroir
          g.fillText(GLYPHS[i], 0, 0); g.restore();
 }
      });
      return { c, cell };
    }
    function stream(L, x, first) {
      const rows = Math.ceil(H / L.fs) + 2;
      return { x, y: first ? rnd(-rows, rows) : rnd(-rows * .9, -2), v: rnd(.6, 1.35) * L.speed, len: Math.round(rnd(8, Math.min(34, rows * .9))),
        g: Uint8Array.from({ length: rows + 40 }, () => Math.floor(Math.random() * N)), band: Math.min(15, Math.floor(x / W * 16)) };
    }
    function resize(w, h, r) {
      W = w; H = h; R = r;
      const base = Math.round(Math.min(22, Math.max(14, W / 90)));
      // fond (loin, petit, pâle) ; milieu (net) ; premier plan (grand, flou, rare)
      layers = [
 { fs: Math.round(base * .62), alpha: .38, speed: 11, density: .9 },
 { fs: base, alpha: 1, speed: 16, density: .82 },
        { fs: Math.round(base * 1.9), alpha: .5, speed: 24, density: .08, blur: true },
      ];
      for (const L of layers) {
        L.atlas = atlas(L.fs, L.blur);
 L.streams = [];
        const cols = Math.ceil(W / L.fs);
        for (let i = 0; i < cols; i++) if (Math.random() < L.density) L.streams.push(stream(L, i * L.fs + L.fs / 2, true));
      }
      // fond : noir, très légère lueur verte au centre et vignette
      let g; [bg, g] = layer(W, H, r);
      g.fillStyle = '#000'; g.fillRect(0, 0, W, H);
      const gr = g.createRadialGradient(W / 2, H * .45, 0, W / 2, H * .45, Math.max(W, H) * .75);
      gr.addColorStop(0, 'rgba(0,60,18,.22)'); gr.addColorStop(.6, 'rgba(0,20,6,.08)'); gr.addColorStop(1, 'rgba(0,0,0,0)');
      g.fillStyle = gr; g.fillRect(0, 0, W, H);
    }
    function frame(t, dt, A) {
      const g = this.g;
      g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
      g.drawImage(bg, 0, 0, W, H);
      const pace = 1 + A.bass * 1.3 + A.kick * .6, flash = Math.min(1, A.kick * 1.2);
      for (const L of layers) {
        const { c, cell } = L.atlas, fs = L.fs, rows = Math.ceil(H / fs) + 2, half = cell / 2;
        for (const s of L.streams) {
   s.y += s.v * pace * dt;
   const head = Math.floor(s.y);
          if (head - s.len > rows) { Object.assign(s, stream(L, s.x, false)); continue; }
          if (Math.random() < dt * 9) s.g[Math.floor(Math.random() * s.g.length)] = Math.floor(Math.random() * N);   // un caractère change sur place
   const boost = .78 + A.bands[s.band] * .45;
   for (let k = 0; k <= s.len; k++) {
     const row = head - k;
     if (row < 0) break;
     if (row >= rows) continue;
     const tint = k === 0 ? 0 : k < 3 ? 1 : 2;
     const a = (k === 0 ? 1 : Math.pow(1 - k / (s.len + 1), 1.5)) * L.alpha * (k === 0 ? 1 : boost) * (tint === 0 ? 1 : 1 - flash * .25);
     if (a < .03) continue;
     g.globalAlpha = Math.min(1, a + (k === 0 ? flash * .3 : 0));
            const gi = s.g[(row + s.x) % s.g.length | 0];
     g.drawImage(c, (gi % AC) * cell * R, (tint * AR + ((gi / AC) | 0)) * cell * R, cell * R, cell * R, s.x - half, row * fs + fs / 2 - half, cell, cell);
          }
        }
      }
      g.globalAlpha = 1;
    }
    return { resize, frame };
  }

  // =================== OUTRUN « Nightcall » ===================
  // Au volant, de nuit, vers la ville néon : autoroute à 2 × 2 voies, on double les voitures plus lentes (changement de voie),
  // celles d'en face passent de l'autre côté du terre-plein, lampadaires, soleil rayé qui se couche, capot au premier plan.
  // Les voitures sont dessinées une fois (sprites) puis simplement posées à l'échelle : léger même sur téléphone.
  function outrun() {
    const M = '#ff2bd6', CY = '#3ee8ff', SP = 2, NEAR = .6, FAR = 90, CAMH = 1.05;
    const LANE_R = 3.2, LANE_L = 1.15, ROAD = 4.4, CW = 1.15;   // voies (x), demi-largeur de la route, largeur d'une voiture
    let W, H, hz, f, X, back, city, glowCity, front, sun, gFloor, gHz, gRoad, sTail, sHead, sLamp, sPool, rears = [], fronts = [];
    let antennas = [], camZ = 0, camX = LANE_R, lane = LANE_R, cars = [], spawnIn = 0, oncomingIn = 1;
    const P = (x, z, y = 0) => { const s = f / (z - camZ); return [W / 2 + (x - camX) * s, hz + (CAMH - y) * s, s]; };

    // ---- Voitures (vues de derrière et de face), quelques couleurs ----
    const BODY = [['#0d0818', '#3a1d5c'], ['#3b0716', '#a3163f'], ['#cfc6e6', '#ffffff'], ['#062a33', '#11a5b8'], ['#140c06', '#5a3a1a']];
    function rearSprite([dark, light], rr) {
      const w = 256, h = 120, [c, g] = layer(w, h, rr);
      g.fillStyle = 'rgba(0,0,0,.55)'; g.beginPath(); g.ellipse(w / 2, h - 6, w * .5, 9, 0, 0, Math.PI * 2); g.fill();   // ombre
      g.fillStyle = '#050208'; g.fillRect(18, h - 30, 34, 26); g.fillRect(w - 52, h - 30, 34, 26);   // pneus
      let gr = g.createLinearGradient(0, 40, 0, h - 10); gr.addColorStop(0, light); gr.addColorStop(.25, dark); gr.addColorStop(1, '#030106');
      g.fillStyle = gr; g.beginPath(); g.moveTo(10, h - 14); g.lineTo(6, 62); g.quadraticCurveTo(8, 48, 30, 46); g.lineTo(w - 30, 46); g.quadraticCurveTo(w - 8, 48, w - 6, 62); g.lineTo(w - 10, h - 14); g.closePath(); g.fill();   // carrosserie
      gr = g.createLinearGradient(0, 8, 0, 46); gr.addColorStop(0, '#2b1240'); gr.addColorStop(.55, '#ff4f9a'); gr.addColorStop(1, '#3a0a3f');
      g.fillStyle = dark; g.beginPath(); g.moveTo(52, 46); g.lineTo(70, 10); g.quadraticCurveTo(128, 2, 186, 10); g.lineTo(204, 46); g.closePath(); g.fill();   // habitacle
      g.fillStyle = gr; g.beginPath(); g.moveTo(62, 44); g.lineTo(76, 15); g.quadraticCurveTo(128, 8, 180, 15); g.lineTo(194, 44); g.closePath(); g.fill();   // lunette : reflet du couchant
      g.fillStyle = 'rgba(255,255,255,.18)'; g.fillRect(30, 47, w - 60, 2);   // reflet du coffre
      g.fillStyle = '#16020a'; g.fillRect(14, 64, w - 28, 22);   // bandeau des feux (années 80)
      gr = g.createLinearGradient(14, 0, w - 14, 0); gr.addColorStop(0, '#ff2a3a'); gr.addColorStop(.22, '#b3001e'); gr.addColorStop(.5, '#5a000f'); gr.addColorStop(.78, '#b3001e'); gr.addColorStop(1, '#ff2a3a');
      g.fillStyle = gr; for (let y = 66; y < 84; y += 5) g.fillRect(16, y, w - 32, 3);   // lamelles
      g.fillStyle = '#ffe6ec'; g.fillRect(w / 2 - 22, 90, 44, 10);   // plaque
      return c;
    }
    function frontSprite([dark, light], rr) {
      const w = 256, h = 120, [c, g] = layer(w, h, rr);
      g.fillStyle = 'rgba(0,0,0,.55)'; g.beginPath(); g.ellipse(w / 2, h - 6, w * .5, 9, 0, 0, Math.PI * 2); g.fill();
      g.fillStyle = '#050208'; g.fillRect(18, h - 30, 34, 26); g.fillRect(w - 52, h - 30, 34, 26);
      let gr = g.createLinearGradient(0, 44, 0, h - 10); gr.addColorStop(0, light); gr.addColorStop(.3, dark); gr.addColorStop(1, '#030106');
      g.fillStyle = gr; g.beginPath(); g.moveTo(10, h - 14); g.lineTo(8, 66); g.quadraticCurveTo(12, 52, 34, 50); g.lineTo(w - 34, 50); g.quadraticCurveTo(w - 12, 52, w - 8, 66); g.lineTo(w - 10, h - 14); g.closePath(); g.fill();
      gr = g.createLinearGradient(0, 10, 0, 50); gr.addColorStop(0, '#0a2a3a'); gr.addColorStop(.6, '#3ee8ff'); gr.addColorStop(1, '#1a0a33');
      g.fillStyle = dark; g.beginPath(); g.moveTo(48, 50); g.lineTo(72, 12); g.quadraticCurveTo(128, 4, 184, 12); g.lineTo(208, 50); g.closePath(); g.fill();
      g.globalAlpha = .55; g.fillStyle = gr; g.beginPath(); g.moveTo(60, 48); g.lineTo(78, 17); g.quadraticCurveTo(128, 10, 178, 17); g.lineTo(196, 48); g.closePath(); g.fill(); g.globalAlpha = 1;   // pare-brise
      g.fillStyle = '#e8f6ff'; g.fillRect(22, 70, 46, 12); g.fillRect(w - 68, 70, 46, 12);   // phares
      g.fillStyle = '#0a0612'; g.fillRect(80, 74, w - 160, 12);   // calandre
      return c;
    }

    function resize(w, h, r) {
      W = w; H = h; hz = Math.round(H * .58); f = H * .95; X = Math.ceil(W * FAR / (2 * f) / SP) * SP + SP * 6;
      // Ciel : nuit violette qui s'embrase à l'horizon, étoiles en haut, sol sombre
      let g; [back, g] = layer(W, H, r);
      let gr = g.createLinearGradient(0, 0, 0, hz);
      gr.addColorStop(0, '#04010d'); gr.addColorStop(.42, '#170532'); gr.addColorStop(.74, '#4a0d5c'); gr.addColorStop(.93, '#b51f78'); gr.addColorStop(1, '#ff4f8f');
      g.fillStyle = gr; g.fillRect(0, 0, W, hz);
      for (let i = 0; i < 220; i++) { const y = rnd(0, hz * .6) ** 1.15 / (hz * .6) ** .15; g.globalAlpha = rnd(.15, .85) * (1 - y / (hz * .7)); g.fillStyle = Math.random() < .15 ? '#ffd1f4' : '#ffffff'; const s = rnd(.6, 1.7); g.fillRect(rnd(0, W), y, s, s); }
      g.globalAlpha = 1;
      gr = g.createLinearGradient(0, hz, 0, H); gr.addColorStop(0, '#16032a'); gr.addColorStop(1, '#030007');
      g.fillStyle = gr; g.fillRect(0, hz, W, H - hz);
      // Soleil rayé : bandes de plus en plus larges vers le bas
      const R = Math.round(H * .2);
      let sg; [sun, sg] = layer(R * 2, R * 2, r);
      gr = sg.createLinearGradient(0, 0, 0, R * 2); gr.addColorStop(0, '#fff3a8'); gr.addColorStop(.45, '#ff9b4a'); gr.addColorStop(.8, '#ff3d8b'); gr.addColorStop(1, '#c2187a');
      sg.fillStyle = gr; sg.beginPath(); sg.arc(R, R, R, 0, Math.PI * 2); sg.fill();
      sg.globalCompositeOperation = 'destination-out';
      for (let k = 0; k < 9; k++) { const y = R * (.92 + k * .12), hgt = 1.5 + k * 1.5; sg.fillRect(0, y, R * 2, hgt); }
      // Ville au bout de la route : tours plus hautes au centre (on roule vers elle), fenêtres néon, antennes
      let cg; [city, cg] = layer(W, H, r);
      cg.beginPath(); cg.moveTo(0, hz);   // collines lointaines
      for (let x = 0; x <= W; x += 6) cg.lineTo(x, hz - (ridge(3.3, x / W) * .5 + .6) * H * .04);
      cg.lineTo(W, hz); cg.closePath(); cg.fillStyle = '#2a0b45'; cg.fill();
      cg.strokeStyle = 'rgba(255,79,216,.35)'; cg.lineWidth = 1; cg.stroke();
      const winCol = ['#ff4fd8', '#3ee8ff', '#ffd1f4', '#ffb347'];
      const [wl, wg] = layer(W, H, r);   // fenêtres du premier rang (elles pulsent sur la musique)
      antennas = [];
      const cx0 = W / 2, span = Math.min(W * .7, H * .75);
      for (const [depth, fill] of [[0, '#14052c'], [1, '#09021b']]) {
        const wins = [];
        let x = cx0 - span / 2;
        while (x < cx0 + span / 2) {
   const u = (x - cx0) / (span / 2), mid = Math.max(0, 1 - Math.abs(u)), bw = rnd(8, 26) * (depth ? 1.15 : .8);
   const bh = H * (depth ? .015 + mid ** 1.4 * rnd(.06, .17) : .02 + mid ** 1.2 * rnd(.08, .22));
   const top = hz - bh;
          cg.fillStyle = fill; cg.fillRect(x, top, bw, bh + 1);
   cg.fillStyle = depth ? 'rgba(255,79,216,.6)' : 'rgba(62,232,255,.3)'; cg.fillRect(x, top, bw, 1);
          if (depth && bh > H * .1 && Math.random() < .5) { antennas.push([x + bw / 2, top - H * .018, rnd(0, 6)]); cg.fillStyle = fill; cg.fillRect(x + bw / 2 - .5, top - H * .018, 1, H * .018); }
   for (let wy = top + 3; wy < hz - 2; wy += 4) for (let wx = x + 2; wx < x + bw - 2; wx += 3) {
     if (Math.random() < (depth ? .22 : .12)) wins.push([wx, wy, rnd(.45, .95) * (depth ? 1 : .6), winCol[Math.floor(Math.random() * (Math.random() < .7 ? 2 : 4))]]);
   }
   x += bw + rnd(0, 3);
        }
        for (const [wx, wy, a, col] of wins) {
   cg.globalAlpha = a; cg.fillStyle = col; cg.fillRect(wx, wy, 1.3, 1.6);
          if (depth) { wg.globalAlpha = a; wg.fillStyle = col; wg.fillRect(wx - .5, wy - .5, 2.3, 2.6); }
        }
        cg.globalAlpha = 1;
      }
      glowCity = wl;
      // Premier plan : capot de notre voiture (reflet néon sur l'arête), grain VHS, vignette
      [front, g] = layer(W, H, r);
      const hoodTop = H * .915, hoodSide = H * 1.0;
      g.beginPath(); g.moveTo(-10, H + 10); g.lineTo(-10, hoodSide); g.bezierCurveTo(W * .2, hoodTop - H * .004, W * .8, hoodTop - H * .004, W + 10, hoodSide); g.lineTo(W + 10, H + 10); g.closePath();
      gr = g.createLinearGradient(0, hoodTop, 0, H); gr.addColorStop(0, '#1d0b33'); gr.addColorStop(.3, '#0b0416'); gr.addColorStop(1, '#020005');
      g.fillStyle = gr; g.fill();
      g.save(); g.clip();
      gr = g.createLinearGradient(0, 0, W, 0); gr.addColorStop(0, 'rgba(62,232,255,0)'); gr.addColorStop(.35, 'rgba(255,79,216,.22)'); gr.addColorStop(.5, 'rgba(255,170,120,.3)'); gr.addColorStop(.65, 'rgba(255,79,216,.22)'); gr.addColorStop(1, 'rgba(62,232,255,0)');
      g.fillStyle = gr; g.fillRect(0, hoodTop - 4, W, H * .03);   // reflet du couchant sur le capot
      g.restore();
      g.strokeStyle = 'rgba(255,140,220,.55)'; g.lineWidth = 1.2;
      g.beginPath(); g.moveTo(-10, hoodSide); g.bezierCurveTo(W * .2, hoodTop - H * .004, W * .8, hoodTop - H * .004, W + 10, hoodSide); g.stroke();
      g.fillStyle = 'rgba(0,0,0,.09)'; for (let y = 0; y < H; y += 3) g.fillRect(0, y, W, 1);
      gr = g.createRadialGradient(W / 2, H * .55, H * .4, W / 2, H * .55, Math.max(W, H) * .78);
      gr.addColorStop(0, 'rgba(0,0,0,0)'); gr.addColorStop(1, 'rgba(0,0,0,.6)');
      g.fillStyle = gr; g.fillRect(0, 0, W, H);
      const m = this.g;
      gFloor = gridGrad(m, hz, H, M);
      gHz = m.createLinearGradient(0, hz - 26, 0, hz + 26); gHz.addColorStop(0, rgba(M, 0)); gHz.addColorStop(.5, rgba(M, 1)); gHz.addColorStop(1, rgba(M, 0));
      gRoad = m.createLinearGradient(0, hz, 0, H); gRoad.addColorStop(0, '#13022b'); gRoad.addColorStop(1, '#06010e');
      sTail = glow('#ff2a3a', .9); sHead = glow('#d8ecff', 1); sLamp = glow('#ffb36b', 1); sPool = glow('#ff7ab8', .15);
      const sr = Math.min(2, r * 1.5);
      rears = BODY.map(b => rearSprite(b, sr)); fronts = BODY.map(b => frontSprite(b, sr));
      if (!cars.length) for (let i = 0; i < 3; i++) cars.push(car('slow', camZ + 26 + i * 24));
    }

    // tail : même sens que nous (on les double) ; sinon : en face, de l'autre côté du terre-plein
    // on : en face (de l'autre côté du terre-plein) ; fast : nous double par la gauche ; sinon plus lente, sur la voie de droite
    function car(kind, z) {
      const c = Math.floor(Math.random() * BODY.length);
      if (kind === 'on') return { on: true, x: Math.random() < .55 ? -LANE_L : -LANE_R, z: camZ + FAR, v: rnd(.85, 1.15), c };
      if (kind === 'fast') return { on: false, x: LANE_L, z: camZ - 2.5, v: rnd(1.25, 1.45), c };
      return { on: false, x: LANE_R, z: z ?? camZ + FAR, v: rnd(.5, .7), c };
    }

    function drawCar(g, k, speed, A) {
      const rz = k.z - camZ;
      if (rz < NEAR + .2 || rz > FAR) return;
      const [px, py, s] = P(k.x, k.z), w = CW * s, h = w * 120 / 256;
      const fade = Math.min(1, (FAR - rz) / 18);
      g.globalCompositeOperation = 'source-over'; g.globalAlpha = fade;
      g.drawImage(k.on ? fronts[k.c] : rears[k.c], px - w / 2, py - h * .95, w, h);
      g.globalCompositeOperation = 'lighter';
      if (k.on) {   // phares : halo, faisceau sur la route, éblouissement en approchant
        const glare = Math.min(1, 9 / rz);
        for (const o of [-.33, .33]) {
          const [lx, ly, ls] = P(k.x + o, k.z, .28), r = Math.max(3, ls * .34) * (1 + glare * .8);
          g.globalAlpha = fade; g.drawImage(sHead, lx - r, ly - r, r * 2, r * 2);
          if (rz - 5 < NEAR + .3) continue;
          const [bx, by] = P(k.x + o * .8, k.z - 5, 0), bl = by - ly;
          if (bl > 1) { g.globalAlpha = fade * .22; g.drawImage(sHead, bx - ls * .5, ly, ls, bl + ls * .2); }   // reflet sur le bitume
 }
        if (glare > .35) { const r = s * 1.6 * glare; g.globalAlpha = (glare - .35) * .35; g.drawImage(sHead, px - r, py - h * .5 - r, r * 2, r * 2); }
      } else {   // feux arrière : rouge vif, reflet sous la voiture, plus forts au freinage simulé (sur le kick)
 const br = .75 + A.kick * .5;
        for (const o of [-.42, .42]) {
          const [lx, ly, ls] = P(k.x + o, k.z, .23), r = Math.max(2.5, ls * .26);
   g.globalAlpha = fade * Math.min(1, br); g.drawImage(sTail, lx - r, ly - r, r * 2, r * 2);
          g.globalAlpha = fade * .18; g.drawImage(sTail, lx - r * .6, ly, r * 1.2, r * 3.2);
 }
      }
    }

    function frame(t, dt, A) {
      const g = this.g, speed = 14 + A.bass * 9;
      camZ += speed * dt;
      // ---- trafic : on double par la gauche quand une voiture plus lente est devant nous ----
      for (const k of cars) k.z += (k.on ? -speed * k.v : speed * k.v) * dt;
      cars = cars.filter(k => { const rz = k.z - camZ; return rz > -3 && rz < FAR + 8; });
      spawnIn -= dt; oncomingIn -= dt;
      const slow = cars.filter(k => !k.on && k.x === LANE_R), fast = cars.filter(k => !k.on && k.x === LANE_L);
      const blocking = slow.some(k => k.z - camZ > -4.5 && k.z - camZ < 21);
      const leftBusy = fast.some(k => k.z - camZ > -6 && k.z - camZ < 10);
      // voie de gauche occupée : on reste derrière la voiture lente (on ralentit à sa vitesse) au lieu de la traverser
      if (Math.abs(camX - LANE_R) < .9) for (const k of slow) if (k.z - camZ > 0 && k.z - camZ < 7) k.z = camZ + 7;
      if (spawnIn <= 0 && slow.length < 3 && !slow.some(k => k.z - camZ > FAR - 28)) {
        // de temps en temps, une voiture plus rapide nous double par la gauche (seulement si on est sur la voie de droite)
 if (Math.random() < .22 && !blocking && Math.abs(camX - LANE_R) < .15 && !fast.length) cars.push(car('fast'));
        else cars.push(car('slow'));
        spawnIn = rnd(1.6, 4.2);
      }
      if (oncomingIn <= 0) { cars.push(car('on')); oncomingIn = rnd(.9, 2.6); }
      lane = blocking && !leftBusy ? LANE_L : (!blocking ? LANE_R : lane);   // doublement par la gauche, puis retour à droite
      const prevX = camX;
      camX += (lane - camX) * (1 - Math.exp(-dt * 1.5));
      const steer = (camX - prevX) / Math.max(dt, .001);   // le décor se décale légèrement dans les virages de changement de voie

      g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
      g.drawImage(back, 0, 0, W, H);
      // Soleil couchant au bout de la route, plus gros et plus lumineux sur les basses
      const R = H * .2 * (1 + A.bass * .06 + A.kick * .03), sx = W / 2 - steer * W * .01, sy = hz - R * .42;
      g.globalCompositeOperation = 'lighter';
      g.globalAlpha = .55 + A.bass * .35;
      g.drawImage(sunGlow(), sx - R * 2.4, sy - R * 2.4, R * 4.8, R * 4.8);
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      g.save(); g.beginPath(); g.rect(0, 0, W, hz); g.clip();
      g.drawImage(sun, sx - R, sy - R, R * 2, R * 2);
      g.restore();
      g.drawImage(city, -steer * W * .006, 0, W, H);
      g.globalCompositeOperation = 'lighter';
      if (A.mid + A.kick > .15) { g.globalAlpha = Math.min(.8, A.mid * .5 + A.kick * .5); g.drawImage(glowCity, -steer * W * .006, 0, W, H); }
      for (const [ax, ay, ph] of antennas) if (Math.sin(t * 2.2 + ph) > .55) { g.globalAlpha = .9; g.drawImage(sTail, ax - 5, ay - 5, 10, 10); }
      g.globalAlpha = Math.min(1, .35 + A.bass * .4); g.fillStyle = gHz; g.fillRect(0, hz - 26, W, 52);
      g.globalAlpha = 1;
      // sol néon de part et d'autre de l'autoroute
      grid(g, { W, H, hz, f, camZ, sp: SP, near: NEAR, far: FAR, X, y: CAMH, grad: gFloor, alpha: .42 + A.bass * .4, width: 1 + A.kick * .8, ox: camX });
      // ---- l'autoroute ----
      g.globalCompositeOperation = 'source-over';
      const quad = (x1, x2, z1, z2) => { const a = P(x1, z1), b = P(x2, z1), c = P(x2, z2), d = P(x1, z2); g.beginPath(); g.moveTo(a[0], a[1]); g.lineTo(b[0], b[1]); g.lineTo(c[0], c[1]); g.lineTo(d[0], d[1]); g.closePath(); g.fill(); };
      g.fillStyle = gRoad; quad(-ROAD, ROAD, camZ + NEAR, camZ + FAR);
      g.globalCompositeOperation = 'lighter';
      // bords et terre-plein : lignes continues
      g.lineWidth = 1.6;
      for (const [x, col, a] of [[-ROAD + .15, CY, .7], [ROAD - .15, CY, .7], [-.32, '#ffd1f4', .55], [.32, '#ffd1f4', .55]]) {
        const n = P(x, camZ + NEAR), fa = P(x, camZ + FAR); g.strokeStyle = col; g.globalAlpha = a + A.bass * .25;
        g.beginPath(); g.moveTo(n[0], n[1]); g.lineTo(fa[0], fa[1]); g.stroke();
      }
      // pointillés des voies, qui défilent
      g.fillStyle = '#ffd1f4';
      const DASH = 7;
      for (let z = Math.ceil((camZ + NEAR) / DASH) * DASH; z < camZ + FAR; z += DASH) {
        g.globalAlpha = Math.min(1, 1.3 - (z - camZ) / FAR) * .9;
        for (const x of [(LANE_L + LANE_R) / 2, -(LANE_L + LANE_R) / 2]) quad(x - .05, x + .05, z, z + 3);
      }
      // lampadaires sur le terre-plein : mât, double crosse, lampe et flaque de lumière sur la route
      const LS = 22;
      for (let z = Math.ceil((camZ + 2) / LS) * LS + LS * 4; z > camZ + 1.2; z -= LS) {
 if (z > camZ + FAR) continue;
        const fade = Math.min(1, (camZ + FAR - z) / 20), [bx, by, s] = P(0, z, 0), top = P(0, z, 3.4);
        g.globalCompositeOperation = 'source-over'; g.globalAlpha = fade; g.strokeStyle = '#1a0b2a'; g.lineWidth = Math.max(1, s * .06);
        g.beginPath(); g.moveTo(bx, by); g.lineTo(top[0], top[1]); g.stroke();
        g.globalCompositeOperation = 'lighter';
        for (const side of [-1, 1]) {
          const arm = P(side * 1.6, z, 3.25);
   g.globalAlpha = fade * .8; g.strokeStyle = '#4a2a5e'; g.lineWidth = Math.max(.8, s * .035);
   g.beginPath(); g.moveTo(top[0], top[1]); g.lineTo(arm[0], arm[1]); g.stroke();
          const r = Math.max(2, s * .5) * (1 + A.kick * .25);
          g.globalAlpha = fade; g.drawImage(sLamp, arm[0] - r, arm[1] - r, r * 2, r * 2);
          const pool = P(side * 1.8, z, 0), pw = s * 3.2;
   g.globalAlpha = fade * .5; g.drawImage(sPool, pool[0] - pw, pool[1] - pw * .18, pw * 2, pw * .36);
        }
      }
      // balises de bord de route (réflecteurs) : elles filent sur les côtés
      const BS = 9;
      for (let z = Math.ceil((camZ + NEAR) / BS) * BS; z < camZ + FAR * .7; z += BS) {
        for (const [x, spr] of [[ROAD + .3, sTail], [-ROAD - .3, sHead]]) {
          const [px, py, s] = P(x, z, .45), r = Math.max(1.2, s * .07);
   g.globalAlpha = Math.min(1, (camZ + FAR * .7 - z) / 12) * .9; g.drawImage(spr, px - r, py - r, r * 2, r * 2);
 }
      }
      // ---- voitures, de la plus lointaine à la plus proche ----
      cars.sort((a, b) => b.z - a.z);
      for (const k of cars) drawCar(g, k, speed, A);
      g.globalCompositeOperation = 'lighter';
      g.globalAlpha = .9; g.fillStyle = '#ffd1f4'; g.fillRect(0, hz - 1, W, 1.5);
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      g.drawImage(front, 0, 0, W, H);
    }
    let sunHalo = null;
    const sunGlow = () => sunHalo || (sunHalo = (() => { const [c, g] = layer(128, 128, 1), gr = g.createRadialGradient(64, 64, 20, 64, 64, 64); gr.addColorStop(0, 'rgba(255,61,139,.55)'); gr.addColorStop(1, 'rgba(255,61,139,0)'); g.fillStyle = gr; g.fillRect(0, 0, 128, 128); return c; })());
    return { resize, frame };
  }

  // =================== ÉGALISEUR (aux couleurs du thème) ===================
  function spectre() {
    let W, H, cx, cy, R, parts = [], halo = null, gBars = null;
    function resize(w, h) {
      W = w; H = h;
      const lg = document.querySelector('.logo')?.getBoundingClientRect();
      cx = lg && lg.width ? lg.left + lg.width / 2 : W / 2; cy = lg && lg.height ? lg.top + lg.height / 2 : H * .35;
      R = Math.max(90, (lg?.width || 260) * .5 + 26);
      if (!parts.length) parts = Array.from({ length: 70 }, () => ({ x: rnd(0, 1), y: rnd(0, 1), s: rnd(.6, 2.2), v: rnd(.01, .04) }));
      recolor.call(this);
    }
    function recolor() {   // halo et dégradé des barres : recréés seulement quand la taille ou les couleurs changent
      const { ac, gl } = colors;
      try {
        const [c, g] = layer(256, 256, 1), gr = g.createRadialGradient(128, 128, 16, 128, 128, 128);
 gr.addColorStop(0, gl); gr.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = gr; g.fillRect(0, 0, 256, 256); halo = c;
 gBars = this.g.createLinearGradient(0, H * .62, 0, H); gBars.addColorStop(0, gl); gBars.addColorStop(1, ac);
      } catch { halo = null; gBars = ac; }
    }
    const at = (A, p) => { const q = Math.min(15, Math.max(0, p * 15)), a = Math.floor(q), k = q - a; return A.bands[a] * (1 - k) + A.bands[Math.min(15, a + 1)] * k; };
    function frame(t, dt, A) {
      const g = this.g, { bg, ac } = colors;
      if (this.colorsV !== colorsV) { this.colorsV = colorsV; recolor.call(this); }
      g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
      g.fillStyle = bg; g.fillRect(0, 0, W, H);
      const idle = A.live ? 0 : 1;
      g.globalCompositeOperation = 'lighter';
      if (halo) { g.globalAlpha = .18 + A.bass * .45 + A.kick * .2; const r = R * 3.2; g.drawImage(halo, cx - r, cy - r, r * 2, r * 2); }   // halo central
      const N = 120;   // anneau de rayons autour du logo (miroir gauche/droite)
      g.strokeStyle = ac; g.lineCap = 'round'; g.lineWidth = 2.2; g.globalAlpha = .75;
      g.beginPath();
      for (let i = 0; i < N; i++) {
        const p = i < N / 2 ? i / (N / 2) : (N - i) / (N / 2), v = at(A, p) + idle * (.05 + .04 * Math.sin(t * 1.6 + i * .3));
 const a = -Math.PI / 2 + i / N * Math.PI * 2, r0 = R * (1 + A.kick * .05), r1 = r0 + 4 + v * R * .9;
        g.moveTo(cx + Math.cos(a) * r0, cy + Math.sin(a) * r0); g.lineTo(cx + Math.cos(a) * r1, cy + Math.sin(a) * r1);
      }
      g.stroke();
      const B = 72, bw = W / B;   // spectre en bas de l'écran, basses au centre
      g.fillStyle = gBars; g.globalAlpha = .5;
      for (let i = 0; i < B; i++) {
        const p = Math.abs(i - (B - 1) / 2) / (B / 2), v = at(A, p) + idle * (.04 + .03 * Math.sin(t * 2 + i * .35)), bh = v * H * .36;
        g.fillRect(i * bw + bw * .2, H - bh, bw * .6, bh);
      }
      g.fillStyle = ac;   // poussière lumineuse qui monte plus vite sur la musique
      g.globalAlpha = .25 + A.high * .6;
      for (const q of parts) {
 q.y -= q.v * dt * (1 + A.bass * 5);
        if (q.y < -.02) { q.y = 1.02; q.x = rnd(0, 1); }
        g.fillRect(q.x * W, q.y * H, q.s, q.s);
      }
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
    }
    return { resize, frame };
  }

  const ENG = { tron, matrix, outrun, spectre };
  let colorsV = 0;

  // Lance un fond dans l'élément hôte ; renvoie la fonction d'arrêt
  function start(id, host) {
    const mk = ENG[id];
    if (!mk) return null;
    const cv = document.createElement('canvas');
    cv.className = 'wcv';
    host.append(cv);
    const eng = mk();
    eng.g = cv.getContext('2d', { alpha: false });
    const maxR = Math.min(devicePixelRatio || 1, 1.5);
    let raf = 0, last = 0, drawn = 0, alive = true, rt = 0, r = maxR, slow = 0;
    const fit = () => {
      const W = innerWidth, H = innerHeight;
      cv.width = Math.round(W * r); cv.height = Math.round(H * r);
      eng.g.setTransform(r, 0, 0, r, 0, 0);
      eng.resize.call(eng, W, H, r);
    };
    const onResize = () => { clearTimeout(rt); rt = setTimeout(fit, 120); };
    fit();
    addEventListener('resize', onResize);
    const loop = now => {
      if (!alive) return;
      raf = requestAnimationFrame(loop);
      // Mode Gaming (animations de l'interface coupées) : 30 i/s pour laisser la carte graphique aux jeux
      if (document.documentElement.dataset.anim === 'off' && now - drawn < 31) return;
      const dt = Math.min(.05, last ? (now - last) / 1000 : .016);
      last = now; drawn = now;
      // Qualité adaptative : moins de ~42 i/s pendant 3 s → résolution réduite d'un cran
      if (document.documentElement.dataset.anim !== 'off') {
        slow = dt > .024 ? slow + dt : Math.max(0, slow - dt * .5);
        if (slow > 3 && r > .75) { r = Math.max(.75, r - .25); slow = 0; fit(); }
      }
      smooth(dt);
      eng.frame.call(eng, now / 1000, dt, S);
    };
    raf = requestAnimationFrame(loop);
    const vis = () => { if (document.hidden) last = 0; };   // retour sur l'onglet : pas de saut dans l'animation
    document.addEventListener('visibilitychange', vis);
    return () => { alive = false; cancelAnimationFrame(raf); clearTimeout(rt); removeEventListener('resize', onResize); document.removeEventListener('visibilitychange', vis); cv.remove(); };
  }

  function retheme() {
    const cs = getComputedStyle(document.documentElement), v = k => cs.getPropertyValue(k).trim();
    const n = { bg: v('--bg') || '#050506', ac: v('--ac') || '#ffffff', gl: v('--gl') || v('--ac') || '#a9c8ff' };
    if (n.bg !== colors.bg || n.ac !== colors.ac || n.gl !== colors.gl) { colors = n; colorsV++; }
  }

  return { has: id => id in ENG, start, feed, retheme, state: S };
})();
