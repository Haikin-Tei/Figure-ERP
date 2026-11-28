/**
 * 转储页 E2E 回归（库存管理 → 转储）。
 *
 * 覆盖：
 *  1. 菜单入口、面包屑「库存管理 / 转储」
 *  2. 四张统计卡（转储单总数 / 本月转储单 / 本月转储件数 / 本月转储成本）
 *  3. 列表「源库位 → 目标库位」两行展示清晰
 *  4. 新建转储：源库位只能挑现有的货、显示可用量、超量被卡住
 *  5. 保存后源库位减少、目标库位增加（两端都核对）
 *  6. 出入库记录页自动生成两条台账（-OUT / -IN），带「转储」标记
 *  7. 台账不能单独作废，提示去转储页处理
 *  8. 从台账点「查看来源转储单」能跳到转储页并按单号筛选
 *  9. 作废转储单：两端库存都回滚，台账两条一并变已作废
 * 10. 重复作废被拦住
 * 11. 全程无运行时报错
 *
 * 会造数据，但最后一定作废，跑完两端库存应回到初始值。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

// 上海库 → 上海退货库
const FROM_WH = 1
const FROM_SHELF = 18
const TO_WH = 2

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed++
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

async function apiLogin() {
  const res = await fetch(`${API}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: 'admin123' })
  })
  return (await res.json()).data.token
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

async function stockAt(token, warehouseId, shelfId) {
  const q = shelfId ? `&shelfId=${shelfId}` : ''
  const json = await apiGet(token, `/api/stock/rows?warehouseId=${warehouseId}${q}`)
  return Object.fromEntries((json.data ?? []).map((r) => [r.productId, r.quantity]))
}

;(async () => {
  const token = await apiLogin()

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1560, height: 960 } })

  const errors = []
  page.on('console', (msg) => msg.type() === 'error' && errors.push(msg.text()))
  page.on('pageerror', (err) => errors.push(String(err)))

  let transferNo = null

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
    await page.locator('.el-menu-item:has-text("转储")').click()
    await page.waitForURL('**/stock/transfer', { timeout: 15000 })
    check(true, '菜单「库存管理 → 转储」可进入', page.url())

    const crumb = (await page.locator('.breadcrumb-bar').innerText()).replace(/\s+/g, ' ').trim()
    check(crumb.includes('库存管理') && crumb.includes('转储'), '面包屑层级正确', crumb)
    await page.waitForTimeout(900)

    /* ---------- 2. 统计卡 ---------- */
    const statLabels = await page.locator('.stat-label').allInnerTexts()
    check(statLabels.length === 4, '四张统计卡', statLabels.join(' | '))
    check(
      statLabels.join('').includes('转储单总数') &&
        statLabels.join('').includes('本月转储单') &&
        statLabels.join('').includes('本月转储件数') &&
        statLabels.join('').includes('本月转储成本'),
      '统计卡口径正确'
    )
    const statTotalBefore = Number((await page.locator('.stat-value').first().innerText()).replace(/[^\d]/g, ''))

    /* ---------- 3. 列表结构 ---------- */
    const headers = await page.locator('.el-table__header th').allInnerTexts()
    check(headers.some((h) => h.includes('源库位')), '列表有「源库位 → 目标库位」列', headers.join(' | '))

    const bodyText = await page.locator('.el-table__body').innerText()
    check(bodyText.includes('上海库') && bodyText.includes('上海退货库'), '列表能看到源仓库与目标仓库名')

    /* ---------- 4. 新建转储 ---------- */
    const srcBefore = await stockAt(token, FROM_WH, FROM_SHELF)
    const dstBefore = await stockAt(token, TO_WH, null)
    console.log('  转储前 源库位:', JSON.stringify(srcBefore), ' 目标库位:', JSON.stringify(dstBefore))

    await page.locator('.filter-bar button:has-text("新建转储")').click()
    const dlg = page.locator('.el-dialog').filter({ hasText: '新建转储' })
    await dlg.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(500)
    const dlgText = await dlg.innerText()
    check(dlgText.includes('保存即生效'), '弹窗提示转储一步生效、不可修改')

    // 源仓库 + 源货架
    await dlg.locator('.el-form-item:has-text("源仓库") .el-select').click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible:has-text("上海库")').first().click()
    await page.waitForTimeout(700)

    await dlg.locator('.el-form-item:has-text("源货架") .el-select').click()
    await page.waitForTimeout(400)
    await page.locator('.el-select-dropdown__item:visible:has-text("01-1")').first().click()
    await page.waitForTimeout(900)

    // 目标仓库（退货库），目标货架留空
    await dlg.locator('.el-form-item:has-text("目标仓库") .el-select').click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible:has-text("上海退货库")').first().click()
    await page.waitForTimeout(700)

    // 明细
    await dlg.locator('.el-table__row').first().locator('.el-select').click()
    await page.waitForTimeout(500)
    const options = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
    check(options.length > 0, '明细下拉能拉到源库位现有库存', `${options.length} 款`)
    check(options.every((t) => /可用 \d+ 件/.test(t)), '每个选项都带可用件数', options[0])
    await page.locator('.el-select-dropdown__item:visible').first().click()
    await page.waitForTimeout(500)

    // 超量被卡住
    const qtyInput = dlg.locator('.el-table__row').first().locator('input').nth(1)
    await qtyInput.fill('9999')
    await qtyInput.blur()
    await page.waitForTimeout(400)
    const capped = Number(await qtyInput.inputValue())
    check(capped < 9999 && capped > 0, '数量被可用量上限卡住', `尝试 9999，实际 ${capped}`)

    await qtyInput.fill('2')
    await qtyInput.blur()
    await page.waitForTimeout(300)

    await dlg.locator('.el-form-item:has-text("转储原因") input').fill('E2E 自动验证-转储')
    await dlg.locator('button:has-text("确认转储")').click()
    await page.waitForTimeout(2000)

    check(!(await dlg.isVisible().catch(() => false)), '保存后弹窗关闭')

    /* ---------- 5. 两端库存都变了 ---------- */
    const srcAfter = await stockAt(token, FROM_WH, FROM_SHELF)
    const dstAfter = await stockAt(token, TO_WH, null)
    const changed = Object.keys(srcBefore).filter((k) => (srcAfter[k] ?? 0) !== srcBefore[k])
    check(changed.length === 1, '源库位只有一款减少', changed.join(','))
    let movedProduct = null
    if (changed.length === 1) {
      movedProduct = changed[0]
      check(srcBefore[movedProduct] - (srcAfter[movedProduct] ?? 0) === 2, '源库位按数量减少 2 件', `${srcBefore[movedProduct]} → ${srcAfter[movedProduct]}`)
      check(
        (dstAfter[movedProduct] ?? 0) - (dstBefore[movedProduct] ?? 0) === 2,
        '目标库位按数量增加 2 件',
        `${dstBefore[movedProduct] ?? 0} → ${dstAfter[movedProduct] ?? 0}`
      )
    }

    /* ---------- 列表首行 ---------- */
    await page.waitForTimeout(800)
    const firstRow = page.locator('.el-table__body .el-table__row').first()
    const firstRowText = (await firstRow.innerText()).replace(/\s+/g, ' ')
    check(/ZZ\d+/.test(firstRowText), '列表首行是新的转储单', firstRowText.slice(0, 60))
    check(firstRowText.includes('已转储'), '状态为已转储')
    check(firstRowText.includes('上海库') && firstRowText.includes('上海退货库'), '源 / 目标仓库都显示出来了')
    transferNo = (firstRowText.match(/ZZ\d+/) || [])[0]

    /* ---------- 订单数 +1 ---------- */
    await page.reload({ waitUntil: 'networkidle' })
    await page.waitForTimeout(1200)
    const statTotalAfter = Number((await page.locator('.stat-value').first().innerText()).replace(/[^\d]/g, ''))
    check(statTotalAfter === statTotalBefore + 1, '转储单总数 +1', `${statTotalBefore} → ${statTotalAfter}`)

    /* ---------- 6. 出入库台账自动生成两条 ---------- */
    const ledger = await apiGet(token, `/api/inbound/page?page=1&size=20&keyword=${transferNo}`)
    const ledgers = ledger.data?.records ?? []
    check(ledgers.length === 2, '出入库台账自动生成两条', ledgers.map((r) => `${r.inboundNo}/${r.direction}`).join(' '))
    check(
      ledgers.some((r) => r.direction === 'OUT') && ledgers.some((r) => r.direction === 'IN'),
      '台账一条出库、一条入库'
    )
    check(
      ledgers.every((r) => r.inboundTypeText === '调拨出库' || r.inboundTypeText === '调拨入库'),
      '台账类型文案是调拨出库 / 调拨入库，不是裸码 T',
      ledgers.map((r) => r.inboundTypeText).join(' / ')
    )
    check(ledgers.every((r) => r.transferId), '台账记录都带 transferId')

    /* ---------- 7. 台账不能单独作废 ---------- */
    const outLedger = ledgers.find((r) => r.direction === 'OUT')
    const cancelLedger = await apiPut(token, `/api/inbound/${outLedger.id}/cancel`)
    check(cancelLedger.code === 1000, '台账不能单独作废', cancelLedger.message)
    check(/转储/.test(cancelLedger.message), '提示去「转储」页处理', cancelLedger.message)

    /* ---------- 8. 从台账跳到转储页 ---------- */
    await page.goto(`${BASE}/stock/record`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(1500)
    await page.locator('.filter-bar input').first().fill(transferNo)
    await page.locator('.filter-bar button:has-text("查询")').click()
    await page.waitForTimeout(1200)
    const ledgerRows = await page.locator('.el-table__body .el-table__row').count()
    check(ledgerRows === 2, '出入库记录页能看到这两条台账', `${ledgerRows} 行`)

    const ledgerRowText = (await page.locator('.el-table__body').innerText()).replace(/\s+/g, ' ')
    check(ledgerRowText.includes('转储'), '台账行带「转储」标记')
    check(!ledgerRowText.includes('编辑'), '台账行不提供编辑')

    await page.locator('.el-table__body .el-table__row').first().locator('button:has-text("更多")').click()
    await page.waitForTimeout(400)
    await page.locator('.el-dropdown-menu__item:visible:has-text("查看来源转储单")').click()
    await page.waitForURL('**/stock/transfer**', { timeout: 10000 })
    await page.waitForTimeout(1500)
    check(page.url().includes(`keyword=${transferNo}`), '跳转带上单号做筛选', page.url())
    const jumpedRows = await page.locator('.el-table__body .el-table__row').count()
    check(jumpedRows === 1, '跳转后只筛出这一张转储单', `${jumpedRows} 行`)

    /* ---------- 9. 作废转储单 ---------- */
    const cancelRes = await apiPut(token, `/api/transfer/${outLedger.transferId}/cancel`)
    check(cancelRes.code === 200, '转储单作废成功', cancelRes.message)

    const srcRollback = await stockAt(token, FROM_WH, FROM_SHELF)
    const dstRollback = await stockAt(token, TO_WH, null)
    check(
      Object.keys(srcBefore).every((k) => (srcRollback[k] ?? 0) === srcBefore[k]),
      '作废后源库位回到转储前',
      JSON.stringify(srcRollback)
    )
    check(
      Object.keys(dstBefore).every((k) => (dstRollback[k] ?? 0) === dstBefore[k]),
      '作废后目标库位回到转储前',
      JSON.stringify(dstRollback)
    )

    const ledgerAfter = await apiGet(token, `/api/inbound/page?page=1&size=20&keyword=${transferNo}`)
    check(
      (ledgerAfter.data?.records ?? []).every((r) => r.status === 'X'),
      '台账两条一并变成已作废',
      (ledgerAfter.data?.records ?? []).map((r) => r.statusText).join(' / ')
    )

    /* ---------- 10. 重复作废被拦住 ---------- */
    const again = await apiPut(token, `/api/transfer/${outLedger.transferId}/cancel`)
    check(again.code === 1000 && /作废/.test(again.message), '重复作废被拦住', again.message)

    /* ---------- 11. 刷新页面看状态 ---------- */
    await page.reload({ waitUntil: 'networkidle' })
    await page.waitForTimeout(1500)
    const afterCancelText = (await page.locator('.el-table__body .el-table__row').first().innerText()).replace(
      /\s+/g,
      ' '
    )
    check(afterCancelText.includes('已作废'), '页面刷新后状态为已作废', afterCancelText.slice(0, 60))

    /* ---------- 12. 运行时报错 ---------- */
    const realErrors = errors.filter(
      (e) => !e.includes('favicon') && !e.includes('Download the Vue Devtools')
    )
    check(realErrors.length === 0, '无运行时报错', realErrors.slice(0, 3).join(' | '))
  } catch (e) {
    failed++
    console.error('✗ 执行异常：', e.message)
    await page.screenshot({ path: '/tmp/shot-transfer-error.png' })
    // 兜底：把 remark 是本脚本造的、还没作废的转储单作废掉
    try {
      const all = await apiGet(token, '/api/transfer/page?page=1&size=50')
      for (const r of all.data?.records ?? []) {
        if (r.status !== 'X' && (r.remark ?? '').includes('E2E 自动验证')) {
          await apiPut(token, `/api/transfer/${r.id}/cancel`)
          console.log('  兜底作废：', r.transferNo)
        }
      }
    } catch {
      /* 忽略 */
    }
  } finally {
    await browser.close()
  }

  console.log(failed === 0 ? '\n全部通过' : `\n失败 ${failed} 项`)
  process.exit(failed === 0 ? 0 : 1)
})()
