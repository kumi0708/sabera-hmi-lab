// 生産セルの等角 3D 表示。サーバーのスナップショット（20Hz）を受け取り、描画側で補間する。
import * as THREE from "three";
import type { EquipmentId, EquipmentState, MachineSnapshot, Mode } from "../server/protocol.ts";
import { approach, BELT_Y, CONVEYOR, EXIT, fitOrtho, GATE_LINE, itemPosition, itemYaw, SAFETY_ZONE, TURNTABLE } from "./geometry.ts";

/** 状態ごとの色（色だけに頼らず、ラベルでも状態名を出す）。 */
export const MODE_COLOR: Record<Mode, number> = {
  IDLE: 0x6b7280,
  ARMED: 0xf5a524,
  RUNNING: 0x22c55e,
  STOPPED: 0x94a3b8,
  FAULT: 0xef4444,
};

interface ItemVis {
  mesh: THREE.Mesh;
  seen: boolean;
}

interface EquipVis {
  lamp: THREE.Mesh;
  lampMat: THREE.MeshStandardMaterial;
  anchor: THREE.Vector3;
  label: HTMLElement;
}

export class CellView {
  private readonly renderer: THREE.WebGLRenderer;
  private readonly scene = new THREE.Scene();
  private readonly camera: THREE.OrthographicCamera;
  private readonly items = new Map<number, ItemVis>();
  private readonly equip = new Map<EquipmentId, EquipVis>();
  private readonly beltStripes: THREE.Mesh[] = [];
  private readonly gateStripes: THREE.Mesh[] = [];
  private turntableTop!: THREE.Mesh;
  private gateScanner!: THREE.Mesh;
  private snapshot: MachineSnapshot | null = null;
  private beltPhase = 0;
  private gatePhase = 0;
  private lastFrame = performance.now();
  private raf = 0;
  private readonly itemGeo = new THREE.BoxGeometry(0.5, 0.42, 0.5);
  private readonly itemMat = {
    fresh: new THREE.MeshStandardMaterial({ color: 0xc8a46a, roughness: 0.8 }),
    pass: new THREE.MeshStandardMaterial({ color: 0x7fc99a, roughness: 0.7 }),
    reject: new THREE.MeshStandardMaterial({ color: 0xe07a6e, roughness: 0.7 }),
  };
  /** 1 フレームの描画時間 ms（性能表示用） */
  frameMs = 0;

  constructor(private readonly host: HTMLElement, private readonly labelLayer: HTMLElement) {
    this.renderer = new THREE.WebGLRenderer({ antialias: true, powerPreference: "high-performance" });
    this.renderer.setPixelRatio(Math.min(2, window.devicePixelRatio));
    this.renderer.shadowMap.enabled = true;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    host.appendChild(this.renderer.domElement);

    this.scene.background = new THREE.Color(0x0e1116);
    this.camera = new THREE.OrthographicCamera(-1, 1, 1, -1, 0.1, 200);
    // 等角に近い斜視（真上から 35°ほど倒し、45°回す）
    this.camera.position.set(-2 + 14, 13, 3.6 + 14);
    this.camera.lookAt(-2, 0, 3.6);

    this.buildWorld();
    new ResizeObserver(() => this.resize()).observe(host);
    this.resize();
  }

  start(): void {
    const loop = () => {
      this.raf = requestAnimationFrame(loop);
      this.frame();
    };
    loop();
  }

  stop(): void {
    cancelAnimationFrame(this.raf);
  }

  update(s: MachineSnapshot): void {
    this.snapshot = s;
  }

  private resize(): void {
    const w = this.host.clientWidth;
    const h = this.host.clientHeight;
    if (w === 0 || h === 0) return;
    this.renderer.setSize(w, h, false);
    // 安全区画と状態灯ラベルの位置がすべて画面に収まるよう、表示範囲をアスペクト比ごとに決める
    this.camera.updateMatrixWorld();
    const toCam = this.camera.matrixWorldInverse;
    const min = { x: Infinity, y: Infinity };
    const max = { x: -Infinity, y: -Infinity };
    const include = (v: THREE.Vector3) => {
      const p = v.clone().applyMatrix4(toCam);
      min.x = Math.min(min.x, p.x);
      min.y = Math.min(min.y, p.y);
      max.x = Math.max(max.x, p.x);
      max.y = Math.max(max.y, p.y);
    };
    for (const x of [SAFETY_ZONE.x0, SAFETY_ZONE.x1]) for (const z of [SAFETY_ZONE.z0, SAFETY_ZONE.z1]) include(new THREE.Vector3(x, 0, z));
    for (const vis of this.equip.values()) include(vis.anchor);
    // ラベルはアンカーの上に約 28px 伸びる。統計表示と凡例の分も余白に含める
    const e = fitOrtho(min, max, w, h, 36, 28);
    Object.assign(this.camera, e);
    this.camera.updateProjectionMatrix();
  }

