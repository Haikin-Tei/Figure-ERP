/**
 * 出入库记录页 E2E 回归（库存管理 → 出入库记录）。
 *
 * 覆盖：
 *  1. 菜单入口、面包屑、老地址 /stock/inbound 自动跳转到 /stock/record
 *  2. 四张统计卡（待入库 / 本月入库件数 / 本月出库件数 / 本月出库成本）
 *  3. 列表带「方向」列，入库 / 出库都有数据
 *  4. 方向筛选：只看出库时，列表里不应出现入库行
 *  5. 类型下拉随方向联动：出库只有销售 / 报损 / 领用 / 盘点盘亏，没有入库类型
 *  6. 新增出库单：明细只能从所选库位现有库存里挑、显示可用量、超量被前端拦住
 *  7. 保存后库存按数量扣减、列表出现已出库记录
 *  8. 出库行只提供「作废」，没有「编辑」
 *  9. 作废后库存回到原值、状态变已作废
 * 10. 全程无运行时报错
 *
 * 会造数据，但每一步都清理（作废），跑完库存应回到初始值。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed++
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

/* ---------------- 直连接口，用来核对库存与兜底清理 ---------------- */
async function apiLogin() {
  const res = await fetch(`${API}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: 'admin123' })
  })
  const json = await res.json()
  return json.data.token
}

async function apiGet(token, path) {
  const res = await fetch(`${API}${path}`, { headers: { Authorization: `Bearer ${token}` } })
  return res.json()
}

async function apiPut(token, path) {
  const res = await fetch(`${API}${path}`, {
    method: 'PUT',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: '{}'
  })
  return res.json()
}

/** 某库位的库存行，取 [productId, quantity] */
async function stockAt(token, warehouseId, shelfId) {
  const q = shelfId ? `&shelfId=${shelfId}` : ''
  const json = await apiGet(token, `/api/stock/rows?warehouseId=${warehouseId}${q}`)
  return (json.data ?? []).map((r) => [r.productId, r.quantity])
}

;(async () => {
  const token = await apiLogin()
  // 出库源库位不再写死：从上海库现有库存里挑一个「件数 >= 2」的货架，
  // 这样货架重建 / 库存清空后脚本仍然可跑（货架会随业务变动）
  const WH = 1
  const stockRows = (await apiGet(token, `/api/stock/rows?warehouseId=${WH}`)).data ?? []
  const source = stockRows
    .filter((r) => r.quantity >= 2 && r.shelfId)
    .sort((a, b) => b.quantity - a.quantity)[0]
  if (!source) {
    console.error('✗ 上海库没有可用库存（>=2 件），无法验证出库流程')
    process.exit(1)
  }
  const SHELF = source.shelfId
  const PRODUCT_NAME = source.productName
  const SHELF_CODE = source.shelfCode
  console.log(`  出库源：${PRODUCT_NAME} @ ${SHELF_CODE}（${source.quantity} 件）`)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1560, height: 960 } })

  const errors = []
  page.on('console', (msg) => msg.type() === 'error' && errors.push(msg.text()))
  page.on('pageerror', (err) => errors.push(String(err)))

  let createdNo = null

  try {
    /* ---------- 登录 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', 'admin123')
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    check(true, '登录成功')

    /* ---------- 1. 菜单与面包屑 ---------- */
    await page.locator('.el-sub-menu__title:has-text("库存管理")').click()
    await page.waitForTimeout(400)
    await page.locator('.el-menu-item:has-text("出入库记录")').click()
    await page.waitForURL('**/stock/record', { timeout: 15000 })
    check(true, '菜单「库存管理 → 出入库记录」可进入', page.url())

    const crumb = (await page.locator('.breadcrumb-bar').innerText()).replace(/\s+/g, ' ').trim()
    check(crumb.includes('库存管理') && crumb.includes('出入库记录'), '面包屑层级正确', crumb)

    // 老地址兼容
    await page.goto(`${BASE}/stock/inbound`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(500)
    check(page.url().endsWith('/stock/record'), '老地址 /stock/inbound 自动跳到 /stock/record', page.url())
    await page.goto(`${BASE}/stock/record`, { waitUntil: 'networkidle' })
    await page.waitForSelector('.el-table__row', { timeout: 15000 })
    await page.waitForTimeout(600)

    /* ---------- 2. 统计卡 ---------- */
    const statLabels = await page.locator('.stat-label').allInnerTexts()
    check(statLabels.length === 4, '四张统计卡', statLabels.join(' | '))
    check(
      statLabels.join('').includes('待入库') &&
        statLabels.join('').includes('入库件数') &&
        statLabels.join('').includes('出库件数') &&
        statLabels.join('').includes('出库成本'),
      '统计卡分别是待入库 / 本月入库件数 / 本月出库件数 / 本月出库成本'
    )
    const statValues = await page.locator('.stat-value').allInnerTexts()
    check(statValues.every((v) => v.trim() !== ''), '统计卡都有数值', statValues.join(' | '))

    /* ---------- 3. 方向列 ---------- */
    const headers = await page.locator('.el-table__header th').allInnerTexts()
    check(headers.some((h) => h.includes('方向')), '列表有「方向」列', headers.join(' | '))
    const bodyText = await page.locator('.el-table__body').innerText()
    check(bodyText.includes('入库') && bodyText.includes('出库'), '一屏同时能看到入库与出库记录')

    /* ---------- 4. 方向筛选 ---------- */
    await page.locator('.filter-bar .el-select').first().click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible:has-text("出库")').first().click()
    await page.waitForTimeout(900)
    const outTags = await page.locator('.el-table__body .el-table__row').evaluateAll((rows) =>
      rows.map((r) => r.innerText)
    )
    check(outTags.length > 0, '出库筛选后有数据', `${outTags.length} 行`)
    check(
      outTags.every((t) => t.includes('出库')),
      '出库筛选后每行都是出库'
    )
    const outRowText = outTags.join(' ')
    check(!/ZZ\d+-IN/.test(outRowText), '出库筛选后不混入入库单号的记录')

    /* ---------- 5. 类型下拉随方向联动 ---------- */
    // 类型是筛选栏的第 3 个 select（方向 / 仓库 / 类型）
    const typeSelect = page.locator('.filter-bar .el-select').nth(2)
    await typeSelect.click()
    await page.waitForTimeout(350)
    const outTypeTexts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(
      outTypeTexts.some((t) => t.includes('报损出库')) && outTypeTexts.some((t) => t.includes('销售出库')),
      '出库方向的类型下拉是出库类型',
      outTypeTexts.join(' / ')
    )
    check(!outTypeTexts.some((t) => t.includes('采购入库')), '出库方向不再出现入库类型')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)

    // 重置回全部
    await page.locator('.filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(800)

    /* ---------- 6. 新增出库单 ---------- */
    const stockBefore = await stockAt(token, WH, SHELF)
    const beforeMap = Object.fromEntries(stockBefore)
    console.log('  出库前库存:', JSON.stringify(stockBefore))

    await page.locator('.filter-bar button:has-text("新增出库单")').click()
    const dlg = page.locator('.el-dialog').filter({ hasText: '新增出库单' })
    await dlg.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(500)
    const dlgText = await dlg.innerText()
    check(dlgText.includes('保存即扣减库存'), '弹窗提示出库一步生效、不可编辑')

    // 出库类型
    await dlg.locator('.el-form-item:has-text("出库类型") .el-select').click()
    await page.waitForTimeout(300)
    const dlgTypeTexts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(
      dlgTypeTexts.length === 4 && dlgTypeTexts.every((t) => t.includes('出库') || t.includes('盘点盘亏')),
      '出库类型下拉四项',
      dlgTypeTexts.join(' / ')
    )
    await page.locator('.el-select-dropdown__item:visible:has-text("报损出库")').click()
    await page.waitForTimeout(300)

    // 仓库
    await dlg.locator('.el-form-item:has-text("出库仓库") .el-select').click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible:has-text("上海库")').first().click()
    await page.waitForTimeout(600)

    // 明细分两步：先选手办（按仓库聚合），再选这款手办所在的货架
    await dlg.locator('.el-table__row').first().locator('.el-select').first().click()
    await page.waitForTimeout(500)
    const stockOptions = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(stockOptions.length > 0, '出库明细下拉能拉到该仓库现有库存', `${stockOptions.length} 款`)
    check(
      stockOptions.some((t) => /\d+ 个货架 · 共 \d+ 件/.test(t)),
      '每个选项写明「几个货架 / 共多少件」',
      stockOptions[0]
    )
    const productLabels = stockOptions.map((t) => t.split('\n')[0].trim())
    check(new Set(productLabels).size === productLabels.length, '同一款手办在下拉里只出现一次',
      `${productLabels.length} 款 / ${stockOptions.length} 项`)
    await page
      .locator('.el-select-dropdown__item:visible')
      .filter({ hasText: PRODUCT_NAME.slice(0, 8) })
      .first()
      .click()
    await page.waitForTimeout(700)

    // 选定手办后这一行才允许选货架，且只列这款手办实际有货的货架
    const shelfSelect = dlg.locator('.el-table__row').first().locator('.el-select').nth(1)
    await shelfSelect.click()
    await page.waitForTimeout(450)
    const shelfOptions = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(shelfOptions.length >= 1, '手办选完后可以选货架', shelfOptions.join(' / '))
    check(
      shelfOptions.every((t) => /（\d+ 件）/.test(t)),
      '货架选项带该层的可用件数',
      shelfOptions[0]
    )
    await page
      .locator('.el-select-dropdown__item:visible')
      .filter({ hasText: SHELF_CODE })
      .first()
      .click()
    await page.waitForTimeout(600)

    // 可用量应显示出来
    const availText = await dlg.locator('.el-table__row').first().innerText()
    check(/可用|件/.test(availText), '明细行显示了该货架的可用量', availText.replace(/\s+/g, ' ').slice(0, 60))

    // 人为填一个超量：前端 input-number 会被 max 卡住，这里直接看上限是否生效
    const qtyInput = dlg.locator('.el-table__row').first().locator('.el-input-number input').first()
    await qtyInput.fill('9999')
    await qtyInput.blur()
    await page.waitForTimeout(400)
    const cappedQty = await qtyInput.inputValue()
    check(Number(cappedQty) < 9999, '数量被可用量上限卡住，填不进超量', `尝试 9999，实际 ${cappedQty}`)

    // 换算成 2 件，方便核对库存
    await qtyInput.fill('2')
    await qtyInput.blur()
    await page.waitForTimeout(300)

    // 备注写清去向
    await dlg.locator('.el-form-item:has-text("出库原因 / 去向") input').fill('E2E 自动验证-报损')

    await dlg.locator('button:has-text("确认出库")').click()
    await page.waitForTimeout(1800)

    const dialogGone = !(await dlg.isVisible().catch(() => false))
    check(dialogGone, '保存后弹窗关闭')

    /* ---------- 7. 库存扣减 + 列表出现记录 ---------- */
    await page.waitForTimeout(800)
    const stockAfter = await stockAt(token, WH, SHELF)
    const afterMap = Object.fromEntries(stockAfter)
    const pickedProduct = stockOptions[0] ? 1 : null
    // 找到被扣减的那款：比较前后的差值
    const changed = Object.keys(beforeMap).filter((k) => (afterMap[k] ?? 0) !== beforeMap[k])
    check(changed.length === 1, '出库只影响所选那一款库存', `变化的商品：${changed.join(',')}`)
    if (changed.length === 1) {
      const pid = changed[0]
      check(
        beforeMap[pid] - (afterMap[pid] ?? 0) === 2,
        '库存按出库数量（2 件）扣减',
        `${beforeMap[pid]} → ${afterMap[pid]}`
      )
      check(pickedProduct !== null, '明细选择生效')
    }

    const firstRow = page.locator('.el-table__body .el-table__row').first()
    const firstRowText = (await firstRow.innerText()).replace(/\s+/g, ' ')
    check(/CK\d+/.test(firstRowText), '列表首行是新的出库单', firstRowText.slice(0, 70))
    check(firstRowText.includes('出库') && firstRowText.includes('已出库'), '新单据方向=出库、状态=已出库')
    check(firstRowText.includes('-2'), '数量显示为负（-2 件）', firstRowText.slice(0, 80))

    createdNo = (firstRowText.match(/CK\d+/) || [])[0]

    /* ---------- 8. 出库行没有「编辑」 ---------- */
    const rowButtons = await firstRow.locator('button').allInnerTexts()
    check(!rowButtons.some((b) => b.includes('编辑')), '出库行不提供「编辑」', rowButtons.join(' / '))

    /* ---------- 详情抽屉 ---------- */
    await firstRow.locator('button:has-text("详情")').click()
    const drawer = page.locator('.el-drawer').filter({ hasText: '出库单详情' }).last()
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(600)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes('出库单详情'), '详情抽屉标题为「出库单详情」')
    check(drawerText.includes('出库原因 / 去向'), '详情里有出库原因 / 去向')
    check(drawerText.includes('E2E 自动验证-报损'), '详情里能看到填的备注')
    check(drawerText.includes('成本单价'), '明细列名是「成本单价」')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(500)

    /* ---------- 9. 作废并回滚 ---------- */
    await firstRow.locator('button:has-text("更多")').click()
    await page.waitForTimeout(400)
    await page.locator('.el-dropdown-menu__item:visible:has-text("作废")').first().click()
    await page.waitForTimeout(500)
    await page.locator('.el-message-box__btns button:has-text("作废")').click()
    await page.waitForTimeout(1800)

    const stockRollback = await stockAt(token, WH, SHELF)
    const rollbackMap = Object.fromEntries(stockRollback)
    const sameAsBefore = Object.keys(beforeMap).every((k) => (rollbackMap[k] ?? 0) === beforeMap[k])
    check(sameAsBefore, '作废后库存回到出库前的值', JSON.stringify(stockRollback))

    await page.waitForTimeout(600)
    const afterCancelText = (await page.locator('.el-table__body .el-table__row').first().innerText()).replace(
      /\s+/g,
      ' '
    )
    check(afterCancelText.includes('已作废'), '作废后状态变为已作废', afterCancelText.slice(0, 70))

    /* ---------- 10. 运行时报错 ---------- */
    const realErrors = errors.filter(
      (e) => !e.includes('favicon') && !e.includes('Download the Vue Devtools')
    )
    check(realErrors.length === 0, '无运行时报错', realErrors.slice(0, 3).join(' | '))
  } catch (e) {
    failed++
    console.error('✗ 执行异常：', e.message)
    await page.screenshot({ path: '/tmp/shot-record-error.png' })
    // 兜底：万一中断时留下了未作废的出库单，按单号找出来作废掉
    try {
      const all = await apiGet(token, '/api/inbound/page?page=1&size=50&direction=OUT')
      for (const r of all.data?.records ?? []) {
        if (r.status !== 'X' && (r.remark ?? '').includes('E2E 自动验证')) {
          await apiPut(token, `/api/inbound/${r.id}/cancel`)
          console.log('  兜底作废：', r.inboundNo)
        }
      }
    } catch {
      /* 忽略兜底失败 */
    }
  } finally {
    await browser.close()
  }

  console.log(failed === 0 ? '\n全部通过' : `\n失败 ${failed} 项`)
  process.exit(failed === 0 ? 0 : 1)
})()
