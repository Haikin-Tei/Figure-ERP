/**
 * 手办库存列表（库存）E2E 回归测试（库存管理 → 手办库存列表）。
 *
 * 覆盖：
 *  1. 菜单入口、面包屑「库存管理 / 手办库存列表」
 *  2. 统计卡 4 张都有值，且与列表数据对得上
 *  3. 列表从后端加载库存（后端由入库单确认入库后累加，这里只读不造数据）
 *  3.1 在库时间列：标题存在；每行「N 天」= 今天 − 最近入库日期（自然日差）；<30 绿 / 30~89 黄 / ≥90 红
 *  4. 关键字筛选、仓库筛选、排序切换（含「在库最久↓」按在库天数从大到小）
 *  5. 库位明细抽屉：点开后能看到仓库 / 货架与数量，最近入库下方显示「在库 N 天」
 *  6. 缩略图点开看大图（el-image 预览，Esc 关闭）
 *  7. 无运行时报错
 *
 * 本页只读，不写库，所以不需要前置清理。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

let failed = 0
/** 与后端同口径：今天 − 入库日期（自然日差，只看日期） */
function dayDiff(dateStr) {
  const [y, m, d] = String(dateStr).slice(0, 10).split('-').map(Number)
  const now = new Date()
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  return Math.round((today - new Date(y, m - 1, d)) / 86400000)
}
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed++
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

