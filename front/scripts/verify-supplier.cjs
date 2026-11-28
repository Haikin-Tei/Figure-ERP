/**
 * 供应商目录接口回归（目录维护 → 供应商目录维护）
 *   1) 字典 / 统计 / 列表口径
 *   2) 脱敏：主管级看明文，执行级看到打码的名称 / 联系人 / 电话 / 地址 / 税号
 *   3) 侧信道：执行级按电话片段搜索不能命中（只匹配名称 / 店铺 / 购买地点）
 *   4) 权限：执行级不能改别人的、不能指定别人为责任人、不能启停；能录自己的
 *   5) 类型校验：平台必须选平台、门店必须填购买地点、名称不能重复
 *   6) 入库单联动：传 supplierId 后名称由目录回填
 *
 * 跑法：MYSQL_PWD='xxx' node scripts/verify-supplier.cjs
 * 依赖：后端 8080 已启动，admin/admin123 可登录，supplier 表已有种子数据
 */
const { execSync } = require('child_process')

const BASE = 'http://localhost:8080'
const RUN = Date.now().toString().slice(-6)
const TAG = '【自动验证】'
const STAFF_USERNAME = `sup_e2e_${RUN}`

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

/** 标准力度脱敏的断言：留前 2 字 + 星号 */
const isMaskedName = (name) => /^.{2}\*{3,}$/.test(name || '')
const isMaskedPhone = (phone) => /^\d{3}\*{4}\d{4}$/.test(phone || '')

