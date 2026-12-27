/**
 * 转储审批流 E2E 回归（v2.38，库存管理 → 转储）。
 *
 * 覆盖：
 *  1. 菜单入口、面包屑、四张统计卡（含待审核 / 转储中提示）、列表结构
 *  2. 新建转储申请：弹窗说明「提交后进入待审核」，源库位只能挑现有库存、可用量上限卡住
 *  3. 提交后状态「待审核 W」：库存两端都不变、不生成台账、统计待审核 +1
 *  4. 主管级审核：驳回必须填原因；通过后进入「转储中 A」，记录审核人 / 时间 / 意见，库存与台账仍不变
 *  5. 详情抽屉：待审核 / 转储中提示、审核信息区块、预估成本说明
 *  6. 角色权限：
 *     - 销售专员：只能查看，无审核 / 完成 / 作废按钮，新建按钮禁用
 *     - 销售主管（主管级）：待审核单能看到「审核」，但「转储中」单不能「完成转储」，可作废
 *     - 物流专员（物流岗）：待审核 / 转储中可见「完成转储」按钮，无审核 / 作废；点击确认完成
 *  7. 转储完成：物流专员点「完成转储」后状态「已转储 C」，源库位 -1、目标库位 +1，
 *     按实际均价回填成本，生成两条只读台账（-OUT / -IN，调拨出库 / 调拨入库，带 transferId），统计按完成时间归属本月
 *  8. 出入库记录页能查到这两条台账、不能单独作废、「查看来源转储单」跳回转储页并带单号筛选
 *  9. 已转储作废：两端库存回滚、台账两条置已作废、重复作废被拦
 * 10. 待审核直接完成被拒；转储中（A）作废不动库存、不生成台账，作废后为终态（无完成时间）
 * 11. 1440 / 1280 布局无页面横向滚动；全程无 pageerror
 *
 * 测试数据以 E2E 开头，finally 里先作废 C / A 单回滚库存，再用 SQL 清理本脚本创建的转储单 / 明细 / 台账与临时账号。
 */
const { chromium } = require('playwright-core')
const { execFileSync } = require('child_process')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
const ADMIN_PWD = process.env.E2E_PASSWORD || 'admin123'

const RUN = String(Date.now()).slice(-7)
const REMARK = `E2E转储-${RUN}`

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed++
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

const escRe = (s) => String(s).replace(/[.*+?^${}()|[\]\\]/g, '\\$&')

