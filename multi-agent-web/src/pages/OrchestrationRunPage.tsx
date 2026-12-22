// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\OrchestrationRunPage.tsx
import { useEffect, useState } from "react";
import { Alert, Button, Card, Input, Select, Space, Table, Tag, Typography } from "antd";
import { api } from "../api/client";
import type {
  AgentDefinition,
  OrchestrationRun,
  OrchestrationStrategy,
  Session,
  SessionEvent,
} from "../api/types";

const { Text } = Typography;
const STRATEGY_OPTIONS: OrchestrationStrategy[] = ["SEQUENTIAL", "PARALLEL", "HANDOFF"];

/** 编排运行页：创建会话、选择策略、按行输入任务并查看聚合结果与事件。 */
export function OrchestrationRunPage() {
  const [agents, setAgents] = useState<AgentDefinition[]>([]);
  const [strategies, setStrategies] = useState<OrchestrationStrategy[]>(STRATEGY_OPTIONS);
  const [definitionId, setDefinitionId] = useState("");
  const [session, setSession] = useState<Session | null>(null);
  const [strategy, setStrategy] = useState<OrchestrationStrategy>("SEQUENTIAL");
  const [input, setInput] = useState("");
  const [run, setRun] = useState<OrchestrationRun | null>(null);
  const [events, setEvents] = useState<SessionEvent[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    void api.listAgents(null, 100).then((result) => {
      if (result.ok) {
        setAgents(result.data.items);
      } else {
        setError(result.error.message);
      }
    });
    // 策略目录来自后端；新增策略无需改前端。
    void api.listStrategies().then((result) => {
      if (result.ok && result.data.strategies) {
        setStrategies(result.data.strategies);
      }
    });
  }, []);

  async function createSession(): Promise<void> {
    setBusy(true);
    setError("");
    const result = await api.createSession(definitionId, 1);
    setBusy(false);
    if (!result.ok) {
      setError(result.error.message);
      return;
    }
    setSession(result.data);
  }

  async function startRun(): Promise<void> {
    if (!session) {
      setError("请先创建会话");
      return;
    }
    setBusy(true);
    setError("");
    const result = await api.runOrchestration(
      session.id, session.definitionId, session.versionNumber, strategy, input,
    );
    setBusy(false);
    if (!result.ok) {
      setError(result.error.message);
      return;
    }
    setRun(result.data);
    const eventResult = await api.listEvents(session.id);
    if (eventResult.ok) {
      setEvents(eventResult.data.events.slice().sort((left, right) => left.sequence - right.sequence));
    }
  }

  return (
    <Space direction="vertical" size="middle" style={{ width: "100%" }}>
      <Card title="编排运行">
        <Space wrap>
          <Select
            aria-label="选择智能体"
            placeholder="选择智能体"
            value={definitionId || undefined}
            onChange={setDefinitionId}
            style={{ width: 220 }}
            options={agents.map((agent) => ({ value: agent.id, label: agent.name }))}
          />
          <Button onClick={() => void createSession()} disabled={!definitionId || busy}>创建会话</Button>
          <Text>{session ? `会话 ${session.id} (v${session.versionNumber})` : "尚未创建会话"}</Text>
        </Space>
        <div style={{ marginTop: 16 }}>
          <Select
            aria-label="编排策略"
            value={strategy}
            onChange={setStrategy}
            options={strategies.map((value) => ({ value, label: value }))}
            style={{ width: 200 }}
          />
        </div>
        <div style={{ marginTop: 16 }}>
          <Input.TextArea
            aria-label="任务输入"
            placeholder="每行一个子任务"
            value={input}
            onChange={(event) => setInput(event.target.value)}
            rows={4}
          />
        </div>
        <Button
          type="primary"
          onClick={() => void startRun()}
          disabled={!session || !input.trim() || busy}
          style={{ marginTop: 16 }}
        >
          运行编排
        </Button>
        {error ? <Alert type="error" message={error} style={{ marginTop: 16 }} /> : null}
      </Card>

      {run ? (
        <Card title={`运行结果 ${run.runId}`}>
          <Space direction="vertical" style={{ width: "100%" }}>
            <Tag color={run.status === "COMPLETED" ? "green" : "red"}>{run.status}</Tag>
            <Text>{run.aggregatedOutput}</Text>
            <Table
              rowKey="taskId"
              pagination={false}
              dataSource={run.outcomes}
              columns={[
                { title: "任务", dataIndex: "taskId" },
                { title: "输出", dataIndex: "output" },
                { title: "超时", dataIndex: "timedOut", render: (value: boolean) => String(value) },
              ]}
            />
          </Space>
        </Card>
      ) : null}

      <Card title="会话事件">
        <Table
          rowKey="sequence"
          pagination={false}
          dataSource={events}
          columns={[
            { title: "序号", dataIndex: "sequence" },
            { title: "类型", dataIndex: "type" },
            { title: "内容", dataIndex: "content" },
          ]}
        />
      </Card>
    </Space>
  );
}