  private buildWorld(): void {
    const hemi = new THREE.HemisphereLight(0xbfd4ff, 0x1a1d22, 0.9);
    this.scene.add(hemi);
    const sun = new THREE.DirectionalLight(0xffffff, 1.6);
    sun.position.set(6, 14, 8);
    sun.castShadow = true;
    sun.shadow.mapSize.set(2048, 2048);
    Object.assign(sun.shadow.camera, { left: -12, right: 12, top: 12, bottom: -12 });
    this.scene.add(sun);

    // 床と通路線
    const floor = new THREE.Mesh(new THREE.PlaneGeometry(40, 40), new THREE.MeshStandardMaterial({ color: 0x171b21, roughness: 1 }));
    floor.rotation.x = -Math.PI / 2;
    floor.receiveShadow = true;
    this.scene.add(floor);
    const grid = new THREE.GridHelper(40, 40, 0x252b33, 0x1f242b);
    grid.position.y = 0.002;
    this.scene.add(grid);
    // 床の安全区画線（黄色の外周線）
    const zone = new THREE.LineLoop(
      new THREE.BufferGeometry().setFromPoints([
        new THREE.Vector3(SAFETY_ZONE.x0, 0.01, SAFETY_ZONE.z0), new THREE.Vector3(SAFETY_ZONE.x1, 0.01, SAFETY_ZONE.z0),
        new THREE.Vector3(SAFETY_ZONE.x1, 0.01, SAFETY_ZONE.z1), new THREE.Vector3(SAFETY_ZONE.x0, 0.01, SAFETY_ZONE.z1),
      ]),
      new THREE.LineBasicMaterial({ color: 0xb8860b }),
    );
    this.scene.add(zone);

    const frameMat = new THREE.MeshStandardMaterial({ color: 0x3a414c, roughness: 0.6, metalness: 0.4 });
    const beltMat = new THREE.MeshStandardMaterial({ color: 0x22272e, roughness: 0.9 });
    const stripeMat = new THREE.MeshStandardMaterial({ color: 0x404855, roughness: 0.9 });

    // コンベア
    const convLen = CONVEYOR.x1 - CONVEYOR.x0;
    const conv = new THREE.Group();
    const body = new THREE.Mesh(new THREE.BoxGeometry(convLen, 0.3, 1.0), frameMat);
    body.position.set(CONVEYOR.x0 + convLen / 2, BELT_Y - 0.36, 0);
    body.castShadow = body.receiveShadow = true;
    conv.add(body);
    const belt = new THREE.Mesh(new THREE.BoxGeometry(convLen, 0.04, 0.84), beltMat);
    belt.position.set(CONVEYOR.x0 + convLen / 2, BELT_Y - 0.2, 0);
    belt.receiveShadow = true;
    conv.add(belt);
    for (let i = 0; i < 14; i++) {
      const s = new THREE.Mesh(new THREE.BoxGeometry(0.08, 0.045, 0.84), stripeMat);
      s.position.set(0, BELT_Y - 0.195, 0);
      this.beltStripes.push(s);
      conv.add(s);
    }
    for (const x of [CONVEYOR.x0 + 0.3, CONVEYOR.x1 - 0.3]) {
      for (const z of [-0.4, 0.4]) {
        const leg = new THREE.Mesh(new THREE.BoxGeometry(0.12, BELT_Y - 0.5, 0.12), frameMat);
        leg.position.set(x, (BELT_Y - 0.5) / 2, z);
        conv.add(leg);
      }
    }
    this.scene.add(conv);

    // 回転台
    const base = new THREE.Mesh(new THREE.CylinderGeometry(TURNTABLE.radius + 0.1, TURNTABLE.radius + 0.2, BELT_Y - 0.25, 48), frameMat);
    base.position.set(TURNTABLE.cx, (BELT_Y - 0.25) / 2, TURNTABLE.cz);
    base.castShadow = base.receiveShadow = true;
    this.scene.add(base);
    this.turntableTop = new THREE.Mesh(
      new THREE.CylinderGeometry(TURNTABLE.radius, TURNTABLE.radius, 0.06, 48),
      new THREE.MeshStandardMaterial({ color: 0x2a3038, roughness: 0.7, metalness: 0.3 }),
    );
    this.turntableTop.position.set(TURNTABLE.cx, BELT_Y - 0.21, TURNTABLE.cz);
    this.turntableTop.receiveShadow = true;
    // 回っていることが分かるよう放射状の目印
    for (let i = 0; i < 4; i++) {
      const mark = new THREE.Mesh(new THREE.BoxGeometry(TURNTABLE.radius * 1.8, 0.01, 0.06), stripeMat);
      mark.position.y = 0.035;
      mark.rotation.y = (i * Math.PI) / 4;
      this.turntableTop.add(mark);
    }
    this.scene.add(this.turntableTop);

    // 検査ゲートのライン
    const gLen = GATE_LINE.z1 - GATE_LINE.z0;
    const gBody = new THREE.Mesh(new THREE.BoxGeometry(1.0, 0.3, gLen), frameMat);
    gBody.position.set(GATE_LINE.x, BELT_Y - 0.36, GATE_LINE.z0 + gLen / 2);
    gBody.castShadow = gBody.receiveShadow = true;
    this.scene.add(gBody);
    const gBelt = new THREE.Mesh(new THREE.BoxGeometry(0.84, 0.04, gLen), beltMat);
    gBelt.position.set(GATE_LINE.x, BELT_Y - 0.2, GATE_LINE.z0 + gLen / 2);
    this.scene.add(gBelt);
    for (let i = 0; i < 11; i++) {
      const s = new THREE.Mesh(new THREE.BoxGeometry(0.84, 0.045, 0.08), stripeMat);
      s.position.set(GATE_LINE.x, BELT_Y - 0.195, 0);
      this.gateStripes.push(s);
      this.scene.add(s);
    }
    // 門型の検査器
    const archMat = new THREE.MeshStandardMaterial({ color: 0x5b6573, roughness: 0.5, metalness: 0.5 });
    for (const dx of [-0.65, 0.65]) {
      const post = new THREE.Mesh(new THREE.BoxGeometry(0.16, 1.5, 0.3), archMat);
      post.position.set(GATE_LINE.x + dx, 0.75, GATE_LINE.archZ);
      post.castShadow = true;
      this.scene.add(post);
    }
    const beam = new THREE.Mesh(new THREE.BoxGeometry(1.46, 0.2, 0.36), archMat);
    beam.position.set(GATE_LINE.x, 1.55, GATE_LINE.archZ);
    beam.castShadow = true;
    this.scene.add(beam);
    this.gateScanner = new THREE.Mesh(
      new THREE.PlaneGeometry(1.14, 1.0),
      new THREE.MeshBasicMaterial({ color: 0x38bdf8, transparent: true, opacity: 0.12, side: THREE.DoubleSide, depthWrite: false }),
    );
    this.gateScanner.position.set(GATE_LINE.x, 0.95, GATE_LINE.archZ);
    this.scene.add(this.gateScanner);

    // 排出先（合格 / 不合格）
    const bin = (x: number, z: number, color: number) => {
      const m = new THREE.Mesh(new THREE.BoxGeometry(1.3, 0.3, 1.3), new THREE.MeshStandardMaterial({ color, roughness: 0.8 }));
      m.position.set(x, 0.15, z);
      m.receiveShadow = true;
      this.scene.add(m);
    };
    bin(GATE_LINE.x, EXIT.passZ + 0.2, 0x1f3b2c);
    bin(EXIT.rejectX + 0.2, EXIT.rejectZ, 0x3d2020);

    // 状態灯（各設備）
    this.addEquip("conveyor", new THREE.Vector3(CONVEYOR.x0 + 0.4, 0, -0.75));
    this.addEquip("turntable", new THREE.Vector3(TURNTABLE.cx - 1.1, 0, TURNTABLE.cz - 1.1));
    this.addEquip("gate", new THREE.Vector3(GATE_LINE.x + 0.95, 0, GATE_LINE.archZ));
  }

