import { GestureStudioServer } from "./app.js";
const server = new GestureStudioServer();
process.on("SIGINT", async () => { await server.stop(); process.exit(0); });
process.on("SIGTERM", async () => { await server.stop(); process.exit(0); });
await server.start();
const uiBase = process.argv.includes("--dev") ? "http://127.0.0.1:5176" : server.bridge.address;
console.log(`PC: ${uiBase}/#token=${server.bridge.consoleToken}`);
console.log(`Android: ${server.bridge.pairingCode.code}（120秒以内・一回限り）`);
