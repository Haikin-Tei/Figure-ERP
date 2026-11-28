/**
 * 请假 / 加班审批链回归
 *
 * 验证规则（2026-11 调整后）：
 *   1) 专员提交 → 本部门主管审批，通过即完成
 *   2) 主管提交 → 总经理审批
 *   3) 总经理提交 → 管理员审批
 *   4) 管理员是超级审批人，可以审批任意部门的单
 *   5) 任何角色都不能审批自己提交的单
 *   6) 数据范围：管理级 / 人事看全部，主管看「自己 + 本部门下属」，其他人只看自己
 *
 * 跑法：node scripts/verify-approval-chain.cjs
 * 依赖：后端 8080 已启动，admin/admin123 可登录
 * 清理：脚本会删除创建的临时账号；测试单据会保留，按末尾打印的 SQL 物理删除
 */
const BASE = 'http://localhost:8080'
const TAG = '【审批链验证】'
const RUN = Date.now().toString().slice(-6)
const PWD = 'Test@123456'
const usernameOf = (suffix) => `e2e_ac_${RUN}_${suffix}`

let failed = 0
const check = (ok, label, extra = '') => {
  console.log((ok ? '✓' : '✗') + ' ' + label + (ok ? '' : ' → ' + extra))
  if (!ok) failed++
}

async function call(method, path, token, body) {
  const r = await fetch(BASE + path, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: 'Bearer ' + token } : {})
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {})
  })
  return r.json()
}

async function loginAs(username, password) {
  const res = await call('POST', '/api/auth/login', null, { username, password })
  return res?.data?.token
}

async function createUser(adminToken, username, realName, role) {
  const r = await call('POST', '/api/system/users', adminToken, {
    username,
    realName,
    password: PWD,
    role,
    status: 1
  })
  if (r?.code !== 200) throw new Error(`创建 ${username} 失败：${r?.message}`)
  return r.data
}

