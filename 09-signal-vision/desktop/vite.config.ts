import { defineConfig } from "vite";

const serverPort = Number(process.env.SIGNAL_VISION_PORT ?? 8710);

export default defineConfig({
  server: {
    host: "127.0.0.1",
    port: 5180,
    strictPort: true,
    proxy: { "/bridge": { target: `ws://127.0.0.1:${serverPort}`, ws: true } },
  },
  preview: { host: "127.0.0.1" },
  build: { target: "es2022" },
});
