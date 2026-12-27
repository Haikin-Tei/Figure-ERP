/**
 * 优惠管理（v2.37）E2E 回归：
 *  1. 左侧菜单出现「优惠管理」→「创建优惠券 / 优惠券列表」
 *  2. 创建页：满减券（满 100 减 20）选指定客户发放 → 跳优惠券列表，券码 / 规则 / 状态正确
 *  3. 创建页：折扣券（9.5 折，最高优惠 30 元），发放后 N 天有效，按客群「全部维护中客户」批量发放
 *  4. 券列表：KPI、列表字段、列表不发明文手机号（详情返回完整手机号）
 *  5. 核销：折扣券订单 100 元优惠 5.00；订单 1000 元封顶 30.00；满减券未达门槛拦截、达到门槛减 20.00
 *  6. 作废：未使用券可作废并记录原因；核销 / 作废 / 过期后不能再操作
 *  7. 详情抽屉、筛选（状态 / 类型）、1440 / 1280 布局、页面无运行时报错
 *
 * 测试数据名称以 E2E 开头，finally 里通过 SQL 清理（无删除券接口，仅清理本脚本创建的数据）。
 */
const { chromium } = require('playwright-core')
const { execFileSync } = require('child_process')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const FULL_NAME = `E2E满减-${STAMP}`
const DISC_NAME = `E2E折扣-${STAMP}`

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
  const password = process.env.E2E_PASSWORD || 'admin123'
  const body = await api('/auth/login', {
    method: 'POST',
    body: JSON.stringify({ username: 'admin', password })
  })
  if (!body?.data?.token) throw new Error(`admin 登录失败：${JSON.stringify(body)}`)
  return body.data.token
}

function cleanupDb() {
  const sql = [
    "DELETE i FROM promo_coupon_issue i JOIN promo_coupon c ON i.coupon_id = c.id WHERE c.name LIKE 'E2E%';",
    "DELETE FROM promo_coupon WHERE name LIKE 'E2E%';"
  ].join(' ')
  try {
    execFileSync('mysql', ['-h127.0.0.1', '-uroot', 'figure_erp', '-e', sql], {
      env: { ...process.env, MYSQL_PWD: process.env.MYSQL_PWD || 'Genshin20200915' },
      stdio: 'pipe'
    })
    console.log('[cleanup] 已清理 E2E 优惠券与发券记录')
  } catch (e) {
    console.log('[cleanup] DB 清理失败：' + String(e.stderr || e.message).slice(0, 300))
  }
}

