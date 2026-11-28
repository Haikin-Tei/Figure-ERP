/**
 * 请假页面「个人数据隔离」E2E 回归（员工权限管理 → 员工请假申请）
 *
 * v2.7 起请假列表只对管理级（管理员 / 总经理）开放全局数据，其余角色只能看到自己提交的单。
 * 本脚本用「临时执行级账号」从 UI 侧验证这条规则真的生效，而不只是后端接口拦住：
 *   1. 只显示 3 张统计卡（「涉及员工」对个人无意义，已隐藏）
 *   2. 筛选栏有「仅显示我提交的申请」提示
 *   3. 列表里只有自己的单，看不到张三 / 王五 / 张春秋的历史单
 *   4. 管理员代提一条后，该账号只多出这一条（数量与单号都对齐）
 *   5. 提交弹窗的申请人下拉被禁用且显示本人姓名（不再是裸 ID）
 *   6. 全程无运行时报错
 *
 * 跑法：MYSQL_PWD='xxx' node scripts/verify-leave-scope-ui.cjs
 * 依赖：后端 8080、前端 5173 已启动，admin/admin123 可登录
 */
const { chromium } = require('playwright-core')
const { execSync } = require('child_process')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

const TEST_TAG = '【自动验证隔离】'
const RUN = Date.now().toString().slice(-6)
const SCOPE_USERNAME = `scope_e2e_${RUN}`
const SCOPE_PASSWORD = 'test1234'

let failed = 0
function check(ok, label, extra = '') {
  if (ok) {
    console.log(`✓ ${label}${extra ? ' — ' + extra : ''}`)
  } else {
    failed++
    console.error(`✗ ${label}${extra ? ' — ' + extra : ''}`)
  }
}

async function api(method, path, token, body) {
  const r = await fetch(API + path, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: 'Bearer ' + token } : {})
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {})
  })
  return r.json()
}

