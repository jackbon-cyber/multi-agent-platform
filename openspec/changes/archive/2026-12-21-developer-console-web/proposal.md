# Proposal

## Why

后端已交付可用的 REST API（注册、会话、可观测性），但开发者只能靠 curl 使用它。没有界面，就无法直观地浏览智能体、发起对话、检查事件流，产品也就谈不上"面向开发者"。

本变更交付开发者控制台的第一个切片：智能体管理与会话调试两个页面。

## What Changes

- 在仓库内新增 `multi-agent-web/` 子目录，技术栈沿用工程既有约定：React 18 + Vite + TypeScript + antd，测试用 Vitest + Testing Library，端到端用 Playwright。
- `src/api` 提供带类型的 API 客户端：统一错误信封解析、API key 注入、请求关联 ID 透出。
- 智能体管理页：列表（分页）、创建定义、查看版本、追加版本。
- 会话调试页：选择定义与版本创建会话、发送轮次、按序展示事件流、终止会话。
- 错误以统一方式呈现：后端错误码直接显示为可读提示，不吞掉。
- 前端不含任何本体相关概念。

## Capabilities

### New Capabilities

- `console-agent-management`：开发者通过界面浏览、创建智能体定义并管理其版本。
- `console-session-debugging`：开发者通过界面创建会话、发送轮次、查看事件流并终止会话。
- `console-api-client`：前端统一的 API 访问层，含错误信封解析、凭证注入与类型定义。

### Modified Capabilities

（无。后端契约不变，本变更只消费已有 API。）

## Impact

- **新增代码**：`multi-agent-web/`（package.json、vite 配置、src 分层、测试）。
- **依赖**：React 18、antd 5、Vite 5、Vitest 2、Playwright、Testing Library。
- **不受影响**：后端 Java 代码与 OpenAPI 契约。前端严格按 `docs/api/openapi.md` 消费，不改后端。
- **构建**：`mvn` 构建不包含前端；前端独立用 npm 构建与测试。
