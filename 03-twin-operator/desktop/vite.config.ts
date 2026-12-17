import { defineConfig } from "vite";
const serverPort = Number(process.env.TWIN_OPERATOR_PORT ?? 8706);
export default defineConfig({
  server: { host: "127.0.0.1", port: 5179, strictPort: true,
    proxy: { "/bridge": { target: `ws://127.0.0.1:${serverPort}`, ws: true } } },
  preview: { host: "127.0.0.1" },
  build: { target: "es2022", chunkSizeWarningLimit: 900 },
});
