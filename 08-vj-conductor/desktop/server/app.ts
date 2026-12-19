import { fileURLToPath } from "node:url";
import { BridgeServer } from "@sabera-hmi/communication/server";
import type { VjCommand, EffectName } from "./protocol.js";

export class VjConductorServer {
  readonly bridge: BridgeServer;
  private commandCounter = 0;
  private currentEffect: EffectName = "none";
  private bpm = 120;

  constructor(opts: { port?: number } = {}) {
    const port = opts.port ?? Number(process.env.VJ_CONDUCTOR_PORT ?? 8707);
    this.bridge = new BridgeServer({
      pairingRoles: ["controller"], consoleRoles: ["operator"],
      staticDir: fileURLToPath(new URL("../dist", import.meta.url)),
      port, appId: "vjconductor", serverName: "VJ Conductor",
    });
    this.bridge.setHandlers({
      onMessage: (c, e) => {
        const { effect, intensity, bpm, scene, speed } = e.payload;
        if (e.type === "vj.command" && c.role === "operator" &&
            typeof effect === "string" && ["zoom", "wave", "none", "glitch", "kaleidoscope", "strobe"].includes(effect) &&
            typeof intensity === "number" && intensity >= 0 && intensity <= 1) {
          this.sendCommand(effect as EffectName, intensity, typeof bpm === "number" ? bpm : undefined);
        }
        if (c.role === "controller" && e.type === "vj.control" && typeof scene === "string" &&
            typeof intensity === "number" && intensity >= 0 && intensity <= 1) {
          const effects: Record<string, EffectName> = { particles: "kaleidoscope", ripple: "wave", tunnel: "zoom", fluid: "wave", dot_grid: "zoom" };
          const mapped = effects[scene];
          if (Object.hasOwn(effects, scene) && mapped) this.sendCommand(mapped, intensity, typeof bpm === "number" ? bpm : undefined,
            typeof speed === "number" && speed >= 0 && speed <= 1 ? speed : 0.5);
        }
      },
    });
  }

  async start(): Promise<void> { await this.bridge.start(); }
  async stop(): Promise<void> { await this.bridge.stop(); }

  sendCommand(effect: EffectName, intensity: number, bpm?: number, speed = 0.5): void {
    this.commandCounter++;
    this.currentEffect = effect;
    if (bpm !== undefined) this.bpm = bpm;
    const cmd: VjCommand = { commandId: `cmd-${this.commandCounter}`, effect, intensity, speed, bpm: this.bpm, timestamp: Date.now() };
    this.bridge.broadcast("vj.command", (_c) => cmd);
  }
}
