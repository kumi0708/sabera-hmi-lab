export type GestureKind = "TAP" | "DOUBLE_TAP" | "SWIPE_LEFT" | "SWIPE_RIGHT" | "SWIPE_UP" | "SWIPE_DOWN" | "HOLD";

export interface GestureEvent {
  eventId: string;
  kind: GestureKind;
  confidence: number;
  timestamp: number;
}
