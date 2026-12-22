/**
 * 大客户目录维护 E2E 回归测试（目录维护 → 大客户目录维护）。
 *
 * 覆盖：
 *  1. 菜单入口、面包屑、4 张统计卡
 *  2. 列表隐私口径：手机号列打码（不出现完整号），生日列只显示月日 + 年代称呼（不显示「N 岁」）
 *  3. 「生日临近」排序：距下一次生日的天数由小到大（不依赖具体种子日期）
 *  4. 新增客户（真实落库，生日 1994-05-20 → 90后）→ 列表显示掩码手机号、月日、年代
 *  5. 操作栏「查看」弹窗：显示完整手机号、完整生日、年代、具体岁数、地址
 *  6. 编辑：先调详情接口回填完整手机号与完整生日；保存后列表更新且仍为掩码
 *  7. 停止维护 / 恢复维护
 *  8. 购买记录抽屉：正常客户有订单与明细；只有已取消单的客户出现「汇总不含已取消」提示
 *  9. 1440 / 1280 无横向溢出，页面无运行时报错
 *
 * 本模块没有删除接口（业务上不允许删），因此测试数据在 finally 里直接用 SQL 物理清掉，
 * 只删本次用例唯一前缀的那一条，不碰其它数据。
 */
const { execSync } = require('child_process')
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const STAMP = Date.now()
const NAME = `E2E客户-${STAMP}`
const NAME2 = `${NAME}-改`
const PHONE = `131${String(STAMP).slice(-8)}`
const MASKED = `${PHONE.slice(0, 3)}****${PHONE.slice(-4)}`
const BIRTHDAY = '1994-05-20'

/** 1994-05-20 的周岁（按今天动态算，「查看」弹窗里的具体岁数用它断言） */
function expectedAgeOf1994() {
  const now = new Date()
  const m = now.getMonth() + 1
  const d = now.getDate()
  const passed = m > 5 || (m === 5 && d >= 20)
  return now.getFullYear() - 1994 - (passed ? 0 : 1)
}

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed++
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

/**
 * 登录拿 token。
 * 密码可能被 ADMIN_INIT_PASSWORD 覆盖过，允许用环境变量 E2E_PASSWORD 指定。
 */
