// 投影の描画。シーンを出力解像度のレンダーターゲットに描き、最後に射影変換の逆写像で出力へ貼る（SPEC 4章）。
// 投影ウィンドウと操作パネルのプレビューで同じ処理を使う。
import * as THREE from "three";
import { invert, type Mat3 } from "../server/homography.ts";
import type { Params, PointPx, ProjectionState, Scene } from "../server/protocol.ts";

// 色管理は使わず、値をそのまま出す（明るさは自前のシェーダで掛ける）
THREE.ColorManagement.enabled = false;

const WARP_VERT = /* glsl */ `
varying vec2 vUv;
void main() {
  vUv = uv;
  gl_Position = vec4(position.xy, 0.0, 1.0);
}`;

// 出力の各画素を逆変換で映像の座標へ戻して読む。四角形の外と、裏側（w<=0）は黒
const WARP_FRAG = /* glsl */ `
uniform sampler2D tScene;
uniform mat3 uHinv;
uniform float uBrightness;
uniform float uFade;
varying vec2 vUv;
void main() {
  vec2 outPos = vec2(vUv.x, 1.0 - vUv.y);
  vec3 h = uHinv * vec3(outPos, 1.0);
  if (h.z <= 1e-6) { gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0); return; }
  vec2 src = h.xy / h.z;
  if (src.x < 0.0 || src.x > 1.0 || src.y < 0.0 || src.y > 1.0) { gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0); return; }
  vec3 c = texture2D(tScene, vec2(src.x, 1.0 - src.y)).rgb;
  gl_FragColor = vec4(c * uBrightness * (1.0 - uFade), 1.0);
}`;

export interface RendererOptions {
  /** プレビュー用（レンダーターゲットを小さくする）。 */
  preview: boolean;
  /** 視覚効果を減らす（OS の設定に従う）。 */
  reducedMotion?: boolean;
}

/** 物理演算シーンの粒子。映像の座標系（幅 aspect・高さ 1、y 下向き）で動かす。 */
class Particles {
  readonly points: THREE.Points;
  private readonly geo = new THREE.BufferGeometry();
  private pos = new Float32Array(0);
  private vel = new Float32Array(0);
  private count = 0;
  private readonly material: THREE.PointsMaterial;

  constructor(private aspect: number, private readonly rand = Math.random) {
    this.material = new THREE.PointsMaterial({ size: 10, sizeAttenuation: false, color: 0xffffff });
    this.points = new THREE.Points(this.geo, this.material);
  }

  setCount(n: number): void {
    if (n === this.count) return;
    const pos = new Float32Array(n * 3);
    const vel = new Float32Array(n * 2);
    for (let i = 0; i < n; i++) {
      if (i < this.count) {
        pos.set(this.pos.subarray(i * 3, i * 3 + 3), i * 3);
        vel.set(this.vel.subarray(i * 2, i * 2 + 2), i * 2);
      } else {
        pos[i * 3] = this.rand() * this.aspect;
        pos[i * 3 + 1] = this.rand() * 0.5;
        vel[i * 2] = (this.rand() - 0.5) * 0.4;
        vel[i * 2 + 1] = (this.rand() - 0.5) * 0.4;
      }
    }
    this.pos = pos;
    this.vel = vel;
    this.count = n;
    this.geo.setAttribute("position", new THREE.BufferAttribute(this.pos, 3));
    this.geo.setDrawRange(0, n);
  }

  setLook(hue: number, sizePx: number): void {
    this.material.color.setHSL(hue / 360, 0.75, 0.6);
    this.material.size = sizePx;
  }

  setAspect(a: number): void {
    this.aspect = a;
  }

  /** 画面の高さを 2m とみなして重力 m/s² を加え、壁と床で跳ね返す。 */
  step(dt: number, gravity: number): void {
    const g = gravity / 2;
    const restitution = 0.72;
    // 重力の向きの端を「床」とする（負の重力なら上端）
    const floorY = g >= 0 ? 1 : 0;
    const launch = Math.sqrt(Math.max(0.5, Math.abs(g))) * 0.9;
    for (let i = 0; i < this.count; i++) {
      let vx = this.vel[i * 2]!;
      let vy = this.vel[i * 2 + 1]! + g * dt;
      let x = this.pos[i * 3]! + vx * dt;
      let y = this.pos[i * 3 + 1]! + vy * dt;
      if (x < 0) { x = 0; vx = -vx * restitution; }
      if (x > this.aspect) { x = this.aspect; vx = -vx * restitution; }
      if (y > 1) { y = 1; vy = -vy * restitution; vx *= 0.98; }
      if (y < 0) { y = 0; vy = -vy * restitution; vx *= 0.98; }
      // 床で止まりかけた粒子は噴水のように打ち上げ直す（静止画にしない・ゆっくり循環させる）
      if (Math.abs(y - floorY) < 0.002 && Math.abs(vy) < 0.05 && this.rand() < dt * 0.8) {
        const dir = floorY === 1 ? -1 : 1;
        vy = dir * launch * (0.7 + this.rand() * 0.6);
        vx = (this.rand() - 0.5) * 0.6;
      }
      this.vel[i * 2] = vx;
      this.vel[i * 2 + 1] = vy;
      this.pos[i * 3] = x;
      this.pos[i * 3 + 1] = y;
    }
    const attr = this.geo.getAttribute("position") as THREE.BufferAttribute | undefined;
    if (attr) attr.needsUpdate = true;
  }
}

