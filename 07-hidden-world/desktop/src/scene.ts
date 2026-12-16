// Operator 画面の背景: 2.5D（等角投影）の低ポリ研究施設。秘密は扱わない（公開状態だけで描く）。
// 部屋 1: 扉の配線盤 / 部屋 2: 区画の通路 / 部屋 3: 救難信号のアンテナ。ステージに合わせてカメラが移る。
import * as THREE from "three";
import type { PublicState, RoutePublic, WiringPublic, FrequencyPublic } from "../server/protocol.ts";

const ROOM_X = [0, 18, 36] as const;
const ROOM_SIZE = 13;
const C = {
  floor: 0x1a2430, wall: 0x223142, trim: 0x2e4459, accent: 0x3ee0d0, ok: 0x3ddc84, bad: 0xff4f5e, warn: 0xffb547, metal: 0x5c6f80, dark: 0x0c1218,
};

interface Particle {
  vel: THREE.Vector3;
  life: number;
  max: number;
}

export class FacilityScene {
  private readonly renderer: THREE.WebGLRenderer;
  private readonly scene = new THREE.Scene();
  private readonly camera: THREE.OrthographicCamera;
  private readonly clock = new THREE.Clock();
  private readonly camTarget = new THREE.Vector3(ROOM_X[1], 0, 0);
  private readonly camGoal = new THREE.Vector3(ROOM_X[1], 0, 0);
  private zoomGoal = 0.55;
  private reducedMotion = false;
  private state: PublicState | null = null;

  // 部屋 1
  private readonly terminalGroup = new THREE.Group();
  private readonly cableGroup = new THREE.Group();
  private terminalKey = "";
  private readonly terminalPos = new Map<string, THREE.Vector3>();
  // 部屋 2
  private readonly tileGroup = new THREE.Group();
  private readonly tiles = new Map<string, THREE.Mesh>();
  private tileKey = "";
  private readonly robot = new THREE.Group();
  private readonly robotGoal = new THREE.Vector3();
  private routeSize = 5;
  // 部屋 3
  private readonly dish = new THREE.Group();
  private readonly lampMeshes: THREE.Mesh[] = [];
  private readonly wave: THREE.Line;
  private freqValue = 50;
  private freqShown = 50;
  // 演出
  private readonly doors: THREE.Mesh[] = [];
  private readonly alarms: { light: THREE.PointLight; cone: THREE.Mesh }[] = [];
  private alarmLevel = 0;
  private readonly roomLights: THREE.PointLight[] = [];
  private readonly markRing: THREE.Mesh;
  private markUntil = 0;
  private readonly particles: THREE.Points;
  private readonly particleData: Particle[] = [];
  private readonly MAX_PARTICLES = 600;

  constructor(private readonly host: HTMLElement) {
    this.renderer = new THREE.WebGLRenderer({ antialias: true, powerPreference: "high-performance" });
    this.renderer.setPixelRatio(Math.min(2, window.devicePixelRatio));
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.setClearColor(0x05080d);
    host.appendChild(this.renderer.domElement);
    this.camera = new THREE.OrthographicCamera(-10, 10, 10, -10, -100, 200);
    this.scene.fog = new THREE.Fog(0x05080d, 60, 120);

    this.scene.add(new THREE.HemisphereLight(0x9fd8ff, 0x0a0f16, 0.9));
    const sun = new THREE.DirectionalLight(0xffffff, 1.1);
    sun.position.set(10, 20, 14);
    this.scene.add(sun);

    ROOM_X.forEach((x, i) => this.buildRoom(x, i));
    this.buildWiringRoom();
    this.buildRouteRoom();
    this.buildAntennaRoom();

    const wavePts = Array.from({ length: 120 }, (_, i) => new THREE.Vector3(i * 0.08, 0, 0));
    this.wave = new THREE.Line(new THREE.BufferGeometry().setFromPoints(wavePts), new THREE.LineBasicMaterial({ color: C.accent }));
    this.wave.position.set(ROOM_X[2] - 4.8, 3.2, -ROOM_SIZE / 2 + 0.35);
    this.scene.add(this.wave);

    this.markRing = new THREE.Mesh(new THREE.RingGeometry(0.6, 0.78, 40), new THREE.MeshBasicMaterial({ color: 0x8af1ff, transparent: true, side: THREE.DoubleSide }));
    this.markRing.rotation.x = -Math.PI / 2;
    this.markRing.visible = false;
    this.scene.add(this.markRing);

    const pGeo = new THREE.BufferGeometry();
    pGeo.setAttribute("position", new THREE.BufferAttribute(new Float32Array(this.MAX_PARTICLES * 3), 3));
    pGeo.setAttribute("color", new THREE.BufferAttribute(new Float32Array(this.MAX_PARTICLES * 3), 3));
    pGeo.setDrawRange(0, 0);
    this.particles = new THREE.Points(pGeo, new THREE.PointsMaterial({ size: 0.22, vertexColors: true, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending }));
    this.scene.add(this.particles);

    window.addEventListener("resize", () => this.resize());
    this.resize();
  }

