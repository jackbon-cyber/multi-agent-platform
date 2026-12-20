// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\AgentManagementPage.tsx
import { useCallback, useEffect, useState } from "react";
import { Alert, Button, Form, Input, Space, Table, Tag, Typography } from "antd";
import { api, type ApiError } from "../api/client";
import type { AgentDefinition, AgentVersion } from "../api/types";
import { ErrorAlert } from "../components/ErrorAlert";

const { Title, Text } = Typography;

/**
 * 智能体管理页：列表、创建、版本查看与追加。
 *
 * 列表用游标续页并按 id 去重：后端游标是不透明的，前端不能假设它稳定，
 * 去重是防止同一项在两页里重复出现的最后一道防线。
 */
export function AgentManagementPage() {
  const [agents, setAgents] = useState<AgentDefinition[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [listError, setListError] = useState<ApiError | null>(null);
  const [loading, setLoading] = useState(false);

  const [createError, setCreateError] = useState<ApiError | null>(null);
  const [creating, setCreating] = useState(false);

  const [selected, setSelected] = useState<AgentDefinition | null>(null);
  const [version, setVersion] = useState<AgentVersion | null>(null);
  const [versionError, setVersionError] = useState<ApiError | null>(null);
  const [versionNumber, setVersionNumber] = useState(1);

  const [createForm] = Form.useForm();
  const [versionForm] = Form.useForm();

  const loadFirstPage = useCallback(async () => {
    setLoading(true);
    setListError(null);
    const result = await api.listAgents(null);
    setLoading(false);
    if (result.ok) {
      setAgents(result.data.items);
      setNextCursor(result.data.nextCursor);
    } else {
      setListError(result.error);
    }
  }, []);

  useEffect(() => {
    void loadFirstPage();
  }, [loadFirstPage]);

  async function loadMore() {
    if (!nextCursor) {
      return;
    }
    setLoading(true);
    const result = await api.listAgents(nextCursor);
    setLoading(false);
    if (result.ok) {
      setAgents((previous) => {
        const seen = new Set(previous.map((item) => item.id));
        return [...previous, ...result.data.items.filter((item) => !seen.has(item.id))];
      });
      setNextCursor(result.data.nextCursor);
    } else {
      setListError(result.error);
    }
  }

  async function handleCreate(values: { name: string; instruction: string; description?: string }) {
    setCreating(true);
    setCreateError(null);
    const result = await api.createAgent(values.name, values.instruction, values.description);
    setCreating(false);
    if (result.ok) {
      // 成功后清空表单并刷新列表，开发者立刻能看到新定义。
      createForm.resetFields();
      await loadFirstPage();
    } else {
      setCreateError(result.error);
    }
  }

  async function loadVersion(definition: AgentDefinition, requestedVersion: number) {
    setSelected(definition);
    setVersionNumber(requestedVersion);
    setVersionError(null);
    setVersion(null);
    const result = await api.getVersion(definition.id, requestedVersion);
    if (result.ok) {
      setVersion(result.data);
    } else {
      setVersionError(result.error);
    }
  }

  async function handleAppendVersion(values: { instruction: string }) {
    if (!selected) {
      return;
    }
    const result = await api.appendVersion(selected.id, values.instruction);
    if (result.ok) {
      versionForm.resetFields();
      await loadVersion(selected, result.data.versionNumber);
    } else {
      setVersionError(result.error);
    }
  }

  return (
    <Space direction="vertical" size="large" style={{ width: "100%" }}>
      <Title level={3}>智能体管理</Title>

      <Form form={createForm} layout="inline" onFinish={handleCreate} aria-label="创建智能体">
        <Form.Item name="name" rules={[{ required: true, whitespace: true, message: "名称不能为空" }]}>
          <Input placeholder="名称" aria-label="智能体名称" />
        </Form.Item>
        <Form.Item name="instruction" rules={[{ required: true, whitespace: true, message: "指令不能为空" }]}>
          <Input placeholder="指令" aria-label="智能体指令" style={{ width: 320 }} />
        </Form.Item>
        <Form.Item>
          <Button type="primary" htmlType="submit" loading={creating}>
            创建
          </Button>
        </Form.Item>
      </Form>
      {createError ? <ErrorAlert error={createError} /> : null}

      {listError ? <ErrorAlert error={listError} /> : null}

      {!loading && agents.length === 0 && !listError ? (
        <Alert type="info" message="当前租户还没有智能体，先创建一个吧。" />
      ) : null}

      <Table<AgentDefinition>
        rowKey="id"
        loading={loading}
        dataSource={agents}
        pagination={false}
        locale={{ emptyText: "暂无数据" }}
        columns={[
          { title: "名称", dataIndex: "name" },
          { title: "描述", dataIndex: "description", render: (value: string | null) => value ?? "-" },
          { title: "创建时间", dataIndex: "createdAt" },
          {
            title: "操作",
            render: (_, record) => (
              <Button onClick={() => void loadVersion(record, 1)} aria-label={`查看版本 ${record.name}`}>
                查看版本
              </Button>
            ),
          },
        ]}
      />

      {nextCursor ? (
        <Button onClick={() => void loadMore()} loading={loading}>
          加载更多
        </Button>
      ) : null}

      {selected ? (
        <Space direction="vertical" style={{ width: "100%" }}>
          <Title level={4}>{`版本 · ${selected.name}`}</Title>
          <Space>
            <Input
              type="number"
              min={1}
              value={versionNumber}
              onChange={(event) => setVersionNumber(Number(event.target.value))}
              aria-label="版本号"
              style={{ width: 120 }}
            />
            <Button onClick={() => void loadVersion(selected, versionNumber)}>读取该版本</Button>
          </Space>

          {versionError ? <ErrorAlert error={versionError} /> : null}

          {version ? (
            <Space direction="vertical">
              <Space>
                <Tag color="blue">{`v${version.versionNumber}`}</Tag>
                <Text type="secondary">{version.createdAt}</Text>
              </Space>
              <Text code>{version.instruction}</Text>
              <Text type="secondary">版本内容不可修改；需要变更请追加新版本。</Text>
            </Space>
          ) : null}

          <Form form={versionForm} layout="inline" onFinish={handleAppendVersion} aria-label="追加版本">
            <Form.Item name="instruction" rules={[{ required: true, whitespace: true, message: "指令不能为空" }]}>
              <Input placeholder="新版本指令" aria-label="新版本指令" style={{ width: 320 }} />
            </Form.Item>
            <Form.Item>
              <Button htmlType="submit">追加版本</Button>
            </Form.Item>
          </Form>
        </Space>
      ) : null}
    </Space>
  );
}
