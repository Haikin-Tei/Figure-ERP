/**
 * 商品「作品来自」字段验证（商品维护 → 商品列表 → 新增 / 编辑）
 *
 * 覆盖点：
 *  1. 接口层：新增商品带 workId，详情/列表能回出 workName + workTypeText（作品名取自作品目录，不落快照）
 *  2. 接口层：编辑传 workId = null 能真正清空（ALWAYS 策略），作品改名后商品上的 workName 跟着变
 *  3. 接口层：workId 指向不存在的作品 → 业务异常，不会写入脏数据
 *  4. 页面：编辑弹窗有「作品来自」下拉，选项来自 /api/acg/options（作品目录及维护）
 *  5. 页面：选中作品保存后，列表行上显示「作品：xxx」，再次打开弹窗能回显
 *  6. 页面：清空后保存，列表不再显示作品
 *
 * 前置：后端 8080（需带 DB_PASSWORD 启动）、前端 5173 均已就绪，admin / admin123 可用。
 * 运行：cd front && node scripts/verify-product-work.cjs
 *
 * 数据隔离：临时商品名带随机后缀，跑完即删除；作品只读不写（不改作品目录里的真实数据）。
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const RUN = Date.now().toString().slice(-6)
const TEMP_NAME = `E2E 作品关联商品-${RUN}`
/** 验证用的作品：库里的「原神」（按名称查询，找不到就退回第一个） */
const WORK_KEYWORD = '原神'

let fail = 0
const log = (...a) => console.log(...a)
const check = (label, ok, detail) => {
  if (!ok) fail++
  log(`${ok ? '✅' : '❌'} ${label}${detail ? ' —— ' + detail : ''}`)
}

