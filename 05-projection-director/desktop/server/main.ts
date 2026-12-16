// 起動: npm run dev（開発: Vite + サーバー）/ npm start（ビルド済み UI をサーバーが配信）
import { fileURLToPath } from "node:url";
import { ProjectionServer } from "./app.ts";
import { DEFAULT_PORT } from "./protocol.ts";

const dev = process.argv.includes("--dev");
const port = Number(process.env.PROJECTION_DIRECTOR_PORT ?? DEFAULT_PORT);
const staticDir = dev ? undefined : fileURLToPath(new URL("../dist", import.meta.url));
// プリセットはこのフォルダの data/ に保存する（Git には含めない）
const presetFile = process.env.PROJECTION_DIRECTOR_PRESETS ?? fileURLToPath(new URL("../data/presets.json", import.meta.url));

const server = new ProjectionServer({ port, presetFile, ...(staticDir ? { staticDir } : {}) });
await server.start();

const uiBase = dev ? "http://127.0.0.1:5175/" : `${server.bridge.address}/`;
console.log("");
console.log("==== SABERA Projection Director — 投影調整（PC が唯一の権威）====");
console.log(`待ち受け: ${server.bridge.address}（ループバックのみ）`);
console.log(`操作パネル: ${uiBase}#token=${server.bridge.consoleToken}`);
console.log("投影ウィンドウ: 操作パネルの「投影ウィンドウを開く」から開き、投影機の画面へ移して全画面（F キー）にする");
console.log(`スマホ接続: USB 接続して  adb reverse tcp:${port} tcp:${port}  を実行し、アプリでペアリングコードを入力`);
console.log(`ペアリングコード: ${server.bridge.pairingCode.code}（120 秒有効・一回限り。操作パネルにも表示）`);
console.log(`プリセットの保存先: ${presetFile}`);

const shutdown = async () => {
  await server.stop();
  process.exit(0);
};
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
