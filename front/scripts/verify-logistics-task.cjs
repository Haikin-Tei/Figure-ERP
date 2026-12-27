/**
 * 物流单列表改版（v2.39）E2E 回归：混合任务列表 + 销售发货物流 + 退货确认接收。
 *
 * 接口层：
 *  1. 混合列表：销售待发货（SALE 虚拟行）/ 回收退货（RETURN 虚拟行）/ 物流单（LOGISTICS）三类行字段
 *  2. 筛选：关键字（单号 / 来源单号 / 运单号 / 收件人 / 电话 / 商品名）、来源、统一状态
 *  3. 权限开关：canShip / canConfirmReceive 按角色（物流专员 / 销售专员 / 财务专员 / 管理员）返回
 *  4. 发货物流：物流专员对销售待发货单发货 → 生成物流单（T 运输中，sourceType=S、来源单号）
 *     + 销售单 P→S（发货时间、备注留痕、重复发货被拦、无权角色 403）
 *  5. 确认接收：销售专员对回收待收货单确认接收（补录快递信息）→ 回收单 P→R（已接收）
 *     + 重复确认被拦、无权角色 403
 *  6. 确认到达：物流单 T→A；统计卡随各动作变化
 *
 * 页面层：
 *  7. 菜单入口、5 张统计卡、统计卡点击筛选、来源下拉筛选（销售订单 / 回收退货 / 手工单）
 *  8. 销售待发货行「发货物流」：弹窗回填销售单地址 / 收件人 / 运费，提交后行变运输中物流单（带来源单号）
 *  9. 回收待接收行「确认接收」：弹窗补录快递公司 / 单号，提交后行变已接收
 * 10. 物流单行「确认到达」；三种来源详情抽屉（销售单 / 回收单 / 物流单）
 * 11. 角色按钮可见性：销售专员（无发货物流，可确认接收，无物流单操作）、
 *     物流专员（可发货 / 可确认接收 / 可确认到达）、财务专员（只读）
 * 12. 1440 / 1280 无页面横向滚动；全程无 pageerror
 *
 * 测试数据统一以 E2E-LT- 开头（客户名 / 备注），临时角色账号 lt_ 前缀；
 * finally 里用 SQL 物理清理本脚本创建的销售单、回收单、物流单及临时账号。
 */
const { chromium } = require('playwright-core')
const { execFileSync } = require('child_process')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const CHROME = process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
const MYSQL_PWD = process.env.MYSQL_PWD || 'Genshin20200915'

const RUN = String(Date.now()).slice(-7)
const TAG = `E2E-LT-${RUN}`
const CUSTOMER_SALE1 = `${TAG}-销售1`
const CUSTOMER_SALE2 = `${TAG}-销售2`
const CUSTOMER_SALE3 = `${TAG}-销售3`
const CUSTOMER_REC1 = `${TAG}-回收1`
const CUSTOMER_REC2 = `${TAG}-回收2`
const CUSTOMER_REC3 = `${TAG}-回收3`
const ITEM_PREFIX = `${TAG}-手办`
const ADDR_DETAIL1 = `文三路 90 号 ${RUN} 室`
const ADDR_DETAIL2 = `文三路 128 号 ${RUN} 室`
const ADDR_DETAIL3 = `文三路 256 号 ${RUN} 室`
const PRODUCT = { id: 16, name: '初音未来 胡桃夹子 景品手办', code: 'FP000001', price: 299, weight: 450 }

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
const sleep = (ms) => new Promise((res) => setTimeout(res, ms))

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
const isForbidden = (r) => r.body?.code === 403 || r.status === 403
const isBusinessError = (r) => r.body?.code === 1000

async function apiLogin() {
  const candidates = [process.env.E2E_PASSWORD, 'admin123', 'admin123'].filter(Boolean)
  for (const password of candidates) {
    const r = await api('POST', '/api/auth/login', null, { username: 'admin', password })
    if (isOk(r) && dataOf(r)?.token) return { token: dataOf(r).token, password }
  }
  throw new Error('admin 登录失败，请用 E2E_PASSWORD 指定密码')
}
async function loginApi(username, password) {
  const r = await api('POST', '/api/auth/login', null, { username, password })
  if (!isOk(r)) throw new Error(`登录失败 ${username}：${msgOf(r)}`)
  return dataOf(r).token
}

function nowString() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

async function tasks(token, params = {}) {
  const qs = new URLSearchParams({ page: '1', size: '50', ...params }).toString()
  const r = await api('GET', `/api/logistics/orders/tasks?${qs}`, token)
  if (!isOk(r)) throw new Error(`查询任务列表失败：${msgOf(r)}`)
  return dataOf(r)
}
async function summaryOf(token = adminToken) {
  const r = await api('GET', '/api/logistics/orders/tasks/summary', token)
  if (!isOk(r)) throw new Error(`查询任务统计失败：${msgOf(r)}`)
  return dataOf(r)
}
async function createSale(customerName, addressDetail, remark) {
  const r = await api('POST', '/api/orders', adminToken, {
    channel: 'PDD',
    orderTime: nowString(),
    customerName,
    customerPhone: '13900001234',
    warehouseId: 1,
    province: '浙江省',
    city: '杭州市',
    district: '西湖区',
    addressDetail,
    receiverAddress: `浙江省 杭州市 西湖区 ${addressDetail}`,
    freightAmount: 12,
    remark,
    items: [
      {
        productId: PRODUCT.id,
        productName: PRODUCT.name,
        productCode: PRODUCT.code,
        unitPrice: PRODUCT.price,
        quantity: 2
      }
    ]
  })
  if (!isOk(r)) throw new Error(`创建销售单失败：${msgOf(r)}`)
  const detail = dataOf(await api('GET', `/api/orders/${dataOf(r)}`, adminToken))
  return detail
}
async function createRecycle(customerName, itemName, extra = {}) {
  const r = await api('POST', '/api/recycle', adminToken, {
    customerName,
    customerPhone: '13800005678',
    itemName,
    itemCondition: 'MISB',
    quantity: 2,
    expectedAmount: 150,
    offerAmount: 120,
    remark: TAG,
    ...extra
  })
  if (!isOk(r)) throw new Error(`创建回收单失败：${msgOf(r)}`)
  return dataOf(await api('GET', `/api/recycle/${dataOf(r)}`, adminToken))
}

/* ---------------- DB 清理 ---------------- */
function cleanupDb() {
  const sql = [
    "DELETE loi FROM logistics_order_item loi JOIN logistics_order lo ON loi.logistics_id = lo.id WHERE lo.remark LIKE 'E2E-LT-%' OR lo.source_no IN (SELECT order_no FROM sales_order WHERE customer_name LIKE 'E2E-LT-%');",
    "DELETE lo FROM logistics_order lo WHERE lo.remark LIKE 'E2E-LT-%' OR lo.source_no IN (SELECT order_no FROM sales_order WHERE customer_name LIKE 'E2E-LT-%');",
    "DELETE soi FROM sales_order_item soi JOIN sales_order so ON soi.order_id = so.id WHERE so.customer_name LIKE 'E2E-LT-%';",
    "DELETE FROM sales_order WHERE customer_name LIKE 'E2E-LT-%';",
    "DELETE FROM recycle_order WHERE customer_name LIKE 'E2E-LT-%';",
    "DELETE FROM sys_user WHERE username LIKE 'lt\\_%';"
  ].join(' ')
  try {
    execFileSync('mysql', ['-h127.0.0.1', '-uroot', 'figure_erp', '-e', sql], {
      env: { ...process.env, MYSQL_PWD },
      stdio: 'pipe'
    })
    console.log('[cleanup] 已清理 E2E-LT- 销售单 / 回收单 / 物流单与 lt_ 临时账号')
  } catch (e) {
    console.log('[cleanup] DB 清理失败：' + String(e.stderr || e.message).slice(0, 300))
  }
}

