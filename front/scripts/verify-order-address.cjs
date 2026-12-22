/**
 * 新增 / 编辑订单「收货地址 = 省市区三级联动 + 门牌号」E2E 回归。
 *
 * 覆盖：
 *  1. 接口口径：三段齐全时后端拼完整地址；直辖市跳过「市辖区」；超长 / 缺上级返回 1003
 *  2. 新增弹窗：联动框能搜到「广东省 / 深圳市 / 南山区」，门牌号单独填，预览地址实时拼接
 *  3. 保存后落库：province / city / district / addressDetail / receiverAddress 都对
 *  4. 详情抽屉显示完整地址
 *  5. 编辑回填：三级与门牌号各自回到原位
 *  6. 老订单（三列为空、只有整串地址）编辑时能从整串反解出三级
 *  7. 页面无运行时报错
 *
 * 测试数据全部用时间戳生成，结束时通过接口删除；老订单只打开编辑弹窗不保存。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const CUSTOMER = `E2E地址-${STAMP}`
const DETAIL = `科技园南路 ${String(STAMP).slice(-4)} 号 3 栋 501`
const PRODUCT = `E2E手办-${STAMP}`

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
let lastOrderId = null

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

/** 一条能通过校验的最小订单（只有必填项） */
function orderPayload(extra) {
  return {
    channel: 'PDD',
    orderTime: new Date().toISOString().slice(0, 19).replace('T', ' '),
    items: [{ productName: PRODUCT, unitPrice: 199, quantity: 1 }],
    ...extra
  }
}

async function deleteOrder(id) {
  if (!id) return
  try {
    await api(`/orders/${id}`, { method: 'DELETE' })
  } catch {
    /* 清理失败不影响结论 */
  }
}

