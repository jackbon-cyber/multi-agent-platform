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
  | "SESSION_TERMINATED";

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

/** 后端统一错误信封。 */
export interface ErrorResponse {
  code: string;
  message: string;
  requestId: string;
}
