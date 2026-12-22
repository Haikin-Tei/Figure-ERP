/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 当前构建对应的环境：dev 开发 / test 测试 / prod 生产 */
  readonly VITE_APP_ENV?: string
  /** 环境中文名，用于页面上的环境徽标（如「测试环境」） */
  readonly VITE_APP_ENV_LABEL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
