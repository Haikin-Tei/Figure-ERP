/**
 * 中国省 / 市 / 区三级行政区划（收货地址用）。
 * <p>
 * 数据放在 {@code public/area/pca-code.json}，不进 JS bundle：
 * 一是 3000+ 条节点没必要压进首屏包，二是以后区划调整（撤县设区、新区挂牌）
 * 直接换这个 JSON 就行，不用改代码重新打包。
 * <p>
 * 省 / 市 / 区三段的拼接口径与后端 {@code SalesOrderService} 完全一致：
 * 跳过「市辖区」「县」这类占位层（否则会拼出「北京市 市辖区 朝阳区」），
 * 段之间用单个空格分隔。两边各拼一版会拼出两种格式，所以前端拼的只用于预览，
 * 真正落库的那一份仍由后端算 —— 和金额同一个原则。
 */

/** 原始数据结构：code / name / children */
export interface AreaNode {
  code: string
  name: string
  children?: AreaNode[]
}

/** el-cascader 需要的数据结构 */
export interface AreaOption {
  value: string
  label: string
  children?: AreaOption[]
}

/** 占位层：这些市级节点的名字对用户没意义，拼接时跳过 */
const PLACEHOLDER_CITY = new Set(['市辖区', '县', '省直辖县级行政区划', '自治区直辖县级行政区划'])

const SUFFIX = /(维吾尔自治区|壮族自治区|回族自治区|特别行政区|自治区|自治州|地区|省|市|辖区|区|县|盟)$/

let cache: AreaOption[] | null = null
let pending: Promise<AreaOption[]> | null = null

function toOption(node: AreaNode): AreaOption {
  const option: AreaOption = { value: node.code, label: node.name }
  if (node.children?.length) {
    option.children = node.children.map(toOption)
  }
  return option
}

/**
 * 加载省市区数据（同一页面只请求一次，失败后下次调用会重试）。
 * 用 BASE_URL 拼路径，部署到子目录时也能取到。
 */
export function loadAreaOptions(): Promise<AreaOption[]> {
  if (cache) return Promise.resolve(cache)
  if (pending) return pending
  pending = fetch(`${import.meta.env.BASE_URL}area/pca-code.json`)
    .then((res) => {
      if (!res.ok) throw new Error(`省市区数据加载失败：${res.status}`)
      return res.json() as Promise<AreaNode[]>
    })
    .then((nodes) => {
      cache = nodes.map(toOption)
      pending = null
      return cache
    })
    .catch((err) => {
      pending = null
      throw err
    })
  return pending
}

/** 节点名的「核心词」：去掉省 / 市 / 区 / 县等后缀，用于容忍「广东深圳市」这种省略写法 */
function coreOf(name: string): string {
  return name.replace(SUFFIX, '') || name
}

/**
 * 从 {@code from} 开始按字面匹配 name，允许中间夹空白。
 * 命中返回匹配结束位置，否则返回 null。
 */
function matchAt(text: string, from: number, name: string): number | null {
  let i = from
  for (const ch of name) {
    while (i < text.length && /\s/.test(text.charAt(i))) i += 1
    if (text.charAt(i) !== ch) return null
    i += 1
  }
  return i
}

/** 在一层节点里找最长匹配；先比全名，再比去掉后缀的核心词 */
function matchNode(nodes: AreaOption[], text: string, from: number): { node: AreaOption; end: number } | null {
  const sorted = [...nodes].sort((a, b) => b.label.length - a.label.length)
  for (const node of sorted) {
    const end = matchAt(text, from, node.label)
    if (end !== null) return { node, end }
  }
  for (const node of sorted) {
    const core = coreOf(node.label)
    if (core === node.label) continue
    const end = matchAt(text, from, core)
    if (end !== null) return { node, end }
  }
  return null
}

/**
 * 把一段完整地址反解成「三级 code + 门牌号」。
 * <p>
 * 只用于编辑历史订单：老数据的地址是一整串（没有独立的省市区列），
 * 拆出来才能回填到联动框里。拆不出来（用户手写的「公司前台代收」之类）返回 null，
 * 调用方把整串放进门牌号，保证原样保存、不丢字。
 */
