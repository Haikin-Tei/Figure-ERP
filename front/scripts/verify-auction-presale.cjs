/**
 * 「拍卖订单 / 预售订单」E2E 回归。
 *
 * 覆盖：
 *  1. 菜单与路由：订单管理下新增 拍卖订单 / 新增拍卖订单 / 预售订单 / 新增预售订单；
 *     新增页独立路由，只读角色直连被守卫送回对应列表。
 *  2. 拍卖订单：列表 KPI 与 summary 接口一致；列表「展示图片」列（缩略图）、独立「产品状态」列（二手/全新 + 多选状态标签）、
 *     买家手机号打码 + 点眼睛调详情查看 / 隐藏；新增页上传展示图、产品状态多选、大客户带出、地址、金额预览保存；
 *     列表金额 = 一口价 × 件数；编辑回填多选状态与图片、改价重算；发货 / 完成状态流转；取消 + 删除；详情抽屉。
 *  3. 预售订单：列表 KPI / 资金概览与 summary 接口一致；客户手机号列表默认打码、点操作栏眼睛调详情显示完整号码
 *     （再点恢复，列表接口不下发明文只给掩码）；新增页定金校验（定金 ≥ 总额被拦截）、
 *     总额 / 定金 / 尾款实时预览、保存；编辑改定金重算尾款、回填完整电话；确认收定金 / 到货 / 收尾款流转；取消（填原因）+ 删除。
 *  4. 权限：销售专员可写；财务专员接口 403、菜单无录单入口、列表只读、直连新增页被送回列表；
 *     未登录 401。
 *  5. 页面无运行时报错；1280 宽度下列表页无横向溢出。
 *
 * 跑法：MYSQL_PWD='xxx' env -u NODE_OPTIONS node scripts/verify-auction-presale.cjs
 *   MYSQL_PWD 用于跑完物理清理测试残渣（不设则只走接口删除，已完成单会留在库里）。
 * 依赖：后端 8080、前端 5173 已启动。
 */