;(async () => {
  const login = await apiLogin()
  token = login.token
  console.log(`✓ 接口登录成功（密码 ${login.password}）\n`)

  /* ---------- 1. 接口口径 ---------- */
  const bad = await api('/orders', {
    method: 'POST',
    body: JSON.stringify(orderPayload({ city: '深圳市', district: '南山区', addressDetail: DETAIL }))
  })
  check(bad.code === 1003, '缺省份时拒绝保存', `${bad.code} ${bad.message}`)

  const noCity = await api('/orders', {
    method: 'POST',
    body: JSON.stringify(
      orderPayload({ province: '广东省', district: '南山区', addressDetail: '科技园南路 1 号' })
    )
  })
  check(noCity.code === 1003, '有区无市时拒绝保存', `${noCity.code} ${noCity.message}`)

  const municipality = await api('/orders', {
    method: 'POST',
    body: JSON.stringify({
      ...orderPayload({}),
      province: '北京市',
      city: '市辖区',
      district: '朝阳区',
      addressDetail: `建国路 ${String(STAMP).slice(-4)} 号`
    })
  })
  const muniId = municipality?.data
  if (muniId) {
    lastOrderId = muniId
    const muni = await api(`/orders/${muniId}`)
    check(
      muni?.data?.receiverAddress === `北京市 朝阳区 建国路 ${String(STAMP).slice(-4)} 号`,
      '直辖市拼接跳过「市辖区」',
      muni?.data?.receiverAddress
    )
    check(
      muni?.data?.city === '市辖区' && muni?.data?.district === '朝阳区',
      '输入框选中的「市辖区」原值照存（回填要用）',
      `${muni?.data?.city} / ${muni?.data?.district}`
    )
    await deleteOrder(muniId)
    lastOrderId = null
  } else {
    check(false, '直辖市订单创建失败', JSON.stringify(municipality))
  }

  const legacy = await api('/orders', {
    method: 'POST',
    body: JSON.stringify(orderPayload({ receiverAddress: `散客自提-${STAMP}` }))
  })
  const legacyId = legacy?.data
  if (legacyId) {
    const detail = await api(`/orders/${legacyId}`)
    check(
      detail?.data?.receiverAddress === `散客自提-${STAMP}` && !detail?.data?.province,
      '只传整串地址时原样保存（兼容接口直传）',
      detail?.data?.receiverAddress
    )
    await deleteOrder(legacyId)
  } else {
    check(false, '整串地址订单创建失败', JSON.stringify(legacy))
  }

  /* ---------- 1.5 发货地址（发货仓库） ---------- */
  const defaultWh = await api('/orders', { method: 'POST', body: JSON.stringify(orderPayload({})) })
  const defaultWhId = defaultWh?.data
  if (defaultWhId) {
    const detail = await api(`/orders/${defaultWhId}`)
    check(
      detail?.data?.warehouseId === 1 && detail?.data?.warehouseName === '上海库',
      '不传发货仓库时后端默认落上海库',
      `${detail?.data?.warehouseId} / ${detail?.data?.warehouseName}`
    )
    check(
      (detail?.data?.warehouseAddress || '').includes('浦东新区'),
      '详情带出发货仓库地址',
      detail?.data?.warehouseAddress
    )
    await deleteOrder(defaultWhId)
  } else {
    check(false, '默认发货仓库订单创建失败', JSON.stringify(defaultWh))
  }

  const returnWh = await api('/orders', {
    method: 'POST',
    body: JSON.stringify(orderPayload({ warehouseId: 2 }))
  })
  check(returnWh.code === 1003 && /退货仓/.test(returnWh.message || ''), '退货仓不能作为发货地址', `${returnWh.code} ${returnWh.message}`)

  const missingWh = await api('/orders', {
    method: 'POST',
    body: JSON.stringify(orderPayload({ warehouseId: 999999 }))
  })
  check(missingWh.code === 1003, '发货仓库不存在时拒绝保存', `${missingWh.code} ${missingWh.message}`)

  /* ---------- 2. 页面 ---------- */
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1680, height: 950 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  /** 在联动框里搜区县并选中第一个匹配项 */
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
  }

  try {
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', login.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })

    await page.goto(`${BASE}/order/list`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.order-table .el-table__row', { timeout: 12000 })
    await page.waitForTimeout(600)

    /* ---------- 3. 新增弹窗 ---------- */
    await page.locator('.head-actions button', { hasText: '新增订单' }).click()
    const dialog = page.locator('.el-dialog:visible')
    await dialog.waitFor({ timeout: 8000 })
    check((await dialog.locator('.address-area').count()) === 1, '新增弹窗有省市区联动框')
    check((await dialog.locator('.address-detail').count()) === 1, '新增弹窗有独立门牌号输入框')

    /* ---------- 3.1 发货地址默认选中上海库 ---------- */
    const whSelect = dialog.locator('.warehouse-select')
    check((await whSelect.count()) === 1, '新增弹窗有发货地址下拉')
    await page.waitForTimeout(400)
    const whText = (await whSelect.innerText()).trim()
    check(whText.includes('上海库'), '发货地址默认选中上海库', whText)
    const whAddr = await dialog.locator('.warehouse-addr').innerText().catch(() => '')
    check(whAddr.includes('浦东新区'), '发货地址旁显示仓库地址', whAddr)

    await pickArea('南山区', '广东省 / 深圳市 / 南山区')
    await dialog.locator('.address-detail input').fill(DETAIL)
    await page.waitForTimeout(300)
    const preview = (await dialog.locator('.address-preview').innerText()).replace(/\s+/g, ' ')
    check(preview.includes('广东省 深圳市 南山区'), '预览按「省 市 区」拼接', preview)
    check(preview.includes(DETAIL), '预览带上门牌号', preview)

    await dialog.locator('input[placeholder="买家昵称 / 姓名，如：小林"]').fill(CUSTOMER)
    const itemRow = dialog.locator('.items-table .el-table__row').first()

    /* ---------- 3.2 关联商品：下拉选择 + 输入筛选 + 自动回填 ---------- */
    const productSelect = itemRow.locator('.el-select')
    await productSelect.click()
    await page.waitForSelector('.el-select-dropdown:visible .el-select-dropdown__item', { timeout: 8000 })
    const allOptions = page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
    const allTexts = await allOptions.allInnerTexts()
    check(allTexts.length >= 2, '关联商品下拉展开即有选项', `${allTexts.length} 项`)
    await productSelect.locator('input').first().fill('波奇')
    await page.waitForTimeout(500)
    // Element Plus 下拉筛掉不匹配的项用的是 v-show，DOM 里还在，必须按 :visible 统计
    const filtered = await page
      .locator('.el-select-dropdown:visible .el-select-dropdown__item:visible')
      .allInnerTexts()
    check(
      filtered.length >= 1 && filtered.every((t) => t.includes('波奇')),
      '下拉支持输入关键字筛选',
      filtered.join(' | ')
    )
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item:visible').first().click()
    await page.waitForTimeout(300)
    const pickedName = await itemRow.locator('input[placeholder="未建档的款直接填名称"]').inputValue()
    check(pickedName.includes('波奇'), '选中商品自动带出名称', pickedName)
    // 清空关联，改回未建档款，继续验证地址主流程
    await productSelect.hover()
    await productSelect.locator('.el-select__clear').click()
    await page.waitForTimeout(200)
    await itemRow.locator('input[placeholder="未建档的款直接填名称"]').fill(PRODUCT)
    const numbers = itemRow.locator('.el-input-number input')
    await numbers.nth(0).fill('399')
    await numbers.nth(1).fill('1')

    await dialog.locator('.el-dialog__footer button', { hasText: '保存' }).click()
    await page.waitForSelector('.el-message--success', { timeout: 10000 })
    await page.waitForTimeout(1200)

    // 通过接口找刚建的那一单，比在列表里按地址找更可靠（列表不展示地址）
    const pageData = await api('/orders/page?page=1&size=20&keyword=' + encodeURIComponent(CUSTOMER))
    const created = (pageData?.data?.records || []).find((r) => r.customerName === CUSTOMER)
    check(!!created, '新增订单已落库', created ? `#${created.id}` : '列表里找不到')

    if (created) {
      lastOrderId = created.id
      check(created.province === '广东省', 'province 落库正确', created.province)
      check(created.city === '深圳市', 'city 落库正确', created.city)
      check(created.district === '南山区', 'district 落库正确', created.district)
      check(created.addressDetail === DETAIL, 'addressDetail 落库正确', created.addressDetail)
      check(
        created.receiverAddress === `广东省 深圳市 南山区 ${DETAIL}`,
        'receiverAddress 由后端拼好',
        created.receiverAddress
      )
      check(
        created.warehouseId === 1 && created.warehouseName === '上海库',
        '发货地址随单落库为上海库',
        `${created.warehouseId} / ${created.warehouseName}`
      )

      /* ---------- 4. 详情抽屉 ---------- */
      const row = page.locator('.order-table .el-table__row', { hasText: CUSTOMER }).first()
      await row.locator('button[aria-label="查看详情"]').click()
      const drawer = page.locator('.el-drawer:visible')
      await drawer.waitFor({ timeout: 8000 })
      await page.waitForTimeout(500)
      const drawerText = (await drawer.locator('.detail-desc').innerText()).replace(/\s+/g, ' ')
      check(drawerText.includes('广东省 深圳市 南山区'), '详情抽屉显示完整地址', drawerText.slice(0, 80))
      check(drawerText.includes('上海库') && drawerText.includes('浦东新区'), '详情抽屉显示发货地址')
      await page.keyboard.press('Escape')
      await page.waitForTimeout(500)

      /* ---------- 5. 编辑回填 ---------- */
      await row.locator('button[aria-label="编辑订单"]').click()
      const editDialog = page.locator('.el-dialog:visible')
      await editDialog.waitFor({ timeout: 8000 })
      await page.waitForTimeout(900)
      const areaValue = await editDialog.locator('.address-area input').inputValue()
      const detailValue = await editDialog.locator('.address-detail input').inputValue()
      check(areaValue.replace(/\s+/g, ' ').includes('广东省 / 深圳市 / 南山区'), '编辑回填三级联动', areaValue)
      check(detailValue === DETAIL, '编辑回填门牌号', detailValue)
      const editWh = (await editDialog.locator('.warehouse-select').innerText()).trim()
      check(editWh.includes('上海库'), '编辑回填发货地址', editWh)
      await editDialog.locator('.el-dialog__footer button', { hasText: '取消' }).click()
      await page.waitForTimeout(400)
    }

    /* ---------- 6. 老订单反解 ---------- */
    const oldData = await api('/orders/page?page=1&size=50')
    const oldOrder = (oldData?.data?.records || []).find(
      (r) => !r.province && r.canEdit && (r.receiverAddress || '').includes('西湖区')
    )
    if (oldOrder) {
      const keyword = page.locator('input[placeholder="订单号 / 客户 / 电话 / 商品名"]')
      await keyword.fill(oldOrder.orderNo)
      await page.locator('.filter-bar button', { hasText: '查询' }).click()
      await page.waitForTimeout(900)
      const targetRow = page.locator('.order-table .el-table__row', { hasText: oldOrder.orderNo }).first()
      await targetRow.locator('button[aria-label="编辑订单"]').click()
      const oldDialog = page.locator('.el-dialog:visible')
      await oldDialog.waitFor({ timeout: 8000 })
      await page.waitForTimeout(900)
      const oldArea = await oldDialog.locator('.address-area input').inputValue()
      const oldDetail = await oldDialog.locator('.address-detail input').inputValue()
      check(
        oldArea.replace(/\s+/g, ' ').includes('浙江省 / 杭州市 / 西湖区'),
        '老订单整串地址能反解出三级',
        oldArea
      )
      check(oldDetail === '文三路 90 号', '老订单剩余部分落到门牌号', oldDetail)
      await oldDialog.locator('.el-dialog__footer button', { hasText: '取消' }).click()
      await page.waitForTimeout(300)
    } else {
      check(false, '没找到可编辑的老订单（三列为空、含西湖区），无法验证反解')
    }

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | '))
  } finally {
    await browser.close().catch(() => {})
    await deleteOrder(lastOrderId)
  }

  console.log(`\n${failed === 0 ? '全部通过' : failed + ' 项失败'}`)
  process.exit(failed === 0 ? 0 : 1)
})().catch((err) => {
  console.error(err)
  process.exit(1)
})
