/**
 * 员工隐私信息 + 变更单端到端验证（HTTP 层）。
 *
 * 覆盖：管理员看明文 / 人事岗看掩码 / 其他角色看不到；主管直接改；
 *      专员提交 → 主管审批 → 生效；驳回、撤销不留改动；重复待审拦截；身份证号校验。
 *
 * 运行：node scripts/verify-user-change.cjs
 * 说明：临时账号用完即删；变更单残留可按「隐私」关键字清库（见脚本末尾提示）。
 */
const http = require('node:http')

const BASE = 'http://localhost:8080'
const RUN = Math.floor(Math.random() * 900000) + 100000
const FULL_ID = '11010519491231002X' // 校验位正确的 18 位测试号
const MASKED_ID = '110105********002X'

const ACC = {
  admin: { username: 'admin', password: 'admin123', realName: '系统管理员', role: 'ADMIN' },
  staff: { username: `upc_staff_${RUN}`, password: `St${RUN}a1`, realName: '隐私专员(测试)', role: 'HR_STAFF' },
  staff2: { username: `upc_staff2_${RUN}`, password: `S2${RUN}a1`, realName: '隐私专员2(测试)', role: 'HR_STAFF' },
  manager: { username: `upc_mgr_${RUN}`, password: `Mg${RUN}a1`, realName: '隐私主管(测试)', role: 'HR_MANAGER' },
  sales: { username: `upc_sales_${RUN}`, password: `Sa${RUN}a1`, realName: '隐私销售(测试)', role: 'SALES_STAFF' },
  target: { username: `upc_target_${RUN}`, password: `Tg${RUN}a1`, realName: '隐私目标(测试)', role: 'SALES_STAFF' }
}

let pass = 0
let fail = 0
function check(name, ok, detail) {
  if (ok) {
    pass++
    console.log('✅ ' + name)
  } else {
    fail++
    console.log('❌ ' + name + (detail ? ' —— ' + JSON.stringify(detail) : ''))
  }
}

function api(method, path, token, body) {
  return new Promise((resolve, reject) => {
    const data = body == null ? null : JSON.stringify(body)
    const req = http.request(
      BASE + path,
      {
        method,
        headers: {
          'Content-Type': 'application/json',
          ...(data ? { 'Content-Length': Buffer.byteLength(data) } : {}),
          ...(token ? { Authorization: 'Bearer ' + token } : {})
        }
      },
      res => {
        let text = ''
        res.on('data', c => (text += c))
        res.on('end', () => {
          try {
            resolve({ status: res.statusCode, body: JSON.parse(text) })
          } catch {
            resolve({ status: res.statusCode, body: text })
          }
        })
      }
    )
    req.on('error', reject)
    if (data) req.write(data)
    req.end()
  })
}

async function login(acc) {
  const r = await api('POST', '/api/auth/login', null, { username: acc.username, password: acc.password })
  if (r.body?.code !== 200) throw new Error(`${acc.username} 登录失败: ${JSON.stringify(r.body)}`)
  return r.body.data.token
}

const createBody = acc => ({
  username: acc.username,
  password: acc.password,
  realName: acc.realName,
  role: acc.role,
  status: 1
})

