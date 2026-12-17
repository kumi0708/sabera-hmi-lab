import { AgentCommanderServer } from "./app.js";

const server = new AgentCommanderServer();

process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });

await server.start();
console.log("Agent Commander server started (port 8708)");
