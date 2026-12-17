import { VjConductorServer } from "./app.js";
const server = new VjConductorServer();
process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });
await server.start();
console.log("VJ Conductor server started (port 8707)");