export function parseAddress(
  text: string | null | undefined,
  options: AreaOption[]
): { codes: string[]; detail: string } | null {
  const raw = (text || '').trim()
  if (!raw || options.length === 0) return null

  const province = matchNode(options, raw, 0)
  if (!province) return null

  let end = province.end
  const codes = [province.node.value]
  const cities = province.node.children || []

  let cityHit = matchNode(cities, raw, end)
  // 直辖市（北京 / 上海 / 天津 / 重庆）只有「市辖区」一层，地址里通常不写这两个字，
  // 这里直接落到唯一的市级节点，接着匹配区县
  if (!cityHit && cities.length === 1) {
    cityHit = { node: cities[0] as AreaOption, end }
  }
  if (!cityHit) return null

  codes.push(cityHit.node.value)
  end = cityHit.end

  const districts = cityHit.node.children || []
  const districtHit = matchNode(districts, raw, end)
  if (!districtHit) return null

  codes.push(districtHit.node.value)
  return { codes, detail: raw.slice(districtHit.end).trim() }
}

/** 三个中文名 → 三级 code（编辑时后端只回中文名也能回填） */
export function codesOfNames(
  options: AreaOption[],
  names: (string | null | undefined)[]
): string[] {
  const codes: string[] = []
  let level: AreaOption[] | undefined = options
  let prevLabel = ''
  for (const name of names) {
    const value = (name || '').trim()
    if (!value || !level) break
    const current: AreaOption[] = level
    let node: AreaOption | undefined =
      current.find((n) => n.label === value) || current.find((n) => coreOf(n.label) === coreOf(value))
    // 兼容直辖市：库里把 city 存成省名（如 上海市 / 上海市 / 徐汇区），而区划数据里市级只有「市辖区」占位层
    const only = current.length === 1 ? current[0] : undefined
    if (!node && only && codes.length === 1 && value === prevLabel && PLACEHOLDER_CITY.has(only.label)) {
      node = only
    }
    if (!node) break
    codes.push(node.value)
    prevLabel = node.label
    level = node.children
  }
  return codes.length === names.filter((n) => (n || '').trim()).length ? codes : []
}

/** 省市区三级联动配置（点击展开；收货地址那套仍用 hover，不动） */
export const areaCascaderProps = {
  value: 'value',
  label: 'label',
  children: 'children',
  expandTrigger: 'click' as const
}

/** 三级 code → 省 / 市 / 区三列中文名（大客户 / 供应商等按三列落库的表单用） */
export function areaRegionOf(
  codes: string[],
  options: AreaOption[]
): { province: string; city: string; district: string } {
  const labels = areaLabelsOf(codes, options)
  const province = labels[0] || ''
  let city = labels[1] || ''
  const district = labels[2] || ''
  // 直辖市：区划数据里的占位市级「市辖区」归一成省名，与库内既有口径一致
  if (city === '市辖区') city = province
  return { province, city, district }
}

/** 三级 code → 三级中文名（编辑时用来还原 province / city / district） */
export function areaLabelsOf(codes: string[], options: AreaOption[]): string[] {
  const labels: string[] = []
  let level: AreaOption[] | undefined = options
  for (const code of codes) {
    const node: AreaOption | undefined = level?.find((n) => n.value === code)
    if (!node) break
    labels.push(node.label)
    level = node.children
  }
  return labels
}

/**
 * 三级 code → 完整地址（预览用）。
 * 与后端 resolveReceiverAddress 同口径：跳过占位市、去空、单空格分隔。
 */
export function joinAddress(
  codes: string[],
  detail: string | null | undefined,
  options: AreaOption[]
): string {
  const labels = areaLabelsOf(codes, options)
  const parts = labels.map((label, index) => (index === 1 && PLACEHOLDER_CITY.has(label) ? '' : label))
  parts.push((detail || '').trim())
  return parts.filter(Boolean).join(' ')
}
