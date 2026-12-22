#!/usr/bin/env node
/**
 * Figure-ERP 前端静态站点 + 反向代理（零依赖，仅用 Node 内置模块）
 *
 * 本地没有 Nginx / Docker 时，用它模拟生产环境的 Nginx 职责：
 *   1. 托管 release/<env>/web 下构建好的前端静态资源；
 *   2. 前端路由（/prepaid/aftersale 等）刷新时回退到 index.html；
 *   3. 把 /api 与 /uploads 原样转发到同环境的后端端口。
 *
 * 用法（由 deploy/start.sh 调用，一般不需要手工执行）：
 *   node deploy/serve.cjs --env test --root release/test/web --port 8088 --api http://127.0.0.1:8081
 */
'use strict'

const http = require('node:http')
const fs = require('node:fs')
const path = require('node:path')
const { URL } = require('node:url')

function arg(name, fallback) {
  const i = process.argv.indexOf(`--${name}`)
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback
}

const ENV = arg('env', 'test')
const ROOT = path.resolve(arg('root', path.join(__dirname, '..', 'release', ENV, 'web')))
const HOST = arg('host', '0.0.0.0')
const PORT = Number(arg('port', ENV === 'prod' ? 8089 : 8088))
const API = arg('api', ENV === 'prod' ? 'http://127.0.0.1:8082' : 'http://127.0.0.1:8081')
const apiUrl = new URL(API)

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.map': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.gif': 'image/gif',
  '.webp': 'image/webp',
  '.ico': 'image/x-icon',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.txt': 'text/plain; charset=utf-8'
}

function logError(message) {
  console.error(`[serve:${ENV}] ${new Date().toISOString()} ${message}`)
}

function proxy(req, res) {
  const headers = { ...req.headers, host: apiUrl.host }
  headers['x-forwarded-for'] = req.socket.remoteAddress || ''
  headers['x-forwarded-proto'] = 'http'

  const upstream = http.request(
    {
      hostname: apiUrl.hostname,
      port: apiUrl.port || 80,
      path: req.url,
      method: req.method,
      headers
    },
    (up) => {
      res.writeHead(up.statusCode || 502, up.headers)
      up.pipe(res)
    }
  )

  upstream.on('error', (err) => {
    logError(`proxy ${req.method} ${req.url} -> ${API} failed: ${err.message}`)
    if (!res.headersSent) {
      res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' })
    }
    res.end(JSON.stringify({ code: 502, message: `后端服务不可用（${ENV}）：${err.message}`, data: null }))
  })

  req.on('aborted', () => upstream.destroy())
  req.pipe(upstream)
}

function send(res, req, file, cacheControl) {
  fs.stat(file, (err, stat) => {
    if (err || !stat.isFile()) {
      res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' })
      res.end('Not Found')
      return
    }
    const ext = path.extname(file).toLowerCase()
    res.writeHead(200, {
      'Content-Type': MIME[ext] || 'application/octet-stream',
      'Content-Length': stat.size,
      'Cache-Control': cacheControl,
      'X-Content-Type-Options': 'nosniff'
    })
    if (req.method === 'HEAD') {
      res.end()
      return
    }
    fs.createReadStream(file).on('error', () => res.destroy()).pipe(res)
  })
}

function serveStatic(req, res, pathname) {
  let decoded
  try {
    decoded = decodeURIComponent(pathname)
  } catch {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' })
    res.end('Bad Request')
    return
  }

  const indexFile = path.join(ROOT, 'index.html')
  // 归一化并限制在 ROOT 内，防目录穿越
  const target = path.resolve(ROOT, `.${path.posix.normalize(decoded)}`)
  if (target !== ROOT && !target.startsWith(ROOT + path.sep)) {
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' })
    res.end('Forbidden')
    return
  }

  // 带扩展名的资源按文件找；找不到返回 404（静态资源缺失不该回退成 HTML）
  if (path.extname(decoded)) {
    fs.stat(target, (err, stat) => {
      if (!err && stat.isFile()) {
        const cache = decoded.startsWith('/assets/') ? 'public, max-age=31536000, immutable' : 'public, max-age=3600'
        send(res, req, target, cache)
      } else {
        res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' })
        res.end('Not Found')
      }
    })
    return
  }

  // 页面路由：文件存在就直接返回，否则 SPA 回退到 index.html
  fs.stat(target, (err, stat) => {
    if (!err && stat.isFile()) {
      send(res, req, target, 'no-cache')
    } else {
      send(res, req, indexFile, 'no-cache')
    }
  })
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url || '/', 'http://localhost')
  const pathname = url.pathname

  if (pathname === '/healthz') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' })
    res.end(JSON.stringify({ status: 'ok', env: ENV, api: API, root: ROOT, time: new Date().toISOString() }))
    return
  }

  if (pathname === '/api' || pathname.startsWith('/api/') || pathname === '/uploads' || pathname.startsWith('/uploads/')) {
    proxy(req, res)
    return
  }

  if (req.method !== 'GET' && req.method !== 'HEAD') {
    res.writeHead(405, { 'Content-Type': 'text/plain; charset=utf-8' })
    res.end('Method Not Allowed')
    return
  }

  serveStatic(req, res, pathname)
})

server.on('error', (err) => {
  logError(`listen ${HOST}:${PORT} failed: ${err.message}`)
  process.exit(1)
})

server.listen(PORT, HOST, () => {
  console.log(`[serve:${ENV}] web http://${HOST}:${PORT} -> api ${API}, root=${ROOT}`)
})

function shutdown(signal) {
  console.log(`[serve:${ENV}] ${signal} received, closing...`)
  server.close(() => process.exit(0))
  // 兜底：2 秒内没关干净直接退出
  setTimeout(() => process.exit(0), 2000).unref()
}

process.on('SIGTERM', () => shutdown('SIGTERM'))
process.on('SIGINT', () => shutdown('SIGINT'))
