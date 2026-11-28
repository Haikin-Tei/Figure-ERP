/**
 * 加班单「只能本人提交」回归
 *
 * 验证规则（2026-11 调整后）：
 *   1) 提交只能本人：主管 / 人事 / 管理级传别人的 userId 一律 403
 *   2) 请求不带 userId 时，申请人落库为当前登录人
 *   3) 编辑 / 删除只限本人，主管对下属的单只有审批权
 *   4) 出参 canEdit / canDelete 对非本人单据为 false，canApprove 仍按审批链判断
 *
 * 跑法：node scripts/verify-overtime-self-apply.cjs
 * 依赖：后端 8080 已启动，admin/admin123 可登录
 * 清理：脚本会删除临时账号；测试单据按末尾打印的 SQL 物理删除
 */
const BASE = 'http://localhost:8080'
const TAG = '【加班本人申请验证】'
const RUN = Date.now().toString().slice(-6)
const PWD = 'Test@123456'
const usernameOf = (suffix) => `e2e_ot_${RUN}_${suffix}`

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

let dayOffset = 1
const overtimeBody = (note, userId) => ({
  ...(userId !== undefined ? { userId } : {}),
  overtimeType: 'W',
  startTime: dt(dayOffset, 18),
  endTime: dt(dayOffset, 20),
  reason: `${TAG}${note}`
})

async function main() {
  const admin = await loginAs('admin', 'admin123')
  check(!!admin, '管理员登录成功')
  if (!admin) throw new Error('无法登录，终止')

  /* ================= 准备临时账号 ================= */
  const ids = {}
  ids.ss = await createUser(admin, usernameOf('ss'), '本人申请销售专员', 'SALES_STAFF')
  ids.sm = await createUser(admin, usernameOf('sm'), '本人申请销售主管', 'SALES_MANAGER')
  check(Object.values(ids).every(Boolean), '创建 2 个临时账号（销售专员 / 销售主管）')

  const t = {}
  for (const k of ['ss', 'sm']) t[k] = await loginAs(usernameOf(k), PWD)
  check(Object.values(t).every(Boolean), '临时账号均可登录')

  /* ================= A. 提交：只能本人 ================= */
  const smForStaff = await call('POST', '/api/overtime', t.sm, overtimeBody('主管替专员提', ids.ss))
  check(smForStaff?.code === 403, '主管代下属提交被拒（403）', JSON.stringify(smForStaff))
  check((smForStaff?.message || '').includes('只能由本人提交'), '提示文案说明不能代提',
    smForStaff?.message)

  const adminForStaff = await call('POST', '/api/overtime', admin, overtimeBody('管理员替专员提', ids.ss))
  check(adminForStaff?.code === 403, '管理员代他人提交被拒（403）', JSON.stringify(adminForStaff))

  const staffForManager = await call('POST', '/api/overtime', t.ss, overtimeBody('专员替主管提', ids.sm))
  check(staffForManager?.code === 403, '专员代主管提交被拒（403）', JSON.stringify(staffForManager))

  const smNoUserId = await call('POST', '/api/overtime', t.sm, overtimeBody('主管本人不带userId'))
  check(smNoUserId?.code === 200, '主管不带 userId 提交成功', JSON.stringify(smNoUserId))
  const smOwnId = smNoUserId.data

  const smDetail = await call('GET', `/api/overtime/${smOwnId}`, t.sm)
  check(smDetail?.data?.userId === ids.sm, '不带 userId 时申请人落库为当前登录人',
    `userId=${smDetail?.data?.userId}`)

  const smExplicitSelf = await call('POST', '/api/overtime', t.sm, overtimeBody('主管本人带自己id', ids.sm))
  check(smExplicitSelf?.code === 200, '主管显式传自己的 userId 允许', JSON.stringify(smExplicitSelf))
  const smSecond = smExplicitSelf.data

  const staffOwn = await call('POST', '/api/overtime', t.ss, overtimeBody('专员本人提交'))
  check(staffOwn?.code === 200, '专员本人提交成功', JSON.stringify(staffOwn))
  const staffOt = staffOwn.data

  /* ================= B. 编辑 / 删除：只限本人 ================= */
  const staffDetailBySm = await call('GET', `/api/overtime/${staffOt}`, t.sm)
  check(staffDetailBySm?.code === 200, '主管能查看下属的单')
  check(staffDetailBySm?.data?.canEdit === false, '下属的单 canEdit=false')
  check(staffDetailBySm?.data?.canDelete === false, '下属的单 canDelete=false')
  check(staffDetailBySm?.data?.canApprove === true, '下属的单 canApprove=true（只能审批）')
  check(staffDetailBySm?.data?.canCancel === false, '下属的单 canCancel=false')

  const smEditStaff = await call('PUT', `/api/overtime/${staffOt}`, t.sm, {
    overtimeType: 'W',
    startTime: dt(dayOffset, 19),
    endTime: dt(dayOffset, 21),
    reason: `${TAG}主管改下属单`
  })
  check(smEditStaff?.code === 403, '主管编辑下属的单被拒（403）', JSON.stringify(smEditStaff))
  check((smEditStaff?.message || '').includes('只能编辑自己提交'), '编辑被拒提示明确',
    smEditStaff?.message)

  const smDeleteStaff = await call('DELETE', `/api/overtime/${staffOt}`, t.sm)
  check(smDeleteStaff?.code === 403, '主管删除下属的单被拒（403）', JSON.stringify(smDeleteStaff))

  const adminEditStaff = await call('PUT', `/api/overtime/${staffOt}`, admin, {
    overtimeType: 'W',
    startTime: dt(dayOffset, 19),
    endTime: dt(dayOffset, 21),
    reason: `${TAG}管理员改下属单`
  })
  check(adminEditStaff?.code === 403, '管理员编辑他人单据也被拒（403）', JSON.stringify(adminEditStaff))

  const staffEditOwn = await call('PUT', `/api/overtime/${staffOt}`, t.ss, {
    overtimeType: 'W',
    startTime: dt(dayOffset, 19),
    endTime: dt(dayOffset, 22),
    reason: `${TAG}专员改自己的单`
  })
  check(staffEditOwn?.code === 200, '本人编辑自己的单成功', JSON.stringify(staffEditOwn))

  const staffCancelOwn = await call('PUT', `/api/overtime/${staffOt}/cancel`, t.ss)
  check(staffCancelOwn?.code === 200, '本人撤销自己的单成功', JSON.stringify(staffCancelOwn))

  const smDeleteOwn = await call('DELETE', `/api/overtime/${smSecond}`, t.sm)
  check(smDeleteOwn?.code === 200, '本人删除自己的单成功', JSON.stringify(smDeleteOwn))

  /* ================= C. 管理级自审兜底不受影响 ================= */
  const smPendingDetail = await call('GET', `/api/overtime/${smOwnId}`, t.sm)
  check(smPendingDetail?.data?.canEdit === true, '本人的单 canEdit=true')
  check(smPendingDetail?.data?.canApprove === false, '主管不能审批自己的单')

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
  console.log(`DELETE FROM overtime_apply WHERE reason LIKE '${TAG}%';`)
  process.exit(failed === 0 ? 0 : 1)
}

main().catch((err) => {
  console.error('脚本异常：', err.message)
  process.exit(1)
})
