import { UrbanExplorerServer } from "./app.js";
const server = new UrbanExplorerServer();
process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });
await server.start();
console.log("Urban Explorer server started (port 8709)");
