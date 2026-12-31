// d:\myproject\multi-agent-platform\multi-agent-web\e2e\research.spec.ts
import { expect, test } from "@playwright/test";

/**
 * 研究工作台浏览器端到端：真实后端 + 真实浏览器。
 * 一条长路径：进入工作台 → 文本摄入 → 建任务领取 → 检索 → 流式问答点引用 → 报告核验。
 * 依赖外部启动的后端（map.graph-harness.enabled=true），前端由 preview 提供。
 */
test("研究工作台主路径：摄入 → 任务 → 检索问答 → 报告核验", async ({ page }) => {
  const marker = `E2E-X200-${Date.now()}`;
  await page.goto("/");

  await page.getByRole("menuitem", { name: "研究工作台" }).click();
  await expect(page.getByText("文档摄入")).toBeVisible();

  // [1] 文本摄入
  await page.getByLabel("文件名").fill("e2e-spec.md");
  await page.getByLabel("文档正文").fill(`# 背景\n${marker} 工作温度满足标准要求。`);
  await page.getByRole("button", { name: /摄入文本/ }).click();
  await expect(page.getByText("e2e-spec.md")).toBeVisible({ timeout: 20_000 });

  // [2] 创建并领取任务
  await page.getByLabel("研究问题").fill(`${marker} 是否满足标准？`);
  await page.getByRole("button", { name: /创建并领取任务/ }).click();
  await expect(page.getByText("RUNNING")).toBeVisible({ timeout: 20_000 });

  // [3] 混合检索
  await page.getByLabel("检索查询").fill(marker);
  await page.getByRole("button", { name: /^检\s*索$/ }).click();
  await expect(page.getByText(marker).first()).toBeVisible({ timeout: 20_000 });

  // [4] 流式问答带真实引用
  await page.getByLabel("聊天问题").fill(`${marker} 工作温度如何？`);
  await page.getByRole("button", { name: /流式问答/ }).click();
  const answer = page.getByLabel("聊天回答");
  // 引用渲染为可点击按钮（文本为 E 编号本身），断言出现至少一个证据引用按钮
  await expect(answer.getByRole("button", { name: /^E\d+$/ }).first()).toBeVisible({ timeout: 30_000 });

  // [5] 用检索结果填充首字段并核验报告
  await page.getByRole("button", { name: /用检索结果填充首字段/ }).click();
  await page.getByRole("button", { name: /生成并核验报告/ }).click();
  await expect(page.getByText(/VERIFIED|DRAFT|HUMAN_REVIEW/).first()).toBeVisible({ timeout: 30_000 });
});
