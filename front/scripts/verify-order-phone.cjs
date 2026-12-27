/**
 * 「所有订单」客户手机号打码 + 操作栏眼睛查看 E2E 回归。
 *
 * 覆盖：
 *  1. 接口：列表不下发完整手机号（customerPhone 缺失），只给 customerPhoneMasked；详情接口返回完整号码；按电话搜索命中后出参仍脱敏
 *  2. 列表：客户列只显示掩码、列内无眼睛按钮；操作列首位有查看手机号的眼睛（详情按钮为文档图标）
 *  3. 点眼睛调详情显示完整号码 / 再点恢复打码；翻页或刷新后恢复打码
 *  4. 详情抽屉显示完整号码；编辑弹窗回填完整号码（保存不会把电话冲空）
 *  5. 1440 / 1280 宽度无横向溢出；页面无运行时报错
 *
 * 测试数据用时间戳生成，结束时通过接口删除。
 * 跑法：cd front && env -u NODE_OPTIONS node scripts/verify-order-phone.cjs
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = String(Date.now()).slice(-8)
const CUSTOMER = `E2E电话-${STAMP}`
const PHONE_RAW = `138${STAMP.padStart(8, '0').slice(-8)}`
const PHONE_MASKED = `${PHONE_RAW.slice(0, 3)}****${PHONE_RAW.slice(-4)}`
const PRODUCT = `E2E电话手办-${STAMP}`

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed += 1
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

let token = ''
let createdId = null

async function api(path, options = {}) {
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

async function apiLogin() {
  const candidates = [process.env.E2E_PASSWORD, 'admin123', 'admin123'].filter(Boolean)
  for (const password of candidates) {
    const body = await api('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username: 'admin', password })
    })
    if (body?.data?.token) return { token: body.data.token, password }
  }
  throw new Error('admin 登录失败，请用 E2E_PASSWORD 指定密码')
}

;(async () => {
  const login = await apiLogin()
  token = login.token
  console.log(`✓ 接口登录成功（密码 ${login.password}）\n`)

  /* ---------- 1. 造一条带完整电话的待发货订单 ---------- */
  const createRes = await api('/orders', {
    method: 'POST',
    body: JSON.stringify({
      channel: 'PDD',
      orderTime: new Date().toISOString().slice(0, 19).replace('T', ' '),
      customerName: CUSTOMER,
      customerPhone: PHONE_RAW,
      items: [{ productName: PRODUCT, unitPrice: 199, quantity: 1 }]
    })
  })
  createdId = createRes?.data || null
  check(!!createdId, '测试订单创建成功', String(createdId))
  if (!createdId) {
    console.error('创建失败：', JSON.stringify(createRes))
    process.exit(1)
  }

  /* ---------- 2. 接口脱敏口径 ---------- */
  const pageRes = await api('/orders/page?page=1&size=10&keyword=' + encodeURIComponent(CUSTOMER))
  const rec = (pageRes?.data?.records || []).find((r) => r.id === createdId) || {}
  check(
    !('customerPhone' in rec) && rec.customerPhoneMasked === PHONE_MASKED,
    '列表接口不下发完整手机号、只给掩码',
    `keys=${Object.keys(rec).filter((k) => k.toLowerCase().includes('phone')).join(',')} / ${rec.customerPhoneMasked}`
  )
  const detailRes = await api(`/orders/${createdId}`)
  check(detailRes?.data?.customerPhone === PHONE_RAW, '详情接口返回完整手机号', detailRes?.data?.customerPhone)
  const searchRes = await api('/orders/page?page=1&size=10&keyword=' + encodeURIComponent(PHONE_RAW))
  const hit = (searchRes?.data?.records || []).find((r) => r.id === createdId) || {}
  check(
    !('customerPhone' in hit) && hit.customerPhoneMasked === PHONE_MASKED,
    '按完整电话搜索命中后出参仍脱敏',
    hit.customerPhoneMasked
  )

  /* ---------- 3. 浏览器验证 ---------- */
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } })
  const page = await context.newPage()
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  try {
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', login.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })

    await page.goto(`${BASE}/order/list`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.order-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(600)

    // 搜索定位测试单
    await page.locator('input[placeholder="订单号 / 客户 / 电话 / 商品名"]').fill(CUSTOMER)
    await page.locator('.filter-bar button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const row = page.locator('.order-table .el-table__row', { hasText: CUSTOMER }).first()
    check((await row.count()) === 1, '搜索后列表出现测试订单行')

    // 列顺序与按钮位置
    const headers = (await page.locator('.order-table .el-table__header th .cell').allInnerTexts())
      .map((t) => t.replace(/\s+/g, ' ').trim())
      .filter(Boolean)
    check(headers[headers.length - 1] === '操作', '最后一列为操作列', headers.join(' | '))

    // 客户列：只显示掩码，且列内没有按钮
    const customerCell = row.locator('td').filter({ has: page.locator('.phone-text') })
    const maskedText = (await customerCell.locator('.phone-text').innerText()).trim()
    check(maskedText === PHONE_MASKED, '客户列手机号默认打码', maskedText)
    check((await customerCell.locator('button').count()) === 0, '客户列内没有眼睛按钮')

    // 操作列：眼睛在首位、详情按钮改用文档图标（不再用眼睛图标）
    const opCell = row.locator('td').last()
    const phoneEye = opCell.locator('.op-icon.phone-eye')
    check((await phoneEye.count()) === 1, '操作列有查看手机号的眼睛按钮')
    check(
      await opCell.locator('.op-bar > *').first().evaluate((el) => el.classList.contains('phone-eye')),
      '眼睛按钮位于操作列首位'
    )
    check((await opCell.locator('.op-icon[aria-label="查看详情"]').count()) === 1, '操作列保留查看详情按钮')
    const detailIconSvg = await opCell.locator('.op-icon[aria-label="查看详情"] svg').innerHTML().catch(() => '')
    const eyeIconSvg = await phoneEye.locator('svg').innerHTML().catch(() => '')
    check(detailIconSvg !== eyeIconSvg && detailIconSvg.includes('path'), '详情按钮不再是眼睛图标（改为文档图标）')

    // 点眼睛查看 / 隐藏
    await phoneEye.click()
    await page.waitForTimeout(700)
    const shown = (await customerCell.locator('.phone-text').innerText()).trim()
    check(shown === PHONE_RAW && !shown.includes('*'), '点操作栏眼睛后客户列显示完整手机号', shown)
    check((await phoneEye.getAttribute('aria-label')) === '隐藏手机号', '展开后眼睛 aria-label 变为「隐藏手机号」')
    await page.screenshot({ path: '/tmp/order-list-phone-revealed.png' })

    await phoneEye.click()
    await page.waitForTimeout(300)
    const restored = (await customerCell.locator('.phone-text').innerText()).trim()
    check(restored === PHONE_MASKED, '再点眼睛恢复打码', restored)

    // 翻页 / 刷新后恢复打码：展开后再点查询
    await phoneEye.click()
    await page.waitForTimeout(600)
    await page.locator('.filter-bar button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const rowAfterSearch = page.locator('.order-table .el-table__row', { hasText: CUSTOMER }).first()
    const maskedAfter = (await rowAfterSearch.locator('.phone-text').innerText()).trim()
    check(maskedAfter === PHONE_MASKED, '重新查询后恢复打码', maskedAfter)

    // 详情抽屉：完整号码
    await rowAfterSearch.locator('.op-icon[aria-label="查看详情"]').click()
    const drawer = page.locator('.el-drawer:visible')
    await drawer.waitFor({ timeout: 6000 })
    await page.waitForTimeout(600)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes(PHONE_RAW), '详情抽屉显示完整手机号', PHONE_RAW)
    await page.keyboard.press('Escape')
    await page.waitForTimeout(500)

    // 编辑弹窗：完整号码回填，取消不改
    await rowAfterSearch.locator('.op-icon[aria-label="编辑订单"]').click()
    const dialog = page.locator('.el-dialog:visible')
    await dialog.waitFor({ timeout: 8000 })
    await page.waitForTimeout(1000)
    const phoneInput = dialog.locator('input[placeholder="方便客服联系，可空"]')
    check((await phoneInput.inputValue()) === PHONE_RAW, '编辑弹窗回填完整客户电话', await phoneInput.inputValue())
    await dialog.locator('.el-dialog__footer button', { hasText: '取消' }).click()
    await page.waitForTimeout(500)

    // 配置回默认列表（清空搜索）
    await page.locator('input[placeholder="订单号 / 客户 / 电话 / 商品名"]').fill('')
    await page.locator('.filter-bar button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)

    /* ---------- 4. 1440 / 1280 无横向溢出 ---------- */
    const measure = () =>
      page.evaluate(() => {
        const wrap = document.querySelector('.order-table .el-scrollbar__wrap')
        return {
          doc: document.documentElement.scrollWidth - window.innerWidth,
          wrapScroll: wrap ? wrap.scrollWidth : 0,
          wrapClient: wrap ? wrap.clientWidth : 0
        }
      })
    const m1440 = await measure()
    check(
      m1440.doc <= 1 && m1440.wrapScroll <= m1440.wrapClient + 1,
      '1440 宽度订单列表无横向溢出',
      `doc+${m1440.doc} / table ${m1440.wrapScroll}/${m1440.wrapClient}`
    )
    await page.screenshot({ path: '/tmp/order-list-1440-v235.png' })

    await page.setViewportSize({ width: 1280, height: 900 })
    await page.waitForTimeout(600)
    const m1280 = await measure()
    check(
      m1280.doc <= 1 && m1280.wrapScroll <= m1280.wrapClient + 1,
      '1280 宽度订单列表无横向溢出',
      `doc+${m1280.doc} / table ${m1280.wrapScroll}/${m1280.wrapClient}`
    )
    await page.screenshot({ path: '/tmp/order-list-1280-v235.png' })

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.slice(0, 2).join(' | '))
  } finally {
    await browser.close()
    if (createdId) {
      const del = await api(`/orders/${createdId}`, { method: 'DELETE' })
      check(del?.code === 200, '清理测试订单', JSON.stringify(del?.message ?? del?.code))
    }
  }

  console.log(`\n${failed === 0 ? '全部通过' : `${failed} 项失败`}`)
  process.exit(failed === 0 ? 0 : 1)
})().catch((err) => {
  console.error(err)
  process.exit(1)
})