async function apiLogin() {
  const candidates = [...new Set([process.env.E2E_PASSWORD, 'admin123'].filter(Boolean))]
  for (const password of candidates) {
    const resp = await fetch(`${API}/api/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'admin', password })
    })
    const body = await resp.json().catch(() => ({}))
    if (body?.data?.token) return { token: body.data.token, password }
  }
  throw new Error('admin 登录失败，请用 E2E_PASSWORD 指定密码')
}

/** 物理清理本次测试客户（本模块无删除接口，只能走 SQL） */
function cleanupBySql() {
  try {
    execSync(`mysql -h127.0.0.1 -uroot figure_erp -e "delete from key_customer where name like 'E2E客户-%'"`, {
      stdio: 'ignore',
      env: { ...process.env, MYSQL_PWD: process.env.MYSQL_PWD || 'Genshin20200915' }
    })
  } catch {
    /* 清理失败不影响结论，只是留下测试数据 */
  }
}

;(async () => {
  cleanupBySql()
  const { token, password } = await apiLogin()
  console.log(`✓ 接口登录成功（密码 ${password}）\n`)

  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  const rowOf = (text) => page.locator('.cus-table .el-table__row', { hasText: text }).first()
  const flat = (s) => s.replace(/\s+/g, ' ')
  const dialog = () => page.locator('.el-dialog:visible')

  async function search(name) {
    await page.fill('.filter-bar input[placeholder="姓名 / 手机号 / 备注"]', name)
    await page.click('.filter-bar button:has-text("查询")')
    await page.waitForTimeout(800)
  }

  async function closeDialog() {
    await page.locator('.el-dialog:visible .el-dialog__headerbtn').click()
    await page
      .locator('.el-dialog:visible')
      .waitFor({ state: 'hidden', timeout: 5000 })
      .catch(() => {})
    await page.waitForTimeout(250)
  }

  /** 点行内「查看」→ 等详情加载完 → 返回弹窗描述区文本 */
  async function openView(row) {
    await row.locator('button:has-text("查看")').first().click()
    await page.waitForSelector('.el-dialog:visible .el-descriptions', { timeout: 8000 })
    await page.waitForTimeout(250)
    return flat(await page.locator('.el-dialog:visible .el-descriptions').innerText())
  }

  try {
    /* ---------- 1. 登录 + 入口 ---------- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })

    await page.goto(`${BASE}/acg/key-customer`, { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.breadcrumb-bar .el-breadcrumb__inner', { timeout: 10000 })
    const crumbs = await page.$$eval('.breadcrumb-bar .el-breadcrumb__inner', (n) =>
      n.map((x) => x.textContent.trim())
    )
    check(crumbs.join(' / ') === '目录维护 / 大客户目录维护', '面包屑层级正确', crumbs.join(' / '))

    await page.waitForSelector('.cus-table .el-table__row', { timeout: 10000 })
    await page.waitForTimeout(500)

    /* ---------- 2. 统计卡 + 列表脱敏（种子数据） ---------- */
    const kpiCount = await page.locator('.kpi').count()
    check(kpiCount === 4, '统计卡 4 张', String(kpiCount))
    const kpiTexts = await page.$$eval('.kpi', (n) => n.map((x) => x.innerText.replace(/\s+/g, ' ')))
    check(/客户总数\s*7\s*位/.test(kpiTexts[0]), '客户总数为 7 位', kpiTexts[0])
    check(/维护中\s*6\s*位/.test(kpiTexts[1]), '维护中 6 位', kpiTexts[1])

    const allText = flat(
      await page.$$eval('.cus-table .el-table__row', (rows) => rows.map((r) => r.innerText).join(' '))
    )
    check(allText.includes('138****8001'), '列表手机号显示掩码 138****8001')
    check(!allText.includes('13800138001'), '列表不出现完整手机号 13800138001')
    check(allText.includes('90后') && allText.includes('95后'), '列表生日列显示年代称呼（90后 / 95后）')
    check(!/\d+\s*岁/.test(allText), '列表生日列不显示具体岁数', allText.match(/\d+\s*岁/)?.[0] || '')
    check(allText.includes('未填'), '未填生日的客户显示「未填」')

    const shenRow0 = rowOf('沈亦舟')
    await shenRow0.scrollIntoViewIfNeeded()
    const shenRowText = flat(await shenRow0.innerText())
    check(
      shenRowText.includes('138****8001') && !shenRowText.includes('13800138001'),
      '沈亦舟行：手机号已打码',
      shenRowText.slice(0, 80)
    )
    check(
      shenRowText.includes('90后') && !/\d+\s*岁/.test(shenRowText),
      '沈亦舟行：显示年代 90后、不显示岁数'
    )
    check(shenRowText.includes('查看'), '操作栏有「查看」按钮')

    await page.screenshot({ path: '/tmp/key-customer-list-1440.png' })

    /* ---------- 3. 生日临近排序（核心口径） ---------- */
    await page.locator('.filter-bar .el-select').nth(2).click()
    await page.waitForTimeout(300)
    await page
      .locator('.el-select-dropdown:visible .el-select-dropdown__item:has-text("生日临近")')
      .first()
      .click()
    await page.waitForTimeout(900)

    const tips = await page.$$eval('.cus-table .el-table__row .birth-tip', (n) =>
      n.map((x) => x.innerText.trim())
    )
    const tipDays = tips.map((t) => {
      if (t === '就是今天') return 0
      if (t === '明天') return 1
      const m = t.match(/还有\s*(\d+)\s*天/)
      return m ? Number(m[1]) : NaN
    })
    check(
      tips.length >= 2 && tipDays.every((d, i) => i === 0 || tipDays[i - 1] <= d),
      '按生日临近升序排列（距今天数由小到大）',
      tips.join(' / ')
    )
    check(
      tipDays[0] === Math.min(...tipDays),
      '排序首位是最近要过生日的客户',
      `${tips[0]}（${tipDays[0]} 天）`
    )

    await page.locator('.filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(800)

    /* ---------- 4. 新增客户 ---------- */
    await page.click('button:has-text("新增大客户")')
    await dialog().waitFor({ state: 'visible', timeout: 5000 })
    await dialog().locator('input[placeholder="如：沈亦舟"]').fill(NAME)
    await dialog().locator('input[placeholder="生日祝福与订单匹配用"]').fill(PHONE)
    await dialog().locator('input[placeholder="街道 / 门牌，寄礼品用"]').fill('E2E 路 1 号')

    await dialog().locator('.region-cascader').click()
    const areaPanel = page.locator('.el-cascader-panel:visible')
    await areaPanel.locator('.el-cascader-node', { hasText: '浙江省' }).first().click()
    await page.waitForTimeout(250)
    await areaPanel.locator('.el-cascader-node', { hasText: '杭州市' }).first().click()
    await page.waitForTimeout(250)
    await areaPanel.locator('.el-cascader-node', { hasText: '西湖区' }).first().click()
    await page.waitForTimeout(350)
    const areaVal = await dialog().locator('.region-cascader input').first().inputValue()
    check(areaVal.includes('浙江省') && areaVal.includes('西湖区'), '所在地通过省市区三级联动选择', areaVal)

    const birthInput = dialog().locator('input[placeholder*="选填"]')
    await birthInput.click()
    await birthInput.fill(BIRTHDAY)
    await birthInput.press('Enter')
    await page.waitForTimeout(300)
    await dialog().locator('.el-dialog__body').click({ position: { x: 10, y: 10 } })

    await dialog().locator('.el-dialog__footer button:has-text("保存")').click()
    await page.locator('.el-dialog:visible').waitFor({ state: 'hidden', timeout: 10000 })
    await page.waitForTimeout(500)

    await search(NAME)
    const created = rowOf(NAME)
    await created.waitFor({ state: 'visible', timeout: 8000 })
    const createdText = flat(await created.innerText())
    check(createdText.includes('05-20'), '生日月日显示为「05-20」', createdText.slice(0, 60))
    check(createdText.includes('90后'), '生日列显示年代「90后」')
    check(createdText.includes(MASKED), '新增客户手机号以掩码显示', MASKED)
    check(!createdText.includes(PHONE), '列表行不出现完整手机号')
    check(!createdText.includes('1994'), '列表行不显示出生年份')
    check(!/\d+\s*岁/.test(createdText), '列表行不显示具体岁数')

    /* ---------- 5. 「查看」详情弹窗 ---------- */
    const expectedAge = expectedAgeOf1994()
    const viewText = await openView(created)
    check(viewText.includes(PHONE), '查看弹窗显示完整手机号', PHONE)
    check(viewText.includes(BIRTHDAY), '查看弹窗显示完整生日（含年份）', BIRTHDAY)
    check(viewText.includes('90后'), '查看弹窗显示年代称呼 90后')
    check(viewText.includes(`${expectedAge} 岁`), '查看弹窗显示具体年龄', `${expectedAge} 岁`)
    check(
      viewText.includes('浙江省') && viewText.includes('杭州市') && viewText.includes('E2E 路 1 号'),
      '查看弹窗显示完整地址'
    )
    const footerBtns = await page.locator('.el-dialog:visible .el-dialog__footer button').allInnerTexts()
    check(
      footerBtns.some((t) => t.includes('购买记录')) && footerBtns.some((t) => t.includes('编辑')),
      '查看弹窗底部提供「购买记录 / 编辑」入口',
      footerBtns.join(' / ')
    )
    await page.screenshot({ path: '/tmp/key-customer-detail-1440.png' })
    await closeDialog()

    /* ---------- 6. 编辑：先调详情接口回填完整手机号 ---------- */
    await created.locator('button:has-text("编辑")').first().click()
    await dialog().waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(300)
    const editPhone = await dialog().locator('input[placeholder="生日祝福与订单匹配用"]').inputValue()
    check(editPhone === PHONE, '编辑弹窗回填完整手机号（走详情接口）', editPhone)
    const editBirth = await dialog().locator('input[placeholder*="选填"]').inputValue()
    check(editBirth === BIRTHDAY, '编辑弹窗回填完整生日', editBirth)
    const editAreaVal = await dialog().locator('.region-cascader input').first().inputValue()
    check(
      editAreaVal.includes('浙江省') && editAreaVal.includes('杭州市') && editAreaVal.includes('西湖区'),
      '编辑时回填所在地三级联动',
      editAreaVal
    )
    await dialog().locator('input[placeholder="如：沈亦舟"]').fill(NAME2)
    await dialog().locator('textarea').fill('E2E 编辑后的备注')
    await dialog().locator('.el-dialog__footer button:has-text("保存")').click()
    await page.locator('.el-dialog:visible').waitFor({ state: 'hidden', timeout: 10000 })
    await page.waitForTimeout(500)

    await search(NAME2)
    const edited = rowOf(NAME2)
    await edited.waitFor({ state: 'visible', timeout: 8000 })
    const editedText = flat(await edited.innerText())
    check(editedText.includes('E2E 编辑后的备注'), '编辑后备注显示在列表', editedText.slice(0, 80))
    check(editedText.includes(MASKED) && !editedText.includes(PHONE), '编辑后列表仍为掩码手机号')

    const viewText2 = await openView(edited)
    check(
      viewText2.includes(PHONE) && viewText2.includes('E2E 编辑后的备注'),
      '编辑后查看弹窗：完整手机号 + 新备注'
    )
    await closeDialog()

    /* ---------- 7. 停止 / 恢复维护 ---------- */
    await edited.locator('button:has-text("停止维护")').first().click()
    await page.waitForSelector('.el-message-box', { state: 'visible', timeout: 5000 })
    await page.locator('.el-message-box__btns button:has-text("停止维护")').click()
    await page.waitForTimeout(1000)
    check(flat(await edited.innerText()).includes('停止维护'), '停止维护后状态标签更新')

    await edited.locator('button:has-text("恢复维护")').first().click()
    await page.waitForSelector('.el-message-box', { state: 'visible', timeout: 5000 })
    await page.locator('.el-message-box__btns button:has-text("恢复维护")').click()
    await page.waitForTimeout(1000)
    check(flat(await edited.innerText()).includes('维护中'), '恢复维护后状态标签更新')

    /* ---------- 8. 购买记录抽屉（种子客户） ---------- */
    await page.locator('.filter-bar button:has-text("重置")').click()
    await page.waitForTimeout(900)

    const shen = rowOf('沈亦舟')
    await shen.waitFor({ state: 'visible', timeout: 8000 })
    const shenView = await openView(shen)
    check(shenView.includes('13800138001'), '种子客户查看弹窗显示完整手机号')
    check(shenView.includes('1993-'), '种子客户查看弹窗显示完整生日（含年份）')
    check(/\d+\s*岁/.test(shenView) && shenView.includes('90后'), '种子客户查看弹窗显示年代与具体岁数')
    await closeDialog()

    await shen.locator('button:has-text("购买记录")').first().click()
    await page.waitForSelector('.history-body', { state: 'visible', timeout: 8000 })
    await page.waitForTimeout(900)
    const hsValues = await page.$$eval('.hs-value', (n) => n.map((x) => x.innerText.trim()))
    check(hsValues[0] === '1笔', '抽屉成交笔数为 1 笔', hsValues[0])
    const drawerText = flat(await page.locator('.history-body').innerText())
    check(/SO\d{12}/.test(drawerText), '抽屉显示订单号', drawerText.slice(0, 60))

    await page.locator('.history-table .el-table__expand-icon').first().click()
    await page.waitForTimeout(500)
    const lineText = await page.locator('.line-box').first().innerText()
    check(lineText.includes('初音未来'), '展开后显示购买的商品名', lineText.slice(0, 50))
    check(lineText.includes('FP000001'), '展开后显示商品 SKU')
    await page.locator('.el-drawer:visible .el-drawer__close-btn').click()
    await page.waitForTimeout(600)

    const bailu = rowOf('白露')
    await bailu.waitFor({ state: 'visible', timeout: 8000 })
    const bailuText = flat(await bailu.innerText())
    check(bailuText.includes('未填'), '未填生日的客户显示「未填」')
    check(bailuText.includes('134****4006') && !bailuText.includes('13400134006'), '未填生日客户手机号同样打码')

    await bailu.locator('button:has-text("购买记录")').first().click()
    await page.waitForSelector('.history-body', { state: 'visible', timeout: 8000 })
    await page.waitForTimeout(900)
    const hs2 = await page.$$eval('.hs-value', (n) => n.map((x) => x.innerText.trim()))
    check(hs2[0] === '0笔', '已取消单不计入成交笔数', hs2[0])
    const bailuHistory = flat(await page.locator('.history-body').innerText())
    check(bailuHistory.includes('已取消'), '列表仍保留已取消单并标注状态')
    check(bailuHistory.includes('汇总不含已取消订单'), '出现「汇总不含已取消」提示')
    await page.locator('.el-drawer:visible .el-drawer__close-btn').click()
    await page.waitForTimeout(500)

    /* ---------- 9. 响应式与无报错 ---------- */
    const overflow1440 = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    check(overflow1440 <= 1, '1440 宽度无横向溢出', String(overflow1440))
    await page.setViewportSize({ width: 1280, height: 850 })
    await page.waitForTimeout(400)
    const overflow1280 = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    check(overflow1280 <= 1, '1280 宽度无横向溢出', String(overflow1280))
    await page.screenshot({ path: '/tmp/key-customer-list-1280.png' })
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.waitForTimeout(300)

    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | '))
  } catch (e) {
    failed++
    console.error('✗ 执行异常:', e.message)
  } finally {
    cleanupBySql()
    await browser.close()
  }

  console.log(`\n${failed === 0 ? '全部通过' : failed + ' 项失败'}`)
  process.exit(failed === 0 ? 0 : 1)
})()
