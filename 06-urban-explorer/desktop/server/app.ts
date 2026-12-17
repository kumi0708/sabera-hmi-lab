import { BridgeServer } from "@sabera-hmi/communication/server";
import { DEMO_POIS, type PoiItem } from "./poi-data.js";

export interface UeServerOptions { port?: number; }

export class UrbanExplorerServer {
  private bridge: BridgeServer;

  constructor(opts: UeServerOptions = {}) {
    const port = opts.port ?? Number(process.env.URBAN_EXPLORER_PORT ?? 8709);
    this.bridge = new BridgeServer({
      port,
      appId: "urban-explorer",
      serverName: "Urban Explorer POI Server",
      onMessage: (_c, _e) => { /* クライアントからのメッセージは現状無視 */ },
    });
  }

  async start(): Promise<void> {
    await this.bridge.start();
    // 全クライアントへPOI一覧を配信（起動時）
    setImmediate(() => {
      this.bridge.broadcast("poi.list", (_c) => ({ pois: DEMO_POIS }));
    });
  }

  async stop(): Promise<void> { await this.bridge.stop(); }

  updatePois(pois: PoiItem[]): void {
    this.bridge.broadcast("poi.list", (_c) => ({ pois }));
  }
}
