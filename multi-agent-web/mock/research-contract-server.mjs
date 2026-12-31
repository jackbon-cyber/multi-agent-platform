// d:\myproject\multi-agent-platform\multi-agent-web\mock\research-contract-server.mjs
// 零依赖 Mock 契约服务器：实现 /api/v1/research/** 与 /capabilities 的研究路由最小闭环，
// 供前端离线联调与契约断言（G8 模式）。真实服务仍以 Java 后端为准。
import { createServer } from 'node:http';
import { randomUUID } from 'node:crypto';

const documents = [];
const chunksByDoc = new Map();
const evidenceById = new Map();
const tasks = new Map();
const reports = new Map();
const candidates = [];
let evidenceCounter = 0;

function send(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(body));
}
function readBody(req) {
  return new Promise((resolve) => {
    let data = '';
    req.on('data', (c) => { data += c; });
    req.on('end', () => resolve(data ? JSON.parse(data) : {}));
  });
}
function chunkText(text) {
  const out = [];
  let heading = '';
  let para = '';
  let start = 0;
  const lines = text.split('\n');
  let offset = 0;
  const flush = (end) => {
    if (para.trim()) out.push({ headingPath: heading, content: para.trim(), start, end, modality: 'text', tableHeader: '' });
    para = '';
  };
  for (const line of lines) {
    const t = line.trim();
    if (t.startsWith('#')) { flush(offset); heading = t.replace(/^#+\s*/, ''); start = offset + line.length + 1; }
    else if (!t) { flush(offset); start = offset + line.length + 1; }
    else { if (!para) start = offset; para += line + '\n'; }
    offset += line.length + 1;
  }
  flush(offset);
  return out;
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  const path = url.pathname;
  const method = req.method;
  if (path === '/api/v1/capabilities' && method === 'GET') {
    return send(res, 200, { enabled: ['multi-agent-orchestration', 'graph-harness-research'] });
  }
  const capMatch = path.match(/^\/api\/v1\/capabilities\/(.+)$/);
  if (capMatch && method === 'GET') {
    return send(res, 200, { capabilityId: capMatch[1], enabled: true });
  }
  if (path === '/api/v1/research/documents/text' && method === 'POST') {
    const body = await readBody(req);
    const id = randomUUID();
    const doc = { id, fileName: body.fileName, modality: body.fileName.endsWith('.csv') ? 'table' : 'text', status: 'INDEXED', createdAt: new Date().toISOString() };
    documents.push(doc);
    const raw = chunkText(body.content || '');
    const chunks = raw.map((c, i) => ({ chunkId: randomUUID(), documentId: id, headingPath: c.headingPath, content: c.content, positionStart: c.start, positionEnd: c.end, modality: c.modality, tableHeader: c.tableHeader, chunkIndex: i }));
    chunksByDoc.set(id, chunks);
    return send(res, 200, { document: doc, chunkCount: chunks.length });
  }
  if (path === '/api/v1/research/documents' && method === 'GET') return send(res, 200, documents);
  const chunksMatch = path.match(/^\/api\/v1\/research\/documents\/(.+)\/chunks$/);
  if (chunksMatch && method === 'GET') {
    const list = chunksByDoc.get(chunksMatch[1]);
    if (!list) return send(res, 404, { code: 'RESEARCH_DOCUMENT_NOT_FOUND', message: 'document not found', requestId: 'mock' });
    return send(res, 200, list);
  }
  if (path === '/api/v1/research/search' && method === 'POST') {
    const body = await readBody(req);
    const q = (body.query || '').toLowerCase();
    const hits = [];
    for (const chunks of chunksByDoc.values()) {
      for (const chunk of chunks) {
        if (!q || chunk.content.toLowerCase().includes(q.split(/\s+/)[0])) {
          let ev = [...evidenceById.values()].find((e) => e.chunkId === chunk.chunkId);
          if (!ev) { ev = { evidenceId: `E${++evidenceCounter}`, chunkId: chunk.chunkId, chunk }; evidenceById.set(ev.evidenceId, ev); }
          hits.push({ chunk, evidenceId: ev.evidenceId, keywordRank: hits.length + 1, vectorRank: hits.length + 1, graphRank: 0, fusedScore: 0.03 });
        }
      }
    }
    return send(res, 200, hits.slice(0, body.topK || 5));
  }
  const evMatch = path.match(/^\/api\/v1\/research\/evidence\/(.+)$/);
  if (evMatch && method === 'GET') {
    const ev = evidenceById.get(evMatch[1]);
    if (!ev) return send(res, 404, { code: 'EVIDENCE_NOT_FOUND', message: 'evidence not found', requestId: 'mock' });
    const doc = documents.find((d) => d.id === ev.chunk.documentId);
    return send(res, 200, { evidenceId: ev.evidenceId, chunkId: ev.chunk.chunkId, documentId: ev.chunk.documentId, fileName: doc?.fileName || '', headingPath: ev.chunk.headingPath, excerpt: ev.chunk.content, positionStart: ev.chunk.positionStart, positionEnd: ev.chunk.positionEnd, modality: ev.chunk.modality });
  }
  if (path === '/api/v1/research/tasks' && method === 'POST') {
    const body = await readBody(req);
    const task = { taskId: randomUUID(), question: body.question, status: 'PENDING', currentStep: '', leaseOwner: null, heartbeatAt: null, appliedSteps: [], createdAt: new Date().toISOString(), updatedAt: new Date().toISOString() };
    tasks.set(task.taskId, task);
    return send(res, 200, task);
  }
  const taskMatch = path.match(/^\/api\/v1\/research\/tasks\/([^/]+)(?:\/(claim|heartbeat|apply-step|pause|resume|cancel|extract))?$/);
  if (taskMatch) {
    const task = tasks.get(taskMatch[1]);
    if (!task) return send(res, 404, { code: 'RESEARCH_TASK_NOT_FOUND', message: 'task not found', requestId: 'mock' });
    const action = taskMatch[2];
    if (!action && method === 'GET') return send(res, 200, task);
    if (action === 'claim' && method === 'POST') { const b = await readBody(req); task.leaseOwner = b.owner; task.status = 'RUNNING'; task.heartbeatAt = new Date().toISOString(); return send(res, 200, { claimed: true, task }); }
    if (action === 'heartbeat' && method === 'POST') { await readBody(req); task.heartbeatAt = new Date().toISOString(); return send(res, 200, task); }
    if (action === 'apply-step' && method === 'POST') { const b = await readBody(req); const first = !task.appliedSteps.includes(b.stepKey); if (first) task.appliedSteps.push(b.stepKey); return send(res, 200, { applied: first }); }
    if (action === 'pause') { if (!['COMPLETED','FAILED','CANCELLED'].includes(task.status)) task.status = 'PAUSED'; return send(res, 200, task); }
    if (action === 'resume') { if (task.status === 'PAUSED') { task.status = 'PENDING'; task.leaseOwner = null; task.heartbeatAt = null; } return send(res, 200, task); }
    if (action === 'cancel') { if (!['COMPLETED','FAILED','CANCELLED'].includes(task.status)) { task.status = 'CANCELLED'; task.leaseOwner = null; } return send(res, 200, task); }
    if (action === 'extract') {
      const list = [];
      for (const chunks of chunksByDoc.values()) for (const c of chunks) {
        const ev = [...evidenceById.values()].find((e) => e.chunkId === c.chunkId);
        list.push({ id: randomUUID(), taskId: task.taskId, chunkId: c.chunkId, kind: 'ENTITY', entityName: c.content.slice(0, 20), entityType: 'TERM', sourceName: '', targetName: '', relationType: '', evidenceId: ev?.evidenceId || '', verdict: 'PENDING', reasons: [], createdAt: new Date().toISOString() });
      }
      candidates.push(...list);
      return send(res, 200, list);
    }
  }
  if (path === '/api/v1/research/graph/candidates' && method === 'GET') return send(res, 200, candidates);
  const reviewMatch = path.match(/^\/api\/v1\/research\/graph\/candidates\/(.+)\/review$/);
  if (reviewMatch && method === 'POST') {
    const body = await readBody(req);
    const cand = candidates.find((c) => c.id === reviewMatch[1]);
    if (!cand) return send(res, 404, { code: 'GRAPH_CANDIDATE_NOT_FOUND', message: 'candidate not found', requestId: 'mock' });
    cand.verdict = body.decision === 'APPROVE' ? 'APPROVED' : 'REJECTED';
    return send(res, 200, cand);
  }
  if (path === '/api/v1/research/graph/communities' && method === 'GET') return send(res, 200, {});
  if (path === '/api/v1/research/reports' && method === 'POST') {
    const body = await readBody(req);
    const report = { reportId: randomUUID(), title: body.title, status: 'DRAFT', verificationAttempts: 0, fields: body.fields || [], errors: [], createdAt: new Date().toISOString(), updatedAt: new Date().toISOString() };
    reports.set(report.reportId, report);
    return send(res, 200, report);
  }
  const reportMatch = path.match(/^\/api\/v1\/research\/reports\/([^/]+)(?:\/submit)?$/);
  if (reportMatch) {
    const report = reports.get(reportMatch[1]);
    if (!report) return send(res, 404, { code: 'REPORT_NOT_FOUND', message: 'report not found', requestId: 'mock' });
    if (method === 'GET') return send(res, 200, report);
    if (path.endsWith('/submit') && method === 'POST') {
      if (report.verificationAttempts >= 3) { report.status = 'HUMAN_REVIEW'; report.errors = ['human review required: automatic verification attempts exhausted']; return send(res, 200, report); }
      report.verificationAttempts += 1;
      const errors = [];
      for (const f of report.fields) {
        if (!f.citationIds?.length) errors.push(`field '${f.name}': missing citations; add at least one [E-number]`);
        else for (const cid of f.citationIds) if (!evidenceById.has(cid)) errors.push(`field '${f.name}': unknown citation '${cid}'; replace it with an existing evidence id`);
      }
      report.errors = errors;
      report.status = errors.length === 0 ? 'VERIFIED' : (report.verificationAttempts >= 3 ? 'HUMAN_REVIEW' : 'DRAFT');
      return send(res, 200, report);
    }
  }
  return send(res, 404, { code: 'AGENT_NOT_FOUND', message: 'resource not found', requestId: 'mock' });
});

const port = Number(process.env.MOCK_RESEARCH_PORT || 18081);
server.listen(port, () => console.log(`mock research contract server on ${port}`));
