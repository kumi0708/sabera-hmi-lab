import type { TwinObject, TwinSceneSnapshot } from "./protocol.js";

let snapshotCount = 0;

const BASE_OBJECTS: TwinObject[] = [
  { objectId: "robot-1", type: "robot",    label: "Robot A", position: { x: -2, y: 0.5, z: 0 }, rotation: { x: 0, y: 0, z: 0 }, status: "active" },
  { objectId: "robot-2", type: "robot",    label: "Robot B", position: { x:  2, y: 0.5, z: 0 }, rotation: { x: 0, y: 0, z: 0 }, status: "idle" },
  { objectId: "conv-1",  type: "conveyor", label: "Conveyor", position: { x: 0, y: 0.1, z: 0 }, rotation: { x: 0, y: 0, z: 0 }, status: "active" },
  { objectId: "sens-1",  type: "sensor",   label: "Sensor 1", position: { x: -4, y: 1, z: 2 }, rotation: { x: 0, y: 0, z: 0 }, status: "active" },
];

export function generateSnapshot(clock: () => number = () => Date.now()): TwinSceneSnapshot {
  snapshotCount++;
  const t = clock();
  const angle = (t / 3000) * Math.PI * 2;
  const objects: TwinObject[] = BASE_OBJECTS.map(o => {
    if (o.objectId === "robot-1") {
      return { ...o, rotation: { x: 0, y: angle, z: 0 } };
    }
    if (o.objectId === "robot-2") {
      return { ...o, position: { ...o.position, z: Math.sin(angle) * 0.5 } };
    }
    return o;
  });
  return { snapshotId: `snap-${snapshotCount}`, timestamp: t, objects };
}
