import { fileURLToPath } from "node:url";
import { SignalVisionServer } from "./app.ts";

const dev = process.argv.includes("--dev");
const port = Number(process.env.SIGNAL_VISION_PORT ?? 8710);
const staticDir = dev ? undefined : fileURLToPath(new URL("../dist", import.meta.url));

const server = new SignalVisionServer({ port, ...(staticDir ? { staticDir } : {}) });
await server.start();

console.log("");
console.log("==== SABERA Signal Vision — 信号データ研究用 HMI（研究目的のみ）====");
console.log("警告: 本システムは研究用です。公道横断・運転への使用を禁止します。");
console.log(`待ち受け: ${server.bridge.address}（ループバックのみ）`);
const uiBase = dev ? `http://127.0.0.1:5180/` : `${server.bridge.address}/`;
console.log(`モニター画面: ${uiBase}#token=${server.bridge.consoleToken}`);
console.log(`Android 接続: adb reverse tcp:${port} tcp:${port} 後、アプリでペアリングコード入力`);
console.log(`ペアリングコード: ${server.bridge.pairingCode.code}（120 秒有効・一回限り）`);

const shutdown = async () => { await server.stop(); process.exit(0); };
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
