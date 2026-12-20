// d:\myproject\multi-agent-platform\multi-agent-web\vite.config.ts
import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

// 开发期把 /api 代理到后端，前端代码里因此不出现主机名与端口。
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": { target: process.env.MAP_BACKEND_URL || "http://127.0.0.1:8080", changeOrigin: true },
      "/healthz": { target: process.env.MAP_BACKEND_URL || "http://127.0.0.1:8080", changeOrigin: true },
      "/metrics": { target: process.env.MAP_BACKEND_URL || "http://127.0.0.1:8080", changeOrigin: true },
    },
  },
  // preview 是另一个 server，不共享上面的 proxy；E2E 跑在 preview 上，所以必须重复声明。
  preview: {
    port: 4173,
    proxy: {
      "/api": { target: process.env.MAP_BACKEND_URL || "http://127.0.0.1:8080", changeOrigin: true },
      "/healthz": { target: process.env.MAP_BACKEND_URL || "http://127.0.0.1:8080", changeOrigin: true },
      "/metrics": { target: process.env.MAP_BACKEND_URL || "http://127.0.0.1:8080", changeOrigin: true },
    },
  },
  test: {
    environment: "jsdom",
    globals: true,
    setupFiles: ["./src/testSetup.ts"],
    include: ["src/**/*.test.{ts,tsx}"],
    // antd 表格与下拉每次交互都要渲染较多节点，默认 5 秒在这台机器上不够。
    testTimeout: 20_000,
  },
});
