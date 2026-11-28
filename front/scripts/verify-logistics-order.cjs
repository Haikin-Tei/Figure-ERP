/**
 * 物流单列表：接口端到端验证（HTTP 层，不依赖浏览器）。
 * 运行：node scripts/verify-logistics-order.cjs
 * 前置：后端 8080 在跑，admin/admin123 能登录，库里有至少一个启用的手办商品。
 *
 * 覆盖：字典 / 统计 / 分页 / 新增 / 详情 / 状态流转 / 非法流转拒绝 /
 *      编辑（仅已创建）/ 删除（仅已创建）/ 商品名搜索 / 按钮开关字段。
 *
 * 数据清理：测试单备注统一带「E2E 冒烟测试」，脚本末尾会调用后端删除接口清掉
 * 还能删的（已创建）；已到达 / 已取消的单属于终态，需要时用 SQL 按备注前缀物理清理。
 */
const BASE = process.env.API_BASE || 'http://localhost:8080'

let fail = 0
const check = (label, ok, detail) => {
  if (!ok) fail++
  console.log(`${ok ? '✅' : '❌'} ${label}${detail ? ' —— ' + detail : ''}`)
}

const MARK = 'E2E 冒烟测试'

async function api(path, { method = 'GET', token, body } = {}) {
  const res = await fetch(`${BASE}${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: body ? JSON.stringify(body) : undefined
  })
  const json = await res.json().catch(() => null)
  return { status: res.status, json }
}

;(async () => {
  // 1. 登录
  const login = await api('/api/auth/login', {
    method: 'POST',
    body: { username: 'admin', password: 'admin123' }
  })
  const token = login.json?.data?.token
  check('登录成功', Boolean(token), login.json?.message)
  if (!token) process.exit(1)

  // 2. 字典
  const dict = await api('/api/logistics/orders/dicts', { token })
  const d = dict.json?.data ?? {}
  check('字典：物流供应商', Array.isArray(d.suppliers) && d.suppliers.length >= 8, `${d.suppliers?.length} 家`)
  check(
    '字典：状态 C/T/A/X',
    Array.isArray(d.statuses) && d.statuses.length === 4,
    (d.statuses ?? []).map((s) => `${s.value}${s.label}`).join(' ')
  )
  check('字典：省市数据', Array.isArray(d.provinces) && d.provinces.length > 30, `${d.provinces?.length} 个省级行政区`)
  check('字典：已配置发货地', Array.isArray(d.origins) && d.origins.length > 0, `${d.origins?.length} 条`)

  // 3. 统计
  const summary = await api('/api/logistics/orders/summary', { token })
  const s = summary.json?.data ?? {}
  check(
    '统计字段齐全',
    ['total', 'created', 'inTransit', 'arrived', 'cancelled', 'monthCreated', 'monthArrived'].every(
      (k) => typeof s[k] === 'number'
    ),
    `全部 ${s.total} / 已创建 ${s.created} / 运输中 ${s.inTransit} / 已到达 ${s.arrived}`
  )

  // 4. 取一个启用商品
  const products = await api('/api/product/page?page=1&size=1&status=1', { token })
  const product = products.json?.data?.records?.[0]
  check('取到可用手办商品', Boolean(product), product ? `${product.name}（${product.weightWithBox}g）` : '')
  if (!product) process.exit(1)

  // 5. 新增（两个明细行，第二行同商品不同件数，验证合计）
  const created = await api('/api/logistics/orders', {
    method: 'POST',
    token,
    body: {
      supplierCode: 'SF',
      waybillNo: 'SF' + Date.now(),
      originProvince: '上海市',
      originCity: '上海市',
      originDistrict: '浦东新区',
      destProvince: '广东省',
      destCity: '深圳市',
      destDistrict: '南山区',
      destAddress: '科技园路 1 号',
      receiverName: '测试收货人',
      receiverPhone: '13800000000',
      freightAmount: 18.5,
      remark: MARK,
      items: [
        { productId: product.id, quantity: 2, remark: '第一行' },
        { productId: product.id, quantity: 1 }
      ]
    }
  })
  const id = created.json?.data
  check('新增物流单', Boolean(id), `id=${id} ${created.json?.message ?? ''}`)
  if (!id) process.exit(1)

  // 6. 详情：单号、状态、合计、摘要
  const detail = await api(`/api/logistics/orders/${id}`, { token })
  const o = detail.json?.data ?? {}
  check('单号自动生成 LO+日期+4位', /^LO\d{12}$/.test(o.orderNo ?? ''), o.orderNo)
  check('初始状态「已创建」', o.status === 'C' && o.statusText === '已创建', `${o.status} ${o.statusText}`)
  check('件数按明细重算', o.totalQuantity === 3, `${o.totalQuantity} 件`)
  check(
    '重量 = 件数 × 带盒重量',
    o.totalWeight === (product.weightWithBox ?? 0) * 3,
    `${o.totalWeight}g（单件 ${product.weightWithBox}g）`
  )
  check('明细返回 2 行', Array.isArray(o.items) && o.items.length === 2, `${o.items?.length} 行`)
  check('快照带出商品名', o.items?.[0]?.productName === product.name, o.items?.[0]?.productName)
  check('地址文案去重直辖市', o.originLabel === '上海市 浦东新区', o.originLabel)
  check('收货地文案含省市区', o.destLabel === '广东省 深圳市 南山区', o.destLabel)
  check('按钮开关：可编辑/可取消/可删除', o.canEdit === true && o.canCancel === true && o.canDelete === true)
  check('下一站是发货', o.nextStatus === 'T' && o.nextStatusText === '发货', `${o.nextStatus} ${o.nextStatusText}`)

  // 7. 状态流转 C → T（发货）
  const ship = await api(`/api/logistics/orders/${id}/status`, {
    method: 'PUT',
    token,
    body: { status: 'T', remark: '顺丰已揽收' }
  })
  const afterShip = (await api(`/api/logistics/orders/${id}`, { token })).json?.data ?? {}
  check('发货 C→T', ship.json?.code === 200 && afterShip.status === 'T', afterShip.statusText)
  check('发货时间已写入', Boolean(afterShip.shipTime), afterShip.shipTime)
  check('取消原因留痕到备注', (afterShip.remark ?? '').includes('顺丰已揽收'), afterShip.remark)
  check('运输中不可再编辑', afterShip.canEdit === false, `canEdit=${afterShip.canEdit}`)
  check('运输中可取消', afterShip.canCancel === true)
  check('下一站是确认到达', afterShip.nextStatus === 'A' && afterShip.nextStatusText === '确认到达')

  // 8. 非法流转：跳过到达直接取消后再想发货
  const illegalBack = await api(`/api/logistics/orders/${id}/status`, {
    method: 'PUT',
    token,
    body: { status: 'C' }
  })
  check(
    '非法流转被拒绝（T→C 不允许）',
    illegalBack.json?.code !== 200,
    `${illegalBack.json?.code} ${illegalBack.json?.message}`
  )

  // 9. 状态流转 T → A（到达）
  const arrive = await api(`/api/logistics/orders/${id}/status`, {
    method: 'PUT',
    token,
    body: { status: 'A' }
  })
  const afterArrive = (await api(`/api/logistics/orders/${id}`, { token })).json?.data ?? {}
  check('到达 T→A', arrive.json?.code === 200 && afterArrive.status === 'A', afterArrive.statusText)
  check('到达时间已写入', Boolean(afterArrive.arriveTime), afterArrive.arriveTime)
  // 终态时后端不返回这两个字段（全局 non_null 序列化），前端按 falsy 判断，等价的空值即可
  check('终态无下一站', !afterArrive.nextStatus && !afterArrive.nextStatusText)

  // 10. 已到达不可删、不可编辑
  const deleteArrived = await api(`/api/logistics/orders/${id}`, { method: 'DELETE', token })
  check('已到达不可删除', deleteArrived.json?.code !== 200, deleteArrived.json?.message)
  check('已到达不可编辑', afterArrive.canEdit === false && afterArrive.canDelete === false)

  // 11. 商品名搜索能命中
  const byProduct = await api(
    `/api/logistics/orders/page?page=1&size=10&keyword=${encodeURIComponent(product.name)}`,
    { token }
  )
  const hitIds = (byProduct.json?.data?.records ?? []).map((r) => r.id)
  check('按商品名能搜到本单', hitIds.includes(id), `命中 ${hitIds.length} 单`)

  // 12. 再建一单 → 编辑 → 删除
  const created2 = await api('/api/logistics/orders', {
    method: 'POST',
    token,
    body: {
      supplierCode: 'JD',
      destProvince: '北京市',
      destCity: '北京市',
      receiverName: '待删除',
      remark: MARK,
      items: [{ productId: product.id, quantity: 1 }]
    }
  })
  const id2 = created2.json?.data
  const edited = await api(`/api/logistics/orders/${id2}`, {
    method: 'PUT',
    token,
    body: {
      supplierCode: 'JD',
      waybillNo: 'JD999',
      destProvince: '北京市',
      destCity: '北京市',
      receiverName: '已改名',
      remark: MARK,
      items: [{ productId: product.id, quantity: 5 }]
    }
  })
  const afterEdit = (await api(`/api/logistics/orders/${id2}`, { token })).json?.data ?? {}
  check('编辑已创建单', edited.json?.code === 200 && afterEdit.receiverName === '已改名', afterEdit.receiverName)
  check('编辑后件数重算', afterEdit.totalQuantity === 5, `${afterEdit.totalQuantity} 件`)

  const removed = await api(`/api/logistics/orders/${id2}`, { method: 'DELETE', token })
  const gone = await api(`/api/logistics/orders/${id2}`, { token })
  check('删除已创建单', removed.json?.code === 200 && gone.json?.code !== 200, gone.json?.message)

  // 13. 列表摘要字段
  const page = await api('/api/logistics/orders/page?page=1&size=10', { token })
  const first = page.json?.data?.records?.[0] ?? {}
  check('列表返回总数', typeof page.json?.data?.total === 'number', `total=${page.json?.data?.total}`)
  check('列表带手办摘要', typeof first.productSummary === 'string' && first.productSummary.length > 0, first.productSummary)
  check('列表带状态文案', typeof first.statusText === 'string' && first.statusText.length > 0, first.statusText)

  console.log('')
  console.log(fail === 0 ? `🎉 全部通过（测试单 id=${id} 为已到达终态，可用 SQL 按备注清理）` : `❌ 失败 ${fail} 项`)
  process.exit(fail === 0 ? 0 : 1)
})().catch((err) => {
  console.error('脚本异常：', err)
  process.exit(1)
})
