import { fileURLToPath } from "node:url";
import { BridgeServer } from "@sabera-hmi/communication/server";

export class GestureStudioServer {
  readonly bridge: BridgeServer;
  constructor(opts: { port?: number } = {}) {
    const port = opts.port ?? Number(process.env.GESTURE_STUDIO_PORT ?? 8704);
    this.bridge = new BridgeServer({
      pairingRoles: ["trainer"], consoleRoles: ["monitor"],
      staticDir: fileURLToPath(new URL("../dist", import.meta.url)),
      port, appId: "gesturestudio", serverName: "Gesture Studio",
    });
    this.bridge.setHandlers({ onMessage: (c, e) => {
      if (c.role !== "trainer" || !["gesture.detected", "gesture.event"].includes(e.type)) return;
      const { gestureId, score, kind, confidence } = e.payload;
      this.bridge.broadcast("gesture.event", peer => peer.role === "monitor" ? {
        eventId: e.id, kind: gestureId ?? kind, confidence: score ?? confidence, timestamp: Date.now(),
      } : null);
    } });
  }
  async start(): Promise<void> { await this.bridge.start(); }
  async stop(): Promise<void> { await this.bridge.stop(); }
}