export class ProjectionRenderer {
  readonly renderer: THREE.WebGLRenderer;
  private target: THREE.WebGLRenderTarget;
  private readonly warpScene = new THREE.Scene();
  private readonly warpCam = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
  private readonly warpMat: THREE.ShaderMaterial;
  private readonly overlayScene = new THREE.Scene();
  private readonly overlayCam = new THREE.OrthographicCamera(0, 1, 0, 1, -1, 1);
  private readonly outline: THREE.LineLoop;
  private readonly marker: THREE.Mesh;

  // 映像側（レンダーターゲットに描くもの）
  private readonly contentScene = new THREE.Scene();
  private readonly contentCam = new THREE.OrthographicCamera(0, 16 / 9, 0, 1, -10, 10);
  private readonly flatTex: THREE.CanvasTexture;
  private readonly flatCanvas = document.createElement("canvas");
  private readonly flatMesh: THREE.Mesh;
  private readonly visualGroup = new THREE.Group();
  private readonly particles: Particles;

  private state: ProjectionState | null = null;
  private flatKey = "";
  private fade = 0;
  private localBlackout = false;
  private lastFrame = performance.now();
  private raf = 0;

  constructor(private readonly canvas: HTMLCanvasElement, private readonly opts: RendererOptions) {
    this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true, powerPreference: "high-performance" });
    this.renderer.outputColorSpace = THREE.LinearSRGBColorSpace;
    this.renderer.setPixelRatio(1);
    this.target = new THREE.WebGLRenderTarget(16, 9, { depthBuffer: true });

    this.warpMat = new THREE.ShaderMaterial({
      vertexShader: WARP_VERT,
      fragmentShader: WARP_FRAG,
      uniforms: {
        tScene: { value: this.target.texture },
        uHinv: { value: new THREE.Matrix3() },
        uBrightness: { value: 0.35 },
        uFade: { value: 0 },
      },
      depthTest: false,
      depthWrite: false,
    });
    this.warpScene.add(new THREE.Mesh(new THREE.PlaneGeometry(2, 2), this.warpMat));

    // 調整中表示: 四角形の輪郭と選択中の頂点（ロック中は出さない）
    this.outline = new THREE.LineLoop(new THREE.BufferGeometry(), new THREE.LineBasicMaterial({ color: 0x5eead4 }));
    this.marker = new THREE.Mesh(new THREE.RingGeometry(0.012, 0.018, 40), new THREE.MeshBasicMaterial({ color: 0xf5a524, side: THREE.DoubleSide }));
    this.overlayScene.add(this.outline, this.marker);

    this.flatTex = new THREE.CanvasTexture(this.flatCanvas);
    this.flatMesh = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshBasicMaterial({ map: this.flatTex, side: THREE.DoubleSide }));
    this.contentScene.add(this.flatMesh, this.visualGroup);
    this.particles = new Particles(16 / 9);
    this.contentScene.add(this.particles.points);
    this.buildVisual();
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

  setState(s: ProjectionState): void {
    const resized = !this.state || this.state.outputWidth !== s.outputWidth || this.state.outputHeight !== s.outputHeight;
    this.state = s;
    if (resized) this.resizeTarget();
    const inv = invert(s.matrix as Mat3);
    if (inv) this.warpMat.uniforms.uHinv!.value.set(...inv);
    this.updateOverlay(s.cornersNorm, s.selectedCorner, !s.locked);
  }

  /** 投影ウィンドウだけの暗転（PC と切断していても効く）。 */
  setLocalBlackout(on: boolean): void {
    this.localBlackout = on;
  }

  get isLocalBlackout(): boolean {
    return this.localBlackout;
  }

  /** 描画先の大きさ（CSS 画素）を合わせる。 */
  resize(width: number, height: number): void {
    this.renderer.setSize(width, height, false);
  }

  private resizeTarget(): void {
    const s = this.state!;
    // プレビューは小さく描く（見た目の確認用）。投影は出力解像度そのまま（上限 3840）
    const scale = this.opts.preview ? Math.min(1, 960 / s.outputWidth) : Math.min(1, 3840 / s.outputWidth);
    this.target.setSize(Math.round(s.outputWidth * scale), Math.round(s.outputHeight * scale));
    const aspect = s.outputWidth / s.outputHeight;
    this.contentCam.right = aspect;
    this.contentCam.updateProjectionMatrix();
    this.flatMesh.scale.set(aspect, 1, 1);
    this.flatMesh.position.set(aspect / 2, 0.5, -5);
    this.flatMesh.rotation.x = Math.PI; // y 下向きのカメラに合わせて裏返す
    this.particles.setAspect(aspect);
    this.flatKey = "";
  }

  private updateOverlay(c: PointPx[], selected: number, show: boolean): void {
    this.outline.visible = show;
    this.marker.visible = show;
    if (!show) return;
    const pts = c.map((p) => new THREE.Vector3(p.x, p.y, 0));
    this.outline.geometry.setFromPoints(pts);
    const sel = c[selected]!;
    this.marker.position.set(sel.x, sel.y, 0);
    // 正規化座標は縦横比が違うので、輪が楕円にならないよう横を縮める
    const st = this.state;
    if (st) this.marker.scale.set(st.outputHeight / st.outputWidth, 1, 1);
  }

  private frame(): void {
    const now = performance.now();
    const dt = Math.min(0.05, (now - this.lastFrame) / 1000);
    this.lastFrame = now;
    const s = this.state;
    const r = this.renderer;
    if (!s) {
      r.setClearColor(0x000000);
      r.clear();
      return;
    }
    // 暗転はフェードで切り替える（強い点滅を避ける。0.4 秒）
    const wantDark = s.blackout || this.localBlackout ? 1 : 0;
    this.fade += Math.sign(wantDark - this.fade) * Math.min(Math.abs(wantDark - this.fade), dt / 0.4);
    this.warpMat.uniforms.uFade!.value = this.fade;
    this.warpMat.uniforms.uBrightness!.value = s.params.brightness;

    this.updateContent(s.scene, s.params, dt, now);
    r.setRenderTarget(this.target);
    r.setClearColor(s.scene === "visual" ? 0x05070a : 0x000000);
    r.clear();
    r.render(this.contentScene, this.contentCam);
    r.setRenderTarget(null);
    r.setClearColor(0x000000);
    r.clear();
    r.render(this.warpScene, this.warpCam);
    if (this.outline.visible && this.fade < 1) {
      r.autoClear = false;
      r.render(this.overlayScene, this.overlayCam);
      r.autoClear = true;
    }
  }

  private updateContent(scene: Scene, p: Params, dt: number, now: number): void {
    const flat = scene === "grid" || scene === "bars";
    this.flatMesh.visible = flat;
    this.visualGroup.visible = scene === "visual";
    this.particles.points.visible = scene === "physics";
    if (flat) {
      const key = `${scene}:${this.target.width}x${this.target.height}:${p.hue}`;
      if (key !== this.flatKey) {
        this.flatKey = key;
        this.drawFlat(scene);
      }
    } else if (scene === "visual") {
      // ゆっくり回るだけ（速い変化・点滅は入れない）
      const speed = this.opts.reducedMotion ? 0.02 : 0.15;
      const t = now / 1000;
      const aspect = this.contentCam.right;
      for (const [j, wv] of this.waves.entries()) {
        const attr = wv.line.geometry.getAttribute("position") as THREE.BufferAttribute;
        const n = attr.count;
        for (let i = 0; i < n; i++) {
          const x = (i / (n - 1)) * aspect;
          const y = wv.base + wv.amp * Math.sin(wv.k * x + t * wv.w * (this.opts.reducedMotion ? 0.2 : 1) + wv.phase) + 0.01 * Math.sin(3.1 * x - t * 0.07 + j);
          attr.setXYZ(i, x, y, -1);
        }
        attr.needsUpdate = true;
        (wv.line.material as THREE.LineBasicMaterial).color.setHSL(((p.hue + j * 6) % 360) / 360, 0.55, 0.5);
      }
      this.visualGroup.children.forEach((m, i) => {
        if (!(m instanceof THREE.Mesh)) return;
        m.rotation.x += dt * speed * (1 + i * 0.1);
        m.rotation.y += dt * speed * 0.7;
        (m.material as THREE.MeshBasicMaterial).color.setHSL(((p.hue + i * 24) % 360) / 360, 0.6, 0.55 + 0.1 * Math.sin(now / 4000 + i));
      });
    } else {
      this.particles.setCount(p.particles);
      this.particles.setLook(p.hue, Math.max(3, Math.round(this.target.height / 120)));
      this.particles.step(this.opts.reducedMotion ? dt * 0.5 : dt, p.gravity);
    }
  }

  private readonly waves: { line: THREE.Line; base: number; amp: number; k: number; w: number; phase: number }[] = [];

  private buildVisual(): void {
    const aspect = 16 / 9;
    // 横に流れる波線（明滅しない・ゆっくり動く）
    for (let j = 0; j < 14; j++) {
      const n = 160;
      const geo = new THREE.BufferGeometry();
      geo.setAttribute("position", new THREE.BufferAttribute(new Float32Array(n * 3), 3));
      const line = new THREE.Line(geo, new THREE.LineBasicMaterial({ transparent: true, opacity: 0.55 }));
      line.renderOrder = -1;
      this.visualGroup.add(line);
      this.waves.push({ line, base: 0.2 + (j / 13) * 0.6, amp: 0.03 + (j % 4) * 0.012, k: 2 + (j % 5) * 0.7, w: 0.15 + (j % 3) * 0.05, phase: j * 0.9 });
    }
    for (let i = 0; i < 9; i++) {
      const mesh = new THREE.Mesh(new THREE.IcosahedronGeometry(0.06 + (i % 3) * 0.025, i % 2), new THREE.MeshBasicMaterial({ wireframe: true, transparent: true, opacity: 0.85 }));
      mesh.position.set(((i % 3) + 0.5) * (aspect / 3), (Math.floor(i / 3) + 0.5) / 3, 0);
      this.visualGroup.add(mesh);
    }
  }

  /** テスト格子と色バー（2D キャンバスで描いて貼る）。 */
  private drawFlat(scene: Scene): void {
    const w = this.target.width;
    const h = this.target.height;
    const c = this.flatCanvas;
    c.width = w;
    c.height = h;
    const g = c.getContext("2d")!;
    g.fillStyle = "#000";
    g.fillRect(0, 0, w, h);
    if (scene === "bars") {
      const bars = ["#c0c0c0", "#c0c000", "#00c0c0", "#00c000", "#c000c0", "#c00000", "#0000c0"];
      bars.forEach((col, i) => {
        g.fillStyle = col;
        g.fillRect(Math.floor((i * w) / bars.length), 0, Math.ceil(w / bars.length), h * 0.75);
      });
      for (let i = 0; i < 8; i++) {
        const v = Math.round((i / 7) * 255);
        g.fillStyle = `rgb(${v},${v},${v})`;
        g.fillRect(Math.floor((i * w) / 8), h * 0.75, Math.ceil(w / 8), h * 0.25);
      }
    } else {
      const lw = Math.max(1, Math.round(h / 540));
      for (let i = 0; i <= 16; i++) {
        const major = i % 4 === 0;
        g.strokeStyle = major ? "#ffffff" : "#6b7280";
        g.lineWidth = major ? lw * 2 : lw;
        const x = Math.min(w - lw, Math.round((i * w) / 16));
        const y = Math.min(h - lw, Math.round((i * h) / 16));
        g.beginPath(); g.moveTo(x + 0.5, 0); g.lineTo(x + 0.5, h); g.stroke();
        g.beginPath(); g.moveTo(0, y + 0.5); g.lineTo(w, y + 0.5); g.stroke();
      }
      g.strokeStyle = "#5eead4";
      g.lineWidth = lw * 2;
      g.beginPath(); g.arc(w / 2, h / 2, h * 0.3, 0, Math.PI * 2); g.stroke();
      g.beginPath(); g.moveTo(w / 2 - h * 0.05, h / 2); g.lineTo(w / 2 + h * 0.05, h / 2); g.moveTo(w / 2, h / 2 - h * 0.05); g.lineTo(w / 2, h / 2 + h * 0.05); g.stroke();
      g.fillStyle = "#f5a524";
      g.font = `bold ${Math.round(h / 14)}px system-ui, sans-serif`;
      const pad = h / 30;
      g.textBaseline = "top"; g.textAlign = "left"; g.fillText("1", pad, pad);
      g.textAlign = "right"; g.fillText("2", w - pad, pad);
      g.textBaseline = "bottom"; g.fillText("3", w - pad, h - pad);
      g.textAlign = "left"; g.fillText("4", pad, h - pad);
    }
    this.flatTex.needsUpdate = true;
  }
}
