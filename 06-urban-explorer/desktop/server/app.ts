import { fileURLToPath } from "node:url";
import { BridgeServer } from "@sabera-hmi/communication/server";
import { DEMO_POIS, type PoiItem } from "./poi-data.js";

export interface UeServerOptions { port?: number; }

export class UrbanExplorerServer {
  readonly bridge: BridgeServer;

  constructor(opts: UeServerOptions = {}) {
    const port = opts.port ?? Number(process.env.URBAN_EXPLORER_PORT ?? 8709);
    this.bridge = new BridgeServer({
      pairingRoles: ["explorer"], consoleRoles: ["console"],
      staticDir: fileURLToPath(new URL("../dist", import.meta.url)),
      port,
      appId: "urbanexplorer",
      serverName: "Urban Explorer POI Server",
    });
    this.bridge.setHandlers({
      onReady: c => this.bridge.send(c, "poi.list", { pois: this.pois }),
      onMessage: (c, e) => {
        if (c.role === "console" || e.type !== "urban.selection") return;
        this.bridge.broadcast(e.type, target => target.role === "console" ? e.payload : null);
      },
    });
  }

  private pois = DEMO_POIS;

  async start(): Promise<void> {
    await this.bridge.start();
  }

  async stop(): Promise<void> { await this.bridge.stop(); }

  updatePois(pois: PoiItem[]): void {
    this.pois = pois;
    this.bridge.broadcast("poi.list", (_c) => ({ pois }));
  }
}