  private addEquip(id: EquipmentId, at: THREE.Vector3): void {
    const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.04, 0.04, 1.6, 8), new THREE.MeshStandardMaterial({ color: 0x4b5563 }));
    pole.position.set(at.x, 0.8, at.z);
    this.scene.add(pole);
    const lampMat = new THREE.MeshStandardMaterial({ color: MODE_COLOR.IDLE, emissive: MODE_COLOR.IDLE, emissiveIntensity: 0.6 });
    const lamp = new THREE.Mesh(new THREE.CylinderGeometry(0.13, 0.13, 0.32, 16), lampMat);
    lamp.position.set(at.x, 1.75, at.z);
    this.scene.add(lamp);
    const label = document.createElement("div");
    label.className = "eq-label";
    this.labelLayer.appendChild(label);
    this.equip.set(id, { lamp, lampMat, anchor: new THREE.Vector3(at.x, 2.05, at.z), label });
  }

  private equipState(id: EquipmentId): EquipmentState | undefined {
    return this.snapshot?.equipment.find((e) => e.equipmentId === id);
  }

  private frame(): void {
    const t0 = performance.now();
    const dt = Math.min(100, t0 - this.lastFrame);
    this.lastFrame = t0;
    const s = this.snapshot;

    const speed = (id: EquipmentId) => {
      const e = this.equipState(id);
      return e && e.mode === "RUNNING" ? e.speedPct / 100 : 0;
    };

    // ベルトと回転台の動き（実際の速度に比例）
    this.beltPhase = (this.beltPhase + dt * 0.0016 * speed("conveyor")) % 1;
    const convLen = CONVEYOR.x1 - CONVEYOR.x0;
    this.beltStripes.forEach((m, i) => {
      const u = (i / this.beltStripes.length + this.beltPhase) % 1;
      m.position.x = CONVEYOR.x0 + 0.05 + u * (convLen - 0.1);
    });
    this.turntableTop.rotation.y -= dt * 0.0019 * speed("turntable");
    this.gatePhase = (this.gatePhase + dt * 0.0016 * speed("gate")) % 1;
    const gLen = GATE_LINE.z1 - GATE_LINE.z0;
    this.gateStripes.forEach((m, i) => {
      const u = (i / this.gateStripes.length + this.gatePhase) % 1;
      m.position.z = GATE_LINE.z0 + 0.05 + u * (gLen - 0.1);
    });
    (this.gateScanner.material as THREE.MeshBasicMaterial).opacity = speed("gate") > 0 ? 0.1 + 0.08 * Math.sin(t0 / 90) : 0.04;

    // 品物（補間）
    for (const v of this.items.values()) v.seen = false;
    for (const it of s?.items ?? []) {
      let v = this.items.get(it.id);
      const target = itemPosition(it.stage, it.progress, it.verdict);
      if (!v) {
        const mesh = new THREE.Mesh(this.itemGeo, this.itemMat.fresh);
        mesh.castShadow = true;
        mesh.position.set(target.x, target.y, target.z);
        this.scene.add(mesh);
        v = { mesh, seen: true };
        this.items.set(it.id, v);
      }
      v.seen = true;
      v.mesh.position.x = approach(v.mesh.position.x, target.x, dt);
      v.mesh.position.y = approach(v.mesh.position.y, target.y, dt);
      v.mesh.position.z = approach(v.mesh.position.z, target.z, dt);
      v.mesh.rotation.y = approach(v.mesh.rotation.y, itemYaw(it.stage, it.progress), dt);
      v.mesh.material = it.verdict === "pass" ? this.itemMat.pass : it.verdict === "reject" ? this.itemMat.reject : this.itemMat.fresh;
    }
    for (const [id, v] of this.items) {
      if (!v.seen) {
        this.scene.remove(v.mesh);
        this.items.delete(id);
      }
    }

    // 状態灯とラベル
    const w = this.host.clientWidth;
    const h = this.host.clientHeight;
    for (const [id, vis] of this.equip) {
      const e = this.equipState(id);
      const mode: Mode = e?.mode ?? "IDLE";
      const col = MODE_COLOR[mode];
      vis.lampMat.color.setHex(col);
      vis.lampMat.emissive.setHex(col);
      // 点滅は補助。状態名は必ずラベルに出す。
      vis.lampMat.emissiveIntensity = mode === "FAULT" ? 0.4 + 0.6 * (Math.sin(t0 / 160) > 0 ? 1 : 0) : mode === "ARMED" ? 0.5 + 0.3 * Math.sin(t0 / 300) : 0.7;
      const p = vis.anchor.clone().project(this.camera);
      vis.label.style.transform = `translate(${((p.x + 1) / 2) * w}px, ${((1 - p.y) / 2) * h}px) translate(-50%, -100%)`;
      const fault = e?.faultCode ? ` ${e.faultCode}` : "";
      const text = e ? `${e.name}  ${mode}${fault}  ${e.speedPct}%` : "—";
      if (vis.label.textContent !== text) vis.label.textContent = text;
      vis.label.dataset.mode = mode;
    }

    this.renderer.render(this.scene, this.camera);
    this.frameMs = performance.now() - t0;
  }
}
