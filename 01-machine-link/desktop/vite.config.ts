import { defineConfig } from "vite";

// 開発時は Vite(5173) から /bridge をサーバー(8701)へ中継する。どちらもループバックのみ。
const serverPort = Number(process.env.MACHINE_LINK_PORT ?? 8701);

export default defineConfig({
  server: {
    host: "127.0.0.1",
    port: 5173,
    strictPort: true,
    proxy: { "/bridge": { target: `ws://127.0.0.1:${serverPort}`, ws: true } },
  },
  preview: { host: "127.0.0.1" },
  build: { target: "es2022", chunkSizeWarningLimit: 900 },
});
