// d:\myproject\multi-agent-platform\multi-agent-web\src\main.tsx
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { ConfigProvider } from "antd";
import zhCN from "antd/locale/zh_CN";
import { App } from "./App";

const container = document.getElementById("root");
if (!container) {
  throw new Error("root container is missing");
}

createRoot(container).render(
  <StrictMode>
    <ConfigProvider locale={zhCN}>
      <App />
    </ConfigProvider>
  </StrictMode>
);
