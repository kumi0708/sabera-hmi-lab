import { BridgeServer } from "@sabera-hmi/communication/server";
import type { VjCommand, EffectName } from "./protocol.js";

export class VjConductorServer {
  private bridge: BridgeServer;
  private commandCounter = 0;
  private currentEffect: EffectName = "none";
  private bpm = 120;

  constructor(opts: { port?: number } = {}) {
    const port = opts.port ?? Number(process.env.VJ_CONDUCTOR_PORT ?? 8707);
    this.bridge = new BridgeServer({
      port, appId: "vj-conductor", serverName: "VJ Conductor",
      onMessage: (_c, e) => {
        if (e.type === "vj.command") this.bridge.broadcast("vj.command", (_x) => e.payload as object);
      },
    });
  }

  async start(): Promise<void> { await this.bridge.start(); }
  async stop(): Promise<void> { await this.bridge.stop(); }

  sendCommand(effect: EffectName, intensity: number, bpm?: number): void {
    this.commandCounter++;
    this.currentEffect = effect;
    if (bpm !== undefined) this.bpm = bpm;
    const cmd: VjCommand = { commandId: `cmd-${this.commandCounter}`, effect, intensity, bpm: this.bpm, timestamp: Date.now() };
    this.bridge.broadcast("vj.command", (_c) => cmd);
  }
}
