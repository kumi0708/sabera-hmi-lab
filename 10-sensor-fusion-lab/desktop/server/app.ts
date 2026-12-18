import { fileURLToPath } from "node:url";
import { BridgeServer } from "@sabera-hmi/communication/server";
import { generateFrame } from "./simulator.js";

export class SensorFusionServer {
  readonly bridge: BridgeServer;
  private timer: ReturnType<typeof setInterval> | null = null;
  private readonly clock: () => number;

  constructor(opts: { port?: number; clock?: () => number } = {}) {
    const port = opts.port ?? Number(process.env.SENSOR_FUSION_PORT ?? 8705);
    this.clock = opts.clock ?? (() => Date.now());
    this.bridge = new BridgeServer({
      pairingRoles: ["viewer"], consoleRoles: ["monitor"],
      staticDir: fileURLToPath(new URL("../dist", import.meta.url)),
      port, appId: "sensorfusionlab", serverName: "Sensor Fusion Lab",
    });
    this.bridge.setHandlers({
      onMessage: (c, e) => {
        if (c.role === "monitor" || e.type !== "sfl.status") return;
        this.bridge.broadcast(e.type, target => target.role === "monitor" ? e.payload : null);
      },
    });
  }

  async start(): Promise<void> {
    await this.bridge.start();
    this.timer = setInterval(() => {
      const frame = generateFrame(this.clock);
      this.bridge.broadcast("sensor.frame", (_c) => frame);
    }, 50);
  }

  async stop(): Promise<void> {
    if (this.timer) { clearInterval(this.timer); this.timer = null; }
    await this.bridge.stop();
  }
}
