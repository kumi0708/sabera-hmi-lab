import { defineConfig } from "vite";
import { fileURLToPath } from "node:url";

// 開発時は Vite(5174) から /bridge をサーバー(8702)へ中継する。どちらもループバックのみ。
// Operator 画面（index.html）と開発用 Decoder 画面（decoder.html）は別エントリーにし、
// Operator 側のバンドルに秘密を扱うコードが入らないようにする（test/bundle.test.ts で確認）。
const serverPort = Number(process.env.HIDDEN_WORLD_PORT ?? 8702);

export default defineConfig({
  server: {
    host: "127.0.0.1",
    port: 5174,
    strictPort: true,
    proxy: { "/bridge": { target: `ws://127.0.0.1:${serverPort}`, ws: true } },
  },
  preview: { host: "127.0.0.1" },
  build: {
    target: "es2022",
    chunkSizeWarningLimit: 900,
    rollupOptions: {
      input: {
        main: fileURLToPath(new URL("./index.html", import.meta.url)),
        decoder: fileURLToPath(new URL("./decoder.html", import.meta.url)),
      },
    },
  },
});
