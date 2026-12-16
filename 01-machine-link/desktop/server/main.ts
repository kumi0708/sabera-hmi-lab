// 起動: npm run dev（開発: Vite + サーバー）/ npm start（ビルド済み UI をサーバーが配信）
import { fileURLToPath } from "node:url";
import { MachineLinkServer } from "./app.ts";

const dev = process.argv.includes("--dev");
const port = Number(process.env.MACHINE_LINK_PORT ?? 8701);
const staticDir = dev ? undefined : fileURLToPath(new URL("../dist", import.meta.url));

const server = new MachineLinkServer({ port, ...(staticDir ? { staticDir } : {}) });
await server.start();

const uiBase = dev ? `http://127.0.0.1:5173/` : `${server.bridge.address}/`;
console.log("");
console.log("==== SABERA Machine Link — 仮想生産セル（PC が唯一の権威）====");
console.log(`待ち受け: ${server.bridge.address}（ループバックのみ）`);
console.log(`監視画面: ${uiBase}#token=${server.bridge.consoleToken}`);
console.log(`スマホ接続: USB 接続して  adb reverse tcp:${port} tcp:${port}  を実行し、アプリでペアリングコードを入力`);
console.log(`ペアリングコード: ${server.bridge.pairingCode.code}（120 秒有効・一回限り。監視画面にも表示）`);
console.log("これは安全認証された非常停止ではありません。仮想設備のみを操作します。");

const shutdown = async () => {
  await server.stop();
  process.exit(0);
};
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
