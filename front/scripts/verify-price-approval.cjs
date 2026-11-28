/**
 * 物流价格「变更审批流」端到端验证（接口 + 页面）。
 * 运行：node scripts/verify-price-approval.cjs
 * 前置：前端 5173、后端 8080 都在跑，且 admin/admin123 能登录。
 *
 * 覆盖点对应需求原文：
 *  - 「物流专员发起一个变更，然后会到物流主管那边进行审批」→ 场景 2
 *  - 「审批完成后方可使用」→ 场景 2 / 3（提交即下线，通过后才写新价）
 *  - 「物流专员只能经过物流主管的审批」→ 场景 2、5、7（层级 + requiredLevel）
 *  - 「物流主管需要总经理的审批」→ 场景 5
 *  - 「只有物流专员、物流主管、总经理、最高权限管理员可以看和修改」→ 场景 1、10
 *
 * 数据隔离：
 *  - 测试价格用「本次 run 独有的目的地省市」，落地后按 id 精确操作，跑完走 DELETE 变更单删掉；
 *  - 临时账号（专员 / 主管 / 总经理 / 销售 / 财务）跑完全部删除。
 *  这样不会动到种子里的真实价目，重复跑也不会互相干扰。
 *
 * 唯一残留：变更单表是审计流水，没有删除接口，每跑一次会留下十来张带「E2E」原因的单。
 * 想清干净就在开发库执行（会把 E2E 产生的单和明细一起删掉）：
 *
 *   DELETE i FROM logistics_price_change_item i
 *     JOIN logistics_price_change c ON c.id = i.change_id
 *    WHERE c.reason LIKE 'E2E%';
 *   DELETE FROM logistics_price_change WHERE reason LIKE 'E2E%';
 */
const { chromium } = require('playwright-core')

const BASE = 'http://localhost:5173'
const API = 'http://localhost:8080'
const RUN = Date.now().toString().slice(-6)
const CHROME =
  process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

// 本次 run 独占的目的地，避免和真实价目 / 上次残留冲突
const TEST_PROVINCE = `测试省${RUN}`
const TEST_CITY = `测试市${RUN}`
const SUPPLIER = 'EMS'
const ORI = { originProvince: '上海市', originCity: '上海市', originDistrict: '浦东新区' }

const ACCOUNTS = {
  staff: { username: `lp_staff_${RUN}`, password: `St${RUN}a1`, realName: '物流专员(测试)', role: 'LOGISTICS_STAFF' },
  manager: { username: `lp_mgr_${RUN}`, password: `Mg${RUN}a1`, realName: '物流主管(测试)', role: 'LOGISTICS_MANAGER' },
  gm: { username: `lp_gm_${RUN}`, password: `Gm${RUN}a1`, realName: '总经理(测试)', role: 'GM' },
  sales: { username: `lp_sales_${RUN}`, password: `Sa${RUN}a1`, realName: '销售专员(测试)', role: 'SALES_STAFF' },
  finance: { username: `lp_fin_${RUN}`, password: `Fi${RUN}a1`, realName: '财务专员(测试)', role: 'FINANCE_STAFF' }
}

let pass = 0
let fail = 0
const failures = []

function check(label, ok, detail) {
  if (ok) {
    pass++
    console.log(`  ✅ ${label}${detail ? ' —— ' + detail : ''}`)
  } else {
    fail++
    failures.push(label + (detail ? ' —— ' + detail : ''))
    console.log(`  ❌ ${label}${detail ? ' —— ' + detail : ''}`)
  }
  return ok
}

function section(title) {
  console.log(`\n【${title}】`)
}

