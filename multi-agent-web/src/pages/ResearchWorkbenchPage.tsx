// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\ResearchWorkbenchPage.tsx
import { useEffect, useRef, useState } from "react";
import { Alert, Button, Card, Drawer, Input, Space, Table, Tag, Typography } from "antd";
import { api } from "../api/client";
import type { ApiError } from "../api/client";
import type { EvidenceView, GraphCandidate, Hit, ResearchDocument, ResearchReport, ResearchTask } from "../api/types";

const { Text } = Typography;
const WORKER_OWNER = "browser-worker";
const POLL_INTERVAL_MS = 3000;

/** 研究工作台（GraphHarness G4/G5/G6）：任务轮询只读快照、证据抽屉、报告核验定位。 */
export function ResearchWorkbenchPage() {
  const [documents, setDocuments] = useState<ResearchDocument[]>([]);
  const [fileName, setFileName] = useState("spec.md");
  const [content, setContent] = useState("");
  const [question, setQuestion] = useState("");
  const [task, setTask] = useState<ResearchTask | null>(null);
  const [query, setQuery] = useState("");
  const [hits, setHits] = useState<Hit[]>([]);
  const [evidence, setEvidence] = useState<EvidenceView | null>(null);
  const [report, setReport] = useState<ResearchReport | null>(null);
  const [reportTitle, setReportTitle] = useState("研究报告");
  const [candidates, setCandidates] = useState<GraphCandidate[]>([]);
  const [communities, setCommunities] = useState<Record<string, string>>({});
  const [mergeTarget, setMergeTarget] = useState("");
  const [error, setError] = useState<ApiError | null>(null);
  const [busy, setBusy] = useState(false);
  const timerRef = useRef<number | undefined>(undefined);

  useEffect(() => {
    void api.listResearchDocuments().then((r) => {
      if (r.ok) setDocuments(r.data); else setError(r.error);
    });
    return () => { if (timerRef.current) window.clearInterval(timerRef.current); };
  }, []);

  async function ingest() {
    setBusy(true); setError(null);
    const r = await api.ingestResearchText(fileName, content);
    setBusy(false);
    if (!r.ok) { setError(r.error); return; }
    const list = await api.listResearchDocuments();
    if (list.ok) setDocuments(list.data);
  }

  async function createAndClaim() {
    setBusy(true); setError(null);
    const created = await api.createResearchTask(question);
    if (!created.ok) { setBusy(false); setError(created.error); return; }
    const claimed = await api.claimResearchTask(created.data.taskId, WORKER_OWNER);
    setBusy(false);
    if (!claimed.ok) { setError(claimed.error); return; }
    setTask(claimed.data.task);
    startPolling(created.data.taskId);
  }

  function startPolling(taskId: string) {
    if (timerRef.current) window.clearInterval(timerRef.current);
    timerRef.current = window.setInterval(async () => {
      const r = await api.getResearchTask(taskId);
      if (r.ok) {
        setTask(r.data);
        if (["COMPLETED", "FAILED", "CANCELLED", "PAUSED"].includes(r.data.status) && timerRef.current) {
          window.clearInterval(timerRef.current); timerRef.current = undefined;
        }
      } else if (timerRef.current) {
        window.clearInterval(timerRef.current); timerRef.current = undefined;
      }
    }, POLL_INTERVAL_MS);
  }

  async function pause() { if (!task) return; const r = await api.pauseResearchTask(task.taskId); if (r.ok) setTask(r.data); else setError(r.error); }
  async function resume() { if (!task) return; const r = await api.resumeResearchTask(task.taskId); if (r.ok) { setTask(r.data); startPolling(task.taskId); } else setError(r.error); }
  async function cancel() { if (!task) return; const r = await api.cancelResearchTask(task.taskId); if (r.ok) setTask(r.data); else setError(r.error); }

  async function search() {
    setBusy(true); setError(null);
    const r = await api.searchResearch(query, 5);
    setBusy(false);
    if (!r.ok) { setError(r.error); return; }
    setHits(r.data);
  }

  async function openEvidence(evidenceId: string) {
    const r = await api.getResearchEvidence(evidenceId);
    if (!r.ok) { setError(r.error); return; }
    setEvidence(r.data);
  }

  async function loadGraph() {
    setError(null);
    const [c, com] = await Promise.all([api.listGraphCandidates(task?.taskId), api.getGraphCommunities()]);
    if (!c.ok) { setError(c.error); return; }
    setCandidates(c.data);
    if (com.ok) setCommunities(com.data); else setError(com.error);
  }

  async function extractGraph() {
    if (!task) { setError({ code: "VALIDATION_FAILED", message: "请先创建研究任务", requestId: "" }); return; }
    setBusy(true); setError(null);
    const r = await api.extractGraph(task.taskId);
    setBusy(false);
    if (!r.ok) { setError(r.error); return; }
    setCandidates(r.data);
    void loadGraph();
  }

  async function review(candidate: GraphCandidate, decision: string) {
    setError(null);
    const r = await api.reviewGraphCandidate(candidate.id, decision, decision === "MERGE" ? (mergeTarget || candidate.id) : undefined);
    if (!r.ok) { setError(r.error); return; }
    void loadGraph();
  }

  async function submitReport() {
    if (!task) { setError({ code: "VALIDATION_FAILED", message: "请先创建研究任务", requestId: "" }); return; }
    setBusy(true); setError(null);
    const fields = hits.length > 0
      ? [{ name: "background", content: `检索命中 ${hits.length} 项证据`, citationIds: hits.map((h) => h.evidenceId) }]
      : [{ name: "background", content: "尚无证据引用", citationIds: [] as string[] }];
    const created = await api.createResearchReport(reportTitle, fields);
    if (!created.ok) { setBusy(false); setError(created.error); return; }
    const submitted = await api.submitResearchReport(created.data.reportId);
    setBusy(false);
    if (!submitted.ok) { setError(submitted.error); return; }
    setReport(submitted.data);
  }

  return (
    <Space direction="vertical" size="middle" style={{ width: "100%" }}>
      <Card title="文档摄入">
        <Space wrap>
          <Input aria-label="文件名" value={fileName} onChange={(e) => setFileName(e.target.value)} style={{ width: 180 }} />
          <Button type="primary" onClick={() => void ingest()} disabled={busy || !content.trim()}>摄入文本</Button>
        </Space>
        <Input.TextArea aria-label="文档正文" placeholder="粘贴 Markdown 正文（标题/表格将自动切分）" value={content} onChange={(e) => setContent(e.target.value)} rows={4} style={{ marginTop: 8 }} />
        <Table rowKey="id" pagination={false} dataSource={documents} style={{ marginTop: 8 }}
          columns={[
            { title: "文件名", dataIndex: "fileName" },
            { title: "模态", dataIndex: "modality" },
            { title: "状态", dataIndex: "status", render: (v: string) => <Tag>{v}</Tag> },
          ]} />
      </Card>

      <Card title="长任务（轮询进度快照）">
        <Space wrap>
          <Input aria-label="研究问题" placeholder="研究问题" value={question} onChange={(e) => setQuestion(e.target.value)} style={{ width: 320 }} />
          <Button type="primary" onClick={() => void createAndClaim()} disabled={busy || !question.trim()}>创建并领取任务</Button>
          <Button onClick={() => void pause()} disabled={!task}>暂停</Button>
          <Button onClick={() => void resume()} disabled={!task}>恢复</Button>
          <Button danger onClick={() => void cancel()} disabled={!task}>取消</Button>
        </Space>
        {task ? <div style={{ marginTop: 8 }}><Tag>{task.status}</Tag><Text> {task.taskId}</Text><Text type="secondary"> 步骤 {(task.appliedSteps ?? []).length} 已应用</Text></div> : null}
      </Card>

      <Card title="混合检索与证据">
        <Space wrap>
          <Input aria-label="检索查询" placeholder="检索查询（如 X200 浪涌防护）" value={query} onChange={(e) => setQuery(e.target.value)} style={{ width: 320 }} />
          <Button type="primary" onClick={() => void search()} disabled={busy || !query.trim()}>检索</Button>
        </Space>
        <Table rowKey={(h) => h.evidenceId} pagination={false} dataSource={hits} style={{ marginTop: 8 }}
          columns={[
            { title: "证据", dataIndex: "evidenceId", render: (v: string) => <Button type="link" onClick={() => void openEvidence(v)}>{v}</Button> },
            { title: "标题", dataIndex: ["chunk", "headingPath"] },
            { title: "内容", dataIndex: ["chunk", "content"], ellipsis: true },
            { title: "图谱名次", dataIndex: "graphRank", render: (v: number) => v > 0 ? v : "—" },
            { title: "融合分", dataIndex: "fusedScore" },
          ]} />
      </Card>

      <Card title="知识图谱候选与社区">
        <Space wrap>
          <Button onClick={() => void extractGraph()} disabled={busy || !task}>抽取图谱候选</Button>
          <Button onClick={() => void loadGraph()}>刷新候选/社区</Button>
          <Input aria-label="合并目标候选 ID" placeholder="MERGE 目标候选 ID（实体）" value={mergeTarget} onChange={(e) => setMergeTarget(e.target.value)} style={{ width: 260 }} />
        </Space>
        <Table rowKey="id" pagination={false} dataSource={candidates} style={{ marginTop: 8 }}
          columns={[
            { title: "类型", dataIndex: "kind" },
            { title: "实体/关系", render: (_: unknown, c: GraphCandidate) => c.kind === "ENTITY" ? `${c.entityName} (${c.entityType})` : `${c.sourceName} → ${c.targetName} : ${c.relationType}` },
            { title: "证据", dataIndex: "evidenceId", render: (v: string) => <Button type="link" onClick={() => void openEvidence(v)}>{v}</Button> },
            { title: "结论", dataIndex: "verdict", render: (v: string) => <Tag color={v === "APPROVED" ? "green" : v === "REJECTED" ? "red" : "orange"}>{v}</Tag> },
            { title: "原因", dataIndex: "reasons", render: (v: string[]) => (v ?? []).join("; ") },
            { title: "审核", render: (_: unknown, c: GraphCandidate) => (
              <Space wrap>
                <Button size="small" onClick={() => void review(c, "APPROVE")} disabled={c.verdict !== "PENDING"}>批准</Button>
                <Button size="small" danger onClick={() => void review(c, "REJECT")} disabled={c.verdict !== "PENDING"}>拒绝</Button>
                <Button size="small" onClick={() => void review(c, "MERGE")} disabled={c.kind !== "ENTITY" || c.verdict !== "PENDING"}>合并</Button>
              </Space>
            ) },
          ]} />
        <div style={{ marginTop: 8 }}>
          <Text strong>社区（Louvain）：</Text>
          {Object.entries(communities).length === 0 ? <Text type="secondary"> 暂无已批准关系</Text> :
            Object.entries(communities).map(([node, community]) => <Tag key={node} style={{ margin: 2 }}>{node} · C{community}</Tag>)}
        </div>
      </Card>

      <Card title="报告核验">
        <Space wrap>
          <Input aria-label="报告标题" value={reportTitle} onChange={(e) => setReportTitle(e.target.value)} style={{ width: 220 }} />
          <Button type="primary" onClick={() => void submitReport()} disabled={busy}>生成并核验报告</Button>
        </Space>
        {report ? (
          <div style={{ marginTop: 8 }}>
            <Tag color={report.status === "VERIFIED" ? "green" : "orange"}>{report.status}</Tag>
            <Text> 已尝试 {report.verificationAttempts}/3 次</Text>
            {(report.errors ?? []).map((err) => <Alert key={err} type="warning" message={err} style={{ marginTop: 8 }} />)}
          </div>
        ) : null}
      </Card>

      {error ? <Alert type="error" showIcon message={`${error.code}: ${error.message}`} description={error.requestId || undefined} /> : null}

      <Drawer title={evidence ? `证据 ${evidence.evidenceId}` : "证据"} open={evidence !== null} onClose={() => setEvidence(null)} width={520}>
        {evidence ? (
          <Space direction="vertical" style={{ width: "100%" }}>
            <Text>来源：{evidence.fileName} · {evidence.headingPath || "（无标题）"} · 位置 {evidence.positionStart}–{evidence.positionEnd}</Text>
            <Text>{evidence.excerpt}</Text>
            <Text type="secondary">模态：{evidence.modality}</Text>
          </Space>
        ) : null}
      </Drawer>
    </Space>
  );
}
