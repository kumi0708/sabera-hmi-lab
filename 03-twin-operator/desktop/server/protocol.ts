export type TwinObjectType = "robot" | "conveyor" | "sensor" | "workpiece";

export interface TwinObject {
  objectId: string;
  type: TwinObjectType;
  label: string;
  position: { x: number; y: number; z: number };
  rotation: { x: number; y: number; z: number };
  status: "idle" | "active" | "error" | "offline";
  metadata?: Record<string, unknown>;
}

export interface TwinSceneSnapshot {
  snapshotId: string;
  timestamp: number;
  objects: TwinObject[];
}