function dt(daysAhead, hour) {
  const d = new Date()
  d.setDate(d.getDate() + daysAhead)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${String(hour).padStart(2, '0')}:00:00`
}

const submitLeave = (token, note) =>
  call('POST', '/api/leave', token, {
    leaveType: 'A',
    startTime: dt(3, 9),
    endTime: dt(3, 18),
    reason: `${TAG}${note}`
  })

const submitOvertime = (token, note) =>
  call('POST', '/api/overtime', token, {
    overtimeType: 'W',
    startTime: dt(4, 18),
    endTime: dt(4, 20),
    reason: `${TAG}${note}`
  })

async function main() {
  const admin = await loginAs('admin', 'admin123')
  check(!!admin, '管理员登录成功')
  if (!admin) throw new Error('无法登录，终止')

  /* ================= 准备临时账号 ================= */
  const ids = {}
  ids.ss = await createUser(admin, usernameOf('ss'), '审批链销售专员', 'SALES_STAFF')
  ids.sm = await createUser(admin, usernameOf('sm'), '审批链销售主管', 'SALES_MANAGER')
  ids.fs = await createUser(admin, usernameOf('fs'), '审批链财务专员', 'FINANCE_STAFF')
  ids.fm = await createUser(admin, usernameOf('fm'), '审批链财务主管', 'FINANCE_MANAGER')
  ids.gm = await createUser(admin, usernameOf('gm'), '审批链总经理', 'GM')
  check(Object.values(ids).every(Boolean), '创建 5 个临时账号（销售专员/销售主管/财务专员/财务主管/总经理）')

  const t = {}
  for (const k of ['ss', 'sm', 'fs', 'fm', 'gm']) {
    t[k] = await loginAs(usernameOf(k), PWD)
  }
  check(Object.values(t).every(Boolean), '5 个临时账号均可登录')

  /* ================= A. 专员 → 本部门主管 ================= */
  const a = await submitLeave(t.ss, '销售专员请假')
  check(a?.code === 200, '销售专员提交请假成功', JSON.stringify(a))
  const leaveA = a.data

  const aSelf = await call('GET', `/api/leave/${leaveA}`, t.ss)
  check(aSelf?.data?.status === 'P', '提交后状态为 P 待审批')
  check(aSelf?.data?.canApprove === false, '专员不能审批自己的单')

  const aSm = await call('GET', `/api/leave/${leaveA}`, t.sm)
  check(aSm?.code === 200, '销售主管能看到本部门下属的单')
  check(aSm?.data?.canApprove === true, '销售主管拿到审批按钮')

  const aFs = await call('GET', `/api/leave/${leaveA}`, t.fs)
  check(aFs?.code === 403, '其他部门专员看不到该单（403）', JSON.stringify(aFs))

  const aFm = await call('GET', `/api/leave/${leaveA}`, t.fm)
  check(aFm?.code === 403, '其他部门主管看不到该单（403）', JSON.stringify(aFm))

  const aFmApprove = await call('PUT', `/api/leave/${leaveA}/approve`, t.fm, { result: 'A' })
  check(
    aFmApprove?.code === 403 && /销售主管/.test(aFmApprove.message || ''),
    '财务主管审批被拒，并提示应由销售主管审批',
    JSON.stringify(aFmApprove)
  )

  const aSmApprove = await call('PUT', `/api/leave/${leaveA}/approve`, t.sm, { result: 'A' })
  check(aSmApprove?.code === 200, '销售主管审批通过')

  const aDone = await call('GET', `/api/leave/${leaveA}`, t.sm)
  check(aDone?.data?.status === 'A', '审批后状态为 A 已通过')
  check(aDone?.data?.approverName === '审批链销售主管', '审批人记录为销售主管', aDone?.data?.approverName)

  /* ================= B. 主管 → 总经理 ================= */
  const b = await submitLeave(t.sm, '销售主管请假')
  const leaveB = b.data
  const bSelf = await call('GET', `/api/leave/${leaveB}`, t.sm)
  check(bSelf?.data?.canApprove === false, '主管不能审批自己的单')

  const bSsApprove = await call('PUT', `/api/leave/${leaveB}/approve`, t.ss, { result: 'A' })
  check(bSsApprove?.code === 403, '专员不能审批主管的单（403）', JSON.stringify(bSsApprove))

  const bGm = await call('GET', `/api/leave/${leaveB}`, t.gm)
  check(bGm?.data?.canApprove === true, '总经理拿到主管单的审批按钮')

  const bGmApprove = await call('PUT', `/api/leave/${leaveB}/approve`, t.gm, { result: 'A' })
  check(bGmApprove?.code === 200, '总经理审批主管请假通过')

  /* ================= C. 总经理 → 管理员 ================= */
  const c = await submitLeave(t.gm, '总经理请假')
  const leaveC = c.data
  const cSelf = await call('GET', `/api/leave/${leaveC}`, t.gm)
  check(cSelf?.data?.canApprove === false, '总经理不能审批自己的单')

  const cSmApprove = await call('PUT', `/api/leave/${leaveC}/approve`, t.sm, { result: 'A' })
  check(cSmApprove?.code === 403, '销售主管不能审批总经理的单（403）', JSON.stringify(cSmApprove))

  const cAdmin = await call('GET', `/api/leave/${leaveC}`, admin)
  check(cAdmin?.data?.canApprove === true, '管理员拿到总经理单的审批按钮')

  const cAdminApprove = await call('PUT', `/api/leave/${leaveC}/approve`, admin, { result: 'A' })
  check(cAdminApprove?.code === 200, '管理员审批总经理请假通过')

  /* ================= D. 管理员超级权限（跨部门） ================= */
  const d = await submitLeave(t.fs, '财务专员请假')
  const leaveD = d.data
  const dAdmin = await call('GET', `/api/leave/${leaveD}`, admin)
  check(dAdmin?.data?.canApprove === true, '管理员可审批任意部门（超级审批权限）')

  const dAdminApprove = await call('PUT', `/api/leave/${leaveD}/approve`, admin, { result: 'A' })
  check(dAdminApprove?.code === 200, '管理员审批财务专员请假通过')

  /* ================= E. 管理员 ↔ 总经理互审 ================= */
  const e = await submitLeave(admin, '管理员请假')
  const leaveE = e.data
  const eSelf = await call('GET', `/api/leave/${leaveE}`, admin)
  check(eSelf?.data?.canApprove === false, '管理员不能审批自己的单')

  const eGm = await call('GET', `/api/leave/${leaveE}`, t.gm)
  check(eGm?.data?.canApprove === true, '总经理可审批管理员的单（管理级互审）')

  const eGmApprove = await call('PUT', `/api/leave/${leaveE}/approve`, t.gm, { result: 'A' })
  check(eGmApprove?.code === 200, '总经理审批管理员请假通过')

  /* ================= F. 数据范围 ================= */
  const pageSm = await call('GET', '/api/leave/page?page=1&size=200&keyword=' + encodeURIComponent('审批链'), t.sm)
  const smIds = (pageSm?.data?.records || []).map((r) => r.id)
  check(smIds.includes(leaveA), '销售主管列表含本部门下属的单')
  check(smIds.includes(leaveB), '销售主管列表含自己的单')
  check(!smIds.includes(leaveD), '销售主管列表不含财务部门的单')

  const pageFm = await call('GET', '/api/leave/page?page=1&size=200&keyword=' + encodeURIComponent('审批链'), t.fm)
  const fmIds = (pageFm?.data?.records || []).map((r) => r.id)
  check(fmIds.includes(leaveD), '财务主管列表含本部门下属的单')
  check(!fmIds.includes(leaveA), '财务主管列表不含销售部门的单')

  const pageSs = await call('GET', '/api/leave/page?page=1&size=200&keyword=' + encodeURIComponent('审批链'), t.ss)
  const ssIds = (pageSs?.data?.records || []).map((r) => r.id)
  check(ssIds.includes(leaveA) && ssIds.length === 1, '专员列表只有自己那一单', `count=${ssIds.length}`)

  /* ================= G. 加班同规则 ================= */
  const ot = await submitOvertime(t.ss, '销售专员加班')
  check(ot?.code === 200, '销售专员提交加班成功', JSON.stringify(ot))
  const otId = ot.data

  const otSm = await call('GET', `/api/overtime/${otId}`, t.sm)
  check(otSm?.data?.canApprove === true, '加班：销售主管可审批下属的单')

  const otFm = await call('PUT', `/api/overtime/${otId}/approve`, t.fm, { result: 'A' })
  check(otFm?.code === 403, '加班：其他部门主管审批被拒（403）', JSON.stringify(otFm))

  const otSmApprove = await call('PUT', `/api/overtime/${otId}/approve`, t.sm, { result: 'A' })
  check(otSmApprove?.code === 200, '加班：销售主管审批通过')

  const otFs = await call('GET', `/api/overtime/${otId}`, t.fs)
  check(otFs?.code === 403, '加班：其他部门专员看不到该单（403）')

  /* ================= 清理临时账号 ================= */
  let removed = 0
  for (const id of Object.values(ids)) {
    const r = await call('DELETE', `/api/system/users/${id}`, admin)
    if (r?.code === 200) removed++
  }
  check(removed === Object.keys(ids).length, `清理 ${removed}/${Object.keys(ids).length} 个临时账号`)

  console.log('\n---------------- 结果 ----------------')
  console.log(failed === 0 ? '全部通过 ✓' : `失败 ${failed} 项 ✗`)
  console.log('\n测试单据仍在库里，需要时用它清理：')
  console.log(`DELETE FROM leave_apply WHERE reason LIKE '${TAG}%';`)
  console.log(`DELETE FROM overtime_apply WHERE reason LIKE '${TAG}%';`)
  process.exit(failed === 0 ? 0 : 1)
}

main().catch((err) => {
  console.error('脚本异常：', err.message)
  process.exit(1)
})
