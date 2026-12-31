#!/usr/bin/env node
// d:\myproject\multi-agent-platform\scripts\verify-e2e.js
//
// 真实端口端到端验证：启动应用后，按开发者的实际操作顺序走一遍，
// 每一步都断言外部可观察结果。单元测试证明各零件对，这个脚本证明它们串起来也对。

const http = require("http");

const PORT = process.env.MAP_PORT || 8080;
const API_KEY = "dev-tenant-a-key";
const OTHER_TENANT_KEY = "dev-tenant-b-key";

let failures = 0;

function check(condition, description, detail) {
  if (condition) {
    console.log(`  PASS  ${description}`);
  } else {
    failures += 1;
    console.log(`  FAIL  ${description}${detail ? ` -> ${detail}` : ""}`);
  }
}

function request(method, path, body, headers) {
  return new Promise((resolve, reject) => {
    const payload = body === undefined ? null : Buffer.from(JSON.stringify(body), "utf8");
    const requestHeaders = Object.assign({}, headers || {});
    if (payload) {
      requestHeaders["Content-Type"] = "application/json";
      requestHeaders["Content-Length"] = payload.length;
    }
    const req = http.request(
      { host: "127.0.0.1", port: PORT, path, method, headers: requestHeaders },
      (res) => {
        let data = "";
        res.on("data", (chunk) => (data += chunk));
        res.on("end", () => {
          let parsed = null;
          try {
            parsed = data ? JSON.parse(data) : null;
          } catch (ignored) {
            parsed = data;
          }
          resolve({ status: res.statusCode, headers: res.headers, body: parsed, raw: data });
        });
      }
    );
    req.on("error", reject);
    if (payload) {
      req.write(payload);
    }
    req.end();
  });
}

