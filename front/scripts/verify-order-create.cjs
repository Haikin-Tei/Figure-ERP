/**
 * 独立「创建常规销售订单」页面（订单管理 → 创建常规销售订单）E2E 回归。
 *
 * 覆盖：
 *  1. 菜单入口 & 路由：订单管理下有「创建常规销售订单」，点击进入 /order/create
 *  2. 默认值：渠道拼多多、下单时间为当前时间、发货地址默认上海库并显示仓库地址、预置一行商品明细
 *  3. 校验：空明细点保存提示至少一款商品
 *  4. 关联大客户：选中带出姓名电话，清空后可改手填
 *  5. 省市区三级联动 + 门牌号、商品下拉（输入筛选 / 自动回填名称 SKU）、多行明细、运费 / 优惠
 *  6. 右侧摘要实时联动（客户 / 渠道 / 发货 / 收货 / 款数件数 / 商品金额 / 实付）
 *  7. 保存：跳回所有订单列表，落库字段与金额全部正确，详情明细 2 行
 *  8. 重置：清空手填内容，恢复渠道 / 上海库 / 单行明细
 *  9. 返回列表按钮；「所有订单」页原新增弹窗仍在（本次不改它）
 * 10. 页面无运行时报错
 *
 * 测试订单用时间戳命名，结束时通过接口删除（外部再物理清理）。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const CUSTOMER = `E2E独立页-${STAMP}`
const DETAIL = `科技园南路 ${String(STAMP).slice(-4)} 号 3 栋 501`
const PRODUCT2 = `E2E手办B-${STAMP}`
const REMARK = `独立页E2E备注-${STAMP}`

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

const money = (n) => `¥${Number(n).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

;(async () => {
  const login = await apiLogin()
  token = login.token
  console.log(`✓ 接口登录成功（密码 ${login.password}）\n`)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1680, height: 1000 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  /** 省市区联动框：输入关键字选中对应项 */
  async function pickArea(keyword, expectText) {
    await page.locator('.address-area').click()
    await page.waitForSelector('.el-cascader__dropdown:visible', { timeout: 8000 })
    await page.locator('.address-area input').fill(keyword)
    await page.waitForSelector('.el-cascader__suggestion-item', { timeout: 8000 })
    const items = page.locator('.el-cascader__suggestion-item')
    const texts = await items.allInnerTexts()
    const index = texts.findIndex((t) => t.replace(/\s+/g, ' ').includes(expectText))
    if (index < 0) throw new Error(`联动下拉里没找到「${expectText}」，实际有：${texts.join(' | ')}`)
    await items.nth(index).click()
    await page.waitForTimeout(300)
  }

  try {
    /* ---------- 1. 登录并检查菜单入口 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', login.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(600)

    const orderMenu = page.locator('.sidebar-menu .el-sub-menu', { hasText: '订单管理' }).first()
    await orderMenu.locator('.el-sub-menu__title').click()
    await page.waitForTimeout(500)
    const createEntry = orderMenu.locator('.el-menu-item', { hasText: '创建常规销售订单' })
    check((await createEntry.count()) === 1 && (await createEntry.first().isVisible()), '订单管理菜单下出现「创建常规销售订单」入口')
    await createEntry.first().click()
    await page.waitForURL(/\/order\/create$/, { timeout: 8000 })
    check(true, '点击菜单进入独立创建常规销售订单页', page.url())
    await page.waitForTimeout(1200)

    /* ---------- 2. 默认值 ---------- */
    check((await page.locator('.page-title').innerText()).trim().includes('创建常规销售订单'), '页面标题为创建常规销售订单')
    check((await page.locator('.summary-panel').count()) === 1, '右侧有订单摘要面板')
    const channelText = (await page.locator('.channel-select').innerText()).trim()
    check(channelText.includes('拼多多'), '销售渠道默认拼多多', channelText)
    const orderTime = await page.locator('.el-date-editor input').first().inputValue()
    check(/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(orderTime), '下单时间默认当前时间', orderTime)
    const whText = (await page.locator('.warehouse-select').innerText()).trim()
    check(whText.includes('上海库'), '发货地址默认选中上海库', whText)
    const whAddr = await page.locator('.warehouse-addr').innerText().catch(() => '')
    check(whAddr.includes('浦东新区'), '发货地址旁显示仓库地址', whAddr)
    const defaultRows = await page.locator('.items-table .el-table__row').count()
    check(defaultRows === 1, '默认预置一行商品明细', `${defaultRows} 行`)

    /* ---------- 3. 空明细校验 ---------- */
    await page.locator('.summary-save').click()
    const warn = page.locator('.el-message--warning')
    await warn.first().waitFor({ timeout: 6000 })
    check((await warn.first().innerText()).includes('请至少添加一款商品'), '空明细保存被拦截', (await warn.first().innerText()).trim())
    check(/\/order\/create$/.test(page.url()), '校验失败仍停留在录入页')

    /* ---------- 4. 关联大客户（选一下验证带出，再清空） ---------- */
    await page.waitForTimeout(500)
    await page.locator('.customer-select').click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
    const custPicked = (await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().innerText()).trim()
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().click()
    await page.waitForTimeout(300)
    const nameAfterPick = await page.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').inputValue()
    check(nameAfterPick.length > 0, '选中关联大客户自动带出客户名称', `${custPicked} → ${nameAfterPick}`)
    await page.locator('.customer-select').hover()
    await page.locator('.customer-select .el-select__clear').click()
    await page.waitForTimeout(300)
    check(
      (await page.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').inputValue()) === nameAfterPick,
      '清空关联大客户时不动已填姓名（可继续改为散客）'
    )

    /* ---------- 5. 填写订单 ---------- */
    await page.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').fill(CUSTOMER)
    await page.locator('input[placeholder="方便客服联系，可空"]').fill('13800001111')
    await pickArea('南山区', '广东省 / 深圳市 / 南山区')
    await page.locator('.address-detail input').fill(DETAIL)
    await page.waitForTimeout(300)
    const preview = (await page.locator('.address-preview').innerText()).replace(/\s+/g, ' ')
    check(preview.includes(`广东省 深圳市 南山区 ${DETAIL}`), '收货地址预览实时拼接', preview)

    // 第 1 行：下拉选商品（输入筛选 + 自动回填名称 / SKU）
    const row1 = page.locator('.items-table .el-table__row').nth(0)
    const productSelect = row1.locator('.el-select').first()
    await productSelect.click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item:visible', { timeout: 8000 })
    const allOpts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').allInnerTexts()
    check(allOpts.length >= 2, '商品下拉展开即有选项', `${allOpts.length} 项`)
    await productSelect.locator('input').first().fill('波奇')
    await page.waitForTimeout(500)
    const filtered = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').allInnerTexts()
    check(filtered.length >= 1 && filtered.every((t) => t.includes('波奇')), '商品下拉支持输入筛选', filtered.join(' | '))
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().click()
    await page.waitForTimeout(300)
    const pickedName = await row1.locator('input[placeholder="未建档的款直接填名称"]').inputValue()
    check(pickedName.includes('波奇'), '选中商品自动带出名称', pickedName)
    // 单价 399 / 件数 1
    let nums = row1.locator('.el-input-number input')
    await nums.nth(0).fill('399')
    await nums.nth(1).fill('1')
    await nums.nth(1).blur()

    // 第 2 行：添加一行，手填未建档商品 单价 100 × 2
    await page.locator('.items-head button', { hasText: '添加一行' }).click()
    await page.waitForTimeout(300)
    const row2 = page.locator('.items-table .el-table__row').nth(1)
    await row2.locator('input[placeholder="未建档的款直接填名称"]').fill(PRODUCT2)
    nums = row2.locator('.el-input-number input')
    await nums.nth(0).fill('100')
    await nums.nth(1).fill('2')
    await nums.nth(1).blur()

    // 运费 10 / 优惠 20
    const sumNums = page.locator('.items-summary .el-input-number input')
    await sumNums.nth(0).fill('10')
    await sumNums.nth(1).fill('20')
    await sumNums.nth(1).blur()
    await page.waitForTimeout(400)

    /* ---------- 6. 右侧摘要联动 ---------- */
    const summaryText = (await page.locator('.summary-panel').innerText()).replace(/\s+/g, ' ')
    check(summaryText.includes(CUSTOMER), '摘要显示客户名称')
    check(summaryText.includes('拼多多'), '摘要显示销售渠道中文名')
    check(summaryText.includes('上海库'), '摘要显示发货仓库')
    check(summaryText.includes(`广东省 深圳市 南山区 ${DETAIL}`), '摘要显示收货地址预览')
    check(summaryText.includes('2 款 · 3 件'), '摘要统计款数与件数', '2 款 · 3 件')
    check(summaryText.includes(money(599)), '摘要商品金额 = 599.00')
    check(summaryText.includes(money(589)), '摘要实付 = 599 + 10 − 20 = 589.00')
    await page.screenshot({ path: 'scripts/_shot-order-create.png', fullPage: true })

    await page.locator('.remark-item textarea').fill(REMARK)

    /* ---------- 7. 保存并跳回列表 ---------- */
    await page.locator('.summary-save').click()
    await page.waitForURL(/\/order\/list$/, { timeout: 12000 })
    const success = page.locator('.el-message--success')
    await success.first().waitFor({ timeout: 8000 })
    check((await success.first().innerText()).includes('创建常规销售订单成功'), '保存成功提示并跳回所有订单列表', page.url())
    await page.waitForSelector('.order-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(800)

    const pageData = await api('/orders/page?page=1&size=20&keyword=' + encodeURIComponent(CUSTOMER))
    const created = (pageData?.data?.records || []).find((r) => r.customerName === CUSTOMER)
    check(!!created, '新订单已落库', created ? `#${created.id}` : '列表里找不到')
    if (created) {
      createdId = created.id
      check(created.channel === 'PDD' && created.channelText === '拼多多', '渠道落库 PDD / 拼多多', `${created.channel} / ${created.channelText}`)
      check(created.customerId == null, '清空关联大客户后以散客下单', String(created.customerId))
      check(!('customerPhone' in created) && created.customerPhoneMasked === '138****1111', '列表接口不下发明文电话、只给掩码', String(created.customerPhoneMasked))
      check(created.province === '广东省' && created.city === '深圳市' && created.district === '南山区', '省市区三段落库正确', `${created.province} / ${created.city} / ${created.district}`)
      check(created.addressDetail === DETAIL, '门牌号落库正确', created.addressDetail)
      check(created.receiverAddress === `广东省 深圳市 南山区 ${DETAIL}`, '完整地址由后端拼好', created.receiverAddress)
      check(created.warehouseId === 1 && created.warehouseName === '上海库', '发货地址落库为上海库', `${created.warehouseId} / ${created.warehouseName}`)
      check(created.status === 'P' && created.statusText === '待发货', '新单状态为待发货', `${created.status} / ${created.statusText}`)
      check(created.itemCount === 2 && created.totalQuantity === 3, '明细 2 行 / 共 3 件', `${created.itemCount} 行 / ${created.totalQuantity} 件`)
      check(created.itemAmount === 599 && created.freightAmount === 10 && created.discountAmount === 20 && created.payAmount === 589, '金额由后端按明细重算', `${created.itemAmount} + ${created.freightAmount} − ${created.discountAmount} = ${created.payAmount}`)
      check((created.remark || '').includes(REMARK), '备注落库正确')
      check((created.orderNo || '').startsWith('SO'), '未填订单号时自动生成', created.orderNo)

      const detail = await api(`/orders/${created.id}`)
      const items = detail?.data?.items || []
      const itemA = items.find((i) => i.productName.includes('波奇'))
      const itemB = items.find((i) => i.productName === PRODUCT2)
      check(detail?.data?.customerPhone === '13800001111', '客户电话落库正确（详情返回完整号码）', detail?.data?.customerPhone)
      check(Number(itemA?.retailPrice) === 399 && itemA?.belowRetail === false, '第 1 行快照建议零售价且按零售价成交不触发审批', itemA ? `${itemA.retailPrice} / ${itemA.belowRetail}` : '缺')
      check(items.length === 2, '详情接口返回 2 行明细', `${items.length} 行`)
      check(!!itemA && itemA.unitPrice === 399 && itemA.quantity === 1 && itemA.amount === 399, '第 1 行商品 / 单价 / 件数 / 小计正确', itemA ? `${itemA.productName} × ${itemA.quantity} = ${itemA.amount}` : '缺')
      check(!!itemA && !!itemA.productId && !!itemA.productCode, '第 1 行保留关联商品与 SKU', itemA ? `productId=${itemA.productId} sku=${itemA.productCode}` : '')
      check(!!itemB && itemB.unitPrice === 100 && itemB.quantity === 2 && itemB.amount === 200, '第 2 行未建档商品明细正确', itemB ? `${itemB.productName} × ${itemB.quantity} = ${itemB.amount}` : '缺')

      const listRow = page.locator('.order-table .el-table__row', { hasText: CUSTOMER }).first()
      check((await listRow.count()) === 1, '所有订单列表出现新订单行')
      const listRowText = (await listRow.innerText()).replace(/\s+/g, ' ')
      check(listRowText.includes(money(589)), '列表显示实付 589.00', listRowText.slice(0, 120))
    }

    /* ---------- 8. 重置 ---------- */
    await page.goto(`${BASE}/order/create`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.channel-select', { timeout: 10000 })
    await page.waitForTimeout(1200)
    await page.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').fill('重置测试客户')
    await page.locator('.address-detail input').fill('测试门牌 99 号')
    await page.locator('.items-table .el-input-number input').nth(0).fill('66')
    const sumNums2 = page.locator('.items-summary .el-input-number input')
    await sumNums2.nth(0).fill('88')
    await page.locator('.remark-item textarea').fill('重置备注')
    await page.locator('.summary-secondary button', { hasText: '重置' }).click()
    await page.waitForTimeout(600)
    check((await page.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').inputValue()) === '', '重置清空客户名称')
    check((await page.locator('.address-detail input').inputValue()) === '', '重置清空门牌号')
    check((await page.locator('.remark-item textarea').inputValue()) === '', '重置清空备注')
    check(Number(await page.locator('.items-summary .el-input-number input').nth(0).inputValue()) === 0, '重置清零运费')
    const resetWh = (await page.locator('.warehouse-select').innerText()).trim()
    check(resetWh.includes('上海库'), '重置后发货地址仍为上海库', resetWh)
    const resetChannel = (await page.locator('.channel-select').innerText()).trim()
    check(resetChannel.includes('拼多多'), '重置后渠道恢复拼多多', resetChannel)
    check((await page.locator('.items-table .el-table__row').count()) === 1, '重置后明细仍保留一行')
    check((await page.locator('.items-table input[placeholder="未建档的款直接填名称"]').first().inputValue()) === '', '重置后明细商品名称为空')

    /* ---------- 9. 返回列表 & 原弹窗仍在 ---------- */
    await page.locator('.summary-secondary button', { hasText: '返回列表' }).click()
    await page.waitForURL(/\/order\/list$/, { timeout: 10000 })
    await page.waitForSelector('.order-table .el-table__row', { timeout: 12000 })
    check(true, '返回列表按钮回到所有订单')
    await page.locator('.head-actions button', { hasText: '新增订单' }).click()
    const dialog = page.locator('.el-dialog:visible')
    await dialog.waitFor({ timeout: 8000 })
    check((await dialog.locator('.el-dialog__title').innerText()).includes('新增订单'), '所有订单页原有新增弹窗仍保留未改')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(400)

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | ').slice(0, 200))
  } finally {
    await browser.close()
    if (createdId) {
      await api(`/orders/${createdId}`, { method: 'DELETE' })
      console.log(`\n（已通过接口删除测试订单 #${createdId}）`)
    }
  }

  if (failed > 0) {
    console.error(`\n共 ${failed} 项失败`)
    process.exit(1)
  }
  console.log('\n全部通过')
})().catch((e) => {
  console.error(e)
  process.exit(1)
})