const pad = (n) => String(n).padStart(2, '0')
const daysAgo = (n) => {
  const d = new Date()
  d.setDate(d.getDate() - n)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

let browser
let scopeUserId

async function main() {
  /* ---------- 准备：管理员登录 + 临时执行级账号 ---------- */
  const adminToken = (await api('POST', '/api/auth/login', null, { username: 'admin', password: 'admin123' }))
    ?.data?.token
  check(!!adminToken, '管理员接口登录成功')
  if (!adminToken) throw new Error('无 admin token，终止')

  const created = await api('POST', '/api/system/users', adminToken, {
    username: SCOPE_USERNAME,
    realName: '隔离验证专员',
    password: SCOPE_PASSWORD,
    role: 'FINANCE_STAFF',
    status: 1,
    remark: TEST_TAG + '临时账号'
  })
  check(created?.code === 200, '创建临时执行级账号', JSON.stringify(created))
  scopeUserId = created?.data
  if (!scopeUserId) throw new Error('账号创建失败，终止')

  /* ---------- 用 UI 登录 ---------- */
  browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage()
  const errors = []
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(msg.text())
  })
  page.on('pageerror', (err) => errors.push(String(err)))

  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.fill('input[placeholder="登录账号"]', SCOPE_USERNAME)
  await page.fill('input[placeholder="登录密码"]', SCOPE_PASSWORD)
  await page.click('button.submit-btn')
  await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
  check(true, '执行级账号 UI 登录成功')

  await page.goto(`${BASE}/staff/leave`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.filter-card', { timeout: 15000 })

  /* ---------- 1. 统计卡只有 3 张 ---------- */
  const stats = await page.locator('.stat-card').allInnerTexts()
  check(stats.length === 3, '个人视角只有 3 张统计卡（隐藏「涉及员工」）', String(stats.length))
  check(!stats.join(' ').includes('涉及员工'), '统计卡不再出现「涉及员工」')

  /* ---------- 2. 隔离提示 ---------- */
  const filterText = await page.locator('.filter-card').innerText()
  check(filterText.includes('仅显示我提交的申请'), '筛选栏有「仅显示我提交的申请」提示')

  /* ---------- 3. 别人的单一律看不到 ---------- */
  await page.waitForTimeout(600)
  const emptyVisible = await page.locator('.el-empty').isVisible().catch(() => false)
  const rows0 = await page.locator('.base-table .el-table__row').count()
  check(
    emptyVisible || rows0 === 0,
    '新账号看不到任何他人请假单（列表为空）',
    `rows=${rows0} empty=${emptyVisible}`
  )

  /* ---------- 4. 管理员代提一条，本人只多出这一条 ---------- */
  const proxied = await api('POST', '/api/leave', adminToken, {
    userId: scopeUserId,
    leaveType: 'A',
    startTime: `${daysAgo(47)}T09:00:00`,
    endTime: `${daysAgo(47)}T18:00:00`,
    reason: TEST_TAG + '管理员代提的事假'
  })
  check(proxied?.code === 200, '管理员可代他人提交（管理级才有此权限）', JSON.stringify(proxied))

  const detail = await api('GET', `/api/leave/${proxied?.data}`, adminToken)
  const expectedNo = detail?.data?.applyNo
  const expectedUserId = detail?.data?.userId
  check(expectedUserId === scopeUserId, '代提单的申请人落在目标员工名下', String(expectedUserId))

  await page.reload({ waitUntil: 'networkidle' })
  await page.waitForSelector('.base-table .el-table__row', { timeout: 15000 })
  const rows1 = await page.locator('.base-table .el-table__row').count()
  check(rows1 === 1, '本人页面只显示自己这一条单', `rows=${rows1}`)

  const tableText = await page.locator('.base-table').innerText()
  check(tableText.includes(expectedNo || '###'), '列表里就是自己那张单', expectedNo)
  check(tableText.includes('隔离验证专员'), '申请人显示为本人')

  /* ---------- 5. 提交弹窗：申请人锁死为本人 ---------- */
  await page.locator('.filter-card button:has-text("提交请假申请")').click()
  const dialog = page.locator('.el-dialog:has-text("提交请假申请")')
  await dialog.waitFor({ state: 'visible', timeout: 10000 })
  const applicantSelect = dialog.locator('.el-form-item:has-text("申请人") .el-select')
  const inputDisabled = await applicantSelect
    .locator('input')
    .isDisabled()
    .catch(() => false)
  check(inputDisabled, '非管理级提交时「申请人」下拉被禁用')
  const dialogText = await dialog.innerText()
  check(dialogText.includes('隔离验证专员'), '申请人显示本人姓名（非裸 ID）')
  check(dialogText.includes('只能为自己提交申请'), '弹窗提示「只能为自己提交申请」')
  await dialog.locator('button:has-text("取消")').click()

  check(errors.length === 0, '全程无控制台报错', errors.slice(0, 3).join(' | '))
}

function cleanup() {
  try {
    if (browser) browser.close().catch(() => {})
  } catch {
    /* ignore */
  }
  if (!process.env.MYSQL_PWD) {
    console.log('（未设置 MYSQL_PWD，跳过物理清理）')
    return
  }
  const sql = [
    `DELETE FROM leave_apply WHERE reason LIKE '${TEST_TAG}%'`,
    `DELETE FROM sys_user WHERE username = '${SCOPE_USERNAME}'`
  ].join('; ')
  try {
    execSync(`mysql -uroot figure_erp -e "${sql}"`, { env: process.env, stdio: 'pipe' })
    console.log('✓ 测试数据已物理清理')
  } catch (e) {
    console.log('✗ 物理清理失败：' + (e.stderr ? e.stderr.toString() : e.message))
  }
}

main()
  .catch((e) => {
    console.error(e)
    failed++
  })
  .finally(() => {
    cleanup()
    console.log('\n' + (failed === 0 ? '全部通过' : `失败 ${failed} 项`))
    process.exit(failed === 0 ? 0 : 1)
  })
