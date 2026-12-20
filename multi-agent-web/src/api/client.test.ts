// d:\myproject\multi-agent-platform\multi-agent-web\src\api\client.test.ts
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { api, saveApiKey } from "./client";

/**
 * 客户端测试：重点不是 happy path，而是两类容易在生产里炸掉的输入：
 * 后端错误信封，以及根本不是信封的响应（代理页面、网络中断）。
 */
describe("api client", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    localStorage.clear();
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
    return new Response(JSON.stringify(body), {
      status,
      headers: { "Content-Type": "application/json", ...headers },
    });
  }

  it("注入 API key 请求头", async () => {
    saveApiKey("tenant-b-key");
    fetchMock.mockResolvedValue(jsonResponse({ items: [], nextCursor: null }));

    await api.listAgents(null);

    const [, init] = fetchMock.mock.calls[0];
    expect((init.headers as Record<string, string>)["X-API-Key"]).toBe("tenant-b-key");
  });

  it("解析后端错误信封", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: "DUPLICATE_AGENT_NAME", message: "exists", requestId: "req-1" }, 409)
    );

    const result = await api.createAgent("dup", "x");

    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error.code).toBe("DUPLICATE_AGENT_NAME");
      expect(result.error.requestId).toBe("req-1");
      expect(result.error.status).toBe(409);
    }
  });

  it("非信封响应归一为 CLIENT_UNEXPECTED 并保留状态码", async () => {
    fetchMock.mockResolvedValue(new Response("<html>bad gateway</html>", { status: 502 }));

    const result = await api.listAgents(null);

    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error.code).toBe("CLIENT_UNEXPECTED");
      expect(result.error.status).toBe(502);
    }
  });

  it("网络失败不抛异常而是返回可展示的错误", async () => {
    fetchMock.mockRejectedValue(new Error("connection refused"));

    const result = await api.listAgents(null);

    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error.code).toBe("CLIENT_NETWORK_ERROR");
      expect(result.error.message).toContain("connection refused");
    }
  });

  it("成功响应返回数据", async () => {
    fetchMock.mockResolvedValue(jsonResponse({ items: [{ id: "a1", name: "n" }], nextCursor: "c1" }));

    const result = await api.listAgents(null);

    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(result.data.items).toHaveLength(1);
      expect(result.data.nextCursor).toBe("c1");
    }
  });
});
