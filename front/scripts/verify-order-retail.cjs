/**
 * 订单「建议零售价带价 + 改价 + 同商品多行 + 低价审批」E2E 回归。
 *
 * 覆盖：
 *  1. 商品维护：列表展示建议零售价列，录单下拉带出单价
 *  2. 所有订单 → 新增订单弹窗：选商品自动带出建议零售价作为单价；可改价；
 *     同一商品可选两次（一单两行不同价格）；低于零售价出现提示
 *  3. 保存低价单 → 状态「待审批」（W）：列表标记 / KPI 待审批 / 无编辑按钮 / 有审批通过、驳回按钮
 *  4. 审批通过 →「待发货」（P），记录审批人 / 时间 / 意见；列表恢复编辑按钮
 *  5. 审批驳回 → 必填原因 →「已驳回」（R）；详情抽屉展示零售价与审批信息
 *  6. 独立录单页：选商品带价、按零售价成交直接生成「待发货」，不触发审批
 *  7. 1440 / 1280 列表无横向滚动、页面无运行时报错
 *
 * 测试订单用时间戳命名，结束时通过接口删除（外部再做物理清理）。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const LOW_CUSTOMER = `E2E低价-${STAMP}`
const REJECT_CUSTOMER = `E2E驳回-${STAMP}`
const NORMAL_CUSTOMER = `E2E正价-${STAMP}`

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
const createdIds = {}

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

function nowString() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

;(async () => {
  const login = await apiLogin()
  token = login.token
  console.log(`✓ 接口登录成功\n`)

  // 商品档案：取「波奇」商品及其建议零售价
  const prodData = await api('/product/page?page=1&size=50&status=1')
  const product = (prodData?.data?.records || []).find((p) => p.name.includes('波奇'))
  if (!product || !product.retailPrice) {
    throw new Error('商品档案缺少「波奇」商品或建议零售价未设置，请先回填 figure_product.retail_price')
  }
  const RETAIL = Number(product.retailPrice)
  const PRICE_A = RETAIL - 40
  const PRICE_B = RETAIL - 100
  console.log(`✓ 商品「${product.name}」建议零售价 ¥${RETAIL}（测试改价 ${PRICE_A} / ${PRICE_B}）`)

  const beforeSummary = (await api('/orders/summary'))?.data || {}
  const beforePendingApproval = Number(beforeSummary.pendingApproval || 0)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1440, height: 950 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const rowOf = (customer) => page.locator('.order-table .el-table__row', { hasText: customer }).first()

  try {
    /* ==================== 1. 登录 + 商品列表零售价 ==================== */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', login.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(500)

    await page.goto(`${BASE}/product/list`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.el-table__row', { timeout: 12000 })
    await page.waitForTimeout(700)
    const prodHead = (await page.locator('.el-table__header th .cell').allInnerTexts()).join(' | ')
    check(prodHead.includes('建议零售价'), '商品列表出现「建议零售价」列', prodHead.slice(0, 120))
    const prodRow = page.locator('.el-table__row', { hasText: product.name }).first()
    const prodRowText = (await prodRow.innerText()).replace(/\s+/g, ' ')
    check(prodRowText.includes(`¥${RETAIL.toFixed(2)}`), '商品行显示建议零售价', prodRowText.slice(0, 140))
    await page.screenshot({ path: '/tmp/product-list-retail-1440.png' })

    // 新增商品弹窗有「建议零售价」录入项
    await page.locator('button', { hasText: '新增商品' }).click()
    const prodDialog = page.locator('.el-dialog:visible')
    await prodDialog.waitFor({ timeout: 8000 })
    check((await prodDialog.locator('.el-form-item', { hasText: '建议零售价' }).count()) === 1, '新增商品弹窗有「建议零售价」录入项')
    await page.screenshot({ path: '/tmp/product-dialog-retail-1440.png' })
    await prodDialog.locator('.el-dialog__headerbtn').click()
    await page.waitForTimeout(400)

    /* ==================== 2. 所有订单 → 新增订单弹窗 ==================== */
    await page.goto(`${BASE}/order/list`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.order-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(700)

    const kpiText = async () => (await page.locator('.kpi').filter({ hasText: '待审批' }).first().innerText()).replace(/\s+/g, ' ')
    check((await kpiText()).includes(`${beforePendingApproval}`), 'KPI 新增「待审批」指标', await kpiText())

    await page.locator('.head-actions button', { hasText: '新增订单' }).click()
    const dialog = page.locator('.el-dialog:visible')
    await dialog.waitFor({ timeout: 8000 })
    await page.waitForTimeout(700)

    const pickProduct = async (row, keyword) => {
      const select = row.locator('.el-select').first()
      await select.click()
      await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
      await select.locator('input').first().fill(keyword)
      await page.waitForTimeout(400)
      await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().click()
      await page.waitForTimeout(350)
    }

    // 第 1 行：选波奇 → 单价自动带出零售价
    const row1 = dialog.locator('.items-table .el-table__row').nth(0)
    await pickProduct(row1, '波奇')
    const row1Name = await row1.locator('input[placeholder="未建档的款直接填名称"]').inputValue()
    check(row1Name.includes('波奇'), '选中商品带出商品名称', row1Name)
    let nums = row1.locator('.el-input-number input')
    const autoPrice = Number(await nums.nth(0).inputValue())
    check(autoPrice === RETAIL, '选中商品自动带出建议零售价作为单价', String(autoPrice))
    let refText = (await row1.locator('.retail-ref').innerText()).replace(/\s+/g, ' ')
    check(refText.includes(`零售价 ¥${RETAIL.toFixed(2)}`) && !refText.includes('低于零售价'), '单价下方显示建议零售价、未改价时不告警', refText)

    // 改为低于零售价 → 出现「低于零售价」+ 审批提示
    await nums.nth(0).fill(String(PRICE_A))
    await nums.nth(0).blur()
    await page.waitForTimeout(300)
    refText = (await row1.locator('.retail-ref').innerText()).replace(/\s+/g, ' ')
    check(refText.includes('低于零售价'), '改价低于零售价时单价下方提示「低于零售价」', refText)
    check((await dialog.locator('.approval-hint').count()) === 1, '出现「保存后进入待审批」提示条')
    check(
      (await dialog.locator('.approval-hint').innerText()).includes('待审批'),
      '提示条说明低价单需审批',
      (await dialog.locator('.approval-hint').innerText()).trim()
    )

    // 第 2 行：同一商品再选一次，另一个价格
    await dialog.locator('.items-head button', { hasText: '添加一行' }).click()
    await page.waitForTimeout(300)
    const row2 = dialog.locator('.items-table .el-table__row').nth(1)
    await pickProduct(row2, '波奇')
    check(
      (await dialog.locator('.items-table .el-table__row').count()) === 2,
      '同一商品可重复选择多行（不去重）',
      `${await dialog.locator('.items-table .el-table__row').count()} 行`
    )
    const row2Name = await row2.locator('input[placeholder="未建档的款直接填名称"]').inputValue()
    check(row2Name.includes('波奇'), '第二行再次选中同一商品带出名称', row2Name)
    nums = row2.locator('.el-input-number input')
    check(Number(await nums.nth(0).inputValue()) === RETAIL, '第二行同样自动带出零售价', await nums.nth(0).inputValue())
    await nums.nth(0).fill(String(PRICE_B))
    await nums.nth(0).blur()
    await page.waitForTimeout(300)
    const row2Ref = (await row2.locator('.retail-ref').innerText()).replace(/\s+/g, ' ')
    check(row2Ref.includes('低于零售价'), '第二行改价后也提示低于零售价', row2Ref)

    await dialog.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').fill(LOW_CUSTOMER)
    await page.waitForTimeout(400)
    await page.screenshot({ path: '/tmp/order-dialog-retail-1440.png' })

    /* ==================== 3. 保存低价单 → 待审批 ==================== */
    await dialog.locator('.el-dialog__footer button', { hasText: '保存' }).click()
    await page.waitForSelector('.el-message--success', { timeout: 10000 })
    const saveMsg = (await page.locator('.el-message--success').first().innerText()).trim()
    check(saveMsg.includes('待审批'), '保存成功提示订单已提交审批', saveMsg)
    await page.waitForTimeout(1000)

    const lowPage = await api('/orders/page?page=1&size=20&keyword=' + encodeURIComponent(LOW_CUSTOMER))
    const lowOrder = (lowPage?.data?.records || []).find((r) => r.customerName === LOW_CUSTOMER)
    check(!!lowOrder, '低价单已落库', lowOrder ? `#${lowOrder.id}` : '找不到')
    if (lowOrder) {
      createdIds.low = lowOrder.id
      check(lowOrder.status === 'W' && lowOrder.statusText === '待审批', '低价单状态为待审批（W）', `${lowOrder.status} / ${lowOrder.statusText}`)
      check(lowOrder.belowRetail === true, '列表标记 belowRetail=true')
      check(lowOrder.canApprove === true, '主管账号可审批（canApprove=true）')
      check(lowOrder.canEdit === false, '待审批单不可编辑（canEdit=false）')
      check(lowOrder.canCancel === true && lowOrder.canDelete === true, '待审批单可取消、可删除')
      check(lowOrder.itemCount === 2 && lowOrder.totalQuantity === 2, '同一商品两行均落库', `${lowOrder.itemCount} 行 / ${lowOrder.totalQuantity} 件`)
      check(lowOrder.itemAmount === PRICE_A + PRICE_B && lowOrder.payAmount === PRICE_A + PRICE_B, '两行不同价格金额正确', `${lowOrder.itemAmount} / ${lowOrder.payAmount}`)

      const lowDetail = await api(`/orders/${lowOrder.id}`)
      const items = lowDetail?.data?.items || []
      check(items.length === 2, '详情返回 2 行同商品明细', `${items.length} 行`)
      const amounts = items.map((i) => i.unitPrice).sort((a, b) => a - b)
      check(amounts[0] === PRICE_B && amounts[1] === PRICE_A, '两行单价分别为两个改后价格', amounts.join(' / '))
      check(items.every((i) => i.productId === product.id), '两行都保留同一商品 ID', String(product.id))
      check(items.every((i) => Number(i.retailPrice) === RETAIL && i.belowRetail === true), '明细快照建议零售价且标记低于零售价', items.map((i) => `${i.unitPrice}/${i.retailPrice}/${i.belowRetail}`).join(' , '))
    }

    // 列表行 UI：待审批标签、低于零售价标记、审批按钮、无编辑按钮、KPI +1
    await page.locator('.filter-bar button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const lowRow = rowOf(LOW_CUSTOMER)
    check((await lowRow.count()) === 1, '所有订单列表出现低价新单行')
    const lowRowText = (await lowRow.innerText()).replace(/\s+/g, ' ')
    check(lowRowText.includes('待审批'), '列表状态列显示「待审批」', lowRowText.slice(0, 140))
    check(lowRowText.includes('低于零售价'), '列表金额列标注「低于零售价」')
    check((await lowRow.locator('button[aria-label="审批通过"]').count()) === 1, '操作列出现「审批通过」按钮')
    check((await lowRow.locator('button[aria-label="审批驳回"]').count()) === 1, '操作列出现「审批驳回」按钮')
    check((await lowRow.locator('button[aria-label="编辑订单"]').count()) === 0, '待审批行不显示编辑按钮')
    check((await kpiText()).includes(`${beforePendingApproval + 1}`), 'KPI 待审批数量 +1', await kpiText())
    await page.screenshot({ path: '/tmp/order-list-pending-1440.png' })

    /* ==================== 4. 审批通过 → 待发货 ==================== */
    await lowRow.locator('button[aria-label="审批通过"]').click()
    let box = page.locator('.el-message-box')
    await box.waitFor({ timeout: 6000 })
    check((await box.innerText()).includes('审批通过'), '弹出审批通过确认框')
    await box.locator('input, textarea').first().fill('同意让利')
    await box.locator('.el-message-box__btns .el-button--primary').click()
    await page.waitForTimeout(1000)
    const approveMsg = (await page.locator('.el-message--success').first().innerText().catch(() => '')).trim()
    check(approveMsg.includes('审批通过'), '审批通过成功提示', approveMsg)

    if (lowOrder) {
      const afterApprove = (await api(`/orders/${lowOrder.id}`))?.data || {}
      check(afterApprove.status === 'P' && afterApprove.statusText === '待发货', '审批通过后订单转为待发货（P）', `${afterApprove.status} / ${afterApprove.statusText}`)
      check(afterApprove.approveUserName === '系统管理员', '记录审批人姓名', String(afterApprove.approveUserName))
      check(!!afterApprove.approveTime, '记录审批时间', String(afterApprove.approveTime))
      check(afterApprove.approveRemark === '同意让利', '记录审批意见', String(afterApprove.approveRemark))
      check((afterApprove.remark || '').includes('审批通过：同意让利'), '订单备注追加审批留痕', afterApprove.remark)
      check(afterApprove.canEdit === true && afterApprove.canApprove === false, '通过后恢复可编辑、不再显示审批按钮')
    }
    await page.waitForTimeout(500)
    const approvedRow = rowOf(LOW_CUSTOMER)
    const approvedRowText = (await approvedRow.innerText()).replace(/\s+/g, ' ')
    check(approvedRowText.includes('待发货'), '列表中订单状态更新为待发货')
    check((await approvedRow.locator('button[aria-label="审批通过"]').count()) === 0, '通过后审批按钮消失')
    check((await approvedRow.locator('button[aria-label="编辑订单"]').count()) === 1, '通过后恢复编辑按钮')

    /* ==================== 5. 驳回：必填原因 → 已驳回 ==================== */
    const rejectCreate = await api('/orders', {
      method: 'POST',
      body: JSON.stringify({
        channel: 'PDD',
        orderTime: nowString(),
        customerName: REJECT_CUSTOMER,
        warehouseId: 1,
        items: [{ productId: product.id, productName: product.name, productCode: product.code, unitPrice: PRICE_B, quantity: 1 }]
      })
    })
    check(rejectCreate.code === 200 && !!rejectCreate.data, '接口再造一笔低价单用于驳回测试', `#${rejectCreate.data}`)
    if (rejectCreate.data) createdIds.reject = rejectCreate.data

    await page.locator('.filter-bar button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const rejectRow = rowOf(REJECT_CUSTOMER)
    await rejectRow.waitFor({ timeout: 8000 })
    await rejectRow.locator('button[aria-label="审批驳回"]').click()
    box = page.locator('.el-message-box')
    await box.waitFor({ timeout: 6000 })
    await box.locator('.el-message-box__btns .el-button--primary').click()
    await page.waitForTimeout(400)
    const errMsg = (await box.locator('.el-message-box__errormsg').innerText().catch(() => '')).trim()
    check(errMsg.includes('请填写驳回原因'), '驳回不填原因被拦截', errMsg)
    await box.locator('input, textarea').first().fill('折扣超出权限，请按零售价重录')
    await box.locator('.el-message-box__btns .el-button--primary').click()
    await page.waitForTimeout(1000)
    const rejectMsg = (await page.locator('.el-message--success').first().innerText().catch(() => '')).trim()
    check(rejectMsg.includes('已驳回'), '驳回成功提示', rejectMsg)
    await page.waitForTimeout(400)
    const rejectedRowText = (await rowOf(REJECT_CUSTOMER).innerText()).replace(/\s+/g, ' ')
    check(rejectedRowText.includes('已驳回'), '列表状态显示「已驳回」')

    if (rejectCreate.data) {
      const rejected = (await api(`/orders/${rejectCreate.data}`))?.data || {}
      check(rejected.status === 'R' && rejected.statusText === '已驳回', '驳回后订单状态为已驳回（R）', `${rejected.status} / ${rejected.statusText}`)
      check(rejected.approveRemark === '折扣超出权限，请按零售价重录', '记录驳回原因', String(rejected.approveRemark))
      check((rejected.remark || '').includes('审批驳回：折扣超出权限'), '订单备注追加驳回留痕')
      check(rejected.canApprove === false && rejected.canEdit === false && rejected.canDelete === true, '驳回后不可审批 / 不可编辑 / 可删除')
    }

    /* ==================== 6. 详情抽屉：零售价与审批信息 ==================== */
    await rowOf(REJECT_CUSTOMER).locator('button[aria-label="查看详情"]').click()
    const drawer = page.locator('.el-drawer:visible')
    await drawer.waitFor({ timeout: 8000 })
    await page.waitForTimeout(700)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes('审批人') && drawerText.includes('系统管理员'), '详情抽屉显示审批人')
    check(drawerText.includes('审批意见') && drawerText.includes('折扣超出权限'), '详情抽屉显示审批意见')
    check(drawerText.includes('建议零售价') && drawerText.includes(`¥${RETAIL.toFixed(2)}`), '详情明细显示建议零售价')
    check(drawerText.includes('低于零售价'), '详情明细标注低于零售价')
    await page.screenshot({ path: '/tmp/order-detail-retail-1440.png' })
    await page.keyboard.press('Escape')
    await page.waitForTimeout(500)

    /* ==================== 7. 独立录单页：按零售价成交不触发审批 ==================== */
    await page.goto(`${BASE}/order/create`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.channel-select', { timeout: 10000 })
    await page.waitForTimeout(1200)
    const createRow = page.locator('.items-table .el-table__row').nth(0)
    await pickProduct(createRow, '波奇')
    const createNums = createRow.locator('.el-input-number input')
    check(Number(await createNums.nth(0).inputValue()) === RETAIL, '独立录单页选商品也自动带出零售价', await createNums.nth(0).inputValue())
    check((await page.locator('.approval-hint').count()) === 0, '按零售价成交不出现审批提示')
    await page.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').fill(NORMAL_CUSTOMER)
    await page.waitForTimeout(300)
    await page.locator('.summary-save').click()
    await page.waitForURL(/\/order\/list$/, { timeout: 12000 })
    const normalMsg = (await page.locator('.el-message--success').first().innerText().catch(() => '')).trim()
    check(normalMsg.includes('创建常规销售订单成功'), '正价单保存提示原成功文案不变', normalMsg)
    await page.waitForSelector('.order-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(800)

    const normalPage = await api('/orders/page?page=1&size=20&keyword=' + encodeURIComponent(NORMAL_CUSTOMER))
    const normalOrder = (normalPage?.data?.records || []).find((r) => r.customerName === NORMAL_CUSTOMER)
    check(!!normalOrder, '正价单已落库', normalOrder ? `#${normalOrder.id}` : '找不到')
    if (normalOrder) {
      createdIds.normal = normalOrder.id
      check(normalOrder.status === 'P' && normalOrder.statusText === '待发货', '按零售价成交直接生成待发货（P）', `${normalOrder.status} / ${normalOrder.statusText}`)
      check(normalOrder.belowRetail === false, '正价单 belowRetail=false')
      check(normalOrder.payAmount === RETAIL, '正价单实付等于零售价', String(normalOrder.payAmount))
      const normalDetail = await api(`/orders/${normalOrder.id}`)
      check(Number(normalDetail?.data?.items?.[0]?.retailPrice) === RETAIL, '正价单明细快照建议零售价', String(normalDetail?.data?.items?.[0]?.retailPrice))
    }

    // 待审批单通过后也应恢复 KPI（当前无待审批）
    const afterSummary = (await api('/orders/summary'))?.data || {}
    check(Number(afterSummary.pendingApproval || 0) === beforePendingApproval, '审批 / 驳回后待审批计数回到初始值', String(afterSummary.pendingApproval))

    /* ==================== 8. 布局：1440 / 1280 无横向滚动 ==================== */
    await page.locator('.filter-bar button', { hasText: '重置' }).click()
    await page.waitForTimeout(900)
    for (const w of [1440, 1280]) {
      await page.setViewportSize({ width: w, height: 900 })
      await page.waitForTimeout(600)
      const m = await page.evaluate(() => {
        const wrap = document.querySelector('.order-table .el-scrollbar__wrap')
        return {
          doc: document.documentElement.scrollWidth - window.innerWidth,
          s: wrap ? wrap.scrollWidth : 0,
          c: wrap ? wrap.clientWidth : 0
        }
      })
      check(m.s <= m.c + 1 && m.doc <= 1, `所有订单 ${w} 宽度无横向滚动`, `表格 ${m.s}/${m.c}，页面 +${m.doc}`)
      await page.screenshot({ path: `/tmp/order-list-retail-${w}.png` })
    }

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | ').slice(0, 200))
  } finally {
    await browser.close().catch(() => {})
    for (const [key, id] of Object.entries(createdIds)) {
      if (!id) continue
      const del = await api(`/orders/${id}`, { method: 'DELETE' })
      console.log(`[cleanup] 删除测试订单 ${key} #${id} -> code ${del?.code}`)
    }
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
