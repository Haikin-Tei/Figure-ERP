/**
 * 「储值卡售后」E2E 回归。
 *
 * 覆盖：
 *  1. 菜单：储值卡充值下有 5 个页面且含「储值卡售后」，位于「客户购买储值卡」之后
 *  2. 售后列表：标题 / 5 个 KPI 与 /api/prepaid/aftersale/summary 一致 / 关键字查询
 *  3. 登记消费：空金额校验 / 超过余额校验 / 保存成功并落库（余额减少、可退金额按折扣重算）
 *  4. 退货回退：超过已消费未回退金额校验 / 保存成功 / 回退后按净消费重算，全部回退回到全额退
 *  5. 办理退卡试算：已消费（充 200 送 50，消费 200 → 余 50 × 8 折 = 退 40）/ 未消费（全退实付）/ 已过期禁用
 *  6. 退卡结算：确认退卡成功提示 / 状态变已退卡 / 已退金额与方式 / 流水含退卡结算 + 消费扣款
 *  7. 筛选：状态「已退卡」、重置
 *  8. 已作废的卡不出现在售后列表
 *  9. 权限：财务专员菜单没有储值卡售后、直连 /prepaid/aftersale 被送回、查询 200、写接口 403
 * 10. 页面无运行时报错
 *
 * 测试数据名带 STAMP 前缀，结束后由外部按 E2E 前缀物理清理（售后退卡为终态不可删）。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const TPL_FULL = `E2E售后模板-${STAMP}-全退`
const TPL_PRO = `E2E售后模板-${STAMP}-比例`
const C_FULL = `E2E售后全退-${STAMP}`
const C_PRO = `E2E售后比例-${STAMP}`
const C_ROLL = `E2E售后回退-${STAMP}`
const C_EXP = `E2E售后过期-${STAMP}`
const C_CANCEL = `E2E售后作废-${STAMP}`
const REFUND_REASON = `E2E退卡原因-${STAMP}`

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
    const body = await api('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password })
    })
    if (body?.data?.token) return { token: body.data.token, password }
  }
  throw new Error(`${username} 登录失败，请用 E2E_PASSWORD 指定密码`)
}

const money = (n) => `¥${Number(n).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

;(async () => {
  const admin = await loginApi('admin', [process.env.E2E_PASSWORD, 'admin123', 'admin123'].filter(Boolean))
  const adminToken = admin.token
  console.log('✓ admin 接口登录成功\n')

  /* ---------- 0. 接口准备测试数据 ---------- */
  async function createTpl(payload) {
    const body = await api('/prepaid/template', { method: 'POST', body: JSON.stringify(payload) }, adminToken)
    if (body?.code !== 200 || !body?.data) throw new Error(`准备模板失败：${JSON.stringify(body)}`)
    return body.data
  }
  async function createOrder(payload) {
    const body = await api('/prepaid/order', { method: 'POST', body: JSON.stringify(payload) }, adminToken)
    if (body?.code !== 200 || !body?.data) throw new Error(`准备订单失败：${JSON.stringify(body)}`)
    return body.data
  }
  async function orderDetail(id) {
    const body = await api(`/prepaid/order/${id}`, {}, adminToken)
    return body?.data || {}
  }
  async function post(path, payload, token = adminToken) {
    return api(path, { method: 'POST', body: JSON.stringify(payload || {}) }, token)
  }

  const tplFullId = await createTpl({ name: TPL_FULL, payAmount: 200, bonusAmount: 50, validityMonths: 24, extendMonths: 0, remark: 'E2E 售后比例模板（充200送50）' })
  const tplProId = await createTpl({ name: TPL_PRO, payAmount: 100, bonusAmount: 10, validityMonths: 12, extendMonths: 3, remark: 'E2E 售后全退模板（充100送10）' })

  const oFullId = await createOrder({ templateId: tplProId, customerName: C_FULL, buyTime: '2026-12-01 10:00:00', remark: 'E2E 未消费全退' })
  const oProId = await createOrder({ templateId: tplFullId, customerName: C_PRO, buyTime: '2026-12-01 10:30:00', remark: 'E2E 消费后比例退' })
  const oRollId = await createOrder({ templateId: tplProId, customerName: C_ROLL, buyTime: '2026-12-01 11:00:00', remark: 'E2E 退货回退' })
  const oExpId = await createOrder({ templateId: tplProId, customerName: C_EXP, buyTime: '2024-01-01 10:00:00', remark: 'E2E 已过期' })
  const oCancelId = await createOrder({ templateId: tplProId, customerName: C_CANCEL, buyTime: '2026-12-01 12:00:00', remark: 'E2E 待作废' })
  const cancelRes = await api(`/prepaid/order/${oCancelId}/cancel`, { method: 'PUT', body: JSON.stringify({ reason: 'E2E 作废演示' }) }, adminToken)
  if (cancelRes?.code !== 200) throw new Error(`作废准备订单失败：${JSON.stringify(cancelRes)}`)

  // 售后列表准备：回退卡先消费 100（待测 UI 回退 60 + 40），比例卡在 UI 里消费
  const preConsume = await post(`/prepaid/aftersale/${oRollId}/consume`, { amount: 100, remark: 'E2E 预先消费100' })
  if (preConsume?.code !== 200) throw new Error(`准备消费失败：${JSON.stringify(preConsume)}`)

  const getSummary = async () => (await api('/prepaid/aftersale/summary', {}, adminToken))?.data || {}
  const getPreview = async (id) => (await api(`/prepaid/aftersale/${id}/refund-preview`, {}, adminToken))?.data || {}
  console.log(`✓ 已通过接口准备模板 2 个与售后测试卡：全退(${oFullId}) 比例(${oProId}) 回退(${oRollId}) 过期(${oExpId}) 作废(${oCancelId})\n`)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const waitMessage = async (type, text) => {
    const msg = page.locator(`.el-message--${type}`, { hasText: text }).first()
    await msg.waitFor({ timeout: 8000 })
    return (await msg.innerText()).trim()
  }
  const waitFor = async (fn, timeout = 8000) => {
    const start = Date.now()
    while (Date.now() - start < timeout) {
      try {
        if (await fn()) return true
      } catch {
        /* retry */
      }
      await sleep(150)
    }
    return false
  }
  const rowOf = (name) => page.locator('.aftersale-table .el-table__row', { hasText: name }).first()
  const searchKey = async (kw) => {
    const input = page.locator('.aftersale-keyword-input input')
    await input.fill(kw)
    await page.locator('.aftersale-search-btn').click()
    await page.waitForTimeout(700)
  }
  const setNum = async (locator, value) => {
    await locator.click()
    await locator.fill(String(value))
    await locator.blur()
    await page.waitForTimeout(250)
  }
  const formErrors = async (dialogSel) => {
    await page.waitForTimeout(300)
    return (await page.locator(`${dialogSel}:visible .el-form-item__error`).allInnerTexts()).map((t) => t.trim())
  }
  const closeDialog = async (dialogSel) => {
    await page.locator(`${dialogSel}:visible .el-dialog__headerbtn`).click()
    await page.waitForTimeout(400)
  }

  try {
    /* ---------- 1. 登录 + 菜单 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', admin.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(600)

    const prepaidMenu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '储值卡充值' }).first()
    check((await prepaidMenu.count()) === 1, '左侧菜单出现一级目录「储值卡充值」')
    await prepaidMenu.locator('.el-sub-menu__title').click()
    await page.waitForTimeout(400)
    const items = (await prepaidMenu.locator('.el-menu-item').allInnerTexts()).map((t) => t.trim())
    check(
      items.length === 5 &&
        items[items.length - 1].includes('储值卡售后') &&
        items.some((t) => t.includes('客户购买储值卡')),
      '目录下有 5 个页面，「储值卡售后」排在最后',
      items.join(' | ')
    )

    await prepaidMenu.locator('.el-menu-item', { hasText: '储值卡售后' }).click()
    await page.waitForURL(/\/prepaid\/aftersale$/, { timeout: 8000 })
    await page.waitForSelector('.aftersale-table .el-table__row', { timeout: 10000 })
    await page.waitForTimeout(900)
    check((await page.locator('.page-title').innerText()).includes('储值卡售后'), '进入储值卡售后页')

    /* ---------- 2. KPI 与接口一致 ---------- */
    const sum0 = await getSummary()
    const kpi0 = (await page.locator('.kpi-value').allInnerTexts()).map((t) => t.replace(/\s+/g, ''))
    check(
      kpi0.length === 5 &&
        kpi0[0] === `${sum0.total}张` &&
        kpi0[1] === `${sum0.unusedPending}张` &&
        kpi0[2] === `${sum0.usedPending}张` &&
        kpi0[3] === `${sum0.refundedCount}张` &&
        kpi0[4] === money(sum0.refundedAmount),
      '5 个 KPI 与 /prepaid/aftersale/summary 一致',
      `${kpi0.join(' | ')} ↔ ${JSON.stringify(sum0)}`
    )

    /* ---------- 3. 比例退卡：登记消费 + 校验 + 退卡试算 + 结算 + 流水 ---------- */
    await searchKey(C_PRO)
    let row = rowOf(C_PRO)
    check((await row.count()) === 1, '关键字查询到比例退测试卡')
    check(
      (await row.locator('.refund-amount').innerText()).includes('¥200.00') &&
        (await row.locator('.refund-mode-tag').innerText()).includes('全额退') &&
        (await row.locator('.balance-amount').innerText()).includes('¥250.00'),
      '未消费时展示：余额 250.00 / 可退 200.00 / 全额退',
      (await row.innerText()).replace(/\s+/g, ' ')
    )

    await row.locator('[aria-label="登记消费"]').click()
    await page.waitForSelector('.consume-dialog:visible', { timeout: 6000 })
    await page.locator('.consume-save-btn').click()
    let errs = await formErrors('.consume-dialog')
    check(errs.some((e) => e.includes('请填写消费金额')), '消费金额为空时提示必填', errs.join(' | '))
    const consumeInput = page.locator('.consume-dialog .consume-amount-input input')
    await setNum(consumeInput, 300)
    await page.locator('.consume-save-btn').click()
    errs = await formErrors('.consume-dialog')
    check(errs.some((e) => e.includes('消费金额不能超过当前余额 ¥250.00')), '消费金额超过余额时前端校验拦截', errs.join(' | '))
    const apiOver = await post(`/prepaid/aftersale/${oProId}/consume`, { amount: 300 })
    check(apiOver?.code === 1000 && (apiOver?.message || '').includes('超过卡内余额'), '后端同样拦截超额消费（1000）', `${apiOver?.code} ${apiOver?.message}`)

    await setNum(consumeInput, 200)
    await page.locator('.consume-dialog .consume-remark-input textarea').fill('E2E 到店消费 200')
    await page.locator('.consume-save-btn').click()
    const consumeMsg = await waitMessage('success', '消费已登记')
    check(consumeMsg.includes('消费已登记'), '登记消费成功提示')
    await waitFor(async () => (await page.locator('.consume-dialog:visible').count()) === 0)
    await page.waitForTimeout(700)

    row = rowOf(C_PRO)
    const rowTextAfterConsume = (await row.innerText()).replace(/\s+/g, ' ')
    check(
      rowTextAfterConsume.includes('已消费 ¥200.00') &&
        rowTextAfterConsume.includes('余额 ¥50.00') &&
        rowTextAfterConsume.includes('按比例退') &&
        (await row.locator('.refund-amount').innerText()).includes('¥40.00'),
      '消费 200 后：余额 50.00、按比例退、可退 ¥40.00（50 × 8 折）',
      rowTextAfterConsume
    )
    const detailAfterConsume = await orderDetail(oProId)
    check(
      detailAfterConsume.consumedAmount === 200 && detailAfterConsume.balanceAmount === 50 &&
        detailAfterConsume.refundableAmount === 40 && detailAfterConsume.discountText === '8 折',
      '消费落库：consumed_amount=200 / 余额 50 / 应退 40 / 8 折',
      JSON.stringify({ c: detailAfterConsume.consumedAmount, b: detailAfterConsume.balanceAmount, r: detailAfterConsume.refundableAmount })
    )

    await row.locator('button.refund-btn').click()
    await page.waitForSelector('.refund-dialog:visible .refund-preview-amount', { timeout: 8000 })
    const previewText = (await page.locator('.refund-dialog:visible').innerText()).replace(/\s+/g, ' ')
    check(
      previewText.includes('按比例退（已消费）') &&
        previewText.includes('已消费金额 ¥200.00') &&
        previewText.includes('剩余余额 ¥50.00') &&
        previewText.includes('8 折') &&
        previewText.includes('50.00 × 折扣率 0.8') &&
        (await page.locator('.refund-dialog:visible .refund-preview-amount').innerText()).includes('¥40.00'),
      '退卡试算：按比例退，剩余 50 × 0.8 = 40.00 且展示计算过程',
      previewText.slice(0, 260)
    )
    await page.locator('.refund-dialog:visible .refund-reason-input textarea').fill(REFUND_REASON)
    await page.locator('.refund-dialog:visible .refund-confirm-btn').click()
    const refundMsg = await waitMessage('success', '退卡成功')
    check(refundMsg.includes('退卡成功') && refundMsg.includes('¥40.00'), '退卡成功提示含退款金额 ¥40.00', refundMsg)
    await waitFor(async () => (await page.locator('.refund-dialog:visible').count()) === 0)
    await page.waitForTimeout(800)

    const proDetail = await orderDetail(oProId)
    check(
      proDetail.status === 'R' && proDetail.displayStatus === 'R' && proDetail.statusText === '已退卡' &&
        proDetail.refundType === 'PROPORTIONAL' && proDetail.refundAmount === 40 &&
        proDetail.refundReason === REFUND_REASON && !!proDetail.refundOperator,
      '退卡落库：status=R / refundType=PROPORTIONAL / refundAmount=40 / 原因与经办人',
      JSON.stringify({ s: proDetail.status, t: proDetail.refundType, a: proDetail.refundAmount, r: proDetail.refundReason })
    )
    const proRowText = (await rowOf(C_PRO).innerText()).replace(/\s+/g, ' ')
    check(
      proRowText.includes('已退卡') &&
        proRowText.includes('已退 ¥40.00') &&
        proRowText.includes('按比例退（已消费）') &&
        (await rowOf(C_PRO).locator('button.refund-btn').count()) === 0,
      '列表行变为：已退卡 / 已退 ¥40.00 / 不再显示办理退卡按钮',
      proRowText
    )
    const proPreview = await getPreview(oProId)
    check(
      proPreview.canRefund === false && proPreview.blockReason === '该储值卡已退卡，不能重复退卡' &&
        proPreview.refundAmount === 40 && proPreview.refundType === 'PROPORTIONAL',
      '已退卡试算给出不可重复退卡原因',
      JSON.stringify({ can: proPreview.canRefund, block: proPreview.blockReason })
    )
    const reRefund = await post(`/prepaid/aftersale/${oProId}/refund`, { reason: '重复退卡' })
    check(reRefund?.code === 1000 && (reRefund?.message || '').includes('已退卡'), '后端拒绝重复退卡（1000）', `${reRefund?.code} ${reRefund?.message}`)

    await rowOf(C_PRO).locator('[aria-label="查看流水"]').click()
    await page.waitForSelector('.el-drawer:visible', { timeout: 6000 })
    const flowDrawer = page.locator('.el-drawer:visible', { hasText: '储值卡流水' }).first()
    await flowDrawer.locator('.flow-table .el-table__row').first().waitFor({ timeout: 6000 })
    const flowRows = (await flowDrawer.locator('.flow-table .el-table__row').allInnerTexts()).map((t) => t.replace(/\s+/g, ' '))
    const flowText = flowRows.join(' | ')
    check(
      flowRows.length === 2 &&
        flowText.includes('退卡结算') && flowText.includes('¥40.00') &&
        flowText.includes('消费扣款') && flowText.includes('-¥200.00') &&
        flowText.includes(REFUND_REASON) && flowText.includes('E2E 到店消费 200'),
      '流水抽屉：退卡结算 ¥40.00 + 消费扣款 -¥200.00（含备注）',
      flowText
    )
    await page.keyboard.press('Escape')
    await page.waitForTimeout(500)

    const sum1 = await getSummary()
    check(
      sum1.refundedCount === sum0.refundedCount + 1 &&
        Math.abs(Number(sum1.refundedAmount) - (Number(sum0.refundedAmount) + 40)) < 0.001,
      '售后统计：已退卡 +1、累计退卡金额 +40.00',
      JSON.stringify({ before: sum0, after: sum1 })
    )

    /* ---------- 4. 未消费全额退（先看试算，暂不提交） ---------- */
    await searchKey(C_FULL)
    row = rowOf(C_FULL)
    check((await row.locator('.refund-amount').innerText()).includes('¥100.00') && (await row.innerText()).includes('全额退'), '未消费卡展示全额退 ¥100.00')
    await row.locator('button.refund-btn').click()
    await page.waitForSelector('.refund-dialog:visible .refund-preview-amount', { timeout: 8000 })
    const fullPreviewText = (await page.locator('.refund-dialog:visible').innerText()).replace(/\s+/g, ' ')
    check(
      fullPreviewText.includes('全额退（未消费）') &&
        fullPreviewText.includes('全额退还实付金额 ¥100.00') &&
        (await page.locator('.refund-dialog:visible .refund-preview-amount').innerText()).includes('¥100.00'),
      '未消费试算：全额退还实付 ¥100.00（不扣赠送）',
      fullPreviewText.slice(0, 200)
    )
    await closeDialog('.refund-dialog')
    check((await orderDetail(oFullId)).status === 'A', '关闭试算弹窗不会落库（卡仍生效）')

    /* ---------- 5. 退货回退：校验 + 部分回退重算 + 全部回退回到全额退 ---------- */
    await searchKey(C_ROLL)
    row = rowOf(C_ROLL)
    check((await row.innerText()).includes('已消费 ¥100.00') && (await row.locator('.refund-amount').innerText()).includes('¥9.09'), '消费 100（余额 10）按 9.09 折可退 ¥9.09', (await row.innerText()).replace(/\s+/g, ' '))

    await row.locator('[aria-label="退货回退"]').click()
    await page.waitForSelector('.rollback-dialog:visible', { timeout: 6000 })
    const rollInput = page.locator('.rollback-dialog .rollback-amount-input input')
    await setNum(rollInput, 200)
    await page.locator('.rollback-save-btn').click()
    errs = await formErrors('.rollback-dialog')
    check(errs.some((e) => e.includes('回退金额不能超过已消费未回退金额 ¥100.00')), '退货回退超过已消费未回退金额时前端校验拦截', errs.join(' | '))
    const apiRollOver = await post(`/prepaid/aftersale/${oRollId}/rollback`, { amount: 200 })
    check(apiRollOver?.code === 1000 && (apiRollOver?.message || '').includes('不能超过已消费未回退金额'), '后端同样拦截超额回退（1000）', `${apiRollOver?.code} ${apiRollOver?.message}`)

    await setNum(rollInput, 60)
    await page.locator('.rollback-dialog .rollback-remark-input textarea').fill('E2E 部分退货回退 60')
    await page.locator('.rollback-save-btn').click()
    const rollMsg = await waitMessage('success', '退货回退已登记')
    check(rollMsg.includes('退货回退已登记'), '退货回退成功提示')
    await waitFor(async () => (await page.locator('.rollback-dialog:visible').count()) === 0)
    await page.waitForTimeout(700)

    const rollPreview = await getPreview(oRollId)
    check(
      rollPreview.consumedAmount === 100 && rollPreview.returnedAmount === 60 &&
        rollPreview.netConsumedAmount === 40 && rollPreview.balanceAmount === 70 &&
        rollPreview.refundMode === 'PROPORTIONAL' && rollPreview.refundableAmount === 63.64,
      '回退 60 后：净消费 40 / 余额 70 / 应退 63.64（70 × 100 ÷ 110）',
      JSON.stringify({ net: rollPreview.netConsumedAmount, bal: rollPreview.balanceAmount, refund: rollPreview.refundableAmount })
    )
    row = rowOf(C_ROLL)
    const rollRowText = (await row.innerText()).replace(/\s+/g, ' ')
    check(
      rollRowText.includes('退货回退 +¥60.00') && rollRowText.includes('余额 ¥70.00') &&
        (await row.locator('.refund-amount').innerText()).includes('¥63.64'),
      '列表行显示退货回退 +¥60.00 / 余额 ¥70.00 / 可退 ¥63.64',
      rollRowText
    )

    await row.locator('button.refund-btn').click()
    await page.waitForSelector('.refund-dialog:visible .refund-preview-amount', { timeout: 8000 })
    const rollDlgText = (await page.locator('.refund-dialog:visible').innerText()).replace(/\s+/g, ' ')
    check(
      rollDlgText.includes('净消费金额 ¥40.00') && rollDlgText.includes('退货回退 +¥60.00') &&
        rollDlgText.includes('70.00 × 折扣率 0.9091') &&
        (await page.locator('.refund-dialog:visible .refund-preview-amount').innerText()).includes('¥63.64'),
      '回退后的试算弹窗：净消费 40 / 余 70 × 0.9091 = 63.64',
      rollDlgText.slice(0, 260)
    )
    await closeDialog('.refund-dialog')

    // 剩余 40 全部回退 → 净消费 0 → 回到全额退
    const rollRest = await post(`/prepaid/aftersale/${oRollId}/rollback`, { amount: 40, remark: 'E2E 剩余退货回退 40' })
    check(rollRest?.code === 200, '剩余 40 全部退货回退成功')
    await page.locator('.head-actions button', { hasText: '刷新' }).click()
    await page.waitForTimeout(900)
    row = rowOf(C_ROLL)
    const fullBackText = (await row.innerText()).replace(/\s+/g, ' ')
    check(
      fullBackText.includes('余额 ¥110.00') &&
        (await row.locator('.refund-amount').innerText()).includes('¥100.00') &&
        fullBackText.includes('全额退'),
      '全部回退后退回全额退：余额 110.00 / 可退 100.00 / 全额退',
      fullBackText
    )
    await row.locator('button.refund-btn').click()
    await page.waitForSelector('.refund-dialog:visible .refund-preview-amount', { timeout: 8000 })
    const fullBackDlg = (await page.locator('.refund-dialog:visible').innerText()).replace(/\s+/g, ' ')
    check(fullBackDlg.includes('全额退（未消费）') && fullBackDlg.includes('净消费金额 ¥0.00'), '全部回退后的试算按全额退展示（净消费 0.00）', fullBackDlg.slice(0, 220))
    await page.locator('.refund-dialog:visible .refund-confirm-btn').click()
    const refundMsg2 = await waitMessage('success', '退卡成功')
    check(refundMsg2.includes('¥100.00'), '全部回退后退卡按实付全额退 ¥100.00', refundMsg2)
    await waitFor(async () => (await page.locator('.refund-dialog:visible').count()) === 0)
    const rollDetail = await orderDetail(oRollId)
    check(rollDetail.status === 'R' && rollDetail.refundType === 'FULL' && rollDetail.refundAmount === 100 && rollDetail.returnedAmount === 100, '回退卡终态：refundType=FULL / refundAmount=100 / returned=100', JSON.stringify({ t: rollDetail.refundType, a: rollDetail.refundAmount, ret: rollDetail.returnedAmount }))

    /* ---------- 6. 过期卡不可退 / 作废卡不出现 ---------- */
    await searchKey(C_EXP)
    row = rowOf(C_EXP)
    const expText = (await row.innerText()).replace(/\s+/g, ' ')
    check(
      expText.includes('已过期') && expText.includes('已过期的储值卡不支持退卡') &&
        (await row.locator('button.refund-btn').isDisabled()),
      '已过期卡显示不可退原因，办理退卡按钮禁用',
      expText
    )
    const apiExp = await post(`/prepaid/aftersale/${oExpId}/refund`, {})
    check(apiExp?.code === 1000 && (apiExp?.message || '').includes('已过期'), '后端拒绝已过期卡退卡（1000）', `${apiExp?.code} ${apiExp?.message}`)
    const apiExpConsume = await post(`/prepaid/aftersale/${oExpId}/consume`, { amount: 1 })
    check(apiExpConsume?.code === 1000 && (apiExpConsume?.message || '').includes('已过期'), '后端拒绝已过期卡登记消费（1000）', `${apiExpConsume?.code} ${apiExpConsume?.message}`)

    await searchKey(C_CANCEL)
    await page.waitForTimeout(400)
    check((await page.locator('.aftersale-table .el-table__row').count()) === 0, '已作废的卡不出现在售后列表')

    /* ---------- 7. 筛选状态 = 已退卡 + 重置 ---------- */
    await page.locator('.aftersale-reset-btn').click()
    await page.waitForTimeout(800)
    const modeFilter = page.locator('.aftersale-status-filter')
    await modeFilter.click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: '已退卡' }).first().click()
    await page.waitForTimeout(800)
    const refundedRowTexts = (await page.locator('.aftersale-table .el-table__row').allInnerTexts()).map((t) => t.replace(/\s+/g, ' '))
    const sumRefunded = await getSummary()
    check(
      refundedRowTexts.length === sumRefunded.refundedCount &&
        refundedRowTexts.every((t) => t.includes('已退卡')) &&
        refundedRowTexts.some((t) => t.includes(C_PRO)) &&
        refundedRowTexts.some((t) => t.includes(C_ROLL)),
      '状态筛选「已退卡」只剩已退卡记录且与统计张数一致',
      `${refundedRowTexts.length} 行 / 统计 ${sumRefunded.refundedCount} 张`
    )
    await page.locator('.aftersale-reset-btn').click()
    await page.waitForTimeout(800)
    check(
      (await page.locator('.aftersale-status-filter').innerText()).includes('卡状态') &&
        (await page.locator('.aftersale-keyword-input input').inputValue()) === '',
      '重置清空筛选条件'
    )

    check(pageErrors.length === 0, '管理员页面无运行时报错', pageErrors.join(' | '))

    /* ---------- 8. 财务专员权限 ---------- */
    let financePassword = process.env.E2E_PASSWORD
    if (!financePassword) {
      for (const p of ['admin123', 'admin123']) {
        const r = await api('/auth/login', { method: 'POST', body: JSON.stringify({ username: 'xiaolina', password: p }) })
        if (r?.data?.token) { financePassword = p; break }
      }
    }
    if (!financePassword) {
      check(false, '财务专员 xiaolina 登录失败，跳过权限用例')
    } else {
      const financeToken = (await loginApi('xiaolina', [financePassword])).token
      const page2 = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
      const page2Errors = []
      page2.on('pageerror', (e) => page2Errors.push(e.message))
      await page2.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
      await page2.fill('input[placeholder="登录账号"]', 'xiaolina')
      await page2.fill('input[placeholder="登录密码"]', financePassword)
      await page2.click('button.submit-btn')
      await page2.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 15000 })
      await page2.waitForTimeout(800)

      const financeMenu = page2.locator('.sidebar-menu .el-sub-menu', { hasText: '储值卡充值' }).first()
      await financeMenu.locator('.el-sub-menu__title').click()
      await page2.waitForTimeout(400)
      const financeItems = (await financeMenu.locator('.el-menu-item').allInnerTexts()).map((t) => t.trim())
      check(
        !financeItems.some((t) => t.includes('储值卡售后')) &&
          financeItems.some((t) => t.includes('储值卡购买记录')),
        '财务专员菜单没有「储值卡售后」',
        financeItems.join(' | ')
      )
      await page2.goto(`${BASE}/prepaid/aftersale`, { waitUntil: 'networkidle' })
      await page2.waitForTimeout(900)
      check(/\/prepaid\/order\/list$/.test(page2.url()), '财务专员直连 /prepaid/aftersale 被送回购买记录', page2.url())

      const financePage = await api('/prepaid/aftersale/page', {}, financeToken)
      check(financePage?.code === 200 && Array.isArray(financePage?.data?.records), '财务专员可查询售后列表（只读）', `${financePage?.code}`)
      const financeSummary = await api('/prepaid/aftersale/summary', {}, financeToken)
      check(financeSummary?.code === 200, '财务专员可查看售后统计（只读）')
      const f1 = await post(`/prepaid/aftersale/${oFullId}/consume`, { amount: 10 }, financeToken)
      check(f1?.code === 403, '财务专员登记消费接口返回 403', `${f1?.code} ${f1?.message || ''}`)
      const f2 = await post(`/prepaid/aftersale/${oFullId}/rollback`, { amount: 10 }, financeToken)
      check(f2?.code === 403, '财务专员退货回退接口返回 403', `${f2?.code} ${f2?.message || ''}`)
      const f3 = await post(`/prepaid/aftersale/${oFullId}/refund`, { reason: 'x' }, financeToken)
      check(f3?.code === 403, '财务专员退卡接口返回 403', `${f3?.code} ${f3?.message || ''}`)
      check(page2Errors.length === 0, '财务专员页面无运行时报错', page2Errors.join(' | '))
      await page2.close()
    }
  } finally {
    await browser.close()
  }

  console.log('')
  console.log(`测试数据前缀：${STAMP}（模板 ${TPL_FULL} / ${TPL_PRO}，卡 ${C_FULL} / ${C_PRO} / ${C_ROLL} / ${C_EXP} / ${C_CANCEL}）`)
  if (failed) {
    console.error(`✗ 储值卡售后 E2E 失败：${failed} 项不通过`)
    process.exit(1)
  }
  console.log('✓ 储值卡售后 E2E 全部通过')
})().catch((e) => {
  console.error('✗ E2E 异常终止：', e)
  process.exit(1)
})
