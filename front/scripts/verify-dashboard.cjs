/**
 * 「数据概览」E2E 回归。
 *
 * 覆盖：
 *  1. 接口：/api/dashboard/overview 默认 30 天、趋势连续补 0、days 参数校验（0 / 400 → 1003）
 *  2. 口径交叉验证：库存 / 待发货 / 本月销售 / 待处理回收 与各模块统计接口一致；
 *     出入库趋势合计与出入库记录（已完成、排除调拨）逐日汇总一致
 *  3. 页面：4 张 KPI、6 项运营速览与接口一致；趋势图 7 / 30 / 90 切换与空态；库存分布品牌 / 仓库切换
 *  4. 最新入库记录 / 最新销售订单与接口一致，「查看全部」跳转对应列表页
 *  5. 运营速览卡片点击直达对应模块
 *  6. 刷新按钮重新请求并更新时间；1280 宽度下表格不横向溢出
 *  7. 权限：未登录 401；财务专员接口 403、菜单无入口、直连 /dashboard 被送回 /home；
 *     总经理 / 销售主管可访问
 *  8. 页面无运行时报错
 *
 * 测试账号自建自清；不改业务数据。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
const STAMP = Date.now().toString().slice(-6)

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed += 1
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

async function api(path, options = {}, token = '') {
  const resp = await fetch(`${API}/api${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(options.headers || {})
    }
  })
  return resp.json().catch(() => ({}))
}

async function loginApi(username, passwords) {
  for (const password of passwords) {
    const body = await api('/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) })
    if (body?.data?.token) return { token: body.data.token, password }
  }
  throw new Error(`${username} 登录失败`)
}

const fmtInt = (n) => Number(n ?? 0).toLocaleString('zh-CN')
const money = (n) => Number(n ?? 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const dateStr = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
const sum = (list, key) => list.reduce((s, p) => s + Number(p[key] ?? 0), 0)

const ACCOUNTS = [
  { key: 'gm', role: 'GM', label: '总经理' },
  { key: 'sm', role: 'SALES_MANAGER', label: '销售主管' },
  { key: 'fs', role: 'FINANCE_STAFF', label: '财务专员' }
].map((a) => ({ ...a, username: `dash_${a.key}_${STAMP}`, password: `Dash${STAMP}` }))

;(async () => {
  const admin = await loginApi('admin', [process.env.E2E_PASSWORD, 'admin123', 'admin123'].filter(Boolean))
  const adminToken = admin.token
  console.log('✓ admin 接口登录成功')

  /* ---------- 1. 接口基础与口径 ---------- */
  console.log('\n[1] 数据概览接口')
  const ovRes = await api('/dashboard/overview', {}, adminToken)
  const ov = ovRes?.data || {}
  check(ovRes?.code === 200 && Boolean(ov.summary), 'GET /api/dashboard/overview 返回 200')
  check(ov.days === 30 && ov.inboundTrend?.length === 30, '默认近 30 天，趋势点 30 个', `days=${ov.days} points=${ov.inboundTrend?.length}`)
  const today = new Date()
  check(
    ov.inboundTrend?.[0]?.date === dateStr(new Date(today.getFullYear(), today.getMonth(), today.getDate() - 29)) &&
      ov.inboundTrend?.[29]?.date === dateStr(today),
    '趋势日期连续覆盖 今天-29 ~ 今天',
    `${ov.inboundTrend?.[0]?.date} ~ ${ov.inboundTrend?.[29]?.date}`
  )
  check(
    ov.inboundTrend?.every((p) => p.label === p.date.slice(5) && p.inboundQuantity >= 0 && p.outboundQuantity >= 0),
    '每个趋势点带 MM-dd 标签且数量非负'
  )

  const bad0 = await api('/dashboard/overview?days=0', {}, adminToken)
  const bad400 = await api('/dashboard/overview?days=400', {}, adminToken)
  check(bad0?.code === 1003 && bad400?.code === 1003, 'days 越界（0 / 400）返回 1003', `${bad0?.message} / ${bad400?.message}`)

  const noAuth = await api('/dashboard/overview')
  check(noAuth?.code === 401, '未登录访问返回 401')

  /* ---------- 2. 与各模块统计接口交叉验证 ---------- */
  console.log('\n[2] 口径交叉验证')
  const stockSum = (await api('/stock/summary', {}, adminToken))?.data || {}
  const orderSum = (await api('/orders/summary', {}, adminToken))?.data || {}
  const recycleSum = (await api('/recycle/summary', {}, adminToken))?.data || {}

  check(
    Number(ov.summary.stockQuantity) === Number(stockSum.totalQuantity) &&
      Number(ov.summary.stockSkuCount) === Number(stockSum.skuCount) &&
      Number(ov.summary.stockCost) === Number(stockSum.totalAmount),
    '库存总数 / 款数 / 成本与库存统计一致',
    `${ov.summary.stockQuantity} 件 / ${ov.summary.stockSkuCount} 款 / ¥${money(ov.summary.stockCost)}`
  )
  check(
    Number(ov.summary.pendingShipCount) === Number(orderSum.pending) &&
      Number(ov.summary.monthSalesCount) === Number(orderSum.monthOrders) &&
      Number(ov.summary.monthSalesAmount) === Number(orderSum.monthAmount),
    '待发货 / 本月订单 / 本月销售额与订单统计一致',
    `待发货 ${ov.summary.pendingShipCount} 单，本月 ¥${money(ov.summary.monthSalesAmount)}`
  )
  check(
    Number(ov.ops.pendingRecycleCount) === Number(recycleSum.pendingReceive || 0) + Number(recycleSum.pendingInspect || 0),
    '待处理回收单 = 待收货 + 待验货',
    `${ov.ops.pendingRecycleCount} 单`
  )

  // 趋势合计与出入库记录（已完成、排除调拨）逐日核对：90 天窗口
  const ov90Res = await api('/dashboard/overview?days=90', {}, adminToken)
  const ov90 = ov90Res?.data || {}
  check(ov90.days === 90 && ov90.inboundTrend?.length === 90, 'days=90 返回 90 个趋势点')

  const inPage = (await api('/inbound/page?page=1&size=100&direction=IN&status=C', {}, adminToken))?.data?.records || []
  const outPage = (await api('/inbound/page?page=1&size=100&direction=OUT&status=C', {}, adminToken))?.data?.records || []
  const start90 = dateStr(new Date(today.getFullYear(), today.getMonth(), today.getDate() - 89))
  const inWindow = (r) => (r.inboundTime || '').slice(0, 10) >= start90 && (r.inboundTime || '').slice(0, 10) <= dateStr(today)
  const expectIn = inPage.filter((r) => r.inboundType !== 'T' && inWindow(r)).reduce((s, r) => s + Number(r.totalQuantity || 0), 0)
  const expectOut = outPage.filter((r) => r.inboundType !== 'T' && inWindow(r)).reduce((s, r) => s + Number(r.totalQuantity || 0), 0)
  check(
    sum(ov90.inboundTrend, 'inboundQuantity') === expectIn && sum(ov90.inboundTrend, 'outboundQuantity') === expectOut,
    '近 90 天趋势合计与已完成出入库单（不含调拨）一致',
    `入库 ${expectIn} 件 / 出库 ${expectOut} 件`
  )
  const transferDay = ov90.inboundTrend.find((p) => p.date === '2026-11-20')
  if (transferDay) {
    check(
      Number(transferDay.inboundQuantity) === 0 && Number(transferDay.outboundQuantity) === 0,
      '转储调拨日（11-20 调拨 20 件）不计入出入库趋势'
    )
  }

  /* ---------- 3. 浏览器：管理员查看数据概览 ---------- */
  console.log('\n[3] 页面：KPI 与运营速览')
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1440, height: 960 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const uiLogin = async (username, password) => {
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', username)
    await page.fill('input[placeholder="登录密码"]', password)
    await page.locator('.submit-btn').click()
    await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 15000 })
    await page.waitForTimeout(700)
    return new URL(page.url()).pathname
  }
  const openDashboard = async () => {
    await page.goto(`${BASE}/dashboard`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.dash-kpi', { timeout: 10000 })
    await page.waitForTimeout(900)
  }

  const adminHome = await uiLogin('admin', admin.password)
  check(adminHome === '/home', `管理员首页是工作台（实际 ${adminHome}）`)
  check(
    (await page.locator('.sidebar .el-menu-item', { hasText: '数据概览' }).count()) > 0,
    '管理员菜单有「数据概览」入口'
  )

  await openDashboard()
  check(new URL(page.url()).pathname === '/dashboard', '管理员进入 /dashboard')
  const title = (await page.locator('.dashboard-page .page-title').innerText()).replace(/\s+/g, '')
  check(title.includes('数据概览'), '页面标题显示「数据概览」', title)
  const updatedText = await page.locator('.dash-updated').innerText()
  check(/^数据更新于 \d{4}-\d{2}-\d{2} \d{2}:\d{2}$/.test(updatedText.trim()), '显示数据更新时间', updatedText.trim())

  const kpiText = async (key) => (await page.locator(`.dash-kpi[data-kpi="${key}"] .kpi-value`).innerText()).replace(/\s+/g, '')
  const s = ov.summary
  check(
    (await kpiText('stock')) === `${fmtInt(s.stockQuantity)}件`,
    '库存总数与接口一致',
    await kpiText('stock')
  )
  check(
    (await kpiText('inbound')) === `${fmtInt(s.todayInboundQuantity)}件`,
    '今日入库与接口一致',
    await kpiText('inbound')
  )
  check(
    (await kpiText('pending')) === `${fmtInt(s.pendingShipCount)}单`,
    '待发货订单与接口一致',
    await kpiText('pending')
  )
  check(
    (await kpiText('sales')) === `¥${money(s.monthSalesAmount)}`,
    '本月销售额与接口一致',
    await kpiText('sales')
  )
  const stockSub = (await page.locator('.dash-kpi[data-kpi="stock"] .kpi-sub').innerText()).replace(/\s+/g, ' ')
  check(
    stockSub.includes(`${fmtInt(s.stockSkuCount)} 款在库`) && stockSub.includes(`¥${money(s.stockCost)}`),
    '库存卡副文案显示款数与成本',
    stockSub
  )
  const salesSub = (await page.locator('.dash-kpi[data-kpi="sales"] .kpi-sub').innerText()).replace(/\s+/g, ' ')
  check(
    salesSub.includes(`${fmtInt(s.monthSalesCount)} 单`) && salesSub.includes(`${fmtInt(s.monthSalesQuantity)} 件`),
    '本月销售额副文案显示单数与件数',
    salesSub
  )

  const opsText = async (key) => (await page.locator(`.ops-item[data-ops="${key}"] .ops-value`).innerText()).replace(/\s+/g, '')
  const o = ov.ops
  check(
    (await opsText('inbound')) === `${fmtInt(o.pendingInboundCount)}单` &&
      (await opsText('recycle')) === `${fmtInt(o.pendingRecycleCount)}单` &&
      (await opsText('prepaid')) === `${fmtInt(o.activePrepaidCount)}张` &&
      (await opsText('balance')) === `¥${money(o.prepaidBalance)}` &&
      (await opsText('customer')) === `${fmtInt(o.customerCount)}位` &&
      (await opsText('product')) === `${fmtInt(o.productCount)}款`,
    '运营速览 6 项与接口一致',
    `待入库 ${o.pendingInboundCount} / 回收 ${o.pendingRecycleCount} / 储值卡 ${o.activePrepaidCount} / 余额 ¥${money(o.prepaidBalance)}`
  )

  /* ---------- 4. 趋势图与库存分布 ---------- */
  console.log('\n[4] 图表：趋势切换与库存分布')
  check(
    (await page.locator('.trend-days .el-radio-button.is-active').innerText()).includes('近 30 天'),
    '趋势默认选中「近 30 天」'
  )
  const total30 = (await page.locator('.trend-total').innerText()).replace(/\s+/g, ' ')
  const in30 = sum(ov.inboundTrend, 'inboundQuantity')
  const out30 = sum(ov.inboundTrend, 'outboundQuantity')
  check(
    total30.includes(`近 30 天合计：入库 ${fmtInt(in30)} 件`) && total30.includes(`出库 ${fmtInt(out30)} 件`),
    '近 30 天合计与接口一致',
    total30
  )
  const lineCanvas = await page.locator('.trend-card canvas').first().boundingBox()
  check(Boolean(lineCanvas && lineCanvas.width > 300 && lineCanvas.height > 200), '趋势折线图已渲染', `${Math.round(lineCanvas?.width || 0)}×${Math.round(lineCanvas?.height || 0)}`)

  // 切近 90 天
  const resp90 = page.waitForResponse((r) => r.url().includes('/api/dashboard/overview') && r.url().includes('days=90'), { timeout: 10000 })
  await page.locator('.trend-days .el-radio-button', { hasText: '近 90 天' }).click()
  await resp90
  await page.waitForTimeout(900)
  const total90 = (await page.locator('.trend-total').innerText()).replace(/\s+/g, ' ')
  check(
    total90.includes(`近 90 天合计：入库 ${fmtInt(sum(ov90.inboundTrend, 'inboundQuantity'))} 件`) &&
      total90.includes(`出库 ${fmtInt(sum(ov90.inboundTrend, 'outboundQuantity'))} 件`),
    '切「近 90 天」后合计更新',
    total90
  )

  // 切近 7 天：按接口数据决定应显示折线还是空态
  const ov7 = (await api('/dashboard/overview?days=7', {}, adminToken))?.data || {}
  const has7 = (ov7.inboundTrend || []).some((p) => p.inboundQuantity > 0 || p.outboundQuantity > 0)
  const resp7 = page.waitForResponse((r) => r.url().includes('/api/dashboard/overview') && r.url().includes('days=7'), { timeout: 10000 })
  await page.locator('.trend-days .el-radio-button', { hasText: '近 7 天' }).click()
  await resp7
  await page.waitForTimeout(900)
  if (has7) {
    check(await page.locator('.trend-card canvas').first().isVisible(), '近 7 天有数据时显示折线图')
  } else {
    const emptyText = (await page.locator('.trend-empty').innerText()).replace(/\s+/g, ' ')
    check(
      (await page.locator('.trend-empty').isVisible()) && emptyText.includes('近 7 天暂无出入库记录'),
      '近 7 天无数据时显示空态提示',
      emptyText
    )
  }
  const resp30 = page.waitForResponse((r) => r.url().includes('/api/dashboard/overview') && r.url().includes('days=30'), { timeout: 10000 })
  await page.locator('.trend-days .el-radio-button', { hasText: '近 30 天' }).click()
  await resp30
  await page.waitForTimeout(900)

  // 库存分布
  const pieFoot = (await page.locator('.pie-card .chart-foot').innerText()).replace(/\s+/g, ' ')
  check(
    pieFoot.includes(`在库合计 ${fmtInt(s.stockQuantity)} 件`) && pieFoot.includes(`成本 ¥${money(s.stockCost)}`),
    '库存分布合计与库存总数一致',
    pieFoot
  )
  const pieCanvas = await page.locator('.pie-card canvas').first().boundingBox()
  check(Boolean(pieCanvas && pieCanvas.width > 180 && pieCanvas.height > 180), '库存分布环形图已渲染', `${Math.round(pieCanvas?.width || 0)}×${Math.round(pieCanvas?.height || 0)}`)
  const brandNames = (ov.stockByBrand || []).map((i) => i.name).join('、')
  check(
    brandNames.length > 0 && (await page.locator('.pie-card canvas').count()) > 0,
    '按品牌分布有数据',
    brandNames
  )
  await page.locator('.pie-dimension .el-radio-button', { hasText: '按仓库' }).click()
  await page.waitForTimeout(700)
  check(
    (await page.locator('.pie-dimension .el-radio-button.is-active').innerText()).includes('按仓库') &&
      (await page.locator('.pie-card canvas').first().isVisible()),
    '库存分布可切换为按仓库'
  )
  await page.locator('.pie-dimension .el-radio-button', { hasText: '按品牌' }).click()
  await page.waitForTimeout(500)

  /* ---------- 5. 最新记录表格与跳转 ---------- */
  console.log('\n[5] 最新入库记录 / 最新销售订单')
  const inboundRows = await page.locator('.recent-inbound-table .el-table__body tbody tr').count()
  check(inboundRows === ov.recentInbound.length && inboundRows > 0, '最新入库记录行数与接口一致', `${inboundRows} 行`)
  const firstInbound = ov.recentInbound[0] || {}
  const firstInboundRow = (await page.locator('.recent-inbound-table .el-table__body tbody tr').first().innerText()).replace(/\s+/g, ' ')
  check(
    firstInboundRow.includes(firstInbound.inboundNo) &&
      firstInboundRow.includes(firstInbound.inboundTypeText) &&
      firstInboundRow.includes(firstInbound.productSummary || ''),
    '最新入库第一行显示单号 / 类型 / 商品',
    firstInbound.inboundNo
  )
  const orderRows = await page.locator('.recent-orders-table .el-table__body tbody tr').count()
  check(orderRows === ov.recentOrders.length && orderRows > 0, '最新销售订单行数与接口一致', `${orderRows} 行`)
  const firstOrder = ov.recentOrders[0] || {}
  const firstOrderRow = (await page.locator('.recent-orders-table .el-table__body tbody tr').first().innerText()).replace(/\s+/g, ' ')
  check(
    firstOrderRow.includes(firstOrder.orderNo) &&
      firstOrderRow.includes(firstOrder.channelText) &&
      firstOrderRow.includes(firstOrder.statusText) &&
      firstOrderRow.includes(`¥${money(firstOrder.payAmount)}`),
    '最新订单第一行显示单号 / 渠道 / 状态 / 金额',
    firstOrder.orderNo
  )

  await page.locator('.view-all-inbound').click()
  await page.waitForURL(/\/stock\/record$/, { timeout: 8000 })
  check(true, '入库记录「查看全部」跳到 /stock/record')
  await openDashboard()
  await page.locator('.view-all-orders').click()
  await page.waitForURL(/\/order\/list$/, { timeout: 8000 })
  check(true, '销售订单「查看全部」跳到 /order/list')

  /* ---------- 6. 运营速览跳转与刷新 ---------- */
  console.log('\n[6] 运营速览跳转 / 刷新 / 响应式')
  const jumps = [
    ['prepaid', /\/prepaid\/order\/list$/, '/prepaid/order/list'],
    ['recycle', /\/recycle\/list$/, '/recycle/list'],
    ['customer', /\/acg\/key-customer$/, '/acg/key-customer'],
    ['product', /\/stock\/figure$/, '/stock/figure'],
    ['inbound', /\/stock\/record$/, '/stock/record'],
    ['balance', /\/prepaid\/aftersale$/, '/prepaid/aftersale']
  ]
  for (const [key, pattern, label] of jumps) {
    await openDashboard()
    await page.locator(`.ops-item[data-ops="${key}"]`).click()
    await page.waitForURL(pattern, { timeout: 8000 })
    check(true, `运营速览「${key}」跳到 ${label}`)
  }

  await openDashboard()
  const refreshResp = page.waitForResponse((r) => r.url().includes('/api/dashboard/overview'), { timeout: 10000 })
  await page.locator('.dash-refresh-btn').click()
  const rr = await refreshResp
  await page.waitForTimeout(500)
  check(rr.status() === 200 && (await page.locator('.dash-kpi').count()) === 4, '点击刷新重新请求并保持 4 张 KPI')

  await page.setViewportSize({ width: 1280, height: 900 })
  await page.waitForTimeout(700)
  const boxIn = await page.locator('.recent-inbound-card').boundingBox()
  const boxOrd = await page.locator('.recent-orders-card').boundingBox()
  check(
    Boolean(boxIn && boxOrd && boxIn.y + boxIn.height <= boxOrd.y + 2),
    '1280 宽度下底部两表上下堆叠'
  )
  const overflow = await page.evaluate(() => {
    const main = document.querySelector('.app-main')
    return main ? main.scrollWidth - main.clientWidth : 0
  })
  check(overflow <= 1, '1280 宽度下页面无横向溢出', `溢出 ${overflow}px`)
  await page.setViewportSize({ width: 1440, height: 960 })
  await page.waitForTimeout(500)

  /* ---------- 7. 权限 ---------- */
  console.log('\n[7] 权限：总经理 / 销售主管可看，财务专员 403')
  const created = []
  for (const a of ACCOUNTS) {
    const r = await api(
      '/system/users',
      {
        method: 'POST',
        body: JSON.stringify({ username: a.username, realName: `数据概览测试${a.label}`, role: a.role, status: 1, password: a.password })
      },
      adminToken
    )
    if (r?.code === 200 && r.data) created.push({ id: r.data, ...a })
  }
  check(created.length === ACCOUNTS.length, `创建 ${ACCOUNTS.length} 个测试账号`)

  for (const a of created) {
    const login = await loginApi(a.username, [a.password])
    const res = await api('/dashboard/overview', {}, login.token)
    if (a.role === 'FINANCE_STAFF') {
      check(
        res?.code === 403 && (res?.message || '').includes('只有管理员、总经理或销售主管可以查看数据概览'),
        '财务专员调数据概览接口 403',
        res?.message
      )
    } else {
      check(res?.code === 200 && Boolean(res?.data?.summary), `${a.label}调数据概览接口 200`)
    }
  }

  const gm = created.find((x) => x.role === 'GM')
  if (gm) {
    await page.evaluate(() => localStorage.clear())
    const home = await uiLogin(gm.username, gm.password)
    check(home === '/dashboard', '总经理登录后进入 /dashboard')
    await page.waitForSelector('.dash-kpi', { timeout: 10000 })
    check((await page.locator('.dash-kpi').count()) === 4, '总经理看到 4 张 KPI')
  }
  const sm = created.find((x) => x.role === 'SALES_MANAGER')
  if (sm) {
    await page.evaluate(() => localStorage.clear())
    const home = await uiLogin(sm.username, sm.password)
    check(home === '/dashboard', '销售主管登录后进入 /dashboard')
    await page.waitForSelector('.dash-kpi', { timeout: 10000 })
    check((await page.locator('.dash-kpi').count()) === 4, '销售主管看到 4 张 KPI')
  }
  const fs = created.find((x) => x.role === 'FINANCE_STAFF')
  if (fs) {
    await page.evaluate(() => localStorage.clear())
    const home = await uiLogin(fs.username, fs.password)
    check(home === '/home', '财务专员登录后进入工作台')
    check(
      (await page.locator('.sidebar .el-menu-item', { hasText: '数据概览' }).count()) === 0,
      '财务专员菜单没有「数据概览」'
    )
    await page.goto(`${BASE}/dashboard`, { waitUntil: 'domcontentloaded' })
    await page.waitForTimeout(1000)
    check(new URL(page.url()).pathname === '/home', '财务专员直连 /dashboard 被送回 /home')
  }

  check(pageErrors.length === 0, `页面无运行时报错${pageErrors.length ? '：' + pageErrors.join(' | ') : ''}`)

  /* ---------- 清理 ---------- */
  for (const u of created) {
    await api(`/system/users/${u.id}`, { method: 'DELETE' }, adminToken)
  }
  await browser.close()

  console.log(`\n${failed === 0 ? '✓ 数据概览 E2E 全部通过' : `✗ 数据概览 E2E 失败 ${failed} 项`}`)
  process.exit(failed === 0 ? 0 : 1)
})().catch((e) => {
  console.error('✗ 执行异常:', e)
  process.exit(1)
})
