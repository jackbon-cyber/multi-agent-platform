// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\ResearchWorkbenchPage.test.tsx
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ResearchWorkbenchPage } from "./ResearchWorkbenchPage";
import { App } from "../App";

/**
 * 研究工作台测试。全部按 URL 分发 Mock（而非顺序队列），因为领取任务后页面会启动
 * 3 秒轮询，顺序队列会被轮询请求错位吃掉——这正是真实页面行为，测试必须如实建模。
 */
describe("研究工作台", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    localStorage.clear();
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => { vi.unstubAllGlobals(); });

  function jsonResponse(body: unknown, status = 200) {
    return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
  }

  const baseTask = {
    taskId: "task-1", question: "是否满足标准？", status: "RUNNING", currentStep: "",
    leaseOwner: "browser-worker", heartbeatAt: null, appliedSteps: [] as string[], createdAt: "t", updatedAt: "t",
  };

  /** 按 URL 路由的通用 Mock；各用例在此基础上覆盖检索/报告形状。 */
  function routeByUrl(overrides: {
    searchBody?: unknown;
    evidenceBody?: unknown;
    reportBody?: unknown;
  } = {}) {
    fetchMock.mockImplementation(async (url: string) => {
      const u = String(url);
      if (u.includes("/capabilities")) return jsonResponse({ enabled: ["graph-harness-research"] });
      if (u.includes("/research/documents")) return jsonResponse([]);
      if (u.includes("/research/evidence/")) {
        return jsonResponse(overrides.evidenceBody ?? {
          evidenceId: "E1", chunkId: "c1", documentId: "d1", fileName: "spec.md", headingPath: "背景",
          excerpt: "X200 满足标准", positionStart: 0, positionEnd: 10, modality: "text",
        });
      }
      if (u.endsWith("/research/search") || u.includes("/research/search")) {
        return jsonResponse(overrides.searchBody ?? [{
          chunk: { chunkId: "c1", documentId: "d1", headingPath: "背景", content: "X200 满足标准", positionStart: 0, positionEnd: 10, modality: "text", tableHeader: "", chunkIndex: 0 },
          evidenceId: "E1", keywordRank: 1, vectorRank: 1, graphRank: 0, fusedScore: 0.03,
        }]);
      }
      if (u.includes("/research/reports/") && u.endsWith("/submit")) {
        return jsonResponse(overrides.reportBody ?? {
          reportId: "r1", title: "研究报告", status: "DRAFT", verificationAttempts: 1,
          fields: [{ name: "background", content: "尚无证据引用", citationIds: [] }],
          errors: ["field 'background': missing citations; add at least one [E-number]"],
          createdAt: "t", updatedAt: "t",
        });
      }
      if (u.includes("/research/reports")) {
        return jsonResponse({ reportId: "r1", title: "研究报告", status: "DRAFT", verificationAttempts: 0, fields: [], errors: [], createdAt: "t", updatedAt: "t" });
      }
      if (u.includes("/research/tasks/") && u.endsWith("/claim")) {
        return jsonResponse({ claimed: true, task: baseTask });
      }
      if (u.includes("/research/tasks/")) return jsonResponse(baseTask);
      if (u.includes("/research/tasks")) return jsonResponse({ ...baseTask, status: "PENDING", leaseOwner: null });
      if (u.includes("/agents")) return jsonResponse({ items: [], nextCursor: null });
      return jsonResponse({});
    });
  }

  it("创建并领取任务后展示运行状态", async () => {
    routeByUrl();
    render(<ResearchWorkbenchPage />);
    await userEvent.type(screen.getByLabelText("研究问题"), "是否满足标准？");
    await userEvent.click(screen.getByRole("button", { name: "创建并领取任务" }));
    await screen.findByText("RUNNING");
    expect(fetchMock.mock.calls.some((c) => String(c[0]).includes("/research/tasks/task-1/claim"))).toBe(true);
  });

  it("检索命中证据并可打开证据抽屉", async () => {
    routeByUrl();
    render(<ResearchWorkbenchPage />);
    await userEvent.type(screen.getByLabelText("检索查询"), "X200");
    // antd 在两个汉字按钮文字间自动插入空格，可访问名为“检 索”，用正则匹配。
    await userEvent.click(screen.getByRole("button", { name: /^检\s*索$/ }));
    await userEvent.click(await screen.findByRole("button", { name: "E1" }));
    // 同一文本同时出现在结果表格与证据抽屉中，用多元素断言避免 findByText 多匹配歧义。
    const matches = await screen.findAllByText(/X200 满足标准/);
    expect(matches.length).toBeGreaterThanOrEqual(2);
  });

  it("报告核验失败时定位字段错误", async () => {
    routeByUrl();
    render(<ResearchWorkbenchPage />);
    await userEvent.type(screen.getByLabelText("研究问题"), "问题？");
    await userEvent.click(screen.getByRole("button", { name: "创建并领取任务" }));
    await screen.findByText("RUNNING");
    await userEvent.click(screen.getByRole("button", { name: "生成并核验报告" }));
    await screen.findByText(/background/);
  });

  it("能力未启用时不显示研究工作台入口", async () => {
    fetchMock.mockImplementation(async (url: string) => {
      if (String(url).includes("/capabilities")) return jsonResponse({ enabled: ["multi-agent-orchestration"] });
      if (String(url).includes("/agents")) return jsonResponse({ items: [], nextCursor: null });
      return jsonResponse({});
    });
    render(<App />);
    await waitFor(() => expect(screen.queryByRole("menuitem", { name: /研究工作台/ })).not.toBeInTheDocument());
  });

  it("能力启用时显示研究工作台入口", async () => {
    routeByUrl();
    render(<App />);
    expect(await screen.findByRole("menuitem", { name: /研究工作台/ })).toBeInTheDocument();
  });
});
