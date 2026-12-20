// d:\myproject\multi-agent-platform\multi-agent-web\src\pages\AgentManagementPage.test.tsx
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AgentManagementPage } from "./AgentManagementPage";

/**
 * 页面级测试：只断言开发者能看到的东西。
 * 内部实现（state 名、组件树）改了就改，这些断言不应该跟着碎。
 */
describe("智能体管理页", () => {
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
    name: "code-reviewer",
    description: "reviews code",
    createdAt: "2026-12-20T00:00:00Z",
    updatedAt: "2026-12-20T00:00:00Z",
  };

  it("展示列表并在空租户时给出空状态", async () => {
    fetchMock.mockResolvedValue(jsonResponse({ items: [], nextCursor: null }));

    render(<AgentManagementPage />);

    expect(await screen.findByText(/当前租户还没有智能体/)).toBeInTheDocument();
  });

  it("展示已有定义", async () => {
    fetchMock.mockResolvedValue(jsonResponse({ items: [definition], nextCursor: null }));

    render(<AgentManagementPage />);

    expect(await screen.findByText("code-reviewer")).toBeInTheDocument();
    expect(screen.getByText("reviews code")).toBeInTheDocument();
  });

  it("加载下一页时不重复已有条目", async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse({ items: [definition], nextCursor: "cursor-1" }))
      // 第二页故意重复返回 def-1，验证去重
      .mockResolvedValueOnce(
        jsonResponse({
          items: [definition, { ...definition, id: "def-2", name: "second-agent" }],
          nextCursor: null,
        })
      );

    render(<AgentManagementPage />);
    await screen.findByText("code-reviewer");

    await userEvent.click(screen.getByRole("button", { name: "加载更多" }));

    expect(await screen.findByText("second-agent")).toBeInTheDocument();
    await waitFor(() => expect(screen.getAllByText("code-reviewer")).toHaveLength(1));
  });

  it("重名错误显示后端错误码并保留输入", async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse({ items: [], nextCursor: null }))
      .mockResolvedValueOnce(
        jsonResponse({ code: "DUPLICATE_AGENT_NAME", message: "exists", requestId: "req-9" }, 409)
      );

    render(<AgentManagementPage />);
    await screen.findByText(/当前租户还没有智能体/);

    const nameInput = screen.getByLabelText("智能体名称");
    await userEvent.type(nameInput, "duplicate");
    await userEvent.type(screen.getByLabelText("智能体指令"), "be strict");
    await userEvent.click(screen.getByRole("button", { name: /创\s*建/ }));

    // antd 的表单校验提示也带 alert 角色，因此按内容而不是按唯一元素断言。
    const alerts = await screen.findAllByRole("alert");
    const alertText = alerts.map((alert) => alert.textContent).join(" ");
    expect(alertText).toContain("DUPLICATE_AGENT_NAME");
    expect(alertText).toContain("req-9");
    expect(nameInput).toHaveValue("duplicate");
  });

  it("空名称不发起请求", async () => {
    fetchMock.mockResolvedValue(jsonResponse({ items: [], nextCursor: null }));

    render(<AgentManagementPage />);
    await screen.findByText(/当前租户还没有智能体/);
    const callsBefore = fetchMock.mock.calls.length;

    await userEvent.click(screen.getByRole("button", { name: /创\s*建/ }));

    expect(await screen.findByText("名称不能为空")).toBeInTheDocument();
    expect(fetchMock.mock.calls.length).toBe(callsBefore);
  });

  it("读取不存在的版本时显示 not-found 而不是空面板", async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse({ items: [definition], nextCursor: null }));

    render(<AgentManagementPage />);
    await screen.findByText("code-reviewer");

    fetchMock.mockResolvedValueOnce(
      jsonResponse({ code: "AGENT_NOT_FOUND", message: "agent version not found", requestId: "req-2" }, 404)
    );
    await userEvent.click(screen.getByRole("button", { name: "查看版本 code-reviewer" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("AGENT_NOT_FOUND");
  });
});
