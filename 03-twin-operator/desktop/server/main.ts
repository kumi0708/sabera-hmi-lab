import { TwinOperatorServer } from "./app.js";
const server = new TwinOperatorServer();
process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });
await server.start();
console.log("Twin Operator server started (port 8706)");
