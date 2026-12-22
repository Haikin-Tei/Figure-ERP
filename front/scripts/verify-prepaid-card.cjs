/**
 * 「储值卡充值」E2E 回归。
 *
 * 覆盖：
 *  1. 菜单：一级目录「储值卡充值」排在「回收系统」下方，含 5 个页面（模板列表 / 新增模板 / 购买记录 / 客户购买储值卡 / 储值卡售后）
 *  2. 模板列表：标题 / KPI 与 /api/prepaid/template/summary 一致 / 关键字+状态筛选+重置 / 充值金额排序
 *  3. 新增模板页：空表单校验 / 到账金额预览 / 长期有效切换（隐藏有效期、禁用并归零可延期月数）/ 重置 / 保存落库
 *  4. 编辑模板：?id= 回填 / 修改后保存 / 停用与启用（下拉联动：停用后不在售卡可选模板中）
 *  5. 模板删除：已有售卡记录时删除按钮禁用，订单删除后可删；未使用模板可直接删除
 *  6. 购买记录列表：5 个 KPI 与 summary 一致 / 模板筛选下拉包含停用模板 / 操作按钮按状态显隐
 *  7. 客户购买储值卡页：空表单校验 / 模板下拉只含启用模板 / 选中后规则与到期时间预览 / 关联大客户回填 / 新增大客户抽屉（校验、重名、保存并自动关联回填）/ 重置 / 保存落库字段（订单号、卡号、到期时间=购买时间+有效期）
 *  8. 订单操作：详情抽屉、申请一次延期（过期卡延期后变生效、已延期不可再延、长期卡与不可延期卡无延期按钮）、作废（prompt 填原因）、删除已作废订单
 *  9. 权限：财务专员可见菜单两个列表项、看不到写按钮、直连新增页被送回列表、接口 403
 * 10. 页面无运行时报错
 *
 * 测试数据名带 STAMP 前缀，结束时能删的走接口删除，残余由外部按 E2E 前缀物理清理。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const TPL_TAG = `E2E储值模板-${STAMP}`
const T_MAIN = `${TPL_TAG}-主`
const T_LONG = `${TPL_TAG}-长`
const T_NOEXT = `${TPL_TAG}-无延`
const T_DISABLED = `${TPL_TAG}-停用`
const T_DEL = `${TPL_TAG}-待删`
const T_NEW = `E2E新建模板-${STAMP}`
const O_UI_CUST = `E2E客户A-${STAMP}`
const O_UI_PHONE = '13900002222'
const O_EXT_CUST = `E2E客户B-${STAMP}`
const O_LONG_CUST = `E2E客户C-${STAMP}`
const O_NOEXT_CUST = `E2E客户D-${STAMP}`
const O_REMARK = `E2E售卡备注-${STAMP}`
const CANCEL_REASON = `E2E作废原因-${STAMP}`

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
const pad2 = (n) => String(n).padStart(2, '0')
/** 与后端 plusMonths 对齐的加月（月末截断） */
function addMonthsText(iso, months) {
  const [datePart, timePart = '00:00:00'] = String(iso).replace('T', ' ').split(' ')
  const [y, m, d] = datePart.split('-').map(Number)
  const [hh, mm, ss] = timePart.split(':').map(Number)
  const target = new Date(y, m - 1, 1, hh, mm, ss)
  target.setMonth(target.getMonth() + months)
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  target.setDate(Math.min(d, lastDay))
  return `${target.getFullYear()}-${pad2(target.getMonth() + 1)}-${pad2(target.getDate())} ${pad2(target.getHours())}:${pad2(target.getMinutes())}:${pad2(target.getSeconds())}`
}
const normTime = (v) => String(v || '').replace('T', ' ').slice(0, 19)
const dateTimePreview = (v) => String(v || '').replace('T', ' ').slice(0, 16)

