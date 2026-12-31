// d:\myproject\multi-agent-platform\multi-agent-web\src\api\types.ts

/** 镜像 docs/api/openapi.md 的类型声明。后端字段改名时这里必须先改，编译期即可发现不匹配。 */

export interface AgentDefinition {
  id: string;
  name: string;
  description: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AgentVersion {
  versionNumber: number;
  instruction: string;
  createdAt: string;
}

export interface AgentPage {
  items: AgentDefinition[];
  nextCursor: string | null;
}

export interface CreateAgentResponse {
  definition: AgentDefinition;
  version: AgentVersion;
}

export type SessionState = "ACTIVE" | "TERMINATED";

export interface Session {
  id: string;
  definitionId: string;
  versionNumber: number;
  state: SessionState;
  createdAt: string;
}

export type SessionEventType =
  | "USER_MESSAGE"
  | "ASSISTANT_MESSAGE"
  | "SESSION_CREATED"
  | "SESSION_TERMINATED"
  | "SUBTASK_DISPATCHED"
  | "SUBTASK_COMPLETED"
  | "SUBTASK_TIMED_OUT"
  | "SUBTASK_CANCELLED"
  | "HANDOFF_RECORDED"
  | "RUN_AGGREGATED";

export interface SessionEvent {
  sequence: number;
  type: SessionEventType;
  content: string;
  createdAt: string;
}

export interface TurnResponse {
  reply: string;
  modelName: string;
}

export type OrchestrationStrategy = "SEQUENTIAL" | "PARALLEL" | "HANDOFF";

export interface SubTaskOutcome {
  taskId: string;
  output: string;
  timedOut: boolean;
  cancelled: boolean;
}

export interface OrchestrationRun {
  runId: string;
  sessionId: string;
  strategy: OrchestrationStrategy;
  status: "CREATED" | "RUNNING" | "COMPLETED" | "FAILED" | "CANCELLED";
  outcomes: SubTaskOutcome[];
  aggregatedOutput: string;
  createdAt: string;
}

/** GraphHarness 研究能力镜像类型（与 ResearchController DTO 对齐）。 */
export interface ResearchDocument { id: string; fileName: string; modality: string; status: string; createdAt: string; }
export interface ResearchChunk { chunkId: string; documentId: string; headingPath: string; content: string; positionStart: number; positionEnd: number; modality: string; tableHeader: string; chunkIndex: number; }
export interface Hit { chunk: ResearchChunk; evidenceId: string; keywordRank: number; vectorRank: number; graphRank: number; fusedScore: number; }
export interface EvidenceView { evidenceId: string; chunkId: string; documentId: string; fileName: string; headingPath: string; excerpt: string; positionStart: number; positionEnd: number; modality: string; }
export interface ResearchTask { taskId: string; question: string; status: string; currentStep: string; leaseOwner: string | null; heartbeatAt: string | null; appliedSteps: string[]; createdAt: string; updatedAt: string; }
export interface GraphCandidate { id: string; taskId: string; chunkId: string; kind: string; entityName: string; entityType: string; sourceName: string; targetName: string; relationType: string; evidenceId: string; verdict: string; reasons: string[]; createdAt: string; }
export interface ReportField { name: string; content: string; citationIds: string[]; }
export interface FieldError { field: string; code: string; message: string; action: string; }
export interface ResearchReport { reportId: string; title: string; status: string; verificationAttempts: number; fields: ReportField[]; errors: string[]; fieldErrors?: FieldError[]; createdAt: string; updatedAt: string; }
export interface CapabilityList { enabled: string[]; }

/** 后端统一错误信封。 */
export interface ErrorResponse {
  code: string;
  message: string;
  requestId: string;
}
