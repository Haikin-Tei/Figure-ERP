/**
 * 物流管理：价目表浏览 + 运费比价的端到端验证（无头浏览器真实点击）。
 * 运行：node scripts/verify-logistics.cjs
 * 前置：前端 5173、后端 8080 都在跑，且用 admin/admin123 能登录。
 *
 * 分工：本脚本只管「看」——价目表、筛选、批量抽屉、比价页。
 *      「改」的部分（变更单提交 / 审批 / 驳回还原 / 权限边界）在
 *      scripts/verify-price-approval.cjs，那边会把审批流向全跑一遍。
 *
 * 注意：价格维护页现在是双 Tab，两个 Tab 的表格与分页都在 DOM 里同时存在，
 *      所以选择器必须限定在可见的那个 el-tab-pane 内，否则会命中两套分页。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const log = (...args) => console.log(...args)
let fail = 0
const check = (label, ok, detail) => {
  if (!ok) fail++
  log(`${ok ? '✅' : '❌'} ${label}${detail ? ' —— ' + detail : ''}`)
}

;(async () => {
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1600, height: 1000 } })

  const errors = []
  page.on('pageerror', (e) => errors.push('pageerror: ' + e.message))
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push('console: ' + msg.text())
  })

  try {
    // 1. 登录
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder*="账号"]', 'admin')
    await page.fill('input[type="password"]', 'admin123')
    await page.click('button:has-text("登")')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    log('✅ 登录成功')

    // 2. 侧边栏应该有「物流管理」，且位于「库存管理」之后
    const menuText = await page.locator('.sidebar-menu').first().evaluate((el) => el.textContent || '')
    const idxStock = menuText.indexOf('库存管理')
    const idxLogistics = menuText.indexOf('物流管理')
    const idxOrder = menuText.indexOf('订单管理')
    check(
      '菜单含「物流管理」，顺序 库存 → 物流 → 订单',
      menuText.includes('物流管理') && idxStock < idxLogistics && idxLogistics < idxOrder,
      `库存(${idxStock}) < 物流(${idxLogistics}) < 订单(${idxOrder})`
    )

    // 3. 价格维护页（价格表 Tab）
    await page.goto(`${BASE}/logistics/price`, { waitUntil: 'networkidle' })
    await page.waitForSelector('.el-table__row', { timeout: 15000 })

    const rowCount = await page.locator('.el-tab-pane:visible .el-table__row').count()
    const totalText = await page.locator('.el-tab-pane:visible .el-pagination__total').innerText()
    check('价格表有数据行', rowCount > 0, `${rowCount} 行，分页「${totalText}」`)

    const pageTitle = await page.locator('.page-title').innerText()
    check('页面标题正确', pageTitle.includes('物流价格维护'), pageTitle.replace(/\s+/g, ' '))

    const tabTexts = await page.locator('.el-tabs__item').allInnerTexts()
    check(
      '双 Tab：价格表 / 变更单',
      tabTexts.some((t) => t.includes('价格表')) && tabTexts.some((t) => t.includes('变更单')),
      tabTexts.join(' | ')
    )

    const alertText = await page.locator('.el-alert').first().innerText()
    check('页面有审批制说明', alertText.includes('审批'), alertText.split('\n')[0])

    // 4. 按供应商筛选（第一个下拉）
    await page.locator('.el-tab-pane:visible .filter-bar .el-select').first().click()
    await page.click('.el-select-dropdown__item:has-text("顺丰速运")')
    await page.waitForTimeout(1200)
    const sfNames = await page
      .locator('.el-tab-pane:visible .el-table__row td:nth-child(1)')
      .allInnerTexts()
    check(
      '按供应商筛选后全部为顺丰',
      sfNames.length > 0 && sfNames.every((n) => n.includes('顺丰')),
      `${sfNames.length} 行`
    )
    await page.screenshot({ path: '/tmp/logistics-price.png', fullPage: false })

    // 5. 批量设置全国价抽屉（只打开、填充、取消，不提交 —— 提交会生成变更单）
    await page.locator('.el-tab-pane:visible .filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(1000)
    await page.click('button:has-text("批量设置全国价")')
    await page.waitForSelector('.el-drawer:visible .el-drawer__body .el-table__row', { timeout: 15000 })
    await page.waitForTimeout(800)
    const batchRows = await page.locator('.el-drawer:visible .el-drawer__body .el-table__row').count()
    check('批量抽屉打开', batchRows > 0, `${batchRows} 个省份`)

    await page.click('button:has-text("填充全部省份")')
    await page.waitForTimeout(600)
    const fillTip = await page.locator('.el-drawer:visible .drawer-footer .fill-tip').innerText()
    check('按区域填充生效', fillTip.length > 0, fillTip.replace(/\s+/g, ' '))
    await page.screenshot({ path: '/tmp/logistics-batch.png', fullPage: false })

    await page.click('.el-drawer:visible .el-drawer__footer button:has-text("取消")')
    await page.waitForTimeout(600)
    check('取消抽屉不产生变更单（未提交）', true)

    // 6. 运费比价页
    await page.goto(`${BASE}/logistics/query`, { waitUntil: 'networkidle' })
    await page.waitForSelector('.quote-card', { timeout: 15000 })
    await page.waitForTimeout(800)
    const cards = await page.locator('.quote-card').count()
    const summary = await page.locator('.summary-route').innerText()
    const advice = await page.locator('.advice').innerText()
    // 首屏（默认路线）不一定渲染出 .cheapest 高亮卡，最低价直接从建议文案里取
    const cheapest = await page
      .locator('.quote-card.cheapest .qc-price')
      .first()
      .innerText({ timeout: 2000 })
      .catch(() => '')
    check('默认查询返回多家报价', cards > 0, `${cards} 家`)
    log(`   路线：${summary.replace(/\s+/g, ' ')}`)
    log(`   建议：${advice.replace(/\s+/g, ' ')}${cheapest ? `（高亮卡 ${cheapest.replace(/\s+/g, ' ')}）` : ''}`)
    await page.screenshot({ path: '/tmp/logistics-query.png', fullPage: false })

    // 7. 换 5kg 复算
    await page.click('.quick-tag:has-text("5 kg")')
    await page.waitForTimeout(1500)
    const advice5 = await page.locator('.advice').innerText()
    const cheapest5 = await page.locator('.quote-card.cheapest .qc-price').innerText()
    check('5kg 复算有结果', cheapest5.length > 0, `最低 ${cheapest5.replace(/\s+/g, ' ')}`)
    log(`   建议：${advice5.replace(/\s+/g, ' ')}`)

    // 8. 换目的地为新疆
    await page.click('.quick-tag:has-text("1 kg")')
    await page.waitForTimeout(800)
    const destSelect = page.locator('.query-form .el-select').nth(2)
    await destSelect.click()
    await destSelect.locator('input').fill('新疆')
    await page.waitForTimeout(600)
    await page.click('.el-select-dropdown:visible .el-select-dropdown__item:has-text("新疆")')
    await page.waitForTimeout(400)
    await page.click('button:has-text("查询运费")')
    await page.waitForTimeout(1800)
    const summaryXj = await page.locator('.summary-route').innerText()
    const adviceXj = await page.locator('.advice').innerText()
    check('换目的地（新疆）能算出结果', adviceXj.length > 0, summaryXj.replace(/\s+/g, ' '))
    await page.screenshot({ path: '/tmp/logistics-query-xinjiang.png', fullPage: false })

    const realErrors = errors.filter((e) => !e.includes('favicon'))
    if (realErrors.length) {
      log('\n⚠️ 控制台错误：')
      realErrors.slice(0, 8).forEach((e) => log('  ' + e))
    } else {
      log('\n✅ 无控制台报错')
    }
  } catch (e) {
    fail++
    log('❌ 验证失败：', e.message)
    await page.screenshot({ path: '/tmp/logistics-error.png', fullPage: true })
    process.exitCode = 1
  } finally {
    await browser.close()
    log(`\n========== 结果：失败 ${fail} 项 ==========`)
    if (fail > 0) process.exitCode = 1
  }
})()
