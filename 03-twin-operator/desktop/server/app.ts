import { fileURLToPath } from "node:url";
import { BridgeServer } from "@sabera-hmi/communication/server";
import { generateSnapshot } from "./scene.js";

export class TwinOperatorServer {
  readonly bridge: BridgeServer;
  private timer: ReturnType<typeof setInterval> | null = null;
  private readonly clock: () => number;

  constructor(opts: { port?: number; clock?: () => number } = {}) {
    const port = opts.port ?? Number(process.env.TWIN_OPERATOR_PORT ?? 8706);
    this.clock = opts.clock ?? (() => Date.now());
    this.bridge = new BridgeServer({
      pairingRoles: ["viewer"], consoleRoles: ["monitor"],
      staticDir: fileURLToPath(new URL("../dist", import.meta.url)),
      port, appId: "twinoperator", serverName: "Twin Operator",
    });
    this.bridge.setHandlers({
      onMessage: (c, e) => {
        if (c.role === "monitor" || e.type !== "twin.entity") return;
        this.bridge.broadcast(e.type, target => target.role === "monitor" ? e.payload : null);
      },
    });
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
