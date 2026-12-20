# Tasks

## 1. 前端工程骨架

- [x] 1.1 创建 `multi-agent-web/`：`package.json`、`tsconfig.json`（strict）、`vite.config.ts`、`index.html`
- [x] 1.2 配置 Vitest（jsdom）与 Playwright，`npm test` / `npm run e2e` 可执行
- [x] 1.3 `App.tsx` 提供两页导航与 API key 输入框（存 localStorage）

## 2. API 客户端

- [x] 2.1 `api/types.ts` 镜像 OpenAPI：`AgentDefinition`、`AgentVersion`、`Session`、`SessionEvent`、`ErrorResponse`
- [x] 2.2 `api/client.ts`：注入 `X-API-Key`，返回 `ApiResult<T>`，解析错误信封为 `ApiError`
- [x] 2.3 非信封响应（HTML、网络错误）归一为 `CLIENT_UNEXPECTED` 并保留状态码
- [x] 2.4 Vitest：信封解析、非信封、凭证注入、网络失败各一条

## 3. 智能体管理页

- [x] 3.1 列表：首屏加载、游标续页、跨页去重
- [x] 3.2 空状态与加载态
- [x] 3.3 创建表单：前端校验空名/空指令，成功后刷新列表
- [x] 3.4 重名错误（`DUPLICATE_AGENT_NAME`）显示可读提示并保留输入
- [x] 3.5 版本查看与追加版本，旧版本内容保持不变
- [x] 3.6 未知版本显示 not-found 提示
- [x] 3.7 Testing Library 覆盖 3.1–3.6

## 4. 会话调试页

- [x] 4.1 选择定义与版本创建会话，显示绑定版本
- [x] 4.2 发送轮次；空消息禁用发送；`SESSION_BUSY` 有明确提示
- [x] 4.3 事件流：按 sequence 排序展示类型与内容
- [x] 4.4 终止会话（幂等）；终止后禁止发送
- [x] 4.5 Testing Library 覆盖 4.1–4.4

## 5. 端到端与文档

- [x] 5.1 Playwright：真实后端 + 浏览器走完 建定义 → 建会话 → 发一轮 → 读事件 → 终止
- [x] 5.2 `README.md` 更新：前端启动、测试命令、API key 配置
- [x] 5.3 `npm run build` 与 `npm test` 全绿，输出用例数量
