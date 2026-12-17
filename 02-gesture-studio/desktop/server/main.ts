import { GestureStudioServer } from "./app.js";
const server = new GestureStudioServer();
process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });
await server.start();
console.log("Gesture Studio server started (port 8704)");
