/// <reference types="vite/client" />
// d:\myproject\multi-agent-platform\multi-agent-web\src\vite-env.d.ts

/**
 * Vite 注入的 import.meta.env 类型。
 * 显式声明本项目用到的变量，拼错时编译期即可发现。
 */
interface ImportMetaEnv {
  readonly VITE_API_KEY?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
