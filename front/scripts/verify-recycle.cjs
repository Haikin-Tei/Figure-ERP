/**
 * 「回收系统（二手商品回收列表 / 新增回收单）」E2E 回归。
 *
 * 覆盖：
 *  1. 菜单：「订单管理」下方出现一级目录「回收系统」，含「二手商品回收列表」与「新增回收单」
 *  2. 列表页：KPI 统计卡与 /api/recycle/summary 一致
 *  3. 筛选：关键字 / 状态 / 成色 / 重置；排序「收购价从高到低」
 *  4. 操作栏按状态显隐（P 可编辑/确认收货/取消，R 可验货处理，D/J 只读，X 可删除）
 *  5. 状态流转：确认收货（P→R）、验货收购打款（R→D，自动带出初估）、验货退回（R→J 必填原因）、取消（P→X）、删除（仅 X）
 *  6. 详情抽屉：已退回显示退回原因提示、流程说明
 *  7. 新增回收单页：客户信息区从大客户列表选择 + 「新增大客户」右侧抽屉建档并自动关联、校验、成色、件数、期望价/初估、汇总联动、重置、保存落库并回到列表
 *  8. 编辑：列表「编辑回收单」带 ?id= 进入，单号不可改；非「待收货」单据进入编辑显示不可编辑提示
 *  9. 权限：财务专员（无写权限）菜单无「新增回收单」、看不到写按钮、直连 /recycle/create 被送回列表、接口 403
 * 10. 页面无运行时报错
 *
 * 测试数据通过接口建单，结束时能删的走接口删除，其余由外部按 E2E 前缀物理清理。
 */