;(async () => {
  const admin = await loginApi('admin', [process.env.E2E_PASSWORD, 'admin123'].filter(Boolean))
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
    if (body?.code !== 200 || !body?.data) throw new Error(`准备售卡订单失败：${JSON.stringify(body)}`)
    return body.data
  }

  const tplMainId = await createTpl({ name: T_MAIN, payAmount: 100, bonusAmount: 10, validityMonths: 12, extendMonths: 2, remark: 'E2E 主模板' })
  const tplLongId = await createTpl({ name: T_LONG, payAmount: 500, bonusAmount: 150, validityMonths: null, extendMonths: 0, remark: 'E2E 长期卡' })
  const tplNoExtId = await createTpl({ name: T_NOEXT, payAmount: 50, bonusAmount: 5, validityMonths: 6, extendMonths: 0 })
  const tplDisabledId = await createTpl({ name: T_DISABLED, payAmount: 200, bonusAmount: 20, validityMonths: 12, extendMonths: 1 })
  const tplDelId = await createTpl({ name: T_DEL, payAmount: 300, bonusAmount: 30, validityMonths: 24, extendMonths: 3 })
  const disRes = await api(`/prepaid/template/${tplDisabledId}/status`, { method: 'PUT', body: JSON.stringify({ status: 0 }) }, adminToken)
  if (disRes?.code !== 200) throw new Error(`停用准备模板失败：${JSON.stringify(disRes)}`)

  // 过期卡（购买 2025-06-15，12 个月有效 → 2026-06-15 已过期；可延期 2 个月）
  const oExtId = await createOrder({
    templateId: tplMainId,
    customerName: O_EXT_CUST,
    customerPhone: '13800001111',
    buyTime: '2025-06-15 10:00:00',
    remark: 'E2E 过期待延期'
  })
  // 长期有效卡
  const oLongId = await createOrder({
    templateId: tplLongId,
    customerName: O_LONG_CUST,
    buyTime: '2026-06-20 09:30:00',
    remark: 'E2E 长期卡'
  })
  // 不可延期卡（6 个月有效，生效中）
  const oNoExtId = await createOrder({
    templateId: tplNoExtId,
    customerName: O_NOEXT_CUST,
    buyTime: '2026-12-01 10:00:00',
    remark: 'E2E 不可延期'
  })
  console.log(`✓ 已通过接口准备测试模板 5 个（主/长/无延/停用/待删）与订单 3 张（${oExtId}, ${oLongId}, ${oNoExtId}）\n`)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const tplRow = (name) => page.locator('.tpl-table .el-table__row', { hasText: name }).first()
  const orderRow = (name) => page.locator('.order-table .el-table__row', { hasText: name }).first()
  const confirmBox = async (buttonText) => {
    await page.waitForSelector('.el-message-box', { timeout: 6000 })
    await page.locator('.el-message-box__btns button', { hasText: buttonText }).last().click()
  }
  const waitMessage = async (type, text) => {
    const msg = page.locator(`.el-message--${type}`, { hasText: text }).first()
    await msg.waitFor({ timeout: 8000 })
    return (await msg.innerText()).trim()
  }
  const pickSelectOption = async (selectLocator, label) => {
    await selectLocator.click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: label }).first().click()
    await page.waitForTimeout(700)
  }
  const fillNum = async (locator, value) => {
    await locator.click()
    await locator.fill(String(value))
    await locator.blur()
    await page.waitForTimeout(150)
  }
  const waitInputValue = async (locator, expected, timeout = 6000) => {
    const start = Date.now()
    while (Date.now() - start < timeout) {
      const v = await locator.inputValue().catch(() => null)
      if (v === String(expected)) return true
      await page.waitForTimeout(150)
    }
    return false
  }
  const waitInputNumber = async (locator, expected, timeout = 6000) => {
    const start = Date.now()
    while (Date.now() - start < timeout) {
      const v = await locator.inputValue().catch(() => '')
      if (v !== '' && Number(v) === Number(expected)) return true
      await page.waitForTimeout(150)
    }
    return false
  }
  const closeDrawer = async () => {
    await page.keyboard.press('Escape')
    await page.waitForTimeout(500)
    if ((await page.locator('.el-drawer:visible').count()) > 0) {
      await page.locator('.el-drawer__close-btn:visible').last().click()
      await page.waitForTimeout(400)
    }
  }

  try {
    /* ---------- 1. 登录 + 菜单 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', admin.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(600)

    const recycleMenu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '回收系统' }).first()
    const prepaidMenu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '储值卡充值' }).first()
    check((await prepaidMenu.count()) === 1 && (await prepaidMenu.isVisible()), '左侧菜单出现一级目录「储值卡充值」')
    const recycleBox = await recycleMenu.boundingBox()
    const prepaidBox = await prepaidMenu.boundingBox()
    check(Boolean(recycleBox && prepaidBox && prepaidBox.y > recycleBox.y), '「储值卡充值」排在「回收系统」下方')

    await prepaidMenu.locator('.el-sub-menu__title').click()
    await page.waitForTimeout(400)
    const prepaidItems = (await prepaidMenu.locator('.el-menu-item').allInnerTexts()).map((t) => t.trim())
    check(
      prepaidItems.length === 5 &&
        prepaidItems.some((t) => t.includes('储值卡模板列表')) &&
        prepaidItems.some((t) => t.includes('新增储值卡模板')) &&
        prepaidItems.some((t) => t.includes('储值卡购买记录')) &&
        prepaidItems.some((t) => t.includes('客户购买储值卡')) &&
        prepaidItems.some((t) => t.includes('储值卡售后')),
      '储值卡充值下有 5 个页面：模板列表 / 新增模板 / 购买记录 / 购买储值卡 / 储值卡售后',
      prepaidItems.join(' | ')
    )

    await prepaidMenu.locator('.el-menu-item', { hasText: '储值卡模板列表' }).click()
    await page.waitForURL(/\/prepaid\/template\/list$/, { timeout: 8000 })
    await page.waitForTimeout(1000)
    check((await page.locator('.page-title').innerText()).includes('储值卡模板列表'), '进入储值卡模板列表页')

    /* ---------- 2. 模板列表：KPI / 筛选 / 排序 ---------- */
    const tplSummary = (await api('/prepaid/template/summary', {}, adminToken))?.data || {}
    const tplKpis = (await page.locator('.kpi-value').allInnerTexts()).map((t) => t.replace(/\s+/g, ''))
    check(
      tplKpis.length === 4 &&
        tplKpis[0].startsWith(String(tplSummary.total)) &&
        tplKpis[1].startsWith(String(tplSummary.enabled)) &&
        tplKpis[2].startsWith(String(tplSummary.disabled)) &&
        tplKpis[3].startsWith(String(tplSummary.longTerm)),
      '模板列表 KPI 与 /prepaid/template/summary 一致',
      tplKpis.join(' / ')
    )

    const tplKeyword = page.locator('.tpl-keyword-input input')
    await tplKeyword.fill(TPL_TAG)
    await page.locator('.tpl-search-btn').click()
    await page.waitForTimeout(700)
    check((await page.locator('.tpl-table .el-table__row').count()) === 5, '按关键字筛出 5 个测试模板')

    await pickSelectOption(page.locator('.tpl-status-filter'), '停用')
    check((await page.locator('.tpl-table .el-table__row').count()) === 1, '叠加状态「停用」筛得 1 个')
    check((await tplRow(T_DISABLED).count()) === 1, '停用筛选结果正是停用模板')

    await page.locator('.tpl-reset-btn').click()
    await page.waitForTimeout(700)
    check((await tplKeyword.inputValue()) === '', '重置清空模板关键字')

    await pickSelectOption(page.locator('.tpl-sort-select'), '充值金额从高到低')
    await page.waitForTimeout(700)
    const firstTplRowText = await page.locator('.tpl-table .el-table__row').first().innerText()
    check(firstTplRowText.includes('充1000送400'), '按「充值金额从高到低」排序首行为 1000 元档')
    await page.locator('.tpl-reset-btn').click()
    await page.waitForTimeout(700)

    /* ---------- 3. 新增模板页 ---------- */
    await page.locator('.head-actions button', { hasText: '新增模板' }).click()
    await page.waitForURL(/\/prepaid\/template\/create$/, { timeout: 8000 })
    await page.waitForTimeout(700)
    check((await page.locator('.page-title').innerText()).includes('新增储值卡模板'), '点击「新增模板」进入新增储值卡模板页')

    await page.locator('.summary-save').click()
    await page.waitForTimeout(600)
    const tplErrs = (await page.locator('.el-form-item__error').allInnerTexts()).join(' | ')
    check(tplErrs.includes('请填写模板名称') && tplErrs.includes('请填写充值金额'), '空表单保存触发必填校验', tplErrs)
    check(/\/prepaid\/template\/create$/.test(page.url()), '校验失败不跳转')

    await fillNum(page.locator('.tpl-name-input input'), T_NEW)
    await fillNum(page.locator('.tpl-pay-input input'), '500')
    await fillNum(page.locator('.tpl-bonus-input input'), '100')
    await page.waitForTimeout(300)
    const previewText = (await page.locator('.tpl-total-preview').innerText()).replace(/\s+/g, ' ')
    check(previewText.includes('¥600.00') && previewText.includes('¥500.00') && previewText.includes('¥100.00'), '充值 500 + 赠送 100 → 到账预览 ¥600.00', previewText)

    await page.locator('.tpl-validity-type .el-radio', { hasText: '长期有效' }).click()
    await page.waitForTimeout(400)
    const extInput = page.locator('.tpl-extend-input input')
    check((await page.locator('.tpl-validity-input').count()) === 0, '切换长期有效后隐藏「有效期（月）」输入')
    check((await extInput.isDisabled()) && (await extInput.inputValue()) === '0', '长期有效时「可延期月数」禁用且归零', await extInput.inputValue())
    check((await page.locator('.summary-list').innerText()).includes('长期有效') && (await page.locator('.summary-list').innerText()).includes('不支持延期'), '长期有效时摘要显示有效期「长期有效」与「不支持延期」')

    await page.locator('.tpl-validity-type .el-radio', { hasText: '固定有效期' }).click()
    await page.waitForTimeout(400)
    check((await page.locator('.tpl-validity-input').count()) === 1, '切回固定有效期后恢复有效期月数输入')
    check((await extInput.isDisabled()) === false && (await extInput.inputValue()) === '3', '切回固定有效期后恢复可延期月数默认 3 个月', await extInput.inputValue())

    await page.locator('.summary-secondary button', { hasText: '重置' }).click()
    await waitMessage('info', '已重置表单')
    check(
      (await page.locator('.tpl-name-input input').inputValue()) === '' &&
        (await page.locator('.tpl-pay-input input').inputValue()) === '' &&
        (await page.locator('.tpl-validity-input input').inputValue()) === '24' &&
        (await page.locator('.tpl-extend-input input').inputValue()) === '3',
      '重置恢复新增默认值（名称/充值清空，有效期 24、可延期 3）'
    )

    await fillNum(page.locator('.tpl-name-input input'), T_NEW)
    await fillNum(page.locator('.tpl-pay-input input'), '500')
    await fillNum(page.locator('.tpl-bonus-input input'), '100')
    await fillNum(page.locator('.tpl-validity-input input'), '24')
    await fillNum(page.locator('.tpl-extend-input input'), '6')
    await page.locator('textarea').first().fill(`E2E 新建模板备注-${STAMP}`)
    check((await page.locator('.summary-save').innerText()).includes('保存模板'), '新增模式按钮文案为「保存模板」')
    await page.locator('.summary-save').click()
    await page.waitForURL(/\/prepaid\/template\/list$/, { timeout: 10000 })
    const createMsg = await waitMessage('success', '新增储值卡模板成功')
    check(createMsg.includes('新增储值卡模板成功'), '保存模板成功提示并回到列表')

    const createdTpl = (await api(`/prepaid/template/page?keyword=${encodeURIComponent(T_NEW)}`, {}, adminToken))?.data?.records?.[0]
    check(
      createdTpl &&
        Number(createdTpl.payAmount) === 500 &&
        Number(createdTpl.bonusAmount) === 100 &&
        Number(createdTpl.totalAmount) === 600 &&
        createdTpl.validityMonths === 24 &&
        createdTpl.extendMonths === 6 &&
        createdTpl.status === 1 &&
        createdTpl.extendable === true &&
        createdTpl.canDelete === true &&
        createdTpl.remark === `E2E 新建模板备注-${STAMP}`,
      '新增模板落库字段正确（到账 600 / 24 个月 / 可延 6 个月 / 默认启用）',
      JSON.stringify(createdTpl || {})
    )

    /* ---------- 4. 编辑模板 + 停用/启用 ---------- */
    await page.locator('.tpl-keyword-input input').fill(T_NEW)
    await page.locator('.tpl-search-btn').click()
    await page.waitForTimeout(800)
    check((await page.locator('.tpl-table .el-table__row').count()) === 1, '列表可搜到新建模板')
    await tplRow(T_NEW).locator('[aria-label="编辑模板"]').click()
    await page.waitForURL(new RegExp(`/prepaid/template/create\\?id=${createdTpl.id}$`), { timeout: 8000 })
    await page.waitForTimeout(800)
    check((await page.locator('.page-title').innerText()).includes('编辑储值卡模板'), '点击「编辑模板」进入编辑页（带 ?id=）')
    const backfillOk =
      (await waitInputValue(page.locator('.tpl-name-input input'), T_NEW)) &&
      (await waitInputNumber(page.locator('.tpl-pay-input input'), 500)) &&
      (await waitInputNumber(page.locator('.tpl-bonus-input input'), 100)) &&
      (await waitInputNumber(page.locator('.tpl-validity-input input'), 24)) &&
      (await waitInputNumber(page.locator('.tpl-extend-input input'), 6))
    check(backfillOk, '编辑页回填名称 / 充值 / 赠送 / 有效期 / 可延期月数')
    check((await page.locator('.summary-save').innerText()).includes('保存修改'), '编辑模式按钮文案为「保存修改」')

    await fillNum(page.locator('.tpl-bonus-input input'), '120')
    await fillNum(page.locator('.tpl-validity-input input'), '36')
    await page.locator('.summary-save').click()
    await page.waitForURL(/\/prepaid\/template\/list$/, { timeout: 10000 })
    await waitMessage('success', '模板已保存')
    const editedTpl = (await api(`/prepaid/template/${createdTpl.id}`, {}, adminToken))?.data
    check(
      editedTpl && Number(editedTpl.bonusAmount) === 120 && Number(editedTpl.totalAmount) === 620 && editedTpl.validityMonths === 36 && Number(editedTpl.payAmount) === 500,
      '编辑保存后赠送 120 / 到账 620 / 36 个月生效',
      JSON.stringify(editedTpl || {})
    )

    await page.locator('.tpl-keyword-input input').fill(T_NEW)
    await page.locator('.tpl-search-btn').click()
    await page.waitForTimeout(800)
    await tplRow(T_NEW).locator('[aria-label="停用模板"]').click()
    await confirmBox('停用模板')
    const disableMsg = await waitMessage('success', '模板已停用')
    check(disableMsg.includes('模板已停用'), '停用模板成功提示')
    await page.waitForTimeout(700)
    const disabledTpl = (await api(`/prepaid/template/${createdTpl.id}`, {}, adminToken))?.data
    check(disabledTpl?.status === 0 && disabledTpl?.statusText === '停用', '停用后模板状态为 0')
    const optsEnabled = (await api('/prepaid/template/options', {}, adminToken))?.data || []
    const optsAll = (await api('/prepaid/template/options?includeDisabled=true', {}, adminToken))?.data || []
    check(
      !optsEnabled.some((t) => t.id === createdTpl.id) && optsAll.some((t) => t.id === createdTpl.id),
      '停用模板不出现在售卡可选模板中，includeDisabled=true 时可见'
    )

    await tplRow(T_NEW).locator('[aria-label="启用模板"]').click()
    await confirmBox('启用模板')
    await waitMessage('success', '模板已启用')
    await page.waitForTimeout(700)
    const reEnabled = (await api(`/prepaid/template/${createdTpl.id}`, {}, adminToken))?.data
    check(reEnabled?.status === 1, '重新启用后模板状态为 1')

    /* ---------- 5. 购买记录列表：KPI / 模板筛选 / 操作显隐 ---------- */
    await page.goto(`${BASE}/prepaid/order/list`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(1000)
    check((await page.locator('.page-title').innerText()).includes('储值卡购买记录'), '进入储值卡购买记录页')
    const orderSummary = (await api('/prepaid/order/summary', {}, adminToken))?.data || {}
    const orderKpis = (await page.locator('.kpi-value').allInnerTexts()).map((t) => t.replace(/\s+/g, ''))
    check(
      orderKpis.length === 5 &&
        orderKpis[0].startsWith(String(orderSummary.total)) &&
        orderKpis[1].startsWith(String(orderSummary.activeCount)) &&
        orderKpis[2].startsWith(String(orderSummary.expiredCount)) &&
        orderKpis[3].startsWith(String(orderSummary.longTermCount)) &&
        orderKpis[4] === money(orderSummary.totalPayAmount),
      '购买记录 KPI 与 /prepaid/order/summary 一致',
      orderKpis.join(' / ')
    )

    await page.locator('.order-template-filter').click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
    const filterOpts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(
      filterOpts.some((t) => t.includes(T_DISABLED)) && filterOpts.some((t) => t.includes(T_NEW)),
      '购买记录模板筛选下拉包含停用模板与新建模板'
    )
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: T_DISABLED }).first().click()
    await page.waitForTimeout(700)
    check((await page.locator('.order-table .el-table__row').count()) === 0, '按无售卡的停用模板筛选得 0 行')
    await page.locator('.order-reset-btn').click()
    await page.waitForTimeout(800)

    await page.locator('.order-keyword-input input').fill(O_LONG_CUST)
    await page.locator('.order-search-btn').click()
    await page.waitForTimeout(700)
    const longRow = orderRow(O_LONG_CUST)
    check((await longRow.locator('[aria-label="申请延期"]').count()) === 0, '长期有效卡无「申请延期」按钮')
    check((await longRow.locator('[aria-label="作废储值卡"]').count()) === 1, '长期有效卡可作废')
    check((await longRow.innerText()).includes('长期有效'), '长期有效卡状态显示「长期有效」')

    await page.locator('.order-keyword-input input').fill(O_NOEXT_CUST)
    await page.locator('.order-search-btn').click()
    await page.waitForTimeout(700)
    const noExtRow = orderRow(O_NOEXT_CUST)
    check((await noExtRow.locator('[aria-label="申请延期"]').count()) === 0, '可延期月数为 0 的模板售出的卡无「申请延期」按钮')
    check((await noExtRow.locator('[aria-label="作废储值卡"]').count()) === 1, '生效中卡可作废')

    await page.locator('.order-keyword-input input').fill(O_EXT_CUST)
    await page.locator('.order-search-btn').click()
    await page.waitForTimeout(700)
    const extRow = orderRow(O_EXT_CUST)
    check((await extRow.innerText()).includes('已过期'), '过期卡状态显示「已过期」')
    check((await extRow.locator('[aria-label="申请延期"]').count()) === 1 && (await extRow.locator('[aria-label="申请延期"]').isEnabled()), '过期且未延期的卡可申请延期')

    /* ---------- 6. 客户购买储值卡页 ---------- */
    await page.locator('.head-actions button', { hasText: '客户购买储值卡' }).click()
    await page.waitForURL(/\/prepaid\/order\/create$/, { timeout: 8000 })
    await page.waitForTimeout(900)
    check((await page.locator('.page-title').innerText()).includes('客户购买储值卡'), '点击「客户购买储值卡」进入售卡页')

    await page.locator('.summary-save').click()
    await page.waitForTimeout(600)
    const orderErrs = (await page.locator('.el-form-item__error').allInnerTexts()).join(' | ')
    check(orderErrs.includes('请选择储值卡模板') && orderErrs.includes('请填写客户姓名'), '售卡空表单触发校验', orderErrs)

    await page.locator('.order-template-select').click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
    const sellOpts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(
      sellOpts.some((t) => t.includes(T_NEW)) && !sellOpts.some((t) => t.includes(T_DISABLED)),
      '售卡模板下拉只含启用模板（不含停用模板）'
    )
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: T_NEW }).first().click()
    await page.waitForTimeout(500)

    const chipText = (await page.locator('.tpl-preview').innerText()).replace(/\s+/g, ' ')
    check(
      chipText.includes('¥500.00') && chipText.includes('+¥120.00') && chipText.includes('¥620.00') && chipText.includes('36 个月'),
      '选中模板后显示实付 / 赠送 / 到账 / 有效期预览',
      chipText
    )
    const buyTimeVal = await page.locator('.order-buy-time input').inputValue()
    const expirePreview = await page.locator('.order-expire-preview').innerText()
    check(
      buyTimeVal &&
        expirePreview.includes(dateTimePreview(addMonthsText(buyTimeVal.replace(/\//g, '-'), 36))) &&
        expirePreview.includes('36 个月'),
      '到期时间预览 = 购买时间 + 36 个月',
      `${buyTimeVal} → ${expirePreview}`
    )

    await page.locator('.customer-select').click()
    await page.locator('.customer-select input').fill('沈亦舟')
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 8000 })
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: '沈亦舟' }).first().click()
    await page.waitForTimeout(500)
    check(
      (await page.locator('.customer-name-input input').inputValue()) === '沈亦舟' &&
        (await page.locator('input[placeholder="方便联系 / 售后核对，可空"]').inputValue()) === '13800138001',
      '选择关联大客户自动回填姓名与电话'
    )

    await page.locator('.summary-secondary button', { hasText: '重置' }).click()
    await waitMessage('info', '已重置表单')
    check(
      (await page.locator('.customer-name-input input').inputValue()) === '' &&
        (await page.locator('input[placeholder="方便联系 / 售后核对，可空"]').inputValue()) === '' &&
        !(await page.locator('.order-template-select').innerText()).includes(T_NEW),
      '重置清空售卡表单（模板 / 客户 / 电话）'
    )

    /* ---------- 6.1 新增大客户抽屉：新客户先建档，保存后自动关联 ---------- */
    check(
      (await page.locator('.quick-customer-btn').count()) === 1 &&
        (await page.locator('.quick-customer-btn').innerText()).includes('新增大客户'),
      '关联大客户右侧有「新增大客户」按钮'
    )
    await page.locator('.quick-customer-btn').click()
    const qcDrawer = page.locator('.el-drawer:visible').filter({ hasText: '新增大客户' })
    await qcDrawer.waitFor({ state: 'visible', timeout: 6000 })
    await page.waitForTimeout(400)

    await page.locator('.qc-save-btn').click()
    await page.waitForTimeout(500)
    check(
      (await qcDrawer.locator('.el-form-item__error').allInnerTexts()).join(' | ').includes('请填写客户姓名'),
      '新增大客户抽屉：空姓名触发校验'
    )

    await page.locator('.qc-name-input input').fill(O_UI_CUST)
    await page.locator('.qc-phone-input input').fill('abc')
    await page.locator('.qc-save-btn').click()
    await page.waitForTimeout(500)
    check(
      (await qcDrawer.locator('.el-form-item__error').allInnerTexts())
        .join(' | ')
        .includes('手机号只接受数字、空格、+ 和 -'),
      '新增大客户抽屉：手机号格式校验'
    )

    await page.locator('.qc-name-input input').fill('沈亦舟')
    await page.locator('.qc-phone-input input').fill(O_UI_PHONE)
    await page.locator('.qc-save-btn').click()
    const dupMsg = await waitMessage('error', '已存在同名客户')
    check(dupMsg.includes('已存在同名客户') && (await qcDrawer.isVisible()), '新增大客户：重名报错且抽屉保持打开')

    await page.locator('.qc-name-input input').fill(O_UI_CUST)
    await page.locator('.qc-birthday-picker input').fill('1995-08-12')
    await page.locator('.qc-birthday-picker input').press('Enter')
    await page.waitForTimeout(300)
    await page.locator('.qc-area-cascader').click()
    const qcAreaPanel = page.locator('.el-cascader-panel:visible')
    await qcAreaPanel.locator('.el-cascader-node', { hasText: '浙江省' }).first().click()
    await page.waitForTimeout(250)
    await qcAreaPanel.locator('.el-cascader-node', { hasText: '杭州市' }).first().click()
    await page.waitForTimeout(250)
    await qcAreaPanel.locator('.el-cascader-node', { hasText: '西湖区' }).first().click()
    await page.waitForTimeout(350)
    check(
      (await page.locator('.qc-area-cascader input').first().inputValue()).includes('浙江省') &&
        (await page.locator('.qc-area-cascader input').first().inputValue()).includes('西湖区'),
      '所在地通过省市区三级联动选择',
      await page.locator('.qc-area-cascader input').first().inputValue()
    )
    await page.locator('.qc-address-input input').fill('文三路 100 号')
    await page.locator('.qc-remark-input textarea').fill('E2E 抽屉建档')
    await page.locator('.qc-save-btn').click()
    const quickMsg = await waitMessage('success', '大客户已创建')
    check(quickMsg.includes('大客户已创建'), '新增大客户保存成功提示')
    await page.waitForTimeout(700)
    check((await page.locator('.el-drawer:visible').count()) === 0, '新增大客户保存后抽屉关闭')

    const quickCustomer = (await api(`/customer/options?keyword=${encodeURIComponent(O_UI_CUST)}`, {}, adminToken))
      ?.data?.find((c) => c.name === O_UI_CUST)
    check(
      quickCustomer && quickCustomer.phone === O_UI_PHONE,
      '新增大客户已落库大客户目录（含手机号）',
      JSON.stringify(quickCustomer || {})
    )
    const quickDetail = quickCustomer
      ? (await api(`/customer/${quickCustomer.id}`, {}, adminToken))?.data
      : null
    check(
      quickDetail &&
        String(quickDetail.birthday || '').slice(0, 10) === '1995-08-12' &&
        quickDetail.province === '浙江省' &&
        quickDetail.city === '杭州市' &&
        quickDetail.district === '西湖区' &&
        quickDetail.address === '文三路 100 号' &&
        quickDetail.remark === 'E2E 抽屉建档' &&
        quickDetail.status === 1,
      '新增大客户档案字段完整落库（生日 / 地区 / 地址 / 备注 / 维护中）',
      JSON.stringify(quickDetail || {})
    )
    check(
      (await page.locator('.customer-select').innerText()).includes(O_UI_CUST) &&
        (await page.locator('.customer-name-input input').inputValue()) === O_UI_CUST &&
        (await page.locator('input[placeholder="方便联系 / 售后核对，可空"]').inputValue()) === O_UI_PHONE,
      '新增大客户后自动关联售卡表单并回填姓名与电话'
    )

    await page.locator('.order-template-select').click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: T_NEW }).first().click()
    await page.waitForTimeout(400)
    await page.locator('textarea').first().fill(O_REMARK)
    await page.locator('.summary-save').click()
    await page.waitForURL(/\/prepaid\/order\/list$/, { timeout: 10000 })
    const sellMsg = await waitMessage('success', '售卡成功')
    check(sellMsg.includes('售卡成功'), '保存售卡订单成功提示并回到购买记录')

    const uiOrder = (await api(`/prepaid/order/page?keyword=${encodeURIComponent(O_UI_CUST)}`, {}, adminToken))?.data?.records?.[0]
    check(
      uiOrder &&
        /^PC\d{12}$/.test(uiOrder.orderNo) &&
        /^CD\d{12}$/.test(uiOrder.cardNo) &&
        uiOrder.templateName === T_NEW &&
        Number(uiOrder.payAmount) === 500 &&
        Number(uiOrder.bonusAmount) === 120 &&
        Number(uiOrder.totalAmount) === 620 &&
        uiOrder.validityMonths === 36 &&
        uiOrder.customerId === quickCustomer.id &&
        uiOrder.customerName === O_UI_CUST &&
        uiOrder.customerPhone === O_UI_PHONE &&
        uiOrder.status === 'A' &&
        uiOrder.displayStatus === 'A' &&
        uiOrder.remark === O_REMARK &&
        normTime(uiOrder.expireTime) === addMonthsText(uiOrder.buyTime, 36),
      '售卡订单落库字段正确（订单号 PC+12 位、卡号 CD+12 位、到期=购买时间+36 个月）',
      JSON.stringify(uiOrder || {})
    )

    /* ---------- 7. 有售卡记录的模板删除按钮禁用 ---------- */
    await page.goto(`${BASE}/prepaid/template/list`, { waitUntil: 'networkidle' })
    await page.locator('.tpl-keyword-input input').fill(T_NEW)
    await page.locator('.tpl-search-btn').click()
    await page.waitForTimeout(800)
    const usedTplRow = tplRow(T_NEW)
    check(
      (await usedTplRow.locator('.op-disabled [aria-label="删除模板"]').count()) === 1 &&
        (await usedTplRow.locator('.op-disabled [aria-label="删除模板"]').isDisabled()) &&
        (await usedTplRow.locator('.op-bar > button[aria-label="删除模板"]').count()) === 0,
      '已有售卡记录的模板删除按钮禁用（保留停用入口）',
      (await usedTplRow.locator('.op-bar').innerText()).replace(/\s+/g, ' ')
    )
    check((await usedTplRow.innerText()).includes('1 张'), '模板列表显示已售卡 1 张')

    /* ---------- 8. 订单操作：详情 / 延期 / 作废 / 删除 ---------- */
    await page.goto(`${BASE}/prepaid/order/list`, { waitUntil: 'networkidle' })
    await page.locator('.order-keyword-input input').fill(O_UI_CUST)
    await page.locator('.order-search-btn').click()
    await page.waitForTimeout(800)
    let uiRow = orderRow(O_UI_CUST)
    check(
      (await uiRow.locator('[aria-label="查看详情"]').count()) === 1 &&
        (await uiRow.locator('[aria-label="申请延期"]').count()) === 1 &&
        (await uiRow.locator('[aria-label="作废储值卡"]').count()) === 1 &&
        (await uiRow.locator('[aria-label="删除订单"]').count()) === 0,
      '生效中订单有查看详情 / 申请延期 / 作废，无删除订单'
    )

    await uiRow.locator('[aria-label="查看详情"]').click()
    const drawer = page.locator('.el-drawer:visible', { hasText: '售卡订单详情' }).first()
    await drawer.waitFor({ state: 'visible', timeout: 6000 })
    await page.waitForTimeout(500)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(
      drawerText.includes(uiOrder.cardNo) &&
        drawerText.includes(uiOrder.orderNo) &&
        drawerText.includes(T_NEW) &&
        drawerText.includes(O_UI_CUST) &&
        drawerText.includes('¥620.00') &&
        drawerText.includes('规则说明'),
      '详情抽屉展示卡号 / 订单号 / 模板 / 客户 / 到账金额 / 规则说明'
    )
    await closeDrawer()

    // 过期卡申请延期
    await page.locator('.order-keyword-input input').fill(O_EXT_CUST)
    await page.locator('.order-search-btn').click()
    await page.waitForTimeout(800)
    await orderRow(O_EXT_CUST).locator('[aria-label="申请延期"]').click()
    await confirmBox('确认延期')
    const extendMsg = await waitMessage('success', '已申请延期')
    check(extendMsg.includes('到期时间顺延 2 个月'), '延期成功提示顺延月数', extendMsg)
    await page.waitForTimeout(800)
    const extAfter = (await api(`/prepaid/order/${oExtId}`, {}, adminToken))?.data
    check(
      extAfter &&
        extAfter.extended === true &&
        Boolean(extAfter.extendTime) &&
        extAfter.status === 'A' &&
        extAfter.displayStatus === 'A' &&
        extAfter.canExtend === false &&
        extAfter.canCancel === true,
      '延期后：已延期标记、状态变为生效中、不可再次延期',
      JSON.stringify(extAfter || {})
    )
    const extRowAfter = orderRow(O_EXT_CUST)
    check((await extRowAfter.locator('[aria-label="申请延期"]').count()) === 0, '已延期订单不再显示「申请延期」')
    check((await extRowAfter.innerText()).includes('已延期'), '已延期订单显示「已延期」标记')

    // 作废 + 删除 UI 订单
    await page.locator('.order-keyword-input input').fill(O_UI_CUST)
    await page.locator('.order-search-btn').click()
    await page.waitForTimeout(800)
    await orderRow(O_UI_CUST).locator('[aria-label="作废储值卡"]').click()
    await page.waitForSelector('.el-message-box', { timeout: 6000 })
    await page.locator('.el-message-box__input input').fill(CANCEL_REASON)
    await page.locator('.el-message-box__btns button', { hasText: '作废储值卡' }).last().click()
    const cancelMsg = await waitMessage('success', '储值卡已作废')
    check(cancelMsg.includes('储值卡已作废'), '作废成功提示')
    await page.waitForTimeout(800)
    const cancelledOrder = (await api(`/prepaid/order/${uiOrder.id}`, {}, adminToken))?.data
    check(
      cancelledOrder && cancelledOrder.status === 'C' && cancelledOrder.displayStatus === 'C' && cancelledOrder.cancelReason === CANCEL_REASON && cancelledOrder.canDelete === true && cancelledOrder.canExtend === false,
      '作废后状态为已作废、记录作废原因、仅可删除',
      JSON.stringify(cancelledOrder || {})
    )
    uiRow = orderRow(O_UI_CUST)
    check(
      (await uiRow.innerText()).includes('已作废') &&
        (await uiRow.locator('[aria-label="删除订单"]').count()) === 1 &&
        (await uiRow.locator('[aria-label="申请延期"]').count()) === 0 &&
        (await uiRow.locator('[aria-label="作废储值卡"]').count()) === 0,
      '已作废行显示「已作废」与「删除订单」，无延期 / 作废按钮'
    )

    await uiRow.locator('[aria-label="删除订单"]').click()
    await confirmBox('删除订单')
    const delMsg = await waitMessage('success', '售卡订单已删除')
    check(delMsg.includes('售卡订单已删除'), '删除已作废订单成功提示')
    await page.waitForTimeout(800)
    check((await page.locator('.order-table .el-table__row').count()) === 0, '删除后列表不再显示该订单')
    const deletedDetail = await api(`/prepaid/order/${uiOrder.id}`, {}, adminToken)
    check(deletedDetail?.code !== 200, '删除后接口查询不到该订单', `${deletedDetail?.code} ${deletedDetail?.message || ''}`)

    /* ---------- 9. 模板删除 ---------- */
    await page.goto(`${BASE}/prepaid/template/list`, { waitUntil: 'networkidle' })
    await page.locator('.tpl-keyword-input input').fill(T_NEW)
    await page.locator('.tpl-search-btn').click()
    await page.waitForTimeout(800)
    const freedRow = tplRow(T_NEW)
    check(
      (await freedRow.locator('.op-disabled').count()) === 0 &&
        (await freedRow.locator('.op-bar button[aria-label="删除模板"]').count()) === 1 &&
        !(await freedRow.locator('.op-bar button[aria-label="删除模板"]').isDisabled()),
      '售卡订单删除后模板恢复可删除（已售卡 0 张）',
      (await freedRow.innerText()).replace(/\s+/g, ' ')
    )

    await page.locator('.tpl-keyword-input input').fill(T_DEL)
    await page.locator('.tpl-search-btn').click()
    await page.waitForTimeout(800)
    await tplRow(T_DEL).locator('[aria-label="删除模板"]').click()
    await confirmBox('删除模板')
    const tplDelMsg = await waitMessage('success', '模板已删除')
    check(tplDelMsg.includes('模板已删除'), '删除未使用模板成功提示')
    await page.waitForTimeout(800)
    check((await page.locator('.tpl-table .el-table__row').count()) === 0, '删除后模板列表不再显示')
    check((await api(`/prepaid/template/${tplDelId}`, {}, adminToken))?.code !== 200, '删除后接口查询不到该模板')

    check(pageErrors.length === 0, 'admin 页面无运行时报错', pageErrors.join(' | '))

    /* ---------- 10. 权限：财务专员（只读） ---------- */
    const page2 = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
    const page2Errors = []
    page2.on('pageerror', (e) => page2Errors.push(e.message))
    let financePassword = null
    for (const pw of [process.env.E2E_PASSWORD, 'admin123'].filter(Boolean)) {
      const probe = await api('/auth/login', { method: 'POST', body: JSON.stringify({ username: 'xiaolina', password: pw }) })
      if (probe?.data?.token) {
        financePassword = pw
        break
      }
    }
    if (!financePassword) {
      check(false, '财务专员 xiaolina 登录失败，跳过权限用例')
    } else {
      const financeToken = (await loginApi('xiaolina', [financePassword])).token
      await page2.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
      await page2.fill('input[placeholder="登录账号"]', 'xiaolina')
      await page2.fill('input[placeholder="登录密码"]', financePassword)
      await page2.click('button.submit-btn')
      await page2.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 15000 })
      await page2.waitForTimeout(800)

      const financeMenu = page2.locator('.sidebar-menu .el-sub-menu', { hasText: '储值卡充值' }).first()
      check((await financeMenu.count()) === 1, '财务专员也能看到「储值卡充值」目录')
      await financeMenu.locator('.el-sub-menu__title').click()
      await page2.waitForTimeout(400)
      const financeItems = (await financeMenu.locator('.el-menu-item').allInnerTexts()).map((t) => t.trim())
      check(
        financeItems.some((t) => t.includes('储值卡模板列表')) &&
          financeItems.some((t) => t.includes('储值卡购买记录')) &&
          !financeItems.some((t) => t.includes('新增储值卡模板')) &&
          !financeItems.some((t) => t.includes('客户购买储值卡')) &&
          !financeItems.some((t) => t.includes('储值卡售后')),
        '财务专员菜单只有两个列表项，无新增模板 / 购买储值卡 / 储值卡售后',
        financeItems.join(' | ')
      )

      await page2.goto(`${BASE}/prepaid/aftersale`, { waitUntil: 'networkidle' })
      await page2.waitForTimeout(900)
      check(/\/prepaid\/order\/list$/.test(page2.url()), '财务专员直连 /prepaid/aftersale 被送回购买记录', page2.url())

      await page2.goto(`${BASE}/prepaid/template/create`, { waitUntil: 'networkidle' })
      await page2.waitForTimeout(900)
      check(/\/prepaid\/template\/list$/.test(page2.url()), '财务专员直连 /prepaid/template/create 被送回模板列表', page2.url())

      await page2.goto(`${BASE}/prepaid/order/create`, { waitUntil: 'networkidle' })
      await page2.waitForTimeout(900)
      check(/\/prepaid\/order\/list$/.test(page2.url()), '财务专员直连 /prepaid/order/create 被送回购买记录', page2.url())
      await page2.waitForTimeout(600)
      const financeOrderRows = await page2.locator('.order-table .el-table__row').count()
      check(financeOrderRows > 0, '财务专员可查看购买记录列表', `${financeOrderRows} 行`)
      check((await page2.locator('.head-actions button', { hasText: '客户购买储值卡' }).count()) === 0, '财务专员看不到「客户购买储值卡」按钮')
      const financeOrderOps = page2.locator('.order-table .op-bar')
      check(
        (await financeOrderOps.locator('[aria-label="查看详情"]').count()) === financeOrderRows &&
          (await financeOrderOps.locator('[aria-label="申请延期"]').count()) === 0 &&
          (await financeOrderOps.locator('[aria-label="作废储值卡"]').count()) === 0 &&
          (await financeOrderOps.locator('[aria-label="删除订单"]').count()) === 0,
        '财务专员在购买记录每行只保留查看详情'
      )

      await page2.goto(`${BASE}/prepaid/template/list`, { waitUntil: 'networkidle' })
      await page2.waitForTimeout(900)
      check((await page2.locator('.head-actions button', { hasText: '新增模板' }).count()) === 0, '财务专员看不到「新增模板」按钮')
      const financeTplOps = page2.locator('.tpl-table .op-bar')
      const financeTplRows = await page2.locator('.tpl-table .el-table__row').count()
      check(
        financeTplRows > 0 &&
          (await financeTplOps.locator('[aria-label="编辑模板"]').count()) === 0 &&
          (await financeTplOps.locator('[aria-label="停用模板"]').count()) === 0 &&
          (await financeTplOps.locator('[aria-label="启用模板"]').count()) === 0 &&
          (await financeTplOps.locator('[aria-label="删除模板"]').count()) === 0 &&
          (await financeTplOps.locator('button').count()) === financeTplRows,
        '财务专员在模板列表每行只保留查看详情（无编辑 / 启停 / 删除）'
      )

      const forbidTpl = await api('/prepaid/template', {
        method: 'POST',
        body: JSON.stringify({ name: `E2E越权模板-${STAMP}`, payAmount: 100, bonusAmount: 10, validityMonths: 12, extendMonths: 3 })
      }, financeToken)
      check(forbidTpl?.code === 403, '财务专员新增模板接口返回 403', `${forbidTpl?.code} ${forbidTpl?.message || ''}`)
      const forbidTplToggle = await api(`/prepaid/template/${createdTpl.id}/status`, { method: 'PUT', body: JSON.stringify({ status: 0 }) }, financeToken)
      check(forbidTplToggle?.code === 403, '财务专员启停模板接口返回 403', `${forbidTplToggle?.code} ${forbidTplToggle?.message || ''}`)
      const forbidOrder = await api('/prepaid/order', {
        method: 'POST',
        body: JSON.stringify({ templateId: createdTpl.id, customerName: '越权客户', buyTime: '2026-12-20 10:00:00' })
      }, financeToken)
      check(forbidOrder?.code === 403, '财务专员售卡接口返回 403', `${forbidOrder?.code} ${forbidOrder?.message || ''}`)
      const forbidExtend = await api(`/prepaid/order/${oLongId}/extend`, { method: 'PUT' }, financeToken)
      check(forbidExtend?.code === 403, '财务专员延期接口返回 403', `${forbidExtend?.code} ${forbidExtend?.message || ''}`)
      const forbidCancel = await api(`/prepaid/order/${oLongId}/cancel`, { method: 'PUT', body: JSON.stringify({ reason: 'x' }) }, financeToken)
      check(forbidCancel?.code === 403, '财务专员作废接口返回 403', `${forbidCancel?.code} ${forbidCancel?.message || ''}`)
      const forbidDel = await api(`/prepaid/order/${oNoExtId}`, { method: 'DELETE' }, financeToken)
      check(forbidDel?.code === 403, '财务专员删除订单接口返回 403', `${forbidDel?.code} ${forbidDel?.message || ''}`)

      check(page2Errors.length === 0, '财务专员页面无运行时报错', page2Errors.join(' | '))
    }
  } finally {
    await browser.close()
  }

  console.log('')
  console.log(`测试数据前缀：${STAMP}（残余模板 ${T_MAIN} / ${T_LONG} / ${T_NOEXT} / ${T_DISABLED} / ${T_NEW}，残余订单 3 张）`)
  if (failed) {
    console.error(`✗ 储值卡充值 E2E 失败：${failed} 项不通过`)
    process.exit(1)
  }
  console.log('✓ 储值卡充值 E2E 全部通过')
})().catch((e) => {
  console.error('✗ E2E 异常终止：', e)
  process.exit(1)
})