const { chromium } = require('playwright-core')
const { execSync } = require('child_process')
const fs = require('fs')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
const STAMP = String(Date.now()).slice(-8)
const E2E_IMAGE = `/tmp/auction-e2e-${STAMP}.png`
// 1x1 透明 PNG，用于验证展示图片上传链路
fs.writeFileSync(E2E_IMAGE, Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64'))

const TAG_AUCTION = `E2E拍卖-${STAMP}`
const TAG_PRESALE = `E2E预售-${STAMP}`
const PRODUCT_AUCTION = `E2E拍品-${STAMP}`
const PRODUCT_AUCTION_CANCEL = `E2E拍品-取消-${STAMP}`
const PRODUCT_PRESALE = `E2E预售品-${STAMP}`
const PRODUCT_PRESALE_CANCEL = `E2E预售品-取消-${STAMP}`

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed += 1
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

let adminToken = ''
async function api(path, options = {}, token = '') {
  const resp = await fetch(`${API}/api${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(token || adminToken ? { Authorization: `Bearer ${token || adminToken}` } : {}),
      ...(options.headers || {})
    }
  })
  return resp.json().catch(() => ({}))
}

async function loginApi(username, passwords) {
  for (const password of passwords) {
    const body = await api('/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) }, 'x')
    if (body?.data?.token) return { token: body.data.token, password }
  }
  throw new Error(`${username} 登录失败`)
}

const money = (n) => `¥${Number(n ?? 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

;(async () => {
  const admin = await loginApi('admin', [process.env.E2E_PASSWORD, 'admin123', 'admin123'].filter(Boolean))
  adminToken = admin.token
  console.log('✓ admin 接口登录成功')

  /* ---------- 0. 准备临时角色账号 ---------- */
  const sales = { username: `ap_sales_${STAMP}`, password: `ApSales${STAMP}` }
  const finance = { username: `ap_fin_${STAMP}`, password: `ApFin${STAMP}` }
  const userR1 = await api('/system/users', {
    method: 'POST',
    body: JSON.stringify({ username: sales.username, realName: 'E2E拍卖预售销售', role: 'SALES_STAFF', status: 1, password: sales.password })
  })
  const userR2 = await api('/system/users', {
    method: 'POST',
    body: JSON.stringify({ username: finance.username, realName: 'E2E拍卖预售财务', role: 'FINANCE_STAFF', status: 1, password: finance.password })
  })
  check(userR1?.code === 200 && userR2?.code === 200, '创建临时销售专员 / 财务专员账号')
  const salesToken = (await loginApi(sales.username, [sales.password])).token
  const financeToken = (await loginApi(finance.username, [finance.password])).token

  /* ---------- 1. 接口基础 ---------- */
  console.log('\n[1] 接口基础与权限')
  // 未登录：不能走 api()（它会自动带上 adminToken）
  const noAuthA = await fetch(`${API}/api/auction-orders/page`).then((r) => r.json()).catch(() => ({}))
  const noAuthP = await fetch(`${API}/api/presale-orders/page`).then((r) => r.json()).catch(() => ({}))
  check(noAuthA?.code === 401, '未登录访问拍卖订单返回 401', String(noAuthA?.code))
  check(noAuthP?.code === 401, '未登录访问预售订单返回 401', String(noAuthP?.code))
  const aucSum = (await api('/auction-orders/summary'))?.data || {}
  const preSum = (await api('/presale-orders/summary'))?.data || {}
  const aucDicts = (await api('/auction-orders/dicts'))?.data || {}
  const preDicts = (await api('/presale-orders/dicts'))?.data || {}
  check(
    aucDicts.statuses?.P === '待发货' && aucDicts.statuses?.X === '已取消' && Object.keys(aucDicts.conditions || {}).length >= 4,
    '拍卖字典：状态 4 种 + 产品状态字典 ≥ 4 种',
    Object.keys(aucDicts.conditions || {}).join('/')
  )
  check(
    preDicts.statuses?.P === '待付定金' && preDicts.statuses?.A === '已付定金' && preDicts.statuses?.B === '待付尾款' && preDicts.statuses?.D === '已完成' && preDicts.statuses?.X === '已取消',
    '预售字典：5 种状态'
  )
  const finCreateA = await api('/auction-orders', {
    method: 'POST',
    body: JSON.stringify({ auctionTime: '2026-12-20 21:00:00', productName: 'x', secondHand: false, price: 10, quantity: 1, customerName: '沈亦舟' })
  }, financeToken)
  const finCreateP = await api('/presale-orders', {
    method: 'POST',
    body: JSON.stringify({ presaleTime: '2026-12-20 21:00:00', productName: 'x', unitPrice: 100, quantity: 1, depositAmount: 30, customerName: '苏晚棠' })
  }, financeToken)
  check(finCreateA?.code === 403 && finCreateP?.code === 403, '财务专员写接口 403', `${finCreateA?.message} / ${finCreateP?.message}`)
  check((await api('/auction-orders/page', {}, financeToken))?.code === 200, '财务专员可查拍卖订单列表')
  check((await api('/presale-orders/page', {}, financeToken))?.code === 200, '财务专员可查预售订单列表')
  const demoListA = (await api('/auction-orders/page?page=1&size=20&keyword=AU202612200001'))?.data?.records || []
  const demoA = demoListA.find((r) => r.auctionNo === 'AU202612200001') || {}
  check(
    (demoA.customerPhone === undefined || demoA.customerPhone === null) && /^\d{3}\*{4}\d{4}$/.test(demoA.customerPhoneMasked || ''),
    '拍卖列表接口不下发完整买家手机号、只给掩码',
    String(demoA.customerPhoneMasked)
  )
  const demoListP = (await api('/presale-orders/page?page=1&size=20&keyword=PS202612190001'))?.data?.records || []
  const demoP = demoListP.find((r) => r.presaleNo === 'PS202612190001') || {}
  check(
    (demoP.customerPhone === undefined || demoP.customerPhone === null) && /^\d{3}\*{4}\d{4}$/.test(demoP.customerPhoneMasked || ''),
    '预售列表接口不下发完整客户手机号、只给掩码',
    String(demoP.customerPhoneMasked)
  )
  const demoPDetail = demoP.id ? ((await api(`/presale-orders/${demoP.id}`))?.data || {}) : {}
  check(
    /^\d{11}$/.test(String(demoPDetail.customerPhone || '')),
    '预售详情接口返回完整客户手机号（供操作栏眼睛查看与编辑回填）',
    String(demoPDetail.customerPhone)
  )

  // 销售专员可写（接口层）
  const saleAuc = await api('/auction-orders', {
    method: 'POST',
    body: JSON.stringify({
      auctionTime: '2026-12-20 21:10:00',
      productName: PRODUCT_AUCTION_CANCEL,
      secondHand: false,
      price: 88,
      quantity: 1,
      customerName: '沈亦舟',
      remark: TAG_AUCTION
    })
  }, salesToken)
  check(saleAuc?.code === 200 && saleAuc?.data, '销售专员可新增拍卖订单')
  const saleAucId = saleAuc?.data
  // 销售专员可改状态 + 删除（同一接口）
  const cancelA = await api(`/auction-orders/${saleAucId}/status`, { method: 'PUT', body: JSON.stringify({ status: 'X' }) }, salesToken)
  const delA = await api(`/auction-orders/${saleAucId}`, { method: 'DELETE' }, salesToken)
  check(cancelA?.code === 200 && delA?.code === 200, '销售专员可取消并删除待发货拍卖订单')
  const salePre = await api('/presale-orders', {
    method: 'POST',
    body: JSON.stringify({
      presaleTime: '2026-12-20 21:10:00',
      productName: PRODUCT_PRESALE_CANCEL,
      unitPrice: 100,
      quantity: 1,
      depositAmount: 30,
      customerName: '苏晚棠',
      remark: TAG_PRESALE
    })
  }, salesToken)
  check(salePre?.code === 200 && salePre?.data, '销售专员可新增预售订单')
  if (salePre?.data) {
    await api(`/presale-orders/${salePre.data}/status`, { method: 'PUT', body: JSON.stringify({ status: 'X', remark: 'E2E清理' }) }, salesToken)
    await api(`/presale-orders/${salePre.data}`, { method: 'DELETE' }, salesToken)
  }

  /* ---------- 2. 浏览器：管理员 ---------- */
  console.log('\n[2] 浏览器：菜单与拍卖订单')
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1440, height: 960 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const uiLogin = async (username, password) => {
    await page.goto(`${BASE}/login`, { waitUntil: 'domcontentloaded' })
    await page.evaluate(() => localStorage.clear())
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', username)
    await page.fill('input[placeholder="登录密码"]', password)
    await page.click('button.submit-btn')
    await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 15000 })
    await page.waitForTimeout(600)
    return new URL(page.url()).pathname
  }

  const openOrderMenu = async () => {
    const menu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '订单管理' }).first()
    const opened = await menu.evaluate((el) => el.classList.contains('is-opened'))
    if (!opened) {
      await menu.locator('.el-sub-menu__title').click()
      await page.waitForTimeout(400)
    }
    return menu
  }

  const formItem = (label) =>
    page
      .locator('.create-main .el-form-item')
      .filter({ has: page.locator('.el-form-item__label', { hasText: new RegExp(`^\\s*${label}\\s*$`) }) })
      .first()

  const fillNumber = async (label, value) => {
    const input = formItem(label).locator('input').first()
    await input.click()
    await input.fill(String(value))
    await page.keyboard.press('Tab')
    await page.waitForTimeout(200)
  }

  const pickSelect = async (scope, keyword, matchText) => {
    await scope.locator('.el-select').first().click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
    if (keyword) {
      await scope.locator('.el-select input').first().fill(keyword)
      await page.waitForTimeout(500)
    }
    const item = page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible', { hasText: matchText }).first()
    await item.click()
    await page.waitForTimeout(300)
  }

  // 多选下拉：依次点选多个选项（下拉保持展开），结束后 Esc 收起
  const pickMultiSelect = async (scope, texts) => {
    await scope.locator('.el-select').first().click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
    for (const text of texts) {
      const item = page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible', { hasText: text }).first()
      await item.click()
      await page.waitForTimeout(250)
    }
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)
  }

  const confirmMessageBox = async (inputText = '') => {
    const box = page.locator('.el-message-box')
    await box.waitFor({ state: 'visible', timeout: 6000 })
    if (inputText) {
      const input = box.locator('input').first()
      if (await input.count()) await input.fill(inputText)
    }
    await box.locator('.el-message-box__btns .el-button--primary').click()
    await page.waitForTimeout(700)
  }

  // 轮询等待包含关键字的提示出现：消息提示会停留 3 秒，连续操作时不能只看「当前有没有成功提示」
  const waitToast = async (type, keyword, timeout = 5000) => {
    const start = Date.now()
    while (Date.now() - start < timeout) {
      const texts = await page.locator(`.el-message--${type}`).allInnerTexts().catch(() => [])
      if (texts.some((t) => t.includes(keyword))) return true
      await page.waitForTimeout(150)
    }
    return false
  }

  const adminHome = await uiLogin('admin', admin.password)
  check(adminHome === '/home', `管理员登录后进入工作台（实际 ${adminHome}）`)
  const orderMenu = await openOrderMenu()
  for (const name of ['拍卖订单', '新增拍卖订单', '预售订单', '新增预售订单']) {
    check((await orderMenu.locator('.el-menu-item', { hasText: name }).count()) >= 1, `订单管理菜单出现「${name}」`)
  }

  // 进入拍卖订单列表
  await orderMenu.locator('.el-menu-item', { hasText: '拍卖订单' }).first().click()
  await page.waitForURL(/\/order\/auction\/list$/, { timeout: 8000 })
  await page.waitForSelector('.auction-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(800)
  check((await page.locator('.page-title').innerText()).includes('拍卖订单'), '拍卖订单列表标题正确')
  const kpiTexts = async () => (await page.locator('.kpi-row .kpi .kpi-value').allInnerTexts()).map((t) => t.replace(/\s+/g, ''))
  let kpis = await kpiTexts()
  check(
    kpis[0] === `${aucSum.total}单` && kpis[1] === `${aucSum.pendingShip}单` && kpis[2] === `${aucSum.finishedCount}单` && kpis[3] === money(aucSum.totalAmount),
    '拍卖 KPI 4 项与 summary 接口一致',
    kpis.join(' / ')
  )
  await page.screenshot({ path: '/tmp/auction-list-1440.png' })

  /* ---------- 3. 新增拍卖订单 ---------- */
  console.log('\n[3] 新增 / 编辑 / 流转拍卖订单')
  await page.locator('.head-actions .el-button', { hasText: '新增拍卖订单' }).click()
  await page.waitForURL(/\/order\/auction\/create$/, { timeout: 8000 })
  await page.waitForSelector('.create-layout', { timeout: 8000 })
  await page.waitForTimeout(800)
  check((await page.locator('.page-title').innerText()).replace(/\s+/g, ' ').includes('新增拍卖订单'), '进入新增拍卖订单页')
  check((await page.locator('.summary-panel').count()) === 1, '右侧有拍卖订单摘要面板')
  check((await formItem('发货地址').innerText()).includes('上海库'), '发货地址默认上海库')

  await formItem('直播场次').locator('input').fill(`抖音直播 · E2E场（${STAMP}）`)
  // 展示图片：上传后预览显示服务端地址（/uploads/products/...）
  await formItem('展示图片').locator('input[type=file]').setInputFiles(E2E_IMAGE)
  await page.waitForSelector('.image-uploader .el-image img', { timeout: 8000 })
  await page.waitForTimeout(500)
  const uploadedSrc = await page.locator('.image-uploader .el-image img').first().getAttribute('src')
  check(String(uploadedSrc || '').startsWith('/uploads/products/'), '上传展示图片成功并显示服务端地址', String(uploadedSrc))
  // 产品状态多选（已拆未摆 + 有损 / 缺件），摘要同步展示
  await pickMultiSelect(formItem('产品状态'), ['已拆未摆', '有损 / 缺件'])
  const summaryStatus = (await page.locator('.summary-list').innerText()).replace(/\s+/g, ' ')
  check(summaryStatus.includes('已拆未摆') && summaryStatus.includes('有损 / 缺件'), '产品状态多选后摘要展示两项', summaryStatus.slice(0, 120))
  await formItem('拍品名称').locator('input').fill(PRODUCT_AUCTION)
  await fillNumber('一口价', 200)
  await fillNumber('件数', 2)
  await page.waitForTimeout(300)
  const previewTotal = (await page.locator('.summary-pay').innerText()).trim()
  check(previewTotal === money(400), '摘要成交金额实时预览 = 200 × 2', previewTotal)

  // 选大客户带出姓名电话
  await page.locator('.customer-select').click()
  await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().click()
  await page.waitForTimeout(300)
  const buyerName = await formItem('买家姓名').locator('input').inputValue()
  check(buyerName.length > 0, '选中大客户自动带出买家姓名', buyerName)
  await page.locator('.address-detail input').fill(`张江路 ${STAMP.slice(-4)} 号`)
  await page.waitForTimeout(400)
  const addrPreview = (await page.locator('.address-preview').innerText()).replace(/\s+/g, ' ')
  check(addrPreview.includes(`张江路 ${STAMP.slice(-4)} 号`), '收货地址预览显示门牌号', addrPreview)
  await formItem('备注').locator('textarea').fill(TAG_AUCTION)
  await page.waitForTimeout(300)
  await page.screenshot({ path: '/tmp/auction-create-1440.png' })

  // 保存 → 回列表
  await page.locator('.summary-save').click()
  const okCreateA = await waitToast('success', '创建拍卖订单成功')
  check(okCreateA, '保存提示「创建拍卖订单成功」')
  await page.waitForURL(/\/order\/auction\/list$/, { timeout: 8000 })
  await page.waitForSelector('.auction-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(900)

  const rowOf = (tableSel, text) => page.locator(`${tableSel} .el-table__row`, { hasText: text }).first()
  // 状态流转后列表要等接口返回重新渲染，轮询等待目标行出现指定状态文案
  const waitRowContains = async (tableSel, rowText, keyword, timeout = 5000) => {
    const start = Date.now()
    while (Date.now() - start < timeout) {
      const row = rowOf(tableSel, rowText)
      if ((await row.count()) > 0) {
        const text = await row.innerText().catch(() => '')
        if (text.includes(keyword)) return true
      }
      await page.waitForTimeout(150)
    }
    return false
  }
  let auctionRow = rowOf('.auction-table', PRODUCT_AUCTION)
  check((await auctionRow.count()) === 1, '列表出现新建的拍卖订单')
  const auctionNo = (await auctionRow.locator('.w-name').first().innerText()).trim()
  check(/^AU\d{8}\d{4}$/.test(auctionNo), '拍卖单号按 AU+日期+序号 自动生成', auctionNo)
  const auctionRowText = (await auctionRow.innerText()).replace(/\s+/g, ' ')
  check(
    auctionRowText.includes('¥400.00') &&
      auctionRowText.includes('已拆未摆') &&
      auctionRowText.includes('有损 / 缺件') &&
      auctionRowText.includes('二手') &&
      auctionRowText.includes('待发货'),
    '列表行显示金额 / 多选产品状态 / 二手 / 待发货',
    auctionRowText.slice(0, 140)
  )

  // 列顺序：展示图片在拍卖单号后、产品状态为独立列
  const headers = (await page.locator('.auction-table .el-table__header th .cell').allInnerTexts())
    .map((t) => t.replace(/\s+/g, ' ').trim())
    .filter(Boolean)
  check(
    headers.indexOf('展示图片') === 1 && headers.indexOf('产品状态') === 3,
    '列表列顺序：拍卖单号后为展示图片，拍品后为独立产品状态列',
    headers.join(' | ')
  )
  const thumbCell = auctionRow.locator('td').filter({ has: page.locator('.thumb') })
  check((await thumbCell.locator('img').count()) === 1, '展示图片列显示上传缩略图')
  const statusCell = auctionRow.locator('td').filter({ has: page.locator('.status-tags') })
  const statusCellText = (await statusCell.innerText()).replace(/\s+/g, ' ')
  check(
    statusCellText.includes('二手') && statusCellText.includes('已拆未摆') && statusCellText.includes('有损 / 缺件'),
    '产品状态列独立显示二手 + 多选状态标签',
    statusCellText
  )

  // 买家手机号：列表默认打码；点眼睛调详情显示完整号码，再点恢复打码
  const buyerCell = auctionRow.locator('td').filter({ has: page.locator('.phone-line') })
  const buyerMaskedText = (await buyerCell.innerText()).replace(/\s+/g, ' ')
  check(buyerMaskedText.includes('****') && !/\d{7,}/.test(buyerMaskedText), '买家列手机号默认打码', buyerMaskedText)
  const createdList = (await api('/auction-orders/page?page=1&size=10&keyword=' + encodeURIComponent(PRODUCT_AUCTION)))?.data?.records || []
  const createdRec = createdList.find((r) => r.productName === PRODUCT_AUCTION) || {}
  const createdDetail = (await api(`/auction-orders/${createdRec.id}`))?.data || {}
  check(
    (createdRec.customerPhone === undefined || createdRec.customerPhone === null) && /\*{4}/.test(createdRec.customerPhoneMasked || ''),
    '列表接口不下发完整手机号、只给掩码',
    String(createdRec.customerPhoneMasked)
  )
  const fullPhone = String(createdDetail.customerPhone || '')
  check(fullPhone.length >= 7 && !fullPhone.includes('*'), '详情接口返回完整买家手机号', fullPhone)
  const phoneEyeA = auctionRow.locator('.op-icon.phone-eye')
  check(
    (await auctionRow.locator('.eye-btn').count()) === 0 && (await phoneEyeA.count()) === 1,
    '拍卖单查看手机号的小眼睛在操作列（买家列无眼睛）'
  )
  await phoneEyeA.click()
  check(!!fullPhone && (await waitRowContains('.auction-table', PRODUCT_AUCTION, fullPhone)), '点操作栏眼睛后买家列显示完整手机号', fullPhone)
  auctionRow = rowOf('.auction-table', PRODUCT_AUCTION)
  await page.screenshot({ path: '/tmp/auction-list-row-1440.png' })
  await auctionRow.locator('.op-icon.phone-eye').click()
  await page.waitForTimeout(400)
  const buyerHiddenText = (await auctionRow.locator('td').filter({ has: page.locator('.phone-line') }).innerText()).replace(/\s+/g, ' ')
  check(!buyerHiddenText.includes(fullPhone) && buyerHiddenText.includes('****'), '再点眼睛后恢复打码', buyerHiddenText)

  // 详情抽屉
  await auctionRow.locator('.op-icon[aria-label="查看详情"]').click()
  const drawer = page.locator('.el-drawer:visible')
  await drawer.waitFor({ timeout: 6000 })
  await page.waitForTimeout(500)
  const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
  check(drawerText.includes(auctionNo) && drawerText.includes(PRODUCT_AUCTION) && drawerText.includes('¥400.00'), '详情抽屉展示拍卖单号 / 拍品 / 成交金额', auctionNo)
  check(drawerText.includes('产品状态') && drawerText.includes('已拆未摆') && drawerText.includes('有损 / 缺件'), '详情抽屉展示多选产品状态')
  check((await drawer.locator('img').count()) >= 1, '详情抽屉展示拍品图片', String(await drawer.locator('img').count()))
  await page.screenshot({ path: '/tmp/auction-detail-1440.png' })
  await page.keyboard.press('Escape')
  await page.waitForTimeout(500)

  // 编辑：改一口价 250 → 成交金额 500
  await auctionRow.locator('.op-icon[aria-label="编辑拍卖订单"]').click()
  await page.waitForURL(/\/order\/auction\/create\?id=\d+/, { timeout: 8000 })
  await page.waitForSelector('.create-layout', { timeout: 8000 })
  await page.waitForTimeout(900)
  check((await page.locator('.page-title').innerText()).replace(/\s+/g, ' ').includes('编辑拍卖订单'), '进入编辑拍卖订单页')
  check((await formItem('拍品名称').locator('input').inputValue()) === PRODUCT_AUCTION, '编辑页回填拍品名称')
  check((await formItem('产品状态').innerText()).includes('已拆未摆'), '编辑页回填多选产品状态')
  check((await formItem('展示图片').locator('.el-image img').count()) === 1, '编辑页回填展示图片预览')
  await fillNumber('一口价', 250)
  await page.waitForTimeout(300)
  check((await page.locator('.summary-pay').innerText()).trim() === money(500), '编辑改价后摘要实时重算 ¥500.00')
  await page.locator('.summary-save').click()
  const okEditA = await waitToast('success', '保存成功')
  check(okEditA, '保存修改提示「保存成功」')
  await page.waitForURL(/\/order\/auction\/list$/, { timeout: 8000 })
  await page.waitForSelector('.auction-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(900)
  auctionRow = rowOf('.auction-table', PRODUCT_AUCTION)
  const editedRowText = (await auctionRow.innerText()).replace(/\s+/g, ' ')
  check(editedRowText.includes('¥500.00') && editedRowText.includes('¥250.00 × 2 件'), '编辑后列表金额重算为 ¥500.00', editedRowText.slice(0, 120))
  check((await auctionRow.locator('td').filter({ has: page.locator('.thumb') }).locator('img').count()) === 1, '编辑保存后展示图片保留')

  // 状态流转：发货 → 完成
  await auctionRow.locator('.op-icon[aria-label="发货确认"]').click()
  await confirmMessageBox('E2E 发货')
  check(await waitToast('success', '已发货'), '「发货确认」提示已发货')
  check(await waitRowContains('.auction-table', PRODUCT_AUCTION, '已发货'), '列表状态变为已发货')
  auctionRow = rowOf('.auction-table', PRODUCT_AUCTION)
  await auctionRow.locator('.op-icon[aria-label="标记完成"]').click()
  await confirmMessageBox('E2E 完成')
  check(await waitToast('success', '已完成'), '「标记完成」提示已完成')
  check(await waitRowContains('.auction-table', PRODUCT_AUCTION, '已完成'), '列表状态变为已完成')
  auctionRow = rowOf('.auction-table', PRODUCT_AUCTION)
  check((await auctionRow.locator('.op-icon[aria-label="编辑拍卖订单"]').count()) === 0, '已完成拍卖单不再显示编辑按钮')

  // 取消 + 删除（接口造一条待发货单，在页面上操作）
  const toCancelA = await api('/auction-orders', {
    method: 'POST',
    body: JSON.stringify({
      auctionTime: '2026-12-20 21:20:00',
      productName: PRODUCT_AUCTION_CANCEL,
      secondHand: true,
      productStatuses: ['MISB'],
      price: 120,
      quantity: 1,
      customerName: '苏晚棠',
      remark: TAG_AUCTION
    })
  })
  check(toCancelA?.code === 200, '接口创建待取消的拍卖订单')
  await page.locator('.head-actions .el-button', { hasText: '刷新' }).click()
  await page.waitForTimeout(900)
  auctionRow = rowOf('.auction-table', PRODUCT_AUCTION_CANCEL)
  check((await auctionRow.count()) === 1, '列表刷新出现待取消拍卖订单')
  await auctionRow.locator('.op-icon[aria-label="更多操作"]').click()
  await page.waitForTimeout(300)
  await page.locator('.el-dropdown-menu__item:visible', { hasText: '取消订单' }).click()
  await confirmMessageBox('买家悔拍')
  check(await waitToast('success', '已取消'), '取消拍卖订单提示已取消')
  check(await waitRowContains('.auction-table', PRODUCT_AUCTION_CANCEL, '已取消'), '列表状态变为已取消')
  auctionRow = rowOf('.auction-table', PRODUCT_AUCTION_CANCEL)
  await auctionRow.locator('.op-icon[aria-label="更多操作"]').click()
  await page.waitForTimeout(300)
  await page.locator('.el-dropdown-menu__item:visible', { hasText: '删除订单' }).click()
  await page.locator('.el-message-box').waitFor({ timeout: 6000 })
  await page.locator('.el-message-box .el-message-box__btns .el-button--primary').click()
  check(await waitToast('success', '删除成功'), '删除已取消拍卖订单提示删除成功')
  await page.waitForTimeout(700)
  check((await rowOf('.auction-table', PRODUCT_AUCTION_CANCEL).count()) === 0, '删除后列表不再显示该拍卖订单')

  // 筛选：关键字 + 二手类型
  await page.locator('.filter-bar input[placeholder*="拍卖单号"]').fill(STAMP)
  await page.locator('.filter-bar .el-button', { hasText: '查询' }).click()
  await page.waitForTimeout(900)
  const filteredRows = await page.locator('.auction-table .el-table__row').count()
  check(filteredRows >= 1, '关键字筛选出包含测试单的记录', `${filteredRows} 行`)
  await page.locator('.filter-bar .el-select').nth(1).click()
  await page.waitForTimeout(300)
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible', { hasText: '全新拍品' }).click()
  await page.locator('.filter-bar .el-button', { hasText: '查询' }).click()
  await page.waitForTimeout(900)
  check((await page.locator('.auction-table .el-table__row').count()) === 0, '二手类型筛选「全新拍品」排除二手测试单')
  await page.locator('.filter-bar .el-button', { hasText: '重置' }).click()
  await page.waitForTimeout(900)
  check((await page.locator('.auction-table .el-table__row').count()) >= 1, '重置筛选后恢复列表')

  /* ---------- 4. 预售订单 ---------- */
  console.log('\n[4] 预售订单：页面、新增、编辑、流转')
  const menu2 = await openOrderMenu()
  await menu2.locator('.el-menu-item', { hasText: '预售订单' }).first().click()
  await page.waitForURL(/\/order\/presale\/list$/, { timeout: 8000 })
  await page.waitForSelector('.presale-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(800)
  check((await page.locator('.page-title').innerText()).includes('预售订单'), '预售订单列表标题正确')
  kpis = await kpiTexts()
  check(
    kpis[0] === `${preSum.total}单` && kpis[1] === `${preSum.pendingDeposit}单` && kpis[2] === `${preSum.pendingBalance}单` && kpis[3] === `${preSum.finishedCount}单`,
    '预售 KPI 4 项与 summary 接口一致',
    kpis.join(' / ')
  )
  const fundTexts = (await page.locator('.fund-bar .fund-value').allInnerTexts()).map((t) => t.trim())
  check(
    fundTexts[0] === money(preSum.depositReceived) && fundTexts[1] === money(preSum.balancePending) && fundTexts[2] === money(preSum.finishedAmount),
    '资金概览（已收定金 / 待收尾款 / 已完成成交额）与接口一致',
    fundTexts.join(' / ')
  )
  check((await page.locator('.page-desc').innerText()).includes('不受时效影响'), '页面说明写明交期不定、不受时效影响')
  await page.screenshot({ path: '/tmp/presale-list-1440.png' })

  await page.locator('.head-actions .el-button', { hasText: '新增预售订单' }).click()
  await page.waitForURL(/\/order\/presale\/create$/, { timeout: 8000 })
  await page.waitForSelector('.create-layout', { timeout: 8000 })
  await page.waitForTimeout(800)
  check((await page.locator('.page-title').innerText()).replace(/\s+/g, ' ').includes('新增预售订单'), '进入新增预售订单页')
  check((await page.locator('.summary-panel').count()) === 1, '右侧有预售订单摘要面板')

  await formItem('预售商品名称').locator('input').fill(PRODUCT_PRESALE)
  await fillNumber('预售价', 1000)
  await fillNumber('件数', 2)
  await fillNumber('定金', 400)
  await page.waitForTimeout(300)
  const amountStrip = (await page.locator('.amount-strip').innerText()).replace(/\s+/g, ' ')
  check(amountStrip.includes('¥2,000.00') && amountStrip.includes('¥400.00') && amountStrip.includes('¥1,600.00'), '金额预览：总额 ¥2,000.00 / 定金 ¥400.00 / 尾款 ¥1,600.00', amountStrip.slice(0, 120))

  // 定金校验：定金 2500 ≥ 总额 2000 → 被拦截
  await fillNumber('定金', 2500)
  await page.waitForTimeout(300)
  check((await page.locator('.amount-hint').innerText()).includes('定金必须小于订单总额'), '定金超过总额时金额条提示错误')
  await page.locator('.summary-save').click()
  await page.waitForTimeout(600)
  const errTexts = await page.locator('.el-form-item__error').allInnerTexts()
  check(errTexts.some((t) => t.includes('定金必须小于订单总额')), '定金 ≥ 总额保存被表单校验拦截', errTexts.join(' | '))
  check(/\/order\/presale\/create$/.test(page.url()), '校验失败仍停留在预售录入页')

  // 改回 400 并补全信息
  await fillNumber('定金', 400)
  await formItem('到货说明').locator('textarea').fill('预计 2027 年 3 月到货，以实际到货为准（E2E）')
  await page.locator('.customer-select').click()
  await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().click()
  await page.waitForTimeout(300)
  const preCustName = await formItem('客户姓名').locator('input').inputValue()
  check(preCustName.length > 0, '选中大客户自动带出客户姓名', preCustName)
  let preCustPhone = (await formItem('客户电话').locator('input').inputValue()).trim()
  if (!preCustPhone) {
    preCustPhone = '13800138000'
    await formItem('客户电话').locator('input').fill(preCustPhone)
    await page.waitForTimeout(300)
  }
  check(/^1\d{10}$/.test(preCustPhone), '新建预售单有客户电话（大客户带出或手填）', preCustPhone)
  await page.locator('.address-detail input').fill(`文三路 ${STAMP.slice(-4)} 号`)
  await formItem('备注').locator('textarea').fill(TAG_PRESALE)
  await page.waitForTimeout(400)
  await page.screenshot({ path: '/tmp/presale-create-1440.png' })

  await page.locator('.summary-save').click()
  check(await waitToast('success', '创建预售订单成功'), '保存提示「创建预售订单成功」')
  await page.waitForURL(/\/order\/presale\/list$/, { timeout: 8000 })
  await page.waitForSelector('.presale-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(900)

  let presaleRow = rowOf('.presale-table', PRODUCT_PRESALE)
  check((await presaleRow.count()) === 1, '列表出现新建的预售订单')
  const presaleNo = (await presaleRow.locator('.w-name').first().innerText()).trim()
  check(/^PS\d{8}\d{4}$/.test(presaleNo), '预售单号按 PS+日期+序号 自动生成', presaleNo)
  let presaleRowText = (await presaleRow.innerText()).replace(/\s+/g, ' ')
  check(
    presaleRowText.includes('¥2,000.00') && presaleRowText.includes('定金 ¥400.00') && presaleRowText.includes('尾款 ¥1,600.00') && presaleRowText.includes('待付定金'),
    '列表行显示总额 / 定金 / 尾款 / 待付定金',
    presaleRowText.slice(0, 140)
  )

  // 列表接口脱敏：只给掩码；详情接口返回完整电话
  const preListApi = await api(`/presale-orders/page?keyword=${encodeURIComponent(PRODUCT_PRESALE)}&page=1&size=10`)
  const preApiRow = (preListApi?.data?.records || []).find((r) => r.productName === PRODUCT_PRESALE) || {}
  check(
    !('customerPhone' in preApiRow) && /^\d{3}\*{4}\d{4}$/.test(preApiRow.customerPhoneMasked || ''),
    '预售列表接口不下发完整客户电话、只给掩码',
    `${preApiRow.customerPhoneMasked || '—'} / keys=${Object.keys(preApiRow).filter((k) => k.toLowerCase().includes('phone')).join(',')}`
  )
  const preDetailApi = preApiRow.id ? ((await api(`/presale-orders/${preApiRow.id}`))?.data || {}) : {}
  check(
    preDetailApi.customerPhone === preCustPhone,
    '预售详情接口返回完整客户电话',
    preDetailApi.customerPhone || '—'
  )

  // 客户列默认打码，点操作栏眼睛才显示完整号码
  const maskedPhone = (await presaleRow.locator('.phone-text').innerText()).trim()
  check(
    /^\d{3}\*{4}\d{4}$/.test(maskedPhone) && maskedPhone !== preCustPhone,
    '预售列表客户手机号默认打码',
    maskedPhone
  )
  const phoneEye = presaleRow.locator('.op-icon.phone-eye')
  check((await phoneEye.count()) === 1, '操作列有查看手机号的眼睛按钮')
  await phoneEye.click()
  await page.waitForTimeout(800)
  const shownPhone = (await presaleRow.locator('.phone-text').innerText()).trim()
  check(
    shownPhone === preCustPhone && (await phoneEye.getAttribute('aria-label')) === '隐藏手机号',
    '点操作栏眼睛后客户列显示完整手机号',
    shownPhone
  )
  await page.screenshot({ path: '/tmp/presale-list-phone-revealed.png' })
  await phoneEye.click()
  await page.waitForTimeout(400)
  check((await presaleRow.locator('.phone-text').innerText()).trim() === maskedPhone, '再点操作栏眼睛恢复打码')

  // 详情抽屉
  await presaleRow.locator('.op-icon[aria-label="查看详情"]').click()
  const drawer2 = page.locator('.el-drawer:visible')
  await drawer2.waitFor({ timeout: 6000 })
  await page.waitForTimeout(500)
  const drawer2Text = (await drawer2.innerText()).replace(/\s+/g, ' ')
  check(drawer2Text.includes(presaleNo) && drawer2Text.includes(PRODUCT_PRESALE) && drawer2Text.includes('¥1,600.00') && drawer2Text.includes('到货说明'), '预售详情抽屉展示单号 / 商品 / 尾款 / 到货说明')
  check(drawer2Text.includes(preCustPhone), '预售详情抽屉展示完整客户电话', preCustPhone)
  await page.keyboard.press('Escape')
  await page.waitForTimeout(500)

  // 编辑：改定金 500 → 尾款 1500
  await presaleRow.locator('.op-icon[aria-label="编辑预售订单"]').click()
  await page.waitForURL(/\/order\/presale\/create\?id=\d+/, { timeout: 8000 })
  await page.waitForSelector('.create-layout', { timeout: 8000 })
  await page.waitForTimeout(900)
  check((await page.locator('.page-title').innerText()).replace(/\s+/g, ' ').includes('编辑预售订单'), '进入编辑预售订单页')
  check((await formItem('预售商品名称').locator('input').inputValue()) === PRODUCT_PRESALE, '编辑页回填预售商品名称')
  check(
    (await formItem('客户电话').locator('input').inputValue()).trim() === preCustPhone,
    '编辑页回填完整客户电话',
    preCustPhone
  )
  await fillNumber('定金', 500)
  await page.waitForTimeout(300)
  await page.locator('.summary-save').click()
  check(await waitToast('success', '保存成功'), '编辑预售保存提示「保存成功」')
  await page.waitForURL(/\/order\/presale\/list$/, { timeout: 8000 })
  await page.waitForSelector('.presale-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(900)
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE)
  presaleRowText = (await presaleRow.innerText()).replace(/\s+/g, ' ')
  check(presaleRowText.includes('定金 ¥500.00') && presaleRowText.includes('尾款 ¥1,500.00'), '编辑定金后列表尾款重算为 ¥1,500.00', presaleRowText.slice(0, 140))

  // 流转：收定金 → 到货 → 收尾款
  await presaleRow.locator('.op-icon[aria-label="确认收定金"]').click()
  await confirmMessageBox('E2E 定金已收')
  check(await waitToast('success', '已确认收定金'), '「确认收定金」成功')
  check(await waitRowContains('.presale-table', PRODUCT_PRESALE, '已付定金'), '状态变为已付定金')
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE)
  await presaleRow.locator('.op-icon[aria-label="确认到货"]').click()
  await confirmMessageBox('E2E 货已到')
  check(await waitToast('success', '已确认到货'), '「确认到货」成功')
  check(await waitRowContains('.presale-table', PRODUCT_PRESALE, '待付尾款'), '状态变为待付尾款')
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE)
  await presaleRow.locator('.op-icon[aria-label="确认收尾款"]').click()
  await confirmMessageBox('E2E 尾款已收')
  check(await waitToast('success', '已确认收尾款'), '「确认收尾款」成功')
  check(await waitRowContains('.presale-table', PRODUCT_PRESALE, '已完成'), '状态变为已完成')
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE)
  check((await presaleRow.locator('.op-icon[aria-label="编辑预售订单"]').count()) === 0, '已完成预售单不再显示编辑按钮')

  // 取消（填原因）+ 删除
  const toCancelP = await api('/presale-orders', {
    method: 'POST',
    body: JSON.stringify({
      presaleTime: '2026-12-20 21:30:00',
      productName: PRODUCT_PRESALE_CANCEL,
      unitPrice: 600,
      quantity: 1,
      depositAmount: 100,
      customerName: '江砚',
      remark: TAG_PRESALE
    })
  })
  check(toCancelP?.code === 200, '接口创建待取消的预售订单')
  await page.locator('.head-actions .el-button', { hasText: '刷新' }).click()
  await page.waitForTimeout(900)
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE_CANCEL)
  check((await presaleRow.count()) === 1, '列表刷新出现待取消预售订单')
  await presaleRow.locator('.op-icon[aria-label="更多操作"]').click()
  await page.waitForTimeout(300)
  await page.locator('.el-dropdown-menu__item:visible', { hasText: '取消预售' }).click()
  await confirmMessageBox('客户放弃预购')
  check(await waitToast('success', '已取消预售订单'), '取消预售提示成功')
  check(await waitRowContains('.presale-table', PRODUCT_PRESALE_CANCEL, '已取消'), '列表状态变为已取消')
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE_CANCEL)
  await presaleRow.locator('.op-icon[aria-label="查看详情"]').click()
  const drawer3 = page.locator('.el-drawer:visible')
  await drawer3.waitFor({ timeout: 6000 })
  await page.waitForTimeout(500)
  check((await drawer3.innerText()).includes('客户放弃预购'), '取消原因写入详情')
  await page.keyboard.press('Escape')
  await page.waitForTimeout(500)
  presaleRow = rowOf('.presale-table', PRODUCT_PRESALE_CANCEL)
  await presaleRow.locator('.op-icon[aria-label="更多操作"]').click()
  await page.waitForTimeout(300)
  await page.locator('.el-dropdown-menu__item:visible', { hasText: '删除订单' }).click()
  await page.locator('.el-message-box').waitFor({ timeout: 6000 })
  await page.locator('.el-message-box .el-message-box__btns .el-button--primary').click()
  check(await waitToast('success', '删除成功'), '删除已取消预售订单提示删除成功')
  await page.waitForTimeout(700)
  check((await rowOf('.presale-table', PRODUCT_PRESALE_CANCEL).count()) === 0, '删除后列表不再显示该预售订单')

  /* ---------- 5. 权限：财务专员只读、销售专员可录单 ---------- */
  console.log('\n[5] 页面权限：财务只读 / 销售可录单')
  await uiLogin(finance.username, finance.password)
  const finMenu = await openOrderMenu()
  check((await finMenu.locator('.el-menu-item', { hasText: '拍卖订单' }).count()) === 1, '财务可见「拍卖订单」列表入口')
  check((await finMenu.locator('.el-menu-item', { hasText: '预售订单' }).count()) === 1, '财务可见「预售订单」列表入口')
  check((await finMenu.locator('.el-menu-item', { hasText: '新增拍卖订单' }).count()) === 0, '财务菜单不显示「新增拍卖订单」')
  check((await finMenu.locator('.el-menu-item', { hasText: '新增预售订单' }).count()) === 0, '财务菜单不显示「新增预售订单」')

  await page.goto(`${BASE}/order/auction/create`, { waitUntil: 'domcontentloaded' })
  await page.waitForTimeout(900)
  check(new URL(page.url()).pathname === '/order/auction/list', '财务直连 /order/auction/create 被送回拍卖订单列表', new URL(page.url()).pathname)
  await page.waitForSelector('.auction-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(600)
  check((await page.locator('.head-actions .el-button', { hasText: '新增拍卖订单' }).count()) === 0, '财务在拍卖列表看不到「新增拍卖订单」按钮')
  check((await page.locator('.auction-table .op-icon[aria-label="编辑拍卖订单"]').count()) === 0, '财务在拍卖列表看不到编辑按钮')
  await page.goto(`${BASE}/order/presale/create`, { waitUntil: 'domcontentloaded' })
  await page.waitForTimeout(900)
  check(new URL(page.url()).pathname === '/order/presale/list', '财务直连 /order/presale/create 被送回预售订单列表', new URL(page.url()).pathname)
  await page.waitForSelector('.presale-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(600)
  check((await page.locator('.head-actions .el-button', { hasText: '新增预售订单' }).count()) === 0, '财务在预售列表看不到「新增预售订单」按钮')
  check((await page.locator('.presale-table .op-icon[aria-label="编辑预售订单"]').count()) === 0, '财务在预售列表看不到编辑按钮')

  await uiLogin(sales.username, sales.password)
  const salesMenu = await openOrderMenu()
  check((await salesMenu.locator('.el-menu-item', { hasText: '新增拍卖订单' }).count()) === 1, '销售可见「新增拍卖订单」菜单')
  check((await salesMenu.locator('.el-menu-item', { hasText: '新增预售订单' }).count()) === 1, '销售可见「新增预售订单」菜单')
  await page.goto(`${BASE}/order/auction/create`, { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.create-layout', { timeout: 10000 })
  await page.waitForTimeout(600)
  check(new URL(page.url()).pathname === '/order/auction/create', '销售可进入新增拍卖订单页')
  await page.goto(`${BASE}/order/presale/create`, { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.create-layout', { timeout: 10000 })
  await page.waitForTimeout(600)
  check(new URL(page.url()).pathname === '/order/presale/create', '销售可进入新增预售订单页')

  /* ---------- 6. 1280 宽度无横向溢出 ---------- */
  console.log('\n[6] 响应式：1280 宽度')
  await uiLogin('admin', admin.password)
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.goto(`${BASE}/order/auction/list`, { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.auction-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(900)
  let overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  check(overflow <= 1, '1280 宽度拍卖订单列表无横向溢出', `溢出 ${overflow}px`)
  await page.screenshot({ path: '/tmp/auction-list-1280.png' })
  await page.goto(`${BASE}/order/presale/list`, { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.presale-table .el-table__row', { timeout: 10000 })
  await page.waitForTimeout(900)
  overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  check(overflow <= 1, '1280 宽度预售订单列表无横向溢出', `溢出 ${overflow}px`)
  const preWrap = await page.evaluate(() => {
    const wrap = document.querySelector('.presale-table .el-table__body-wrapper .el-scrollbar__wrap') || document.querySelector('.presale-table .el-scrollbar__wrap')
    return wrap ? { client: wrap.clientWidth, scroll: wrap.scrollWidth } : null
  })
  check(!preWrap || preWrap.scroll <= preWrap.client + 1, '1280 宽度预售列表表格内部无横向滚动', JSON.stringify(preWrap))
  await page.screenshot({ path: '/tmp/presale-list-1280.png' })

  /* ---------- 7. 运行时报错 ---------- */
  console.log('\n[7] 运行时检查')
  check(pageErrors.length === 0, '页面无运行时报错', pageErrors.slice(0, 3).join(' | '))

  await browser.close()

  /* ---------- 清理 ---------- */
  console.log('\n[清理]')
  for (const id of [userR1?.data, userR2?.data]) {
    if (id) await api(`/system/users/${id}`, { method: 'DELETE' })
  }
  console.log('✓ 已通过接口删除临时账号')
  if (process.env.MYSQL_PWD) {
    const sql = [
      `DELETE FROM auction_order WHERE remark LIKE '${TAG_AUCTION}%' OR product_name LIKE 'E2E拍品-%'`,
      `DELETE FROM presale_order WHERE remark LIKE '${TAG_PRESALE}%' OR product_name LIKE 'E2E预售品-%'`,
      `DELETE FROM sys_user WHERE username LIKE 'ap_sales_%' OR username LIKE 'ap_fin_%'`
    ].join('; ')
    try {
      execSync(`mysql -uroot figure_erp -e "${sql}"`, { env: process.env, stdio: 'pipe' })
      console.log('✓ 测试订单与临时账号已物理清理')
    } catch (e) {
      console.log('✗ 物理清理失败：' + (e.stderr ? e.stderr.toString() : e.message))
    }
  } else {
    console.log('（未设置 MYSQL_PWD，跳过物理清理：已完成 / 已删除的测试单仍留在库里）')
  }

  console.log(`\n${failed === 0 ? '全部通过' : `失败 ${failed} 项`}`)
  process.exit(failed === 0 ? 0 : 1)
})().catch((e) => {
  console.error('E2E 异常终止：', e)
  process.exit(2)
})
