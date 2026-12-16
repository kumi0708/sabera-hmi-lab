// 効果音（すべて WebAudio で合成したオリジナル。音源ファイルを使わないため第三者素材の許諾は不要）。
// ブラウザの自動再生制限のため、最初のクリック・キー操作で AudioContext を作る。

export type Sfx = "click" | "correct" | "mistake" | "stageClear" | "escaped" | "timeout" | "mark" | "tick" | "start" | "pause";

const STORE_KEY = "hiddenworld.audio";

export class SoundBoard {
  private ctx: AudioContext | null = null;
  private master: GainNode | null = null;
  volume = 0.6;
  muted = false;

  constructor() {
    try {
      const saved = JSON.parse(localStorage.getItem(STORE_KEY) ?? "{}") as { volume?: number; muted?: boolean };
      if (typeof saved.volume === "number") this.volume = Math.min(1, Math.max(0, saved.volume));
      if (typeof saved.muted === "boolean") this.muted = saved.muted;
    } catch {
      /* 保存値が壊れていたら既定値 */
    }
    const unlock = () => this.ensure();
    window.addEventListener("pointerdown", unlock, { once: true });
    window.addEventListener("keydown", unlock, { once: true });
  }

  setVolume(v: number): void {
    this.volume = Math.min(1, Math.max(0, v));
    this.apply();
  }

  setMuted(m: boolean): void {
    this.muted = m;
    this.apply();
  }

  private apply(): void {
    if (this.master && this.ctx) this.master.gain.setTargetAtTime(this.muted ? 0 : this.volume, this.ctx.currentTime, 0.02);
    localStorage.setItem(STORE_KEY, JSON.stringify({ volume: this.volume, muted: this.muted }));
  }

  private ensure(): AudioContext | null {
    if (this.ctx) return this.ctx;
    try {
      this.ctx = new AudioContext();
      this.master = this.ctx.createGain();
      this.master.gain.value = this.muted ? 0 : this.volume;
      this.master.connect(this.ctx.destination);
    } catch {
      this.ctx = null;
    }
    return this.ctx;
  }

  play(name: Sfx): void {
    const ctx = this.ensure();
    if (!ctx || !this.master || this.muted) return;
    if (ctx.state === "suspended") void ctx.resume();
    const t = ctx.currentTime + 0.01;
    switch (name) {
      case "click":
        this.tone(1400, t, 0.04, "square", 0.08);
        break;
      case "correct":
        this.tone(660, t, 0.08, "triangle", 0.25);
        this.tone(990, t + 0.07, 0.12, "triangle", 0.25);
        break;
      case "mistake":
        this.tone(140, t, 0.32, "sawtooth", 0.3, 90);
        this.noise(t, 0.18, 0.18);
        break;
      case "stageClear":
        [523, 659, 784, 1047].forEach((f, i) => this.tone(f, t + i * 0.09, 0.22, "triangle", 0.22));
        break;
      case "escaped":
        [392, 523, 659, 784, 1047, 1319].forEach((f, i) => this.tone(f, t + i * 0.11, 0.4, "triangle", 0.2));
        break;
      case "timeout":
        [440, 370, 311, 220].forEach((f, i) => this.tone(f, t + i * 0.22, 0.4, "sawtooth", 0.18));
        break;
      case "mark":
        this.tone(1760, t, 0.08, "sine", 0.22);
        this.tone(1760, t + 0.14, 0.08, "sine", 0.22);
        break;
      case "tick":
        this.tone(880, t, 0.05, "square", 0.07);
        break;
      case "start":
        this.tone(220, t, 0.5, "sawtooth", 0.12, 880);
        break;
      case "pause":
        this.tone(520, t, 0.15, "sine", 0.18, 260);
        break;
    }
  }

  /** 周波数 f（終点 f2 へ滑らせる）の短い音。 */
  private tone(f: number, at: number, dur: number, type: OscillatorType, gain: number, f2?: number): void {
    const ctx = this.ctx!;
    const osc = ctx.createOscillator();
    const g = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(f, at);
    if (f2) osc.frequency.exponentialRampToValueAtTime(f2, at + dur);
    g.gain.setValueAtTime(0.0001, at);
    g.gain.exponentialRampToValueAtTime(gain, at + 0.01);
    g.gain.exponentialRampToValueAtTime(0.0001, at + dur);
    osc.connect(g).connect(this.master!);
    osc.start(at);
    osc.stop(at + dur + 0.02);
  }

  private noise(at: number, dur: number, gain: number): void {
    const ctx = this.ctx!;
    const len = Math.floor(ctx.sampleRate * dur);
    const buf = ctx.createBuffer(1, len, ctx.sampleRate);
    const data = buf.getChannelData(0);
    for (let i = 0; i < len; i++) data[i] = (Math.random() * 2 - 1) * (1 - i / len);
    const src = ctx.createBufferSource();
    const g = ctx.createGain();
    g.gain.value = gain;
    src.buffer = buf;
    src.connect(g).connect(this.master!);
    src.start(at);
  }
}