/* ---------------- 页面小工具 ---------------- */
async function search(page, keyword) {
  await page.locator('.query-form input[placeholder^="单号 / 来源单号"]').fill(keyword)
  await page.locator('.query-form button', { hasText: '查询' }).click()
  await page.waitForTimeout(950)
  return page.locator('.table-card .el-table__row')
}
async function pickOption(page, optionText, exact = false) {
  await page.waitForTimeout(400)
  const dropdown = page.locator('.el-select-dropdown:visible').last()
  await dropdown.waitFor({ state: 'visible', timeout: 6000 })
  const items = dropdown.locator('.el-select-dropdown__item')
  if (exact) {
    await items.filter({ hasText: new RegExp(`^${escRe(optionText)}$`) }).first().click()
  } else {
    await items.filter({ hasText: optionText }).first().click()
  }
  await page.waitForTimeout(350)
}
async function openPage(browser, username, password, errors, label) {
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 950 } })
  const p = await ctx.newPage()
  p.on('pageerror', (e) => errors.push(`[${label}] ${e.message}`))
  await p.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await p.fill('input[placeholder="登录账号"]', username)
  await p.fill('input[placeholder="登录密码"]', password)
  await p.click('button.submit-btn')
  await p.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
  await p.goto(`${BASE}/logistics/orders`, { waitUntil: 'networkidle' })
  await p.waitForSelector('.stat-card', { timeout: 12000 })
  await p.waitForTimeout(900)
  return { ctx, p }
}
async function waitSuccessToast(page, text, timeout = 8000) {
  await page.waitForFunction(
    (t) => {
      const els = Array.from(document.querySelectorAll('.el-message--success'))
      return els.some((el) => (el.textContent || '').includes(t))
    },
    text,
    { timeout }
  )
  return page.locator('.el-message--success', { hasText: text }).last().innerText().catch(() => '')
}