function moneyText(n) {
  return Number(n || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

;(async () => {
  token = await apiLogin()
  console.log('✓ 接口登录成功\n')

  const beforeSummary = (await api('/promo/coupons/summary'))?.data || {
    total: 0, unused: 0, used: 0, expired: 0, voidCount: 0, usedDiscountAmount: 0
  }
  const groups = (await api('/promo/customer-groups'))?.data || []
  const allGroup = groups.find((g) => g.code === 'ALL')
  if (!allGroup || !allGroup.customerCount) throw new Error('客群「全部维护中客户」为空，请先在大客户目录维护客户档案')
  const ALL_COUNT = Number(allGroup.customerCount)
  console.log(`✓ 基线：已发 ${beforeSummary.total} 张；客群 ALL=${ALL_COUNT} 人`)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1440, height: 950 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  let fullCouponId = 0
  let discCouponId = 0

  try {
    /* ==================== 0. 登录 + 菜单 ==================== */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', process.env.E2E_PASSWORD || 'admin123')
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(600)

    const promoTitle = page.locator('.sidebar-menu .el-sub-menu__title', { hasText: '优惠管理' }).first()
    check((await promoTitle.count()) === 1, '左侧菜单出现一级目录「优惠管理」')
    await promoTitle.click()
    await page.waitForTimeout(400)
    const sidebarText = (await page.locator('.sidebar-menu').innerText()).replace(/\s+/g, ' ')
    check(sidebarText.includes('创建优惠券') && sidebarText.includes('优惠券列表'), '「优惠管理」下有创建优惠券 / 优惠券列表', sidebarText.slice(0, 120))
    await page.locator('.sidebar-menu .el-menu-item', { hasText: '创建优惠券' }).first().click()
    await page.waitForURL(/\/promo\/coupon\/create$/, { timeout: 8000 })
    await page.waitForSelector('.coupon-name-input input', { timeout: 10000 })
    await page.waitForTimeout(700)
    check((await page.locator('.coupon-form').innerText()).includes('满减券') && (await page.locator('.coupon-form').innerText()).includes('折扣券'), '创建页有满减券 / 折扣券两种券类型')

    /* ==================== 1. 创建满减券：指定客户 ==================== */
    await page.locator('.coupon-name-input input').fill(FULL_NAME)
    const previewFull = (await page.locator('.rule-preview-text').first().innerText()).trim()
    check(previewFull === '满100减20', '满减券券面预览「满100减20」', previewFull)

    await page.locator('.customer-select').click()
    await page.waitForTimeout(400)
    await page.locator('.el-select-dropdown__item:visible').first().click()
    await page.waitForTimeout(300)
    await page.locator('.page-title').click()
    await page.waitForTimeout(300)
    const summaryFull = (await page.locator('.summary-panel').innerText()).replace(/\s+/g, ' ')
    check(summaryFull.includes('指定客户 1 位'), '摘要显示指定客户 1 位', summaryFull.slice(0, 160))
    await page.screenshot({ path: '/tmp/promo-create-full-1440.png' })

    await page.locator('.submit-btn').click()
    await page.waitForURL(/\/promo\/coupon\/list\?couponId=\d+/, { timeout: 12000 })
    await page.waitForSelector('.coupon-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(700)
    fullCouponId = Number(new URL(page.url()).searchParams.get('couponId'))
    const fullRowText = (await page.locator('.coupon-table .el-table__row').first().innerText()).replace(/\s+/g, ' ')
    check(fullRowText.includes(FULL_NAME) && fullRowText.includes('满100减20'), '满减券已落库并在列表展示', fullRowText.slice(0, 120))
    check(fullRowText.includes('未使用') && fullRowText.includes('指定客户'), '满减券状态未使用、发放来源指定客户')
    check((await page.locator('.coupon-scope-tag').count()) === 1, '创建成功跳转列表并带「仅看本次创建的券」筛选')
    const fullPage = await api(`/promo/coupons/page?page=1&size=20&couponId=${fullCouponId}`)
    const fullIssue = fullPage?.data?.records?.[0]
    check(!!fullIssue && fullIssue.couponType === 'FULL_REDUCTION' && Number(fullIssue.reduceAmount) === 20 && fullIssue.status === 'U', '接口核对满减券明细', fullIssue ? `code=${fullIssue.couponCode}` : '无记录')
    check(fullIssue && fullIssue.customerPhone === undefined && /^\d{3}\*{4}\d{4}$/.test(fullIssue.customerPhoneMasked || ''), '列表不发明文手机号、只给掩码', fullIssue?.customerPhoneMasked)
    if (fullIssue) {
      const fullDetail = await api(`/promo/coupons/${fullIssue.id}`)
      check(!!fullDetail?.data?.customerPhone && fullDetail.data.customerPhone === fullIssue.customerPhoneMasked?.replace('****', fullDetail.data.customerPhone.slice(3, 7)), '详情返回完整客户手机号', fullDetail?.data?.customerPhone)
    }

    /* ==================== 2. 创建折扣券：按客群发放 ==================== */
    await page.locator('.head-actions button', { hasText: '创建优惠券' }).click()
    await page.waitForURL(/\/promo\/coupon\/create$/, { timeout: 8000 })
    await page.waitForSelector('.coupon-name-input input', { timeout: 10000 })
    await page.waitForTimeout(600)
    await page.locator('.coupon-name-input input').fill(DISC_NAME)
    await page.locator('.coupon-type-group .el-radio-button', { hasText: '折扣券' }).click()
    await page.waitForSelector('.discount-input input', { timeout: 5000 })
    await page.waitForTimeout(300)
    const previewDisc = (await page.locator('.rule-preview-text').first().innerText()).trim()
    check(previewDisc === '9.5折，最高优惠30元', '折扣券券面预览「9.5折，最高优惠30元」', previewDisc)

    await page.locator('.coupon-validity-group .el-radio-button', { hasText: '发放后 N 天有效' }).click()
    await page.waitForSelector('.valid-days-input input', { timeout: 5000 })
    await page.waitForTimeout(200)
    check((await page.locator('.valid-days-input input').inputValue()) === '30', '有效期切换为发放后 N 天，默认 30 天')

    await page.locator('.target-type-group .el-radio-button', { hasText: '按客群' }).click()
    await page.waitForSelector('.group-select', { timeout: 5000 })
    await page.waitForTimeout(300)
    await page.locator('.group-select').click()
    await page.waitForTimeout(500)
    await page.locator('.el-select-dropdown__item:visible', { hasText: '全部维护中客户' }).first().click()
    await page.waitForTimeout(500)
    const groupDetail = (await page.locator('.group-detail').innerText().catch(() => '')).replace(/\s+/g, ' ')
    check(groupDetail.includes(`命中 ${ALL_COUNT} 位客户`), `选中客群显示命中 ${ALL_COUNT} 位客户`, groupDetail.slice(0, 120))
    const summaryDisc = (await page.locator('.summary-panel').innerText()).replace(/\s+/g, ' ')
    check(summaryDisc.includes(`客群：全部维护中客户（${ALL_COUNT} 人）`), '摘要显示按客群发放')
    check(summaryDisc.includes(`${ALL_COUNT} 张`), '摘要显示本次发放张数 = 客群人数 × 每人张数', `期望 ${ALL_COUNT} 张`)
    await page.screenshot({ path: '/tmp/promo-create-discount-1440.png' })

    await page.locator('.submit-btn').click()
    await page.waitForURL(/\/promo\/coupon\/list\?couponId=\d+/, { timeout: 12000 })
    await page.waitForFunction(
      (n) => document.querySelectorAll('.coupon-table .el-table__row').length === n,
      ALL_COUNT,
      { timeout: 15000 }
    )
    await page.waitForTimeout(600)
    discCouponId = Number(new URL(page.url()).searchParams.get('couponId'))
    const discRowsText = await page.locator('.coupon-table .el-table__row').allInnerTexts()
    check(new Set(discRowsText.map((t) => t.replace(/\s+/g, ' '))).size === ALL_COUNT, `按客群发放生成 ${ALL_COUNT} 张独立券`)
    check(discRowsText.every((t) => t.includes(DISC_NAME) && t.includes('9.5折，最高优惠30元') && t.includes('未使用')), '折扣券行展示名称 / 规则 / 未使用')
    check(discRowsText.every((t) => t.includes('客群：全部维护中客户')), '折扣券行展示发放来源「客群：全部维护中客户」')
    const discPage = await api(`/promo/coupons/page?page=1&size=50&couponId=${discCouponId}`)
    const discIssues = discPage?.data?.records || []
    const distinctCodes = new Set(discIssues.map((i) => i.couponCode))
    check(discIssues.length === ALL_COUNT && distinctCodes.size === ALL_COUNT && discIssues.every((i) => i.couponCode.startsWith('CP')), '每张券券码唯一且为 CP 开头', discIssues.map((i) => i.couponCode).slice(0, 3).join(','))
    const sample = discIssues[0]
    const daysDiff = (new Date(sample.validEnd).getTime() - new Date(sample.validStart).getTime()) / 86400000
    check(Math.abs(daysDiff - 30) < 0.01, '发放后 N 天有效按每张券发放时刻换算到期时间', `${daysDiff.toFixed(4)} 天`)
    await page.screenshot({ path: '/tmp/promo-list-discount-1440.png' })

    /* ==================== 3. 核销折扣券：5.00 / 封顶 30.00 ==================== */
    const code1 = discIssues[0].couponCode
    const code2 = discIssues[1].couponCode
    const rowByCode = (code) => page.locator('.coupon-table .el-table__row', { hasText: code }).first()

    await rowByCode(code1).locator('button[aria-label="核销优惠券"]').click()
    const redeemDlg = page.locator('.redeem-dialog')
    await redeemDlg.waitFor({ state: 'visible', timeout: 6000 })
    await redeemDlg.locator('.redeem-amount-input input').fill('100')
    await page.waitForTimeout(400)
    const preview1 = (await redeemDlg.locator('.redeem-preview').innerText()).replace(/\s+/g, ' ')
    check(preview1.includes('¥5.00'), '核销弹窗：订单 100 元按 9.5 折预览优惠 ¥5.00', preview1)
    await redeemDlg.locator('.redeem-order-input input').fill('SO-E2E-DISC-1')
    await redeemDlg.locator('.redeem-submit-btn').click()
    await page.waitForTimeout(1100)
    const toast1 = (await page.locator('.el-message--success').last().innerText().catch(() => '')).trim()
    check(toast1.includes('核销成功，本次优惠 ¥5.00'), '核销成功提示本次优惠 ¥5.00', toast1)
    await page.waitForFunction(
      (code) => {
        const rows = Array.from(document.querySelectorAll('.coupon-table .el-table__row'))
        const r = rows.find((el) => (el.textContent || '').includes(code))
        return !!r && (r.textContent || '').includes('已核销')
      },
      code1,
      { timeout: 8000 }
    )
    await page.waitForTimeout(300)
    const row1Text = (await rowByCode(code1).innerText()).replace(/\s+/g, ' ')
    check(row1Text.includes('已核销') && row1Text.includes('−¥5.00'), '列表行显示已核销与优惠 −¥5.00', row1Text.slice(0, 160))
    check(row1Text.includes('SO-E2E-DISC-1') && row1Text.includes('订单 ¥100.00'), '列表行显示核销订单号与订单金额')
    check((await rowByCode(code1).locator('button[aria-label="核销优惠券"]').count()) === 0, '已核销后不再显示核销按钮')
    check((await rowByCode(code1).locator('button[aria-label="作废优惠券"]').count()) === 0, '已核销后不再显示作废按钮')

    await rowByCode(code2).locator('button[aria-label="核销优惠券"]').click()
    await redeemDlg.waitFor({ state: 'visible', timeout: 6000 })
    await redeemDlg.locator('.redeem-amount-input input').fill('1000')
    await page.waitForTimeout(400)
    const preview2 = (await redeemDlg.locator('.redeem-preview').innerText()).replace(/\s+/g, ' ')
    check(preview2.includes('¥30.00'), '核销弹窗：订单 1000 元折扣优惠封顶 ¥30.00', preview2)
    await redeemDlg.locator('.redeem-submit-btn').click()
    await page.waitForTimeout(1100)
    const row2Text = (await rowByCode(code2).innerText()).replace(/\s+/g, ' ')
    check(row2Text.includes('已核销') && row2Text.includes('−¥30.00'), '列表行显示封顶优惠 −¥30.00', row2Text.slice(0, 160))

    const detail1 = (await api(`/promo/coupons/${discIssues[0].id}`))?.data || {}
    check(detail1.status === 'D' && Number(detail1.usedDiscountAmount) === 5 && Number(detail1.usedOrderAmount) === 100, '接口核对折扣券优惠 5 元落库', `${detail1.usedDiscountAmount}/${detail1.usedOrderAmount}`)
    check(detail1.usedOrderNo === 'SO-E2E-DISC-1' && detail1.usedBy === '系统管理员', '接口记录核销订单号与核销人', `${detail1.usedOrderNo} / ${detail1.usedBy}`)
    const detail2 = (await api(`/promo/coupons/${discIssues[1].id}`))?.data || {}
    check(detail2.status === 'D' && Number(detail2.usedDiscountAmount) === 30, '接口核对折扣券封顶 30 元落库', String(detail2.usedDiscountAmount))

    /* ==================== 4. 核销满减券：门槛校验 + 减 20 ==================== */
    await page.goto(`${BASE}/promo/coupon/list`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.coupon-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(700)
    await page.locator('.coupon-keyword-input input').fill(FULL_NAME)
    await page.locator('.coupon-search-btn').click()
    await page.waitForTimeout(800)
    check((await page.locator('.coupon-table .el-table__row').count()) === 1, '按满减券名称搜索命中 1 张')
    const fullRow = page.locator('.coupon-table .el-table__row', { hasText: FULL_NAME }).first()
    await fullRow.locator('button[aria-label="核销优惠券"]').click()
    await redeemDlg.waitFor({ state: 'visible', timeout: 6000 })
    await redeemDlg.locator('.redeem-amount-input input').fill('50')
    await page.waitForTimeout(400)
    const previewLow = (await redeemDlg.locator('.redeem-preview').innerText()).replace(/\s+/g, ' ')
    check(previewLow.includes('未达到使用门槛') && previewLow.includes('满100元可用'), '订单 50 元未达门槛：弹窗提示不可核销', previewLow)
    check(await redeemDlg.locator('.redeem-submit-btn').isDisabled(), '未达门槛时确认核销按钮禁用')
    await redeemDlg.locator('.redeem-amount-input input').fill('200')
    await page.waitForTimeout(400)
    const previewFullOk = (await redeemDlg.locator('.redeem-preview').innerText()).replace(/\s+/g, ' ')
    check(previewFullOk.includes('¥20.00'), '订单 200 元达到门槛：预览优惠 ¥20.00', previewFullOk)
    await redeemDlg.locator('.redeem-order-input input').fill('SO-E2E-FULL-1')
    await redeemDlg.locator('.redeem-submit-btn').click()
    await page.waitForTimeout(1100)
    const toastFull = (await page.locator('.el-message--success').last().innerText().catch(() => '')).trim()
    check(toastFull.includes('核销成功，本次优惠 ¥20.00'), '满减券核销成功提示 ¥20.00', toastFull)
    await page.waitForTimeout(400)
    const fullRowAfter = (await page.locator('.coupon-table .el-table__row', { hasText: FULL_NAME }).first().innerText()).replace(/\s+/g, ' ')
    check(fullRowAfter.includes('已核销') && fullRowAfter.includes('−¥20.00'), '满减券列表行显示已核销与 −¥20.00', fullRowAfter.slice(0, 160))
    const fullAfter = (await api(`/promo/coupons/${fullIssue.id}`))?.data || {}
    check(fullAfter.status === 'D' && Number(fullAfter.usedDiscountAmount) === 20 && Number(fullAfter.usedOrderAmount) === 200, '接口核对满减券核销落库')

    const afterRedeemSummary = (await api('/promo/coupons/summary'))?.data || {}
    check(
      Number(afterRedeemSummary.used) === Number(beforeSummary.used) + 3 &&
      Number(afterRedeemSummary.usedDiscountAmount) === Number(beforeSummary.usedDiscountAmount) + 55,
      '统计：已核销 +3、累计核销优惠 +55',
      `used=${afterRedeemSummary.used} amount=${afterRedeemSummary.usedDiscountAmount}`
    )

    /* ==================== 5. 作废：未使用券 ==================== */
    await page.locator('.coupon-keyword-input input').fill(DISC_NAME)
    await page.locator('.coupon-search-btn').click()
    await page.waitForTimeout(900)
    const voidRow = page.locator('.coupon-table .el-table__row', { has: page.locator('button[aria-label="作废优惠券"]') }).first()
    const voidCode = (await voidRow.locator('.code-text').first().innerText()).trim()
    check(!!voidCode, '找到可作废的未使用券', voidCode)
    await voidRow.locator('button[aria-label="作废优惠券"]').click()
    const msgBox = page.locator('.el-message-box')
    await msgBox.waitFor({ state: 'visible', timeout: 6000 })
    await msgBox.locator('input').first().fill('E2E 测试作废')
    await msgBox.locator('.el-message-box__btns .el-button--primary').click()
    await page.waitForTimeout(1100)
    const toastVoid = (await page.locator('.el-message--success').last().innerText().catch(() => '')).trim()
    check(toastVoid.includes('优惠券已作废'), '作废成功提示', toastVoid)
    await page.waitForTimeout(400)
    const voidRowAfter = (await page.locator('.coupon-table .el-table__row', { hasText: voidCode }).first().innerText()).replace(/\s+/g, ' ')
    check(voidRowAfter.includes('已作废') && voidRowAfter.includes('E2E 测试作废'), '列表行显示已作废与作废原因', voidRowAfter.slice(0, 160))
    check((await page.locator('.coupon-table .el-table__row', { hasText: voidCode }).first().locator('button[aria-label="作废优惠券"]').count()) === 0, '已作废后不再显示作废按钮')
    const voidDetail = (await api(`/promo/coupons/${discIssues.find((i) => i.couponCode === voidCode)?.id || 0}`))?.data || {}
    check(voidDetail.status === 'V' && voidDetail.voidReason === 'E2E 测试作废' && voidDetail.voidBy === '系统管理员', '接口核对作废状态 / 原因 / 作废人')

    /* ==================== 6. 详情抽屉 ==================== */
    const usedRow = page.locator('.coupon-table .el-table__row', { hasText: code1 }).first()
    await usedRow.locator('button[aria-label="查看详情"]').click()
    const drawer = page.locator('.el-drawer:visible')
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(700)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes(code1) && drawerText.includes('核销信息'), '详情抽屉展示券码与核销信息')
    check(drawerText.includes('实际优惠') && drawerText.includes('¥5.00'), '详情抽屉展示实际优惠 ¥5.00')
    check(drawerText.includes('SO-E2E-DISC-1') && drawerText.includes('系统管理员'), '详情抽屉展示核销订单号与核销人')
    if (detail1.customerPhone) {
      check(drawerText.includes(detail1.customerPhone), '详情抽屉展示完整客户手机号', detail1.customerPhone)
    }
    await page.screenshot({ path: '/tmp/promo-detail-1440.png' })
    await page.keyboard.press('Escape')
    await page.waitForTimeout(600)

    /* ==================== 7. 筛选：状态 / 类型 ==================== */
    await page.locator('.coupon-reset-btn').click()
    await page.waitForTimeout(900)
    await page.locator('.coupon-status-filter').click()
    await page.waitForTimeout(400)
    await page.locator('.el-select-dropdown__item:visible', { hasText: '已核销' }).first().click()
    await page.waitForTimeout(900)
    const usedRows = await page.locator('.coupon-table .el-table__row').allInnerTexts()
    check(usedRows.length === 3 && usedRows.every((t) => t.includes('已核销')), '按状态「已核销」筛选命中 3 张', `rows=${usedRows.length}`)

    await page.locator('.coupon-type-filter').click()
    await page.waitForTimeout(400)
    await page.locator('.el-select-dropdown__item:visible', { hasText: '折扣券' }).first().click()
    await page.waitForTimeout(900)
    const usedDiscRows = await page.locator('.coupon-table .el-table__row').allInnerTexts()
    check(usedDiscRows.length === 2 && usedDiscRows.every((t) => t.includes('已核销') && t.includes('折扣券')), '叠加类型「折扣券」筛选命中 2 张', `rows=${usedDiscRows.length}`)

    await page.locator('.coupon-reset-btn').click()
    await page.waitForTimeout(900)

    /* ==================== 8. 布局：1440 / 1280 ==================== */
    for (const w of [1440, 1280]) {
      await page.setViewportSize({ width: w, height: 900 })
      await page.waitForTimeout(600)
      const m = await page.evaluate(() => {
        const wrap = document.querySelector('.coupon-table .el-scrollbar__wrap')
        return {
          doc: document.documentElement.scrollWidth - window.innerWidth,
          s: wrap ? wrap.scrollWidth : 0,
          c: wrap ? wrap.clientWidth : 0
        }
      })
      check(m.doc <= 1, `优惠券列表 ${w} 页面无横向滚动`, `+${m.doc}`)
      check(m.s <= m.c + 1, `优惠券列表 ${w} 表格无横向滚动`, `表格 ${m.s}/${m.c}`)
      await page.screenshot({ path: `/tmp/promo-list-${w}.png` })
    }

    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto(`${BASE}/promo/coupon/create`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.coupon-name-input input', { timeout: 10000 })
    await page.waitForTimeout(700)
    const createMeasure = await page.evaluate(() => ({
      doc: document.documentElement.scrollWidth - window.innerWidth
    }))
    check(createMeasure.doc <= 1, '创建优惠券 1440 页面无横向滚动', `+${createMeasure.doc}`)
    await page.screenshot({ path: '/tmp/promo-create-1440.png' })

    const finalSummary = (await api('/promo/coupons/summary'))?.data || {}
    check(
      Number(finalSummary.total) === Number(beforeSummary.total) + 1 + ALL_COUNT &&
      Number(finalSummary.voidCount) === Number(beforeSummary.voidCount) + 1,
      '最终统计：发放总数 = 基线 + 1 + 客群人数；作废 +1；本次未过期',
      JSON.stringify(finalSummary)
    )

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | ').slice(0, 200))
  } finally {
    await browser.close().catch(() => {})
    cleanupDb()
  }

  if (failed > 0) {
    console.error(`\n共 ${failed} 项失败`)
    process.exit(1)
  }
  console.log('\n全部通过')
})().catch((err) => {
  console.error(err)
  process.exit(1)
})
