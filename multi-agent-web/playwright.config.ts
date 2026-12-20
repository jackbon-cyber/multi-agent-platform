// d:\myproject\multi-agent-platform\multi-agent-web\playwright.config.ts
import { defineConfig } from "@playwright/test";

/**
 * E2E 配置。
 *
 * 后端由外部启动（Java 服务），前端由 Playwright 自己拉起 vite preview，
 * 因为前端构建产物才是要验证的东西，dev server 会掩盖构建期问题。
 */
export default defineConfig({
  testDir: "./e2e",
  timeout: 120_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  reporter: [["list"]],
  use: {
    // 与 vite preview 的默认监听保持一致（localhost 可能解析到 ::1，用 127.0.0.1 会连不上）。
    baseURL: process.env.MAP_WEB_URL || "http://localhost:4173",
    // 直接复用本机已安装的 Chrome：下载 Playwright 自带浏览器在受限网络下不可靠。
    channel: "chrome",
    trace: "retain-on-failure",
  },
  webServer: {
    command: "npx vite preview --port 4173 --strictPort",
    url: "http://localhost:4173",
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  },
});
