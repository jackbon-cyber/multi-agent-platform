// d:\myproject\multi-agent-platform\multi-agent-web\src\App.tsx
import { useState } from "react";
import { Button, Input, Layout, Menu, Space, Typography } from "antd";
import { AgentManagementPage } from "./pages/AgentManagementPage";
import { SessionDebugPage } from "./pages/SessionDebugPage";
import { OrchestrationRunPage } from "./pages/OrchestrationRunPage";
import { currentApiKey, saveApiKey } from "./api/client";

const { Header, Content } = Layout;
const { Text } = Typography;

type PageKey = "agents" | "sessions" | "orchestration";

/**
 * 控制台外壳：导航 + API key 配置。
 *
 * key 放在这里而不是每个页面各自处理，避免出现"某页忘了带凭证"这种不一致。
 */
export function App() {
  const [page, setPage] = useState<PageKey>("agents");
  const [apiKey, setApiKey] = useState(currentApiKey());

  return (
    <Layout style={{ minHeight: "100vh" }}>
      <Header style={{ display: "flex", alignItems: "center", gap: 24 }}>
        <Text style={{ color: "#fff", fontWeight: 600 }}>Multi-Agent Platform</Text>
        <Menu
          theme="dark"
          mode="horizontal"
          selectedKeys={[page]}
          onClick={(info) => setPage(info.key as PageKey)}
          items={[
            { key: "agents", label: "智能体管理" },
            { key: "sessions", label: "会话调试" },
            { key: "orchestration", label: "编排运行" },
          ]}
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
        ) : (
          <OrchestrationRunPage />
        )}
      </Content>
    </Layout>
  );
}
