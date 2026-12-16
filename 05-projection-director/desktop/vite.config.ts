import { defineConfig } from "vite";
import { fileURLToPath } from "node:url";

// 開発時は Vite(5175) から /bridge をサーバー(8703)へ中継する。どちらもループバックのみ。
// 操作パネル（index.html）と投影ウィンドウ（projector.html）は別エントリー。
const serverPort = Number(process.env.PROJECTION_DIRECTOR_PORT ?? 8703);

export default defineConfig({
  server: {
    host: "127.0.0.1",
    port: 5175,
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
        projector: fileURLToPath(new URL("./projector.html", import.meta.url)),
      },
    },
  },
});
