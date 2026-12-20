// d:\myproject\multi-agent-platform\multi-agent-web\e2e\console.spec.ts
import { expect, test } from "@playwright/test";

/**
 * 浏览器端到端：真实后端 + 真实浏览器。
 *
 * 一条用例走完开发者的主路径（建定义 → 建会话 → 发一轮 → 看事件 → 终止），
 * 因为拆成多条会共享后端状态、彼此耦合；而单条长路径的失败信息依然能定位到具体断言。
 */
test("开发者主路径：建定义 → 建会话 → 发一轮 → 看事件 → 终止", async ({ page }) => {
  const uniqueName = `e2e-console-${Date.now()}`;

  await page.goto("/");

  // [1] 创建定义
  await page.getByLabel("智能体名称").fill(uniqueName);
  await page.getByLabel("智能体指令").fill("be concise");
  await page.getByRole("button", { name: /创\s*建/ }).click();

  await expect(page.getByText(uniqueName)).toBeVisible();

  // [2] 切到会话调试页并创建会话
  await page.getByRole("menuitem", { name: "会话调试" }).click();
  await page.getByRole("combobox", { name: "选择智能体" }).click();
  await page.getByTitle(uniqueName).click();
  await page.getByRole("button", { name: "创建会话" }).click();

  await expect(page.getByText("绑定版本 v1")).toBeVisible();
  await expect(page.getByText("ACTIVE")).toBeVisible();

  // [3] 发送一轮
  await page.getByLabel("消息内容").fill("hello from playwright");
  await page.getByRole("button", { name: /发\s*送/ }).click();

  await expect(page.getByText("USER_MESSAGE")).toBeVisible();
  await expect(page.getByText("ASSISTANT_MESSAGE")).toBeVisible();

  // [4] 终止后禁止继续发送
  await page.getByRole("button", { name: "终止会话" }).click();

  await expect(page.getByText("TERMINATED", { exact: true })).toBeVisible();
  await expect(page.getByLabel("消息内容")).toBeDisabled();
});
