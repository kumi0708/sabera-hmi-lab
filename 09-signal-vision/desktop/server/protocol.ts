export const APP_ID = "signalvision";
export const DEFAULT_PORT = 8710;

export const MSG_FRAME = "signal.frame";
export const MSG_INJECT = "signal.inject";
export const MSG_MODE = "signal.mode";

export type SignalPhase = "RED" | "GREEN" | "TRANSITION" | "UNKNOWN";
export type SourceMode = "SIM" | "REPLAY" | "LIVE_AUTHORIZED";
export type FaultKind = "NONE" | "DELAY" | "DROP" | "REORDER" | "WRONG_ID";

export interface SignalFrame {
  frameId: string;
  intersectionId: string;
  phase: SignalPhase;
  timestampMs: number;
  sourceMode: SourceMode;
}

export interface InjectPayload {
  faultKind: FaultKind;
}
