import { BridgeServer } from "@sabera-hmi/communication/server";

export class GestureStudioServer {
  private bridge: BridgeServer;
  constructor(opts: { port?: number } = {}) {
    const port = opts.port ?? Number(process.env.GESTURE_STUDIO_PORT ?? 8704);
    this.bridge = new BridgeServer({ port, appId: "gesture-studio", serverName: "Gesture Studio" });
  }
  async start(): Promise<void> { await this.bridge.start(); }
  async stop(): Promise<void> { await this.bridge.stop(); }
}