async function main() {
  const token = await loginAs('admin', 'admin123')
  check(!!token, '管理员登录成功')
  if (!token) throw new Error('无 token，终止')

  /* ---------- 1. 字典 ---------- */
  const dicts = await call('GET', '/api/supplier/dicts', token)
  check(dicts?.code === 200, '字典接口可用')
  check(Object.keys(dicts?.data?.types || {}).length === 4, '渠道类型 4 项', JSON.stringify(dicts?.data?.types))
  check(Object.keys(dicts?.data?.platforms || {}).length === 6, '电商平台 6 项')
  check(dicts?.data?.statuses?.length === 2, '启停状态 2 项')

  /* ---------- 2. 统计与列表 ---------- */
  const summary = await call('GET', '/api/supplier/summary', token)
  const s = summary?.data || {}
  check(
    s.total === s.companyCount + s.individualCount + s.platformCount + s.storeCount,
    '统计：四类渠道之和等于总数',
    `${s.total} vs ${s.companyCount}+${s.individualCount}+${s.platformCount}+${s.storeCount}`
  )

  const adminPage = await call('GET', '/api/supplier/page?page=1&size=100', token)
  check(adminPage?.code === 200 && adminPage.data.total > 0, '列表有数据', `total=${adminPage?.data?.total}`)
  const seed = adminPage.data.records.find((r) => r.type === 'C') || adminPage.data.records[0]
  check(!!seed, '能找到一条企业合作记录')
  check(seed?.masked === false, '管理员看到的是明文（masked=false）')
  check(!String(seed?.name).includes('*'), '管理员看到的名称未打码', seed?.name)
  check(seed?.canEdit === true && seed?.canDelete === true, '管理员列表行带可编辑 / 可删除标记')

  const platformRow = adminPage.data.records.find((r) => r.type === 'P')
  check(!!platformRow?.channelText, '平台类型带渠道摘要（平台 · 店铺）', platformRow?.channelText)
  const storeRow = adminPage.data.records.find((r) => r.type === 'S')
  check(!!storeRow?.channelText, '线下门店带购买地点', storeRow?.channelText)

  /* ---------- 3. 造执行级账号 ---------- */
  const created = await call('POST', '/api/system/users', token, {
    username: STAFF_USERNAME,
    realName: '供应商验证专员',
    password: 'test1234',
    role: 'SALES_STAFF',
    status: 1
  })
  const staffId = created?.data
  check(created?.code === 200 && !!staffId, '创建执行级临时账号', JSON.stringify(created))

  const staffToken = await loginAs(STAFF_USERNAME, 'test1234')
  check(!!staffToken, '执行级登录成功')

  /* ---------- 4. 执行级看到的列表：全部打码 ---------- */
  const staffPage = await call('GET', '/api/supplier/page?page=1&size=100', staffToken)
  const staffRows = staffPage?.data?.records || []
  check(staffRows.length > 0, '执行级也能看到列表（只是打码）', `total=${staffPage?.data?.total}`)
  check(
    staffRows.every((r) => r.masked === true),
    '执行级看到的每条记录都标记为已脱敏'
  )
  check(
    staffRows.every((r) => r.canEdit === false && r.canDelete === false),
    '执行级对别人的记录没有编辑 / 删除权限'
  )

  const staffSeed = staffRows.find((r) => r.id === seed.id)
  check(isMaskedName(staffSeed?.name), '名称打码：留前 2 字 + 星号', staffSeed?.name)
  check(seed?.name && staffSeed?.name && !staffSeed.name.includes(seed.name.slice(2, 4)), '打码后不再包含名称中段', staffSeed?.name)

  // 电话 / 联系人 / 地址 / 税号
  if (seed.contactPhone) {
    check(isMaskedPhone(staffSeed?.contactPhone), '电话打码：保前 3 后 4', `${seed.contactPhone} → ${staffSeed?.contactPhone}`)
  }
  if (seed.contactName) {
    check(/^.\*+$/.test(staffSeed?.contactName || ''), '联系人打码：保姓', `${seed.contactName} → ${staffSeed?.contactName}`)
  }
  if (seed.address) {
    check(staffSeed?.address === '****', '详细地址整段隐藏', staffSeed?.address)
    check(
      String(staffSeed?.fullAddress || '').endsWith('****'),
      '完整地址只到区县，门牌为星号',
      staffSeed?.fullAddress
    )
  }
  if (seed.taxNo) {
    check(staffSeed?.taxNo === '****', '纳税人识别号整段隐藏', staffSeed?.taxNo)
  }

  /* ---------- 5. 详情与下拉同样脱敏 ---------- */
  const staffDetail = await call('GET', `/api/supplier/${seed.id}`, staffToken)
  check(staffDetail?.data?.masked === true, '详情接口同样脱敏')
  check(isMaskedName(staffDetail?.data?.name), '详情里的名称也是打码的', staffDetail?.data?.name)

  const staffOptions = await call('GET', '/api/supplier/options', staffToken)
  const optList = staffOptions?.data || []
  check(optList.length > 0, '执行级能拿到下拉选项')
  check(
    optList.every((o) => o.masked === true),
    '下拉选项同样打码（不能从这里绕过列表）'
  )

  /* ---------- 6. 侧信道：按电话片段搜不到 ---------- */
  if (seed.contactPhone) {
    const frag = String(seed.contactPhone).slice(-4)
    const staffSearch = await call('GET', `/api/supplier/page?page=1&size=100&keyword=${frag}`, staffToken)
    check(
      staffSearch?.data?.total === 0,
      '执行级搜电话片段命中 0 条（防止逐位试探还原号码）',
      `keyword=${frag} total=${staffSearch?.data?.total}`
    )
    const adminSearch = await call('GET', `/api/supplier/page?page=1&size=100&keyword=${frag}`, token)
    check(adminSearch?.data?.total >= 1, '管理员搜同一片段能命中（说明拦截是按权限而非误伤）', `total=${adminSearch?.data?.total}`)
  }

  /* ---------- 7. 执行级的权限边界 ---------- */
  const staffUpdateOther = await call('PUT', `/api/supplier/${seed.id}`, staffToken, {
    name: seed.name,
    type: seed.type
  })
  check(staffUpdateOther?.code === 403, '执行级改别人的记录被拒（403）', JSON.stringify(staffUpdateOther))

  const staffDeleteOther = await call('DELETE', `/api/supplier/${seed.id}`, staffToken)
  check(staffDeleteOther?.code === 403, '执行级删别人的记录被拒（403）', JSON.stringify(staffDeleteOther))

  const staffStatus = await call('PUT', `/api/supplier/${seed.id}/status?status=0`, staffToken)
  check(staffStatus?.code === 403, '执行级不能启停（403）', JSON.stringify(staffStatus))

  const assignOther = await call('POST', '/api/supplier', staffToken, {
    name: TAG + '越权责任人',
    type: 'I',
    buyerId: seed.buyerId
  })
  check(assignOther?.code === 403, '执行级不能把责任人指定为别人（403）', JSON.stringify(assignOther))

  /* ---------- 8. 执行级录自己的，且看到的是明文 ---------- */
  const myName = TAG + '个人收购-' + RUN
  const mine = await call('POST', '/api/supplier', staffToken, {
    name: myName,
    type: 'S',
    purchasePlace: '自动验证商场 3 楼',
    contactName: '李四',
    contactPhone: '13912345678',
    province: '上海市',
    city: '上海市',
    district: '静安区',
    address: '南京西路 100 号'
  })
  const myId = mine?.data
  check(mine?.code === 200 && !!myId, '执行级能新增自己的供应商', JSON.stringify(mine))

  const staffPage2 = await call('GET', '/api/supplier/page?page=1&size=100&keyword=' + encodeURIComponent(TAG), staffToken)
  const mineRow = (staffPage2?.data?.records || []).find((r) => r.id === myId)
  check(!!mineRow, '能在列表里找到刚录的记录')
  check(mineRow?.masked === false, '自己录的记录对自己是明文（masked=false）')
  check(mineRow?.contactPhone === '13912345678', '自己的电话能看到完整号码', mineRow?.contactPhone)
  check(mineRow?.canEdit === true, '自己录的能编辑')

  const adminSeeMine = await call('GET', `/api/supplier/${myId}`, token)
  check(adminSeeMine?.data?.masked === false, '管理员看这条也是明文')
  check(adminSeeMine?.data?.buyerId === staffId, '责任人自动落成录入人自己', String(adminSeeMine?.data?.buyerId))

  /* ---------- 9. 类型校验 ---------- */
  const noPlatform = await call('POST', '/api/supplier', token, { name: TAG + '缺平台', type: 'P' })
  check(noPlatform?.code === 1003, '平台类型不选平台 → 1003', JSON.stringify(noPlatform))

  const noPlace = await call('POST', '/api/supplier', token, { name: TAG + '缺地点', type: 'S' })
  check(noPlace?.code === 1003, '线下门店不填购买地点 → 1003', JSON.stringify(noPlace))

  const platformNoShop = await call('POST', '/api/supplier', token, {
    name: TAG + '缺店铺',
    type: 'P',
    platform: 'PDD'
  })
  check(platformNoShop?.code === 1003, '平台类型店铺名和地点都空 → 1003', JSON.stringify(platformNoShop))

  const dup = await call('POST', '/api/supplier', token, { name: myName, type: 'I' })
  check(dup?.code === 1002, '名称重复 → 1002', JSON.stringify(dup))

  /* ---------- 10. 启停与入库单联动 ---------- */
  const off = await call('PUT', `/api/supplier/${myId}/status?status=0`, token)
  check(off?.code === 200, '主管可以停用')
  const afterOff = await call('GET', `/api/supplier/${myId}`, token)
  check(afterOff?.data?.status === 0 && afterOff?.data?.statusText === '停用', '停用状态已生效')
  const optAfterOff = await call('GET', '/api/supplier/options', token)
  check(
    !(optAfterOff?.data || []).some((o) => o.id === myId),
    '停用后不再出现在下拉选项里'
  )
  await call('PUT', `/api/supplier/${myId}/status?status=1`, token)

  const wh = await call('GET', '/api/warehouse/page?page=1&size=5', token)
  const prod = await call('GET', '/api/product/page?page=1&size=5', token)
  const warehouseId = wh?.data?.records?.[0]?.id
  const productId = prod?.data?.records?.[0]?.id
  if (warehouseId && productId) {
    const order = await call('POST', '/api/inbound', token, {
      direction: 'IN',
      inboundType: 'P',
      warehouseId,
      supplierId: myId,
      remark: TAG + '入库联动验证',
      items: [{ productId, quantity: 1, unitPrice: 88 }]
    })
    check(order?.code === 200, '创建带 supplierId 的入库单成功', JSON.stringify(order))
    if (order?.data) {
      const detail = await call('GET', `/api/inbound/${order.data}`, token)
      check(detail?.data?.supplierId === myId, '入库单保存了供应商 ID', String(detail?.data?.supplierId))
      check(detail?.data?.supplier === myName, '入库单的供应商名称由目录回填', detail?.data?.supplier)
      await call('DELETE', `/api/inbound/${order.data}`, token)
    }
  } else {
    check(false, '缺少仓库或商品，跳过入库联动验证')
  }

  /* ---------- 11. 清理 ---------- */
  if (myId) await call('DELETE', `/api/supplier/${myId}`, token)
  if (staffId) await call('DELETE', `/api/system/users/${staffId}`, token)

  console.log('\n清理中…')
  try {
    execSync(
      `MYSQL_PWD='Genshin20200915' mysql -uroot figure_erp -e "` +
        `DELETE ii FROM inbound_item ii JOIN inbound_order io ON ii.inbound_id = io.id WHERE io.remark LIKE '${TAG}%'; ` +
        `DELETE FROM inbound_order WHERE remark LIKE '${TAG}%'; ` +
        `DELETE FROM supplier WHERE name LIKE '${TAG}%'; ` +
        `DELETE FROM sys_user WHERE username = '${STAFF_USERNAME}';"`,
      { stdio: 'ignore' }
    )
    console.log('已清理测试数据')
  } catch (e) {
    console.log('清理失败，请手工核对：', e.message)
  }

  console.log(failed === 0 ? '\n全部通过' : `\n${failed} 项失败`)
  process.exit(failed === 0 ? 0 : 1)
}

main().catch((e) => {
  console.error(e)
  process.exit(1)
})
