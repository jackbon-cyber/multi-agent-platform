# Design

## 1. 位置与技术栈

仓库内子目录 `multi-agent-web/`。技术栈与 `agentos-platform/agentos-studio-web` 保持一致，
避免开发者在两个工程间切换心智模型：

| 关注点 | 选型 | 理由 |
|---|---|---|
| 构建 | Vite 5 | 与既有工程一致，启动快 |
| 语言 | TypeScript（严格模式） | 契约错误在编译期暴露，而不是运行时 `undefined` |
| UI | React 18 + antd 5 | 既有组件库，无需新造表单/表格 |
| 单测 | Vitest 2 + Testing Library | 与既有工程一致，测行为不测实现 |
| 端到端 | Playwright | 覆盖真实浏览器交互 |

## 2. 目录结构

```
multi-agent-web/
├── package.json
├── tsconfig.json
├── vite.config.ts
├── index.html
├── src/
│   ├── main.tsx
│   ├── App.tsx
│   ├── api/
│   │   ├── client.ts       # 唯一出口：凭证、错误信封、类型
│   │   └── types.ts        # 镜像 OpenAPI 的类型
│   ├── pages/
│   │   ├── AgentManagementPage.tsx
│   │   └── SessionDebugPage.tsx
│   └── components/
│       ├── ErrorAlert.tsx
│       └── EventStream.tsx
└── e2e/
    └── console.spec.ts
```

## 3. API 客户端

```ts
// 统一返回，不抛裸异常：调用方必须显式处理失败。
type ApiResult<T> = { ok: true; data: T } | { ok: false; error: ApiError };

interface ApiError {
  code: string;        // 后端错误码；非信封响应时为 CLIENT_UNEXPECTED
  message: string;
  requestId: string;   // 便于把用户反馈对应到后端日志
  status?: number;
}
```

- 凭证来源：`localStorage` 中开发者输入的值，缺省回退到构建期 `VITE_API_KEY`。
- 请求头总是带 `X-API-Key`。
- 响应若非错误信封（例如代理返回 HTML），不得让页面崩溃：归一为 `CLIENT_UNEXPECTED` 并保留状态码。

## 4. 页面行为

| 页面 | 关键行为 |
|---|---|
| 智能体管理 | 分页列表（游标续页、去重）；创建表单（前端校验空值）；版本查看；追加版本 |
| 会话调试 | 选定义+版本建会话；发送轮次（空消息禁用）；事件流按 sequence 排序；终止（幂等） |

错误呈现统一走 `ErrorAlert`：显示 message、code 与 requestId，三者缺一不可，
因为只有 code 无法排查，只有 message 无法定位。

## 5. 状态与边界

- 不引入全局状态库：本切片只有两个页面，React 本地状态足够；过早引入会锁死结构。
- 不做会话列表页：后端当前没有"列出会话"的端点。这是已知限制，记录而非绕过。

## 6. 测试策略

| 层 | 手段 | 必测 |
|---|---|---|
| 客户端 | Vitest + mock fetch | 错误信封解析、非信封响应、凭证注入 |
| 页面 | Testing Library | 列表分页去重、创建后刷新、空消息禁用、事件有序、终止幂等 |
| 浏览器 E2E | Playwright | 真实后端 + 真实浏览器：建定义 → 建会话 → 发一轮 → 看事件 → 终止 |

## 7. 已知限制

- 没有登录页与用户体系，API key 手工输入。
- 没有会话列表与历史检索（后端无对应端点）。
- 指标页不在本变更范围。