async function waitUntilReady(timeoutMillis) {
  const deadline = Date.now() + timeoutMillis;
  while (Date.now() < deadline) {
    try {
      const res = await request("GET", "/healthz");
      if (res.status === 200) {
        return true;
      }
    } catch (ignored) {
      // 还没起来，继续等。
    }
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  return false;
}

async function main() {
  console.log(`E2E against http://127.0.0.1:${PORT}`);

  check(await waitUntilReady(60_000), "服务在超时内就绪 (/healthz)");

  console.log("\n[1] 无需凭证的探活与指标");
  const health = await request("GET", "/healthz");
  check(health.status === 200, "/healthz 返回 200", health.status);
  const ready = await request("GET", "/ready");
  check(ready.status === 200 && ready.body.status === "UP", "/ready 返回 UP", ready.raw);
  const metricsEmpty = await request("GET", "/metrics");
  check(metricsEmpty.status === 200, "/metrics 返回 200", metricsEmpty.status);

  console.log("\n[2] 无凭证访问业务接口必须 401");
  const unauthorized = await request("GET", "/api/v1/agents");
  check(unauthorized.status === 401, "缺少 API key 返回 401", unauthorized.status);
  check(
    unauthorized.body && unauthorized.body.code === "UNAUTHORIZED",
    "错误码为 UNAUTHORIZED",
    JSON.stringify(unauthorized.body)
  );

  console.log("\n[3] 创建智能体定义");
  const agentName = `e2e-agent-${Date.now()}`;
  const created = await request(
    "POST",
    "/api/v1/agents",
    { name: agentName, description: "e2e", instruction: "be concise" },
    { "X-API-Key": API_KEY }
  );
  check(created.status === 201, "创建返回 201", created.status);
  const definitionId = created.body && created.body.definition && created.body.definition.id;
  check(!!definitionId, "响应包含定义标识", JSON.stringify(created.body));
  check(created.body.version.versionNumber === 1, "自动产生版本 1", created.body.version.versionNumber);

  console.log("\n[4] 重名必须 409");
  const duplicate = await request(
    "POST",
    "/api/v1/agents",
    { name: agentName, instruction: "x" },
    { "X-API-Key": API_KEY }
  );
  check(duplicate.status === 409 && duplicate.body.code === "DUPLICATE_AGENT_NAME", "重名返回 409", duplicate.status);

  console.log("\n[5] 发布版本 2，版本 1 内容不变");
  const v2 = await request(
    "POST",
    `/api/v1/agents/${definitionId}/versions`,
    { instruction: "be verbose" },
    { "X-API-Key": API_KEY }
  );
  check(v2.status === 201 && v2.body.versionNumber === 2, "版本 2 已创建", v2.status);
  const v1 = await request("GET", `/api/v1/agents/${definitionId}/versions/1`, undefined, { "X-API-Key": API_KEY });
  check(v1.body.instruction === "be concise", "版本 1 内容未被改写", v1.body.instruction);

  console.log("\n[6] 跨租户读取必须 404 且不泄露内容");
  const crossTenant = await request("GET", `/api/v1/agents/${definitionId}`, undefined, {
    "X-API-Key": OTHER_TENANT_KEY,
    "X-Tenant-Id": "tenant-a",
  });
  check(crossTenant.status === 404, "B 租户读取 A 的定义返回 404", crossTenant.status);
  check(!crossTenant.raw.includes(agentName), "响应不回显 A 租户资源", crossTenant.raw);

  console.log("\n[7] 创建会话并执行一轮");
  const session = await request(
    "POST",
    "/api/v1/sessions",
    { definitionId, versionNumber: 1 },
    { "X-API-Key": API_KEY }
  );
  check(session.status === 201, "会话创建返回 201", session.status);
  const sessionId = session.body.id;

  const turn = await request(
    "POST",
    `/api/v1/sessions/${sessionId}/turns`,
    { message: "hello e2e" },
    { "X-API-Key": API_KEY }
  );
  check(turn.status === 200, "轮次执行返回 200", turn.status);
  check(turn.body.reply && turn.body.reply.includes("version=1"), "轮次使用会话绑定的版本 1", turn.body.reply);
  check(turn.body.modelName === "deterministic-stub", "阶段 0 使用确定性桩模型", turn.body.modelName);

  console.log("\n[8] 空消息必须 400");
  const emptyMessage = await request(
    "POST",
    `/api/v1/sessions/${sessionId}/turns`,
    { message: "   " },
    { "X-API-Key": API_KEY }
  );
  check(emptyMessage.status === 400, "空消息返回 400", emptyMessage.status);

  console.log("\n[9] 事件按序可读");
  const events = await request("GET", `/api/v1/sessions/${sessionId}/events`, undefined, { "X-API-Key": API_KEY });
  const types = events.body.events.map((event) => event.type);
  check(events.status === 200, "读取事件返回 200", events.status);
  check(
    JSON.stringify(types) === JSON.stringify(["SESSION_CREATED", "USER_MESSAGE", "ASSISTANT_MESSAGE"]),
    "事件顺序正确",
    JSON.stringify(types)
  );

  console.log("\n[10] 终止后拒绝轮次，重复终止幂等");
  const terminated = await request("POST", `/api/v1/sessions/${sessionId}/terminate`, undefined, {
    "X-API-Key": API_KEY,
  });
  check(terminated.body.state === "TERMINATED", "会话已终止", JSON.stringify(terminated.body));
  const again = await request("POST", `/api/v1/sessions/${sessionId}/terminate`, undefined, { "X-API-Key": API_KEY });
  check(again.status === 200 && again.body.state === "TERMINATED", "重复终止仍返回 200", again.status);
  const afterTerminate = await request(
    "POST",
    `/api/v1/sessions/${sessionId}/turns`,
    { message: "still there?" },
    { "X-API-Key": API_KEY }
  );
  check(afterTerminate.status === 409 && afterTerminate.body.code === "SESSION_TERMINATED", "终止后轮次返回 409", afterTerminate.status);

  console.log("\n[11] 多智能体编排：策略目录、三种策略与事件顺序");
  const strategies = await request("GET", "/api/v1/orchestration/strategies", undefined, { "X-API-Key": API_KEY });
  check(
    strategies.status === 200
      && JSON.stringify(strategies.body.strategies) === JSON.stringify(["SEQUENTIAL", "PARALLEL", "HANDOFF"]),
    "策略目录包含三种策略",
    JSON.stringify(strategies.body)
  );

  for (const strategy of ["SEQUENTIAL", "PARALLEL", "HANDOFF"]) {
    const orchestrationSession = await request(
      "POST",
      "/api/v1/sessions",
      { definitionId, versionNumber: 1 },
      { "X-API-Key": API_KEY }
    );
    check(orchestrationSession.status === 201, `${strategy} 编排会话创建成功`, orchestrationSession.status);
    const orchestrationSessionId = orchestrationSession.body.id;
    const run = await request(
      "POST",
      `/api/v1/sessions/${orchestrationSessionId}/orchestration/runs`,
      { definitionId, versionNumber: 1, strategy, input: "first task\nsecond task" },
      { "X-API-Key": API_KEY }
    );
    check(
      run.status === 200 && run.body.status === "COMPLETED" && run.body.outcomes.length === 2,
      `${strategy} 编排运行完成且含两个子任务`,
      JSON.stringify(run.body)
    );
    const readRun = await request(
      "GET",
      `/api/v1/orchestration/runs/${run.body.runId}`,
      undefined,
      { "X-API-Key": API_KEY }
    );
    check(
      readRun.status === 200 && readRun.body.status === "COMPLETED",
      `${strategy} 运行可按标识查询`,
      JSON.stringify(readRun.body)
    );
    const crossTenantRunRead = await request(
      "GET",
      `/api/v1/orchestration/runs/${run.body.runId}`,
      undefined,
      { "X-API-Key": OTHER_TENANT_KEY }
    );
    check(crossTenantRunRead.status === 404, `${strategy} 跨租户读取运行返回 404`, crossTenantRunRead.status);
    const cancelRun = await request(
      "POST",
      `/api/v1/orchestration/runs/${run.body.runId}/cancel`,
      undefined,
      { "X-API-Key": API_KEY }
    );
    check(cancelRun.status === 200, `${strategy} 已完成运行取消幂等`, cancelRun.status);
    const runEvents = await request(
      "GET",
      `/api/v1/sessions/${orchestrationSessionId}/events`,
      undefined,
      { "X-API-Key": API_KEY }
    );
    const runTypes = runEvents.body.events.map((event) => event.type);
    check(
      runTypes.filter((type) => type === "SUBTASK_DISPATCHED").length === 2
        && runTypes.filter((type) => type === "SUBTASK_COMPLETED").length === 2
        && runTypes[runTypes.length - 1] === "RUN_AGGREGATED",
      `${strategy} 事件包含派发/完成且以汇合结束`,
      JSON.stringify(runTypes)
    );
    if (strategy === "HANDOFF") {
      check(runTypes.includes("HANDOFF_RECORDED"), "HANDOFF 记录转交事件", JSON.stringify(runTypes));
    }
    const crossTenantRun = await request(
      "POST",
      `/api/v1/sessions/${orchestrationSessionId}/orchestration/runs`,
      { definitionId, versionNumber: 1, strategy, input: "task" },
      { "X-API-Key": OTHER_TENANT_KEY }
    );
    check(crossTenantRun.status === 404, `${strategy} 跨租户运行返回 404`, crossTenantRun.status);
  }

  console.log("\n[12] 未启用的可选能力返回 501");
  const capability = await request("GET", "/api/v1/capabilities/semantic-context", undefined, { "X-API-Key": API_KEY });
  check(capability.status === 501 && capability.body.code === "CAPABILITY_NOT_ENABLED", "未装配插件返回 501", capability.status);

  console.log("\n[13] 指标已记录且标签有界");
  const metrics = await request("GET", "/metrics");
  check(metrics.raw.includes("map_http_requests_total"), "指标包含请求计数");
  check(metrics.raw.includes('route="/api/v1/agents/{id}"'), "路由使用模板而非真实路径");
  check(!metrics.raw.includes(agentName), "用户数据未进入标签", agentName);
  check(metrics.raw.includes('outcome="client_error"'), "失败请求被记为错误结果");

  console.log("\n[14] GraphHarness 研究能力（可选，需 MAP_GRAPH_HARNESS_ENABLED=true）");
  const researchDocs = await request("GET", "/api/v1/research/documents", undefined, { "X-API-Key": API_KEY });
  if (researchDocs.status === 404) {
    check(true, "能力未启用时研究端点未装配（404）");
  } else {
    check(researchDocs.status === 200, "研究端点已装配", researchDocs.status);
    const ingest = await request(
      "POST",
      "/api/v1/research/documents/text",
      { fileName: "验收规格.md", content: "# 背景\nX200 设备浪涌防护满足标准要求，电源电压 400V。" },
      { "X-API-Key": API_KEY }
    );
    check(ingest.status === 200 && ingest.body.chunkCount >= 1, "文本摄入生成块", JSON.stringify(ingest.body));
    const documentId = ingest.body.document.id;
    const search = await request(
      "POST",
      "/api/v1/research/search",
      { query: "X200 浪涌 400V", topK: 5 },
      { "X-API-Key": API_KEY }
    );
    check(search.status === 200 && search.body.length >= 1 && /^E\d+$/.test(search.body[0].evidenceId), "混合检索返回稳定 E 编号", JSON.stringify(search.body));
    const evidenceId = search.body[0].evidenceId;
    const evidence = await request("GET", `/api/v1/research/evidence/${evidenceId}`, undefined, { "X-API-Key": API_KEY });
    check(evidence.status === 200 && evidence.body.excerpt.includes("X200"), "证据可回溯原文", JSON.stringify(evidence.body));
    const original = await request("GET", `/api/v1/research/documents/${documentId}/original`, undefined, { "X-API-Key": API_KEY });
    check(original.status === 200 && original.raw.includes("X200"), "原文下载返回真实字节", original.status);
    check(
      String(original.headers["content-disposition"] || "").includes("filename*"),
      "原文下载使用 RFC 5987 文件名头",
      original.headers["content-disposition"]
    );
    const task = await request("POST", "/api/v1/research/tasks", { question: "X200 是否满足标准？" }, { "X-API-Key": API_KEY });
    check(task.status === 200 && task.body.status === "PENDING", "长任务创建并持久化", JSON.stringify(task.body));
    const report = await request(
      "POST",
      "/api/v1/research/reports",
      { title: "验收报告", fields: [{ name: "background", content: "X200 满足标准。", citationIds: [evidenceId] }] },
      { "X-API-Key": API_KEY }
    );
    const submitted = await request("POST", `/api/v1/research/reports/${report.body.reportId}/submit`, undefined, { "X-API-Key": API_KEY });
    check(submitted.status === 200 && submitted.body.status === "VERIFIED", "报告逐字段核验通过", JSON.stringify(submitted.body));
    const crossTenantDocs = await request("GET", `/api/v1/research/documents/${documentId}/chunks`, undefined, { "X-API-Key": OTHER_TENANT_KEY });
    check(crossTenantDocs.status === 404, "跨租户读取研究文档返回 404", crossTenantDocs.status);
  }

  console.log(`\n${failures === 0 ? "E2E PASSED" : `E2E FAILED: ${failures} check(s)`}`);
  process.exit(failures === 0 ? 0 : 1);
}

main().catch((error) => {
  console.error("E2E crashed:", error);
  process.exit(1);
});
