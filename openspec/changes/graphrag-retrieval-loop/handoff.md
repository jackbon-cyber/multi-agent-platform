# 交接 · graphrag-retrieval-loop

更新时间：2026-12-31 21:45
当前分支：main
最新提交：5dbb5c2
进度：7/7（归档待确认）

## 1. 已确认结论（不要再讨论的）
- GraphRAG 定位为增强规格而非文章缺口纠正：文章明确 G2 双路 RRF + G3 建图，图谱召回为本变更新增第三路（依据：proposal.md）。
- 图谱路只读 `Verdict.APPROVED` 且同租户数据，确定性匹配、无模型调用（依据：design.md D2/D5）。
- 邻域扩展默认 1 跳、钳制 1..2；直连 2.0 / 一跳 1.0 / 二跳 0.5，同分按 chunkId（依据：design.md D3/D4）。
- 无图谱或图谱端口不可用时融合分与原双路一致（依据：spec.md「No graph means two-channel parity」场景）。

## 2. 做到哪一步
- 已完成：1.1 规格、1.2 `ApprovedGraphRecallPort`、1.3 三路 RRF 与 `Hit.graphRank`、1.4 `map.graph-harness.graph-rag.*` 配置、1.5 API/前端字段、1.6 GraphRagRetrievalTest 6 用例（提交 5dbb5c2）
- 进行中：1.7 Verify 与归档前确认
- 未开始：归档（需用户明确确认后执行 `openspec archive graphrag-retrieval-loop --json --yes`）

## 3. 未解决问题
| 问题 | 已排除的可能 | 下一步怎么验 |
|---|---|---|
| 本机 Vitest 多次挂起（单文件与全量均无输出） | 非本次类型错误：`npx tsc -b` 通过；后端全量 119 run 通过 | 换干净环境重试 `npm test`；挂起时以 `tsc -b` + Playwright E2E 为准 |

## 4. 下一步（可直接执行）
1. `node D:\myproject\.cursor\skills\spec-driven-flow-pro\scripts\verify-e2e.js graphrag-retrieval-loop --json`（期望 canArchive=true）
2. 用户确认后：`openspec archive graphrag-retrieval-loop --json --yes`，再 `openspec validate --archived`

## 5. 相关链接
- 变更目录：openspec/changes/graphrag-retrieval-loop/
- 后端测试：src/test/java/com/example/border/map/infrastructure/research/GraphRagRetrievalTest.java
- 实现提交：5dbb5c2