let adminToken = ''
async function api(method, path, token, body) {
  const res = await fetch(`${API}${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  let json = null
  try {
    json = await res.json()
  } catch {
    /* ignore */
  }
  return { status: res.status, body: json }
}
const isOk = (r) => r.body?.code === 200
const msgOf = (r) => r.body?.message || `<${r.status}>`
const dataOf = (r) => r.body?.data

async function loginApi(username, password) {
  const r = await api('POST', '/api/auth/login', null, { username, password })
  if (!isOk(r)) throw new Error(`登录失败 ${username}：${msgOf(r)}`)
  return dataOf(r).token
}

async function stockAt(warehouseId, shelfId) {
  // 注意：/stock/rows 不传 shelfId 会返回整仓所有货架，这里按库位（shelfId 为空 = 未指定货架层）精确过滤
  const r = await api('GET', `/api/stock/rows?warehouseId=${warehouseId}`, adminToken)
  const want = shelfId ?? null
  return Object.fromEntries(
    (dataOf(r) ?? [])
      .filter((x) => (x.shelfId ?? null) === want)
      .map((x) => [x.productId, x.quantity])
  )
}

/** 某手办在指定库位的库存明细（含最近入库时间 / 在库时间） */
async function locationOf(productId, warehouseId, shelfId) {
  const r = await api('GET', `/api/stock/${productId}/locations`, adminToken)
  return (dataOf(r) ?? []).find(
    (x) => x.warehouseId === warehouseId && (x.shelfId ?? null) === (shelfId ?? null)
  )
}

async function ledgersOf(transferNo) {
  const r = await api(
    'GET',
    `/api/inbound/page?page=1&size=20&keyword=${encodeURIComponent(transferNo)}`,
    adminToken
  )
  return dataOf(r)?.records ?? []
}

async function getOrder(id) {
  return dataOf(await api('GET', `/api/transfer/${id}`, adminToken))
}

async function waitOrder(predicate, timeout = 6000) {
  const start = Date.now()
  while (Date.now() - start < timeout) {
    const r = await api('GET', '/api/transfer/page?page=1&size=50', adminToken)
    const hit = (dataOf(r)?.records ?? []).find(predicate)
    if (hit) return hit
    await new Promise((res) => setTimeout(res, 350))
  }
  return null
}

/* ---------------- 页面小工具 ---------------- */
async function searchByKeyword(page, keyword) {
  await page.locator('.filter-bar input').first().fill(keyword)
  await page.locator('.filter-bar button:has-text("查询")').click()
  await page.waitForTimeout(900)
}

async function pickOption(page, text, exact = false) {
  await page.waitForTimeout(350)
  const items = page.locator('.el-select-dropdown__item:visible')
  await items.first().waitFor({ state: 'visible', timeout: 5000 })
  if (exact) {
    await items
      .filter({ hasText: new RegExp(`^${escRe(text)}$`) })
      .first()
      .click()
  } else {
    await items.filter({ hasText: text }).first().click()
  }
}

async function openPage(browser, username, password, errors, label) {
  const ctx = await browser.newContext({ viewport: { width: 1560, height: 960 } })
  const p = await ctx.newPage()
  p.on('pageerror', (e) => errors.push(`[${label}] ${e.message}`))
  await p.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await p.fill('input[placeholder="登录账号"]', username)
  await p.fill('input[placeholder="登录密码"]', password)
  await p.click('button.submit-btn')
  await p.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
  await p.goto(`${BASE}/stock/transfer`, { waitUntil: 'networkidle' })
  await p.waitForTimeout(1200)
  return { ctx, p }
}

/* ---------------- 清理 ---------------- */
function cleanupDb() {
  const sql = [
    "DELETE FROM inbound_order WHERE transfer_id IN (SELECT id FROM transfer_order WHERE remark LIKE 'E2E%');",
    "DELETE FROM transfer_item WHERE transfer_id IN (SELECT id FROM transfer_order WHERE remark LIKE 'E2E%');",
    "DELETE FROM transfer_order WHERE remark LIKE 'E2E%';"
  ].join(' ')
  try {
    execFileSync('mysql', ['-h127.0.0.1', '-uroot', 'figure_erp', '-e', sql], {
      env: { ...process.env, MYSQL_PWD: process.env.MYSQL_PWD || 'Genshin20200915' },
      stdio: 'pipe'
    })
    console.log('[cleanup] 已清理 E2E 转储单 / 明细 / 台账')
  } catch (e) {
    console.log('[cleanup] DB 清理失败：' + String(e.stderr || e.message).slice(0, 300))
  }
}

async function cleanupOrders() {
  try {
    // 先把本脚本造出来、已搬到库存的单作废，恢复两端库存
    const r = await api('GET', '/api/transfer/page?page=1&size=50', adminToken)
    const records = (dataOf(r)?.records ?? []).filter((o) => String(o.remark || '').startsWith('E2E'))
    for (const o of records) {
      if (o.status === 'C' || o.status === 'A') {
        const res = await api('PUT', `/api/transfer/${o.id}/cancel`, adminToken)
        console.log(`  兜底作废 ${o.transferNo}（${o.status}）：${msgOf(res)}`)
      }
    }
  } catch (e) {
    console.log('  兜底作废跳过：' + e.message)
  }
  cleanupDb()
}

;(async () => {
  adminToken = await loginApi('admin', ADMIN_PWD)
  console.log('✓ 接口登录（admin）成功\n')

  /* ---------------- 基线：动态选一个可用源库位 ---------------- */
  const srcRows = dataOf(await api('GET', '/api/stock/rows?warehouseId=1', adminToken)) ?? []
  const srcRow = srcRows.find((r) => r.quantity >= 2 && r.shelfId != null)
  if (!srcRow) throw new Error('上海库没有可用量 >= 2 的带货源位，无法回归')
  const SRC = {
    warehouseId: srcRow.warehouseId,
    warehouseName: srcRow.warehouseName,
    shelfId: srcRow.shelfId,
    shelfCode: srcRow.shelfCode,
    productId: srcRow.productId
  }
  const whs = dataOf(await api('GET', '/api/warehouse/page?page=1&size=200', adminToken))?.records ?? []
  const TARGET =
    whs.find((w) => w.isReturn === 'Y' && w.id !== SRC.warehouseId) ??
    whs.find((w) => w.id !== SRC.warehouseId)
  if (!TARGET) throw new Error('没有可用的目标仓库')
  console.log(
    `✓ 基线：源 ${SRC.warehouseName} / ${SRC.shelfCode}（手办 ${SRC.productId} 在库 ${srcRow.quantity} 件）→ 目标 ${TARGET.warehouseName}`
  )

  const baselineSummary = dataOf(await api('GET', '/api/transfer/summary', adminToken))
  const baseSrc = await stockAt(SRC.warehouseId, SRC.shelfId)
  const baseDst = await stockAt(TARGET.id, null)
  const baseSrcLoc = await locationOf(SRC.productId, SRC.warehouseId, SRC.shelfId)
  check(
    !!baseSrcLoc?.lastInboundTime && baseSrcLoc.inStockDays != null,
    '基线：源库位明细带最近入库时间与在库时间',
    `${baseSrcLoc?.lastInboundTime} / ${baseSrcLoc?.inStockDays} 天`
  )
  console.log('  基线统计:', JSON.stringify(baselineSummary))

  /* ---------------- 临时角色账号 ---------------- */
  const createdUsers = []
  const accs = {
    log: { username: `tel_${RUN}`, password: `Pw${RUN}x`, realName: 'E2E物流专员', role: 'LOGISTICS_STAFF' },
    mgr: { username: `tmg_${RUN}`, password: `Pw${RUN}y`, realName: 'E2E销售主管', role: 'SALES_MANAGER' },
    sal: { username: `tsl_${RUN}`, password: `Pw${RUN}z`, realName: 'E2E销售专员', role: 'SALES_STAFF' }
  }
  for (const acc of Object.values(accs)) {
    const r = await api('POST', '/api/system/users', adminToken, {
      username: acc.username,
      realName: acc.realName,
      role: acc.role,
      status: 1,
      password: acc.password
    })
    if (!isOk(r)) throw new Error(`创建临时账号失败 ${acc.username}：${msgOf(r)}`)
    createdUsers.push({ id: dataOf(r), username: acc.username })
  }

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1560, height: 960 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  let order1 = null
  let order2 = null

  try {
    /* ==================== 1. 登录 + 菜单 + 统计卡 ==================== */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', ADMIN_PWD)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })

    await page.locator('.el-sub-menu__title:has-text("库存管理")').click()
    await page.waitForTimeout(400)
    await page.locator('.el-menu-item:has-text("转储")').click()
    await page.waitForURL('**/stock/transfer', { timeout: 15000 })
    await page.waitForTimeout(1100)

    const crumb = (await page.locator('.breadcrumb-bar').innerText()).replace(/\s+/g, ' ').trim()
    check(crumb.includes('库存管理') && crumb.includes('转储'), '菜单可进入，面包屑正确', crumb)

    const statLabels = await page.locator('.stat-label').allInnerTexts()
    check(
      statLabels.length === 4 &&
        statLabels.join('').includes('转储单总数') &&
        statLabels.join('').includes('本月转储单') &&
        statLabels.join('').includes('本月转储件数') &&
        statLabels.join('').includes('本月转储成本'),
      '四张统计卡口径正确',
      statLabels.join(' | ')
    )
    const tip0 = await page.locator('.stat-card .stat-tip').first().innerText()
    check(
      tip0.includes(`待审核 ${baselineSummary.pendingCount} 张`) &&
        tip0.includes(`转储中 ${baselineSummary.inTransitCount} 张`),
      '统计卡展示待审核 / 转储中数量',
      tip0
    )

    const headers = (await page.locator('.el-table__header th').allInnerTexts()).join(' | ')
    check(headers.includes('源库位') && headers.includes('操作') && headers.includes('状态'), '列表表头正确', headers)

    /* ==================== 2. 新建转储申请（UI） ==================== */
    const newBtn = page.locator('.filter-bar button:has-text("新建转储")')
    check(!(await newBtn.isDisabled()), '管理员的新建转储按钮可用')

    await newBtn.click()
    const dlg = page.locator('.el-dialog').filter({ hasText: '新建转储' })
    await dlg.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(500)

    const dlgText = await dlg.innerText()
    check(
      dlgText.includes('提交后进入「待审核」') && dlgText.includes('转储完成'),
      '新建弹窗说明审批流（提交后待审核、完成后才搬库存）'
    )
    const itemHeaders = (await dlg.locator('.items-table th').allInnerTexts()).join(' | ')
    check(
      itemHeaders.includes('成本单价（预估）') && itemHeaders.includes('小计（预估）'),
      '明细列标注成本为预估',
      itemHeaders
    )

    // 源仓库
    await dlg.locator('.el-form-item:has-text("源仓库") .el-select').click()
    await pickOption(page, SRC.warehouseName)
    await page.waitForTimeout(600)

    // 未选源货架 = 「未指定货架」层：明细下拉只能列未指定货架层的库存（不能把别的货架上的货混进来，否则提交必报 0 件）
    const itemRow = dlg.locator('.el-table__row').first()
    await itemRow.locator('.el-select').click()
    await page.waitForTimeout(500)
    const unassignedOptions = await page
      .locator('.el-select-dropdown:visible .el-select-dropdown__item')
      .allInnerTexts()
    if (unassignedOptions.length > 0) {
      check(
        unassignedOptions.every((t) => t.includes('货架 未指定货架') && /可用 \d+ 件/.test(t)),
        '未选源货架时只看得到「未指定货架」层的库存',
        `${unassignedOptions.length} 款 · ${unassignedOptions[0]}`
      )
    } else {
      const emptyTip = (await dlg
        .locator('.location-empty-alert')
        .innerText()
        .catch(() => ''))
        .replace(/\s+/g, ' ')
      check(
        emptyTip.includes('未指定货架') && emptyTip.includes('请在上方「源货架」里选择具体货架'),
        '未选源货架且该层无库存：给出空库位 + 去选源货架的指引',
        emptyTip
      )
    }
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)

    // 源货架：选项带该货架可用件数
    await dlg.locator('.el-form-item:has-text("源货架") .el-select').click()
    await page.waitForTimeout(400)
    const shelfOptions = await page
      .locator('.el-select-dropdown:visible .el-select-dropdown__item')
      .allInnerTexts()
    check(
      shelfOptions.some((t) => t.includes(SRC.shelfCode) && /可用 \d+ 件/.test(t)),
      '源货架选项带该货架可用件数',
      shelfOptions.find((t) => t.includes(SRC.shelfCode))
    )
    await pickOption(page, `${SRC.shelfCode}（可用`)
    await page.waitForTimeout(500)

    // 目标仓库（退货库）
    await dlg.locator('.el-form-item:has-text("目标仓库") .el-select').click()
    await pickOption(page, TARGET.warehouseName)
    await page.waitForTimeout(600)

    // 手办下拉：只列当前源库位（所选货架）的货，附属信息带「货架 xx · 可用 N 件」
    await itemRow.locator('.el-select').click()
    await page.waitForTimeout(500)
    const options = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(options.length > 0, '明细下拉能拉到源库位现有库存', `${options.length} 款`)
    check(
      options.every((t) => t.includes(`货架 ${SRC.shelfCode}`)),
      '每个选项的附属信息都带所在货架',
      options[0]
    )
    check(options.every((t) => /可用 \d+ 件/.test(t)), '每个选项都带可用件数', options[0])
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click()
    await page.waitForTimeout(500)

    // 超量被上限于可用量
    const qtyInput = itemRow.locator('input').nth(1)
    await qtyInput.fill('9999')
    await qtyInput.blur()
    await page.waitForTimeout(400)
    const capped = Number(await qtyInput.inputValue())
    const availText = await itemRow.locator('.available').innerText()
    const avail = Number((availText.match(/\d+/) || [0])[0])
    check(capped < 9999 && capped > 0 && capped <= avail, '数量被可用量上限卡住', `尝试 9999，实际 ${capped}，${availText}`)

    await qtyInput.fill('1')
    await qtyInput.blur()
    await page.waitForTimeout(300)

    await dlg.locator('.el-form-item:has-text("转储原因") input').fill(REMARK)
    await dlg.locator('button:has-text("提交转储申请")').click()

    await page.waitForSelector('.el-message--success', { timeout: 6000 }).catch(() => {})
    const toast = await page.locator('.el-message--success').last().innerText().catch(() => '')
    check(toast.includes('等待审核'), '提交后提示「已提交转储申请，等待审核」', toast.trim())
    await dlg.waitFor({ state: 'hidden', timeout: 8000 })
    await page.waitForTimeout(1300)

    /* ==================== 3. 提交后为「待审核 W」 ==================== */
    order1 = await waitOrder((o) => o.remark === REMARK)
    if (!order1) throw new Error('未找到刚提交的转储单')
    const id1 = order1.id
    const no1 = order1.transferNo
    const d1 = await getOrder(id1)
    check(d1.status === 'W' && d1.statusText === '待审核', '新建后落入「待审核 W」', `${d1.status}/${d1.statusText}`)
    check(d1.approveTime == null && d1.completeTime == null, '待审核单无审核 / 完成记录')
    check(d1.totalCost > 0 && d1.items?.[0]?.unitCost > 0, '申请阶段已预估成本', `totalCost=${d1.totalCost}`)

    const srcW = await stockAt(SRC.warehouseId, SRC.shelfId)
    const dstW = await stockAt(TARGET.id, null)
    check(
      srcW[SRC.productId] === baseSrc[SRC.productId] &&
        (dstW[SRC.productId] ?? 0) === (baseDst[SRC.productId] ?? 0),
      '待审核阶段两端库存都不变',
      `源 ${srcW[SRC.productId]} / 目标 ${dstW[SRC.productId] ?? 0}`
    )
    check((await ledgersOf(no1)).length === 0, '待审核阶段不生成台账')

    const sumW = dataOf(await api('GET', '/api/transfer/summary', adminToken))
    check(
      sumW.totalCount === baselineSummary.totalCount + 1 &&
        sumW.pendingCount === baselineSummary.pendingCount + 1 &&
        sumW.inTransitCount === baselineSummary.inTransitCount,
      '统计：总数 +1、待审核 +1',
      JSON.stringify(sumW)
    )

    await searchByKeyword(page, no1)
    let row = page.locator('.el-table__body .el-table__row').filter({ hasText: no1 }).first()
    let rowText = (await row.innerText()).replace(/\s+/g, ' ')
    check(rowText.includes('待审核'), '列表显示待审核', rowText.slice(0, 80))
    check((await row.locator('.audit-btn').count()) === 1 && /审核/.test(rowText), '待审核单操作列有「审核」')
    check((await row.locator('.complete-btn').count()) === 0, '待审核单没有「完成转储」')
    const tipW = await page.locator('.stat-card .stat-tip').first().innerText()
    check(tipW.includes(`待审核 ${baselineSummary.pendingCount + 1} 张`), '统计卡待审核数量 +1', tipW)

    /* ==================== 4. 审核（UI）：驳回必填原因 → 通过 ==================== */
    await row.locator('.audit-btn').click()
    const auditDlg = page.locator('.el-dialog').filter({ hasText: '转储审核' })
    await auditDlg.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(400)
    const auditText = await auditDlg.innerText()
    check(
      auditText.includes(no1) && auditText.includes('审核结果') && auditText.includes('预估成本'),
      '审核弹窗展示单据信息与审核结果',
      auditText.replace(/\s+/g, ' ').slice(0, 90)
    )
    await page.screenshot({ path: '/tmp/transfer-e2e-audit.png' })

    // 未填原因直接驳回 → 被拦
    await auditDlg.locator('.el-radio-button:has-text("驳回")').click()
    await page.waitForTimeout(250)
    const ph = await auditDlg.locator('.audit-remark-input textarea').getAttribute('placeholder')
    check(ph === '驳回必须填写原因', '选择驳回后提示必须填写原因', String(ph))
    await auditDlg.locator('.audit-submit-btn').click()
    await page.waitForTimeout(450)
    const warnMsg = await page.locator('.el-message--warning').last().innerText().catch(() => '')
    check(warnMsg.includes('驳回时请填写驳回原因'), '驳回不填原因被前端拦住', warnMsg.trim())
    check(await auditDlg.isVisible(), '拦截后审核弹窗仍停留在页面上')

    // 改为通过并填写意见
    await auditDlg.locator('.el-radio-button:has-text("通过")').click()
    await page.waitForTimeout(250)
    await auditDlg.locator('.audit-remark-input textarea').fill('E2E 审核通过')
    await auditDlg.locator('.audit-submit-btn').click()
    await auditDlg.waitFor({ state: 'hidden', timeout: 8000 })
    await page.waitForTimeout(1300)

    const d1a = await getOrder(id1)
    check(d1a.status === 'A' && d1a.statusText === '转储中', '审核通过后进入「转储中 A」', `${d1a.status}/${d1a.statusText}`)
    check(
      d1a.approveUserName === '系统管理员' && d1a.approveRemark === 'E2E 审核通过' && !!d1a.approveTime,
      '审核留痕：审核人 / 时间 / 意见',
      `${d1a.approveUserName} / ${d1a.approveTime} / ${d1a.approveRemark}`
    )

    const srcA = await stockAt(SRC.warehouseId, SRC.shelfId)
    const dstA = await stockAt(TARGET.id, null)
    check(
      srcA[SRC.productId] === baseSrc[SRC.productId] &&
        (dstA[SRC.productId] ?? 0) === (baseDst[SRC.productId] ?? 0),
      '审核通过后库存仍不变（要到完成才搬）'
    )
    check((await ledgersOf(no1)).length === 0, '审核通过后仍不生成台账')

    const sumA = dataOf(await api('GET', '/api/transfer/summary', adminToken))
    check(
      sumA.pendingCount === baselineSummary.pendingCount &&
        sumA.inTransitCount === baselineSummary.inTransitCount + 1,
      '统计：待审核回落、转储中 +1',
      JSON.stringify(sumA)
    )

    row = page.locator('.el-table__body .el-table__row').filter({ hasText: no1 }).first()
    rowText = (await row.innerText()).replace(/\s+/g, ' ')
    check(rowText.includes('转储中'), '列表刷新为「转储中」', rowText.slice(0, 80))
    check((await row.locator('.audit-btn').count()) === 0, '转储中不再显示「审核」')
    check((await row.locator('.complete-btn').count()) === 1, '管理员（管理级）可见「完成转储」')
    check(/作废/.test(rowText), '转储中单可作废')

    /* ==================== 5. 详情抽屉（转储中） ==================== */
    await row.locator('button:has-text("详情")').first().click()
    const drawer = page.locator('.el-drawer[aria-label="转储单详情"]')
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(600)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes('审核信息') && drawerText.includes('E2E 审核通过'), '详情抽屉有审核信息区块', '含审核意见')
    check(
      drawerText.includes('转储中：审核已通过') && drawerText.includes('等待物流人员或管理员'),
      '详情提示转储中等待物流 / 管理员完成'
    )
    check(drawerText.includes('预估') && drawerText.includes('按实际均价重算'), '详情标注成本为预估')
    await page.screenshot({ path: '/tmp/transfer-e2e-detail.png' })
    await drawer.locator('.el-drawer__close-btn').click()
    await drawer.waitFor({ state: 'hidden', timeout: 5000 })
    await page.waitForTimeout(300)

    /* ==================== 6. 再造一张待审核单 + 角色权限 ==================== */
    const c2 = await api('POST', '/api/transfer', adminToken, {
      fromWarehouseId: SRC.warehouseId,
      fromShelfId: SRC.shelfId,
      toWarehouseId: TARGET.id,
      toShelfId: null,
      remark: `${REMARK}-2`,
      items: [{ productId: SRC.productId, quantity: 1 }]
    })
    check(isOk(c2), '接口再建一张待审核单（用于角色 / 拒绝用例）', msgOf(c2))
    const id2 = dataOf(c2)
    const d2 = await getOrder(id2)
    const no2 = d2.transferNo
    order2 = { id: id2, transferNo: no2, remark: `${REMARK}-2`, status: d2.status }

    // 待审核直接完成被拒
    const cmpW = await api('PUT', `/api/transfer/${id2}/complete`, adminToken)
    check(
      !isOk(cmpW) && cmpW.body?.code === 1000 && /转储中/.test(msgOf(cmpW)),
      '待审核不能直接完成转储',
      msgOf(cmpW)
    )

    /* ---- 6a. 销售专员：只读 ---- */
    {
      const { ctx, p } = await openPage(browser, accs.sal.username, accs.sal.password, pageErrors, '销售专员')
      const tip = (await p.locator('.transfer-container .el-alert').first().innerText().catch(() => '')).trim()
      check(tip.includes('只能查看转储记录'), '销售专员看到只读权限提示', tip)
      check(await p.locator('.filter-bar button:has-text("新建转储")').isDisabled(), '销售专员新建按钮禁用')

      await searchByKeyword(p, no1)
      const r = p.locator('.el-table__body .el-table__row').filter({ hasText: no1 }).first()
      const rt = (await r.innerText()).replace(/\s+/g, ' ')
      check(rt.includes('转储中'), '销售专员能查看转储中单')
      check(
        (await r.locator('.audit-btn').count()) === 0 &&
          (await r.locator('.complete-btn').count()) === 0 &&
          !/作废/.test(rt),
        '销售专员看不到审核 / 完成转储 / 作废按钮',
        rt.slice(0, 90)
      )
      await searchByKeyword(p, no2)
      const r2 = p.locator('.el-table__body .el-table__row').filter({ hasText: no2 }).first()
      check((await r2.locator('.audit-btn').count()) === 0, '销售专员看不到待审核单的「审核」按钮')
      await ctx.close()
    }

    /* ---- 6b. 销售主管（主管级）：可审核 / 作废，不可完成转储 ---- */
    {
      const { ctx, p } = await openPage(browser, accs.mgr.username, accs.mgr.password, pageErrors, '销售主管')
      const tip = (await p.locator('.transfer-container .el-alert').first().innerText().catch(() => '')).trim()
      check(
        tip.includes('可新建 / 审核 / 作废') && tip.includes('「转储完成」由物流人员或管理员操作'),
        '销售主管看到主管权限提示',
        tip
      )
      check(!(await p.locator('.filter-bar button:has-text("新建转储")').isDisabled()), '销售主管可新建转储')

      await searchByKeyword(p, no2)
      const wRow = p.locator('.el-table__body .el-table__row').filter({ hasText: no2 }).first()
      check((await wRow.locator('.audit-btn').count()) === 1, '销售主管在待审核单上能看到「审核」')
      check((await wRow.locator('.complete-btn').count()) === 0, '待审核单无完成按钮')

      await searchByKeyword(p, no1)
      const aRow = p.locator('.el-table__body .el-table__row').filter({ hasText: no1 }).first()
      const art = (await aRow.innerText()).replace(/\s+/g, ' ')
      check((await aRow.locator('.complete-btn').count()) === 0, '销售主管（非物流 / 非管理级）看不到「完成转储」')
      check(/作废/.test(art), '销售主管对转储中单可作废')
      await ctx.close()
    }

    /* ---- 6c. 物流专员：只能完成转储，点击确认 ---- */
    {
      const { ctx, p } = await openPage(browser, accs.log.username, accs.log.password, pageErrors, '物流专员')
      const tip = (await p.locator('.transfer-container .el-alert').first().innerText().catch(() => '')).trim()
      check(
        tip.includes('「转储中」的单据点击「完成转储」'),
        '物流专员看到可完成转储的权限提示',
        tip
      )
      check(await p.locator('.filter-bar button:has-text("新建转储")').isDisabled(), '物流专员新建按钮禁用')

      await searchByKeyword(p, no1)
      const r = p.locator('.el-table__body .el-table__row').filter({ hasText: no1 }).first()
      const rt = (await r.innerText()).replace(/\s+/g, ' ')
      check((await r.locator('.audit-btn').count()) === 0, '物流专员看不到「审核」')
      check((await r.locator('.complete-btn').count()) === 1, '物流专员在转储中单上看到「完成转储」')
      check(!/作废/.test(rt), '物流专员看不到「作废」')

      await r.locator('.complete-btn').click()
      const box = p.locator('.el-message-box')
      await box.waitFor({ state: 'visible', timeout: 6000 })
      const boxText = (await box.innerText()).replace(/\s+/g, ' ')
      check(
        boxText.includes('确认完成转储单') && boxText.includes('按实际均价重算成本') && boxText.includes('生成两条出入库台账'),
        '完成确认弹窗说明搬库 / 重算成本 / 生成台账',
        boxText.slice(0, 100)
      )
      await p.screenshot({ path: '/tmp/transfer-e2e-complete-confirm.png' })
      await box.locator('button:has-text("确认完成")').click()
      await box.waitFor({ state: 'hidden', timeout: 6000 })
      await p.waitForTimeout(1600)

      const cText = (await r.innerText().catch(() => '')).replace(/\s+/g, ' ')
      check(cText.includes('已转储'), '物流专员点击完成转储后列表变「已转储」', cText.slice(0, 80))
      await ctx.close()
    }

    /* ==================== 7. 完成转储后的库存 / 成本 / 台账 / 统计 ==================== */
    const d1c = await getOrder(id1)
    check(d1c.status === 'C' && d1c.statusText === '已转储', '订单状态为「已转储 C」', `${d1c.status}/${d1c.statusText}`)
    check(
      d1c.completeUserName === accs.log.realName && !!d1c.completeTime,
      '完成留痕：完成人 / 完成时间',
      `${d1c.completeUserName} / ${d1c.completeTime}`
    )
    check(
      d1c.totalCost > 0 && d1c.items?.[0]?.unitCost > 0 && Number(d1c.items?.[0]?.amount) === Number(d1c.totalCost),
      '完成后按实际均价回填成本',
      `unitCost=${d1c.items?.[0]?.unitCost} totalCost=${d1c.totalCost}`
    )

    const srcC = await stockAt(SRC.warehouseId, SRC.shelfId)
    const dstC = await stockAt(TARGET.id, null)
    check(
      srcC[SRC.productId] === baseSrc[SRC.productId] - 1 &&
        Object.keys(baseSrc).every((k) => k === String(SRC.productId) || srcC[k] === baseSrc[k]),
      '完成后源库位按数量 -1，其他款不变',
      `${baseSrc[SRC.productId]} → ${srcC[SRC.productId]}`
    )
    check(
      (dstC[SRC.productId] ?? 0) === (baseDst[SRC.productId] ?? 0) + 1,
      '完成后目标库位按数量 +1',
      `${baseDst[SRC.productId] ?? 0} → ${dstC[SRC.productId] ?? 0}`
    )

    // 转储只是移库：目标库位新建行要带上源库位的「最近入库时间」，库位明细的最近入库 / 在库时间不能消失
    const dstLocC = await locationOf(SRC.productId, TARGET.id, null)
    if ((baseDst[SRC.productId] ?? 0) === 0) {
      check(
        dstLocC?.lastInboundTime === baseSrcLoc.lastInboundTime && dstLocC?.inStockDays != null,
        '完成转储后目标库位明细保留最近入库时间 / 在库时间',
        `${dstLocC?.lastInboundTime} / ${dstLocC?.inStockDays} 天`
      )
    } else {
      check(!!dstLocC, '完成后目标库位明细可查到', `${dstLocC?.lastInboundTime}`)
    }
    const srcLocC = await locationOf(SRC.productId, SRC.warehouseId, SRC.shelfId)
    check(
      srcLocC?.lastInboundTime === baseSrcLoc.lastInboundTime,
      '完成后源库位明细的最近入库时间不变',
      `${srcLocC?.lastInboundTime}`
    )

    const ledgersC = await ledgersOf(no1)
    check(ledgersC.length === 2, '完成后自动生成两条台账', ledgersC.map((r) => `${r.inboundNo}/${r.direction}`).join(' '))
    check(
      ledgersC.some((r) => r.direction === 'OUT' && r.inboundNo === `${no1}-OUT`) &&
        ledgersC.some((r) => r.direction === 'IN' && r.inboundNo === `${no1}-IN`),
      '台账单号为 转储单号-OUT / -IN',
      ledgersC.map((r) => r.inboundNo).join(' / ')
    )
    check(
      ledgersC.every((r) => r.inboundTypeText === '调拨出库' || r.inboundTypeText === '调拨入库'),
      '台账类型文案是调拨出库 / 调拨入库',
      ledgersC.map((r) => r.inboundTypeText).join(' / ')
    )
    check(ledgersC.every((r) => r.transferId === id1), '台账记录都带 transferId', String(ledgersC[0]?.transferId))

    const sumC = dataOf(await api('GET', '/api/transfer/summary', adminToken))
    check(
      sumC.inTransitCount === baselineSummary.inTransitCount &&
        sumC.monthCount === baselineSummary.monthCount + 1 &&
        sumC.monthQuantity === baselineSummary.monthQuantity + 1 &&
        Math.abs(Number(sumC.monthCost) - (Number(baselineSummary.monthCost) + Number(d1c.totalCost))) < 0.011,
      '统计：转储中回落，本月完成 +1 单 / +1 件 / 成本增加',
      JSON.stringify(sumC)
    )

    /* ==================== 8. 台账页 & 跳转 ==================== */
    const outLedger = ledgersC.find((r) => r.direction === 'OUT')
    const cancelLedger = await api('PUT', `/api/inbound/${outLedger.id}/cancel`, adminToken)
    check(
      !isOk(cancelLedger) && cancelLedger.body?.code === 1000 && /转储/.test(msgOf(cancelLedger)),
      '台账不能单独作废，提示去转储页处理',
      msgOf(cancelLedger)
    )

    await page.goto(`${BASE}/stock/record`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(1300)
    await page.locator('.filter-bar input').first().fill(no1)
    await page.locator('.filter-bar button:has-text("查询")').click()
    await page.waitForTimeout(1200)
    const ledgerRowCount = await page.locator('.el-table__body .el-table__row').count()
    const ledgerText = (await page.locator('.el-table__body').innerText()).replace(/\s+/g, ' ')
    check(ledgerRowCount === 2, '出入库记录页查到两条台账', `${ledgerRowCount} 行`)
    check(ledgerText.includes('转储') && ledgerText.includes('调拨出库') && ledgerText.includes('调拨入库'), '台账行带「转储」标记与调拨类型')
    check(!ledgerText.includes('编辑'), '台账行不提供编辑')

    await page
      .locator('.el-table__body .el-table__row')
      .first()
      .locator('button:has-text("更多")')
      .click()
    await page.waitForTimeout(400)
    await page.locator('.el-dropdown-menu__item:visible:has-text("查看来源转储单")').click()
    await page.waitForURL('**/stock/transfer**', { timeout: 10000 })
    await page.waitForTimeout(1300)
    check(page.url().includes(`keyword=${no1}`), '跳转带上单号做筛选', page.url())
    const jumpedRows = await page.locator('.el-table__body .el-table__row').count()
    check(jumpedRows === 1, '跳转后只筛出这一张转储单', `${jumpedRows} 行`)

    /* ==================== 9. 已转储作废（UI） ==================== */
    row = page.locator('.el-table__body .el-table__row').filter({ hasText: no1 }).first()
    check(/作废/.test(await row.innerText()), '已转储单操作列有「作废」')
    await row.locator('button:has-text("作废")').click()
    const cancelBox = page.locator('.el-message-box')
    await cancelBox.waitFor({ state: 'visible', timeout: 6000 })
    const cancelText = (await cancelBox.innerText()).replace(/\s+/g, ' ')
    check(
      cancelText.includes('退回') && cancelText.includes('两条台账也会一并作废'),
      '已转储作废确认提示回滚库存与台账',
      cancelText.slice(0, 100)
    )
    await cancelBox.locator('button:has-text("作废")').click()
    await cancelBox.waitFor({ state: 'hidden', timeout: 6000 })
    await page.waitForTimeout(1500)

    const d1x = await getOrder(id1)
    check(d1x.status === 'X' && d1x.statusText === '已作废', '作废后状态为「已作废 X」', `${d1x.status}/${d1x.statusText}`)
    check(!!d1x.completeTime, '已转储后作废仍保留完成时间（用于详情文案区分）')

    const srcX = await stockAt(SRC.warehouseId, SRC.shelfId)
    const dstX = await stockAt(TARGET.id, null)
    check(
      Object.keys(baseSrc).every((k) => srcX[k] === baseSrc[k]),
      '作废后源库位回滚到转储前',
      JSON.stringify(srcX)
    )
    check(
      Object.keys(baseDst).every((k) => (dstX[k] ?? 0) === baseDst[k]) &&
        (dstX[SRC.productId] ?? 0) === (baseDst[SRC.productId] ?? 0),
      '作废后目标库位回滚到转储前',
      JSON.stringify(dstX)
    )
    const srcLocX = await locationOf(SRC.productId, SRC.warehouseId, SRC.shelfId)
    check(
      srcLocX?.lastInboundTime === baseSrcLoc.lastInboundTime,
      '作废回滚后源库位明细仍有最近入库时间',
      `${srcLocX?.lastInboundTime} / ${srcLocX?.inStockDays} 天`
    )

    const ledgersX = await ledgersOf(no1)
    check(
      ledgersX.length === 2 && ledgersX.every((r) => r.status === 'X'),
      '台账两条一并变已作废',
      ledgersX.map((r) => `${r.inboundNo}:${r.statusText}`).join(' / ')
    )
    const again = await api('PUT', `/api/transfer/${id1}/cancel`, adminToken)
    check(
      !isOk(again) && again.body?.code === 1000 && /已经作废|已作废/.test(msgOf(again)),
      '重复作废被拦',
      msgOf(again)
    )

    /* ==================== 10. 转储中（A）作废：不动库存、不生成台账 ==================== */
    const approve2 = await api('PUT', `/api/transfer/${id2}/approve`, adminToken, { approved: true, remark: 'E2E 用于A阶段作废' })
    check(isOk(approve2), '第二张单审核通过进入转储中', msgOf(approve2))
    const d2a = await getOrder(id2)
    check(d2a.status === 'A' && d2a.approveUserName === '系统管理员', '第二张单状态为 A 且有审核记录')
    const src2a = await stockAt(SRC.warehouseId, SRC.shelfId)
    const dst2a = await stockAt(TARGET.id, null)
    check(
      src2a[SRC.productId] === baseSrc[SRC.productId] &&
        (dst2a[SRC.productId] ?? 0) === (baseDst[SRC.productId] ?? 0),
      '审核通过仍未改动库存'
    )

    await page.goto(`${BASE}/stock/transfer`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(1200)
    await searchByKeyword(page, no2)
    const row2 = page.locator('.el-table__body .el-table__row').filter({ hasText: no2 }).first()
    await row2.locator('button:has-text("作废")').click()
    const cancelBox2 = page.locator('.el-message-box')
    await cancelBox2.waitFor({ state: 'visible', timeout: 6000 })
    const cancelText2 = (await cancelBox2.innerText()).replace(/\s+/g, ' ')
    check(
      cancelText2.includes('尚未搬动库存') && cancelText2.includes('不会生成台账'),
      '转储中作废确认提示不动库存 / 不生成台账',
      cancelText2.slice(0, 100)
    )
    await cancelBox2.locator('button:has-text("作废")').click()
    await cancelBox2.waitFor({ state: 'hidden', timeout: 6000 })
    await page.waitForTimeout(1500)

    const d2x = await getOrder(id2)
    check(
      d2x.status === 'X' && d2x.completeTime == null && d2x.completeUserName == null,
      'A 阶段作废：状态 X、无完成时间',
      `${d2x.status} completeTime=${d2x.completeTime}`
    )
    const src2x = await stockAt(SRC.warehouseId, SRC.shelfId)
    const dst2x = await stockAt(TARGET.id, null)
    check(
      src2x[SRC.productId] === baseSrc[SRC.productId] &&
        (dst2x[SRC.productId] ?? 0) === (baseDst[SRC.productId] ?? 0),
      'A 阶段作废不动两端库存'
    )
    check((await ledgersOf(no2)).length === 0, 'A 阶段作废不生成台账')

    /* ==================== 10.5 整行转空后作废：源库位重建仍保留最近入库时间（API） ==================== */
    if (baseSrcLoc?.lastInboundTime) {
      const fullQty = (await stockAt(SRC.warehouseId, SRC.shelfId))[SRC.productId] ?? 0
      const cFull = await api('POST', '/api/transfer', adminToken, {
        fromWarehouseId: SRC.warehouseId,
        fromShelfId: SRC.shelfId,
        toWarehouseId: TARGET.id,
        toShelfId: null,
        remark: `${REMARK}-FULL`,
        items: [{ productId: SRC.productId, quantity: fullQty }]
      })
      check(isOk(cFull), '接口创建「整行转空」转储申请', msgOf(cFull))
      const idFull = dataOf(cFull)
      check(
        isOk(await api('PUT', `/api/transfer/${idFull}/approve`, adminToken, { approved: true, remark: 'E2E 整行转储' })),
        '整行转储审核通过'
      )
      const cFullDone = await api('PUT', `/api/transfer/${idFull}/complete`, adminToken)
      check(isOk(cFullDone), '整行转储完成（源库位该款整行移出）', msgOf(cFullDone))

      const fullDstLoc = await locationOf(SRC.productId, TARGET.id, null)
      check(
        fullDstLoc?.quantity === fullQty &&
          fullDstLoc?.lastInboundTime === baseSrcLoc.lastInboundTime &&
          fullDstLoc?.inStockDays === baseSrcLoc.inStockDays,
        '整行转储后目标库位明细保留最近入库 / 在库时间',
        `${fullDstLoc?.lastInboundTime} / ${fullDstLoc?.inStockDays} 天`
      )
      check(
        (await locationOf(SRC.productId, SRC.warehouseId, SRC.shelfId)) === undefined,
        '整行转空后源库位不残留 0 件空行'
      )

      const cFullCancel = await api('PUT', `/api/transfer/${idFull}/cancel`, adminToken)
      check(isOk(cFullCancel), '整行转储单作废', msgOf(cFullCancel))
      const rebuiltSrcLoc = await locationOf(SRC.productId, SRC.warehouseId, SRC.shelfId)
      check(
        rebuiltSrcLoc?.quantity === fullQty &&
          rebuiltSrcLoc?.lastInboundTime === baseSrcLoc.lastInboundTime &&
          rebuiltSrcLoc?.inStockDays === baseSrcLoc.inStockDays,
        '回滚重建的源库位明细还原最近入库时间与在库时间',
        `${rebuiltSrcLoc?.lastInboundTime} / ${rebuiltSrcLoc?.inStockDays} 天`
      )
    } else {
      check(true, '源库位基线无最近入库时间，跳过整行转储时间还原用例')
    }

    const sumEnd = dataOf(await api('GET', '/api/transfer/summary', adminToken))
    check(
      sumEnd.totalCount === baselineSummary.totalCount + 3 &&
        sumEnd.pendingCount === baselineSummary.pendingCount &&
        sumEnd.inTransitCount === baselineSummary.inTransitCount &&
        sumEnd.monthCount === baselineSummary.monthCount,
      '收尾统计：总数 +3（均作废），待审核 / 转储中 / 本月回到基线',
      JSON.stringify(sumEnd)
    )

    /* ==================== 11. 布局（1440 / 1280） ==================== */
    await page.locator('.filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(900)
    for (const w of [1440, 1280]) {
      await page.setViewportSize({ width: w, height: 900 })
      await page.waitForTimeout(600)
      const m = await page.evaluate(() => ({
        doc: document.documentElement.scrollWidth - window.innerWidth
      }))
      check(m.doc <= 1, `转储列表 ${w} 页面无横向滚动`, `+${m.doc}`)
      await page.screenshot({ path: `/tmp/transfer-e2e-list-${w}.png` })
    }

    /* ==================== 12. 无运行时报错 ==================== */
    check(pageErrors.length === 0, '全程无页面运行时报错', pageErrors.slice(0, 3).join(' | '))
  } catch (e) {
    failed++
    console.error('✗ 执行异常：', e.message)
    await page.screenshot({ path: '/tmp/transfer-e2e-error.png' }).catch(() => {})
  } finally {
    await browser.close().catch(() => {})
    await cleanupOrders()
    for (const u of createdUsers) {
      try {
        await api('DELETE', `/api/system/users/${u.id}`, adminToken)
      } catch {
        /* ignore */
      }
    }
    if (createdUsers.length) console.log(`[cleanup] 已删除临时账号 ${createdUsers.map((u) => u.username).join(' / ')}`)
  }

  console.log(failed === 0 ? '\n全部通过' : `\n失败 ${failed} 项`)
  process.exit(failed === 0 ? 0 : 1)
})().catch((err) => {
  console.error(err)
  process.exit(1)
})