const { chromium } = require('playwright-core')
const fs = require('fs')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const CUST_PREFIX = `E2E回收-${STAMP}`
const ITEM1 = `E2E手办A-${STAMP}`
const ITEM2 = `E2E手办B-${STAMP}`
const ITEM3 = `E2E手办C-${STAMP}`
const ITEM4 = `E2E手办D-${STAMP}`
const ITEM5 = `E2E手办E-${STAMP}`
const ITEM_NEW = `E2E新建手办-${STAMP}`
const CUSTOMER_DRAWER = `E2E回收新客-${STAMP}`
const DRAWER_PHONE = '13800138000'
const TRACKING_NEW = `SF${STAMP}`
const REMARK_NEW = `E2E新建备注-${STAMP}`
const E2E_IMAGE = `/tmp/recycle-e2e-${STAMP}.png`
fs.writeFileSync(E2E_IMAGE, Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAFgwJ/lJw9WQAAAABJRU5ErkJggg==', 'base64'))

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

;(async () => {
  const adminCandidates = [process.env.E2E_PASSWORD, 'admin123', 'admin123'].filter(Boolean)
  const admin = await loginApi('admin', adminCandidates)
  const adminToken = admin.token
  console.log(`✓ admin 接口登录成功\n`)

  /* ---------- 0. 接口准备测试单 ---------- */
  const optionsBody = await api('/customer/options', {}, adminToken)
  const cust = (optionsBody?.data || [])[0]
  if (!cust) throw new Error('大客户下拉为空，无法准备关联大客户数据')

  async function createByApi(itemName, extra = {}) {
    const body = await api(
      '/recycle',
      {
        method: 'POST',
        body: JSON.stringify({
          customerName: CUST_PREFIX,
          itemName,
          quantity: 1,
          ...extra
        })
      },
      adminToken
    )
    if (body?.code !== 200 || !body?.data) throw new Error(`准备测试单失败：${JSON.stringify(body)}`)
    return body.data
  }

  async function transit(id, payload) {
    const body = await api(
      `/recycle/${id}/status`,
      { method: 'PUT', body: JSON.stringify(payload) },
      adminToken
    )
    if (body?.code !== 200) throw new Error(`准备状态失败：${JSON.stringify(body)}`)
  }

  const id1 = await createByApi(ITEM1, {
    customerId: cust.id,
    imageUrl: '/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg',
    itemCondition: 'MISB',
    quantity: 2,
    expectedAmount: 500,
    offerAmount: 420
  })
  const id2 = await createByApi(ITEM2, { itemCondition: 'OPENED', expectedAmount: 480, offerAmount: 420 })
  await transit(id2, { status: 'R' })
  const id3 = await createByApi(ITEM3, { itemCondition: 'DISPLAYED', offerAmount: 300, imageUrl: '/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg' })
  await transit(id3, { status: 'R' })
  const id4 = await createByApi(ITEM4)
  await transit(id4, { status: 'X' })
  const id5 = await createByApi(ITEM5, { itemCondition: 'DAMAGED', expectedAmount: 120 })
  const testIds = [id1, id2, id3, id4, id5]
  console.log(`✓ 已通过接口准备 5 张测试回收单（${testIds.join(', ')}）\n`)

  // 关联大客户档案：电话留空应被档案补齐
  const detail1 = await api(`/recycle/${id1}`, {}, adminToken)
  check(
    detail1?.data?.customerPhone === (cust.phone || null) || detail1?.data?.customerPhone === cust.phone,
    '建单未填电话时按关联大客户档案补齐',
    `${detail1?.data?.customerPhone} / 档案 ${cust.phone || '—'}`
  )

  // 列表接口脱敏：不下发完整电话、只给掩码；图片字段随行返回
  const listCheck = await api(`/recycle/page?keyword=${encodeURIComponent(CUST_PREFIX)}&page=1&size=10`, {}, adminToken)
  const apiRow1 = (listCheck?.data?.records || []).find((r) => r.itemName === ITEM1)
  check(
    Boolean(apiRow1) &&
      !('customerPhone' in apiRow1) &&
      /^\d{3}\*{4}\d{4}$/.test(apiRow1.customerPhoneMasked || ''),
    '列表接口不下发完整电话，只给打码 customerPhoneMasked',
    `${apiRow1?.customerPhoneMasked || '—'} / keys=${Object.keys(apiRow1 || {}).filter((k) => k.toLowerCase().includes('phone')).join(',')}`
  )
  check(
    apiRow1?.imageUrl === '/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg',
    '列表接口随行返回展示图片 imageUrl',
    apiRow1?.imageUrl || '—'
  )
  check(
    Boolean(detail1?.data?.customerPhone) && detail1.data.customerPhone === cust.phone,
    '详情接口返回完整客户电话',
    detail1?.data?.customerPhone || '—'
  )

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const rowOf = (itemName) => page.locator('.recycle-table .el-table__row', { hasText: itemName }).first()
  const statusCellOf = async (row) => (await row.locator('td').nth(6).innerText()).trim()
  const confirmBox = async (buttonText) => {
    await page.waitForSelector('.el-message-box', { timeout: 6000 })
    await page.locator('.el-message-box__btns button', { hasText: buttonText }).click()
  }
  const waitSuccess = async (text) => {
    const msg = page.locator('.el-message--success', { hasText: text }).first()
    await msg.waitFor({ timeout: 8000 })
    return (await msg.innerText()).trim()
  }

  try {
    /* ---------- 1. 登录 + 菜单 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', admin.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(600)

    const orderMenu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '订单管理' }).first()
    const recycleMenu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '回收系统' }).first()
    check((await recycleMenu.count()) === 1 && (await recycleMenu.isVisible()), '左侧菜单出现一级目录「回收系统」')
    const orderBox = await orderMenu.boundingBox()
    const recycleBox = await recycleMenu.boundingBox()
    check(Boolean(orderBox && recycleBox && recycleBox.y > orderBox.y), '「回收系统」排在「订单管理」下方')

    await recycleMenu.locator('.el-sub-menu__title').click()
    await page.waitForTimeout(400)
    const recycleItems = await recycleMenu.locator('.el-menu-item').allInnerTexts()
    check(
      recycleItems.length === 2 &&
        recycleItems.some((t) => t.includes('二手商品回收列表')) &&
        recycleItems.some((t) => t.includes('新增回收单')),
      '回收系统下有两个菜单：二手商品回收列表 / 新增回收单',
      recycleItems.map((t) => t.trim()).join(' | ')
    )

    await recycleMenu.locator('.el-menu-item', { hasText: '二手商品回收列表' }).click()
    await page.waitForURL(/\/recycle\/list$/, { timeout: 8000 })
    await page.waitForTimeout(1200)
    check((await page.locator('.page-title').innerText()).includes('二手商品回收列表'), '进入二手商品回收列表页')

    /* ---------- 2. KPI ---------- */
    const summaryBody = await api('/recycle/summary', {}, adminToken)
    const summary = summaryBody.data || {}
    await page.waitForTimeout(500)
    const kpiTexts = (await page.locator('.kpi-value').allInnerTexts()).map((t) => t.replace(/\s+/g, ''))
    check(
      kpiTexts.length === 4 &&
        kpiTexts[0].startsWith(String(summary.total)) &&
        kpiTexts[1].startsWith(String(summary.pendingReceive)) &&
        kpiTexts[2].startsWith(String(summary.pendingInspect)) &&
        kpiTexts[3].startsWith(String(summary.purchasedCount)),
      'KPI 统计卡与 /recycle/summary 一致',
      kpiTexts.join(' / ')
    )
    check(
      (await page.locator('.kpi').nth(3).innerText()).includes(money(summary.purchasedAmount)),
      '已收购卡显示累计打款金额',
      money(summary.purchasedAmount)
    )

    /* ---------- 3. 筛选 / 排序 ---------- */
    const keywordInput = page.locator('.filter-bar input[placeholder="单号 / 客户 / 电话 / 商品 / 快递单号"]')
    const filterBar = page.locator('.filter-bar')
    const statusSelect = filterBar.locator('.el-select').nth(0)
    const conditionSelect = filterBar.locator('.el-select').nth(1)
    const sortSelect = filterBar.locator('.el-select').nth(2)
    const clickSearch = () => filterBar.locator('button', { hasText: '查询' }).click()
    const pickSelectOption = async (selectLocator, label) => {
      await selectLocator.click()
      await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
      await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: label }).first().click()
      await page.waitForTimeout(600)
    }

    await keywordInput.fill(CUST_PREFIX)
    await clickSearch()
    await page.waitForTimeout(700)
    check((await page.locator('.recycle-table .el-table__row').count()) === 5, '按关键字筛出 5 张测试单')

    await pickSelectOption(statusSelect, '待收货')
    await page.waitForTimeout(600)
    const pendingRows = await page.locator('.recycle-table .el-table__row').count()
    check(pendingRows === 2, '按状态「待收货」筛选得 2 张', `${pendingRows} 行`)

    await pickSelectOption(conditionSelect, '全新未拆')
    await page.waitForTimeout(600)
    check((await page.locator('.recycle-table .el-table__row').count()) === 1, '叠加成色「全新未拆」筛选得 1 张')

    await filterBar.locator('button', { hasText: '重置' }).click()
    await page.waitForTimeout(700)
    check(
      (await keywordInput.inputValue()) === '' &&
        (await page.locator('.recycle-table .el-table__row').count()) === 10,
      '重置恢复默认查询（前 10 条）',
      `${await page.locator('.recycle-table .el-table__row').count()} 行`
    )

    await keywordInput.fill(CUST_PREFIX)
    await clickSearch()
    await page.waitForTimeout(700)

    /* ---------- 4. 操作栏按状态显隐 ---------- */
    const row1 = rowOf(ITEM1)
    check((await row1.locator('[aria-label="编辑回收单"]').count()) === 1, '待收货行有「编辑回收单」')
    check((await row1.locator('[aria-label="确认收货"]').count()) === 1, '待收货行有「确认收货」')
    check((await row1.locator('[aria-label="取消回收单"]').count()) === 1, '待收货行有「取消回收单」')
    check((await row1.locator('[aria-label="验货处理"]').count()) === 0, '待收货行无「验货处理」')
    check((await row1.locator('[aria-label="删除回收单"]').count()) === 0, '待收货行无「删除回收单」')

    const row2 = rowOf(ITEM2)
    check((await row2.locator('[aria-label="验货处理"]').count()) === 1, '待验货行有「验货处理」')
    check((await row2.locator('[aria-label="编辑回收单"]').count()) === 0, '待验货行不可编辑')
    check((await row2.locator('[aria-label="确认收货"]').count()) === 0, '待验货行无「确认收货」')

    const row4 = rowOf(ITEM4)
    check((await row4.locator('[aria-label="删除回收单"]').count()) === 1, '已取消行有「删除回收单」')

    /* ---------- 4.1 展示图片列 + 客户手机号打码 / 小眼睛 ---------- */
    const headers = (await page.locator('.recycle-table .el-table__header th .cell').allInnerTexts()).map((t) => t.trim())
    check(
      headers.indexOf('回收单号') === 0 && headers.indexOf('展示图片') === 1 && headers.indexOf('客户') === 2,
      '列顺序：回收单号 → 展示图片 → 客户 → 回收商品 …',
      headers.join(' | ')
    )
    check((await row1.locator('.thumb').count()) === 1, '展示图片列显示缩略图')
    check((await row1.locator('.phone-line').count()) === 1, '客户列只渲染打码号码（不放眼睛按钮）')
    const fullPhone1 = detail1?.data?.customerPhone
    const maskedPhone1 = (await row1.locator('.phone-text').innerText()).trim()
    check(
      /^\d{3}\*{4}\d{4}$/.test(maskedPhone1),
      '客户手机号默认打码展示',
      maskedPhone1
    )
    const phoneEye1 = row1.locator('.op-icon.phone-eye')
    check(
      (await row1.locator('.eye-btn').count()) === 0 && (await phoneEye1.count()) === 1,
      '查看手机号的小眼睛在操作列（客户列无眼睛）'
    )
    if (fullPhone1) {
      await phoneEye1.click()
      await page.waitForTimeout(600)
      const shownPhone = (await row1.locator('.phone-text').innerText()).trim()
      check(shownPhone === fullPhone1 && !shownPhone.includes('*'), '点操作栏小眼睛显示完整手机号', shownPhone)
      await phoneEye1.click()
      await page.waitForTimeout(300)
      check((await row1.locator('.phone-text').innerText()).trim() === maskedPhone1, '再点小眼睛恢复打码')
    }
    await row1.locator('.thumb').click()
    await page.waitForTimeout(500)
    check((await page.locator('.el-image-viewer__wrapper').count()) === 1, '点击缩略图打开图片大图预览')
    await page.locator('.el-image-viewer__close').click()
    await page.waitForTimeout(400)

    /* ---------- 5. 状态流转 ---------- */
    // 5.1 确认收货 P → R
    await row1.locator('[aria-label="确认收货"]').click()
    await confirmBox('确认收货')
    const recvMsg = await waitSuccess('已确认收货')
    check(recvMsg.includes('进入待验货'), '确认收货成功提示', recvMsg)
    await page.waitForTimeout(900)
    check((await statusCellOf(rowOf(ITEM1))) === '待验货', '确认收货后状态变为待验货')
    check((await rowOf(ITEM1).locator('[aria-label="验货处理"]').count()) === 1, '确认收货后出现「验货处理」')

    // 5.2 验货收购 R → D（自动带出初估 420）
    await row2.locator('[aria-label="验货处理"]').click()
    const inspectDialog = page.locator('.el-dialog', { hasText: '验货结果' }).first()
    await inspectDialog.waitFor({ state: 'visible', timeout: 6000 })
    check((await inspectDialog.innerText()).includes('验货通过，收购并打款'), '验货弹窗默认选中收购并打款')
    const payInput = inspectDialog.locator('.el-input-number input').first()
    check(Number(await payInput.inputValue()) === 420, '最终收购价默认带出我方初估 420', await payInput.inputValue())
    const refText = (await inspectDialog.innerText()).replace(/\s+/g, ' ')
    check(refText.includes('¥480.00') && refText.includes('¥420.00'), '弹窗展示期望价与初估参考', refText.match(/客户期望[^收]*/)?.[0] || '')
    await payInput.fill('450')
    await payInput.blur()
    await inspectDialog.locator('button', { hasText: '确认收购并打款' }).click()
    const buyMsg = await waitSuccess('已收购，打款')
    check(buyMsg.includes('¥450.00'), '验货收购成功提示打款金额', buyMsg)
    await page.waitForTimeout(900)
    const row2After = rowOf(ITEM2)
    check((await statusCellOf(row2After)) === '已收购', '验货收购后状态变为已收购')
    check((await row2After.innerText()).includes('¥450.00'), '列表显示最终收购价 ¥450.00')

    // 5.3 验货退回 R → J（必填退回原因）
    await rowOf(ITEM3).locator('[aria-label="验货处理"]').click()
    await inspectDialog.waitFor({ state: 'visible', timeout: 6000 })
    await inspectDialog.locator('.el-radio', { hasText: '验货未通过，退回客户' }).click()
    await page.waitForTimeout(300)
    await inspectDialog.locator('button', { hasText: '确认退回' }).click()
    const err = inspectDialog.locator('.el-form-item__error', { hasText: '请填写退回原因' })
    await err.waitFor({ timeout: 5000 })
    check(true, '退回未填原因被校验拦截', (await err.innerText()).trim())
    await inspectDialog.locator('textarea').fill(`E2E压损-${STAMP}`)
    await inspectDialog.locator('button', { hasText: '确认退回' }).click()
    const rejectMsg = await waitSuccess('已标记退回')
    check(rejectMsg.includes('已标记退回'), '验货退回成功提示', rejectMsg)
    await page.waitForTimeout(900)
    check((await statusCellOf(rowOf(ITEM3))) === '已退回', '退回后状态变为已退回')

    // 5.4 取消 P → X
    await rowOf(ITEM5).locator('[aria-label="取消回收单"]').click()
    await confirmBox('取消回收单')
    const cancelMsg = await waitSuccess('回收单已取消')
    check(cancelMsg.includes('回收单已取消'), '取消回收单成功提示', cancelMsg)
    await page.waitForTimeout(900)
    check((await statusCellOf(rowOf(ITEM5))) === '已取消', '取消后状态变为已取消')

    // 5.5 删除（仅 X）
    await rowOf(ITEM4).locator('[aria-label="删除回收单"]').click()
    await confirmBox('删除回收单')
    const delMsg = await waitSuccess('回收单已删除')
    check(delMsg.includes('回收单已删除'), '删除已取消回收单成功提示', delMsg)
    await page.waitForTimeout(900)
    check((await rowOf(ITEM4).count()) === 0, '删除后列表不再出现该单')
    check((await page.locator('.recycle-table .el-table__row').count()) === 4, '删除后关键字筛选剩 4 行')

    /* ---------- 6. 详情抽屉 ---------- */
    await rowOf(ITEM3).locator('[aria-label="查看详情"]').click()
    const drawer = page.locator('.el-drawer', { hasText: '回收单详情' }).first()
    await drawer.waitFor({ state: 'visible', timeout: 6000 })
    await page.waitForTimeout(600)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes('已退回：E2E压损-'), '详情抽屉显示已退回原因提示')
    check(drawerText.includes('流程说明') && drawerText.includes('二次上架'), '详情抽屉带流程说明')
    check(drawerText.includes(CUST_PREFIX) && drawerText.includes(ITEM3), '详情抽屉展示客户与回收商品')
    check((await drawer.locator('.detail-img').count()) === 1, '详情抽屉展示展示图片')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(500)

    /* ---------- 7. 排序：收购价从高到低 ---------- */
    await pickSelectOption(sortSelect, '收购价从高到低')
    await page.waitForTimeout(700)
    const firstRowText = await page.locator('.recycle-table .el-table__row').first().innerText()
    check(firstRowText.includes(ITEM2), '按收购价从高到低排序，已收购 ¥450 排第一')

    /* ---------- 8. 新增回收单页 ---------- */
    await page.locator('.head-actions button', { hasText: '新增回收单' }).click()
    await page.waitForURL(/\/recycle\/create$/, { timeout: 8000 })
    await page.waitForTimeout(1000)
    check((await page.locator('.page-title').innerText()).includes('新增回收单'), '进入独立新增回收单页')
    check((await page.locator('.summary-panel').count()) === 1, '右侧有回收单摘要面板')

    // 8.1 客户信息区：客户从大客户列表选择 + 「新增大客户」按钮
    check(
      (await page.locator('.customer-link-row .customer-select').count()) === 1 &&
        (await page.locator('.customer-link-row .quick-customer-btn').count()) === 1 &&
        (await page.locator('.quick-customer-btn').innerText()).includes('新增大客户'),
      '客户信息区有客户下拉与「新增大客户」按钮'
    )

    // 8.2 空表单校验
    await page.locator('.summary-save').click()
    await page.waitForTimeout(500)
    const formErrors = await page.locator('.el-form-item__error').allInnerTexts()
    check(
      formErrors.some((t) => t.includes('请填写客户姓名')) && formErrors.some((t) => t.includes('请填写回收商品名称')),
      '空姓名 / 空商品名保存被拦截',
      formErrors.join(' | ')
    )
    check(/\/recycle\/create$/.test(page.url()), '校验失败仍停留建单页')

    // 8.3 从大客户列表选择：自动回填姓名与电话
    const nameInput = page.locator('.customer-name-input input')
    const phoneInput = page.locator('input[placeholder="方便联系 / 打款核对，可空"]')
    await page.locator('.customer-select').click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 8000 })
    const pickedCustText = (await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().innerText()).trim()
    const pickedCustName = pickedCustText.split('·')[0].trim()
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click()
    await page.waitForTimeout(400)
    check(
      (await nameInput.inputValue()).length > 0 && (await nameInput.inputValue()) === pickedCustName,
      '从大客户列表选择后自动带出姓名',
      `${pickedCustText} → ${await nameInput.inputValue()}`
    )

    // 8.4 新增大客户抽屉：校验、建档、保存后自动关联并回填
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
    await page.locator('.qc-name-input input').fill(CUSTOMER_DRAWER)
    await page.locator('.qc-phone-input input').fill('abc')
    await page.locator('.qc-save-btn').click()
    await page.waitForTimeout(500)
    check(
      (await qcDrawer.locator('.el-form-item__error').allInnerTexts())
        .join(' | ')
        .includes('手机号只接受数字、空格、+ 和 -'),
      '新增大客户抽屉：手机号格式校验'
    )
    await page.locator('.qc-phone-input input').fill(DRAWER_PHONE)
    await page.locator('.qc-area-cascader').click()
    const drawerAreaPanel = page.locator('.el-cascader-panel:visible')
    await drawerAreaPanel.locator('.el-cascader-node', { hasText: '浙江省' }).first().click()
    await page.waitForTimeout(250)
    await drawerAreaPanel.locator('.el-cascader-node', { hasText: '杭州市' }).first().click()
    await page.waitForTimeout(250)
    await drawerAreaPanel.locator('.el-cascader-node', { hasText: '西湖区' }).first().click()
    await page.waitForTimeout(350)
    await page.locator('.qc-save-btn').click()
    const quickMsg = await waitSuccess('大客户已创建')
    check(quickMsg.includes('大客户已创建，并已关联到本张回收单'), '新增大客户保存成功提示', quickMsg)
    await page.waitForTimeout(700)
    check((await page.locator('.el-drawer:visible').count()) === 0, '新增大客户保存后抽屉关闭')
    check(
      (await page.locator('.customer-select').innerText()).includes(CUSTOMER_DRAWER) &&
        (await nameInput.inputValue()) === CUSTOMER_DRAWER &&
        (await phoneInput.inputValue()) === DRAWER_PHONE,
      '新增大客户后自动关联并回填姓名与电话'
    )
    const drawerCustomer = (await api(`/customer/options?keyword=${encodeURIComponent(CUSTOMER_DRAWER)}`, {}, adminToken))
      ?.data?.find((c) => c.name === CUSTOMER_DRAWER)
    check(
      Boolean(drawerCustomer) && drawerCustomer.phone === DRAWER_PHONE,
      '新增大客户已落库大客户目录',
      JSON.stringify(drawerCustomer || {})
    )
    const drawerDetail = drawerCustomer
      ? (await api(`/customer/${drawerCustomer.id}`, {}, adminToken))?.data
      : null
    check(
      drawerDetail &&
        drawerDetail.province === '浙江省' &&
        drawerDetail.city === '杭州市' &&
        drawerDetail.district === '西湖区',
      '新增大客户所在地按省市区三级联动落库',
      `${drawerDetail?.province || '—'} / ${drawerDetail?.city || '—'} / ${drawerDetail?.district || '—'}`
    )

    async function fillCreateDetails() {
      await page.locator('.item-name-input input').fill(ITEM_NEW)
      await page.locator('.condition-select').click()
      await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 6000 })
      await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: '全新未拆' }).first().click()
      await page.waitForTimeout(200)
      const numbers = page.locator('.create-layout .el-input-number input')
      await numbers.nth(0).fill('3')
      await numbers.nth(0).blur()
      await numbers.nth(1).fill('900')
      await numbers.nth(1).blur()
      await numbers.nth(2).fill('700')
      await numbers.nth(2).blur()
      await page.locator('input[placeholder="如：顺丰速运"]').fill('顺丰速运')
      await page.locator('input[placeholder="客户寄到工作室的运单号，可空"]').fill(TRACKING_NEW)
      await page.locator('textarea').fill(REMARK_NEW)
      await page.locator('.image-uploader input[type=file]').setInputFiles(E2E_IMAGE)
      await page.waitForSelector('.image-uploader .el-image img', { timeout: 8000 })
      await page.waitForTimeout(400)
    }

    await fillCreateDetails()
    const summaryPanel = page.locator('.summary-panel')
    const panelText = (await summaryPanel.innerText()).replace(/\s+/g, ' ')
    check(panelText.includes(CUSTOMER_DRAWER) && panelText.includes(ITEM_NEW), '摘要面板实时显示客户与商品')
    check(panelText.includes('全新未拆') && panelText.includes('3 件'), '摘要面板显示成色与件数', panelText.match(/成色[^件]*件/)?.[0] || '')
    check(panelText.includes('¥900.00') && panelText.includes('¥700.00'), '摘要面板显示期望价与初估报价')
    const uploadedSrc = await page.locator('.image-uploader .el-image img').getAttribute('src')
    check(
      Boolean(uploadedSrc && uploadedSrc.startsWith('/uploads/products/')),
      '建单页上传展示图片并显示预览',
      uploadedSrc || '—'
    )
    check((await page.locator('.summary-thumb').count()) === 1, '摘要面板同步显示展示图片缩略图')
    check((await page.locator('.summary-pay').innerText()).includes('¥700.00'), '摘要底部初估报价大字显示 ¥700.00')

    // 8.5 重置
    await page.locator('.summary-secondary button', { hasText: '重置' }).click()
    await page.waitForTimeout(400)
    check(
      (await nameInput.inputValue()) === '' &&
        (await phoneInput.inputValue()) === '' &&
        !(await page.locator('.customer-select').innerText()).includes(CUSTOMER_DRAWER) &&
        (await page.locator('.item-name-input input').inputValue()) === '' &&
        (await page.locator('.image-uploader .image-empty').count()) === 1 &&
        (await page.locator('.create-layout .el-input-number input').nth(0).inputValue()) === '1',
      '重置清空表单（客户 / 商品 / 件数恢复 1）'
    )
    check((await page.locator('.summary-pay').innerText()).includes('待定'), '重置后初估报价显示待定')
    check((await page.locator('.el-message--info').last().innerText()).includes('已重置表单'), '重置给出提示')

    // 8.6 重新从下拉选择新建的大客户并填写明细保存
    await page.locator('.customer-select').click()
    await page.locator('.customer-select input').fill(CUSTOMER_DRAWER)
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 8000 })
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item', { hasText: CUSTOMER_DRAWER }).first().click()
    await page.waitForTimeout(400)
    check(
      (await nameInput.inputValue()) === CUSTOMER_DRAWER && (await phoneInput.inputValue()) === DRAWER_PHONE,
      '重置后可重新从大客户下拉选择并回填'
    )
    await fillCreateDetails()
    await page.locator('.summary-save').click()
    await page.waitForURL(/\/recycle\/list$/, { timeout: 10000 })
    const createMsg = await waitSuccess('新增回收单成功')
    check(createMsg.includes('新增回收单成功'), '保存成功提示并跳回列表', createMsg)
    await page.waitForTimeout(900)

    const createdPage = await api(`/recycle/page?keyword=${encodeURIComponent(CUSTOMER_DRAWER)}&page=1&size=10`, {}, adminToken)
    const created = createdPage?.data?.records?.[0]
    check(Boolean(created), '新增回收单已落库', created?.recycleNo || '')
    if (created) {
      const createdDetail = (await api(`/recycle/${created.id}`, {}, adminToken))?.data
      check(
        createdDetail?.customerPhone === DRAWER_PHONE &&
          Boolean(createdDetail?.imageUrl && createdDetail.imageUrl.startsWith('/uploads/products/')),
        '详情接口返回完整客户电话与展示图片',
        createdDetail?.customerPhone || '—'
      )
      check(/^RC\d{12}$/.test(created.recycleNo), '回收单号自动生成 RC+日期+4位', created.recycleNo)
      check(
        created.customerId === drawerCustomer?.id &&
          created.customerName === CUSTOMER_DRAWER &&
          !('customerPhone' in created) &&
          created.customerPhoneMasked === '138****8000' &&
          Boolean(created.imageUrl && created.imageUrl.startsWith('/uploads/products/')) &&
          created.itemCondition === 'MISB' &&
          created.quantity === 3 &&
          Number(created.expectedAmount) === 900 &&
          Number(created.offerAmount) === 700 &&
          created.expressCompany === '顺丰速运' &&
          created.trackingNo === TRACKING_NEW &&
          created.remark === REMARK_NEW,
        '落库字段与表单一致（关联客户 / 打码电话 / 展示图片 / 商品明细）',
        `${created.itemConditionText} × ${created.quantity}`
      )
      check(created.status === 'P' && created.statusText === '待收货', '新单初始状态为待收货')
      check(Boolean(created.operator), '建单人取自当前登录用户', created.operator)
    }
    const createdId = created?.id

    /* ---------- 9. 编辑回收单 ---------- */
    if (createdId) {
      await keywordInput.fill(CUSTOMER_DRAWER)
      await clickSearch()
      await page.waitForTimeout(800)
      const newRow = rowOf(ITEM_NEW)
      check((await newRow.locator('.thumb').count()) === 1, '新单在列表显示展示图片')
      const newMasked = (await newRow.locator('.phone-text').innerText()).trim()
      check(newMasked === '138****8000', '新单客户手机号列表打码', newMasked)
      await newRow.locator('.op-icon.phone-eye').click()
      await page.waitForTimeout(600)
      check(
        (await newRow.locator('.phone-text').innerText()).trim() === DRAWER_PHONE,
        '新单点操作栏小眼睛查看完整手机号'
      )
      await newRow.locator('.op-icon.phone-eye').click()
      await page.waitForTimeout(300)
      await newRow.locator('[aria-label="编辑回收单"]').click()
      await page.waitForURL(new RegExp(`/recycle/create\\?id=${createdId}$`), { timeout: 8000 })
      await page.waitForTimeout(1000)
      check((await page.locator('.page-title').innerText()).includes('编辑回收单'), '列表编辑按钮进入编辑页（带 ?id=）')
      const noInput = page.locator('.recycle-no-input input')
      check((await noInput.isDisabled()) && (await noInput.inputValue()) === created.recycleNo, '编辑页回收单号回填且不可修改')
      check((await nameInput.inputValue()) === CUSTOMER_DRAWER, '编辑页回填客户姓名')
      check((await page.locator('.item-name-input input').inputValue()) === ITEM_NEW, '编辑页回填商品名称')
      check((await page.locator('.condition-select').innerText()).includes('全新未拆'), '编辑页回填成色')
      const editImgSrc = await page.locator('.image-uploader .el-image img').getAttribute('src')
      check(
        Boolean(editImgSrc && editImgSrc.startsWith('/uploads/products/')),
        '编辑页回填展示图片预览',
        editImgSrc || '—'
      )

      const offerInput = page.locator('.create-layout .el-input-number input').nth(2)
      await offerInput.fill('750')
      await offerInput.blur()
      await page.locator('textarea').fill(`${REMARK_NEW}-已改`)
      await page.locator('.summary-save').click()
      await page.waitForURL(/\/recycle\/list$/, { timeout: 10000 })
      const editMsg = await waitSuccess('回收单已保存')
      check(editMsg.includes('回收单已保存'), '编辑保存成功提示', editMsg)

      const edited = (await api(`/recycle/${createdId}`, {}, adminToken))?.data
      check(
        edited &&
          Number(edited.offerAmount) === 750 &&
          edited.remark === `${REMARK_NEW}-已改` &&
          edited.recycleNo === created.recycleNo &&
          Boolean(edited.imageUrl && edited.imageUrl.startsWith('/uploads/products/')) &&
          edited.status === 'P',
        '编辑后初估报价与备注更新，单号、展示图片与状态不变'
      )
    }

    // 非「待收货」单据进入编辑：提示不可编辑
    await page.goto(`${BASE}/recycle/create?id=${id2}`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(1000)
    const resultTitle = (await page.locator('.el-result').innerText()).replace(/\s+/g, ' ')
    check(resultTitle.includes('当前回收单不可编辑') && resultTitle.includes('已收购'), '非待收货单据进入编辑页提示不可编辑')
    await page.locator('.el-result button', { hasText: '返回回收列表' }).click()
    await page.waitForURL(/\/recycle\/list$/, { timeout: 8000 })
    check(true, '不可编辑提示页可返回列表')

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | '))

    /* ---------- 10. 权限：财务专员（无写权限） ---------- */
    const page2 = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
    const page2Errors = []
    page2.on('pageerror', (e) => page2Errors.push(e.message))
    let financePassword = null
    for (const pw of ['admin123', 'admin123', process.env.E2E_PASSWORD].filter(Boolean)) {
      const probe = await api('/auth/login', { method: 'POST', body: JSON.stringify({ username: 'xiaolina', password: pw }) })
      if (probe?.data?.token) {
        financePassword = pw
        break
      }
    }
    if (!financePassword) {
      check(false, '财务专员 xiaolina 登录失败，跳过权限用例')
    } else {
      const finance = await loginApi('xiaolina', [financePassword])
      const financeToken = finance.token
      await page2.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
      await page2.fill('input[placeholder="登录账号"]', 'xiaolina')
      await page2.fill('input[placeholder="登录密码"]', financePassword)
      await page2.click('button.submit-btn')
      await page2.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 15000 })
      await page2.waitForTimeout(800)

      const financeMenu = page2.locator('.sidebar-menu .el-sub-menu', { hasText: '回收系统' }).first()
      check((await financeMenu.count()) === 1, '财务专员也能看到「回收系统」目录')
      await financeMenu.locator('.el-sub-menu__title').click()
      await page2.waitForTimeout(400)
      const financeItems = (await financeMenu.locator('.el-menu-item').allInnerTexts()).map((t) => t.trim())
      check(
        financeItems.some((t) => t.includes('二手商品回收')) && !financeItems.some((t) => t.includes('新增回收单')),
        '财务专员菜单有「二手商品回收」、无「新增回收单」',
        financeItems.join(' | ')
      )

      await financeMenu.locator('.el-menu-item', { hasText: '二手商品回收' }).click()
      await page2.waitForURL(/\/recycle\/list$/, { timeout: 8000 })
      await page2.waitForTimeout(1200)
      const financeRows = await page2.locator('.recycle-table .el-table__row').count()
      check(financeRows > 0, '财务专员可查看回收列表', `${financeRows} 行`)
      check((await page2.locator('.head-actions button', { hasText: '新增回收单' }).count()) === 0, '无写权限时不显示「新增回收单」按钮')
      const financeOps = page2.locator('.recycle-table .op-bar')
      check(
        (await financeOps.locator('[aria-label="编辑回收单"]').count()) === 0 &&
          (await financeOps.locator('[aria-label="确认收货"]').count()) === 0 &&
          (await financeOps.locator('[aria-label="验货处理"]').count()) === 0 &&
          (await financeOps.locator('[aria-label="取消回收单"]').count()) === 0 &&
          (await financeOps.locator('[aria-label="删除回收单"]').count()) === 0,
        '无写权限时列表不显示任何写操作按钮'
      )
      check((await financeOps.locator('[aria-label="查看详情"]').count()) === financeRows, '无写权限时每行只保留查看详情')

      await page2.goto(`${BASE}/recycle/create`, { waitUntil: 'networkidle' })
      await page2.waitForTimeout(900)
      check(/\/recycle\/list$/.test(page2.url()), '财务专员直连 /recycle/create 被守卫送回列表', page2.url())

      const forbid = await api(
        '/recycle',
        { method: 'POST', body: JSON.stringify({ customerName: '越权', itemName: '越权单', quantity: 1 }) },
        financeToken
      )
      check(forbid?.code === 403, '无写权限调用新增回收单接口返回 403', `${forbid?.code} ${forbid?.message || ''}`)
      check(page2Errors.length === 0, '权限页无运行时报错', page2Errors.join(' | '))
    }
  } finally {
    await browser.close()
  }

  console.log('')
  if (failed) {
    console.error(`✗ 回收系统 E2E 失败：${failed} 项不通过`)
    process.exit(1)
  }
  console.log('✓ 回收系统 E2E 全部通过')
})().catch((e) => {
  console.error('✗ E2E 异常终止：', e)
  process.exit(1)
})
