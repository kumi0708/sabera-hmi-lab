import { BridgeServer } from "@sabera-hmi/communication/server";
import { generateFrame } from "./simulator.js";

export class SensorFusionServer {
  private bridge: BridgeServer;
  private timer: ReturnType<typeof setInterval> | null = null;
  private readonly clock: () => number;

  constructor(opts: { port?: number; clock?: () => number } = {}) {
    const port = opts.port ?? Number(process.env.SENSOR_FUSION_PORT ?? 8705);
    this.clock = opts.clock ?? (() => Date.now());
    this.bridge = new BridgeServer({ port, appId: "sensor-fusion-lab", serverName: "Sensor Fusion Lab" });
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