;(async () => {
  const tokens = {}
  tokens.admin = await login(ACC.admin)

  // 建临时账号
  const ids = {}
  for (const key of ['staff', 'staff2', 'manager', 'sales', 'target']) {
    const r = await api('POST', '/api/system/users', tokens.admin, createBody(ACC[key]))
    if (r.body?.code !== 200) throw new Error(`建号失败 ${key}: ${JSON.stringify(r.body)}`)
    ids[key] = r.body.data
  }

  for (const key of ['staff', 'staff2', 'manager', 'sales']) {
    tokens[key] = await login(ACC[key])
  }

  // 管理员给目标员工录一份完整隐私档案
  const seed = await api('PUT', `/api/system/users/${ids.target}`, tokens.admin, {
    ...createBody(ACC.target),
    gender: 'MALE',
    birthDate: '1949-12-31',
    idCard: FULL_ID,
    nativePlace: '浙江省杭州市',
    householdAddress: '杭州市西湖区文三路 100 号'
  })
  check('管理员可录入完整隐私档案', seed.body?.code === 200, seed.body)

  /* ---------- 可见性 ---------- */
  const asAdmin = await api('GET', `/api/system/users/${ids.target}`, tokens.admin)
  const asManager = await api('GET', `/api/system/users/${ids.target}`, tokens.manager)
  const asStaff = await api('GET', `/api/system/users/${ids.target}`, tokens.staff)
  const asSales = await api('GET', `/api/system/users/${ids.target}`, tokens.sales)

  check('管理员看身份证号明文', asAdmin.body?.data?.idCard === FULL_ID, asAdmin.body?.data?.idCard)
  check('人事主管看身份证号掩码', asManager.body?.data?.idCard === MASKED_ID, asManager.body?.data?.idCard)
  check('人事专员看身份证号掩码', asStaff.body?.data?.idCard === MASKED_ID, asStaff.body?.data?.idCard)
  check('性别 / 出生日期 / 户籍地址对人事岗明文',
    asStaff.body?.data?.gender === 'MALE'
    && asStaff.body?.data?.birthDate === '1949-12-31'
    && asStaff.body?.data?.householdAddress === '杭州市西湖区文三路 100 号',
    asStaff.body?.data)
  check('人事岗隐私栏可见标记', asStaff.body?.data?.privacyVisible === true)
  check('非人事角色看不到隐私字段',
    asSales.body?.code === 403 || asSales.body?.data?.privacyVisible !== true,
    asSales.body)

  /* ---------- 直接编辑权限 ---------- */
  const staffDirect = await api('PUT', `/api/system/users/${ids.target}`, tokens.staff, {
    ...createBody(ACC.target), realName: '专员直接改(不应生效)'
  })
  check('人事专员不能直接编辑员工', staffDirect.body?.code === 403, staffDirect.body)

  const mgrEdit = await api('PUT', `/api/system/users/${ids.target}`, tokens.manager, {
    ...createBody(ACC.target),
    realName: '主管直接改名',
    idCard: MASKED_ID, // 表单回传掩码，未填新号
    gender: 'MALE',
    birthDate: '1949-12-31',
    nativePlace: '浙江省杭州市',
    householdAddress: '杭州市西湖区文三路 100 号'
  })
  check('人事主管可直接编辑', mgrEdit.body?.code === 200, mgrEdit.body)
  const afterMgrEdit = await api('GET', `/api/system/users/${ids.target}`, tokens.admin)
  check('主管编辑不会把掩码写进库', afterMgrEdit.body?.data?.idCard === FULL_ID, afterMgrEdit.body?.data?.idCard)
  check('主管编辑的普通字段已生效', afterMgrEdit.body?.data?.realName === '主管直接改名')

  /* ---------- 专员提交变更单 ---------- */
  const submitBody = {
    userId: ids.target,
    realName: '变更单改名',
    role: 'SALES_STAFF',
    status: 1,
    gender: 'FEMALE',
    birthDate: '1995-05-06',
    idCard: MASKED_ID, // 不改身份证号
    nativePlace: '江苏省南京市',
    householdAddress: '南京市鼓楼区中山北路 1 号',
    intro: '',
    remark: '',
    reason: 'E2E 验证：修改隐私信息'
  }
  const submitted = await api('POST', '/api/system/user-changes', tokens.staff, submitBody)
  check('人事专员可提交变更单', submitted.body?.code === 200, submitted.body)
  const changeId = submitted.body?.data

  const beforeApprove = await api('GET', `/api/system/users/${ids.target}`, tokens.admin)
  check('提交后员工档案不变', beforeApprove.body?.data?.realName === '主管直接改名', beforeApprove.body?.data?.realName)

  const detailStaff = await api('GET', `/api/system/user-changes/${changeId}`, tokens.staff)
  check('变更单详情对专员掩码身份证号',
    detailStaff.body?.data?.beforeData?.idCard === MASKED_ID
    && detailStaff.body?.data?.afterData?.idCard === MASKED_ID,
    detailStaff.body?.data)
  const detailAdmin = await api('GET', `/api/system/user-changes/${changeId}`, tokens.admin)
  check('管理员看变更单里的完整身份证号', detailAdmin.body?.data?.afterData?.idCard === FULL_ID)

  const dup = await api('POST', '/api/system/user-changes', tokens.staff, submitBody)
  check('同一员工重复待审被拒绝', dup.body?.code !== 200 && /待审批/.test(dup.body?.message ?? ''), dup.body)

  const staffApprove = await api('POST', `/api/system/user-changes/${changeId}/approve`, tokens.staff, { result: 'A' })
  check('人事专员不能审批', staffApprove.body?.code === 403, staffApprove.body)

  const salesChanges = await api('GET', '/api/system/user-changes', tokens.sales)
  check('其他角色不能查变更单', salesChanges.body?.code === 403, salesChanges.body)

  const otherStaffDetail = await api('GET', `/api/system/user-changes/${changeId}`, tokens.staff2)
  check('人事专员看不到别人提交的单', otherStaffDetail.body?.code === 403, otherStaffDetail.body)

  /* ---------- 主管审批通过 ---------- */
  const approved = await api('POST', `/api/system/user-changes/${changeId}/approve`, tokens.manager, {
    result: 'A', remark: '同意变更'
  })
  check('人事主管可通过变更单', approved.body?.code === 200, approved.body)
  const afterApprove = await api('GET', `/api/system/users/${ids.target}`, tokens.admin)
  check('审批通过后普通字段落库', afterApprove.body?.data?.realName === '变更单改名', afterApprove.body?.data?.realName)
  check('审批通过后隐私字段落库',
    afterApprove.body?.data?.gender === 'FEMALE'
    && afterApprove.body?.data?.birthDate === '1995-05-06'
    && afterApprove.body?.data?.nativePlace === '江苏省南京市',
    afterApprove.body?.data)
  check('审批不会覆盖未修改的身份证号', afterApprove.body?.data?.idCard === FULL_ID, afterApprove.body?.data?.idCard)

  /* ---------- 驳回 ---------- */
  const rejectSubmit = await api('POST', '/api/system/user-changes', tokens.staff, {
    ...submitBody, realName: '驳回不应生效', reason: 'E2E 验证驳回'
  })
  const rejectId = rejectSubmit.body?.data
  const rejected = await api('POST', `/api/system/user-changes/${rejectId}/approve`, tokens.manager, {
    result: 'R', remark: '不必修改'
  })
  check('人事主管可驳回变更单', rejected.body?.code === 200, rejected.body)
  const afterReject = await api('GET', `/api/system/users/${ids.target}`, tokens.admin)
  check('驳回后员工档案不变', afterReject.body?.data?.realName === '变更单改名', afterReject.body?.data?.realName)

  /* ---------- 撤销 ---------- */
  const cancelSubmit = await api('POST', '/api/system/user-changes', tokens.staff, {
    ...submitBody, realName: '撤销不应生效', reason: 'E2E 验证撤销'
  })
  const cancelId = cancelSubmit.body?.data
  const cancelled = await api('POST', `/api/system/user-changes/${cancelId}/cancel`, tokens.staff)
  check('申请人可撤销待审批单', cancelled.body?.code === 200, cancelled.body)
  const cancelAgain = await api('POST', `/api/system/user-changes/${cancelId}/cancel`, tokens.staff)
  check('终态单不能重复撤销', cancelAgain.body?.code !== 200, cancelAgain.body)
  const afterCancel = await api('GET', `/api/system/users/${ids.target}`, tokens.admin)
  check('撤销后员工档案不变', afterCancel.body?.data?.realName === '变更单改名', afterCancel.body?.data?.realName)

  /* ---------- 校验 ---------- */
  const badId = await api('POST', '/api/system/user-changes', tokens.staff, {
    ...submitBody, idCardNew: '110105194912310021', reason: 'E2E 验证校验位'
  })
  check('身份证号校验位错误被拒绝', badId.body?.code !== 200 && /校验位/.test(badId.body?.message ?? ''), badId.body)

  /* ---------- 清理临时账号 ---------- */
  for (const key of ['staff', 'staff2', 'manager', 'sales', 'target']) {
    await api('DELETE', `/api/system/users/${ids[key]}`, tokens.admin)
  }
  console.log('')
  console.log(`结果：${pass} 通过 / ${fail} 失败`)
  console.log(`变更单残留清理：DELETE FROM sys_user_change WHERE applicant_name LIKE '隐私%';`)
  if (fail > 0) process.exitCode = 1
})().catch(e => {
  console.error('脚本异常：', e)
  process.exitCode = 1
})
