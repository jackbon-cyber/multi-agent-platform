// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\OrchestrationRunPage.test.tsx
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { OrchestrationRunPage } from "./OrchestrationRunPage";

/** 编排页测试：策略可选、按行任务提交、聚合结果与事件展示。 */
describe("编排运行页", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    localStorage.clear();
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  function jsonResponse(body: unknown, status = 200) {
    return new Response(JSON.stringify(body), {
      status,
      headers: { "Content-Type": "application/json" },
    });
  }

  it("提交编排后展示聚合结果与事件", async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse({
        items: [{ id: "def-1", name: "agent-a", description: null, createdAt: "t", updatedAt: "t" }],
        nextCursor: null,
      }))
      .mockResolvedValueOnce(jsonResponse({ strategies: ["SEQUENTIAL", "PARALLEL", "HANDOFF"] }))
      .mockResolvedValueOnce(jsonResponse({
        id: "sess-1", definitionId: "def-1", versionNumber: 1, state: "ACTIVE", createdAt: "t",
      }, 201))
      .mockResolvedValueOnce(jsonResponse({
        runId: "run-1", sessionId: "sess-1", strategy: "SEQUENTIAL", status: "COMPLETED",
        outcomes: [{ taskId: "task-1", output: "done", timedOut: false, cancelled: false }],
        aggregatedOutput: "done", createdAt: "t",
      }))
      .mockResolvedValueOnce(jsonResponse({
        events: [
          { sequence: 2, type: "RUN_AGGREGATED", content: "done", createdAt: "t" },
          { sequence: 1, type: "SUBTASK_DISPATCHED", content: "task", createdAt: "t" },
        ],
      }));

    render(<OrchestrationRunPage />);

    await userEvent.click(await screen.findByRole("combobox", { name: "选择智能体" }));
    await userEvent.click(await screen.findByTitle("agent-a"));
    await userEvent.click(screen.getByRole("button", { name: "创建会话" }));
    await screen.findByText(/sess-1/);

    await userEvent.click(screen.getByRole("combobox", { name: "编排策略" }));
    await userEvent.click(await screen.findByTitle("PARALLEL"));
    await userEvent.type(screen.getByLabelText("任务输入"), "first\nsecond");
    await userEvent.click(screen.getByRole("button", { name: "运行编排" }));

    await screen.findByText(/运行结果 run-1/);
    expect(screen.getAllByText("done").length).toBeGreaterThan(0);
    expect(screen.getByText("SUBTASK_DISPATCHED")).toBeInTheDocument();

    const runCall = fetchMock.mock.calls.find(
      (call) => String(call[0]).includes("orchestration/runs"),
    );
    expect(runCall).toBeDefined();
    expect(JSON.parse(String(runCall?.[1]?.body))).toMatchObject({ strategy: "PARALLEL" });
  });
});
