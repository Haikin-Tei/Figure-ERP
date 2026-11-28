/**
 * 作品目录页（目录维护 → 作品目录及维护）验证
 *
 * 覆盖点：
 *  1. 表格只剩 7 列（封面 / 作品 / 类型 / 版权·制作 / 标签 / 状态 / 操作），
 *     「热度」「月销 / 累计」「选品潜力」三列已移除；
 *  2. 页面不再有指标卡、Tab、「录热度」「趋势」入口；
 *  3. 编辑弹窗不再有「热度与销量」区块（当前热度 / 近30天销量 / 累计销量）；
 *  4. 排序下拉只剩「最近录入优先」「发行年份从新到旧」；
 *  5. 新增 → 搜索命中 → 编辑保存（不传热度字段）→ 删除 → 再查为空，全链路可用；
 *  6. 编辑不传 heatScore / monthlySales / totalSales 时，后端原值保持不变
 *     （MyBatis-Plus 默认 NOT_NULL 策略，null 字段不进 UPDATE）。
 *
 * 前置：后端 8080、前端 5173 均已启动，admin / admin123 可用。
 * 运行：cd front && node scripts/verify-acg-catalog.cjs
 *
 * 数据隔离：只操作本次运行创建的临时作品（名称带随机后缀），跑完即删除，不动种子数据。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const RUN = Date.now().toString().slice(-6)
const TEMP_NAME = `E2E 临时作品-${RUN}`
const TEMP_NAME_RAW = `E2E テスト-${RUN}`

let fail = 0
const log = (...a) => console.log(...a)
const check = (label, ok, detail) => {
  if (!ok) fail++
  log(`${ok ? '✅' : '❌'} ${label}${detail ? ' —— ' + detail : ''}`)
}

/* ---------- 接口层：确认编辑不传热度不会清零 ---------- */
async function apiLogin() {
  const r = await fetch(`${API}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: 'admin123' })
  })
  const body = await r.json()
  return body.data.token
}

async function apiGet(token, path) {
  const r = await fetch(API + path, { headers: { Authorization: 'Bearer ' + token } })
  return r.json()
}

;(async () => {
  /* ============ 1. 接口层：不传热度字段是否保持原值 ============ */
  log('\n【1】编辑不传热度字段，原值是否保留')
  const token = await apiLogin()
  const page0 = await apiGet(token, '/api/acg/page?page=1&size=1&sortBy=createDesc')
  const sample = page0.data.records[0]
  if (!sample) {
    log('⚠️  库里没有作品，跳过接口层校验（页面部分照常跑）')
  } else {
    const before = (await apiGet(token, `/api/acg/${sample.id}`)).data
    const putBody = {
      name: before.name,
      workType: before.workType,
      releaseStatus: before.releaseStatus,
      workCode: before.workCode || undefined,
      releaseYear: before.releaseYear,
      status: before.status,
      tags: before.tags,
      // 刻意不带 heatScore / monthlySales / totalSales
    }
    await fetch(`${API}/api/acg/${sample.id}`, {
      method: 'PUT',
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify(putBody)
    })
    const after = (await apiGet(token, `/api/acg/${sample.id}`)).data
    check('heatScore 保留', before.heatScore === after.heatScore, `${before.heatScore} → ${after.heatScore}`)
    check('monthlySales 保留', before.monthlySales === after.monthlySales, `${before.monthlySales} → ${after.monthlySales}`)
    check('totalSales 保留', before.totalSales === after.totalSales, `${before.totalSales} → ${after.totalSales}`)
  }

  /* ============ 2. 页面结构 ============ */
  log('\n【2】页面结构与文案')
  const browser = await chromium.launch({
    executablePath: '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    headless: true
  })
  const page = await browser.newPage({ viewport: { width: 1600, height: 1000 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
  await page.fill('input[placeholder*="账号"]', 'admin')
  await page.fill('input[type="password"]', 'admin123')
  await page.click('button:has-text("登")')
  await page.waitForURL(/\/(home|dashboard)$/, { timeout: 20000 })
  await page.goto(BASE + '/acg/catalog', { waitUntil: 'networkidle' })
  await page.waitForSelector('.el-table__row', { timeout: 15000 })
  await page.waitForTimeout(800)

  const heads = (await page.locator('.el-table__header th').allInnerTexts()).map((s) => s.trim()).filter(Boolean)
  check(
    '表头正好 7 列，且无热度 / 月销 / 选品潜力',
    heads.join('|') === '封面|作品|类型|版权 / 制作|标签|状态|操作',
    heads.join(' | ')
  )
  check('页面无指标卡', (await page.locator('.kpi').count()) === 0)
  check('页面无 Tab', (await page.locator('.el-tabs__item').count()) === 0)

  const cardText = await page.locator('.card').first().innerText()
  for (const kw of ['热度', '月销', '选品潜力', '录热度', '趋势']) {
    check(`页面文本不含「${kw}」`, !cardText.includes(kw))
  }

  const sortOptions = await page.locator('.filter-bar .el-select').last().locator('option').count().catch(() => 0)
  // 用 el-select 展开读真实选项
  await page.locator('.filter-bar .el-select').last().click()
  await page.waitForTimeout(400)
  const opts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
  check(
    '排序下拉只剩两项（最近录入 / 发行年份）',
    opts.length === 2 && opts.join('|').includes('最近录入') && opts.join('|').includes('发行年份'),
    opts.join(' | ') || `DOM option=${sortOptions}`
  )
  await page.keyboard.press('Escape')
  await page.waitForTimeout(300)
  await page.screenshot({ path: '/tmp/acg-list-trimmed.png' })

  /* ============ 3. 编辑弹窗 ============ */
  log('\n【3】编辑弹窗不再有「热度与销量」')
  await page.locator('.el-table__row').first().locator('button:has-text("编辑")').click()
  await page.waitForSelector('.el-dialog', { state: 'visible', timeout: 10000 })
  await page.waitForTimeout(600)
  const dlgText = await page.locator('.el-dialog').first().innerText()
  for (const kw of ['热度与销量', '当前热度', '近30天销量', '累计销量']) {
    check(`弹窗不含「${kw}」`, !dlgText.includes(kw))
  }
  check('弹窗仍保留「其他」区块', dlgText.includes('其他'))
  check('弹窗仍保留封面图', dlgText.includes('封面图'))
  check('弹窗仍保留标签', dlgText.includes('标签'))
  await page.screenshot({ path: '/tmp/acg-edit-trimmed.png' })
  await page.click('.el-dialog__footer button:has-text("取消")')
  await page.waitForSelector('.el-dialog', { state: 'hidden', timeout: 10000 })

  /* ============ 4. 新增 → 搜索 → 编辑 → 删除 ============ */
  log('\n【4】增删改链路')
  await page.click('button:has-text("新增作品")')
  await page.waitForSelector('.el-dialog', { state: 'visible' })
  await page.waitForTimeout(400)
  await page.fill('input[placeholder*="葬送的芙莉莲"]', TEMP_NAME)
  await page.fill('input[placeholder*="日文"]', TEMP_NAME_RAW)
  const createDlg = await page.locator('.el-dialog').first().innerText()
  check('新增弹窗也不含「热度与销量」', !createDlg.includes('热度与销量'))
  await page.click('.el-dialog__footer button:has-text("保存")')
  await page.waitForSelector('.el-dialog', { state: 'hidden', timeout: 10000 })
  check('新增成功（弹窗已关闭）', true)

  await page.fill('input[placeholder*="作品名"]', TEMP_NAME)
  await page.click('button:has-text("查询")')
  await page.waitForTimeout(1200)
  const rows = await page.locator('.el-table__row').count()
  check('新作品可被搜索到', rows === 1, `${rows} 行`)
  const rowText = rows ? await page.locator('.el-table__row').first().innerText() : ''
  check('行内显示原名与「未编号」', rowText.includes(TEMP_NAME_RAW) && rowText.includes('未编号'))

  await page.locator('.el-table__row').first().locator('button:has-text("编辑")').click()
  await page.waitForSelector('.el-dialog', { state: 'visible' })
  await page.waitForTimeout(400)
  await page.fill('.el-dialog textarea', 'E2E：编辑不传热度字段')
  await page.click('.el-dialog__footer button:has-text("保存")')
  await page.waitForSelector('.el-dialog', { state: 'hidden', timeout: 10000 })
  check('编辑保存成功', true)

  await page.locator('.el-table__row').first().locator('button:has-text("删除")').click()
  await page.waitForSelector('.el-message-box', { state: 'visible' })
  const boxText = await page.locator('.el-message-box').innerText()
  check('删除确认文案已去掉热度说法', !boxText.includes('热度') && boxText.includes('作品下拉'))
  await page.click('.el-message-box button:has-text("删除")')
  await page.waitForTimeout(1500)
  await page.click('button:has-text("查询")')
  await page.waitForTimeout(1200)
  const left = await page.locator('.el-table__row').count()
  check('删除后查不到该作品', left === 0, `${left} 行`)

  check('无前端运行时报错', pageErrors.length === 0, pageErrors.join(' | '))
  await browser.close()

  log(fail === 0 ? '\n全部通过' : `\n${fail} 项失败`)
  process.exit(fail === 0 ? 0 : 1)
})().catch((e) => {
  console.error('脚本异常：', e)
  process.exit(1)
})
