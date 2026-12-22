// d:\myproject\multi-agent-platform\multi-agent-web\src\api\client.ts
import type {
  AgentDefinition,
  AgentPage,
  AgentVersion,
  CreateAgentResponse,
  ErrorResponse,
  Session,
  SessionEvent,
  TurnResponse,
  OrchestrationRun,
  OrchestrationStrategy,
} from "./types";

/** 后端错误码；非信封响应归一为 CLIENT_UNEXPECTED。 */
export interface ApiError {
  code: string;
  message: string;
  requestId: string;
  status?: number;
}

/** 显式成功/失败，调用方无法忘记处理失败分支。 */
export type ApiResult<T> = { ok: true; data: T } | { ok: false; error: ApiError };

const API_KEY_STORAGE_KEY = "map.apiKey";
const DEFAULT_API_KEY = import.meta.env.VITE_API_KEY ?? "dev-tenant-a-key";
const API_BASE = "/api/v1";

/** 读取当前 API key：开发者输入优先，其次构建期配置。 */
export function currentApiKey(): string {
  const stored = localStorage.getItem(API_KEY_STORAGE_KEY);
  return stored && stored.trim() !== "" ? stored : DEFAULT_API_KEY;
}

/** 保存 API key。 */
export function saveApiKey(apiKey: string): void {
  localStorage.setItem(API_KEY_STORAGE_KEY, apiKey);
}

async function request<T>(path: string, init?: RequestInit): Promise<ApiResult<T>> {
  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      ...init,
      headers: {
        "Content-Type": "application/json",
        "X-API-Key": currentApiKey(),
        ...(init?.headers ?? {}),
      },
    });
  } catch (cause) {
    // 网络层失败不会有信封，但也不能让页面崩溃：给出可展示的失败原因。
    return {
      ok: false,
      error: {
        code: "CLIENT_NETWORK_ERROR",
        message: cause instanceof Error ? cause.message : String(cause),
        requestId: "",
      },
    };
  }

  const requestId = response.headers.get("X-Request-Id") ?? "";

  if (response.status === 204) {
    return { ok: true, data: undefined as T };
  }

  const text = await response.text();
  let parsed: unknown = null;
  try {
    parsed = text ? JSON.parse(text) : null;
  } catch {
    parsed = null;
  }

  if (!response.ok) {
    if (isErrorResponse(parsed)) {
      return {
        ok: false,
        error: {
          code: parsed.code,
          message: parsed.message,
          requestId: parsed.requestId || requestId,
          status: response.status,
        },
      };
    }
    // 代理返回的 HTML 或空体：保留状态码，避免页面拿到 undefined 后崩。
    return {
      ok: false,
      error: {
        code: "CLIENT_UNEXPECTED",
        message: `unexpected response (HTTP ${response.status})`,
        requestId,
        status: response.status,
      },
    };
  }

  return { ok: true, data: parsed as T };
}

function isErrorResponse(value: unknown): value is ErrorResponse {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  return typeof candidate.code === "string" && typeof candidate.message === "string";
}

export const api = {
  listAgents(cursor: string | null, pageSize = 20): Promise<ApiResult<AgentPage>> {
    const params = new URLSearchParams({ pageSize: String(pageSize) });
    if (cursor) {
      params.set("cursor", cursor);
    }
    return request<AgentPage>(`/agents?${params.toString()}`);
  },

  createAgent(name: string, instruction: string, description?: string): Promise<ApiResult<CreateAgentResponse>> {
    return request<CreateAgentResponse>("/agents", {
      method: "POST",
      body: JSON.stringify({ name, instruction, description }),
    });
  },

  getAgent(id: string): Promise<ApiResult<AgentDefinition>> {
    return request<AgentDefinition>(`/agents/${encodeURIComponent(id)}`);
  },

  appendVersion(definitionId: string, instruction: string): Promise<ApiResult<AgentVersion>> {
    return request<AgentVersion>(`/agents/${encodeURIComponent(definitionId)}/versions`, {
      method: "POST",
      body: JSON.stringify({ instruction }),
    });
  },

  getVersion(definitionId: string, versionNumber: number): Promise<ApiResult<AgentVersion>> {
    return request<AgentVersion>(
      `/agents/${encodeURIComponent(definitionId)}/versions/${versionNumber}`
    );
  },

  createSession(definitionId: string, versionNumber: number): Promise<ApiResult<Session>> {
    return request<Session>("/sessions", {
      method: "POST",
      body: JSON.stringify({ definitionId, versionNumber }),
    });
  },

  sendTurn(sessionId: string, message: string): Promise<ApiResult<TurnResponse>> {
    return request<TurnResponse>(`/sessions/${encodeURIComponent(sessionId)}/turns`, {
      method: "POST",
      body: JSON.stringify({ message }),
    });
  },

  listEvents(sessionId: string): Promise<ApiResult<{ events: SessionEvent[] }>> {
    return request<{ events: SessionEvent[] }>(`/sessions/${encodeURIComponent(sessionId)}/events`);
  },

  terminateSession(sessionId: string): Promise<ApiResult<Session>> {
    return request<Session>(`/sessions/${encodeURIComponent(sessionId)}/terminate`, { method: "POST" });
  },

  listStrategies(): Promise<ApiResult<{ strategies: OrchestrationStrategy[] }>> {
    return request<{ strategies: OrchestrationStrategy[] }>("/orchestration/strategies");
  },

  runOrchestration(
    sessionId: string,
    definitionId: string,
    versionNumber: number,
    strategy: OrchestrationStrategy,
    input: string,
  ): Promise<ApiResult<OrchestrationRun>> {
    // 编排结果按运行聚合返回；逐事件过程通过 listEvents 查询同一会话事件流。
    return request<OrchestrationRun>(`/sessions/${encodeURIComponent(sessionId)}/orchestration/runs`, {
      method: "POST",
      body: JSON.stringify({ definitionId, versionNumber, strategy, input }),
    });
  },
};
