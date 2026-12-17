import type { SensorFrame } from "./protocol.js";

let frameCount = 0;

export function generateFrame(clock: () => number = () => Date.now()): SensorFrame {
  frameCount++;
  const t = clock();
  const angle = (t / 2000) * Math.PI * 2;
  return {
    frameId: `frame-${frameCount}`,
    timestamp: t,
    accel: {
      x: Math.sin(angle) * 0.5,
      y: Math.cos(angle) * 0.3,
      z: 9.8 + Math.sin(angle * 2) * 0.1,
    },
    gyro: {
      x: Math.cos(angle) * 0.05,
      y: Math.sin(angle * 1.5) * 0.03,
      z: 0.01,
    },
    mag: { x: 25 + Math.sin(angle) * 2, y: -15, z: -40 },
    baro: 1013.25 + Math.sin(angle * 0.1) * 0.5,
    fusedOrientation: {
      roll: Math.sin(angle) * 15,
      pitch: Math.cos(angle * 0.7) * 10,
      yaw: (angle * 180 / Math.PI) % 360,
    },
    source: "simulator",
  };
}
