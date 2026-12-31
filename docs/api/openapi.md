# OpenAPI 描述（阶段 0）

服务未内嵌 OpenAPI 生成器；本文件是人工维护的契约，与 `openspec` 中的 spec 同步更新。
所有错误响应共用 `ErrorResponse` 形状。

```yaml
openapi: 3.0.3
info:
  title: Multi-Agent Platform API
  version: 0.1.0
  description: 面向开发者的通用多智能体平台。阶段 0：注册、会话、可观测性。

servers:
  - url: http://localhost:8080

security:
  - ApiKeyAuth: []

components:
  securitySchemes:
    ApiKeyAuth:
      type: apiKey
      in: header
      name: X-API-Key

  schemas:
    OrchestrationRun:
      type: object
      properties:
        runId: { type: string }
        sessionId: { type: string }
        strategy: { type: string }
        status: { type: string, enum: [CREATED, RUNNING, COMPLETED, FAILED, CANCELLED] }
        outcomes:
          type: array
          items:
            type: object
            properties:
              taskId: { type: string }
              output: { type: string }
              timedOut: { type: boolean }
              cancelled: { type: boolean }
        aggregatedOutput: { type: string }
        createdAt: { type: string, format: date-time }

    ErrorResponse:
      type: object
      required: [code, message, requestId]
      properties:
        code:
          type: string
          enum:
            - VALIDATION_FAILED
            - UNAUTHORIZED
            - AGENT_NOT_FOUND
            - SESSION_NOT_FOUND
            - DUPLICATE_AGENT_NAME
            - SESSION_BUSY
            - SESSION_TERMINATED
            - IDEMPOTENCY_KEY_REUSED
            - CAPABILITY_NOT_ENABLED
            - RESEARCH_DOCUMENT_NOT_FOUND
            - EVIDENCE_NOT_FOUND
            - RESEARCH_TASK_NOT_FOUND
            - REPORT_NOT_FOUND
            - GRAPH_CANDIDATE_NOT_FOUND
            - RESEARCH_TASK_BUSY
            - RUNTIME_EXECUTION_FAILED
            - INTERNAL_ERROR
        message:
          type: string
        requestId:
          type: string

    AgentDefinition:
      type: object
      properties:
        id: { type: string }
        name: { type: string }
        description: { type: string, nullable: true }
        createdAt: { type: string, format: date-time }
        updatedAt: { type: string, format: date-time }

    AgentVersion:
      type: object
      properties:
        versionNumber: { type: integer, minimum: 1 }
        instruction: { type: string }
        createdAt: { type: string, format: date-time }

    Session:
      type: object
      properties:
        id: { type: string }
        definitionId: { type: string }
        versionNumber: { type: integer }
        state: { type: string, enum: [ACTIVE, TERMINATED] }
        createdAt: { type: string, format: date-time }

    SessionEvent:
      type: object
      properties:
        sequence: { type: integer, format: int64 }
        type: { type: string, enum: [USER_MESSAGE, ASSISTANT_MESSAGE, SESSION_CREATED, SESSION_TERMINATED] }
        content: { type: string }
        createdAt: { type: string, format: date-time }

  responses:
    Error:
      description: 统一错误信封
      content:
        application/json:
          schema: { $ref: '#/components/schemas/ErrorResponse' }

paths:
  /api/v1/agents:
    get:
      summary: 分页列出智能体定义
      parameters:
        - { name: cursor, in: query, schema: { type: string } }
        - { name: pageSize, in: query, schema: { type: integer, default: 20, maximum: 100 } }
      responses:
        '200':
          description: 一页定义
          content:
            application/json:
              schema:
                type: object
                properties:
                  items:
                    type: array
                    items: { $ref: '#/components/schemas/AgentDefinition' }
                  nextCursor: { type: string, nullable: true }
        '401': { $ref: '#/components/responses/Error' }
    post:
      summary: 创建定义并自动产生版本 1
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [name, instruction]
              properties:
                name: { type: string, maxLength: 128 }
                description: { type: string, maxLength: 1024 }
                instruction: { type: string, maxLength: 32768 }
      responses:
        '201':
          description: 已创建
          content:
            application/json:
              schema:
                type: object
                properties:
                  definition: { $ref: '#/components/schemas/AgentDefinition' }
                  version: { $ref: '#/components/schemas/AgentVersion' }
        '400': { $ref: '#/components/responses/Error' }
        '401': { $ref: '#/components/responses/Error' }
        '409': { $ref: '#/components/responses/Error' }

  /api/v1/agents/{id}:
    get:
      summary: 读取定义
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          description: 定义
          content:
            application/json:
              schema: { $ref: '#/components/schemas/AgentDefinition' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/agents/{id}/versions:
    post:
      summary: 追加不可变版本
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [instruction]
              properties:
                instruction: { type: string, maxLength: 32768 }
      responses:
        '201':
          description: 新版本
          content:
            application/json:
              schema: { $ref: '#/components/schemas/AgentVersion' }
        '400': { $ref: '#/components/responses/Error' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/agents/{id}/versions/{versionNumber}:
    get:
      summary: 读取指定版本
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
        - { name: versionNumber, in: path, required: true, schema: { type: integer } }
      responses:
        '200':
          description: 版本
          content:
            application/json:
              schema: { $ref: '#/components/schemas/AgentVersion' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/sessions:
    post:
      summary: 创建会话并绑定具体版本
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [definitionId, versionNumber]
              properties:
                definitionId: { type: string }
                versionNumber: { type: integer, minimum: 1 }
      responses:
        '201':
          description: 会话
          content:
            application/json:
              schema: { $ref: '#/components/schemas/Session' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/sessions/{id}/turns:
    post:
      summary: 执行一轮对话
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [message]
              properties:
                message: { type: string, maxLength: 32768 }
      responses:
        '200':
          description: 轮次结果
          content:
            application/json:
              schema:
                type: object
                properties:
                  reply: { type: string }
                  modelName: { type: string }
        '400': { $ref: '#/components/responses/Error' }
        '404': { $ref: '#/components/responses/Error' }
        '409':
          description: 会话忙或已终止
          content:
            application/json:
              schema: { $ref: '#/components/schemas/ErrorResponse' }

  /api/v1/sessions/{id}/events:
    get:
      summary: 读取会话事件（按序号有序）
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          description: 事件列表
          content:
            application/json:
              schema:
                type: object
                properties:
                  events:
                    type: array
                    items: { $ref: '#/components/schemas/SessionEvent' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/sessions/{id}/terminate:
    post:
      summary: 终止会话（幂等）
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          description: 终止后的会话
          content:
            application/json:
              schema: { $ref: '#/components/schemas/Session' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/orchestration/strategies:
    get:
      summary: 列出可用编排策略
      responses:
        '200':
          description: 策略标识
          content:
            application/json:
              schema:
                type: object
                properties:
                  strategies:
                    type: array
                    items: { type: string, enum: [SEQUENTIAL, PARALLEL, HANDOFF] }

  /api/v1/sessions/{id}/orchestration/runs:
    post:
      summary: 执行一次编排运行
      parameters:
        - { name: id, in: path, required: true, schema: { type: string } }
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [definitionId, versionNumber, strategy, input]
              properties:
                definitionId: { type: string }
                versionNumber: { type: integer }
                strategy: { type: string, enum: [SEQUENTIAL, PARALLEL, HANDOFF] }
                input: { type: string, description: 按行拆分为子任务 }
      responses:
        '200':
          description: 运行聚合结果
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrchestrationRun' }
        '400': { $ref: '#/components/responses/Error' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/orchestration/runs/{runId}:
    get:
      summary: 查询运行状态与聚合结果
      parameters:
        - { name: runId, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          description: 运行聚合结果
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrchestrationRun' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/orchestration/runs/{runId}/cancel:
    post:
      summary: 取消运行（已完成运行为幂等空操作）
      parameters:
        - { name: runId, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          description: 运行聚合结果
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OrchestrationRun' }
        '404': { $ref: '#/components/responses/Error' }

  /api/v1/capabilities:
    get:
      summary: 列出已启用的可选能力
      responses:
        '200':
          description: 能力标识
          content:
            application/json:
              schema:
                type: object
                properties:
                  enabled:
                    type: array
                    items: { type: string }

  /api/v1/capabilities/{capabilityId}:
    get:
      summary: 查询单个能力
      parameters:
        - { name: capabilityId, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          description: 已启用
          content:
            application/json:
              schema:
                type: object
                properties:
                  capabilityId: { type: string }
                  enabled: { type: boolean }
        '501': { $ref: '#/components/responses/Error' }

  /api/v1/research/documents:
    post:
      summary: 摄入文档（multipart file；或用 /documents/text JSON 文本摄入）。解析/视觉失败降级为 PENDING_PARSE/PENDING_DESCRIPTION
      requestBody:
        required: true
        content:
          multipart/form-data:
            schema: { type: object, properties: { file: { type: string, format: binary } }, required: [file] }
      responses:
        '200': { description: 入库结果（含 chunkCount） }
        '404': { $ref: '#/components/responses/Error' }
    get:
      summary: 文档列表
      responses: { '200': { description: 文档列表 } }

  /api/v1/research/documents/text:
    post:
      summary: 文本摄入（JSON 兜底，便于离线联调）
      responses: { '200': { description: 入库结果 } }

  /api/v1/research/documents/{documentId}/chunks:
    get:
      summary: 文档块列表（跨租户 404）
      parameters: [{ name: documentId, in: path, required: true, schema: { type: string } }]
      responses: { '200': { description: 块列表 }, '404': { $ref: '#/components/responses/Error' } }

  /api/v1/research/documents/{documentId}/original:
    get:
      summary: 原文下载（RFC 5987 文件名，真实字节）
      parameters: [{ name: documentId, in: path, required: true, schema: { type: string } }]
      responses: { '200': { description: 原文件字节 }, '404': { $ref: '#/components/responses/Error' } }

  /api/v1/research/search:
    post:
      summary: 混合检索（BM25+向量双路 RRF 融合，含数值/单位奖励）
      responses: { '200': { description: 命中列表（含稳定 E 编号） } }

  /api/v1/research/evidence/{evidenceId}:
    get:
      summary: 证据回溯视图
      parameters: [{ name: evidenceId, in: path, required: true, schema: { type: string } }]
      responses: { '200': { description: 证据视图 }, '404': { $ref: '#/components/responses/Error' } }

  /api/v1/research/tasks:
    post:
      summary: 创建长任务（持久化租约模型）
      responses: { '200': { description: 任务 } }
  /api/v1/research/tasks/{taskId}:
    get:
      summary: 进度快照（只读仓储，不触发召回/模型）
      parameters: [{ name: taskId, in: path, required: true, schema: { type: string } }]
      responses: { '200': { description: 任务快照 }, '404': { $ref: '#/components/responses/Error' } }
  /api/v1/research/tasks/{taskId}/claim:
    post: { summary: 抢占租约（含过期接管）, responses: { '200': { description: 领取结果 } } }
  /api/v1/research/tasks/{taskId}/heartbeat:
    post: { summary: 续心跳（仅持有者）, responses: { '200': { description: 任务 } } }
  /api/v1/research/tasks/{taskId}/apply-step:
    post: { summary: 幂等步骤应用, responses: { '200': { description: 是否首次应用 } } }
  /api/v1/research/tasks/{taskId}/pause:
    post: { summary: 暂停（终态幂等）, responses: { '200': { description: 任务 } } }
  /api/v1/research/tasks/{taskId}/resume:
    post: { summary: 恢复并释放租约, responses: { '200': { description: 任务 } } }
  /api/v1/research/tasks/{taskId}/cancel:
    post: { summary: 取消（终态幂等）, responses: { '200': { description: 任务 } } }
  /api/v1/research/tasks/{taskId}/extract:
    post: { summary: 图谱抽取（三重校验，候选落库不自动发布）, responses: { '200': { description: 候选列表 } } }
  /api/v1/research/graph/candidates:
    get: { summary: 候选列表, responses: { '200': { description: 候选列表 } } }
  /api/v1/research/graph/candidates/{candidateId}/review:
    post: { summary: 审核候选（APPROVE/REJECT/MERGE）, responses: { '200': { description: 候选 } } }
  /api/v1/research/graph/communities:
    get: { summary: 社区发现（确定性）, responses: { '200': { description: 节点到社区映射 } } }
  /api/v1/research/reports:
    post: { summary: 创建报告草稿, responses: { '200': { description: 报告 } } }
  /api/v1/research/reports/{reportId}:
    get: { summary: 读取报告, responses: { '200': { description: 报告 } } }
  /api/v1/research/reports/{reportId}/submit:
    post: { summary: 提交核验（服务端计数，3 次后转人工复核；响应含结构化 fieldErrors[{field,code,message,action}] 与兼容 errors[]）, responses: { '200': { description: 核验结论 } } }

  /api/v1/research/chat/stream:
    post:
      summary: 流式问答（SSE：hits → delta* → done；无聊天模型时回退接地回答，引用仅为真实证据）
      requestBody:
        required: true
        content:
          application/json:
            schema: { type: object, required: [question], properties: { question: { type: string }, topK: { type: integer, default: 5 } } }
      responses:
        '200':
          description: text/event-stream；event=hits/delta/done 依次下发（done.data.evidenceIds 为真实证据编号）
          content:
            text/event-stream: { schema: { type: string } }

  /healthz:
    get:
      summary: 存活检查（不检查依赖）
      security: []
      responses:
        '200': { description: 进程存活 }

  /ready:
    get:
      summary: 就绪检查
      security: []
      responses:
        '200': { description: 依赖就绪 }
        '503': { description: 依赖不可用，响应体列出依赖名 }

  /metrics:
    get:
      summary: Prometheus 文本格式指标
      security: []
      responses:
        '200':
          description: 指标
          content:
            text/plain:
              schema: { type: string }
```