/** 统一请求：返回 { status, body }，body 为解析后的 JSON（解析失败给 null） */
async function api(method, path, token, body) {
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  const r = await fetch(API + path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  let parsed = null
  try {
    parsed = await r.json()
  } catch {
    /* 非 JSON 响应（比如 502 页面） */
  }
  return { status: r.status, body: parsed }
}

const ok = (res) => res.body && res.body.code === 200
const msg = (res) => (res.body && res.body.message) || `<${res.status} 无响应体>`
const data = (res) => (res.body ? res.body.data : null)

async function login(username, password) {
  const r = await api('POST', '/api/auth/login', null, { username, password })
  if (!ok(r)) throw new Error(`登录失败 ${username}: ${msg(r)}`)
  return r.body.data.token
}

async function createUser(adminToken, acc) {
  const r = await api('POST', '/api/system/users', adminToken, {
    username: acc.username,
    realName: acc.realName,
    role: acc.role,
    status: 1,
    password: acc.password
  })
  if (!ok(r)) throw new Error(`建账号失败 ${acc.username}: ${msg(r)}`)
  return r.body.data
}

;(async () => {
  const adminToken = await login('admin', 'admin123')
  const createdIds = []
  let browser = null

  try {
    /* ================= 准备：临时账号 ================= */
    section('准备：创建临时账号')
    const ids = {}
    for (const [key, acc] of Object.entries(ACCOUNTS)) {
      ids[key] = await createUser(adminToken, acc)
      createdIds.push(ids[key])
    }
    const tk = {
      admin: adminToken,
      staff: await login(ACCOUNTS.staff.username, ACCOUNTS.staff.password),
      manager: await login(ACCOUNTS.manager.username, ACCOUNTS.manager.password),
      gm: await login(ACCOUNTS.gm.username, ACCOUNTS.gm.password),
      sales: await login(ACCOUNTS.sales.username, ACCOUNTS.sales.password),
      finance: await login(ACCOUNTS.finance.username, ACCOUNTS.finance.password)
    }
    check('5 个临时账号建好并登录成功', true, `专员 ${ids.staff} / 主管 ${ids.manager} / 总经理 ${ids.gm}`)

    /* ================= 1. 权限边界 ================= */
    section('1. 可见范围：只有物流岗 + 管理级能碰变更单')
    for (const key of ['sales', 'finance']) {
      const r = await api('GET', '/api/logistics/price-changes/page', tk[key])
      check(`${ACCOUNTS[key].realName} 访问变更单列表被拒`, !ok(r) && msg(r).includes('物流岗'), msg(r))
    }
    const submitBySales = await api('POST', '/api/logistics/price-changes', tk.sales, {
      changeType: 'U',
      items: [{ action: 'UPDATE', priceId: 1, supplierCode: SUPPLIER, ...ORI, destProvince: '广东省' }]
    })
    check('销售专员提交变更被拒', !ok(submitBySales) && msg(submitBySales).includes('物流岗'), msg(submitBySales))

    const READERS = { staff: '物流专员', manager: '物流主管', admin: '管理员' }
    for (const key of ['staff', 'manager', 'admin']) {
      const r = await api('GET', '/api/logistics/price-changes/page?page=1&size=1', tk[key])
      check(`${READERS[key]} 可以访问变更单列表`, ok(r))
    }
    const priceListBySales = await api('GET', '/api/logistics/prices?page=1&size=1', tk.sales)
    check('销售专员仍可查价目表（查询页保持开放）', ok(priceListBySales))

    /* ================= 2. 专员提交 → 主管审批 → 新价可用 ================= */
    section('2. 物流专员提交新增 → 物流主管审批通过 → 新价真正落库')
    const createRes = await api('POST', '/api/logistics/price-changes', tk.staff, {
      changeType: 'S',
      reason: 'E2E：新增测试路线',
      items: [
        {
          action: 'CREATE',
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstWeight: 1,
          firstPrice: 88,
          additionalWeight: 1,
          additionalPrice: 8,
          estimatedDays: 3
        }
      ]
    })
    const changeId = data(createRes)
    check('专员提交成功，拿到变更单 id', ok(createRes) && !!changeId, ok(createRes) ? `id=${changeId}` : msg(createRes))

    const d1 = await api('GET', `/api/logistics/price-changes/${changeId}`, tk.staff)
    const c1 = data(d1)
    check('单头 requiredLevel = 2（专员提交需主管级）', c1?.requiredLevel === 2, `requiredLevel=${c1?.requiredLevel}`)
    check('单号格式 LPC+日期+序号', /^LPC\d{12}$/.test(c1?.changeNo || ''), c1?.changeNo)
    check('专员本人 canApprove = false（不能自审）', c1?.canApprove === false, `canApprove=${c1?.canApprove}`)
    check('专员本人 canCancel = true', c1?.canCancel === true)

    const d1m = data(await api('GET', `/api/logistics/price-changes/${changeId}`, tk.manager))
    check('物流主管 canApprove = true', d1m?.canApprove === true, `canApprove=${d1m?.canApprove}`)
    const d1g = data(await api('GET', `/api/logistics/price-changes/${changeId}`, tk.gm))
    check('总经理 canApprove = true', d1g?.canApprove === true)
    const d1a = data(await api('GET', `/api/logistics/price-changes/${changeId}`, tk.admin))
    check('管理员 canApprove = true', d1a?.canApprove === true)

    const selfApprove = await api('PUT', `/api/logistics/price-changes/${changeId}/approve`, tk.staff, { result: 'A' })
    check('专员审批自己的单被拒', !ok(selfApprove) && msg(selfApprove).includes('自己'), msg(selfApprove))

    const approveRes = await api('PUT', `/api/logistics/price-changes/${changeId}/approve`, tk.manager, {
      result: 'A',
      remark: 'E2E：同意新增'
    })
    check('物流主管审批通过', ok(approveRes), ok(approveRes) ? '' : msg(approveRes))

    const detailAfter = data(await api('GET', `/api/logistics/price-changes/${changeId}`, tk.manager))
    check('单状态变为已通过（A）', detailAfter?.status === 'A', `status=${detailAfter?.status}`)
    check('审批人记录为物流主管', detailAfter?.approveUserName === ACCOUNTS.manager.realName, detailAfter?.approveUserName)
    const PID = detailAfter?.items?.[0]?.priceId
    check('审批通过后回写了生成的价格 id', !!PID, `priceId=${PID}`)

    const p1 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('新价已落库，首重价 = 88', Number(p1?.firstPrice) === 88, `firstPrice=${p1?.firstPrice}`)
    check('新价状态为启用', p1?.status === 1, `status=${p1?.status}`)

    const q1 = data(
      await api(
        'GET',
        `/api/logistics/quote?originProvince=${encodeURIComponent('上海市')}&originCity=${encodeURIComponent('上海市')}&originDistrict=${encodeURIComponent('浦东新区')}&destProvince=${encodeURIComponent(TEST_PROVINCE)}&destCity=${encodeURIComponent(TEST_CITY)}&weight=1`,
        tk.sales
      )
    )
    const quoteHit = (q1?.items || []).find((i) => i.supplierCode === SUPPLIER)
    check('审批通过后报价能查到这一档', !!quoteHit && Number(quoteHit.totalPrice) === 88, `totalPrice=${quoteHit?.totalPrice}`)

    /* ================= 3. 提交即下线 + 重复待审拦截 ================= */
    section('3. 提交即下线：旧价立刻报不出，且同一价格不能有两张待审单')
    const upd = await api('POST', '/api/logistics/price-changes', tk.staff, {
      changeType: 'U',
      reason: 'E2E：改价到 108',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstWeight: 1,
          firstPrice: 108,
          additionalWeight: 1,
          additionalPrice: 8,
          estimatedDays: 3
        }
      ]
    })
    const changeId2 = data(upd)
    check('专员提交改价单成功', ok(upd) && !!changeId2, ok(upd) ? `id=${changeId2}` : msg(upd))

    const p2 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('提交后旧价被立即停用（status=0）', p2?.status === 0, `status=${p2?.status}`)
    check('价目表标出「变更待审」单号', !!p2?.pendingChangeNo, `pendingChangeNo=${p2?.pendingChangeNo}`)
    check('此时价格仍是旧值 88（没被提前写入新价）', Number(p2?.firstPrice) === 88, `firstPrice=${p2?.firstPrice}`)

    const q2 = data(
      await api(
        'GET',
        `/api/logistics/quote?destProvince=${encodeURIComponent(TEST_PROVINCE)}&destCity=${encodeURIComponent(TEST_CITY)}&weight=1`,
        tk.sales
      )
    )
    check(
      '报价当场报不出这一档（审批完成后方可使用）',
      !(q2?.items || []).some((i) => i.supplierCode === SUPPLIER),
      `报价 ${q2?.count} 家`
    )

    const dup = await api('POST', '/api/logistics/price-changes', tk.staff, {
      changeType: 'U',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstPrice: 118,
          additionalPrice: 8
        }
      ]
    })
    check('同一价格重复提交待审被拦', !ok(dup) && msg(dup).includes('待审批的变更'), msg(dup))

    /* ================= 4. 驳回还原 ================= */
    section('4. 驳回：旧价还原成提交前的开关状态')
    const noRemark = await api('PUT', `/api/logistics/price-changes/${changeId2}/approve`, tk.manager, { result: 'R' })
    check('驳回不填原因被拦', !ok(noRemark) && msg(noRemark).includes('驳回原因'), msg(noRemark))

    const rejectRes = await api('PUT', `/api/logistics/price-changes/${changeId2}/approve`, tk.manager, {
      result: 'R',
      remark: 'E2E：价格过高，驳回'
    })
    check('物流主管驳回成功', ok(rejectRes), ok(rejectRes) ? '' : msg(rejectRes))

    const p3 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('驳回后价格状态还原为启用', p3?.status === 1, `status=${p3?.status}`)
    check('驳回后价格仍是旧值 88', Number(p3?.firstPrice) === 88, `firstPrice=${p3?.firstPrice}`)
    check('驳回后不再标记变更待审', !p3?.pendingChangeNo, `pendingChangeNo=${p3?.pendingChangeNo ?? 'null'}`)
    const q3 = data(
      await api(
        'GET',
        `/api/logistics/quote?destProvince=${encodeURIComponent(TEST_PROVINCE)}&destCity=${encodeURIComponent(TEST_CITY)}&weight=1`,
        tk.sales
      )
    )
    check('驳回后报价恢复可查', (q3?.items || []).some((i) => i.supplierCode === SUPPLIER))

    /* ================= 5. 撤销还原 ================= */
    section('5. 撤销：申请人自己把待审单收回，旧价同样还原')
    const upd2 = await api('POST', '/api/logistics/price-changes', tk.staff, {
      changeType: 'U',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstPrice: 98,
          additionalPrice: 8
        }
      ]
    })
    const changeId3 = data(upd2)
    check('专员再次提交改价单', ok(upd2))

    const cancelByOther = await api('PUT', `/api/logistics/price-changes/${changeId3}/cancel`, tk.manager)
    check('别人不能撤销我提交的单', !ok(cancelByOther) && msg(cancelByOther).includes('自己'), msg(cancelByOther))

    const cancelRes = await api('PUT', `/api/logistics/price-changes/${changeId3}/cancel`, tk.staff)
    check('申请人撤销成功', ok(cancelRes), ok(cancelRes) ? '' : msg(cancelRes))
    const p4 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('撤销后价格状态还原为启用', p4?.status === 1, `status=${p4?.status}`)
    check('撤销后价格仍是旧值 88', Number(p4?.firstPrice) === 88, `firstPrice=${p4?.firstPrice}`)
    const cancelDetail = data(await api('GET', `/api/logistics/price-changes/${changeId3}`, tk.staff))
    check('撤销后单据状态为 C', cancelDetail?.status === 'C', `status=${cancelDetail?.status}`)
    const approveCancelled = await api('PUT', `/api/logistics/price-changes/${changeId3}/approve`, tk.manager, {
      result: 'A'
    })
    check('已撤销的单不能再审批', !ok(approveCancelled) && msg(approveCancelled).includes('已处理'), msg(approveCancelled))

    /* ================= 6. 主管提交 → 要总经理审 ================= */
    section('6. 物流主管提交 → requiredLevel=3，主管自己不能审，要管理级')
    const mgrSubmit = await api('POST', '/api/logistics/price-changes', tk.manager, {
      changeType: 'U',
      reason: 'E2E：主管调价',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstPrice: 118,
          additionalPrice: 8
        }
      ]
    })
    const changeId4 = data(mgrSubmit)
    check('物流主管提交成功', ok(mgrSubmit), ok(mgrSubmit) ? `id=${changeId4}` : msg(mgrSubmit))
    const d4 = data(await api('GET', `/api/logistics/price-changes/${changeId4}`, tk.manager))
    check('单头 requiredLevel = 3（主管提交需管理级）', d4?.requiredLevel === 3, `requiredLevel=${d4?.requiredLevel}`)
    check('物流主管 canApprove = false', d4?.canApprove === false)

    const d4s = data(await api('GET', `/api/logistics/price-changes/${changeId4}`, tk.staff))
    check('物流专员对这张单 canApprove = false', d4s?.canApprove === false)
    const otherManager = await api('PUT', `/api/logistics/price-changes/${changeId4}/approve`, tk.manager, {
      result: 'A'
    })
    check('物流主管审批需要的单自己被拒', !ok(otherManager), msg(otherManager))

    const d4a = data(await api('GET', `/api/logistics/price-changes/${changeId4}`, tk.admin))
    check('管理员对这张单 canApprove = true', d4a?.canApprove === true)
    const gmApprove = await api('PUT', `/api/logistics/price-changes/${changeId4}/approve`, tk.gm, {
      result: 'A',
      remark: 'E2E：总经理同意'
    })
    check('总经理审批通过', ok(gmApprove), ok(gmApprove) ? '' : msg(gmApprove))
    const p5 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('通过后新价生效 118', Number(p5?.firstPrice) === 118 && p5?.status === 1, `firstPrice=${p5?.firstPrice} status=${p5?.status}`)

    /* ================= 7. 管理级自改也要另一名管理级审 ================= */
    section('7. 管理员自己改价 → 仍要另一名管理级审，自己不能审')
    const adminSubmit = await api('POST', '/api/logistics/price-changes', tk.admin, {
      changeType: 'U',
      reason: 'E2E：管理员调价',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstPrice: 128,
          additionalPrice: 8
        }
      ]
    })
    const changeId5 = data(adminSubmit)
    check('管理员提交成功', ok(adminSubmit), ok(adminSubmit) ? `id=${changeId5}` : msg(adminSubmit))
    const d5 = data(await api('GET', `/api/logistics/price-changes/${changeId5}`, tk.admin))
    check('管理员对自己提交的单 canApprove = false', d5?.canApprove === false)
    const adminSelf = await api('PUT', `/api/logistics/price-changes/${changeId5}/approve`, tk.admin, { result: 'A' })
    check('管理员自审被拒', !ok(adminSelf) && msg(adminSelf).includes('自己'), msg(adminSelf))
    const gmApprove2 = await api('PUT', `/api/logistics/price-changes/${changeId5}/approve`, tk.gm, {
      result: 'A',
      remark: 'E2E：总经理复核'
    })
    check('总经理复审通过', ok(gmApprove2), ok(gmApprove2) ? '' : msg(gmApprove2))
    const p6 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('通过后新价生效 128', Number(p6?.firstPrice) === 128, `firstPrice=${p6?.firstPrice}`)

    /* ================= 8. onlyPendingForMe 口径 ================= */
    section('8. 「待我审批」口径与 canApprove 一致')
    const staffMine = await api('POST', '/api/logistics/price-changes', tk.staff, {
      changeType: 'U',
      reason: 'E2E：待我审批口径校验',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstPrice: 138,
          additionalPrice: 8
        }
      ]
    })
    const changeId6 = data(staffMine)
    check('专员提交（requiredLevel=2）', ok(staffMine))

    const adminCreate = await api('POST', '/api/logistics/price-changes', tk.admin, {
      changeType: 'S',
      reason: 'E2E：管理级提交（requiredLevel=3）',
      items: [
        {
          action: 'CREATE',
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: `另一城市${RUN}`,
          firstPrice: 66,
          additionalPrice: 6
        }
      ]
    })
    const changeId7 = data(adminCreate)
    check('管理员提交（requiredLevel=3）', ok(adminCreate))

    const mgrPending = data(await api('GET', '/api/logistics/price-changes/page?onlyPendingForMe=true&size=100', tk.manager))
    const mgrIds = (mgrPending?.records || []).map((r) => r.id)
    check('物流主管「待我审批」含专员提交的单', mgrIds.includes(changeId6))
    check(
      '物流主管「待我审批」不含管理级提交的单（requiredLevel=3 他审不了）',
      !mgrIds.includes(changeId7),
      `共 ${mgrIds.length} 条`
    )

    const gmPending = data(await api('GET', '/api/logistics/price-changes/page?onlyPendingForMe=true&size=100', tk.gm))
    const gmIds = (gmPending?.records || []).map((r) => r.id)
    check('总经理「待我审批」含专员提交的单', gmIds.includes(changeId6))
    check('总经理「待我审批」含管理级提交的单', gmIds.includes(changeId7))

    const staffPending = data(await api('GET', '/api/logistics/price-changes/page?onlyPendingForMe=true&size=100', tk.staff))
    check('物流专员没有审批权，「待我审批」为空', (staffPending?.total ?? -1) === 0, `total=${staffPending?.total}`)

    const staffMineOnly = data(await api('GET', '/api/logistics/price-changes/page?onlyMine=true&size=100', tk.staff))
    const staffMineIds = (staffMineOnly?.records || []).map((r) => r.id)
    check('专员「我提交的」含自己刚提交的单', staffMineIds.includes(changeId6))
    check('专员「我提交的」不含管理级提的单', !staffMineIds.includes(changeId7))

    // 清理这两张：主管审掉自己的，总经理驳回管理级那张
    const cleanApprove = await api('PUT', `/api/logistics/price-changes/${changeId6}/approve`, tk.manager, {
      result: 'A',
      remark: 'E2E：口径校验后放行'
    })
    check('主管审批通过专员那张', ok(cleanApprove), ok(cleanApprove) ? '' : msg(cleanApprove))
    const cleanReject = await api('PUT', `/api/logistics/price-changes/${changeId7}/approve`, tk.gm, {
      result: 'R',
      remark: 'E2E：校验完毕驳回'
    })
    check('总经理驳回管理级那张', ok(cleanReject), ok(cleanReject) ? '' : msg(cleanReject))
    const p7 = data(await api('GET', `/api/logistics/prices/${PID}`, tk.staff))
    check('专员那张通过后价格 = 138', Number(p7?.firstPrice) === 138, `firstPrice=${p7?.firstPrice}`)

    /* ================= 9. 无审批人预检 ================= */
    section('9. 没有合格审批人时，提交当场被拦（不让单据卡死）')
    const disableGm = await api('PUT', `/api/system/users/${ids.gm}/status?status=0`, tk.admin)
    check('停用总经理账号', ok(disableGm), msg(disableGm))
    const noApprover = await api('POST', '/api/logistics/price-changes', tk.admin, {
      changeType: 'U',
      items: [
        {
          action: 'UPDATE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY,
          firstPrice: 999,
          additionalPrice: 8
        }
      ]
    })
    check(
      '唯一管理级提交且无第二名管理级 → 提交被拦',
      !ok(noApprover) && msg(noApprover).includes('第二名管理级'),
      msg(noApprover)
    )
    const stillOk = data(await api('GET', `/api/logistics/prices/${PID}`, tk.admin))
    check('被拦下后旧价没有被下线（保证仍可用）', stillOk?.status === 1, `status=${stillOk?.status}`)
    const enableGm = await api('PUT', `/api/system/users/${ids.gm}/status?status=1`, tk.admin)
    check('恢复总经理账号', ok(enableGm), msg(enableGm))

    /* ================= 10. 清理测试价格 ================= */
    section('10. 清理：走 DELETE 变更单把测试价格删掉')
    const delSubmit = await api('POST', '/api/logistics/price-changes', tk.staff, {
      changeType: 'D',
      reason: 'E2E：清理测试数据',
      items: [
        {
          action: 'DELETE',
          priceId: PID,
          supplierCode: SUPPLIER,
          ...ORI,
          destProvince: TEST_PROVINCE,
          destCity: TEST_CITY
        }
      ]
    })
    const changeId8 = data(delSubmit)
    check('提交删除变更单', ok(delSubmit), ok(delSubmit) ? `id=${changeId8}` : msg(delSubmit))
    const delApprove = await api('PUT', `/api/logistics/price-changes/${changeId8}/approve`, tk.manager, {
      result: 'A',
      remark: 'E2E：同意删除测试价'
    })
    check('主管审批通过删除', ok(delApprove), ok(delApprove) ? '' : msg(delApprove))
    const gone = await api('GET', `/api/logistics/prices/${PID}`, tk.staff)
    check('测试价格已从价目表删除', !ok(gone), msg(gone))
    const qGone = data(
      await api(
        'GET',
        `/api/logistics/quote?destProvince=${encodeURIComponent(TEST_PROVINCE)}&destCity=${encodeURIComponent(TEST_CITY)}&weight=1`,
        tk.sales
      )
    )
    check('测试路线报价已消失', (qGone?.count ?? -1) === 0, `count=${qGone?.count}`)

    /* ================= 11. 页面验证 ================= */
    section('11. 页面：菜单可见性、路由守门、双 Tab 与统计卡')
    browser = await chromium.launch({ executablePath: CHROME, headless: true })

    const errors = []
    async function newPageFor(acc) {
      const p = await browser.newPage({ viewport: { width: 1600, height: 1000 } })
      p.on('pageerror', (e) => errors.push(`pageerror(${acc.username}): ${e.message}`))
      p.on('console', (m) => {
        if (m.type() === 'error') errors.push(`console(${acc.username}): ${m.text()}`)
      })
      await p.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
      await p.fill('input[placeholder*="账号"]', acc.username)
      await p.fill('input[type="password"]', acc.password)
      await p.click('button:has-text("登")')
      await p.waitForURL(/\/(home|dashboard)$/, { timeout: 15000 })
      return p
    }

    // 11.1 管理员
    const adminPage = await newPageFor({ username: 'admin', password: 'admin123' })
    // 用 textContent 而不是 innerText：el-menu 收起状态的子项是 display:none，
    // innerText 取不到，会误判成「菜单里没有这一项」
    const menuText = (p) => p.locator('.sidebar-menu').first().evaluate((el) => el.textContent || '')
    const adminMenu = await menuText(adminPage)
    check('管理员菜单含「物流价格维护」', adminMenu.includes('物流价格维护'))
    await adminPage.goto(`${BASE}/logistics/price`, { waitUntil: 'networkidle' })
    await adminPage.waitForSelector('.stat-card', { timeout: 15000 })
    const statCards = await adminPage.locator('.stat-card').count()
    check('统计卡 4 张（待我审批 / 待审批 / 本月通过 / 本月驳回）', statCards === 4, `${statCards} 张`)
    const tabs = await adminPage.locator('.el-tabs__item').allInnerTexts()
    check('双 Tab：价格表 + 变更单', tabs.some((t) => t.includes('价格表')) && tabs.some((t) => t.includes('变更单')), tabs.join(' | '))
    await adminPage.waitForSelector('.el-table__row', { timeout: 15000 })
    const priceRows = await adminPage.locator('.el-table__row:visible').count()
    check('价格表有数据行', priceRows > 0, `${priceRows} 行`)
    await adminPage.screenshot({ path: '/tmp/price-approval-admin.png', fullPage: false })

    // 切到变更单 Tab（两个 Tab 的表格同时存在于 DOM，只数可见的那个）
    await adminPage.click('.el-tabs__item:has-text("变更单")')
    await adminPage.waitForTimeout(1500)
    const changeRows = await adminPage.locator('.el-tab-pane:visible .el-table__row').count()
    check('变更单 Tab 能列出单据', changeRows > 0, `${changeRows} 行`)
    await adminPage.screenshot({ path: '/tmp/price-approval-changes.png', fullPage: false })
    await adminPage.close()

    // 11.2 物流专员
    const staffPage = await newPageFor(ACCOUNTS.staff)
    const staffMenu = await menuText(staffPage)
    check('物流专员菜单含「物流价格维护」', staffMenu.includes('物流价格维护'))
    await staffPage.goto(`${BASE}/logistics/price`, { waitUntil: 'networkidle' })
    await staffPage.waitForSelector('.stat-card', { timeout: 15000 })
    check('物流专员能进维护页', true)
    await staffPage.screenshot({ path: '/tmp/price-approval-staff.png', fullPage: false })
    await staffPage.close()

    // 11.3 销售专员：菜单藏起来，直接输 URL 也进不去
    const salesPage = await newPageFor(ACCOUNTS.sales)
    const salesMenu = await menuText(salesPage)
    check('销售专员菜单不含「物流价格维护」', !salesMenu.includes('物流价格维护'))
    check('销售专员菜单仍含「物流价格查询」', salesMenu.includes('物流价格查询'))
    await salesPage.goto(`${BASE}/logistics/price`, { waitUntil: 'networkidle' })
    await salesPage.waitForTimeout(1500)
    const landed = new URL(salesPage.url()).pathname
    check('销售专员直接输 /logistics/price 被守门送回首页', landed === '/home' || landed === '/dashboard', `落在 ${landed}`)
    await salesPage.screenshot({ path: '/tmp/price-approval-guard.png', fullPage: false })
    await salesPage.close()

    // 11.4 财务专员同理
    const finPage = await newPageFor(ACCOUNTS.finance)
    const finMenu = await menuText(finPage)
    check('财务专员菜单不含「物流价格维护」', !finMenu.includes('物流价格维护'))
    await finPage.goto(`${BASE}/logistics/price`, { waitUntil: 'networkidle' })
    await finPage.waitForTimeout(1500)
    const finLanded = new URL(finPage.url()).pathname
    check('财务专员直接输 URL 被守门送回首页', finLanded === '/home' || finLanded === '/dashboard', `落在 ${finLanded}`)
    await finPage.close()

    const realErrors = errors.filter((e) => !e.includes('favicon'))
    if (realErrors.length) {
      console.log('\n⚠️ 页面控制台报错：')
      realErrors.slice(0, 8).forEach((e) => console.log('  ' + e))
    } else {
      console.log('\n✅ 页面无控制台报错')
    }
  } catch (e) {
    fail++
    failures.push('脚本异常：' + e.message)
    console.log('\n❌ 脚本异常：', e.message)
    process.exitCode = 1
  } finally {
    if (browser) await browser.close().catch(() => {})
    // 清理临时账号
    for (const id of createdIds) {
      await api('DELETE', `/api/system/users/${id}`, adminToken).catch(() => {})
    }
    console.log(`\n清理：已删除 ${createdIds.length} 个临时账号`)
    console.log(`\n========== 结果：通过 ${pass}，失败 ${fail} ==========`)
    if (failures.length) {
      console.log('失败项：')
      failures.forEach((f) => console.log('  - ' + f))
    }
  }
})()
