#!/usr/bin/env node
/**
 * 发布后冒烟检查：验证某环境的前端静态托管、SPA 回退、/api 代理、数据库、Swagger 开关
 *   用法：node deploy/smoke.cjs <test|prod>
 *   退出码 0 = 全部通过；1 = 有硬性检查未通过
 *   登录检查为提示级：管理员密码被改过之后失败不算发布失败
 */
'use strict'

const fs = require('node:fs')
const path = require('node:path')

const ENV = process.argv[2]
if (!['test', 'prod'].includes(ENV)) {
  console.error('用法：node deploy/smoke.cjs <test|prod>')
  process.exit(1)
}

function parseEnvFile(file) {
  const out = {}
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const m = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$/)
    if (!m) continue
    let v = m[2]
    if ((v.startsWith('"') && v.endsWith('"')) || (v.startsWith("'") && v.endsWith("'"))) v = v.slice(1, -1)
    out[m[1]] = v
  }
  return out
}

const env = parseEnvFile(path.join(__dirname, 'env', `${ENV}.env`))
if (env.ENV_ENABLED === '0') {
  console.error(`${ENV} 环境已关闭（deploy/env/${ENV}.env 中 ENV_ENABLED=0），端口未启用，无需冒烟检查`)
  process.exit(1)
}
const WEB = `http://127.0.0.1:${env.WEB_PORT}`
const API = `http://127.0.0.1:${env.APP_PORT}`

let failed = 0
let warned = 0

function pass(name, detail) {
  console.log(`  ✓ ${name}${detail ? `（${detail}）` : ''}`)
}
function fail(name, detail) {
  failed += 1
  console.log(`  ✗ ${name}${detail ? `：${detail}` : ''}`)
}
function warn(name, detail) {
  warned += 1
  console.log(`  ⚠ ${name}${detail ? `：${detail}` : ''}`)
}

async function request(url, options = {}) {
  const res = await fetch(url, { ...options, signal: AbortSignal.timeout(8000) })
  const text = await res.text()
  let json = null
  try {
    json = JSON.parse(text)
  } catch {
    /* 非 JSON 响应（静态文件等） */
  }
  return { status: res.status, headers: res.headers, text, json }
}

async function main() {
  console.log(`冒烟检查：${ENV} 环境（前端 ${WEB} → 后端 ${API}，库 ${env.DB_NAME}）`)

  // 1. 前端首页
  try {
    const res = await request(`${WEB}/`)
    if (res.status === 200 && res.text.includes('id="app"')) {
      pass('前端首页可访问', `${res.status} ${res.headers.get('content-type')}`)
    } else {
      fail('前端首页可访问', `status=${res.status}`)
    }

    // 2. SPA 路由刷新回退到 index.html
    const spa = await request(`${WEB}/prepaid/aftersale`)
    if (spa.status === 200 && (spa.headers.get('content-type') || '').includes('text/html') && spa.text.includes('id="app"')) {
      pass('SPA 路由回退 index.html', '/prepaid/aftersale')
    } else {
      fail('SPA 路由回退 index.html', `status=${spa.status}`)
    }

    // 3. 首页引用的 JS 资源可访问
    const asset = res.text.match(/\/assets\/[^"']+\.js/)
    if (!asset) {
      fail('前端静态资源可访问', 'index.html 里没找到 /assets/*.js')
    } else {
      const js = await request(`${WEB}${asset[0]}`)
      const ct = js.headers.get('content-type') || ''
      if (js.status === 200 && ct.includes('javascript')) {
        pass('前端静态资源可访问', `${asset[0]}（${ct}）`)
      } else {
        fail('前端静态资源可访问', `${asset[0]} status=${js.status} ct=${ct}`)
      }
    }
  } catch (err) {
    fail('前端站点检查', err.message)
  }

  // 4. 健康检查（经前端代理到后端）
  try {
    const res = await request(`${WEB}/api/system/health`)
    const data = res.json && res.json.data
    if (res.json && res.json.code === 200 && data && data.status === 'UP' && data.env === ENV) {
      pass('/api 代理与后端健康检查', `status=${data.status} env=${data.env}`)
    } else {
      fail('/api 代理与后端健康检查', `status=${res.status} body=${res.text.slice(0, 120)}`)
    }
  } catch (err) {
    fail('/api 代理与后端健康检查', err.message)
  }

  // 5. 数据库连通 + 连的是本环境的库
  try {
    const res = await request(`${WEB}/api/system/db`)
    const data = res.json && res.json.data
    if (res.json && res.json.code === 200 && data && data.connected && data.database === env.DB_NAME) {
      pass('数据库连通', `${data.database}，${data.tableCount} 张表，${data.latencyMs} ms`)
    } else {
      fail('数据库连通', `body=${res.text.slice(0, 160)}`)
    }
  } catch (err) {
    fail('数据库连通', err.message)
  }

  // 6. /uploads 代理已接通（不存在的文件应由后端返回 404，而不是前端 index.html）
  try {
    const res = await request(`${WEB}/uploads/__smoke_not_exists__.png`)
    const ct = res.headers.get('content-type') || ''
    // 后端统一把异常包成 HTTP 200 + { code: 404 }，所以同时接受 HTTP 404 或 JSON code=404
    const missing = res.status === 404 || (res.json && res.json.code === 404)
    if (missing && !ct.includes('text/html')) {
      pass('/uploads 代理已接通', `后端返回不存在（${res.json ? `code=${res.json.code}` : res.status}）`)
    } else {
      fail('/uploads 代理已接通', `status=${res.status} ct=${ct}`)
    }
  } catch (err) {
    fail('/uploads 代理已接通', err.message)
  }

  // 7. Swagger 开关：测试环境开放，生产环境关闭
  //    注意：后端统一把异常包成 HTTP 200 + { code: 404 }，关闭时返回的是这种 JSON，不能只看 HTTP 状态码
  try {
    const res = await request(`${API}/v3/api-docs`)
    const isOpenApi = res.status === 200 && Boolean(res.json && (res.json.openapi || res.json.paths))
    const isDisabled = res.status === 404 || Boolean(res.json && res.json.code === 404)
    if (ENV === 'test' && isOpenApi) {
      pass('接口文档（测试环境开放）', '/v3/api-docs 返回 OpenAPI 文档')
    } else if (ENV === 'prod' && isDisabled) {
      pass('接口文档（生产环境关闭）', `/v3/api-docs 已关闭（code=${res.json ? res.json.code : res.status}）`)
    } else {
      fail(`接口文档开关（${ENV}）`, `status=${res.status} body=${res.text.slice(0, 80)}`)
    }
  } catch (err) {
    fail(`接口文档开关（${ENV}）`, err.message)
  }

  // 8. 登录接口（提示级：使用 env 文件里的管理员初始密码，改过密码后会失败）
  try {
    const res = await request(`${WEB}/api/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'admin', password: env.ADMIN_INIT_PASSWORD || '' })
    })
    if (res.json && res.json.code === 200 && res.json.data && res.json.data.token) {
      pass('管理员登录接口', `admin 登录成功`)
    } else {
      warn('管理员登录接口', `未通过（若已修改过管理员密码属正常）：${(res.json && res.json.message) || res.status}`)
    }
  } catch (err) {
    warn('管理员登录接口', err.message)
  }

  console.log('')
  if (failed > 0) {
    console.log(`冒烟检查未通过：${failed} 项失败，${warned} 项提示`)
    process.exit(1)
  }
  console.log(`冒烟检查通过${warned ? `（${warned} 项提示）` : ''}`)
}

main().catch((err) => {
  console.error(err)
  process.exit(1)
})
