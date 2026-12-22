// d:\myproject\multi-agent-platform\multi-agent-web\e2e\orchestration.spec.ts
import { expect, test } from "@playwright/test";

/**
 * 浏览器端到端：多智能体编排主路径。
 * 建定义 → 建会话 → 选择并行策略 → 提交两行任务 → 校验聚合结果与编排事件。
 */
test("编排主路径：并行策略运行并观察事件", async ({ page }) => {
  const uniqueName = `e2e-orchestration-${Date.now()}`;

  await page.goto("/");

  await page.getByLabel("智能体名称").fill(uniqueName);
  await page.getByLabel("智能体指令").fill("be concise");
  await page.getByRole("button", { name: /创\s*建/ }).click();
  await expect(page.getByText(uniqueName)).toBeVisible();

  await page.getByRole("menuitem", { name: "编排运行" }).click();
  await page.getByRole("combobox", { name: "选择智能体" }).click();
  await page.getByTitle(uniqueName).click();
  await page.getByRole("button", { name: "创建会话" }).click();

  // 用键盘选择：下拉浮层在 antd 中可能位于视口外，鼠标点击不稳定。
  await page.getByRole("combobox", { name: "编排策略" }).press("ArrowDown");
  await page.getByRole("combobox", { name: "编排策略" }).press("Enter");
  await expect(page.getByTitle("PARALLEL").first()).toBeVisible();
  await page.getByLabel("任务输入").fill("first task\nsecond task");
  await page.getByRole("button", { name: "运行编排" }).click();

  await expect(page.getByText("COMPLETED", { exact: true })).toBeVisible();
  await expect(page.getByText("RUN_AGGREGATED")).toBeVisible();
  await expect(page.getByText("SUBTASK_DISPATCHED").first()).toBeVisible();
});
