// 起動: npm start（ビルド済み UI をサーバーが配信）/ npm run dev（開発: Vite + サーバー）
// npm run solo: 1 人で UI を確かめる開発モード（ブラウザに Decoder 画面も出す。秘密が PC に表示される）
import { fileURLToPath } from "node:url";
import { HiddenWorldServer } from "./app.ts";

const dev = process.argv.includes("--dev");
const solo = process.argv.includes("--solo");
const port = Number(process.env.HIDDEN_WORLD_PORT ?? 8702);
const staticDir = dev ? undefined : fileURLToPath(new URL("../dist", import.meta.url));

const server = new HiddenWorldServer({ port, solo, ...(staticDir ? { staticDir } : {}) });
await server.start();

const uiBase = dev ? `http://127.0.0.1:5174/` : `${server.bridge.address}/`;
console.log("");
console.log("==== SABERA Hidden World — 故障した研究施設からの脱出（PC が唯一の権威）====");
console.log(`待ち受け: ${server.bridge.address}（ループバックのみ）`);
console.log(`Operator 画面: ${uiBase}#token=${server.bridge.consoleToken}`);
console.log(`Decoder（スマホ）: USB 接続して  adb reverse tcp:${port} tcp:${port}  を実行し、アプリでペアリングコードを入力`);
console.log(`ペアリングコード: ${server.bridge.pairingCode.code}（120 秒有効・一回限り。Operator 画面にも表示）`);
if (solo) {
  console.log("");
  console.log("【開発モード】ブラウザの Decoder 画面を許可しています。秘密情報が PC に表示されるため、本編のプレイには使わないでください。");
  console.log(`Decoder 画面（開発用）: ${uiBase}decoder.html#token=${server.bridge.consoleToken}`);
}

const shutdown = async () => {
  await server.stop();
  process.exit(0);
};
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
