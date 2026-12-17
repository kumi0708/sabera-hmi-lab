import { defineConfig } from "vite";
const serverPort = Number(process.env.GESTURE_STUDIO_PORT ?? 8704);
export default defineConfig({
  server: { host: "127.0.0.1", port: 5176, strictPort: true,
    proxy: { "/bridge": { target: `ws://127.0.0.1:${serverPort}`, ws: true } } },
  preview: { host: "127.0.0.1" },
  build: { target: "es2022" },
});