;(async () => {
  cleanupDb()
  const login = await apiLogin()
  adminToken = login.token
  console.log(`✓ 接口登录成功（密码 ${login.password}），RUN=${RUN}\n`)

  /* ==================== 0. 临时角色账号 ==================== */
  const accs = {
    log: { username: `lt_log_${RUN}`, password: `Pw${RUN}x`, realName: 'E2E物流专员', role: 'LOGISTICS_STAFF' },
    sal: { username: `lt_sal_${RUN}`, password: `Pw${RUN}y`, realName: 'E2E销售专员', role: 'SALES_STAFF' },
    fin: { username: `lt_fin_${RUN}`, password: `Pw${RUN}z`, realName: 'E2E财务专员', role: 'FINANCE_STAFF' }
  }
  const tokens = {}
  for (const acc of Object.values(accs)) {
    const r = await api('POST', '/api/system/users', adminToken, {
      username: acc.username,
      realName: acc.realName,
      role: acc.role,
      status: 1,
      password: acc.password
    })
    if (!isOk(r)) throw new Error(`创建临时账号失败 ${acc.username}：${msgOf(r)}`)
    tokens[acc.username.split('_')[1]] = await loginApi(acc.username, acc.password)
  }
  console.log('✓ 临时角色账号：物流专员 / 销售专员 / 财务专员')

  /* ==================== 1. 基线统计 ==================== */
  const base0 = await summaryOf()
  console.log('  基线统计:', JSON.stringify(base0))

  /* ==================== 2. 造销售待发货单 ×3、回收待收货单 ×3 ==================== */
  const sale1 = await createSale(CUSTOMER_SALE1, ADDR_DETAIL1, TAG)
  const sale2 = await createSale(CUSTOMER_SALE2, ADDR_DETAIL2, TAG)
  const sale3 = await createSale(CUSTOMER_SALE3, ADDR_DETAIL3, TAG)
  const rec1 = await createRecycle(CUSTOMER_REC1, `${ITEM_PREFIX}1`, { expressCompany: '顺丰速运', trackingNo: `SF${RUN}` })
  const rec2 = await createRecycle(CUSTOMER_REC2, `${ITEM_PREFIX}2`)
  const rec3 = await createRecycle(CUSTOMER_REC3, `${ITEM_PREFIX}3`)
  check(
    sale1.status === 'P' && sale2.status === 'P' && sale3.status === 'P',
    '接口创建 3 张销售订单均为「待发货 P」',
    `${sale1.orderNo} / ${sale2.orderNo} / ${sale3.orderNo}`
  )
  check(
    rec1.status === 'P' && rec2.status === 'P' && rec3.status === 'P',
    '接口创建 3 张回收单均为「待收货 P」',
    `${rec1.recycleNo} / ${rec2.recycleNo} / ${rec3.recycleNo}`
  )

  const s1 = await summaryOf()
  check(
    s1.pendingShip === base0.pendingShip + 3 &&
      s1.pendingReceive === base0.pendingReceive + 3 &&
      s1.total === base0.total + 6,
    '统计卡：待发货 +3、待接收 +3、全部任务 +6',
    `pendingShip ${base0.pendingShip}→${s1.pendingShip}, pendingReceive ${base0.pendingReceive}→${s1.pendingReceive}, total ${base0.total}→${s1.total}`
  )

  /* ==================== 3. 混合列表：销售待发货行 & 回收待接收行字段 ==================== */
  const saleRows = await tasks(adminToken, { keyword: CUSTOMER_SALE1 })
  const saleRow = saleRows.records.find((r) => r.kind === 'SALE' && r.sourceId === sale1.id)
  check(!!saleRow && saleRows.total === 1, '关键字搜客户名命中 1 条销售待发货虚拟行', `total=${saleRows.total}`)
  if (saleRow) {
    check(saleRow.sourceType === 'S' && saleRow.sourceTypeText === '销售订单', '销售行来源：S / 销售订单', `${saleRow.sourceType}/${saleRow.sourceTypeText}`)
    check(saleRow.status === 'PENDING_SHIP' && saleRow.statusText === '待发货', '销售行统一状态：PENDING_SHIP / 待发货', `${saleRow.status}/${saleRow.statusText}`)
    check(!!saleRow.originLabel && saleRow.originLabel !== '—', '销售行发货地取发货仓', `originLabel=${saleRow.originLabel}`)
    check(saleRow.destLabel.includes('浙江省 杭州市 西湖区'), '销售行收货地拼省市区', `destLabel=${saleRow.destLabel}`)
    check((saleRow.destAddress || '').includes(ADDR_DETAIL1), '销售行详细地址展示门牌号', String(saleRow.destAddress))
    check(
      (saleRow.productSummary || '').includes('初音未来') && saleRow.totalQuantity === 2 && Number(saleRow.totalWeight) === PRODUCT.weight * 2,
      '销售行手办摘要 / 件数 / 按档案带盒重量估算',
      `${saleRow.productSummary} | ${saleRow.totalQuantity} 件 | ${saleRow.totalWeight}g / ${saleRow.weightLabel}`
    )
    check(saleRow.receiverPhone == null && /^139\*{4}1234$/.test(saleRow.receiverPhoneMasked || ''), '销售行只下发掩码手机号', String(saleRow.receiverPhoneMasked))
    check(saleRow.canShip === true && saleRow.canConfirmReceive === false, '管理员：销售行 canShip=true、canConfirmReceive=false')
    check(saleRow.canEdit === false && saleRow.canCancel === false && saleRow.canDelete === false && !saleRow.nextStatus, '销售行无物流单编辑 / 取消 / 流转开关')
  }

  const recRows = await tasks(adminToken, { keyword: CUSTOMER_REC1 })
  const recRow = recRows.records.find((r) => r.kind === 'RETURN' && r.sourceId === rec1.id)
  check(!!recRow && recRows.total === 1, '关键字搜回收客户名命中 1 条退货虚拟行', `total=${recRows.total}`)
  if (recRow) {
    check(recRow.sourceType === 'R' && recRow.sourceTypeText === '回收单', '退货行来源：R / 回收单', `${recRow.sourceType}/${recRow.sourceTypeText}`)
    check(recRow.status === 'PENDING_RECEIVE' && recRow.statusText === '待接收', '退货行统一状态：PENDING_RECEIVE / 待接收', `${recRow.status}/${recRow.statusText}`)
    check(recRow.originLabel === '客户寄回' && recRow.destLabel === '工作室', '退货行路线：客户寄回 → 工作室', `${recRow.originLabel} → ${recRow.destLabel}`)
    check(recRow.productSummary === `${ITEM_PREFIX}1` && recRow.totalQuantity === 2, '退货行展示回收商品与件数', `${recRow.productSummary} × ${recRow.totalQuantity}`)
    check(recRow.expressCompany === '顺丰速运' && recRow.trackingNo === `SF${RUN}`, '退货行展示客户寄回快递公司 / 单号', `${recRow.expressCompany} ${recRow.trackingNo}`)
    check(recRow.canShip === false && recRow.canConfirmReceive === true, '管理员：退货行 canConfirmReceive=true、canShip=false')
  }

  /* ==================== 4. 筛选：来源 / 状态 / 关键字 ==================== */
  const onlySale = await tasks(adminToken, { sourceType: 'S', keyword: CUSTOMER_SALE1 })
  check(onlySale.total === 1 && onlySale.records.every((r) => r.sourceType === 'S'), '来源=S 筛选只返回销售来源行', `total=${onlySale.total}`)
  const onlyRec = await tasks(adminToken, { sourceType: 'R', keyword: ITEM_PREFIX })
  check(onlyRec.total === 3 && onlyRec.records.every((r) => r.sourceType === 'R' && r.kind === 'RETURN'), '来源=R + 关键字回收商品名命中 3 条退货行', `total=${onlyRec.total}`)
  const statusPendingShip = await tasks(adminToken, { status: 'PENDING_SHIP', keyword: TAG })
  check(statusPendingShip.total === 3 && statusPendingShip.records.every((r) => r.status === 'PENDING_SHIP'), '状态=待发货筛选命中 3 条销售行', `total=${statusPendingShip.total}`)
  const statusPendingReceive = await tasks(adminToken, { status: 'PENDING_RECEIVE', keyword: CUSTOMER_SALE1 })
  check(statusPendingReceive.total === 0 && statusPendingReceive.records.length === 0, '状态与关键字交叉过滤无结果时返回空分页', `total=${statusPendingReceive.total}`)
  const crossFilter = await tasks(adminToken, { status: 'PENDING_RECEIVE', sourceType: 'R', keyword: TAG })
  check(crossFilter.total === 3 && crossFilter.records.every((r) => r.status === 'PENDING_RECEIVE' && r.sourceType === 'R'), '来源+状态组合筛选命中 3 条退货行', `total=${crossFilter.total}`)
  const badStatus = await api('GET', '/api/logistics/orders/tasks?status=BAD', adminToken)
  check(badStatus.body?.code === 1003, '非法状态码被参数校验拒绝（1003）', msgOf(badStatus))

  /* ==================== 5. 权限开关（混合列表） ==================== */
  const salSale = (await tasks(tokens.sal, { keyword: CUSTOMER_SALE1 })).records[0]
  const salRec = (await tasks(tokens.sal, { keyword: CUSTOMER_REC1 })).records[0]
  check(salSale?.canShip === false && salRec?.canConfirmReceive === true, '销售专员：销售行不能发货、退货行可确认接收', `canShip=${salSale?.canShip}, canConfirmReceive=${salRec?.canConfirmReceive}`)

  const logSale = (await tasks(tokens.log, { keyword: CUSTOMER_SALE1 })).records[0]
  const logRec = (await tasks(tokens.log, { keyword: CUSTOMER_REC1 })).records[0]
  check(logSale?.canShip === true && logRec?.canConfirmReceive === true, '物流专员：销售行可发货、退货行可确认接收', `canShip=${logSale?.canShip}, canConfirmReceive=${logRec?.canConfirmReceive}`)

  const finSale = (await tasks(tokens.fin, { keyword: CUSTOMER_SALE1 })).records[0]
  const finRec = (await tasks(tokens.fin, { keyword: CUSTOMER_REC1 })).records[0]
  check(finSale?.canShip === false && finRec?.canConfirmReceive === false, '财务专员（执行级、非销售/物流）：发货与确认接收均不可用（只读）', `canShip=${finSale?.canShip}, canConfirmReceive=${finRec?.canConfirmReceive}`)

  const SHIP_BODY = {
    orderId: sale1.id,
    supplierCode: 'ZTO',
    waybillNo: `ZTO${RUN}`,
    originProvince: '上海市',
    originCity: '上海市',
    originDistrict: '浦东新区',
    destProvince: '浙江省',
    destCity: '杭州市',
    destDistrict: '西湖区',
    destAddress: ADDR_DETAIL1,
    receiverName: CUSTOMER_SALE1,
    receiverPhone: '13900001234',
    freightAmount: 15,
    remark: `${TAG}-发货`
  }
  const salShip = await api('POST', '/api/logistics/orders/ship', tokens.sal, SHIP_BODY)
  check(isForbidden(salShip), '销售专员调用发货物流接口被拒（403）', msgOf(salShip))
  const finShip = await api('POST', '/api/logistics/orders/ship', tokens.fin, SHIP_BODY)
  check(isForbidden(finShip), '财务专员调用发货物流接口被拒（403）', msgOf(finShip))

  const badShip = await api('POST', '/api/logistics/orders/ship', adminToken, { orderId: sale3.id })
  check(badShip.body?.code === 1003, '发货物流缺收货省份被参数校验拒绝（1003）', msgOf(badShip))
  const sale3AfterBad = dataOf(await api('GET', `/api/orders/${sale3.id}`, adminToken))
  check(sale3AfterBad.status === 'P' && !sale3AfterBad.shipTime, '校验失败后销售单仍为待发货、未写发货时间')

  const finRecv = await api('POST', `/api/logistics/orders/returns/${rec1.id}/receive`, tokens.fin, { expressCompany: '中通快递' })
  check(isForbidden(finRecv), '财务专员调用确认接收接口被拒（403）', msgOf(finRecv))
  const rec1StillP = dataOf(await api('GET', `/api/recycle/${rec1.id}`, adminToken))
  check(rec1StillP.status === 'P', '被拒后回收单仍为待收货 P')

  /* ==================== 6. 发货物流（物流专员）：生成物流单 T + 销售单 P→S ==================== */
  const shipRes = await api('POST', '/api/logistics/orders/ship', tokens.log, SHIP_BODY)
  check(isOk(shipRes) && !!dataOf(shipRes), '物流专员发货物流成功，返回物流单 id', msgOf(shipRes))
  const logId1 = dataOf(shipRes)
  const lo1 = dataOf(await api('GET', `/api/logistics/orders/${logId1}`, adminToken))
  check(!!lo1 && lo1.status === 'T' && lo1.statusText === '运输中', '物流单生成即「运输中 T」', `${lo1?.orderNo} ${lo1?.status}/${lo1?.statusText}`)
  check(lo1?.sourceType === 'S' && lo1?.sourceId === sale1.id && lo1?.sourceNo === sale1.orderNo, '物流单回写来源：S / 销售单 id / 销售单号', `${lo1?.sourceType}/${lo1?.sourceId}/${lo1?.sourceNo}`)
  check(
    lo1?.supplierCode === 'ZTO' && lo1?.supplierName === '中通快递' && lo1?.waybillNo === `ZTO${RUN}`,
    '物流单头部字段：供应商 / 运单号 / 经办人',
    `${lo1?.supplierName} ${lo1?.waybillNo} / ${lo1?.operator}`
  )
  check(
    lo1?.totalQuantity === 2 && Number(lo1?.totalWeight) === PRODUCT.weight * 2 && Number(lo1?.freightAmount) === 15,
    '物流单明细按销售单快照：2 件 / 900g / 运费 15',
    `${lo1?.totalQuantity} 件 ${lo1?.totalWeight}g ¥${lo1?.freightAmount}`
  )
  check(
    lo1?.items?.length === 1 && lo1.items[0].productName === PRODUCT.name && lo1.items[0].quantity === 2 && Number(lo1.items[0].unitWeight) === PRODUCT.weight,
    '物流单明细行：品名 / 数量 / 单件带盒重量取自商品档案',
    JSON.stringify(lo1?.items?.[0] ?? {})
  )
  check(!!lo1?.shipTime, '物流单写入发货时间', String(lo1?.shipTime))

  const sale1After = dataOf(await api('GET', `/api/orders/${sale1.id}`, adminToken))
  check(sale1After.status === 'S' && sale1After.statusText === '已发货', '销售订单自动转为「已发货 S」', `${sale1After.status}/${sale1After.statusText}`)
  check(!!sale1After.shipTime, '销售订单写入发货时间', String(sale1After.shipTime))
  check(
    (sale1After.remark || '').includes(`已发货：物流单 ${lo1.orderNo}`) && (sale1After.remark || '').includes(`中通快递 ZTO${RUN}`) && (sale1After.remark || '').includes('E2E物流专员'),
    '销售单备注追加发货留痕（时间 / 经办人 / 物流单 / 快递）',
    String(sale1After.remark).slice(-80)
  )

  const reship = await api('POST', '/api/logistics/orders/ship', adminToken, SHIP_BODY)
  check(isBusinessError(reship) && msgOf(reship).includes('只有「待发货」可以发货物流'), '已发货订单再次发货被拦（1000）', msgOf(reship))

  /* ==================== 7. 发货后的混合列表：虚拟行变物流单行 ==================== */
  const afterShipRows = await tasks(adminToken, { keyword: sale1.orderNo })
  const logRow1 = afterShipRows.records.find((r) => r.kind === 'LOGISTICS' && r.logisticsId === logId1)
  check(
    afterShipRows.total === 1 && afterShipRows.records.every((r) => r.kind === 'LOGISTICS'),
    '按销售单号搜索：待发货虚拟行已消失，只剩生成的物流单行',
    `total=${afterShipRows.total}`
  )
  if (logRow1) {
    check(logRow1.status === 'T' && logRow1.statusText === '运输中', '列表行状态：运输中 T')
    check(logRow1.sourceType === 'S' && logRow1.sourceTypeText === '销售订单' && logRow1.sourceNo === sale1.orderNo, '列表行来源：销售订单 + 来源单号')
    check(logRow1.supplierName === '中通快递' && logRow1.waybillNo === `ZTO${RUN}`, '列表行物流 / 运单：中通快递 + 运单号')
    check(logRow1.originLabel === '上海市 浦东新区' && logRow1.destLabel === '浙江省 杭州市 西湖区', '列表行路线：上海市 浦东新区 → 浙江省 杭州市 西湖区', `${logRow1.originLabel} → ${logRow1.destLabel}`)
    check(logRow1.destAddress === ADDR_DETAIL1 && logRow1.receiverPhone === '13900001234', '物流单行详细地址 / 收件电话原样返回', `${logRow1.destAddress} / ${logRow1.receiverPhone}`)
    check(logRow1.canShip === false && logRow1.canConfirmReceive === false, '物流单行 canShip / canConfirmReceive 均为 false')
    check(
      logRow1.canCancel === true && logRow1.canEdit === false && logRow1.canDelete === false && logRow1.nextStatus === 'A' && logRow1.nextStatusText === '确认到达',
      '运输中物流单：可取消 / 可确认到达，不可编辑删除（仅已创建可编辑）',
      `cancel=${logRow1.canCancel}, edit=${logRow1.canEdit}, delete=${logRow1.canDelete}, next=${logRow1.nextStatus}/${logRow1.nextStatusText}`
    )
  }
  const s2 = await summaryOf()
  check(
    s2.pendingShip === base0.pendingShip + 2 && s2.inTransit === base0.inTransit + 1 && s2.monthCreated === base0.monthCreated + 1 && s2.total === base0.total + 6,
    '发货后统计：待发货 -1、运输中 +1、本月新增物流单 +1、全部任务不变',
    `pendingShip ${s2.pendingShip}, inTransit ${s2.inTransit}, monthCreated ${s2.monthCreated}, total ${s2.total}`
  )

  /* ==================== 8. 确认接收（销售专员）：回收单 P→R ==================== */
  const receiveRes = await api('POST', `/api/logistics/orders/returns/${rec1.id}/receive`, tokens.sal, {
    expressCompany: '中通快递',
    trackingNo: `ZT${RUN}`
  })
  check(isOk(receiveRes), '销售专员确认接收退货成功', msgOf(receiveRes))
  const rec1After = dataOf(await api('GET', `/api/recycle/${rec1.id}`, adminToken))
  check(rec1After.status === 'R' && rec1After.statusText === '待验货', '回收单进入「待验货 R」', `${rec1After.status}/${rec1After.statusText}`)
  check(!!rec1After.receivedTime, '回收单写入确认收货时间', String(rec1After.receivedTime))
  check(rec1After.expressCompany === '中通快递' && rec1After.trackingNo === `ZT${RUN}`, '确认接收同时补录 / 覆盖快递公司单号', `${rec1After.expressCompany} ${rec1After.trackingNo}`)

  const recRowAfter = (await tasks(adminToken, { keyword: rec1.recycleNo })).records[0]
  check(
    recRowAfter?.kind === 'RETURN' && recRowAfter.status === 'RECEIVED' && recRowAfter.statusText === '已接收',
    '退货行统一状态变为「已接收 RECEIVED」',
    `${recRowAfter?.status}/${recRowAfter?.statusText}`
  )
  check(
    recRowAfter?.canConfirmReceive === false && recRowAfter?.expressCompany === '中通快递' && recRowAfter?.trackingNo === `ZT${RUN}`,
    '已接收行不再可确认接收，快递信息同步更新',
    `${recRowAfter?.canConfirmReceive} / ${recRowAfter?.expressCompany} ${recRowAfter?.trackingNo}`
  )
  const reReceive = await api('POST', `/api/logistics/orders/returns/${rec1.id}/receive`, adminToken, {})
  check(isBusinessError(reReceive) && msgOf(reReceive).includes('只有「待收货」可以确认接收'), '重复确认接收被拦（1000）', msgOf(reReceive))
  const s3 = await summaryOf()
  check(
    s3.pendingReceive === base0.pendingReceive + 2 && s3.receivedReturn === base0.receivedReturn + 1 && s3.total === base0.total + 6,
    '确认接收后统计：待接收 -1、已接收 +1、全部任务不变',
    `pendingReceive ${s3.pendingReceive}, receivedReturn ${s3.receivedReturn}, total ${s3.total}`
  )

  /* ==================== 9. 确认到达（物流单 T→A） ==================== */
  const arriveRes = await api('PUT', `/api/logistics/orders/${logId1}/status`, adminToken, { status: 'A' })
  check(isOk(arriveRes), '物流单确认到达成功', msgOf(arriveRes))
  const lo1After = dataOf(await api('GET', `/api/logistics/orders/${logId1}`, adminToken))
  check(lo1After.status === 'A' && lo1After.statusText === '已到达' && !!lo1After.arriveTime, '物流单进入「已到达 A」并写入到达时间', `${lo1After.status}/${lo1After.arriveTime}`)
  const arrivedRow = (await tasks(adminToken, { keyword: lo1.orderNo })).records[0]
  check(
    arrivedRow?.status === 'A' && arrivedRow?.nextStatus == null && arrivedRow?.canCancel === false,
    '已到达行无后续流转 / 不可取消',
    `next=${arrivedRow?.nextStatus}, cancel=${arrivedRow?.canCancel}`
  )
  const s4 = await summaryOf()
  check(
    s4.inTransit === base0.inTransit && s4.arrived === base0.arrived + 1 && s4.monthArrived === base0.monthArrived + 1 && s4.total === base0.total + 6,
    '确认到达后统计：运输中 -1、已到达 +1、本月到达 +1',
    `inTransit ${s4.inTransit}, arrived ${s4.arrived}, monthArrived ${s4.monthArrived}`
  )

  /* ==================== 10. 页面 E2E ==================== */
  const browser = await chromium.launch({ executablePath: CHROME, headless: true })
  const page = await browser.newPage({ viewport: { width: 1440, height: 950 } })
  const pageErrors = []
  page.on('pageerror', (e) => pageErrors.push(e.message))

  try {
    /* ---- 10.1 登录 + 菜单 + 列表骨架 ---- */
    await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
    await page.fill('input[placeholder="登录账号"]', 'admin')
    await page.fill('input[placeholder="登录密码"]', login.password)
    await page.click('button.submit-btn')
    await page.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
    await page.waitForTimeout(700)

    const menuTitle = page.locator('.sidebar-menu .el-sub-menu__title', { hasText: '物流管理' }).first()
    if ((await menuTitle.count()) === 0) {
      // 侧边栏默认收起时先展开
      await page.locator('.sidebar-menu').click({ position: { x: 10, y: 10 } }).catch(() => {})
    }
    if ((await menuTitle.count()) > 0) {
      await menuTitle.click()
      await page.waitForTimeout(400)
    }
    const menuItem = page.locator('.sidebar-menu .el-menu-item', { hasText: '物流单列表' }).first()
    check((await menuItem.count()) === 1, '左侧菜单「物流管理 → 物流单列表」存在')
    if ((await menuItem.count()) === 1) {
      await menuItem.click()
    } else {
      await page.goto(`${BASE}/logistics/orders`, { waitUntil: 'networkidle' })
    }
    await page.waitForURL(/\/logistics\/orders$/, { timeout: 10000 })
    await page.waitForSelector('.stat-card', { timeout: 12000 })
    await page.waitForTimeout(1000)

    check((await page.locator('.page-title').innerText()).includes('物流单列表'), '页面标题「物流单列表」')
    const statCards = await page.locator('.stat-card').allInnerTexts()
    check(statCards.length === 5, '顶部 5 张统计卡', statCards.map((t) => t.replace(/\s+/g, ' ').split(' ')[0]).join(' / '))
    const statText = statCards.join(' | ').replace(/\s+/g, ' ')
    check(
      statText.includes('全部任务') && statText.includes('待发货') && statText.includes('待接收') && statText.includes('运输中') && statText.includes('已到达'),
      '统计卡包含全部任务 / 待发货 / 待接收 / 运输中 / 已到达'
    )
    check(
      (await page.locator('.head-tip').innerText()).includes('销售订单待发货 → 发货物流'),
      '管理员看到完整权限提示',
      await page.locator('.head-tip').innerText()
    )
    await page.screenshot({ path: '/tmp/logistics-task-list-1440.png' })

    /* ---- 10.2 销售待发货行 → 发货物流弹窗 → 提交 ---- */
    let rows = await search(page, CUSTOMER_SALE2)
    check((await rows.count()) === 1, '按客户名搜到 1 条销售待发货行', `rows=${await rows.count()}`)
    const rowSale2 = rows.first()
    const rowSale2Text = (await rowSale2.innerText()).replace(/\s+/g, ' ')
    check(rowSale2Text.includes('销售订单') && rowSale2Text.includes('待发货'), '销售行展示来源标签「销售订单」与状态「待发货」')
    check(rowSale2Text.includes('尚未发货') && rowSale2Text.includes('发货后生成物流单'), '销售行物流列展示尚未发货提示')
    check(rowSale2Text.includes('浙江省 杭州市 西湖区') && rowSale2Text.includes(ADDR_DETAIL2), '销售行路线展示省市区与详细地址')
    check(rowSale2Text.includes('初音未来') && rowSale2Text.includes(`${PRODUCT.weight * 2} g`), '销售行展示手办摘要与估算重量', rowSale2Text.slice(0, 140))
    check(rowSale2Text.includes('139****1234') && !rowSale2Text.includes('13900001234'), '销售行手机号掩码展示')

    await rowSale2.locator('button', { hasText: '发货物流' }).click()
    const shipDlg = page.locator('.ship-dialog')
    await shipDlg.waitFor({ state: 'visible', timeout: 6000 })
    await page.waitForFunction(
      () => {
        const el = document.querySelector('.ship-dialog input[placeholder="街道、门牌号、楼栋"]')
        return !!el && el.value.length > 0
      },
      null,
      { timeout: 8000 }
    )
    await page.waitForTimeout(400)
    const shipDlgText = (await shipDlg.innerText()).replace(/\s+/g, ' ')
    check(shipDlgText.includes(sale2.orderNo), '发货弹窗标题带销售单号', sale2.orderNo)
    check(shipDlgText.includes('回写销售订单为「已发货」') && shipDlgText.includes('不可修改明细'), '发货弹窗说明：生成物流单并回写销售订单为已发货')
    check(shipDlgText.includes(PRODUCT.name) && shipDlgText.includes('件'), '发货弹窗展示销售单手办明细')

    const shipItem = (label) =>
      shipDlg.locator('.el-form-item').filter({ has: page.locator('.el-form-item__label', { hasText: label }) }).first()
    const shipProvinceItems = shipDlg
      .locator('.el-form-item')
      .filter({ has: page.locator('.el-form-item__label', { hasText: /^省$/ }) })
    const shipCityItems = shipDlg
      .locator('.el-form-item')
      .filter({ has: page.locator('.el-form-item__label', { hasText: /^市$/ }) })
    check((await shipProvinceItems.count()) === 2 && (await shipCityItems.count()) === 2, '发货弹窗发货地 / 收货地各有省、市下拉')
    const shipSectionText = async (loc) => (await loc.innerText()).replace(/\s+/g, ' ').trim()
    const originProvinceText = await shipSectionText(shipProvinceItems.nth(0))
    const originCityText = await shipSectionText(shipCityItems.nth(0))
    const destProvinceText = await shipSectionText(shipProvinceItems.nth(1))
    const destCityText = await shipSectionText(shipCityItems.nth(1))
    check(originProvinceText.includes('上海市'), '发货地省份默认上海市', originProvinceText)
    check(originCityText.includes('上海市'), '发货地城市默认上海市', originCityText)
    check(destProvinceText.includes('浙江省'), '回填销售单收货省：浙江省', destProvinceText)
    check(destCityText.includes('杭州市'), '回填销售单收货市：杭州市', destCityText)
    const districtInputs = shipDlg.locator('input[placeholder="选填"]')
    check((await districtInputs.nth(1).inputValue()) === '西湖区', '回填销售单收货区：西湖区')
    check((await shipDlg.locator('input[placeholder="街道、门牌号、楼栋"]').inputValue()) === ADDR_DETAIL2, '回填销售单详细地址', ADDR_DETAIL2)
    check((await shipDlg.locator('input[placeholder="收件人姓名"]').inputValue()) === CUSTOMER_SALE2, '回填收件人姓名')
    check((await shipDlg.locator('input[placeholder="联系电话"]').inputValue()) === '13900001234', '回填收件人电话')
    check(
      (await shipItem('运费（元）').locator('input').first().inputValue()) === '12.00' ||
        (await shipItem('运费（元）').locator('input').first().inputValue()) === '12',
      '回填销售单运费 12',
      await shipItem('运费（元）').locator('input').first().inputValue()
    )

    // 填物流信息：供应商 / 运单号 / 运费 / 备注
    await shipItem('物流供应商').locator('.el-select').click()
    await pickOption(page, '中通快递')
    await shipDlg.locator('input[placeholder="快递单号，可后补"]').fill(`ZTO-UI-${RUN}`)
    const freightInput = shipItem('运费（元）').locator('input').first()
    await freightInput.fill('18')
    await freightInput.press('Tab')
    await shipDlg.locator('textarea').fill(`${TAG}-界面发货`)
    await page.waitForTimeout(300)
    await page.screenshot({ path: '/tmp/logistics-ship-dialog-1440.png' })

    await shipDlg.locator('.el-dialog__footer button', { hasText: '确认发货' }).click()
    const shipToast = await waitSuccessToast(page, '已发货，物流单已生成')
    check(shipToast.includes('销售订单转为已发货'), '发货成功提示：物流单已生成、销售订单转为已发货', shipToast.trim())
    await shipDlg.waitFor({ state: 'hidden', timeout: 8000 })
    await page.waitForTimeout(1200)

    const sale2After = dataOf(await api('GET', `/api/orders/${sale2.id}`, adminToken))
    check(sale2After.status === 'S' && !!sale2After.shipTime, '页面发货后销售订单变为已发货并写发货时间', `${sale2After.status}/${sale2After.shipTime}`)
    const log2Row = (await api('GET', `/api/logistics/orders/tasks?page=1&size=20&keyword=${encodeURIComponent(sale2.orderNo)}`, adminToken)).body?.data?.records?.[0]
    const logId2 = log2Row?.logisticsId
    check(log2Row?.kind === 'LOGISTICS' && log2Row?.status === 'T' && log2Row?.waybillNo === `ZTO-UI-${RUN}` && log2Row?.supplierCode === 'ZTO', '页面发货生成物流单：运输中、供应商中通、运单号正确', `${log2Row?.orderNo} ${log2Row?.status}`)
    check(
      Number(log2Row?.freightAmount) === 18 && log2Row?.sourceType === 'S' && log2Row?.sourceNo === sale2.orderNo,
      '页面发货物流单：运费 18、来源销售订单 + 来源单号',
      `freight=${log2Row?.freightAmount}, source=${log2Row?.sourceType}/${log2Row?.sourceNo}`
    )
    check(
      ((await api('GET', `/api/orders/${sale2.id}`, adminToken)).body?.data?.remark || '').includes(`已发货：物流单 ${log2Row?.orderNo}`),
      '页面发货同样在销售单备注留下发货痕迹'
    )

    rows = page.locator('.table-card .el-table__row')
    await page.waitForFunction(
      (no) => {
        const rs = Array.from(document.querySelectorAll('.table-card .el-table__row'))
        return rs.some((r) => (r.textContent || '').includes(no) && (r.textContent || '').includes('运输中'))
      },
      log2Row.orderNo,
      { timeout: 8000 }
    )
    await page.waitForTimeout(300)
    const rowLog2 = page.locator('.table-card .el-table__row', { hasText: log2Row.orderNo }).first()
    const rowLog2Text = (await rowLog2.innerText()).replace(/\s+/g, ' ')
    check(
      rowLog2Text.includes('运输中') && rowLog2Text.includes('销售订单') && rowLog2Text.includes(sale2.orderNo),
      '发货后原行刷新为运输中物流单，来源标签「销售订单」+ 来源单号',
      rowLog2Text.slice(0, 160)
    )
    check(rowLog2Text.includes('中通快递') && rowLog2Text.includes(`ZTO-UI-${RUN}`), '物流单行展示供应商与运单号')
    check(
      rowLog2Text.includes('上海市 浦东新区') && rowLog2Text.includes('浙江省 杭州市 西湖区') && rowLog2Text.includes(ADDR_DETAIL2),
      '物流单行展示完整路线与详细地址'
    )
    const rowLog2Buttons = (await rowLog2.locator('button').allInnerTexts()).map((t) => t.trim()).filter(Boolean)
    check(
      rowLog2Buttons.includes('确认到达') && rowLog2Buttons.includes('更多') && !rowLog2Buttons.includes('编辑'),
      '运输中物流单操作：详情 / 确认到达 / 更多（运输中不可编辑）',
      rowLog2Buttons.join(' / ')
    )
    await page.screenshot({ path: '/tmp/logistics-task-after-ship-1440.png' })

    /* ---- 10.3 回收待接收行 → 确认接收弹窗 → 提交 ---- */
    rows = await search(page, CUSTOMER_REC2)
    check((await rows.count()) === 1, '按客户名搜到 1 条回收待接收行', `rows=${await rows.count()}`)
    const rowRec2 = rows.first()
    const rowRec2Text = (await rowRec2.innerText()).replace(/\s+/g, ' ')
    check(rowRec2Text.includes('回收单') && rowRec2Text.includes('待接收'), '退货行展示来源标签「回收单」与状态「待接收」')
    check(rowRec2Text.includes('客户寄回 → 工作室') && rowRec2Text.includes('客户寄回工作室'), '退货行路线：客户寄回 → 工作室')
    check(rowRec2Text.includes(`${ITEM_PREFIX}2`) && rowRec2Text.includes('2 件'), '退货行展示回收商品与件数')
    check(rowRec2Text.includes('客户未填快递单号'), '未填快递时展示「客户未填快递单号」')
    check((await rowRec2.locator('button', { hasText: '确认接收' }).count()) === 1, '管理员在待接收行看到「确认接收」按钮')

    await rowRec2.locator('button', { hasText: '确认接收' }).click()
    const recvDlg = page.locator('.el-dialog:visible').filter({ has: page.locator('.receive-box') })
    await recvDlg.waitFor({ state: 'visible', timeout: 6000 })
    await page.waitForTimeout(400)
    const recvBoxText = (await recvDlg.locator('.receive-box').innerText()).replace(/\s+/g, ' ')
    check(
      recvBoxText.includes(CUSTOMER_REC2) && recvBoxText.includes(`${ITEM_PREFIX}2`) && recvBoxText.includes('2 件') && recvBoxText.includes('待接收'),
      '确认接收弹窗回显客户 / 回收商品 / 当前状态',
      recvBoxText
    )
    check(
      (await recvDlg.innerText()).includes('确认后回收单进入「待验货」'),
      '确认接收弹窗说明：确认后进入待验货，可补录快递信息'
    )
    await recvDlg.locator('input[placeholder="客户寄回的快递公司，可空"]').fill('韵达快递')
    await recvDlg.locator('input[placeholder="客户寄回的运单号，可空"]').fill(`YD-UI-${RUN}`)
    await page.screenshot({ path: '/tmp/logistics-receive-dialog-1440.png' })
    await recvDlg.locator('.el-dialog__footer button', { hasText: '确认接收' }).click()
    const recvToast = await waitSuccessToast(page, '已确认接收，退货单进入待验货')
    check(recvToast.includes('退货单进入待验货'), '确认接收成功提示', recvToast.trim())
    await recvDlg.waitFor({ state: 'hidden', timeout: 8000 })

    const rec2After = dataOf(await api('GET', `/api/recycle/${rec2.id}`, adminToken))
    check(
      rec2After.status === 'R' && !!rec2After.receivedTime && rec2After.expressCompany === '韵达快递' && rec2After.trackingNo === `YD-UI-${RUN}`,
      '页面确认接收后回收单 R 且补录快递信息生效',
      `${rec2After.status}/${rec2After.expressCompany} ${rec2After.trackingNo}`
    )
    await page.waitForFunction(
      (no) => {
        const rs = Array.from(document.querySelectorAll('.table-card .el-table__row'))
        return rs.some((r) => (r.textContent || '').includes(no) && (r.textContent || '').includes('已接收'))
      },
      rec2.recycleNo,
      { timeout: 8000 }
    )
    await page.waitForTimeout(300)
    const rowRec2After = page.locator('.table-card .el-table__row', { hasText: rec2.recycleNo }).first()
    const rowRec2AfterText = (await rowRec2After.innerText()).replace(/\s+/g, ' ')
    check(rowRec2AfterText.includes('已接收') && rowRec2AfterText.includes('韵达快递') && rowRec2AfterText.includes(`YD-UI-${RUN}`), '确认后列表行变为已接收并显示补录的快递信息')
    check((await rowRec2After.locator('button', { hasText: '确认接收' }).count()) === 0, '已接收行不再显示「确认接收」按钮')

    /* ---- 10.4 页面筛选：统计卡 / 来源下拉 ---- */
    await page.locator('.query-form button', { hasText: '重置' }).click()
    await page.waitForTimeout(900)
    await page.locator('.stat-card', { hasText: '待发货' }).first().click()
    await page.waitForTimeout(900)
    const pendingShipRows = await page.locator('.table-card .el-table__row').allInnerTexts()
    check(
      pendingShipRows.length >= 1 && pendingShipRows.every((t) => t.includes('待发货') && !t.includes('运输中')),
      '点击统计卡「待发货」= 按状态筛选，列表只剩待发货行',
      `rows=${pendingShipRows.length}`
    )
    check(
      (await page.locator('.stat-card.active').innerText()).includes('待发货'),
      '统计卡「待发货」高亮为当前筛选'
    )
    await page.locator('.stat-card', { hasText: '全部任务' }).first().click()
    await page.waitForTimeout(900)
    check((await page.locator('.stat-card.active').innerText()).includes('全部任务'), '点击「全部任务」恢复全部状态')
    check((await page.locator('.table-card .el-table__row').count()) >= 5, '全部任务列表有多来源行', `rows=${await page.locator('.table-card .el-table__row').count()}`)

    const sourceSelect = page
      .locator('.query-form .field')
      .filter({ has: page.locator('label', { hasText: '来源' }) })
      .locator('.el-select')
    await sourceSelect.click()
    await pickOption(page, '销售订单')
    await page.locator('.query-form button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const sSourceRows = await page.locator('.table-card .el-table__row .source-line').allInnerTexts()
    check(
      sSourceRows.length >= 1 && sSourceRows.every((t) => t.includes('销售订单')),
      '来源筛选「销售订单」：每行来源标签均为销售订单',
      `rows=${sSourceRows.length}`
    )
    await sourceSelect.click()
    await pickOption(page, '回收退货')
    await page.locator('.query-form button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const rSourceRows = await page.locator('.table-card .el-table__row .source-line').allInnerTexts()
    check(
      rSourceRows.length >= 1 && rSourceRows.every((t) => t.includes('回收单')),
      '来源筛选「回收退货」：每行来源标签均为回收单（含已接收）',
      `rows=${rSourceRows.length}`
    )
    await sourceSelect.click()
    await pickOption(page, '手工单')
    await page.locator('.query-form button', { hasText: '查询' }).click()
    await page.waitForTimeout(900)
    const mSourceRows = await page.locator('.table-card .el-table__row .source-line').allInnerTexts()
    check(
      mSourceRows.length >= 1 && mSourceRows.every((t) => t.includes('手工单')),
      '来源筛选「手工单」：每行来源标签均为手工单（历史物流单）',
      `rows=${mSourceRows.length}`
    )
    await page.locator('.query-form button', { hasText: '重置' }).click()
    await page.waitForTimeout(900)

    /* ---- 10.5 详情抽屉：销售 / 回收 / 物流三种来源 ---- */
    rows = await search(page, CUSTOMER_SALE3)
    await rows.first().locator('button', { hasText: '详情' }).click()
    let drawer = page.locator('.el-drawer:visible')
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(800)
    let drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(
      drawerText.includes(sale3.orderNo) && drawerText.includes('待发货') && drawerText.includes('销售渠道'),
      '销售行详情抽屉：销售单号 / 状态 / 销售渠道',
      drawerText.slice(0, 140)
    )
    check(drawerText.includes('发货仓库') && drawerText.includes(ADDR_DETAIL3), '销售详情展示发货仓库与收货地址')
    check(drawerText.includes(PRODUCT.name) && drawerText.includes('件'), '销售详情展示手办明细')
    const saleDrawerActions = (await drawer.locator('.drawer-actions').innerText()).replace(/\s+/g, ' ')
    check(saleDrawerActions.includes('发货物流'), '管理员在销售详情抽屉底部可直接「发货物流」', saleDrawerActions)
    await page.screenshot({ path: '/tmp/logistics-detail-sale-1440.png' })
    await page.keyboard.press('Escape')
    await page.waitForTimeout(700)

    rows = await search(page, rec1.recycleNo)
    await rows.first().locator('button', { hasText: '详情' }).click()
    drawer = page.locator('.el-drawer:visible')
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(800)
    drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(
      drawerText.includes(rec1.recycleNo) && drawerText.includes('待验货') && drawerText.includes('回收商品'),
      '退货行详情抽屉：回收单号 / 当前状态 / 回收商品',
      drawerText.slice(0, 140)
    )
    check(drawerText.includes('中通快递') && drawerText.includes(`ZT${RUN}`) && drawerText.includes('确认收货时间'), '回收详情展示补录的快递信息与确认收货时间')
    await page.screenshot({ path: '/tmp/logistics-detail-recycle-1440.png' })
    await page.keyboard.press('Escape')
    await page.waitForTimeout(700)

    rows = await search(page, log2Row.orderNo)
    await rows.first().locator('button', { hasText: '详情' }).click()
    drawer = page.locator('.el-drawer:visible')
    await drawer.waitFor({ state: 'visible', timeout: 8000 })
    await page.waitForTimeout(800)
    drawerText = (await drawer.innerText()).replace(/\s+/g, ' ')
    check(
      drawerText.includes('来源') && drawerText.includes(`来源单号 ${sale2.orderNo}`),
      '物流单详情抽屉展示来源类型与来源单号',
      drawerText.slice(0, 180)
    )
    check(drawerText.includes('中通快递') && drawerText.includes(`ZTO-UI-${RUN}`) && drawerText.includes('¥18.00'), '物流单详情展示供应商 / 运单号 / 运费')
    check(drawerText.includes(PRODUCT.name) && drawerText.includes('手办明细'), '物流单详情展示手办明细')
    const logDrawerActions = (await drawer.locator('.drawer-actions').innerText()).replace(/\s+/g, ' ')
    check(logDrawerActions.includes('确认到达'), '物流单详情抽屉底部有「确认到达」', logDrawerActions)
    await page.screenshot({ path: '/tmp/logistics-detail-logistics-1440.png' })
    await page.keyboard.press('Escape')
    await page.waitForTimeout(700)

    /* ---- 10.6 角色按钮可见性 ---- */
    /* 销售专员：不能发货，可确认接收，物流单只读 */
    {
      const { ctx, p } = await openPage(browser, accs.sal.username, accs.sal.password, pageErrors, '销售专员')
      const tip = (await p.locator('.head-tip').innerText()).replace(/\s+/g, ' ')
      check(tip.includes('当前账号可确认接收退货'), '销售专员看到「可确认接收退货」权限提示', tip)

      let rs = await search(p, CUSTOMER_SALE3)
      check((await rs.count()) === 1, '销售专员能看到待发货行')
      const saleRowEl = rs.first()
      check(
        (await saleRowEl.locator('button', { hasText: '发货物流' }).count()) === 0 &&
          (await saleRowEl.locator('button', { hasText: '详情' }).count()) === 1,
        '销售专员在待发货行看不到「发货物流」，只有「详情」'
      )

      rs = await search(p, CUSTOMER_REC3)
      check((await rs.count()) === 1 && (await rs.first().locator('button', { hasText: '确认接收' }).count()) === 1, '销售专员在待接收行能看到「确认接收」')

      rs = await search(p, log2Row.orderNo)
      const logRowEl = rs.first()
      const logBtns = (await logRowEl.locator('button').allInnerTexts()).map((t) => t.trim()).filter(Boolean)
      check(
        logBtns.includes('详情') && !logBtns.includes('确认到达') && !logBtns.includes('编辑') && !logBtns.includes('更多'),
        '销售专员在运输中物流单行看不到 确认到达 / 编辑 / 更多',
        logBtns.join(' / ')
      )
      await p.screenshot({ path: '/tmp/logistics-role-sales-1440.png' })
      await ctx.close()
    }

    /* 物流专员：可发货 / 可确认接收 / 可确认到达 */
    {
      const { ctx, p } = await openPage(browser, accs.log.username, accs.log.password, pageErrors, '物流专员')
      const tip = (await p.locator('.head-tip').innerText()).replace(/\s+/g, ' ')
      check(tip.includes('销售订单待发货 → 发货物流'), '物流专员看到完整权限提示', tip)

      let rs = await search(p, CUSTOMER_SALE3)
      check((await rs.first().locator('button', { hasText: '发货物流' }).count()) === 1, '物流专员在待发货行能看到「发货物流」')
      rs = await search(p, CUSTOMER_REC3)
      check((await rs.first().locator('button', { hasText: '确认接收' }).count()) === 1, '物流专员在待接收行能看到「确认接收」')

      rs = await search(p, log2Row.orderNo)
      const logRowEl = rs.first()
      const logBtns = (await logRowEl.locator('button').allInnerTexts()).map((t) => t.trim()).filter(Boolean)
      check(
        logBtns.includes('确认到达') && logBtns.includes('更多') && !logBtns.includes('编辑'),
        '物流专员在运输中物流单行能看到 确认到达 / 更多，无编辑',
        logBtns.join(' / ')
      )
      await ctx.close()
    }

    /* 财务专员（执行级、非销售/物流）：只读 */
    {
      const { ctx, p } = await openPage(browser, accs.fin.username, accs.fin.password, pageErrors, '财务专员')
      const tip = (await p.locator('.head-tip').innerText()).replace(/\s+/g, ' ')
      check(tip.includes('仅可查看物流任务'), '财务专员看到只读权限提示', tip)

      let rs = await search(p, CUSTOMER_SALE3)
      check(
        (await rs.first().locator('button', { hasText: '发货物流' }).count()) === 0 &&
          (await rs.first().locator('button', { hasText: '详情' }).count()) === 1,
        '财务专员在待发货行看不到「发货物流」'
      )
      rs = await search(p, CUSTOMER_REC3)
      check((await rs.first().locator('button', { hasText: '确认接收' }).count()) === 0, '财务专员在待接收行看不到「确认接收」')
      rs = await search(p, log2Row.orderNo)
      const logBtns = (await rs.first().locator('button').allInnerTexts()).map((t) => t.trim()).filter(Boolean)
      check(
        logBtns.includes('详情') && !logBtns.includes('确认到达') && !logBtns.includes('编辑') && !logBtns.includes('更多'),
        '财务专员在运输中物流单行只有「详情」',
        logBtns.join(' / ')
      )
      await ctx.close()
    }

    /* ---- 10.7 管理员在页面确认到达（T→A） ---- */
    rows = await search(page, log2Row.orderNo)
    check((await rows.first().locator('button', { hasText: '确认到达' }).count()) === 1, '管理员在运输中物流单行看到「确认到达」')
    await rows.first().locator('button', { hasText: '确认到达' }).click()
    const box = page.locator('.el-message-box')
    await box.waitFor({ state: 'visible', timeout: 6000 })
    const boxText = (await box.innerText()).replace(/\s+/g, ' ')
    check(boxText.includes(`标记为「确认到达」`) && boxText.includes(log2Row.orderNo), '确认到达二次确认弹窗带单号', boxText.slice(0, 90))
    const boxPrimary = await box.locator('.el-message-box__btns .el-button--primary').innerText()
    check(boxPrimary.trim() === '确认到达', '确认按钮文案为「确认到达」（不出现「确认确认到达」）', boxPrimary.trim())
    await box.locator('.el-message-box__btns .el-button--primary').click()
    const arriveToast = await waitSuccessToast(page, '已确认到达')
    check(arriveToast.includes('已确认到达'), '确认到达成功提示', arriveToast.trim())
    await page.waitForFunction(
      (no) => {
        const rs = Array.from(document.querySelectorAll('.table-card .el-table__row'))
        return rs.some((r) => (r.textContent || '').includes(no) && (r.textContent || '').includes('已到达'))
      },
      log2Row.orderNo,
      { timeout: 8000 }
    )
    await page.waitForTimeout(300)
    const rowLog2Arrived = page.locator('.table-card .el-table__row', { hasText: log2Row.orderNo }).first()
    check(
      (await rowLog2Arrived.innerText()).includes('已到达') && (await rowLog2Arrived.locator('button', { hasText: '确认到达' }).count()) === 0,
      '页面确认到达后行变「已到达」，确认到达按钮消失'
    )
    const log2After = dataOf(await api('GET', `/api/logistics/orders/${logId2}`, adminToken))
    check(log2After.status === 'A' && !!log2After.arriveTime, '接口核对页面确认到达：A + 到达时间', `${log2After.status}/${log2After.arriveTime}`)

    /* ---- 10.8 布局与报错 ---- */
    await page.locator('.query-form button', { hasText: '重置' }).click()
    await page.waitForTimeout(1000)
    for (const w of [1440, 1280]) {
      await page.setViewportSize({ width: w, height: 900 })
      await page.waitForTimeout(700)
      const m = await page.evaluate(() => ({
        doc: document.documentElement.scrollWidth - window.innerWidth
      }))
      check(m.doc <= 1, `物流单列表 ${w} 页面无横向滚动`, `+${m.doc}`)
      await page.screenshot({ path: `/tmp/logistics-task-list-${w}.png` })
    }
    await page.setViewportSize({ width: 1440, height: 950 })
    await page.waitForTimeout(500)

    const finalSummary = await summaryOf()
    check(
      finalSummary.total === base0.total + 6 &&
        finalSummary.pendingShip === base0.pendingShip + 1 &&
        finalSummary.pendingReceive === base0.pendingReceive + 1 &&
        finalSummary.receivedReturn === base0.receivedReturn + 2 &&
        finalSummary.arrived === base0.arrived + 2 &&
        finalSummary.inTransit === base0.inTransit &&
        finalSummary.monthCreated === base0.monthCreated + 2 &&
        finalSummary.monthArrived === base0.monthArrived + 2,
      '最终统计：新造 6 条任务，待发货 / 待接收各剩 1（sale3 / rec3），已接收 2、已到达 2、本月新增物流单 2、本月到达 2',
      JSON.stringify(finalSummary)
    )
    check(pageErrors.length === 0, '页面无运行时报错', pageErrors.join(' | ').slice(0, 200))
  } finally {
    await browser.close().catch(() => {})
    cleanupDb()
  }

  if (failed > 0) {
    console.error(`\n共 ${failed} 项失败`)
    process.exit(1)
  }
  console.log('\n全部通过')
})().catch((err) => {
  console.error(err)
  cleanupDb()
  process.exit(1)
})
