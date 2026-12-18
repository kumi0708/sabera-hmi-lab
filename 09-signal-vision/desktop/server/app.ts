// Signal Vision サーバー: 研究用信号シミュレーターとブリッジを結ぶ。
// 安全上の理由から、実交通制御システムとは一切連携しない。
import { BridgeServer } from "@sabera-hmi/communication/server";
import { IntersectionSimulator } from "./simulator.ts";
import { APP_ID, DEFAULT_PORT, MSG_FRAME, MSG_INJECT, MSG_MODE, type FaultKind } from "./protocol.ts";

const ROLE_RESEARCHER = "researcher";
const ROLE_MONITOR = "monitor";

export interface SignalVisionServerOptions {
  port?: number;
  staticDir?: string;
  clock?: () => number;
  log?: (line: string) => void;
  /** テスト用: 自動 tick を無効にする */
  manualTick?: boolean;
}

export class SignalVisionServer {
  readonly bridge: BridgeServer;
  private sims: IntersectionSimulator[];
  private tickInterval?: ReturnType<typeof setInterval>;
  private readonly delayed = new Set<ReturnType<typeof setTimeout>>();
  private activeFault: FaultKind = "NONE";
  private readonly clock: () => number;
  private readonly log: (line: string) => void;

  constructor(opts: SignalVisionServerOptions = {}) {
    this.clock = opts.clock ?? (() => Date.now());
    this.log = opts.log ?? ((l) => console.log(l));

    this.bridge = new BridgeServer({
      appId: APP_ID,
      serverName: "Signal Vision Research Server",
      port: opts.port ?? DEFAULT_PORT,
      pairingRoles: [ROLE_RESEARCHER],
      consoleRoles: [ROLE_MONITOR],
      exclusiveRoles: [ROLE_RESEARCHER],
      clock: this.clock,
      log: this.log,
      ...(opts.staticDir ? { staticDir: opts.staticDir } : {}),
    });
    this.bridge.setHandlers({
      onReady: c => this.bridge.send(c, MSG_MODE, { activeFault: this.activeFault }),
      onMessage: (_c, e) => {
        if (e.type === MSG_INJECT) {
          const fault = (e.payload as { faultKind?: FaultKind }).faultKind;
          if (fault && ["NONE", "DELAY", "DROP", "REORDER", "WRONG_ID"].includes(fault)) {
            this.activeFault = fault;
            this.log(`フォルト注入: ${fault}`);
            this.broadcastMode();
          }
        }
      },
    });

    // 3交差点のシミュレーターを初期化（位相をずらす）
    this.sims = [
      new IntersectionSimulator("intersection_A", this.clock, 0),
      new IntersectionSimulator("intersection_B", this.clock, 15_000),
      new IntersectionSimulator("intersection_C", this.clock, 30_000),
    ];

    if (!opts.manualTick) {
      this.tickInterval = setInterval(() => this.tick(1_000), 1_000);
    }
  }

  tick(deltaMs: number) {
    for (const sim of this.sims) {
      let frame = sim.tick(deltaMs);
      if (this.activeFault === "DROP") continue;
      if (this.activeFault === "WRONG_ID") {
        frame = { ...frame, intersectionId: `FAULT_${frame.intersectionId}` };
      }
      if (this.activeFault === "DELAY" || (this.activeFault === "REORDER" && Number(frame.frameId.split("_").at(-1)) % 2 === 1)) {
        const timer = setTimeout(() => {
          this.delayed.delete(timer);
          this.broadcastFrame(frame);
        }, this.activeFault === "DELAY" ? 2_000 : 1_500);
        this.delayed.add(timer);
        continue;
      }
      this.broadcastFrame(frame);
    }
  }

  private broadcastFrame(frame: ReturnType<IntersectionSimulator["tick"]>) {
    this.bridge.broadcast(MSG_FRAME, (_c) => frame);
  }

  private broadcastMode() {
    this.bridge.broadcast(MSG_MODE, (_c) => ({ activeFault: this.activeFault }));
  }

  async start() { await this.bridge.start(); }

  async stop() {
    if (this.tickInterval) clearInterval(this.tickInterval);
    for (const timer of this.delayed) clearTimeout(timer);
    this.delayed.clear();
    await this.bridge.stop();
  }

  get intersections() {
    return this.sims.map((s) => ({ id: s.intersectionId, phase: s.currentPhase() }));
  }
}
