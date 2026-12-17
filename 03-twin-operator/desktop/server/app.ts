import { BridgeServer } from "@sabera-hmi/communication/server";
import { generateSnapshot } from "./scene.js";

export class TwinOperatorServer {
  private bridge: BridgeServer;
  private timer: ReturnType<typeof setInterval> | null = null;
  private readonly clock: () => number;

  constructor(opts: { port?: number; clock?: () => number } = {}) {
    const port = opts.port ?? Number(process.env.TWIN_OPERATOR_PORT ?? 8706);
    this.clock = opts.clock ?? (() => Date.now());
    this.bridge = new BridgeServer({ port, appId: "twin-operator", serverName: "Twin Operator" });
  }

  async start(): Promise<void> {
    await this.bridge.start();
    this.timer = setInterval(() => {
      const snap = generateSnapshot(this.clock);
      this.bridge.broadcast("twin.snapshot", (_c) => snap);
    }, 100);
  }

  async stop(): Promise<void> {
    if (this.timer) { clearInterval(this.timer); this.timer = null; }
    await this.bridge.stop();
  }
}
