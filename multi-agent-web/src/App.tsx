// d:\myproject\multi-agent-platform\multi-agent-web\src\App.tsx
import { useEffect, useState } from "react";
import { Button, Input, Layout, Menu, Space, Typography } from "antd";
import { AgentManagementPage } from "./pages/AgentManagementPage";
import { SessionDebugPage } from "./pages/SessionDebugPage";
import { OrchestrationRunPage } from "./pages/OrchestrationRunPage";
import { ResearchWorkbenchPage } from "./pages/ResearchWorkbenchPage";
import { api, currentApiKey, saveApiKey } from "./api/client";

const { Header, Content } = Layout;
const { Text } = Typography;

type PageKey = "agents" | "sessions" | "orchestration" | "research";

/** 稳定能力标识，与后端 GraphHarnessCapability.CAPABILITY_ID 对齐。 */
export const GRAPH_HARNESS_CAPABILITY_ID = "graph-harness-research";

/**
 * 控制台外壳：导航 + API key 配置。
 *
 * 研究工作台仅 when graph-harness-research 能力启用时显示；
 * 能力目录查询失败时也不显示入口（fail-closed），避免半启用状态下误点 404。
 */
export function App() {
  const [page, setPage] = useState<PageKey>("agents");
  const [apiKey, setApiKey] = useState(currentApiKey());
  const [researchEnabled, setResearchEnabled] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void api.listCapabilities().then((result) => {
      if (!cancelled && result.ok) {
        setResearchEnabled(result.data.enabled.includes(GRAPH_HARNESS_CAPABILITY_ID));
      }
    });
    return () => { cancelled = true; };
  }, []);

  const menuItems = [
    { key: "agents", label: "智能体管理" },
    { key: "sessions", label: "会话调试" },
    { key: "orchestration", label: "编排运行" },
    ...(researchEnabled ? [{ key: "research", label: "研究工作台" }] : []),
  ];

  return (
    <Layout style={{ minHeight: "100vh" }}>
      <Header style={{ display: "flex", alignItems: "center", gap: 24 }}>
        <Text style={{ color: "#fff", fontWeight: 600 }}>Multi-Agent Platform</Text>
        <Menu
          theme="dark"
          mode="horizontal"
          selectedKeys={[page]}
          onClick={(info) => setPage(info.key as PageKey)}
          items={menuItems}
          style={{ flex: 1, minWidth: 0 }}
        />
        <Space>
          <Input
            aria-label="API Key"
            placeholder="API Key"
            value={apiKey}
            onChange={(event) => setApiKey(event.target.value)}
            style={{ width: 220 }}
          />
          <Button onClick={() => saveApiKey(apiKey)}>保存</Button>
        </Space>
      </Header>
      <Content style={{ padding: 24 }}>
        {page === "agents" ? (
          <AgentManagementPage />
        ) : page === "sessions" ? (
          <SessionDebugPage />
        ) : page === "research" && researchEnabled ? (
          <ResearchWorkbenchPage />
        ) : (
          <OrchestrationRunPage />
        )}
      </Content>
    </Layout>
  );
}
