export interface SensorFrame {
  frameId: string;
  timestamp: number;
  accel: { x: number; y: number; z: number };
  gyro: { x: number; y: number; z: number };
  mag?: { x: number; y: number; z: number };
  baro?: number;       // hPa
  fusedOrientation?: { roll: number; pitch: number; yaw: number };
  source: "device" | "simulator";
}
