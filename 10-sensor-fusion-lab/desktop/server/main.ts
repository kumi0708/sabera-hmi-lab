import { SensorFusionServer } from "./app.js";
const server = new SensorFusionServer();
process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });
await server.start();
console.log("Sensor Fusion Lab server started (port 8705)");
