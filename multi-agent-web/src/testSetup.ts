// d:\myproject\multi-agent-platform\multi-agent-web\src\testSetup.ts
import "@testing-library/jest-dom/vitest";
import { vi } from "vitest";

/**
 * jsdom 缺少 antd 依赖的浏览器 API。
 *
 * 这些补丁只服务于测试环境，不是产品代码的兜底：
 * matchMedia 让响应式组件能渲染，getComputedStyle 的伪元素参数让表格能量测。
 */
if (!window.matchMedia) {
  Object.defineProperty(window, "matchMedia", {
    writable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  });
}
