/**
 * 运行环境标识（构建期注入，来自 front/.env.test 与 front/.env.production）
 *   - 开发环境（vite dev）没有 .env.development，默认 dev，不显示徽标
 *   - 测试 / 生产环境构建后会在登录页与顶栏显示对应徽标，
 *     避免把测试环境当成生产环境操作（或反过来）
 */
export const appEnv = import.meta.env.VITE_APP_ENV || 'dev'

export const appEnvLabel = import.meta.env.VITE_APP_ENV_LABEL || ''

/** 非开发环境且配置了中文名时才显示徽标 */
export const showEnvBadge = appEnv !== 'dev' && Boolean(appEnvLabel)

/** 测试环境橙色警示，生产环境红色警示 */
export const envBadgeClass = appEnv === 'prod' ? 'is-prod' : 'is-test'
