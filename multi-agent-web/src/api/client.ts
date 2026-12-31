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
  CapabilityList,
  EvidenceView,
  GraphCandidate,
  Hit,
  ReportField,
  ResearchChunk,
  ResearchDocument,
  ResearchReport,
  ResearchTask,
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
    const isFormData = typeof FormData !== "undefined" && init?.body instanceof FormData;
    response = await fetch(`${API_BASE}${path}`, {
      ...init,
      headers: {
        ...(isFormData ? {} : { "Content-Type": "application/json" }),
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

  listCapabilities(): Promise<ApiResult<CapabilityList>> {
    return request<CapabilityList>("/capabilities");
  },

  listResearchDocuments(): Promise<ApiResult<ResearchDocument[]>> {
    return request<ResearchDocument[]>("/research/documents");
  },

  ingestResearchText(fileName: string, content: string): Promise<ApiResult<{ document: ResearchDocument; chunkCount: number }>> {
    return request<{ document: ResearchDocument; chunkCount: number }>("/research/documents/text", {
      method: "POST",
      body: JSON.stringify({ fileName, content }),
    });
  },

  searchResearch(query: string, topK = 5): Promise<ApiResult<Hit[]>> {
    return request<Hit[]>("/research/search", {
      method: "POST",
      body: JSON.stringify({ query, topK }),
    });
  },

  getResearchEvidence(evidenceId: string): Promise<ApiResult<EvidenceView>> {
    return request<EvidenceView>(`/research/evidence/${encodeURIComponent(evidenceId)}`);
  },

  createResearchTask(question: string): Promise<ApiResult<ResearchTask>> {
    return request<ResearchTask>("/research/tasks", {
      method: "POST",
      body: JSON.stringify({ question }),
    });
  },

  getResearchTask(taskId: string): Promise<ApiResult<ResearchTask>> {
    return request<ResearchTask>(`/research/tasks/${encodeURIComponent(taskId)}`);
  },

  claimResearchTask(taskId: string, owner: string): Promise<ApiResult<{ claimed: boolean; task: ResearchTask }>> {
    return request<{ claimed: boolean; task: ResearchTask }>(`/research/tasks/${encodeURIComponent(taskId)}/claim`, {
      method: "POST",
      body: JSON.stringify({ owner }),
    });
  },

  pauseResearchTask(taskId: string): Promise<ApiResult<ResearchTask>> {
    return request<ResearchTask>(`/research/tasks/${encodeURIComponent(taskId)}/pause`, { method: "POST" });
  },

  resumeResearchTask(taskId: string): Promise<ApiResult<ResearchTask>> {
    return request<ResearchTask>(`/research/tasks/${encodeURIComponent(taskId)}/resume`, { method: "POST" });
  },

  cancelResearchTask(taskId: string): Promise<ApiResult<ResearchTask>> {
    return request<ResearchTask>(`/research/tasks/${encodeURIComponent(taskId)}/cancel`, { method: "POST" });
  },

  listGraphCandidates(taskId?: string): Promise<ApiResult<GraphCandidate[]>> {
    const suffix = taskId ? `?taskId=${encodeURIComponent(taskId)}` : "";
    return request<GraphCandidate[]>(`/research/graph/candidates${suffix}`);
  },

  getGraphCommunities(): Promise<ApiResult<Record<string, string>>> {
    return request<Record<string, string>>("/research/graph/communities");
  },

  extractGraph(taskId: string): Promise<ApiResult<GraphCandidate[]>> {
    return request<GraphCandidate[]>(`/research/tasks/${encodeURIComponent(taskId)}/extract`, { method: "POST" });
  },

  reviewGraphCandidate(candidateId: string, decision: string, mergeTargetId?: string): Promise<ApiResult<GraphCandidate>> {
    return request<GraphCandidate>(`/research/graph/candidates/${encodeURIComponent(candidateId)}/review`, {
      method: "POST",
      body: JSON.stringify({ decision, mergeTargetId: mergeTargetId ?? null }),
    });
  },

  createResearchReport(title: string, fields: ReportField[]): Promise<ApiResult<ResearchReport>> {
    return request<ResearchReport>("/research/reports", {
      method: "POST",
      body: JSON.stringify({ title, fields }),
    });
  },

  submitResearchReport(reportId: string): Promise<ApiResult<ResearchReport>> {
    return request<ResearchReport>(`/research/reports/${encodeURIComponent(reportId)}/submit`, { method: "POST" });
  },

  ingestResearchFile(file: File): Promise<ApiResult<{ document: ResearchDocument; chunkCount: number }>> {
    const form = new FormData();
    form.append("file", file);
    return request("/research/documents", { method: "POST", body: form });
  },

  listResearchChunks(documentId: string): Promise<ApiResult<ResearchChunk[]>> {
    return request<ResearchChunk[]>(`/research/documents/${encodeURIComponent(documentId)}/chunks`);
  },

  async downloadResearchOriginal(documentId: string): Promise<ApiResult<Blob>> {
    try {
      const response = await fetch(`${API_BASE}/research/documents/${encodeURIComponent(documentId)}/original`, {
        headers: { "X-API-Key": currentApiKey() },
      });
      if (!response.ok) {
        return { ok: false, error: { code: "CLIENT_UNEXPECTED", message: `unexpected response (HTTP ${response.status})`, requestId: response.headers.get("X-Request-Id") ?? "", status: response.status } };
      }
      return { ok: true, data: await response.blob() };
    } catch (cause) {
      return { ok: false, error: { code: "CLIENT_NETWORK_ERROR", message: cause instanceof Error ? cause.message : String(cause), requestId: "" } };
    }
  },

  heartbeatResearchTask(taskId: string, owner: string): Promise<ApiResult<ResearchTask>> {
    return request<ResearchTask>(`/research/tasks/${encodeURIComponent(taskId)}/heartbeat`, {
      method: "POST", body: JSON.stringify({ owner }),
    });
  },

  applyResearchStep(taskId: string, owner: string, stepKey: string): Promise<ApiResult<{ applied: boolean }>> {
    return request<{ applied: boolean }>(`/research/tasks/${encodeURIComponent(taskId)}/apply-step`, {
      method: "POST", body: JSON.stringify({ owner, stepKey }),
    });
  },

  async *streamResearchChat(question: string, topK = 5): AsyncGenerator<{ event: string; data: unknown }> {
    const response = await fetch(`${API_BASE}/research/chat/stream`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-API-Key": currentApiKey() },
      body: JSON.stringify({ question, topK }),
    });
    if (!response.ok || !response.body) {
      throw new Error(`chat stream failed (HTTP ${response.status})`);
    }
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      let idx: number;
      while ((idx = buffer.indexOf("\n\n")) >= 0) {
        const block = buffer.slice(0, idx);
        buffer = buffer.slice(idx + 2);
        let event = "message";
        const dataLines: string[] = [];
        for (const line of block.split("\n")) {
          if (line.startsWith("event:")) event = line.slice(6).trim();
          else if (line.startsWith("data:")) dataLines.push(line.slice(5).trim());
        }
        if (dataLines.length) {
          const raw = dataLines.join("\n");
          try { yield { event, data: JSON.parse(raw) }; } catch { yield { event, data: raw }; }
        }
      }
    }
  },
};
