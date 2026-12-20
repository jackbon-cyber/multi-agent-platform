// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\SessionDebugPage.tsx
import { useCallback, useEffect, useState } from "react";
import { Alert, Button, Form, Input, Select, Space, Table, Tag, Typography } from "antd";
import { api, type ApiError } from "../api/client";
import type { AgentDefinition, Session, SessionEvent } from "../api/types";
import { ErrorAlert } from "../components/ErrorAlert";

const { Title, Text } = Typography;

/**
 * 会话调试页：绑定版本建会话、发轮次、看事件、终止。
 *
 * 事件按 sequence 排序后再展示：后端已保证有序，但前端不应依赖传输顺序，
 * 排序是廉价的确定性保证。
 */
export function SessionDebugPage() {
  const [agents, setAgents] = useState<AgentDefinition[]>([]);
  const [selectedAgentId, setSelectedAgentId] = useState<string | null>(null);
  const [versionNumber, setVersionNumber] = useState(1);
  const [session, setSession] = useState<Session | null>(null);
  const [events, setEvents] = useState<SessionEvent[]>([]);
  const [error, setError] = useState<ApiError | null>(null);
  const [busy, setBusy] = useState(false);

  const [messageForm] = Form.useForm();

  const reloadEvents = useCallback(async (sessionId: string) => {
    const result = await api.listEvents(sessionId);
    if (result.ok) {
      setEvents([...result.data.events].sort((left, right) => left.sequence - right.sequence));
    } else {
      setError(result.error);
    }
  }, []);

  useEffect(() => {
    void (async () => {
      const result = await api.listAgents(null);
      if (result.ok) {
        setAgents(result.data.items);
      } else {
        setError(result.error);
      }
    })();
  }, []);

  async function createSession() {
    if (!selectedAgentId) {
      return;
    }
    setError(null);
    const result = await api.createSession(selectedAgentId, versionNumber);
    if (result.ok) {
      setSession(result.data);
      setEvents([]);
      await reloadEvents(result.data.id);
    } else {
      setError(result.error);
    }
  }

  async function sendTurn(values: { message: string }) {
    if (!session) {
      return;
    }
    setBusy(true);
    setError(null);
    const result = await api.sendTurn(session.id, values.message);
    setBusy(false);
    if (result.ok) {
      messageForm.resetFields();
      await reloadEvents(session.id);
    } else {
      setError(result.error);
    }
  }

  async function terminate() {
    if (!session) {
      return;
    }
    setError(null);
    const result = await api.terminateSession(session.id);
    if (result.ok) {
      setSession(result.data);
      await reloadEvents(session.id);
    } else {
      setError(result.error);
    }
  }

  const terminated = session?.state === "TERMINATED";

  return (
    <Space direction="vertical" size="large" style={{ width: "100%" }}>
      <Title level={3}>会话调试</Title>

      {error ? <ErrorAlert error={error} /> : null}

      <Space wrap>
        <Select
          style={{ width: 260 }}
          placeholder="选择智能体"
          aria-label="选择智能体"
          value={selectedAgentId ?? undefined}
          onChange={(value) => setSelectedAgentId(value)}
          options={agents.map((agent) => ({ value: agent.id, label: agent.name }))}
        />
        <Input
          type="number"
          min={1}
          style={{ width: 120 }}
          value={versionNumber}
          onChange={(event) => setVersionNumber(Number(event.target.value))}
          aria-label="版本号"
        />
        <Button type="primary" onClick={() => void createSession()} disabled={!selectedAgentId}>
          创建会话
        </Button>
      </Space>

      {session ? (
        <Space direction="vertical" style={{ width: "100%" }}>
          <Space>
            <Text>{`会话 ${session.id}`}</Text>
            <Tag color={terminated ? "red" : "green"}>{session.state}</Tag>
            <Tag>{`绑定版本 v${session.versionNumber}`}</Tag>
            <Button danger onClick={() => void terminate()} aria-label="终止会话">
              终止
            </Button>
          </Space>

          <Form form={messageForm} layout="inline" onFinish={sendTurn} aria-label="发送消息">
            <Form.Item name="message" rules={[{ required: true, whitespace: true, message: "消息不能为空" }]}>
              <Input placeholder="输入消息" aria-label="消息内容" style={{ width: 400 }} disabled={terminated} />
            </Form.Item>
            <Form.Item>
              <Button htmlType="submit" loading={busy} disabled={terminated}>
                发送
              </Button>
            </Form.Item>
          </Form>

          {terminated ? <Alert type="warning" message="会话已终止，无法继续发送消息。" /> : null}

          <Table<SessionEvent>
            rowKey="sequence"
            dataSource={events}
            pagination={false}
            size="small"
            locale={{ emptyText: "暂无事件" }}
            columns={[
              { title: "序号", dataIndex: "sequence", width: 80 },
              {
                title: "类型",
                dataIndex: "type",
                render: (value: string) => <Tag>{value}</Tag>,
              },
              { title: "内容", dataIndex: "content" },
              { title: "时间", dataIndex: "createdAt" },
            ]}
          />
        </Space>
      ) : null}
    </Space>
  );
}