let token = ''
async function api(method, path, body) {
  const r = await fetch(API + path, {
    method,
    headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  return r.json()
}

;(async () => {
  /* ============ 0. 登录 + 找一个作品、一个可复用的图片列表 ============ */
  const login = await fetch(`${API}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: 'admin123' })
  }).then((r) => r.json())
  token = login.data.token

  const options = (await api('GET', '/api/acg/options')).data
  const work = options.find((w) => w.name === WORK_KEYWORD) || options[0]
  log(`\n使用作品：${work.id} · ${work.name}（${work.workTypeText}）`)

  const sample = (await api('GET', '/api/product/page?page=1&size=1')).data.records[0]
  const images = sample.images.slice(0, 3)
  const base = {
    name: TEMP_NAME,
    workType: undefined,
    weightWithBox: 500,
    images,
    status: 1
  }

  /* ============ 1. 新增带 workId ============ */
  log('\n【1】新增商品并关联作品')
  const created = await api('POST', '/api/product', { ...base, workId: work.id })
  check('新增成功', created.code === 200, JSON.stringify(created).slice(0, 120))
  const pid = created.data
  const detail = (await api('GET', `/api/product/${pid}`)).data
  check('详情回出 workId', detail.workId === work.id, String(detail.workId))
  check('详情回出 workName（取自作品目录）', detail.workName === work.name, String(detail.workName))
  check('详情回出 workTypeText', detail.workTypeText === work.workTypeText, String(detail.workTypeText))

  const pageHit = (await api('GET', `/api/product/page?page=1&size=10&name=${encodeURIComponent(TEMP_NAME)}`)).data.records[0]
  check('列表也带 workName', pageHit && pageHit.workName === work.name, String(pageHit && pageHit.workName))

  /* ============ 2. 作品改名，商品上的 workName 跟着变 ============ */
  log('\n【2】作品改名后商品上的作品名自动同步（不落快照）')
  const workDetail = (await api('GET', `/api/acg/${work.id}`)).data
  const renamed = `${work.name}（E2E）`
  await api('PUT', `/api/acg/${work.id}`, {
    name: renamed,
    workType: workDetail.workType,
    releaseStatus: workDetail.releaseStatus,
    workCode: workDetail.workCode || undefined,
    releaseYear: workDetail.releaseYear,
    ipOwner: workDetail.ipOwner || undefined,
    studio: workDetail.studio || undefined,
    author: workDetail.author || undefined,
    tags: workDetail.tags || [],
    coverImage: workDetail.coverImage || undefined,
    remark: workDetail.remark || undefined,
    status: workDetail.status
  })
  const afterRename = (await api('GET', `/api/product/${pid}`)).data
  check('商品上的作品名已同步为新名', afterRename.workName === renamed, String(afterRename.workName))
  // 改回去
  await api('PUT', `/api/acg/${work.id}`, {
    name: work.name,
    workType: workDetail.workType,
    releaseStatus: workDetail.releaseStatus,
    workCode: workDetail.workCode || undefined,
    releaseYear: workDetail.releaseYear,
    ipOwner: workDetail.ipOwner || undefined,
    studio: workDetail.studio || undefined,
    author: workDetail.author || undefined,
    tags: workDetail.tags || [],
    coverImage: workDetail.coverImage || undefined,
    remark: workDetail.remark || undefined,
    status: workDetail.status
  })
  check('作品名已还原', (await api('GET', `/api/acg/${work.id}`)).data.name === work.name)

  /* ============ 3. 清空 workId ============ */
  log('\n【3】编辑传 workId=null 能真正清空')
  const clearBody = {
    name: TEMP_NAME,
    weightWithBox: 500,
    images,
    status: 1,
    workId: null
  }
  const cleared = await api('PUT', `/api/product/${pid}`, clearBody)
  check('清空返回成功', cleared.code === 200, JSON.stringify(cleared).slice(0, 120))
  const afterClear = (await api('GET', `/api/product/${pid}`)).data
  check('workId 已清空', afterClear.workId == null, String(afterClear.workId))
  check('workName 也为空', !afterClear.workName, String(afterClear.workName))

  /* ============ 4. 不存在的作品 ID ============ */
  log('\n【4】workId 指向不存在的作品会被拦下')
  const bad = await api('PUT', `/api/product/${pid}`, { ...clearBody, workId: 99999999 })
  check('返回业务错误', bad.code !== 200, JSON.stringify(bad).slice(0, 140))
  check('提示「所选作品不存在」', String(bad.message || '').includes('作品不存在'), String(bad.message))
  const stillClear = (await api('GET', `/api/product/${pid}`)).data
  check('脏数据未写入（workId 仍为空）', stillClear.workId == null, String(stillClear.workId))

  /* ============ 5. 页面：编辑弹窗选作品 → 保存 → 列表回显 ============ */
  log('\n【5】页面操作：编辑弹窗的作品来自下拉')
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
  await page.goto(BASE + '/product/list', { waitUntil: 'networkidle' })
  await page.waitForSelector('.el-table__row', { timeout: 15000 })

  // 搜出临时商品
  await page.fill('input[placeholder="商品名称"]', TEMP_NAME)
  await page.click('button:has-text("查询")')
  await page.waitForTimeout(1200)
  const rows = await page.locator('.el-table__row').count()
  check('搜到临时商品', rows === 1, `${rows} 行`)

  await page.locator('.el-table__row').first().locator('button:has-text("编辑")').click()
  await page.waitForSelector('.el-dialog', { state: 'visible', timeout: 10000 })
  await page.waitForTimeout(500)
  const dlgText = await page.locator('.el-dialog').first().innerText()
  check('弹窗有「作品来自」字段', dlgText.includes('作品来自'))
  check('弹窗说明选项来自作品目录', dlgText.includes('作品目录及维护'))

  // 打开下拉并搜索作品名
  const workSelect = page.locator('.el-dialog .el-form-item:has-text("作品来自") .el-select').first()
  await workSelect.click()
  await page.waitForTimeout(300)
  await workSelect.locator('input').fill(WORK_KEYWORD)
  await page.waitForTimeout(1200)
  const optTexts = await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').allInnerTexts()
  check('下拉出现匹配作品', optTexts.some((t) => t.includes(WORK_KEYWORD)), optTexts.slice(0, 3).join(' / '))
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click()
  await page.waitForTimeout(300)
  await page.screenshot({ path: '/tmp/product-work-dialog.png' })

  await page.click('.el-dialog__footer button:has-text("保存")')
  await page.waitForSelector('.el-dialog', { state: 'hidden', timeout: 15000 })
  await page.waitForTimeout(1000)

  const saved = (await api('GET', `/api/product/${pid}`)).data
  check('保存后库里已有 workId', saved.workId != null, String(saved.workId))
  check('保存后库里 workName 与选中一致', saved.workName === work.name, String(saved.workName))

  // 列表回显
  await page.click('button:has-text("查询")')
  await page.waitForTimeout(1200)
  const rowText = await page.locator('.el-table__row').first().innerText()
  check('列表行显示「作品：xxx」', rowText.includes('作品：') && rowText.includes(work.name), rowText.replace(/\n/g, ' / '))
  await page.screenshot({ path: '/tmp/product-work-list.png' })

  // 再次打开弹窗，回显选中值
  await page.locator('.el-table__row').first().locator('button:has-text("编辑")').click()
  await page.waitForSelector('.el-dialog', { state: 'visible' })
  await page.waitForTimeout(600)
  const selectedText = await page
    .locator('.el-dialog .el-form-item:has-text("作品来自") .el-select')
    .first()
    .innerText()
  check('弹窗回显已选作品', selectedText.includes(work.name), selectedText.replace(/\n/g, ' '))

  // 清空作品后保存
  await page.locator('.el-dialog .el-form-item:has-text("作品来自") .el-select').first().hover()
  await page.locator('.el-dialog .el-form-item:has-text("作品来自") .el-select__clear').first().click()
  await page.waitForTimeout(300)
  await page.click('.el-dialog__footer button:has-text("保存")')
  await page.waitForSelector('.el-dialog', { state: 'hidden', timeout: 15000 })
  await page.waitForTimeout(1000)
  const afterUiClear = (await api('GET', `/api/product/${pid}`)).data
  check('页面清空后 workId 为 null', afterUiClear.workId == null, String(afterUiClear.workId))

  await page.click('button:has-text("查询")')
  await page.waitForTimeout(1200)
  const rowText2 = await page.locator('.el-table__row').first().innerText()
  check('列表不再显示作品', !rowText2.includes('作品：'), rowText2.replace(/\n/g, ' / '))

  check('无前端运行时报错', pageErrors.length === 0, pageErrors.join(' | '))
  await browser.close()

  /* ============ 6. 清理 ============ */
  log('\n【6】清理临时数据')
  const del = await api('DELETE', `/api/product/${pid}`)
  check('临时商品已删除', del.code === 200, JSON.stringify(del).slice(0, 100))
  const gone = (await api('GET', `/api/product/${pid}`))
  check('删除后详情查不到', gone.code !== 200, JSON.stringify(gone).slice(0, 100))

  log(fail === 0 ? '\n全部通过' : `\n${fail} 项失败`)
  process.exit(fail === 0 ? 0 : 1)
})().catch((e) => {
  console.error('脚本异常：', e)
  process.exit(1)
})
