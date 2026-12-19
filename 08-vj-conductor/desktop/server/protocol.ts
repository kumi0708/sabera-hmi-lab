export type EffectName = "strobe" | "zoom" | "kaleidoscope" | "glitch" | "wave" | "none";

export interface VjCommand {
  commandId: string;
  effect: EffectName;
  intensity: number;    // 0.0–1.0
  speed?: number;
  bpm: number;
  timestamp: number;
}