  start(): void {
    this.renderer.setAnimationLoop(() => this.frame());
  }

  setReducedMotion(on: boolean): void {
    this.reducedMotion = on;
  }

  private resize(): void {
    const w = this.host.clientWidth || window.innerWidth;
    const h = this.host.clientHeight || window.innerHeight;
    this.renderer.setSize(w, h, false);
    const aspect = w / h;
    const view = 14;
    this.camera.left = -view * aspect;
    this.camera.right = view * aspect;
    this.camera.top = view;
    this.camera.bottom = -view;
    this.camera.updateProjectionMatrix();
  }

  // ---------------- 建物 ----------------

  private mat(color: number, emissive = 0, intensity = 0): THREE.MeshStandardMaterial {
    return new THREE.MeshStandardMaterial({ color, flatShading: true, roughness: 0.8, metalness: 0.15, emissive, emissiveIntensity: intensity });
  }

  private box(w: number, h: number, d: number, color: number, x: number, y: number, z: number, parent: THREE.Object3D = this.scene): THREE.Mesh {
    const m = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), this.mat(color));
    m.position.set(x, y, z);
    parent.add(m);
    return m;
  }

  private buildRoom(x: number, index: number): void {
    const s = ROOM_SIZE;
    this.box(s, 0.4, s, C.floor, x, -0.2, 0);
    // 床の目地
    const grid = new THREE.GridHelper(s, 13, 0x2a3b4c, 0x1d2a37);
    grid.position.set(x, 0.01, 0);
    this.scene.add(grid);
    // 奥と左の壁（手前は切り取った断面表示）
    this.box(s, 5, 0.4, C.wall, x, 2.5, -s / 2);
    this.box(0.4, 5, s, C.wall, x - s / 2, 2.5, 0);
    this.box(s, 0.25, 0.5, C.trim, x, 5.1, -s / 2);
    // 天井の配管
    for (let i = 0; i < 3; i++) {
      const pipe = new THREE.Mesh(new THREE.CylinderGeometry(0.15, 0.15, s, 8), this.mat(C.metal));
      pipe.rotation.z = Math.PI / 2;
      pipe.position.set(x, 4.4 - i * 0.4, -s / 2 + 0.5 + i * 0.35);
      this.scene.add(pipe);
    }
    // 木箱・機器（部屋ごとに固定配置）
    const props = [[-4.5, 4.5], [4.8, 4.2], [-4.6, -3.6]] as const;
    props.forEach(([px, pz], i) => this.box(1.1 + (i % 2) * 0.4, 0.9 + i * 0.3, 1.1, i === 1 ? C.trim : C.metal, x + px, 0.45 + i * 0.15, pz));
    // 部屋間の扉
    if (index < ROOM_X.length - 1) {
      const door = this.box(0.5, 4.2, 3.2, 0x384c60, x + s / 2 + 2.5, 2.1, 0);
      (door.material as THREE.MeshStandardMaterial).emissive.setHex(C.bad);
      (door.material as THREE.MeshStandardMaterial).emissiveIntensity = 0.25;
      this.doors.push(door);
      this.box(5, 0.3, 3.6, C.floor, x + s / 2 + 2.5, -0.15, 0);
    }
    // 部屋の灯り
    const light = new THREE.PointLight(C.accent, 18, 22, 1.6);
    light.position.set(x, 4.5, 1);
    this.scene.add(light);
    this.roomLights.push(light);
    // 警報灯
    const cone = new THREE.Mesh(new THREE.ConeGeometry(0.35, 0.5, 10), this.mat(0x551018, C.bad, 0));
    cone.position.set(x + 3.5, 4.9, -s / 2 + 0.6);
    cone.rotation.x = Math.PI;
    this.scene.add(cone);
    const alarm = new THREE.PointLight(C.bad, 0, 18, 1.4);
    alarm.position.set(x + 3.5, 4.3, -s / 2 + 1.2);
    this.scene.add(alarm);
    this.alarms.push({ light: alarm, cone });
  }

  private buildWiringRoom(): void {
    const x = ROOM_X[0];
    this.box(9, 3.6, 0.5, 0x2a3a4a, x, 2.4, -ROOM_SIZE / 2 + 0.5);
    this.box(9.4, 0.3, 0.7, C.trim, x, 4.3, -ROOM_SIZE / 2 + 0.55);
    const junction = this.box(1.4, 1.0, 0.6, 0x334455, x, 0.7, -ROOM_SIZE / 2 + 1.0);
    (junction.material as THREE.MeshStandardMaterial).emissive.setHex(C.warn);
    (junction.material as THREE.MeshStandardMaterial).emissiveIntensity = 0.3;
    this.scene.add(this.terminalGroup, this.cableGroup);
  }

  private buildRouteRoom(): void {
    this.scene.add(this.tileGroup);
    const body = new THREE.Mesh(new THREE.CylinderGeometry(0.42, 0.5, 0.8, 10), this.mat(0xd8e6ee));
    body.position.y = 0.5;
    const head = new THREE.Mesh(new THREE.SphereGeometry(0.36, 12, 8), this.mat(0xe8f4fa));
    head.position.y = 1.15;
    const eye = new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.1, 0.1), new THREE.MeshBasicMaterial({ color: C.accent }));
    eye.position.set(0, 1.2, 0.3);
    const lamp = new THREE.PointLight(C.accent, 4, 4, 2);
    lamp.position.y = 1.4;
    this.robot.add(body, head, eye, lamp);
    this.scene.add(this.robot);
    this.robot.position.set(ROOM_X[1], 0, 0);
  }

  private buildAntennaRoom(): void {
    const x = ROOM_X[2];
    this.box(1.2, 2.2, 1.2, C.metal, x + 2.5, 1.1, -1.5);
    const dishMesh = new THREE.Mesh(new THREE.SphereGeometry(2.2, 16, 8, 0, Math.PI * 2, 0, Math.PI / 3.2), this.mat(0xc9d6df));
    dishMesh.rotation.x = Math.PI;
    const feed = new THREE.Mesh(new THREE.CylinderGeometry(0.06, 0.06, 2.1, 6), this.mat(C.metal));
    feed.position.y = -0.9;
    const tip = new THREE.Mesh(new THREE.SphereGeometry(0.18, 10, 8), new THREE.MeshBasicMaterial({ color: C.accent }));
    tip.position.y = -1.95;
    this.dish.add(dishMesh, feed, tip);
    this.dish.position.set(x + 2.5, 3.6, -1.5);
    this.dish.rotation.x = -0.9;
    this.scene.add(this.dish);
    // 信号ランプ 4 つ（操作卓）
    this.box(5.4, 1.1, 1.4, 0x2a3a4a, x - 2.5, 0.55, 2.5);
    for (let i = 0; i < 4; i++) {
      const lamp = new THREE.Mesh(new THREE.SphereGeometry(0.32, 14, 10), this.mat(0x222a33, C.warn, 0));
      lamp.position.set(x - 4.2 + i * 1.15, 1.35, 2.5);
      this.scene.add(lamp);
      this.lampMeshes.push(lamp);
    }
    // 波形表示の枠
    this.box(10.2, 2.4, 0.2, C.dark, x, 3.2, -ROOM_SIZE / 2 + 0.3);
  }

  // ---------------- 状態の反映 ----------------

  update(s: PublicState): void {
    const prev = this.state;
    this.state = s;
    const room = s.phase === "LOBBY" ? -1 : s.stage <= 1 ? 0 : s.stage - 1;
    if (s.phase === "LOBBY" || s.phase === "RESULT") {
      this.camGoal.set(ROOM_X[1], 0, 0);
      this.zoomGoal = 0.5;
    } else {
      this.camGoal.set(ROOM_X[room]!, 0, 0);
      this.zoomGoal = 1.0;
    }
    // 扉: 突破した部屋の扉を開ける
    const cleared = s.phase === "RESULT" ? (s.result?.stagesCleared ?? 0) : s.phase === "STAGE_CLEAR" ? s.stage : Math.max(0, s.stage - 1);
    this.doors.forEach((d, i) => {
      const open = i < cleared && s.phase !== "LOBBY";
      (d.material as THREE.MeshStandardMaterial).emissive.setHex(open ? C.ok : C.bad);
      d.userData.goalY = open ? 6.4 : 2.1;
    });

    const obj = s.publicObjects;
    if (obj?.kind === "wiring") this.syncWiring(obj);
    if (obj?.kind === "route") this.syncRoute(obj);
    if (obj?.kind === "frequency") this.syncFrequency(obj);

    // 警報: 残り 60 秒未満または一時停止中
    const low = s.phase === "STAGE" && s.remainingMs < 60_000;
    this.alarmLevel = low ? 1 : s.paused ? 0.5 : 0;

    // 部屋の照明色: 結果に合わせる
    const tone = s.phase === "RESULT" ? (s.result?.outcome === "escaped" ? C.ok : C.bad) : C.accent;
    this.roomLights.forEach((l) => l.color.setHex(tone));

    if (s.mark && s.mark.seq !== prev?.mark?.seq) this.showMark(s);
  }

  private syncWiring(w: WiringPublic): void {
    const key = w.panelId + w.terminals.map((t) => t.glyph).join("");
    const x = ROOM_X[0];
    if (key !== this.terminalKey) {
      this.terminalKey = key;
      this.terminalGroup.clear();
      this.terminalPos.clear();
      const n = w.terminals.length;
      w.terminals.forEach((t, i) => {
        const px = x - ((n - 1) * 1.7) / 2 + i * 1.7;
        const post = new THREE.Mesh(new THREE.CylinderGeometry(0.32, 0.32, 0.5, 12), this.mat(0x8899aa, C.accent, 0.15));
        post.rotation.x = Math.PI / 2;
        post.position.set(px, 2.2, -ROOM_SIZE / 2 + 0.9);
        post.name = `terminal-${i}`;
        this.terminalGroup.add(post);
        const sprite = glyphSprite(t.glyph);
        sprite.position.set(px, 3.3, -ROOM_SIZE / 2 + 0.85);
        this.terminalGroup.add(sprite);
        this.terminalPos.set(t.glyph, post.position.clone());
      });
      const label = glyphSprite(w.panelId, 0.9, "#8af1ff");
      label.position.set(x - 3.8, 4.0, -ROOM_SIZE / 2 + 0.85);
      label.scale.set(2.2, 1.1, 1);
      this.terminalGroup.add(label);
    }
    // 接続済みの端子からジャンクションへケーブル
    this.cableGroup.clear();
    const junction = new THREE.Vector3(x, 1.0, -ROOM_SIZE / 2 + 1.3);
    for (const t of w.terminals) {
      const post = this.terminalGroup.getObjectByName(`terminal-${t.index}`) as THREE.Mesh | undefined;
      if (!post) continue;
      (post.material as THREE.MeshStandardMaterial).emissive.setHex(t.connectedOrder ? C.ok : C.accent);
      (post.material as THREE.MeshStandardMaterial).emissiveIntensity = t.connectedOrder ? 0.9 : 0.15;
      if (!t.connectedOrder) continue;
      const a = post.position.clone().add(new THREE.Vector3(0, 0, 0.3));
      const mid = a.clone().lerp(junction, 0.5).add(new THREE.Vector3(0, -0.8, 0.8));
      const curve = new THREE.CatmullRomCurve3([a, mid, junction]);
      const tube = new THREE.Mesh(new THREE.TubeGeometry(curve, 20, 0.08, 6), new THREE.MeshStandardMaterial({ color: C.ok, emissive: C.ok, emissiveIntensity: 0.6 }));
      this.cableGroup.add(tube);
    }
  }

  private cellPos(name: string, size: number): THREE.Vector3 {
    const col = name.charCodeAt(0) - 65;
    const row = Number(name.slice(1)) - 1;
    const step = Math.min(2.0, 10 / size);
    const origin = -((size - 1) * step) / 2;
    return new THREE.Vector3(ROOM_X[1] + origin + col * step, 0, origin + row * step);
  }

  private syncRoute(r: RoutePublic): void {
    this.routeSize = r.size;
    const key = `${r.size}|${r.start}|${r.exit}`;
    const step = Math.min(2.0, 10 / r.size);
    if (key !== this.tileKey) {
      this.tileKey = key;
      this.tileGroup.clear();
      this.tiles.clear();
      for (let row = 0; row < r.size; row++) {
        for (let col = 0; col < r.size; col++) {
          const name = `${String.fromCharCode(65 + col)}${row + 1}`;
          const tile = new THREE.Mesh(new THREE.BoxGeometry(step * 0.92, 0.16, step * 0.92), this.mat(0x2a3846, 0x000000, 0));
          tile.position.copy(this.cellPos(name, r.size)).setY(0.09);
          this.tileGroup.add(tile);
          this.tiles.set(name, tile);
          const label = glyphSprite(name, 0.5, "#86a0aa");
          label.position.copy(tile.position).add(new THREE.Vector3(-step * 0.3, 0.2, -step * 0.3));
          label.scale.set(0.6, 0.6, 1);
          this.tileGroup.add(label);
        }
      }
      const beacon = new THREE.Mesh(new THREE.CylinderGeometry(0.1, 0.5, 3, 12, 1, true), new THREE.MeshBasicMaterial({ color: C.ok, transparent: true, opacity: 0.35, side: THREE.DoubleSide }));
      beacon.position.copy(this.cellPos(r.exit, r.size)).setY(1.5);
      this.tileGroup.add(beacon);
      this.robot.position.copy(this.cellPos(r.position, r.size));
    }
    const visited = new Set(r.visited);
    const hazards = new Set(r.revealedHazards);
    for (const [name, tile] of this.tiles) {
      const m = tile.material as THREE.MeshStandardMaterial;
      if (hazards.has(name)) { m.color.setHex(0x5a1820); m.emissive.setHex(C.bad); m.emissiveIntensity = 0.6; }
      else if (name === r.exit) { m.color.setHex(0x1f4a35); m.emissive.setHex(C.ok); m.emissiveIntensity = 0.35; }
      else if (visited.has(name)) { m.color.setHex(0x1c4a4a); m.emissive.setHex(C.accent); m.emissiveIntensity = 0.18; }
      else { m.color.setHex(0x2a3846); m.emissiveIntensity = 0; }
    }
    this.robotGoal.copy(this.cellPos(r.position, r.size));
  }

  private syncFrequency(f: FrequencyPublic): void {
    this.freqValue = f.value;
    f.lamps.forEach((on, i) => {
      const m = this.lampMeshes[i]?.material as THREE.MeshStandardMaterial | undefined;
      if (!m) return;
      m.color.setHex(on ? 0xffd98a : 0x222a33);
      m.emissiveIntensity = on ? 1.4 : 0;
    });
  }

  private showMark(s: PublicState): void {
    const target = s.mark?.target ?? "";
    let pos: THREE.Vector3 | undefined;
    if (s.publicObjects?.kind === "route" && /^[A-H][1-8]$/.test(target)) pos = this.cellPos(target, this.routeSize).setY(0.3);
    if (s.publicObjects?.kind === "wiring") pos = this.terminalPos.get(target)?.clone().setY(2.2);
    if (!pos) pos = this.camGoal.clone().setY(0.3);
    this.markRing.position.copy(pos);
    this.markRing.rotation.x = s.publicObjects?.kind === "wiring" && this.terminalPos.has(target) ? 0 : -Math.PI / 2;
    this.markRing.visible = true;
    this.markUntil = performance.now() + 3000;
  }

  /** 誤操作の火花・成功の光の粒を、今の部屋の装置の位置から出す。 */
  burst(kind: "mistake" | "success"): void {
    const s = this.state;
    let origin = this.camGoal.clone().setY(1.5);
    if (s?.publicObjects?.kind === "wiring") origin = new THREE.Vector3(ROOM_X[0], 2.2, -ROOM_SIZE / 2 + 1.2);
    if (s?.publicObjects?.kind === "route") origin = this.robot.position.clone().setY(0.8);
    if (s?.publicObjects?.kind === "frequency") origin = this.dish.position.clone();
    const color = new THREE.Color(kind === "mistake" ? 0xffa040 : 0x6cffb0);
    const count = this.reducedMotion ? 20 : kind === "mistake" ? 90 : 160;
    const pos = this.particles.geometry.getAttribute("position") as THREE.BufferAttribute;
    const col = this.particles.geometry.getAttribute("color") as THREE.BufferAttribute;
    for (let i = 0; i < count; i++) {
      if (this.particleData.length >= this.MAX_PARTICLES) break;
      const idx = this.particleData.length;
      const speed = kind === "mistake" ? 4 + Math.random() * 5 : 2 + Math.random() * 3;
      const dir = new THREE.Vector3(Math.random() - 0.5, Math.random() * (kind === "mistake" ? 1 : 1.6), Math.random() - 0.5).normalize();
      this.particleData.push({ vel: dir.multiplyScalar(speed), life: 0, max: 0.6 + Math.random() * (kind === "mistake" ? 0.5 : 1.2) });
      pos.setXYZ(idx, origin.x, origin.y, origin.z);
      col.setXYZ(idx, color.r, color.g, color.b);
    }
    pos.needsUpdate = true;
    col.needsUpdate = true;
    this.particles.geometry.setDrawRange(0, this.particleData.length);
  }

  // ---------------- 毎フレーム ----------------

  private frame(): void {
    const dt = Math.min(0.05, this.clock.getDelta());
    const t = this.clock.elapsedTime;
    const s = this.state;

    // カメラ: ロビーではゆっくり横移動、プレイ中は部屋へ寄る
    const drift = s?.phase === "LOBBY" && !this.reducedMotion ? Math.sin(t * 0.12) * 14 : 0;
    this.camTarget.lerp(new THREE.Vector3(this.camGoal.x + drift, 0, 0), 1 - Math.pow(0.02, dt));
    this.camera.zoom += (this.zoomGoal - this.camera.zoom) * (1 - Math.pow(0.05, dt));
    this.camera.position.set(this.camTarget.x + 16, 17, this.camTarget.z + 18);
    this.camera.lookAt(this.camTarget.x, 1.2, this.camTarget.z);
    this.camera.updateProjectionMatrix();

    // 扉
    for (const d of this.doors) {
      const goal = (d.userData.goalY as number | undefined) ?? 2.1;
      d.position.y += (goal - d.position.y) * (1 - Math.pow(0.05, dt));
    }
    // ロボット
    this.robot.position.lerp(this.robotGoal.lengthSq() > 0 ? this.robotGoal : this.robot.position, 1 - Math.pow(0.001, dt));
    this.robot.position.y = this.reducedMotion ? 0 : Math.abs(Math.sin(t * 6)) * 0.05;
    // アンテナと波形（周波数の値に合わせて形が変わる）
    this.freqShown += (this.freqValue - this.freqShown) * (1 - Math.pow(0.01, dt));
    this.dish.rotation.y = (this.freqShown / 99) * Math.PI * 1.2 - 0.6;
    const wavePos = this.wave.geometry.getAttribute("position") as THREE.BufferAttribute;
    const k = 0.6 + this.freqShown / 18;
    for (let i = 0; i < wavePos.count; i++) {
      const x = i * 0.08;
      wavePos.setY(i, Math.sin(x * k + t * (this.reducedMotion ? 0 : 4)) * 0.8 * Math.exp(-((x - 4.8) ** 2) / 18));
    }
    wavePos.needsUpdate = true;
    // 警報灯
    this.alarms.forEach(({ light, cone }) => {
      const on = this.alarmLevel > 0 ? (this.reducedMotion ? 0.6 : 0.5 + 0.5 * Math.sin(t * 8)) * this.alarmLevel : 0;
      light.intensity = on * 30;
      (cone.material as THREE.MeshStandardMaterial).emissiveIntensity = on * 2;
      cone.rotation.y = t * 4;
    });
    // 合図の輪
    if (this.markRing.visible) {
      const left = this.markUntil - performance.now();
      if (left <= 0) this.markRing.visible = false;
      const p = 1 - Math.max(0, left) / 3000;
      this.markRing.scale.setScalar(1 + ((p * 3) % 1) * 1.2);
      (this.markRing.material as THREE.MeshBasicMaterial).opacity = 1 - ((p * 3) % 1);
    }
    this.stepParticles(dt);
    this.renderer.render(this.scene, this.camera);
  }

  private stepParticles(dt: number): void {
    if (this.particleData.length === 0) return;
    const pos = this.particles.geometry.getAttribute("position") as THREE.BufferAttribute;
    const col = this.particles.geometry.getAttribute("color") as THREE.BufferAttribute;
    let w = 0;
    for (let i = 0; i < this.particleData.length; i++) {
      const p = this.particleData[i]!;
      p.life += dt;
      if (p.life >= p.max) continue;
      p.vel.y -= 9 * dt;
      const fade = 1 - p.life / p.max;
      pos.setXYZ(w, pos.getX(i) + p.vel.x * dt, Math.max(0.05, pos.getY(i) + p.vel.y * dt), pos.getZ(i) + p.vel.z * dt);
      col.setXYZ(w, col.getX(i) * (0.98 + 0.02 * fade), col.getY(i) * (0.98 + 0.02 * fade), col.getZ(i) * (0.98 + 0.02 * fade));
      this.particleData[w] = p;
      w++;
    }
    this.particleData.length = w;
    pos.needsUpdate = true;
    col.needsUpdate = true;
    this.particles.geometry.setDrawRange(0, w);
  }
}

/** 記号や文字を描いたスプライト（キャンバステクスチャ）。 */
function glyphSprite(text: string, scale = 1.1, color = "#ffffff"): THREE.Sprite {
  const canvas = document.createElement("canvas");
  canvas.width = 256;
  canvas.height = 256;
  const ctx = canvas.getContext("2d")!;
  ctx.fillStyle = color;
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.font = `700 ${text.length > 2 ? 96 : 170}px "Segoe UI Symbol", "Hiragino Sans", "Noto Sans JP", sans-serif`;
  ctx.shadowColor = "rgba(62,224,208,0.9)";
  ctx.shadowBlur = 18;
  ctx.fillText(text, 128, 136);
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  const sprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: tex, transparent: true, depthWrite: false }));
  sprite.scale.set(scale, scale, 1);
  return sprite;
}