;(async () => {
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1560, height: 900 } })

  const errors = []
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(msg.text())
  })
  page.on('pageerror', (err) => errors.push(String(err)))

  try {
    /* ---------- 登录 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', 'admin123')
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    check(true, '登录成功')

    /* ---------- 1. 菜单进入 ---------- */
    // 子菜单默认收起，先展开「库存管理」
    await page.locator('.el-sub-menu__title:has-text("库存管理")').click()
    await page.waitForTimeout(400)
    await page.locator('.el-menu-item:has-text("手办库存列表")').click()
    await page.waitForURL('**/stock/figure', { timeout: 15000 })
    check(true, '菜单「库存管理 → 手办库存列表」可进入', page.url())

    const crumb = (await page.locator('.breadcrumb-bar').innerText()).replace(/\s+/g, ' ').trim()
    check(crumb.includes('库存管理') && crumb.includes('手办库存列表'), '面包屑层级正确', crumb)

    /* ---------- 2. 统计卡 ---------- */
    await page.waitForSelector('.el-table__row', { timeout: 15000 })
    const statValues = await page.locator('.stat-value').allInnerTexts()
    const stats = statValues.map((t) => t.replace(/[^\d.]/g, '')).filter((t) => t !== '')
    check(stats.length === 4, '四张统计卡都有数值', statValues.join(' | '))
    check(Number(stats[0]) >= 1, '在库款式数 > 0', stats[0])
    check(Number(stats[1]) >= 1, '在库总件数 > 0', stats[1])
    check(Number(stats[2]) >= 0, '库存金额已展示', stats[2])

    /* ---------- 3. 列表 ---------- */
    const rowCount = await page.locator('.el-table__body .el-table__row').count()
    check(rowCount >= 1, '库存列表有数据', `${rowCount} 行`)

    const bodyText = await page.locator('.el-table__body').innerText()
    check(/件/.test(bodyText), '数量列带「件」单位')
    check(/¥/.test(bodyText), '金额列带 ¥ 符号')

    /* ---------- 3.1 在库时间列 ---------- */
    const headers = (await page.locator('.el-table__header-wrapper th .cell').allInnerTexts()).map((t) => t.trim())
    const daysIdx = headers.indexOf('在库时间')
    const inboundIdx = headers.indexOf('最近入库')
    check(headers.includes('在库时间'), '表头新增「在库时间」列', headers.join(' | '))

    // 读当前列表每行的最近入库 / 在库时间文本与标签样式
    const readRows = async () => {
      const rows = page.locator('.el-table__body .el-table__row')
      const n = await rows.count()
      const out = []
      for (let i = 0; i < n; i++) {
        const cells = (await rows.nth(i).locator('td .cell').allInnerTexts()).map((t) =>
          t.replace(/\s+/g, ' ').trim()
        )
        const tag = rows.nth(i).locator('.stock-days-tag')
        const tagClass = (await tag.count()) ? await tag.first().getAttribute('class') : ''
        const tagText = (await tag.count()) ? (await tag.first().innerText()).replace(/\s+/g, ' ').trim() : ''
        out.push({ inbound: cells[inboundIdx] || '', daysCell: cells[daysIdx] || '', tagClass: tagClass || '', tagText })
      }
      return out
    }

    const daysRows = await readRows()
    const expectedDays = daysRows.map((r) => (/^\d{4}-\d{2}-\d{2}/.test(r.inbound) ? dayDiff(r.inbound) : null))
    check(
      daysRows.length >= 1 && daysRows.every((r, i) => expectedDays[i] !== null && r.tagText === `${expectedDays[i]} 天`),
      '在库时间 = 今天 − 最近入库日期（自然日差）',
      daysRows.map((r, i) => `${r.inbound.slice(0, 10)} → ${r.tagText}（应 ${expectedDays[i]} 天）`).join(' | ')
    )
    check(
      daysRows.every((r, i) => {
        const d = expectedDays[i]
        const want = d >= 90 ? 'el-tag--danger' : d >= 30 ? 'el-tag--warning' : 'el-tag--success'
        return r.tagClass.includes(want)
      }),
      '在库时间配色：<30 天绿 / 30~89 天黄 / ≥90 天红',
      daysRows.map((r) => r.tagClass.replace(/el-tag--(small|plain)/g, '').trim()).join(' | ')
    )
    const tipText = await page.locator('.data-tip').innerText()
    check(
      tipText.includes('在库时间') && tipText.includes('30 天') && tipText.includes('在库最久'),
      '筛选栏提示说明在库时间口径与提醒阈值',
      tipText.replace(/\s+/g, ' ').trim()
    )

    // 状态标签只在「已下架 / 已停用」时渲染，正常在售不显示标签；
    // 原断言里的「在售」字样代码中并不存在（历史遗留），改为断言名称列有内容
    const nameText = await page
      .locator('.el-table__body .product-name .name-text')
      .first()
      .innerText()
    check(nameText.trim().length > 0, '商品名称正常展示', nameText.trim())

    /* ---------- 4. 关键字筛选 ---------- */
    const keywordInput = page.locator('.filter-bar input').first()
    await keywordInput.fill('孤独')
    await page.locator('.filter-bar button:has-text("查询")').click()
    await page.waitForTimeout(700)
    const kwRows = await page.locator('.el-table__body .el-table__row').count()
    const kwText = await page.locator('.el-table__body').innerText()
    check(kwRows === 1 && kwText.includes('孤独'), '关键字「孤独」筛选命中 1 条', `${kwRows} 行`)

    /* ---------- 5. 重置 + 仓库筛选 ---------- */
    await page.locator('.filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(700)
    const resetRows = await page.locator('.el-table__body .el-table__row').count()
    check(resetRows === rowCount, '重置后恢复全量', `${resetRows} 行`)

    const selects = page.locator('.filter-bar .el-select')
    await selects.nth(0).click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible').first().click()
    await page.waitForTimeout(800)
    const whRows = await page.locator('.el-table__body .el-table__row').count()
    check(whRows >= 1, '按仓库筛选后仍有数据', `${whRows} 行`)

    await page.locator('.filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(700)

    /* ---------- 6. 排序切换 ---------- */
    await page.locator('.filter-bar .el-select').nth(1).click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible:has-text("库存金额")').first().click()
    await page.waitForTimeout(800)
    const amountRows = await page.locator('.el-table__body .el-table__row').count()
    check(amountRows >= 1, '切换「库存金额↓」排序后正常返回', `${amountRows} 行`)

    // 「在库最久↓」：入库越早（在库天数越大）越靠前，方便优先推销难卖的货
    await page.locator('.filter-bar .el-select').nth(1).click()
    await page.waitForTimeout(300)
    await page.locator('.el-select-dropdown__item:visible:has-text("在库最久")').first().click()
    await page.waitForTimeout(800)
    const oldestRows = await readRows()
    const oldestDays = oldestRows.map((r) => {
      const m = r.tagText.match(/^(\d+) 天$/)
      return m ? Number(m[1]) : null
    })
    check(
      oldestDays.length >= 1 &&
        oldestDays.every((v, i) => v !== null && (i === 0 || oldestDays[i - 1] >= v)),
      '切换「在库最久↓」后按在库天数从大到小排列',
      oldestDays.join(' → ')
    )

    /* ---------- 7. 库位明细抽屉 ---------- */
    await page.locator('.el-table__row').first().locator('button:has-text("库位明细")').click()
    // 页面上还有「个人信息」等抽屉，按标题定位到本页的那个
    const drawer = page.locator('.el-drawer').filter({ hasText: '库位明细' }).last()
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(600)
    const drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(drawerText.includes('库位明细'), '抽屉标题为「库位明细」')
    check(/上海库|北京库|广州库/.test(drawerText), '抽屉里能看到仓库名')
    check(/件/.test(drawerText) && /¥/.test(drawerText), '抽屉明细含数量与金额')
    check(drawerText.includes('在库件数') && drawerText.includes('库存金额'), '抽屉顶部有汇总信息')
    check(drawerText.includes('在库时间'), '抽屉明细表头含「在库时间」')
    const locDays = await drawer
      .locator('.el-table__row')
      .evaluateAll((rows) =>
        rows.map((row) => {
          const tds = row.querySelectorAll('td')
          const last = tds[tds.length - 1]
          return { inbound: (last?.querySelector('div:first-child')?.textContent || '').trim(), days: (last?.querySelector('.loc-days')?.textContent || '').replace(/\s+/g, ' ').trim() }
        })
      )
    check(
      locDays.length >= 1 &&
        locDays.every((r) => {
          if (!/^\d{4}-\d{2}-\d{2}/.test(r.inbound)) return r.days === ''
          return r.days === `在库 ${dayDiff(r.inbound)} 天`
        }),
      '抽屉每个库位显示「在库 N 天」且与入库日期一致',
      locDays.map((r) => `${r.inbound.slice(0, 10)} ${r.days}`).join(' | ')
    )

    await page.keyboard.press('Escape')
    await page.waitForTimeout(400)

    /* ---------- 8. 缩略图点开看大图 ---------- */
    // 与「产品列表 / 作品目录」同一套 el-image + preview-src-list 写法
    const thumbs = page.locator('.el-table__body .thumb.el-image')
    const thumbCount = await thumbs.count()
    check(thumbCount >= 1, '列表缩略图用 el-image 渲染', `${thumbCount} 张`)

    // 有图的才可点；无图走首字占位，不该出现可点光标
    const curRows = await page.locator('.el-table__body .el-table__row').count()
    const emptyThumbs = await page.locator('.el-table__body .thumb-empty').count()
    check(
      thumbCount + emptyThumbs === curRows,
      '每行都有图或占位',
      `图 ${thumbCount} + 占位 ${emptyThumbs} = ${curRows}`
    )

    const viewer = page.locator('.el-image-viewer__wrapper')
    await thumbs.first().click()
    await viewer.waitFor({ state: 'visible', timeout: 8000 })
    check(true, '点击缩略图弹出大图预览')

    await page.waitForTimeout(900)
    const bigLoaded = await page
      .locator('.el-image-viewer__img')
      .evaluate((img) => img.complete && img.naturalWidth > 0)
      .catch(() => false)
    check(bigLoaded, '预览里的大图已加载')

    await page.keyboard.press('Escape')
    await viewer.waitFor({ state: 'hidden', timeout: 5000 })
    check(true, 'Esc 可关闭预览')

    /* ---------- 9. 运行时报错 ---------- */
    const realErrors = errors.filter(
      (e) => !e.includes('favicon') && !e.includes('Download the Vue Devtools')
    )
    check(realErrors.length === 0, '无运行时报错', realErrors.slice(0, 3).join(' | '))
  } catch (e) {
    failed++
    console.error('✗ 执行异常：', e.message)
  } finally {
    await browser.close()
  }

  console.log(failed === 0 ? '\n全部通过' : `\n失败 ${failed} 项`)
  process.exit(failed === 0 ? 0 : 1)
})()
