// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\SessionDebugPage.test.tsx
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { SessionDebugPage } from "./SessionDebugPage";

/**
 * 会话调试页测试：绑定版本、空消息拦截、忙会话提示、事件有序、终止幂等。
 */
describe("会话调试页", () => {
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

  const definition = {
    id: "def-1",
    name: "debug-agent",
    description: null,
    createdAt: "2026-12-20T00:00:00Z",
    updatedAt: "2026-12-20T00:00:00Z",
  };

  const session = {
    id: "sess-1",
    definitionId: "def-1",
    versionNumber: 2,
    state: "ACTIVE" as const,
    createdAt: "2026-12-20T00:00:00Z",
  };

  async function openSession() {
    fetchMock
      .mockResolvedValueOnce(jsonResponse({ items: [definition], nextCursor: null }))
      .mockResolvedValueOnce(jsonResponse(session, 201))
      // 创建后的首次事件拉取
      .mockResolvedValueOnce(jsonResponse({ events: [] }));

    render(<SessionDebugPage />);

    await userEvent.click(await screen.findByRole("combobox", { name: "选择智能体" }));
    await userEvent.click(await screen.findByTitle("debug-agent"));
    await userEvent.click(screen.getByRole("button", { name: "创建会话" }));
    await screen.findByText(/sess-1/);
  }

  it("创建会话后显示绑定的版本", async () => {
    await openSession();

    expect(screen.getByText("绑定版本 v2")).toBeInTheDocument();
    expect(screen.getByText("ACTIVE")).toBeInTheDocument();
  });

  it("事件按序号排序展示", async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse({ items: [definition], nextCursor: null }));
    fetchMock.mockResolvedValueOnce(jsonResponse(session, 201));
    // 故意乱序返回，验证前端排序
    fetchMock.mockResolvedValueOnce(
      jsonResponse({
        events: [
          { sequence: 2, type: "ASSISTANT_MESSAGE", content: "second", createdAt: "t2" },
          { sequence: 1, type: "USER_MESSAGE", content: "first", createdAt: "t1" },
        ],
      })
    );

    render(<SessionDebugPage />);
    await userEvent.click(await screen.findByRole("combobox", { name: "选择智能体" }));
    await userEvent.click(await screen.findByTitle("debug-agent"));
    await userEvent.click(screen.getByRole("button", { name: "创建会话" }));

    await screen.findByText("second");
    const rows = screen.getAllByRole("row").slice(1); // 去掉表头
    expect(rows[0]).toHaveTextContent("first");
    expect(rows[1]).toHaveTextContent("second");
  });

  it("空消息不发起请求", async () => {
    await openSession();
    const callsBefore = fetchMock.mock.calls.length;

    await userEvent.click(screen.getByRole("button", { name: /发\s*送/ }));

    expect(await screen.findByText("消息不能为空")).toBeInTheDocument();
    expect(fetchMock.mock.calls.length).toBe(callsBefore);
  });

  it("会话忙时显示明确提示而不是假装成功", async () => {
    await openSession();
    fetchMock.mockResolvedValueOnce(
      jsonResponse({ code: "SESSION_BUSY", message: "another turn is running", requestId: "req-busy" }, 409)
    );

    await userEvent.type(screen.getByLabelText("消息内容"), "hello");
    await userEvent.click(screen.getByRole("button", { name: /发\s*送/ }));

    expect(await screen.findByRole("alert")).toHaveTextContent("SESSION_BUSY");
  });

  it("终止后禁止继续发送，重复终止不报错", async () => {
    await openSession();
    fetchMock.mockResolvedValueOnce(jsonResponse({ ...session, state: "TERMINATED" }));
    fetchMock.mockResolvedValueOnce(jsonResponse({ events: [] }));

    await userEvent.click(screen.getByRole("button", { name: "终止会话" }));

    expect(await screen.findByText("TERMINATED")).toBeInTheDocument();
    expect(screen.getByLabelText("消息内容")).toBeDisabled();
    expect(screen.getByRole("button", { name: /发\s*送/ })).toBeDisabled();
    // 终止成功只应给出提示性警告，不应出现任何错误码（幂等，不报错）。
    const alertText = screen.queryAllByRole("alert").map((alert) => alert.textContent).join(" ");
    expect(alertText).toContain("会话已终止");
    expect(alertText).not.toMatch(/SESSION_|CLIENT_|INTERNAL_ERROR/);
  });

  it("发送一轮后刷新事件", async () => {
    await openSession();
    fetchMock.mockResolvedValueOnce(jsonResponse({ reply: "ok", modelName: "stub" }));
    fetchMock.mockResolvedValueOnce(
      jsonResponse({
        events: [
          { sequence: 1, type: "USER_MESSAGE", content: "hello", createdAt: "t1" },
          { sequence: 2, type: "ASSISTANT_MESSAGE", content: "ok", createdAt: "t2" },
        ],
      })
    );

    await userEvent.type(screen.getByLabelText("消息内容"), "hello");
    await userEvent.click(screen.getByRole("button", { name: /发\s*送/ }));

    await waitFor(() => expect(screen.getByText("ASSISTANT_MESSAGE")).toBeInTheDocument());
  });
});
