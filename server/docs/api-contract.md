# 接口契约（API Contract）

> 适用代码：`server/`（Spring Boot 4.1.2 + MyBatis-Plus）
> 文档版本：**v2.39**
> 最后更新：2026-12-27
> 在线调试：`http://localhost:8080/swagger-ui.html`（字段中文说明与本文一致，本文额外记录了权限、错误码与业务规则）

本文档是前后端之间的**唯一约定来源**。前端按本文对接，后端按本文实现；两者不一致时，以本文为准并立即修正代码或文档。

---

## 0. 维护规则（改后端必读）

**任何触及对外契约的代码改动，必须在同一次提交里更新本文件**，具体三处：

1. §2 接口总览表（增 / 删 / 改行）
2. §3~§11 对应接口详情（共享结构、入参、出参、权限、错误码、示例）
3. §21 变更记录（新增一行，并把顶部「文档版本 / 最后更新」一起改掉）

触发条件（命中任意一条就要改文档）：

- 新增 / 删除 / 修改 `@GetMapping`、`@PostMapping`、`@PutMapping`、`@DeleteMapping`
- 修改 DTO / VO 的字段名、类型、必填性、默认值
- 修改校验注解（`@NotBlank`、`@Min`、`@Size` …）导致报错文案或边界变化
- 修改 `WebMvcConfig` 白名单、`AuthInterceptor` 鉴权方式
- 修改 Service 层的权限判定（`requireManager` / `requireAdmin`）
- 修改 `ResultCode` 枚举或业务异常的错误码

版本号规则：

| 变更类型 | 版本动作 | 例子 |
|---|---|---|
| 新增接口 / 新增出参字段（可向后兼容） | `v1.x` +1 | 给 `UserVO` 加 `phone` |
| 删除接口 / 字段改名 / 类型变更 / 必填变严格 | **`v2.0`（破坏性）** | `destProvince` 改名 `destinationProvince` |

> 新增可选入参、放宽校验、补充错误码属于兼容变更，走 `v1.x`。

---

## 1. 通用约定

### 1.1 地址与鉴权

| 项 | 约定 |
|---|---|
| Base URL | `http://localhost:8080`（前端通过 Vite 代理 `/api` → 该地址） |
| 路径前缀 | 所有业务接口以 `/api` 开头 |
| 鉴权方式 | 请求头 `Authorization: Bearer {token}`，token 由 `AUTH-01` 登录返回 |
| 令牌有效期 | 28800 秒（8 小时），过期需重新登录 |
| 免登录白名单 | `POST /api/auth/login`、`GET /api/system/health`、`GET /api/system/db`，其余接口一律需要令牌 |
| 跨域 | 允许来源按**模式**匹配（`app.cors.allowed-origin-patterns`），端口不锁定：`http://localhost:*`、`http://127.0.0.1:*`、`http://192.168.*:*`、`http://10.*:*`、`http://172.*:*`。Origin 不匹配时 Spring 直接返回 HTTP 403 `Invalid CORS request`（注意：同源 POST 浏览器也会带 `Origin`，用局域网 IP 打开前端同样会命中，所以开发期按网段放行；5173 被占用时 Vite 顺延端口也不会再 403） |

未带令牌 / 令牌过期 / 令牌非法时，**HTTP 状态码仍为 200**，响应体 `code = 401`，`message` 分别为「请先登录」「登录已过期，请重新登录」「登录凭证无效，请重新登录」。

### 1.2 统一响应结构

所有接口（含异常）返回 HTTP 200，前端只判断响应体里的 `code`。

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {}
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| code | int | 业务状态码，见 §1.3 |
| message | string | 提示文案，可直接展示给用户 |
| data | any | 业务数据；失败时为 `null` |

**`data` 为 `null` 时该字段会被省略**（全局配置 `default-property-inclusion: non_null`），例如无返回值的写操作实际响应是：

```json
{ "code": 200, "message": "保存成功" }
```

同理，出参中值为 `null` 的业务字段（如未设置 `destCity`、未登录过的 `lastLoginTime`）**不会出现在 JSON 里**，前端取值必须容忍字段缺失。`boolean` 基本类型（`cheapest` / `fastest`）不受影响，始终出现。

### 1.3 业务状态码

| code | 含义 | 出现场景 |
|---|---|---|
| 200 | 成功 | 正常返回 |
| 400 | 请求参数错误 | 缺少必填 query 参数、路径变量类型不对、JSON 体格式错误 |
| 401 | 未登录 / 登录已过期 | 无令牌、令牌失效、账号已被删除 |
| 403 | 没有权限 | 角色不足（如员工访问员工列表） |
| 404 | 资源不存在 | 访问了不存在的接口路径 |
| 405 | 请求方法不支持 | 用错 GET / POST |
| 500 | 系统内部错误 | 未预期异常，`message` 固定为「系统内部错误」 |
| 1000 | 业务处理失败 | 具体业务规则拦截，`message` 可直接展示 |
| 1001 | 数据不存在 | 按 id 查不到记录，或已被逻辑删除 |
| 1002 | 数据已存在 | 账号重复、同一路线重复定价 |
| 1003 | 参数校验失败 | `@Valid` 校验不通过，多条错误用「；」拼接 |

### 1.4 分页约定

分页接口入参统一为 `page`（从 **1** 开始）+ `size`，出参统一为 `PageResult<T>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| records | T[] | 当前页数据 |
| total | long | 总条数 |
| page | long | 当前页码 |
| size | long | 每页条数 |
| pages | long | 总页数 |

各接口的 `size` 上限不同：员工列表 1~200，物流价格列表 1~500。

### 1.5 字段类型约定

| 类型 | 约定 |
|---|---|
| 金额 | `BigDecimal`，单位「元」，报价值保留 2 位小数（四舍五入） |
| 重量 | `BigDecimal`，单位 kg，最多 2 位小数；**例外**：商品模块（§8）的「带盒重量」`weightWithBox` 为 `Integer`，单位 **g（克）** |
| 时间 | `LocalDateTime` 序列化为 ISO-8601 字符串，如 `2026-11-01T20:03:11`（可能带毫秒）。**注意不是** `yyyy-MM-dd HH:mm:ss`，前端展示需自行把 `T` 换成空格 |
| 状态 | `Integer`，`1` 启用 / `0` 停用；**例外**：仓库模块（§9）用单字符 `A` 使用中 / `C` 盘库中 / `D` 停用中，退货类型 `isReturn` 用 `N` / `Y` |
| 热度 | `Integer`，`0`~`100` 的整数；ACG 作品模块（§10）的 `heatScore` 是当前值，历史值存 `acg_heat_log` 并按日一点 |
| 逻辑删除 | 删除接口均为逻辑删除，数据仍在库中；被删除记录的 id 再次查询返回 `1001` |

### 1.6 角色与权限矩阵

角色分三层，**后端所有权限判断只认层级**（`UserRole.level`），不再逐个角色写 if；新增角色只要在枚举里加一行并指定层级，权限自动生效。

| 层级 | level | 包含角色 | 能做什么 |
|---|:--:|---|---|
| 管理级 | 3 | `ADMIN` 管理员、`GM` 总经理 | 员工账号增删改 + 全部业务 |
| 主管级 | 2 | `FINANCE_MANAGER` 财务主管、`SALES_MANAGER` 销售主管、`LOGISTICS_MANAGER` 物流主管、`HR_MANAGER` 人事主管（旧版 `MANAGER` 同层） | 维护业务数据：商品、仓库、货架、入库单、ACG 作品、发消息（**物流价格例外，详见下方注**） |
| 执行级 | 1 | 对应的 `*_STAFF` 专员（旧版 `STAFF` 同层） | 只读业务数据 |

| 能力 | 管理级 | 主管级 | 执行级 |
|---|:--:|:--:|:--:|
| 登录、取当前用户、退出 | ✓ | ✓ | ✓ |
| 系统字典 | ✓ | ✓ | ✓ |
| 员工列表 / 详情 | ✓ | ✓ | ✗ |
| 员工增删改 / 重置密码 / 启停 | ✓ | ✗ | ✗ |
| 物流价格查询、运费报价、物流字典 | ✓ | ✓ | ✓ |
| 物流价格变更单查询 / 统计 / 字典 / 详情 | ✓ | 仅物流主管 | ✗ |
| 提交价格变更单（新增 / 改价 / 删价 / 启停 / 批量） | ✓ | 仅物流主管 | 仅物流专员 |
| 审批价格变更单 | ✓ 不可审自己提交的，可审 level 2 与 level 3 | 仅能审 `requiredLevel=2` 的单（即物流专员提的），不可审自己提交的 | ✗ |
| 撤销自己提交的价格变更单 | ✓ | 仅物流主管 | 仅物流专员 |
| 物流单任务列表（销售待发货 / 退货待接收 / 物流单）查询、统计 | ✓ | ✓ | ✓ |
| 销售订单发货物流（生成物流单 + 销售单转已发货） | ✓ | 仅物流主管 | 仅物流专员 |
| 物流单编辑 / 状态流转 / 取消 / 删除 | ✓ | 仅物流主管 | 仅物流专员 |
| 退货（回收单）确认接收 | ✓ | ✓ | 仅销售专员 / 物流专员 |
| 手办商品查询、详情、图片访问 | ✓ | ✓ | ✓ |
| 手办商品增删改 / 启停 | ✓ | ✓ | ✗ |
| 上传商品图片 | ✓ | ✓ | ✓ |
| 仓库查询、详情 | ✓ | ✓ | ✓ |
| 仓库增删改 / 改状态 | ✓ | ✓ | ✗ |
| 货架查询、详情 | ✓ | ✓ | ✓ |
| 货架增删改 / 改状态 | ✓ | ✓ | ✗ |
| 出入库记录查询 / 详情 / 统计 / 字典 | ✓ | ✓ | ✓ |
| 出入库单增删改 / 确认入库 / 作废 | ✓ | ✓ | ✗ |
| 转储查询 / 详情 / 统计 / 字典 | ✓ | ✓ | ✓ |
| 新建转储申请 / 审核转储 / 作废转储 | ✓ | ✓ | ✗ |
| 完成转储（转储中 → 已转储） | ✓ | 仅物流主管 | 仅物流专员 |
| 某库位的库存行（出库 / 转储选货） | ✓ | ✓ | ✓ |
| ACG 作品查询、详情、趋势、下拉选项、选品分析 | ✓ | ✓ | ✓ |
| ACG 作品增删改 / 启停 | ✓ | ✓ | ✗ |
| 录入 ACG 作品热度 | ✓ | ✓ | ✗ |
| 上传 ACG 作品封面 | ✓ | ✓ | ✓ |
| 供应商查询 / 详情 / 统计 / 字典 / 下拉 | ✓ 明文 | ✓ 明文 | ✓ **敏感字段打码**（见 §1.7） |
| 新增供应商 | ✓ 可指定任意责任人 | ✓ 可指定任意责任人 | ✓ 但**只能把自己设为责任人** |
| 编辑 / 删除供应商 | ✓ 全部记录 | ✓ 全部记录 | 仅**自己负责的**记录（打码记录改了返回 `403`） |
| 供应商启用 / 停用 | ✓ | ✓ | ✗ |
| 个人消息查询 / 详情 / 已读 / 处理 / 删除 | ✓ | ✓ | ✓ |
| 个人待办查询 / 新增 / 编辑 / 勾选完成 / 删除（只限本人） | ✓ | ✓ | ✓ |
| 请假申请查询 / 详情 / 统计 | ✓ 全部员工 | ✓ 自己 + 本部门下属 | ✓ 仅本人 |
| 请假审批 | ✓ 全部（超级审批人） | ✓ 仅本部门下属；主管自己的单由总经理审 | ✗ |
| 请假代提 / 改删他人单据 | ✓ | ✗ | ✗ |
| 加班申请查询 / 详情 / 统计 | ✓ 全部员工 | ✓ 自己 + 本部门下属 | ✓ 仅本人 |
| 加班审批 | ✓ 全部（超级审批人） | ✓ 仅本部门下属；主管自己的单由总经理审 | ✗ |
| 加班代提 / 改删他人单据 | ✗ 仅本人 | ✗ 仅本人 | ✗ 仅本人 |
| 给他人发送消息 | ✓ | ✓ | ✗ |

> 前端不重复写角色清单：`GET /api/system/dicts` 的每个角色都带 `level`，登录用户信息里也带 `roleLevel`，页面统一按 `roleLevel >= 2` 判断按钮是否可点。
> **请假 / 加班走「按申请人层级」的审批链**：专员提交 → 本部门主管审批；主管提交 → 总经理审批；总经理提交 → 管理员审批；管理员是超级审批人，可审批任意部门的单。任何角色都不能审批自己提交的单。数据范围：管理级与人事岗看全部，主管看「自己 + 本部门下属」，其他角色只看自己 —— 详见 LV-01「数据范围」。
> **「本部门」由角色推导**：`SALES_STAFF → SALES_MANAGER`、`FINANCE_STAFF → FINANCE_MANAGER`、`LOGISTICS_STAFF → LOGISTICS_MANAGER`、`HR_STAFF → HR_MANAGER`、`STAFF → MANAGER`；系统暂无部门 / 汇报关系字段，同部门有多名主管时任意一名都可审批。
> **加班单只能本人提交**：主管、人事、管理级都不能代他人提，也不代他人编辑 / 删除；主管对下属的单只有审批权（通过 / 驳回）。请假单仍保留管理级代提（`LV-05`）。
> **首页归属（前端路由）**：`/dashboard` 数据概览只作为 `GM` 总经理、`SALES_MANAGER` 销售主管的首页；其他角色（含 `ADMIN` 管理员、各部门主管与专员）登录后进入 `/home` 工作台。管理员仍可从菜单打开数据概览，其余角色直接访问 `/dashboard` 会被路由守卫送回 `/home`。
> **角色在员工录入时必填**（`USER-03`）：数据库 `sys_user.role` 为 `NOT NULL` 且无默认值，后端按 `UserRole` 枚举校验，空值返回 `1003 请选择角色`，非法值返回 `1003 角色不合法`。
> **物流价格是层级判断的例外**：价格维护页只对 `LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM` 这四个**角色编码**开放，不按层级 —— 物流专员虽然只是执行级（level 1），但价格变更正是他发起的，用 `level >= 2` 会把他挡在门外；反过来，其他部门的 level 2 主管也不该看到物流的价目表。
> 前端 `canMaintainLogisticsPrice()`、菜单 `roles`、路由 `meta.roles`、后端 `requireMaintainer()` 四处用的是同一份角色清单。
> **物流单写操作与确认接收同样按角色编码放行**：混合任务列表查询（`LOD-01`~`LOD-04`、`LOD-09`、`LOD-10`）对所有登录用户开放；发货物流与物流单写操作（`LOD-05`~`LOD-08`、`LOD-11`）只给 `LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM`（前端 `LOGISTICS_ORDER_ROLES` / `canMaintainLogisticsOrder()`，后端 `requireOperator()`）；确认接收（`LOD-12`）额外放行 `SALES_STAFF` / `SALES_MANAGER` 与主管级及以上（与回收单写权限 `RecycleOrderService#requireWriter` 同口径）。

保护规则（违反返回 `1000`）：不能删除自己、不能停用自己、不能改自己的角色、系统必须保留至少一个启用状态的管理级账号（管理员或总经理）。

### 1.7 数据脱敏约定（供应商目录）

供应商是**外部合作方**，联系人、电话、地址属于对方的个人信息，不能让全员随便看。脱敏统一在**后端出口**做，前端不做二次遮罩 —— 前端遮罩只是视觉上盖一层，响应体里仍是明文，打开开发者工具就能拿到完整号码，等于没做。

**谁能看明文**：主管级及以上（`roleLevel >= 2`），或**该记录的责任人本人**（`buyerId` = 当前用户）。其余人拿到打码值，出参 `masked = true`。

**打码规则（标准力度）**

| 字段 | 明文示例 | 打码结果 | 规则 |
|---|---|---|---|
| `name` | 深圳市星辰模玩有限公司 | 深圳******** | 留前 2 字，其余每个字符一个 `*`，至少 3 个 `*`；名称 ≤ 3 字时**只留 1 字**（否则「小明」打成「小明*」等于没打） |
| `contactName` | 陈志强 | 陈** | 保姓，其余每个字一个 `*`；单字姓名补一个 `*` |
| `contactPhone` | 13812345678 | 138****5678 | 保前 3 位与后 4 位，中间**固定 4 个 `*`**；长度 ≤ 7 的一律整段 `****`（没有足够位数可留，留了就等于泄露） |
| `address`（详细门牌） | 科技园南路 18 号 A 座 302 | **** | 整段 `****`；`fullAddress` 仍返回「广东省深圳市南山区 ****」，即**只精确到区县** |
| `taxNo`（纳税人识别号） | 91440300MA5F… | **** | 整段 `****`；这是企业的公开信息，但与营业执照绑定，能反查到法人，一并遮掉 |

**不参与打码的字段**：`shopName`（平台店铺名）、`purchasePlace`（购买地点 / 商场名）、省 / 市 / 区县、`remark`、`buyerName`。这些是「货从哪来」的业务信息，遮掉之后记录就没有追溯价值了；它们也不指向具体自然人。

**三个出口口径必须一致**：列表 `SUP-01`、详情 `SUP-05`、下拉 `SUP-04` 都走同一个 `SupplierConverter`。下拉是最容易漏的一个 —— 如果下拉返回完整名称，那用下拉接口逐条翻页就能还原全部供应商名单，列表脱敏白做。

**侧信道防护**：`SUP-01` 的 `keyword` 对**非主管级**只匹配 `name` / `shopName` / `purchasePlace`，**不匹配** `contactName` / `contactPhone`。否则「搜 `138` 命中几条、搜 `1381` 又是几条」逐位试探即可还原完整号码，脱敏形同虚设。

**可见与可改同口径**：`canEdit` / `canDelete` 直接等于「本次能否看明文」。口径分开会出现「看不到电话却能改电话」的怪状态。

> 只读场景也一样：`masked=true` 的记录前端不该把打码值回写到表单再保存 —— `SUP-06` / `SUP-07` 会把它当成真实地址存进去。前端做法是打开编辑弹窗时把 `address` / `taxNo` 置空，让用户重新填。


---

## 2. 接口总览

共 **229** 个接口。「权限」列中「登录用户」= 任意已登录账号。

| ID | 模块 | 方法 | 路径 | 名称 | 权限 | 入参 | 出参 |
|---|---|---|---|---|---|---|---|
| SYS-01 | 系统 | GET | `/api/system/health` | 健康检查 | 免登录 | — | `Map` |
| SYS-02 | 系统 | GET | `/api/system/db` | 数据库连通检查 | 免登录 | — | `Map` |
| SYS-03 | 系统 | GET | `/api/system/dicts` | 系统字典 | 登录用户 | — | `Map` |
| AUTH-01 | 认证 | POST | `/api/auth/login` | 登录 | 免登录 | `LoginRequest` | `LoginVO` |
| AUTH-02 | 认证 | GET | `/api/auth/me` | 当前登录用户 | 登录用户 | — | `UserVO` |
| AUTH-03 | 认证 | POST | `/api/auth/logout` | 退出登录 | 登录用户 | — | — |
| USER-01 | 员工 | GET | `/api/system/users` | 分页查询员工 | 主管级及以上 + 人事岗 | `UserQuery` | `PageResult<UserVO>` |
| USER-02 | 员工 | GET | `/api/system/users/{id}` | 员工详情 | 主管级及以上 + 人事岗 | `id` | `UserVO` |
| USER-03 | 员工 | POST | `/api/system/users` | 新增员工 | 管理级 | `UserSaveRequest` | `Long` |
| USER-04 | 员工 | PUT | `/api/system/users/{id}` | 编辑员工 | 管理级 / 人事主管 | `id` + `UserSaveRequest` | — |
| USER-05 | 员工 | DELETE | `/api/system/users/{id}` | 删除员工 | 管理级 | `id` | — |
| USER-06 | 员工 | PUT | `/api/system/users/{id}/password` | 重置密码 | 管理级 | `id` + `PasswordResetRequest` | — |
| USER-07 | 员工 | PUT | `/api/system/users/{id}/status` | 启用 / 停用员工 | 管理级 | `id` + `status` | — |
| UPC-01 | 员工变更 | GET | `/api/system/user-changes/dicts` | 变更单状态字典 | 登录用户 | — | `Map` |
| UPC-02 | 员工变更 | GET | `/api/system/user-changes` | 分页查询变更单 | 管理级 / 主管级 / 人事岗 | `UserChangeQuery` | `PageResult<UserChangeVO>` |
| UPC-03 | 员工变更 | GET | `/api/system/user-changes/{id}` | 变更单详情（含前后快照） | 管理级 / 主管级 / 人事岗 | `id` | `UserChangeVO` |
| UPC-04 | 员工变更 | POST | `/api/system/user-changes` | 人事专员提交变更单 | 人事专员 | `UserChangeSubmitRequest` | `Long` |
| UPC-05 | 员工变更 | POST | `/api/system/user-changes/{id}/approve` | 人事主管审批（A 通过 / R 驳回） | 人事主管 | `id` + `ApproveRequest` | — |
| UPC-06 | 员工变更 | POST | `/api/system/user-changes/{id}/cancel` | 申请人撤销待审单 | 申请人本人 | `id` | — |
| ATT-01 | 考勤 | GET | `/api/attendance/page` | 分页查询考勤 | 登录用户 | `AttendanceQuery` | `PageResult<AttendanceVO>` |
| ATT-02 | 考勤 | GET | `/api/attendance/{id}` | 考勤详情 | 登录用户 | `id` | `AttendanceVO` |
| ATT-03 | 考勤 | GET | `/api/attendance/summary` | 考勤统计 | 登录用户 | — | `AttendanceSummaryVO` |
| ATT-04 | 考勤 | GET | `/api/attendance/dicts` | 考勤字典 | 登录用户 | — | `Map` |
| ATT-05 | 考勤 | POST | `/api/attendance` | 新增考勤 | 本人或主管 / 人事 | `AttendanceSaveRequest` | `Long` |
| ATT-06 | 考勤 | PUT | `/api/attendance/{id}` | 编辑考勤 | 本人或主管 / 人事 | `id` + `AttendanceSaveRequest` | — |
| ATT-07 | 考勤 | DELETE | `/api/attendance/{id}` | 删除考勤 | 本人或主管 / 人事 | `id` | — |
| LV-01 | 请假 | GET | `/api/leave/page` | 分页查询请假单 | 登录用户（管理级/人事全部，主管本部门，其他本人） | `LeaveQuery` | `PageResult<LeaveVO>` |
| LV-02 | 请假 | GET | `/api/leave/{id}` | 请假单详情 | 登录用户（同上） | `id` | `LeaveVO` |
| LV-03 | 请假 | GET | `/api/leave/summary` | 请假统计 | 登录用户（口径同列表） | — | `LeaveSummaryVO` |
| LV-04 | 请假 | GET | `/api/leave/dicts` | 请假字典 | 登录用户 | — | `Map` |
| LV-05 | 请假 | POST | `/api/leave` | 提交请假申请 | 本人；代提需管理级 | `LeaveSaveRequest` | `Long` |
| LV-06 | 请假 | PUT | `/api/leave/{id}` | 编辑请假申请 | 本人或管理级，仅待审批 | `id` + `LeaveSaveRequest` | — |
| LV-07 | 请假 | PUT | `/api/leave/{id}/cancel` | 撤销请假申请 | 仅本人 | `id` | — |
| LV-08 | 请假 | PUT | `/api/leave/{id}/approve` | 审批请假申请 | 按申请人层级：专员→主管 / 主管→总经理 / 总经理→管理员；管理员可审全部 | `id` + `ApproveRequest` | — |
| LV-09 | 请假 | DELETE | `/api/leave/{id}` | 删除请假申请 | 本人或管理级，仅待审批 | `id` | — |
| OT-01 | 加班 | GET | `/api/overtime/page` | 分页查询加班单 | 登录用户（管理级/人事全部，主管本部门，其他本人） | `OvertimeQuery` | `PageResult<OvertimeVO>` |
| OT-02 | 加班 | GET | `/api/overtime/{id}` | 加班单详情 | 登录用户（同上） | `id` | `OvertimeVO` |
| OT-03 | 加班 | GET | `/api/overtime/summary` | 加班统计 | 登录用户（口径同列表） | — | `OvertimeSummaryVO` |
| OT-04 | 加班 | GET | `/api/overtime/dicts` | 加班字典 | 登录用户 | — | `Map` |
| OT-05 | 加班 | POST | `/api/overtime` | 提交加班申请 | **仅本人**（不支持代提） | `OvertimeSaveRequest` | `Long` |
| OT-06 | 加班 | PUT | `/api/overtime/{id}` | 编辑加班申请 | **仅本人**，仅待审批 | `id` + `OvertimeSaveRequest` | — |
| OT-07 | 加班 | PUT | `/api/overtime/{id}/cancel` | 撤销加班申请 | 仅本人 | `id` | — |
| OT-08 | 加班 | PUT | `/api/overtime/{id}/approve` | 审批加班申请 | 按申请人层级（同 LV-08） | `id` + `ApproveRequest` | — |
| OT-09 | 加班 | DELETE | `/api/overtime/{id}` | 删除加班申请 | **仅本人**，仅待审批 | `id` | — |
| LOG-01 | 物流 | GET | `/api/logistics/prices` | 分页查询物流价格 | 登录用户 | `LogisticsPriceQuery` | `PageResult<LogisticsPriceVO>` |
| LOG-02 | 物流 | GET | `/api/logistics/prices/{id}` | 价格详情 | 登录用户 | `id` | `LogisticsPriceVO` |
| LPC-01 | 物流 | GET | `/api/logistics/price-changes/page` | 分页查询变更单 | 物流岗 + 管理级 | `PriceChangeQuery` | `PageResult<PriceChangeVO>` |
| LPC-02 | 物流 | GET | `/api/logistics/price-changes/summary` | 变更单统计 | 物流岗 + 管理级 | — | `PriceChangeSummaryVO` |
| LPC-03 | 物流 | GET | `/api/logistics/price-changes/dicts` | 变更字典 | 物流岗 + 管理级 | — | `Map` |
| LPC-04 | 物流 | GET | `/api/logistics/price-changes/{id}` | 变更单详情 | 物流岗 + 管理级 | `id` | `PriceChangeVO` |
| LPC-05 | 物流 | POST | `/api/logistics/price-changes` | 提交变更（新增/修改/删除/启停/批量） | 物流岗 + 管理级 | `PriceChangeSubmitRequest` | `Long` |
| LPC-06 | 物流 | PUT | `/api/logistics/price-changes/{id}/approve` | 审批变更单（通过 / 驳回） | 物流岗 + 管理级，且非申请人 | `id` + `ApproveRequest` | — |
| LPC-07 | 物流 | PUT | `/api/logistics/price-changes/{id}/cancel` | 撤销变更单 | 申请人本人 | `id` | — |
| LOG-08 | 物流 | GET | `/api/logistics/quote` | 运费报价查询 | 登录用户 | `QuoteQuery` | `QuoteResultVO` |
| LOG-09 | 物流 | GET | `/api/logistics/dicts` | 物流字典 | 登录用户 | — | `Map` |
| LOD-01 | 物流 | GET | `/api/logistics/orders/page` | 分页查询物流单 | 登录用户 | `LogisticsOrderQuery` | `PageResult<LogisticsOrderVO>` |
| LOD-02 | 物流 | GET | `/api/logistics/orders/{id}` | 物流单详情 | 登录用户 | `id` | `LogisticsOrderVO` |
| LOD-03 | 物流 | GET | `/api/logistics/orders/summary` | 物流单统计 | 登录用户 | — | `LogisticsOrderSummaryVO` |
| LOD-04 | 物流 | GET | `/api/logistics/orders/dicts` | 物流单字典 | 登录用户 | — | `Map` |
| LOD-05 | 物流 | POST | `/api/logistics/orders` | 新增物流单 | 物流岗 + 管理级 | `LogisticsOrderSaveRequest` | `Long` |
| LOD-06 | 物流 | PUT | `/api/logistics/orders/{id}` | 编辑物流单（仅已创建） | 物流岗 + 管理级 | `id` + `LogisticsOrderSaveRequest` | — |
| LOD-07 | 物流 | PUT | `/api/logistics/orders/{id}/status` | 物流单状态流转（发货/到达/取消） | 物流岗 + 管理级 | `id` + `LogisticsOrderStatusRequest` | — |
| LOD-08 | 物流 | DELETE | `/api/logistics/orders/{id}` | 删除物流单（仅已创建） | 物流岗 + 管理级 | `id` | — |
| LOD-09 | 物流 | GET | `/api/logistics/orders/tasks` | 混合任务列表（销售待发货 / 退货待接收 / 物流单） | 登录用户 | `LogisticsTaskQuery` | `PageResult<LogisticsTaskVO>` |
| LOD-10 | 物流 | GET | `/api/logistics/orders/tasks/summary` | 混合任务统计卡 | 登录用户 | — | `LogisticsTaskSummaryVO` |
| LOD-11 | 物流 | POST | `/api/logistics/orders/ship` | 销售订单发货物流（生成物流单 + 销售单转已发货） | 物流岗 + 管理级 | `LogisticsShipRequest` | `Long` |
| LOD-12 | 物流 | POST | `/api/logistics/orders/returns/{id}/receive` | 退货（回收单）确认接收 | 物流岗 / 销售岗 / 主管级及以上 | `id` + `LogisticsReceiveRequest` | — |
| PRO-01 | 商品 | GET | `/api/product/page` | 分页查询手办商品 | 登录用户 | `FigureProductQuery` | `PageResult<FigureProductVO>` |
| PRO-02 | 商品 | GET | `/api/product/{id}` | 商品详情 | 登录用户 | `id` | `FigureProductVO` |
| PRO-03 | 商品 | POST | `/api/product` | 新增商品 | 主管级及以上 | `FigureProductSaveRequest` | `Long` |
| PRO-04 | 商品 | PUT | `/api/product/{id}` | 编辑商品 | 主管级及以上 | `id` + `FigureProductSaveRequest` | — |
| PRO-05 | 商品 | DELETE | `/api/product/{id}` | 删除商品 | 主管级及以上 | `id` | — |
| PRO-06 | 商品 | PUT | `/api/product/{id}/status` | 启用 / 停用商品 | 主管级及以上 | `id` + `status` | — |
| PRO-07 | 商品 | POST | `/api/product/upload` | 上传商品图片 | 登录用户 | `file`(Multipart) | `String`(URL) |
| WH-01 | 仓库 | GET | `/api/warehouse/page` | 分页查询仓库 | 登录用户 | `WarehouseQuery` | `PageResult<WarehouseVO>` |
| WH-02 | 仓库 | GET | `/api/warehouse/{id}` | 仓库详情 | 登录用户 | `id` | `WarehouseVO` |
| WH-03 | 仓库 | POST | `/api/warehouse` | 新增仓库 | 主管级及以上 | `WarehouseSaveRequest` | `Long` |
| WH-04 | 仓库 | PUT | `/api/warehouse/{id}` | 编辑仓库 | 主管级及以上 | `id` + `WarehouseSaveRequest` | — |
| WH-05 | 仓库 | DELETE | `/api/warehouse/{id}` | 删除仓库 | 主管级及以上 | `id` | — |
| WH-06 | 仓库 | PUT | `/api/warehouse/{id}/status` | 修改仓库状态 | 主管级及以上 | `id` + `status` | — |
| SHELF-01 | 货架 | GET | `/api/shelf/page` | 分页查询货架 | 登录用户 | `ShelfQuery` | `PageResult<ShelfVO>` |
| SHELF-02 | 货架 | GET | `/api/shelf/{id}` | 货架详情 | 登录用户 | `id` | `ShelfVO` |
| SHELF-03 | 货架 | POST | `/api/shelf` | 新增货架 | 主管级及以上 | `ShelfSaveRequest` | `Long` |
| SHELF-04 | 货架 | PUT | `/api/shelf/{id}` | 编辑货架 | 主管级及以上 | `id` + `ShelfSaveRequest` | — |
| SHELF-05 | 货架 | DELETE | `/api/shelf/{id}` | 删除货架 | 主管级及以上 | `id` | — |
| SHELF-06 | 货架 | PUT | `/api/shelf/{id}/status` | 修改货架状态 | 主管级及以上 | `id` + `status` | — |
| INB-01 | 出入库 | GET | `/api/inbound/page` | 分页查询出入库单 | 登录用户 | `InboundQuery` | `PageResult<InboundOrderVO>` |
| INB-02 | 出入库 | GET | `/api/inbound/{id}` | 出入库单详情（含明细） | 登录用户 | `id` | `InboundOrderVO` |
| INB-03 | 出入库 | GET | `/api/inbound/summary` | 出入库统计（含出库侧） | 登录用户 | — | `InboundSummaryVO` |
| INB-04 | 出入库 | GET | `/api/inbound/dicts` | 方向 / 类型 / 状态字典 | 登录用户 | — | `Map` |
| INB-05 | 出入库 | POST | `/api/inbound` | 新增出入库单（入库落草稿 / 出库即时扣库存） | 主管级及以上 | `InboundSaveRequest` | `Long` |
| INB-06 | 出入库 | PUT | `/api/inbound/{id}` | 编辑出入库单（仅入库草稿） | 主管级及以上 | `id` + `InboundSaveRequest` | — |
| INB-07 | 出入库 | DELETE | `/api/inbound/{id}` | 删除出入库单（仅入库草稿） | 主管级及以上 | `id` | — |
| INB-08 | 出入库 | PUT | `/api/inbound/{id}/confirm` | 确认入库 | 主管级及以上 | `id` | — |
| INB-09 | 出入库 | PUT | `/api/inbound/{id}/cancel` | 作废出入库单 | 主管级及以上 | `id` | — |
| STK-01 | 库存 | GET | `/api/stock/page` | 分页查询库存（按手办汇总） | 登录用户 | `StockQuery` | `PageResult<StockVO>` |
| STK-02 | 库存 | GET | `/api/stock/summary` | 库存统计 | 登录用户 | — | `StockSummaryVO` |
| STK-03 | 库存 | GET | `/api/stock/{productId}/locations` | 手办的库位明细 | 登录用户 | `productId` | `StockLocationVO[]` |
| STK-04 | 库存 | GET | `/api/stock/rows` | 某仓库（可指定货架）的库存行（出库 / 转储选货用） | 登录用户 | `warehouseId` + `shelfId?` + `keyword?` | `StockRowVO[]` |
| TR-01 | 转储 | GET | `/api/transfer/page` | 分页查询转储单 | 登录用户 | `TransferQuery` | `PageResult<TransferOrderVO>` |
| TR-02 | 转储 | GET | `/api/transfer/{id}` | 转储单详情（含明细） | 登录用户 | `id` | `TransferOrderVO` |
| TR-03 | 转储 | GET | `/api/transfer/summary` | 转储统计 | 登录用户 | — | `TransferSummaryVO` |
| TR-04 | 转储 | GET | `/api/transfer/dicts` | 转储状态字典 | 登录用户 | — | `Map` |
| TR-05 | 转储 | POST | `/api/transfer` | 新建转储申请（落待审核，不动库存） | 主管级及以上 | `TransferSaveRequest` | `Long` |
| TR-06 | 转储 | PUT | `/api/transfer/{id}/cancel` | 作废转储（转储中直接作废；已转储双向回滚） | 主管级及以上 | `id` | — |
| TR-07 | 转储 | PUT | `/api/transfer/{id}/approve` | 审核转储（通过 → 转储中 / 驳回 → 已驳回） | 主管级及以上 | `id` + `TransferApproveRequest` | — |
| TR-08 | 转储 | PUT | `/api/transfer/{id}/complete` | 完成转储（搬库存并生成台账） | 物流岗或管理级 | `id` | — |
| ACG-01 | ACG | GET | `/api/acg/page` | 分页查询作品 | 登录用户 | `AcgWorkQuery` | `PageResult<AcgWorkVO>` |
| ACG-02 | ACG | GET | `/api/acg/{id}` | 作品详情 | 登录用户 | `id` | `AcgWorkVO` |
| ACG-03 | ACG | POST | `/api/acg` | 新增作品 | 主管级及以上 | `AcgWorkSaveRequest` | `Long` |
| ACG-04 | ACG | PUT | `/api/acg/{id}` | 编辑作品 | 主管级及以上 | `id` + `AcgWorkSaveRequest` | — |
| ACG-05 | ACG | DELETE | `/api/acg/{id}` | 删除作品 | 主管级及以上 | `id` | — |
| ACG-06 | ACG | PUT | `/api/acg/{id}/status` | 启用 / 停用作品 | 主管级及以上 | `id` + `status` | — |
| ACG-07 | ACG | POST | `/api/acg/{id}/heat` | 录入当期热度 | 主管级及以上 | `id` + `HeatRecordRequest` | — |
| ACG-08 | ACG | GET | `/api/acg/{id}/trend` | 作品热度趋势 | 登录用户 | `id` + `days` | `AcgHeatPointVO[]` |
| ACG-09 | ACG | GET | `/api/acg/analysis` | 选品分析总览 | 登录用户 | — | `AcgAnalysisVO` |
| ACG-10 | ACG | GET | `/api/acg/options` | 作品下拉选项 | 登录用户 | `keyword`（可选） | `AcgOptionVO[]` |
| ACG-11 | ACG | GET | `/api/acg/types` | 作品类型字典 | 登录用户 | — | `Map` |
| ACG-12 | ACG | POST | `/api/acg/upload` | 上传作品封面 | 登录用户 | `file`(Multipart) | `String`(URL) |
| MFG-01 | 厂商 | GET | `/api/manufacturer/page` | 分页查询厂商 | 登录用户 | `ManufacturerQuery` | `PageResult<ManufacturerVO>` |
| MFG-02 | 厂商 | GET | `/api/manufacturer/{id}` | 厂商详情 | 登录用户 | `id` | `ManufacturerVO` |
| MFG-03 | 厂商 | POST | `/api/manufacturer` | 新增厂商 | 主管级及以上 | `ManufacturerSaveRequest` | `Long` |
| MFG-04 | 厂商 | PUT | `/api/manufacturer/{id}` | 编辑厂商 | 主管级及以上 | `id` + `ManufacturerSaveRequest` | — |
| MFG-05 | 厂商 | DELETE | `/api/manufacturer/{id}` | 删除厂商 | 主管级及以上 | `id` | — |
| MFG-06 | 厂商 | PUT | `/api/manufacturer/{id}/status` | 启用 / 停用厂商 | 主管级及以上 | `id` + `status` | — |
| MFG-07 | 厂商 | GET | `/api/manufacturer/summary` | 厂商目录统计 | 登录用户 | — | `ManufacturerSummaryVO` |
| MFG-08 | 厂商 | GET | `/api/manufacturer/countries` | 国家地区筛选项 | 登录用户 | — | `String[]` |
| MFG-09 | 厂商 | GET | `/api/manufacturer/options` | 厂商下拉选项 | 登录用户 | `keyword`、`includeDisabled`（可选） | `ManufacturerOptionVO[]` |
| MFG-10 | 厂商 | POST | `/api/manufacturer/upload` | 上传厂商 Logo | 登录用户 | `file`(Multipart) | `String`(URL) |
| SUP-01 | 供应商 | GET | `/api/supplier/page` | 分页查询供应商 | 登录用户（敏感字段脱敏） | `SupplierQuery` | `PageResult<SupplierVO>` |
| SUP-02 | 供应商 | GET | `/api/supplier/summary` | 供应商统计 | 登录用户 | — | `SupplierSummaryVO` |
| SUP-03 | 供应商 | GET | `/api/supplier/dicts` | 供应商字典 | 登录用户 | — | `Map` |
| SUP-04 | 供应商 | GET | `/api/supplier/options` | 供应商下拉选项 | 登录用户（名称脱敏） | `keyword`、`includeDisabled`（可选） | `SupplierOptionVO[]` |
| SUP-05 | 供应商 | GET | `/api/supplier/{id}` | 供应商详情 | 登录用户（敏感字段脱敏） | `id` | `SupplierVO` |
| SUP-06 | 供应商 | POST | `/api/supplier` | 新增供应商 | 登录用户（非主管只能填自己） | `SupplierSaveRequest` | `Long` |
| SUP-07 | 供应商 | PUT | `/api/supplier/{id}` | 编辑供应商 | 本人或主管级及以上 | `id` + `SupplierSaveRequest` | — |
| SUP-08 | 供应商 | DELETE | `/api/supplier/{id}` | 删除供应商 | 本人或主管级及以上 | `id` | — |
| SUP-09 | 供应商 | PUT | `/api/supplier/{id}/status` | 启用 / 停用供应商 | 主管级及以上 | `id` + `status` | — |
| MSG-01 | 消息 | GET | `/api/message/page` | 分页查询我的消息 | 登录用户 | `MessageQuery` | `PageResult<MessageVO>` |
| MSG-02 | 消息 | GET | `/api/message/summary` | 未读统计 | 登录用户 | — | `MessageSummaryVO` |
| MSG-03 | 消息 | GET | `/api/message/types` | 消息类型字典 | 登录用户 | — | `Array<{code,text}>` |
| MSG-04 | 消息 | GET | `/api/message/{id}` | 消息详情（自动已读） | 登录用户 | `id` | `MessageVO` |
| MSG-05 | 消息 | PUT | `/api/message/{id}/read` | 标记已读 | 登录用户 | `id` | — |
| MSG-06 | 消息 | PUT | `/api/message/read-all` | 全部标为已读 | 登录用户 | `msgType`（可选） | `Integer` |
| MSG-07 | 消息 | PUT | `/api/message/{id}/handle` | 处理消息 | 登录用户 | `id` + `MessageHandleRequest` | — |
| MSG-08 | 消息 | DELETE | `/api/message/{id}` | 删除消息 | 登录用户 | `id` | — |
| MSG-09 | 消息 | POST | `/api/message` | 发送消息 | 主管级及以上 | `MessageSendRequest` | `Long` |
| TODO-01 | 待办 | GET | `/api/todo/today` | 今日待办汇总 | 登录用户 | — | `TodayTodoVO` |
| TODO-02 | 待办 | GET | `/api/todo/page` | 分页查询我的待办 | 登录用户 | `TodoQuery` | `PageResult<TodoVO>` |
| TODO-03 | 待办 | GET | `/api/todo/dicts` | 待办优先级 / 状态字典 | 登录用户 | — | `Map` |
| TODO-04 | 待办 | GET | `/api/todo/{id}` | 待办详情 | 登录用户 | `id` | `TodoVO` |
| TODO-05 | 待办 | POST | `/api/todo` | 新增待办 | 登录用户 | `TodoSaveRequest` | `Long` |
| TODO-06 | 待办 | PUT | `/api/todo/{id}` | 编辑待办 | 登录用户 | `id` + `TodoSaveRequest` | — |
| TODO-07 | 待办 | PUT | `/api/todo/{id}/status` | 勾选 / 取消完成 | 登录用户 | `id` + `status` | — |
| TODO-08 | 待办 | DELETE | `/api/todo/{id}` | 删除待办 | 登录用户 | `id` | — |
| ORD-01 | 订单 | GET | `/api/orders/page` | 分页查询订单 | 登录用户 | `SalesOrderQuery` | `PageResult<SalesOrderVO>` |
| ORD-02 | 订单 | GET | `/api/orders/summary` | 订单统计 | 登录用户 | — | `SalesOrderSummaryVO` |
| ORD-03 | 订单 | GET | `/api/orders/dicts` | 渠道 / 状态字典 | 登录用户 | — | `Map` |
| ORD-04 | 订单 | GET | `/api/orders/{id}` | 订单详情（含明细） | 登录用户 | `id` | `SalesOrderVO` |
| ORD-05 | 订单 | POST | `/api/orders` | 新增订单 | 销售岗 / 主管级及以上 | `SalesOrderSaveRequest` | `Long` |
| ORD-06 | 订单 | PUT | `/api/orders/{id}` | 编辑订单 | 销售岗 / 主管级及以上 | `id` + `SalesOrderSaveRequest` | — |
| ORD-07 | 订单 | PUT | `/api/orders/{id}/status` | 订单状态流转 | 销售岗 / 主管级及以上 | `id` + `SalesOrderStatusRequest` | — |
| ORD-08 | 订单 | DELETE | `/api/orders/{id}` | 删除订单 | 销售岗 / 主管级及以上 | `id` | — |
| ORD-09 | 订单 | GET | `/api/orders/purchase-history/{customerId}` | 大客户购买记录 | 登录用户 | `customerId` | `CustomerPurchaseHistoryVO` |
| ORD-10 | 订单 | PUT | `/api/orders/{id}/approval` | 订单审批（低价单通过 / 驳回） | 主管级及以上 | `id` + `SalesOrderApprovalRequest` | — |
| CUS-01 | 大客户 | GET | `/api/customer/page` | 分页查询大客户 | 登录用户 | `KeyCustomerQuery` | `PageResult<KeyCustomerVO>` |
| CUS-02 | 大客户 | GET | `/api/customer/summary` | 大客户统计 | 登录用户 | — | `KeyCustomerSummaryVO` |
| CUS-03 | 大客户 | GET | `/api/customer/dicts` | 维护状态字典 | 登录用户 | — | `Map` |
| CUS-04 | 大客户 | GET | `/api/customer/options` | 大客户下拉选项 | 登录用户 | `keyword` | `List<KeyCustomerOptionVO>` |
| CUS-05 | 大客户 | GET | `/api/customer/{id}` | 大客户详情 | 登录用户 | `id` | `KeyCustomerVO` |
| CUS-06 | 大客户 | POST | `/api/customer` | 新增大客户 | 销售岗 / 主管级及以上 | `KeyCustomerSaveRequest` | `Long` |
| CUS-07 | 大客户 | PUT | `/api/customer/{id}` | 编辑大客户 | 销售岗 / 主管级及以上 | `id` + `KeyCustomerSaveRequest` | — |
| CUS-08 | 大客户 | PUT | `/api/customer/{id}/status` | 停止 / 恢复维护 | 主管级及以上 | `id` + `status` | — |
| REC-01 | 回收 | GET | `/api/recycle/page` | 分页查询回收单 | 登录用户 | `RecycleOrderQuery` | `PageResult<RecycleOrderVO>` |
| REC-02 | 回收 | GET | `/api/recycle/summary` | 回收单统计 | 登录用户 | — | `RecycleSummaryVO` |
| REC-03 | 回收 | GET | `/api/recycle/dicts` | 回收单字典 | 登录用户 | — | `Map` |
| REC-04 | 回收 | GET | `/api/recycle/{id}` | 回收单详情 | 登录用户 | `id` | `RecycleOrderVO` |
| REC-05 | 回收 | POST | `/api/recycle` | 新增回收单 | 销售岗 / 主管级及以上 | `RecycleOrderSaveRequest` | `Long` |
| REC-06 | 回收 | PUT | `/api/recycle/{id}` | 编辑回收单 | 销售岗 / 主管级及以上 | `id` + `RecycleOrderSaveRequest` | — |
| REC-07 | 回收 | PUT | `/api/recycle/{id}/status` | 回收单状态流转 | 销售岗 / 主管级及以上 | `id` + `RecycleOrderStatusRequest` | — |
| REC-08 | 回收 | DELETE | `/api/recycle/{id}` | 删除回收单 | 销售岗 / 主管级及以上 | `id` | — |
| PRE-01 | 储值卡充值 | GET | `/api/prepaid/template/page` | 分页查询储值卡模板 | 登录用户 | `PrepaidTemplateQuery` | `PageResult<PrepaidTemplateVO>` |
| PRE-02 | 储值卡充值 | GET | `/api/prepaid/template/summary` | 储值卡模板统计 | 登录用户 | — | `PrepaidTemplateSummaryVO` |
| PRE-03 | 储值卡充值 | GET | `/api/prepaid/template/options` | 储值卡模板下拉选项 | 登录用户 | `includeDisabled`（可选） | `List<PrepaidTemplateOptionVO>` |
| PRE-04 | 储值卡充值 | GET | `/api/prepaid/template/{id}` | 储值卡模板详情 | 登录用户 | `id` | `PrepaidTemplateVO` |
| PRE-05 | 储值卡充值 | POST | `/api/prepaid/template` | 新增储值卡模板 | 主管级及以上 | `PrepaidTemplateSaveRequest` | `Long` |
| PRE-06 | 储值卡充值 | PUT | `/api/prepaid/template/{id}` | 编辑储值卡模板 | 主管级及以上 | `id` + `PrepaidTemplateSaveRequest` | — |
| PRE-07 | 储值卡充值 | PUT | `/api/prepaid/template/{id}/status` | 启用 / 停用储值卡模板 | 主管级及以上 | `id` + `PrepaidTemplateStatusRequest` | — |
| PRE-08 | 储值卡充值 | DELETE | `/api/prepaid/template/{id}` | 删除储值卡模板 | 主管级及以上 | `id` | — |
| PPO-01 | 储值卡充值 | GET | `/api/prepaid/order/page` | 分页查询售卡订单 | 登录用户 | `PrepaidOrderQuery` | `PageResult<PrepaidOrderVO>` |
| PPO-02 | 储值卡充值 | GET | `/api/prepaid/order/summary` | 售卡订单统计 | 登录用户 | — | `PrepaidOrderSummaryVO` |
| PPO-03 | 储值卡充值 | GET | `/api/prepaid/order/dicts` | 售卡订单字典 | 登录用户 | — | `Map` |
| PPO-04 | 储值卡充值 | GET | `/api/prepaid/order/{id}` | 售卡订单详情 | 登录用户 | `id` | `PrepaidOrderVO` |
| PPO-05 | 储值卡充值 | POST | `/api/prepaid/order` | 客户购买储值卡（建售卡订单） | 销售岗 / 主管级及以上 | `PrepaidOrderCreateRequest` | `Long` |
| PPO-06 | 储值卡充值 | PUT | `/api/prepaid/order/{id}/extend` | 申请延期（每卡限一次） | 销售岗 / 主管级及以上 | `id` | — |
| PPO-07 | 储值卡充值 | PUT | `/api/prepaid/order/{id}/cancel` | 作废储值卡 | 销售岗 / 主管级及以上 | `id` + `PrepaidOrderCancelRequest`（可选） | — |
| PPO-08 | 储值卡充值 | DELETE | `/api/prepaid/order/{id}` | 删除售卡订单 | 销售岗 / 主管级及以上 | `id` | — |
| PPA-01 | 储值卡充值 | GET | `/api/prepaid/aftersale/page` | 分页查询储值卡售后列表 | 登录用户 | `PrepaidAfterSaleQuery` | `PageResult<PrepaidOrderVO>` |
| PPA-02 | 储值卡充值 | GET | `/api/prepaid/aftersale/summary` | 储值卡售后统计 | 登录用户 | — | `PrepaidAfterSaleSummaryVO` |
| PPA-03 | 储值卡充值 | GET | `/api/prepaid/aftersale/{id}/refund-preview` | 退卡试算 | 登录用户 | `id` | `PrepaidRefundPreviewVO` |
| PPA-04 | 储值卡充值 | GET | `/api/prepaid/aftersale/{id}/flows` | 储值卡售后流水 | 登录用户 | `id` | `List<PrepaidCardFlowVO>` |
| PPA-05 | 储值卡充值 | POST | `/api/prepaid/aftersale/{id}/consume` | 登记消费扣款 | 销售岗 / 主管级及以上 | `id` + `PrepaidFlowRequest` | — |
| PPA-06 | 储值卡充值 | POST | `/api/prepaid/aftersale/{id}/rollback` | 登记退货回退 | 销售岗 / 主管级及以上 | `id` + `PrepaidFlowRequest` | — |
| PPA-07 | 储值卡充值 | POST | `/api/prepaid/aftersale/{id}/refund` | 办理退卡结算 | 销售岗 / 主管级及以上 | `id` + `PrepaidRefundRequest`（可选） | — |
| DSH-01 | 数据概览 | GET | `/api/dashboard/overview` | 数据概览总览 | 管理员 / 总经理 / 销售主管 | `days`（可选，默认 30） | `DashboardOverviewVO` |
| AUC-01 | 拍卖订单 | GET | `/api/auction-orders/page` | 分页查询拍卖订单 | 登录用户 | `AuctionOrderQuery` | `PageResult<AuctionOrderVO>` |
| AUC-02 | 拍卖订单 | GET | `/api/auction-orders/summary` | 拍卖订单统计 | 登录用户 | — | `AuctionSummaryVO` |
| AUC-03 | 拍卖订单 | GET | `/api/auction-orders/dicts` | 拍卖订单字典 | 登录用户 | — | `Map` |
| AUC-04 | 拍卖订单 | GET | `/api/auction-orders/{id}` | 拍卖订单详情 | 登录用户 | `id` | `AuctionOrderVO` |
| AUC-05 | 拍卖订单 | POST | `/api/auction-orders` | 新增拍卖订单 | 销售岗 / 主管级及以上 | `AuctionOrderSaveRequest` | `Long` |
| AUC-06 | 拍卖订单 | PUT | `/api/auction-orders/{id}` | 编辑拍卖订单 | 销售岗 / 主管级及以上 | `id` + `AuctionOrderSaveRequest` | — |
| AUC-07 | 拍卖订单 | PUT | `/api/auction-orders/{id}/status` | 拍卖订单状态流转 | 销售岗 / 主管级及以上 | `id` + `AuctionOrderStatusRequest` | — |
| AUC-08 | 拍卖订单 | DELETE | `/api/auction-orders/{id}` | 删除拍卖订单 | 销售岗 / 主管级及以上 | `id` | — |
| PRS-01 | 预售订单 | GET | `/api/presale-orders/page` | 分页查询预售订单 | 登录用户 | `PresaleOrderQuery` | `PageResult<PresaleOrderVO>` |
| PRS-02 | 预售订单 | GET | `/api/presale-orders/summary` | 预售订单统计 | 登录用户 | — | `PresaleSummaryVO` |
| PRS-03 | 预售订单 | GET | `/api/presale-orders/dicts` | 预售订单字典 | 登录用户 | — | `Map` |
| PRS-04 | 预售订单 | GET | `/api/presale-orders/{id}` | 预售订单详情 | 登录用户 | `id` | `PresaleOrderVO` |
| PRS-05 | 预售订单 | POST | `/api/presale-orders` | 新增预售订单 | 销售岗 / 主管级及以上 | `PresaleOrderSaveRequest` | `Long` |
| PRS-06 | 预售订单 | PUT | `/api/presale-orders/{id}` | 编辑预售订单 | 销售岗 / 主管级及以上 | `id` + `PresaleOrderSaveRequest` | — |
| PRS-07 | 预售订单 | PUT | `/api/presale-orders/{id}/status` | 预售订单状态流转 | 销售岗 / 主管级及以上 | `id` + `PresaleOrderStatusRequest` | — |
| PRS-08 | 预售订单 | DELETE | `/api/presale-orders/{id}` | 删除预售订单 | 销售岗 / 主管级及以上 | `id` | — |
| CPN-01 | 优惠券 | GET | `/api/promo/customer-groups` | 预设客群列表 | 登录用户 | — | `List<CustomerGroupVO>` |
| CPN-02 | 优惠券 | GET | `/api/promo/coupons/dicts` | 优惠券字典 | 登录用户 | — | `Map` |
| CPN-03 | 优惠券 | POST | `/api/promo/coupons` | 创建优惠券并发放 | 主管级及以上 | `CouponCreateRequest` | `CouponCreateResultVO` |
| CPN-04 | 优惠券 | GET | `/api/promo/coupons/page` | 分页查询优惠券 | 登录用户 | `CouponIssueQuery` | `PageResult<CouponIssueVO>` |
| CPN-05 | 优惠券 | GET | `/api/promo/coupons/summary` | 优惠券统计 | 登录用户 | — | `CouponIssueSummaryVO` |
| CPN-06 | 优惠券 | GET | `/api/promo/coupons/{id}` | 优惠券详情 | 登录用户 | `id` | `CouponIssueVO` |
| CPN-07 | 优惠券 | PUT | `/api/promo/coupons/{id}/redeem` | 核销优惠券 | 销售岗 / 主管级及以上 | `id` + `CouponRedeemRequest` | `CouponRedeemResultVO` |
| CPN-08 | 优惠券 | PUT | `/api/promo/coupons/{id}/void` | 作废优惠券 | 主管级及以上 | `id` + `CouponVoidRequest`（可选） | — |

---

## 3. 共享数据结构

多个接口复用的出参结构集中定义在这里，接口详情里只写结构名。

### 3.1 `UserVO`（员工信息）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 员工 ID |
| username | String | 登录账号 |
| realName | String | 员工姓名 |
| avatar | String | 头像地址，未设置为空 |
| privacyVisible | Boolean | 是否下发隐私栏：管理级 + 人事岗为 `true`，其他角色为 `false` / 字段为 null |
| gender | String | 性别 `MALE` 男 / `FEMALE` 女 / `UNKNOWN` 未知，明文；无权限时为 null |
| birthDate | LocalDate | 出生日期 `yyyy-MM-dd`，明文；无权限时为 null |
| idCard | String | 身份证号：**管理级明文**（如 `11010519491231002X`），**人事岗掩码**（`110105********002X`），其他角色 null |
| nativePlace | String | 籍贯，明文；无权限时为 null |
| householdAddress | String | 户籍地址，明文；无权限时为 null |
| role | String | 角色编码：`ADMIN` / `GM` / `FINANCE_MANAGER` / `FINANCE_STAFF` / `SALES_MANAGER` / `SALES_STAFF` / `LOGISTICS_MANAGER` / `LOGISTICS_STAFF` / `HR_MANAGER` / `HR_STAFF`（旧版 `MANAGER` / `STAFF`），见 §13.1 |
| roleLabel | String | 角色中文，如「财务主管」 |
| roleGroup | String | 角色板块：系统 / 管理层 / 财务 / 销售 / 物流 / 人事 / 通用，前端下拉分组用 |
| roleLevel | Integer | 权限层级：3 管理级 / 2 主管级 / 1 执行级，前端据此判断按钮是否可点 |
| status | Integer | 1 启用 / 0 停用 |
| intro | String | 员工介绍 |
| remark | String | 备注 |
| lastLoginTime | LocalDateTime | 最后登录时间，从未登录则为空 |
| createTime | LocalDateTime | 创建时间 |

> 永不返回 `password`。字段到 VO 的转换只有一个出口 `UserConverter.toVO`；
> 带隐私栏的员工接口用 `UserConverter.toPrivacyVO`，登录接口 `AUTH-01/02` 仍走 `toVO`，不下发隐私字段。

#### 3.1.1 `UserChangeVO`（员工信息变更单）与字段快照

| 字段 | 类型 | 说明 |
|---|---|---|
| id / changeNo | Long / String | 主键 / 单号 `UPC + yyyyMMdd + 4 位` |
| targetUserId / targetName | Long / String | 被修改员工 ID 与姓名快照 |
| applicantId / applicantName | Long / String | 提交人 ID 与姓名快照 |
| status / statusText | String / String | 状态与文案，见 §13.28 |
| reason | String | 申请事由 |
| beforeData / afterData | `Map<String,String>` | 修改前 / 后字段快照，键顺序固定：`realName` / `role` / `status` / `gender` / `birthDate` / `idCard` / `nativePlace` / `householdAddress` / `intro` / `remark`；**人事岗的 `idCard` 为掩码**，管理级为明文 |
| approverName / approveRemark | String | 审批人姓名快照 / 审批意见 |
| applyTime / approveTime | LocalDateTime | 提交时间 / 审批（含驳回、撤销）时间 |
| canApprove / canCancel | Boolean | 当前登录人能否审批 / 撤销，前端据此显示按钮 |

`UserChangeSubmitRequest` 复用 `UserSaveRequest` 的全部可编辑字段（账号与密码除外），额外带 `userId`（改谁）与 `reason`（事由）。
其中 `idCardNew` 专供看不到原号的人事岗使用：填写才覆盖号码，**留空则保持原号**，
因此表单里回传的掩码串绝不会被写进数据库。

### 3.2 `LoginVO`（登录结果）

| 字段 | 类型 | 说明 |
|---|---|---|
| token | String | JWT 令牌，放入 `Authorization: Bearer {token}` |
| tokenType | String | 固定 `Bearer` |
| expiresIn | long | 有效期（秒），当前 28800 |
| user | `UserVO` | 登录用户信息，登录后无需再调 `AUTH-02` |

### 3.3 `LogisticsPriceVO`（物流价格）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 价格记录 ID |
| supplierCode | String | 供应商编码，见 §13.3 |
| supplierName | String | 供应商名称，如「顺丰速运」 |
| originProvince | String | 出发地-省 |
| originCity | String | 出发地-市 |
| originDistrict | String | 出发地-区/县，未填为空串 |
| originLabel | String | 出发地展示文案，如「上海市 浦东新区」 |
| destProvince | String | 目的地-省 |
| destCity | String | 目的地-市，为空表示全省统一价 |
| destLabel | String | 目的地展示文案，如「广东省 深圳市」/「广东省（全省）」 |
| zoneLabel | String | 所属运费区域，如「华南」 |
| firstWeight | BigDecimal | 首重重量（kg） |
| firstPrice | BigDecimal | 首重价格（元） |
| additionalWeight | BigDecimal | 续重单位（kg） |
| additionalPrice | BigDecimal | 续重单价（元） |
| priceLabel | String | 计价公式说明，如「首重 1kg 12 元，续重每 1kg 2 元」 |
| estimatedDays | Integer | 预计时效（天） |
| status | Integer | 1 启用 / 0 停用 |
| remark | String | 备注 |
| pendingChangeNo | String | 正在走审批的变更单号；非空表示这条价格的改动还没批下来，此时 `status` 是提交时被临时置的 `0` |
| pendingChangeId | Long | 对应的变更单 id，前端据此直接打开详情抽屉 |
| createTime | LocalDateTime | 创建时间 |
| updateTime | LocalDateTime | 更新时间 |

> `pendingChangeNo` 非空时前端要把状态列渲染成「变更待审 + 单号」，否则用户只看到「停用」会以为是谁手工停的，找不到原因。

### 3.4 `QuoteResultVO`（运费报价对比）

| 字段 | 类型 | 说明 |
|---|---|---|
| originLabel | String | 出发地展示文案 |
| destLabel | String | 目的地展示文案 |
| zoneLabel | String | 目的地所属运费区域 |
| weight | BigDecimal | 本次查询重量（kg） |
| items | `QuoteItemVO[]` | 各家报价，按总价升序、同价按时效升序；无可用报价时为 `[]` |
| count | int | 报价条数 |
| lowestPrice | BigDecimal | 最低总价，无报价时为空 |
| lowestSupplier | String | 最低价供应商名称，无报价时为空 |
| fastestDays | Integer | 最短时效（天），全部无时效时为空 |
| advice | String | 一句话建议（含价格最低 / 时效最快的对比文案） |

### 3.5 `QuoteItemVO`（单个供应商报价）

| 字段 | 类型 | 说明 |
|---|---|---|
| supplierCode | String | 供应商编码 |
| supplierName | String | 供应商名称 |
| totalPrice | BigDecimal | 总价（元），2 位小数 |
| firstWeight | BigDecimal | 首重重量（kg） |
| firstPrice | BigDecimal | 首重价格（元） |
| additionalWeight | BigDecimal | 续重单位（kg） |
| additionalPrice | BigDecimal | 续重单价（元） |
| additionalUnits | BigDecimal | 超出首重后计费的档数（向上取整），未超首重为 0 |
| formula | String | 计价明细，如「首重 1kg 12.00 元 + 续重 2×1kg × 2.00 元」 |
| estimatedDays | Integer | 预计时效（天），可能为空 |
| cheapest | boolean | 是否最低价（并列最低价全部为 `true`） |
| fastest | boolean | 是否最快（并列最快全部为 `true`） |
| remark | String | 备注 |

### 3.6 `FigureProductVO`（手办商品）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 商品 ID |
| name | String | 商品名称（手办全称） |
| code | String | **SKU 唯一编码**，系统自动生成（`FP000001` 起）；历史数据由启动任务补齐，正常都有值 |
| barcode | String | 品类条形码（EAN-13 / UPC-A），可空（不出现在 JSON 中） |
| manufacturerId | Long | 厂商 ID（`manufacturer.id`）；未关联厂商时为空（不出现在 JSON 中） |
| brand | String | 品牌 / 厂商名称；已关联厂商时取厂商目录的**当前**名称 |
| manufacturerLogo | String | 厂商 Logo；已关联且厂商有 Logo 时返回，用于列表展示 |
| series | String | 系列 |
| characterName | String | 角色名 |
| workId | Long | ACG 作品 ID（`acg_work.id`，来自「目录维护 → 作品目录及维护」）；未关联时为空（不出现在 JSON 中） |
| workName | String | 作品名称；已关联时取作品目录的**当前**名称 |
| workTypeText | String | 作品类型文案，如「动画」「游戏」 |
| material | String | 材质，如 PVC/ABS |
| lengthCm | BigDecimal | 长（cm，保留 1 位小数） |
| widthCm | BigDecimal | 宽（cm） |
| heightCm | BigDecimal | 高（cm） |
| weightWithBox | Integer | **带盒重量（g，克）**，含外包装盒；这是录入时必须标注的重量口径 |
| images | String[] | 商品图片 URL 列表，3~4 张，形如 `/uploads/products/<uuid>.<ext>` |
| specLabel | String | 规格展示文案，如「28.5×18.0×30.0 cm / 带盒 1200 g」；缺字段则省略对应段 |
| remark | String | 备注 |
| status | Integer | 1 启用 / 0 停用 |
| retailPrice | BigDecimal | 建议零售价（元，2 位小数）；未设置时为空（不出现在 JSON 中） |
| createTime | LocalDateTime | 创建时间 |
| updateTime | LocalDateTime | 更新时间 |

> 字段到 VO 的转换只有一个出口 `FigureProductConverter.toVO`；图片在库中以逗号拼接存储，出参时拆回列表并过滤空串。
>
> **品牌与厂商的关系**：`figure_product.manufacturer_id` 是品牌来源（来自「目录维护 → 厂商目录维护」），`brand` 是保存时写入的厂商名称快照。
> 查询 / 详情时若 `manufacturerId` 能匹配到厂商，会用厂商目录里的**最新名称**覆盖 `brand`，因此厂商改名后商品列表自动跟随；
> 厂商被停用不影响展示（仍按 id 解析名称），只有逻辑删除才会退回快照文本。
>
> **作品来自（workId）**：取值来自「作品目录及维护」（`ACG-10`），表示这件手办取材自哪部作品。
> 与品牌不同，作品名**不落快照列** —— 详情/列表都按 `work_id` 回查 `acg_work` 取当前名称，
> 所以作品改名后商品上的 `workName` 自动跟着变；作品被逻辑删除时 `workName` 为空，`workId` 仍保留原值。
> 该字段可空：老商品没有关联作品，强制必填会让这些商品无法编辑。
>
> **建议零售价（retailPrice）**：商品的参考零售价（元，2 位小数），可空。录入订单选择该商品时，前端把 `retailPrice` 带出作为成交单价，销售可在单价栏直接改价；成交单价低于它时订单进入「待审批」。
> 未设置（`null`）表示不设参考价：录单不带价、也不参与低价判定。编辑商品时传 `null` 可清空。

### 3.7 `AcgWorkVO`（ACG 作品）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 作品 ID |
| workCode | String | 作品编号，如 `ACG-001`，未填为空（不出现在 JSON 中） |
| name | String | 作品名称（中文） |
| originalName | String | 原名（日文 / 英文） |
| workType | String | 类型码，见 §13.5 |
| workTypeText | String | 类型中文，如「动画」 |
| ipOwner | String | 版权方 / 发行方 |
| studio | String | 制作公司 / 开发商 |
| author | String | 作者 / 原作 |
| releaseYear | Integer | 首播 / 发行年份 |
| releaseStatus | String | 连载状态码，见 §13.6 |
| releaseStatusText | String | 连载状态中文 |
| heatScore | Integer | 当前热度 0~100 |
| monthlySales | Integer | 近 30 天周边销量（件） |
| totalSales | Integer | 累计销量（件） |
| tags | String[] | 标签列表，库中逗号拼接 |
| coverImage | String | 封面图 URL，形如 `/uploads/acg/<uuid>.<ext>` |
| heatUpdatedAt | LocalDateTime | 热度最近更新时间 |
| remark | String | 备注 |
| status | Integer | 1 可选（进入下拉选项）/ 0 停用 |
| trendRate | BigDecimal | **计算值**：热度环比涨跌幅（%），`10.3` 表示上涨 10.3%；无历史快照时为 `0.0` |
| trendText | String | **计算值**：上升 / 下降 / 持平（±0.5% 以内算持平） |
| potentialScore | BigDecimal | **计算值**：选品潜力分 0~100，口径见 §10.2 |
| potentialLevel | String | **计算值**：S / A / B / C |
| potentialLevelText | String | 等级建议：重点主推 / 积极备货 / 常规跟进 / 谨慎 / 淘汰 |
| createTime | LocalDateTime | 创建时间 |
| updateTime | LocalDateTime | 更新时间 |

> 转换唯一出口 `AcgWorkConverter.toVO(work, maxMonthlySales, prevHeat)`。后两个参数是外部上下文：全库最高月销量（销量归一化）与上一次热度（算环比），由 `AcgMetricsService` 批量取，避免 N+1 查询。

### 3.8 `AcgAnalysisVO`（选品分析总览）

| 字段 | 类型 | 说明 |
|---|---|---|
| kpi | Object | 关键指标，见下 |
| ranking | Array | 排行条目，字段同 `AcgWorkVO` 的常用子集（id/name/coverImage/workType/heatScore/monthlySales/potentialScore/potentialLevel/trendRate），已按潜力分倒序，前端可本地重排 |
| quadrant | Array | 四象限散点：`{ id, name, heatScore, monthlySales, potentialLevel, quadrant, quadrantText }`，`quadrant` 取 `STAR` / `HEAT_ONLY` / `SALES_ONLY` / `LOW` |
| typeShares | Array | 类型分布：`{ workType, workTypeText, count, monthlySales, avgHeat }` |
| insights | String[] | 后端算好的中文结论（带货王、涨得最快、需警惕、S 级名单、类型机会） |
| formula | String | 潜力分口径说明，页面直接展示，保证算法对使用者透明 |

`kpi` 字段：

| 字段 | 类型 | 说明 |
|---|---|---|
| workCount | Integer | 作品总数（未删除） |
| selectableCount | Integer | 其中启用（可选）数量 |
| avgHeat | BigDecimal | 平均热度，1 位小数 |
| monthlySalesTotal | Integer | 近 30 天销量合计 |
| avgPotential | BigDecimal | 平均潜力分 |
| levelSCount / levelACount / levelBCount / levelCCount | Integer | 各潜力等级数量 |
| topTypeText | String | 作品数最多的类型文案 |
| topTypeCount | Integer | 该类型作品数 |

### 3.9 `ManufacturerVO`（厂商）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 厂商 ID（其他表存这个） |
| name | String | 公司 / 厂牌名称，未删除记录内唯一 |
| logo | String | 公司厂牌 Logo URL，可空 |
| foundedDate | String(yyyy-MM-dd) | 创立时间，可空 |
| country | String | 国家 / 地区，如 日本、中国香港、美国 |
| remark | String | 备注 |
| status | Integer | 1 启用 / 0 停用 |
| statusText | String | 启用 / 停用 |
| createTime / updateTime | String | 创建 / 更新时间 |

### 3.10 `SupplierVO`（供应商）

**敏感字段已按当前登录用户处理过**（规则见 §1.7）：主管级及以上与该记录责任人本人拿到明文，其余人拿到打码值并且 `masked = true`。前端直接用，不要再遮一次。

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 供应商 ID（入库单等业务表存这个） |
| name | String | 名称：企业全称 / 个体户或店名 / 平台店铺名，未删除记录内唯一；**无权限时打码，如「深圳**********」** |
| type | String | 渠道类型：`C` 企业合作 / `I` 个人商户 / `P` 电商平台 / `S` 线下门店（见 §13.23） |
| typeText | String | 渠道类型文案 |
| platform | String | 电商平台编码，仅 `type=P` 有值（见 §13.24） |
| platformText | String | 电商平台文案，如「拼多多」 |
| shopName | String | 平台店铺名，仅 `type=P`，**不打码** |
| purchasePlace | String | 购买地点 / 商场 / 展会，`type=P` 或 `S` 时有值，**不打码** |
| channelText | String | 渠道摘要：平台「拼多多 · 星辰模玩店」/ 门店「上海 · 南京东路」/ 企业与个人为 `null` |
| buyerId | Long | 责任人 `sys_user.id`（实际经手买货的人） |
| buyerName | String | 责任人姓名**快照**，**不打码**（内部员工，不是外部个人信息） |
| contactName | String | 对方联系人，**无权限时保姓打码**，如「陈**」 |
| contactPhone | String | 联系电话，**无权限时保前 3 后 4**，如「138****5678」 |
| province / city / district | String | 省 / 市 / 区县，**不打码** —— 脱敏后的地址就精确到这一级 |
| address | String | 详细门牌，**无权限时为 `****`** |
| fullAddress | String | 拼接结果：有权限「广东省深圳市南山区科技园南路 18 号」；无权限「广东省深圳市南山区 ****」 |
| taxNo | String | 纳税人识别号，**无权限时为 `****`** |
| remark | String | 备注，不打码 |
| status | Integer | 1 启用 / 0 停用 |
| statusText | String | 启用 / 停用 |
| masked | Boolean | **本次返回的数据是否被打码**；`true` 时前端不应把 `address` / `taxNo` 回写保存 |
| canEdit | Boolean | 当前用户能否编辑这条（= 能否看明文） |
| canDelete | Boolean | 当前用户能否删除这条（= 能否看明文） |
| createTime / updateTime | String | 创建 / 更新时间 |

`SupplierOptionVO`（下拉，同样脱敏）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 供应商 ID |
| name | String | 名称；无权限时打码 |
| type | String | 渠道类型编码 |
| typeText | String | 渠道类型文案 |
| masked | Boolean | 是否被打码，前端可据此加「（已脱敏）」后缀 |

`SupplierSummaryVO`（统计卡）

| 字段 | 类型 | 说明 |
|---|---|---|
| total | Long | 渠道总数（未删除，**含停用**） |
| enabled | Long | 启用数量 |
| companyCount | Long | 企业合作数量 |
| individualCount | Long | 个人商户数量 |
| platformCount | Long | 电商平台数量 |
| storeCount | Long | 线下门店数量 |

---

### 3.11 `PriceChangeVO`（物流价格变更单）

单头。`canApprove` / `canCancel` 由后端算好，前端照着渲染按钮 —— 避免「按钮能点但接口 403」，也保证「谁能审」只有一份实现。

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 变更单 ID |
| changeNo | String | 单号，如 `LPC202611130001` |
| changeType | String | 变更类型，见 §13.25 |
| changeTypeText | String | 类型文案，如「单条修改」 |
| title | String | 摘要，如「顺丰速运 · 上海市 浦东新区 → 广东省」 |
| supplierCode | String | 供应商编码（取第一条明细） |
| supplierName | String | 供应商名称 |
| originLabel | String | 出发地文案 |
| itemCount | Integer | 明细条数 |
| reason | String | 提交说明 / 变更原因 |
| status | String | 单据状态，见 §13.18 |
| statusText | String | 状态文案 |
| requiredLevel | Integer | 需要的审批层级：`2` 物流主管 / `3` 管理级 |
| requiredLevelText | String | 层级文案：「物流主管审批」/「总经理审批」 |
| applyUserId | Long | 申请人 id |
| applyUserName | String | 申请人姓名 |
| applyRole | String | 申请人角色编码 |
| applyRoleLabel | String | 申请人角色文案，如「物流专员」 |
| applyTime | LocalDateTime | 提交时间 |
| approveUserId | Long | 审批人 id，未审批为 `null` |
| approveUserName | String | 审批人姓名 |
| approveTime | LocalDateTime | 审批时间 |
| approveRemark | String | 审批意见 / 驳回原因 |
| canApprove | Boolean | 当前用户能否审批这张单（待审批 + 不是自己提的 + 层级够） |
| canCancel | Boolean | 当前用户能否撤销（自己提的 + 待审批） |
| items | `PriceChangeItemVO[]` | 明细，**仅详情接口返回**，列表为 `null` |
| createTime | LocalDateTime | 创建时间 |
| updateTime | LocalDateTime | 更新时间 |

### 3.12 `PriceChangeItemVO`（变更明细：改前 / 改后）

`changes` 是后端拼好的中文差异行，如 `["首重价 12.00 元 → 15.00 元", "时效 2 天 → 3 天"]`。放后端算是因为五种动作该显示哪几行各不相同，散在页面里很容易和实际落库结果对不上。

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 明细 ID |
| priceId | Long | 目标价格 id；`CREATE` 通过后会回写新生成的 id |
| action | String | 明细动作，见 §13.26 |
| actionText | String | 动作文案，如「修改」 |
| sceneText | String | 更贴合场景的文案，如「删价」「停用」「启用」 |
| supplierCode | String | 供应商编码 |
| supplierName | String | 供应商名称 |
| originLabel | String | 出发地文案 |
| destProvince | String | 目的地-省 |
| destCity | String | 目的地-市 |
| destLabel | String | 目的地文案 |
| zoneLabel | String | 所属运费区域 |
| firstWeight | BigDecimal | 变更后-首重重量（kg） |
| firstPrice | BigDecimal | 变更后-首重价格（元） |
| additionalWeight | BigDecimal | 变更后-续重单位（kg） |
| additionalPrice | BigDecimal | 变更后-续重单价（元） |
| estimatedDays | Integer | 变更后-预计时效（天） |
| status | Integer | 变更后-状态 |
| statusText | String | 变更后-状态文案 |
| priceLabel | String | 变更后-计价说明 |
| remark | String | 变更后-备注 |
| beforeFirstWeight | BigDecimal | 变更前-首重重量 |
| beforeFirstPrice | BigDecimal | 变更前-首重价格 |
| beforeAdditionalWeight | BigDecimal | 变更前-续重单位 |
| beforeAdditionalPrice | BigDecimal | 变更前-续重单价 |
| beforeEstimatedDays | Integer | 变更前-预计时效 |
| beforeStatus | Integer | 变更前-状态，驳回 / 撤销时按它还原 |
| beforeStatusText | String | 变更前-状态文案 |
| beforePriceLabel | String | 变更前-计价说明 |
| beforeRemark | String | 变更前-备注 |
| changes | `String[]` | 差异行，人话描述改了什么 |

> `CREATE` 动作的 `before*` 字段全为 `null` —— 本来就没有「改前」。

## 4. 系统接口

### SYS-01 健康检查

`GET /api/system/health` · 免登录 · `SystemController#health`

确认服务已启动，不访问数据库。用于部署探活。

**入参**：无

**出参 `Result<Map>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| status | String | 固定 `UP` |
| env | String | 运行环境标识：`dev` 开发 / `test` 测试 / `prod` 生产（取自 `application.yml` 的 `app.env`，由部署脚本的 `APP_ENV` 注入）；前端顶栏「运行环境」面板据此显示环境名 |
| app | String | 应用名 `figure-erp-server` |
| version | String | 应用版本（取自 `pom.xml`） |
| javaVersion | String | 运行时 JVM 版本 |
| serverTime | String | 服务器时间，格式 `yyyy-MM-dd HH:mm:ss`（此字段是手工格式化的字符串，与其他时间字段不同） |

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "status": "UP",
    "env": "dev",
    "app": "figure-erp-server",
    "version": "0.0.1-SNAPSHOT",
    "javaVersion": "24.0.1",
    "serverTime": "2026-11-01 20:03:11"
  }
}
```

**错误码**：无（异常时 `500`）

### SYS-02 数据库连通检查

`GET /api/system/db` · 免登录 · `SystemController#db`

真实取一次连接，返回数据库版本、当前库名、表数量与连接池情况。

**入参**：无

**出参 `Result<Map>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| connected | boolean | 是否连通 |
| latencyMs | long | 取连接耗时（毫秒） |
| product | String | 数据库产品名，如 `MySQL` |
| productVersion | String | 数据库版本 |
| driverVersion | String | JDBC 驱动版本 |
| database | String | 当前库名，应为 `figure_erp` |
| tableCount | int | 当前库中的表数量 |
| pool | Object | 连接池状态，见下表 |
| error | String | **仅在连通失败时出现**，形如 `SQLException: ...` |

`pool` 字段：

| 字段 | 类型 | 说明 |
|---|---|---|
| active | int | 活跃连接数（-1 表示取不到） |
| idle | int | 空闲连接数 |
| total | int | 当前总连接数 |
| maxPoolSize | int | 池上限 |

> 连接失败**不抛异常**，返回 `code = 200` + `connected = false` + `error`，方便前端直接展示排障信息。

**错误码**：无

### SYS-03 系统字典

`GET /api/system/dicts` · 登录用户 · `SystemController#dicts`

供前端下拉框使用的固定枚举，无需入参。

**入参**：无

**出参 `Result<Map>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| roles | `{code,label,group,level}[]` | 角色（12 个，顺序固定）；`group` 为板块、`level` 为权限层级（3 管理级 / 2 主管级 / 1 执行级），见 §13.1 |
| statuses | `{code,label}[]` | 账号状态：1 启用 / 0 停用 |

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "roles": [
      { "code": "ADMIN", "label": "管理员", "group": "系统", "level": 3 },
      { "code": "GM", "label": "总经理", "group": "管理层", "level": 3 },
      { "code": "FINANCE_MANAGER", "label": "财务主管", "group": "财务", "level": 2 },
      { "code": "FINANCE_STAFF", "label": "财务专员", "group": "财务", "level": 1 }
    ],
    "statuses": [
      { "code": 1, "label": "启用" },
      { "code": 0, "label": "停用" }
    ]
  }
}
```

**错误码**：`401`

---

## 5. 认证接口

### AUTH-01 登录

`POST /api/auth/login` · 免登录 · `AuthController#login`

**入参（JSON Body，`LoginRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| username | String | 是 | 非空，≤50 字符 | 登录账号 |
| password | String | 是 | 6~64 字符 | 登录密码 |

**出参 `Result<LoginVO>`**：结构见 §3.2，其中 `user` 为 §3.1。

```json
{
  "code": 200,
  "message": "登录成功",
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9...",
    "tokenType": "Bearer",
    "expiresIn": 28800,
    "user": {
      "id": 1,
      "username": "admin",
      "realName": "系统管理员",
      "role": "ADMIN",
      "roleLabel": "管理员",
      "status": 1,
      "intro": "",
      "remark": "",
      "lastLoginTime": "2026-11-01T19:58:02",
      "createTime": "2026-10-28T09:12:44"
    }
  }
}
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 1003 | 请输入登录账号 / 请输入密码 / 密码长度需在 6-64 个字符之间 | 入参校验不通过 |
| 401 | 账号或密码不正确 | 账号不存在或密码错误（两种情况文案相同，防止被试探账号） |
| 403 | 该账号已被停用，请联系管理员 | 账号 `status = 0` |

### AUTH-02 当前登录用户

`GET /api/auth/me` · 登录用户 · `AuthController#me`

用于刷新页面后恢复登录态。每次实时读库，角色与状态变更立即反映。

**入参**：无（用户身份取自令牌）

**出参 `Result<UserVO>`**：结构见 §3.1

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 请先登录 / 登录已过期，请重新登录 / 登录凭证无效，请重新登录 | 令牌缺失或无效 |
| 401 | 账号不存在或已被删除 | 令牌有效但账号已被删除 |

### AUTH-03 退出登录

`POST /api/auth/logout` · 登录用户 · `AuthController#logout`

JWT 无状态，服务端不维护会话，**前端删除本地令牌即可**；此接口仅用于记录操作日志，不做服务端失效处理（令牌在过期前仍可使用）。

**入参**：无

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "已退出登录" }
```

**错误码**：`401`

---

## 6. 员工管理接口（账号 / 考勤 / 请假 / 加班）

### USER-01 分页查询员工

`GET /api/system/users` · 主管级及以上 + 人事岗 · `UserController#page`

**入参（Query，`UserQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码，从 1 开始 |
| size | long | 否 | 10 | 1~200 | 每页条数 |
| keyword | String | 否 | — | — | 关键字，模糊匹配**登录账号或姓名** |
| role | String | 否 | — | 见 §13.1 | 角色精确匹配 |
| status | Integer | 否 | — | 0/1 | 状态精确匹配 |

排序：`id` 升序。空字符串参数按「不筛选」处理。

**出参 `Result<PageResult<UserVO>>`**

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "records": [
      {
        "id": 1,
        "username": "admin",
        "realName": "系统管理员",
        "role": "ADMIN",
        "roleLabel": "管理员",
        "status": 1,
        "createTime": "2026-10-28T09:12:44"
      }
    ],
    "total": 3,
    "page": 1,
    "size": 10,
    "pages": 1
  }
}
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 没有查看员工列表的权限 | 当前角色为 STAFF |
| 1003 | 页码不能小于 1 / 每页条数不能超过 200 等 | 入参校验不通过 |
| 401 | 见 §1.1 | 未登录 |

### USER-02 员工详情

`GET /api/system/users/{id}` · 主管级及以上 + 人事岗 · `UserController#detail`

**入参（Path）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| id | Long | 是 | 员工 ID |

**出参 `Result<UserVO>`**：结构见 §3.1

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 没有查看员工列表的权限 | STAFF 访问 |
| 1001 | 员工不存在或已被删除 | id 不存在或已逻辑删除 |
| 400 | 参数格式不正确：id | id 非数字 |

### USER-03 新增员工

`POST /api/system/users` · 管理级（ADMIN / GM） · `UserController#create`

**入参（JSON Body，`UserSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| username | String | **是**（仅新增） | `^[a-zA-Z0-9_]{3,20}$` | 登录账号，全局唯一；已删除账号仍占用唯一索引 |
| realName | String | 是 | ≤50 字符 | 员工姓名 |
| password | String | **是**（仅新增） | 6~64 字符 | 初始密码，入库前 BCrypt 加密 |
| role | String | 是 | 见 §13.1，**必填** | 角色编码，后端按枚举校验，空值/非法值返回 `1003` |
| status | Integer | 是 | 0/1 | 账号状态 |
| intro | String | 否 | ≤500 字符 | 员工介绍，传 null 存为空串 |
| remark | String | 否 | ≤500 字符 | 备注，传 null 存为空串 |

> `username` 上的 `@Pattern` 在字段为 `null` 时**不生效**，所以「新增必填」由 Service 层兜底判断，缺失返回 `1000 请输入登录账号`。

**出参 `Result<Long>`**：新增员工的 id

```json
{ "code": 200, "message": "新增成功", "data": 12 }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有管理员或总经理可以管理员工账号 | 非管理级 |
| 1003 | 账号只能由字母、数字、下划线组成，长度 3-20 位 等 | 格式校验不通过 |
| 1000 | 请输入登录账号 | username 为空 |
| 1000 | 初始密码至少 6 位 | password 为空或过短 |
| 1000 | 角色不合法：{role} | role 不在枚举内 |
| 1002 | 账号已存在：{username} | 库中已有同账号 |
| 1002 | 账号已被占用（可能属于已删除的员工）：{username} | 违反唯一索引（逻辑删除记录占位） |

### USER-04 编辑员工

`PUT /api/system/users/{id}` · 管理级（ADMIN / GM）或人事主管 · `UserController#update`

**入参**

- Path：`id`（Long，必填）
- Body：同 `UserSaveRequest`（§USER-03），但 **`username` 与 `password` 会被忽略**，密码请用 `USER-06`
- 隐私字段：`gender` / `birthDate` / `idCard` / `nativePlace` / `householdAddress` 均继承 `UserSaveRequest`，管理级传明文即可；
  人事主管看不到原身份证号，回传的掩码串会被忽略 —— 填 `idCardNew` 才覆盖，留空保持原号
- **人事专员调用此接口返回 403**，必须走 `UPC-04` 提交变更单

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "保存成功" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有管理员、总经理或人事主管可以直接编辑员工 | 人事专员或其他角色 |
| 1001 | 员工不存在或已被删除 | id 无效 |
| 1000 | 角色不合法：{role} | role 非法 |
| 1003 | 身份证号校验位不正确 | idCard / idCardNew 校验位错误 |
| 1000 | 不能修改自己的角色，请让其他管理员操作 | 改自己的 role 且目标不是 ADMIN |
| 1000 | 不能停用自己的账号 | 把自己 status 改为 0 |
| 1000 | 系统至少需要保留一个启用状态的管理员 | 把最后一个启用管理员降级或停用 |

### USER-05 删除员工

`DELETE /api/system/users/{id}` · 管理级（ADMIN / GM） · `UserController#delete`

逻辑删除，数据仍在库中（`deleted = 1`）。

**入参（Path）**：`id`（Long，必填）

**出参**：`code = 200`，`data` 省略

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有管理员或总经理可以管理员工账号 | 非管理级 |
| 1001 | 员工不存在或已被删除 | id 无效 |
| 1000 | 不能删除自己的账号 | 删除自己 |
| 1000 | 系统至少需要保留一个管理员 | 删除最后一个管理员 |

### USER-06 重置密码

`PUT /api/system/users/{id}/password` · 管理级（ADMIN / GM） · `UserController#resetPassword`

管理员操作，不需要原密码。

**入参**

- Path：`id`（Long，必填）
- Body（`PasswordResetRequest`）：

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| newPassword | String | 是 | 6~64 字符 | 新密码（明文传输，服务端 BCrypt 存储） |

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "密码已重置" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有管理员或总经理可以管理员工账号 | 非管理级 |
| 1003 | 请输入新密码 / 密码长度需在 6-64 个字符之间 | 入参校验 |
| 1001 | 员工不存在或已被删除 | id 无效 |
| 1000 | 新密码至少 6 位 | Service 层兜底校验 |

### USER-07 启用 / 停用员工

`PUT /api/system/users/{id}/status` · 管理级（ADMIN / GM） · `UserController#updateStatus`

列表页快捷开关。停用后该账号无法登录（`AUTH-01` 返回 `403`），已签发的令牌在 `AUTH-02` 等接口仍可用，但业务权限按新状态实时判定。

**入参**

| 位置 | 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|---|
| Path | id | Long | 是 | 员工 ID |
| Query | status | Integer | 是 | `1` 启用 / `0` 停用 |

示例：`PUT /api/system/users/3/status?status=0`

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "状态已更新" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有管理员或总经理可以管理员工账号 | 非管理级 |
| 400 | 缺少必要参数：status | 未传 status |
| 1001 | 员工不存在或已被删除 | id 无效 |
| 1000 | 状态值只能是 0 或 1 | status 非 0/1 |
| 1000 | 不能停用自己的账号 | 停用自己 |
| 1000 | 系统至少需要保留一个启用状态的管理员 | 停用最后一个启用管理员 |

### ATT-01 分页查询考勤

`GET /api/attendance/page` · 登录用户（数据范围见下） · `AttendanceController#page`

**入参（Query，`AttendanceQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| keyword | String | 否 | — | — | 模糊匹配**员工姓名或登录账号** |
| userId | Long | 否 | — | — | 按员工精确筛选（仅主管 / 人事生效） |
| checkInStatus | String | 否 | — | N/L | 上班状态 |
| checkOutStatus | String | 否 | — | N/E/M/X | 下班状态 |
| startDate | LocalDate | 否 | — | `YYYY-MM-DD` | 考勤日期起（含当天） |
| endDate | LocalDate | 否 | — | `YYYY-MM-DD` | 考勤日期止（含当天） |

排序：`attend_date` 倒序，同一天按 `id` 倒序（翻页顺序稳定）。

**出参 `Result<PageResult<AttendanceVO>>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| userId / userName | Long / String | 员工 ID 与姓名快照 |
| role / roleLabel | String | 角色编码与文案 |
| attendDate | LocalDate | 考勤日期 |
| checkInTime / checkOutTime | LocalDateTime | 上班 / 下班时间，销售岗下班为空 |
| checkInStatus / checkInStatusText | String | 上班状态：`N` 正常 / `L` 迟到 |
| checkOutStatus / checkOutStatusText | String | 下班状态：`N` 正常 / `E` 早退 / `M` 未打卡 / `X` 免打卡 |
| workMinutes | Integer | 当日工时（分钟），未打下班卡时为 null |
| workHours | BigDecimal | 工时小时数，保留 1 位小数，供前端直接展示 |
| exemptCheckOut | Boolean | 是否销售岗免下班卡 |
| remark | String | 备注 |
| createTime | LocalDateTime | 创建时间 |

**数据范围**

- 执行级账号（`UserRole.level = 1`）**只能看自己的考勤**，传 `userId` 也不生效；
- 主管级及以上、人事岗（`HR_MANAGER` / `HR_STAFF`）可以看全部员工的考勤并按人筛选。
- 放行人事岗是因为人事专员虽为执行级，但考勤本来就归人事管；只放宽「看」与「录」，不放宽审批类操作。

### ATT-02 考勤详情

`GET /api/attendance/{id}` · 登录用户（同上数据范围） · `AttendanceController#detail`

出参 `Result<AttendanceVO>`。执行级账号查别人的记录返回 `403`。

### ATT-03 考勤统计

`GET /api/attendance/summary` · 登录用户 · `AttendanceController#summary`

出参 `Result<AttendanceSummaryVO>`，口径为**本月**（考勤日期落在当前自然月），数据范围与列表一致：

| 字段 | 类型 | 说明 |
|---|---|---|
| monthRecords | Long | 本月考勤记录数（人 × 天） |
| lateCount | Long | 本月迟到次数 |
| earlyCount | Long | 本月早退次数 |
| missingCount | Long | 本月未打下班卡次数 |
| staffCount | Long | 本月有考勤记录的员工数 |

### ATT-04 考勤字典

`GET /api/attendance/dicts` · 登录用户 · `AttendanceController#dicts`

出参 `Result<Map>`：`checkInStatuses`（2 项）、`checkOutStatuses`（4 项），每项为 `{ code, label }`。

### ATT-05 新增考勤

`POST /api/attendance` · 登录用户（代录需主管 / 人事） · `AttendanceController#create`

**入参（Body，`AttendanceSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| userId | Long | 否 | — | 员工 ID，留空表示当前登录用户 |
| attendDate | LocalDate | 是 | ≤ 今天 | 考勤日期 |
| checkInTime | LocalDateTime | 是 | 日期必须等于 attendDate | 上班时间 |
| checkOutTime | LocalDateTime | 否 | 日期等于 attendDate 且晚于上班 | 下班时间，销售岗忽略 |
| remark | String | 否 | ≤255 | 备注 |

出参 `Result<Long>`（新记录 id）。

**考勤规则（ATT-05 / ATT-06 共用）**

- **一人一天一条**：同一员工同一天已有未删除记录时返回 `1002`，请直接编辑那一条；
- **迟到**：上班时间晚于 `09:00`（见 `AttendanceRule.WORK_START`）；
- **早退**：下班时间早于 `18:00`（见 `AttendanceRule.WORK_END`）；没填下班时间记「未打卡 `M`」；
- **销售岗**（`SALES_MANAGER` / `SALES_STAFF`）：只录上班卡，`checkOutTime` 一律清空、状态记为「免打卡 `X`」，**前端传了也会被忽略**；
- **状态与工时全部后端计算**，`AttendanceRule` 是唯一实现，前端传的状态字段不生效；工时 = 下班 − 上班（分钟），未打卡为 null；
- **考勤日期不能晚于今天**，上班 / 下班时间的日期部分必须与考勤日期一致。

### ATT-06 编辑考勤

`PUT /api/attendance/{id}` · 本人或主管 / 人事 · `AttendanceController#update`

入参同上。规则：

- **不能更换员工**（`userId` 与原记录不一致返回 `1003`），需要换人请删除后重新录入；
- 改日期时要重新校验「一人一天一条」（排除自己）；
- 把 `checkOutTime` 传 `null` 会**真正清空**下班时间（实体字段标了 `FieldStrategy.ALWAYS` + `LambdaUpdateWrapper` 逐列 set），下班状态随之变为「未打卡」。

### ATT-07 删除考勤

`DELETE /api/attendance/{id}` · 本人或主管 / 人事 · `AttendanceController#delete`

逻辑删除。删除后详情返回 `1001`。

**错误码汇总**

| code | message | 场景 |
|---|---|---|
| 403 | 只能查看自己的考勤记录 | 执行级查他人详情 |
| 403 | 只能录入自己的考勤，代录请联系主管或人事 | 执行级传他人 userId |
| 403 | 只能修改自己的考勤记录 | 执行级改他人记录 |
| 1001 | 考勤记录不存在或已被删除 | id 无效 |
| 1002 | {姓名} 在 {日期} 已有考勤记录，请直接编辑 | 一人一天重复录入 |
| 1003 | 考勤日期不能晚于今天 | attendDate 是未来 |
| 1003 | 上班时间的日期必须与考勤日期一致 | 时间与日期不匹配 |
| 1003 | 下班时间的日期必须与考勤日期一致 | 同上 |
| 1003 | 下班时间必须晚于上班时间 | 时间倒挂 |
| 1003 | 编辑时不能更换员工，请删除后重新录入 | 编辑改 userId |

### LV-01 分页查询请假单

`GET /api/leave/page` · 登录用户（数据范围见下） · `LeaveController#page`

**入参（Query，`LeaveQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page / size | long | 否 | 1 / 10 | size 1~500 | 分页 |
| keyword | String | 否 | — | — | 模糊匹配**单号 / 申请人姓名 / 请假事由** |
| userId | Long | 否 | — | — | 按申请人筛选（**仅管理级生效**，其他角色传了也被忽略） |
| leaveType | String | 否 | — | A~G | 请假类型 |
| status | String | 否 | — | P/A/R/C | 单据状态 |
| startDate / endDate | LocalDate | 否 | — | `YYYY-MM-DD` | 按**请假开始时间**过滤，含当天 |

排序：`create_time` 倒序，同时间按 `id` 倒序。

**出参 `Result<PageResult<LeaveVO>>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| id / applyNo | Long / String | 主键与单号（`LV` + `yyyyMMdd` + 4 位序号） |
| userId / userName | Long / String | 申请人 ID 与姓名快照 |
| role / roleLabel | String | 申请人角色编码与文案 |
| leaveType / leaveTypeText | String | 请假类型与文案，见 §13.17 |
| startTime / endTime | LocalDateTime | 请假起止时间 |
| durationDays | BigDecimal | 请假天数（后端计算） |
| reason | String | 请假事由 |
| status / statusText | String | 状态与文案，见 §13.19 |
| approverName | String | 审批人姓名，未审批为空 |
| approveTime | LocalDateTime | 审批时间 |
| approveRemark | String | 审批意见 / 驳回原因 |
| canApprove | Boolean | 当前用户可否审批（待审批 + 命中审批链 + 非本人；管理员恒可） |
| canCancel | Boolean | 当前用户可否撤销（待审批 + 本人） |
| canEdit / canDelete | Boolean | 当前用户可否编辑 / 删除（待审批 + 本人或管理级） |
| createTime | LocalDateTime | 提交时间 |

> `can*` 四个开关由后端算好返回，前端只负责显示 / 隐藏按钮，避免两边权限判断不一致导致「按钮点了 403」。

**数据范围（v2.13 起）**

| 角色 | 可见范围 |
|---|---|
| 管理级（`ADMIN` / `GM`） | 全部员工的单 |
| 人事岗（`HR_MANAGER` / `HR_STAFF`） | 全部员工的单（用于考勤统计，审批仍按审批链） |
| 各部门主管 | 自己的单 + 本部门下属的单（按申请人角色推导） |
| 其他角色 | 仅自己提交的单 |

- 过滤在 SQL 层完成：主管用 `(user_id = 我) OR (role IN 本部门下属角色)`，不是查到全部再内存筛；
- 列表 / 详情 / 统计三处共用同一套范围判断（`scope` 与 `canView`），不会出现「列表看不到但统计算进去」或「列表能看、点进去 403」的错位；
- 下属按单据里的 `role` 快照匹配，员工调岗后历史单仍留在原主管名下；
- 系统暂无部门 / 汇报关系字段，「本部门」由角色映射推导（见 §1.6 注），跨部门汇报需要先补 `sys_user` 的部门字段。

**审批链（v2.13 起，LV / OT 共用）**

| 申请人 | 审批人 |
|---|---|
| 各部门专员（`*_STAFF` / `STAFF`） | **本部门主管**，通过即完成 |
| 各部门主管（`*_MANAGER` / `MANAGER`） | **总经理** |
| 总经理 `GM` | **管理员**（或其他管理级） |
| 管理员 `ADMIN` | 另一名管理级；系统内没有其他管理级时可提交，自动通过 |

- 管理员是**超级审批人**，可以审批任意部门、任意层级的单；
- 任何角色都**不能审批自己提交的单**；
- 找不到对应主管时由管理员兜底，单据不会卡死。

### LV-02 请假单详情

`GET /api/leave/{id}` · 登录用户（同上数据范围） · `LeaveController#detail`

出参 `Result<LeaveVO>`，带 `can*` 按钮权限标记。

### LV-03 请假统计

`GET /api/leave/summary` · 登录用户 · `LeaveController#summary`

| 字段 | 类型 | 说明 |
|---|---|---|
| pendingCount | Long | 待审批单数（**可见范围内全量**，不受月份限制） |
| monthApprovedCount | Long | 本月已通过的单数 |
| monthDays | BigDecimal | 本月已通过的天数合计 |
| monthStaffCount | Long | 本月请假涉及的人数（个人视角下最多为 1） |

> 统计口径与 LV-01 完全一致：管理级统计全公司，其他角色只统计自己。前端对非管理级隐藏「涉及员工」卡片。

### LV-04 请假字典

`GET /api/leave/dicts` · 登录用户 · `LeaveController#dicts`

出参 `Result<Map>`：`leaveTypes`（7 项）、`statuses`（4 项）。

### LV-05 提交请假申请

`POST /api/leave` · 登录用户（**代提需管理级**） · `LeaveController#create`

**入参（Body，`LeaveSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| userId | Long | 否 | — | 申请人，留空表示当前登录用户 |
| leaveType | String | 是 | `A`~`G` | 请假类型 |
| startTime | LocalDateTime | 是 | — | 开始时间 |
| endTime | LocalDateTime | 是 | 晚于开始，时长 ≥1 小时 | 结束时间 |
| reason | String | 是 | ≤500 | 请假事由 |

出参 `Result<Long>`。单号自动生成，状态固定为 `P`（待审批）。

**请假天数计算（`LeaveService.calcDays`）**

- **跨自然日**：含首尾的天数（如 11-10 09:00 → 11-12 18:00 = 3 天）；
- **同一天**：时长 > 4 小时记 1 天，否则记 0.5 天；
- 按自然日而非「时长 ÷ 8」，跨周末 / 节假日暂不折算工作日，规则简单可解释。

### LV-06 编辑请假申请

`PUT /api/leave/{id}` · 本人或管理级，且**仅待审批** · `LeaveController#update`

入参同 LV-05。规则：

- 只有 `P` 状态可改，终态返回 `1000`；
- 不能更换申请人（返回 `1003`）；
- 单号、状态、审批人不受编辑影响，天数按新起止时间重算。

### LV-07 撤销请假申请

`PUT /api/leave/{id}/cancel` · **仅本人** · `LeaveController#cancel`

`P` → `C`（已撤销）。非本人返回 `403`；非待审批返回 `1000`；并发下状态已被改动时返回 `1000`「单据状态已变更」。

### LV-08 审批请假申请

`PUT /api/leave/{id}/approve` · **按申请人层级** · `LeaveController#approve`

**入参（Body，`ApproveRequest`，请假 / 加班共用）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| result | String | 是 | `A` 通过 / `R` 驳回 | 审批结果 |
| remark | String | 否 | ≤255 | 审批意见；**驳回时必填** |

规则：

- 审批人按申请人角色推导：专员 → 本部门主管、主管 → 总经理、总经理 → 管理员；**管理员可审批所有单**；
- 不在审批链上的角色调用返回 `403`「这张请假单应由「销售主管」审批，当前角色无权处理」；
- **不能审批自己提交的单**，返回 `403`「不能审批自己提交的请假申请，请交给对应主管或上级」；
- 驳回未填 `remark` 返回 `1003`；
- 审批写入 `status` / `approver_id` / `approver_name` / `approve_time` / `approve_remark`；
- `update` 条件带 `status = P` 并校验影响行数，两人同时审批时后提交的一方返回 `1000`「单据已被处理」。

### LV-09 删除请假申请

`DELETE /api/leave/{id}` · 本人或管理级，且仅待审批 · `LeaveController#delete`

逻辑删除。终态单据不可删除（`1000`）。

**状态流转（LV / OT 共用）**

```
P 待审批 ──审批通过──> A 已通过（终态）
   │      └─审批驳回──> R 已驳回（终态）
   └─本人撤销──────────> C 已撤销（终态）
```

- 只有 `P` 能编辑 / 删除 / 撤销 / 审批；
- `A` / `R` / `C` 都是终态，需要重新走一张新单。

### OT-01 分页查询加班单

`GET /api/overtime/page` · 登录用户（数据范围同 LV-01） · `OvertimeController#page`

入参 `OvertimeQuery`：`page` / `size` / `keyword`（单号 / 姓名 / 事由）/ `userId` / `overtimeType`（`W`/`O`/`H`）/ `status` / `startDate` / `endDate`。

出参 `Result<PageResult<OvertimeVO>>`，字段与 `LeaveVO` 同构，`leaveType` / `durationDays` 换成 `overtimeType` / `overtimeTypeText` / `durationHours`。

### OT-02 加班单详情

`GET /api/overtime/{id}` · 登录用户 · `OvertimeController#detail`

### OT-03 加班统计

`GET /api/overtime/summary` · 登录用户 · `OvertimeController#summary`

| 字段 | 类型 | 说明 |
|---|---|---|
| pendingCount | Long | 待审批单数（全量） |
| monthApprovedCount | Long | 本月已通过的单数 |
| monthHours | BigDecimal | 本月已通过的加班时长合计（小时） |
| monthStaffCount | Long | 本月加班涉及的人数 |

### OT-04 加班字典

`GET /api/overtime/dicts` · 登录用户 · `OvertimeController#dicts`

出参 `Result<Map>`：`overtimeTypes`（3 项）、`statuses`（4 项）。

### OT-05 提交加班申请

`POST /api/overtime` · 登录用户（**仅本人，不支持代提**） · `OvertimeController#create`

**入参（Body，`OvertimeSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| userId | Long | 否 | 等于当前登录人 | 申请人，留空即当前登录用户；传他人 ID 返回 `403` |
| overtimeType | String | 是 | `W` / `O` / `H` | 加班类型 |
| startTime | LocalDateTime | 是 | — | 开始时间 |
| endTime | LocalDateTime | 是 | 晚于开始 | 结束时间 |
| reason | String | 是 | ≤500 | 加班事由 |

**加班时长规则**

- 时长 = `endTime − startTime`，按小时保留 1 位小数（30 分钟 → 0.5）；
- **允许跨天**（22:00 → 次日 02:00 = 4.0 小时）；
- 单次最少 30 分钟、最多 24 小时，超出返回 `1003`。

### OT-06 编辑加班申请

`PUT /api/overtime/{id}` · **仅本人**，且仅待审批 · `OvertimeController#update`

规则同 LV-06，时长按新起止时间重算。**主管 / 人事 / 管理级编辑他人单据返回 `403`**，不再有层级豁免；编辑时也不能更换申请人。

### OT-07 撤销加班申请

`PUT /api/overtime/{id}/cancel` · **仅本人** · `OvertimeController#cancel`

### OT-08 审批加班申请

`PUT /api/overtime/{id}/approve` · **按申请人层级（同 LV-08）** · `OvertimeController#approve`

入参同 `ApproveRequest`，规则同 LV-08（不可自审、驳回必填原因、并发保护）。

### OT-09 删除加班申请

`DELETE /api/overtime/{id}` · **仅本人**，且仅待审批 · `OvertimeController#delete`

---

### UPC-01 变更单字典

`GET /api/system/user-changes/dicts` · 登录用户 · `UserChangeController#dicts`

出参：`{ "statuses": { "P": "待审批", "A": "已通过", "R": "已驳回", "C": "已撤销" } }`

### UPC-02 分页查询变更单

`GET /api/system/user-changes` · 管理级 / 主管级 / 人事岗 · `UserChangeService#page`

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| page / size | Integer | 否 | 1 / 10 | 页码 / 每页条数（1~100） |
| status | String | 否 | — | P / A / R / C，见 §13.28 |
| keyword | String | 否 | — | 模糊匹配单号 / 被修改员工姓名 / 提交人姓名 |
| targetUserId | Long | 否 | — | 被修改员工 ID |
| applicantId | Long | 否 | — | 提交人 ID（人事专员调用时该条件被忽略） |
| onlyPendingForMe | Boolean | 否 | false | 只看待审批且不是自己提交的单 |

**权限**：管理级 / 主管级 / 人事主管看全部；**人事专员只能看自己提交的**（后端强制加 `applicantId`，前端传别的提交人无效）。
其他角色 403。排序：`applyTime` 倒序、`id` 倒序。

出参：`Result<PageResult<UserChangeVO>>`，结构见 §3.1.1。

### UPC-03 变更单详情

`GET /api/system/user-changes/{id}` · 管理级 / 主管级 / 人事岗 · `UserChangeService#detail`

入参：Path `id`。出参：`Result<UserChangeVO>`（`beforeData` / `afterData` 的 `idCard` 对人事岗掩码）。
人事专员查看他人提交的单返回 403。

### UPC-04 提交变更单

`POST /api/system/user-changes` · **仅人事专员** · `UserChangeService#submit`

**入参（JSON Body，`UserChangeSubmitRequest`）**：`userId`（被修改员工 ID，必填）+ `reason`（申请事由）
+ `UserSaveRequest` 的全部可编辑字段（`username` / `password` 不在范围内）。

**业务规则**

1. 提交时**员工档案不变**，只生成一张 `P` 待审批单；审批通过才写回（见 `UPC-05`）。
2. 同一员工同时只允许一张 `P` 单，重复提交返回 `1000`。
3. `idCard` 字段对人事岗是掩码串，**不会被写库**；要改号码必须填 `idCardNew`。
   留空时 `afterData.idCard` 取当前库里的原号。
4. 身份证号 15 位纯数字或 18 位（校验位可为 X，按 ISO 7064 校验），出生日期不能晚于今天。
5. 高危改动（改自己的角色 / 停用自己 / 降级最后一个启用管理员）在提交与审批时**各校验一次**。

**出参**：`Result<Long>`（新变更单 ID）。错误码：`403`、`1000`、`1001`、`1003`。

### UPC-05 审批变更单

`POST /api/system/user-changes/{id}/approve` · **仅人事主管** · `UserChangeService#approve`

入参：Path `id` + Body `ApproveRequest`（`result` = `A` 通过 / `R` 驳回，`remark` 审批意见）。

| result | 员工档案 | 单据状态 |
|---|---|---|
| `A` | 用 `afterData` 整份覆盖可编辑字段 | `A` 已通过 |
| `R` | **完全不动** | `R` 已驳回 |

审批时重新比对当前员工档案与 `beforeData`：不一致说明提交后又被改过，返回
`1000 员工档案在提交后已变更，请让申请人重新提交变更单`，避免覆盖新数据。
不可审批自己提交的单；非 `P` 状态不可重复审批。

### UPC-06 撤销变更单

`POST /api/system/user-changes/{id}/cancel` · **仅申请人本人** · `UserChangeService#cancel`

只接受 `P` 状态；撤销后员工档案不动，单据转 `C` 已撤销。他人撤销返回 403，终态单重复撤销返回 1000。

### 权限与可见性小结

| 数据 | 管理员 / 总经理 | 人事主管 | 人事专员 | 其他角色 |
|---|---|---|---|---|
| 员工列表 / 详情 | 看全部 | 看全部 | 看全部 | 403 |
| 性别 / 出生日期 / 籍贯 / 户籍地址 | 明文 | 明文 | 明文 | 不下发（null） |
| 身份证号 | **明文** | **掩码** | **掩码** | 不下发（null） |
| 直接编辑员工 | 是 | 是 | 否（403） | 否 |
| 变更单 | 看全部，不审批 | 看全部 + 审批 | 只看自己 + 提交 / 撤销 | 403 |

---

## 7. 物流管理接口

计价模型（全国快递通用）：

```
重量 ≤ 首重                       → 总价 = 首重价
重量 > 首重                       → 总价 = 首重价 + ceil((重量 - 首重) / 续重单位) × 续重单价
```

目的地按「省」配置，个别城市可单独设价；查询时**城市级价格优先于省级统一价**（给深圳单独设价，查广州则回落到广东省统一价）。

**写操作一律走变更单审批流**（见 §7.1）：本节只保留查询类接口 `LOG-01` / `LOG-02` / `LOG-08` / `LOG-09`，
价格的增删改查由 `LPC-01` ~ `LPC-07` 承担，没有「直接改价」的入口。

### LOG-01 分页查询物流价格

`GET /api/logistics/prices` · 登录用户 · `LogisticsPriceController#page`

**入参（Query，`LogisticsPriceQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| supplierCode | String | 否 | — | §13.3 枚举 | 供应商精确匹配 |
| originProvince | String | 否 | — | — | 出发地-省精确匹配 |
| originCity | String | 否 | — | — | 出发地-市精确匹配 |
| destProvince | String | 否 | — | — | 目的地-省精确匹配 |
| destCity | String | 否 | — | — | 目的地-市精确匹配（查省级统一价需显式传空以外的值，见下） |
| keyword | String | 否 | — | — | 模糊匹配目的地**省或市** |
| status | Integer | 否 | — | 0/1 | 状态精确匹配 |

排序：`supplierCode` 升序 → `destProvince` 升序 → `destCity` 升序。

> 想只看「省级统一价」时用 `destCity` 传空会变成「不筛选」，前端如需此筛选建议用 `keyword` 或在前端二次过滤；当前契约不提供「destCity IS NULL」的专用参数。

**出参 `Result<PageResult<LogisticsPriceVO>>`**：元素结构见 §3.3

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 页码不能小于 1 / 每页条数不能超过 500 | 入参校验 |

### LOG-02 价格详情

`GET /api/logistics/prices/{id}` · 登录用户 · `LogisticsPriceController#detail`

**入参（Path）**：`id`（Long，必填）

**出参 `Result<LogisticsPriceVO>`**：结构见 §3.3

**错误码**

| code | message | 场景 |
|---|---|---|
| 1001 | 价格记录不存在或已被删除 | id 无效 |
| 400 | 参数格式不正确：id | id 非数字 |

### 7.1 价格只能通过变更单改（审批流）

> **v2.9 破坏性变更**：原来的 5 个直改接口 `LOG-03` ~ `LOG-07` **已全部下线**。
> 新增 / 修改 / 删除 / 启停 / 批量设置全国价 五个动作统一走 `LPC-05`，
> 差别只在单头的 `changeType` 与明细里的 `action`。
> 只要还留着一个「直接改价」的口子，审批流就是摆设，所以这里一个都不留。

**审批流向**（提交时按申请人角色层级算好，落在单头 `requiredLevel` 上）

| 申请人角色 | 层级 | `requiredLevel` | 谁能审批 |
|---|---|---|---|
| 物流专员 `LOGISTICS_STAFF` | 1 | 2 | 物流主管、管理级 |
| 物流主管 `LOGISTICS_MANAGER` | 2 | 3 | 管理级 |
| 管理员 `ADMIN` / 总经理 `GM` | 3 | 3 | **另一名**管理级（管理员 ↔ 总经理 互相复核） |
| 其他角色 | — | — | 不能提交，`403` |

三条硬规则：

1. **一律不可自审** —— `applyUserId == 当前用户` 时 `canApprove` 恒为 `false`，接口直接 `403`。
2. **提交即下线** —— `LPC-05` 成功后，涉及到的旧价格 `status` 立刻置 `0`，
   `LOG-08` 报价当场报不出这一档；审批通过才写入新价，驳回或撤销按 `before_status` 还原。
   这是业务方明确要的口径：宁可短暂报不出价，也不能拿一个「正在改」的旧价去发货。
3. **同一条价格同时只能有一张待审单** —— 重复提交会被拦，避免两张单先后通过互相覆盖。

其他约束：

- 一张单只能针对**同一供应商 + 同一出发地**，跨供应商请分开提交；
- 提交前会预检「系统里有没有够层级的审批人」，没有就直接报错 ——
  不会出现「旧价已经下线，但单子永远停在待审批」这种卡死状态；
- 单号格式 `LPC + yyyyMMdd + 4 位序号`，同日从 `0001` 起；
- 变更单是审计流水，**不提供删除接口**，驳回与撤销靠状态位 `R` / `C` 表达。

### LPC-01 分页查询变更单

`GET /api/logistics/price-changes/page` · 物流岗 + 管理级 · `LogisticsPriceChangeController#page`

**入参（Query，`PriceChangeQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | Integer | 否 | 1 | ≥1 | 页码 |
| size | Integer | 否 | 10 | 1~100 | 每页条数 |
| keyword | String | 否 | — | — | 模糊匹配**单号或摘要** |
| status | String | 否 | — | P/A/R/C | 状态，见 §13.18 |
| changeType | String | 否 | — | S/U/D/T/B | 变更类型，见 §13.25 |
| supplierCode | String | 否 | — | §13.3 枚举 | 供应商精确匹配 |
| onlyMine | Boolean | 否 | — | — | 只看我提交的 |
| onlyPendingForMe | Boolean | 否 | — | — | 只看等我审批的（待审批 + 不是我提的 + 我层级够） |
| sortBy | String | 否 | `createDesc` | `createDesc` / `applyAsc` | 排序：提交时间倒序 / 正序 |

`onlyPendingForMe` 与 `canApprove` 用的是**同一套口径**：

| 我的角色 | 命中的单 |
|---|---|
| 管理级 | `status = P` 且 `requiredLevel ≤ 3` 且申请人不是我 |
| 物流主管 | `status = P` 且 `requiredLevel = 2` 且申请人不是我（`requiredLevel = 3` 的单他审不了，也就不该看见） |
| 物流专员 | 恒为空 —— 没有审批权 |

> `onlyMine` 与 `onlyPendingForMe` 同时传时取交集，结果必然是空（自己提的单不可能等自己审批）。

**出参 `Result<PageResult<PriceChangeVO>>`**：元素结构见 §3.11，列表不返回 `items`

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有物流岗与管理层可以维护物流价格 | 其他角色访问 |
| 1003 | 页码从 1 开始 / 每页最多 100 条 | 入参校验 |

### LPC-02 变更单统计

`GET /api/logistics/price-changes/summary` · 物流岗 + 管理级 · `LogisticsPriceChangeController#summary`

**入参**：无

**出参 `Result<PriceChangeSummaryVO>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| total | long | 变更单总数 |
| pendingTotal | long | 全公司待审批总数 |
| pendingForMe | long | 等我审批（口径同 `LPC-01` 的 `onlyPendingForMe`） |
| approvedThisMonth | long | 本月已通过（按 `approveTime` 落在当月） |
| rejectedThisMonth | long | 本月已驳回（同上） |

```json
{ "code": 200, "message": "操作成功",
  "data": { "total": 16, "pendingTotal": 0, "pendingForMe": 0, "approvedThisMonth": 10, "rejectedThisMonth": 4 } }
```

**错误码**：`403`

### LPC-03 变更字典

`GET /api/logistics/price-changes/dicts` · 物流岗 + 管理级 · `LogisticsPriceChangeController#dicts`

**入参**：无

**出参 `Result<Map>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| changeTypes | `{code: label}` | 5 种变更类型，见 §13.25 |
| statuses | `{code: label}` | 4 种单据状态，见 §13.18 |
| actions | `{code: label}` | 4 种明细动作，见 §13.26 |

**错误码**：`403`

### LPC-04 变更单详情

`GET /api/logistics/price-changes/{id}` · 物流岗 + 管理级 · `LogisticsPriceChangeController#detail`

**入参（Path）**：`id`（Long，必填）

**出参 `Result<PriceChangeVO>`**：单头见 §3.11，另带 `items`（结构见 §3.12，含改前 / 改后与差异行）

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有物流岗与管理层可以维护物流价格 | 其他角色访问 |
| 1001 | 变更单不存在或已被删除 | id 无效 |
| 400 | 参数格式不正确：id | id 非数字 |

### LPC-05 提交变更

`POST /api/logistics/price-changes` · 物流岗 + 管理级 · `LogisticsPriceChangeController#submit`

一次提交 = 一张变更单。提交成功后涉及的旧价格**立即停用**。

**入参（JSON Body，`PriceChangeSubmitRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| changeType | String | 是 | `^[SUDTB]$` | 变更类型，见 §13.25 |
| reason | String | 否 | ≤255 | 提交说明 / 变更原因，审批人据此判断合理性 |
| items | `Item[]` | 是 | 至少 1 条 | 变更明细 |

`Item` 结构：

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| action | String | 是 | `CREATE` / `UPDATE` / `DELETE` / `STATUS` | 这一条明细在做什么，见 §13.26 |
| priceId | Long | 条件 | — | `CREATE` 时为空；其余动作**必填** |
| supplierCode | String | 是 | §13.3 枚举 | 供应商编码 |
| originProvince | String | 是 | 非空 | 出发地-省 |
| originCity | String | 是 | 非空 | 出发地-市 |
| originDistrict | String | 否 | ≤30 | 出发地-区/县 |
| destProvince | String | 是 | 非空 | 目的地-省 |
| destCity | String | 否 | — | 目的地-市，留空 = 全省统一价 |
| firstWeight | BigDecimal | 否 | >0，默认 1 | 首重重量（kg）；`CREATE` / `UPDATE` 必填价格 |
| firstPrice | BigDecimal | 条件 | ≥0 | 首重价格（元）；`CREATE` / `UPDATE` 必填 |
| additionalWeight | BigDecimal | 否 | >0，默认 1 | 续重单位（kg） |
| additionalPrice | BigDecimal | 条件 | ≥0 | 续重单价（元）；`CREATE` / `UPDATE` 必填 |
| estimatedDays | Integer | 否 | — | 预计时效（天） |
| status | Integer | 否 | 0/1 | 目标状态；`STATUS` 动作必填且必须与当前状态不同；`UPDATE` 不传则沿用原状态 |
| remark | String | 否 | ≤255 | 备注 |

各动作的落库行为（审批通过时执行）：

| action | 通过时 | 驳回 / 撤销时 |
|---|---|---|
| `CREATE` | 向 `logistics_price` 插入新行，并把新 id 回写到明细的 `price_id` | 无副作用（本来就没插入） |
| `UPDATE` | 按明细里的新值全量覆盖该条价格 | 把 `status` 还原成 `before_status`（价格字段本来就没动过） |
| `DELETE` | 逻辑删除该条价格 | 把 `status` 还原成 `before_status` |
| `STATUS` | 只改 `status` | 把 `status` 还原成 `before_status` |

**出参 `Result<Long>`**：变更单 id

```json
{ "code": 200, "message": "已提交，等待审批", "data": 17 }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有物流岗与管理层可以维护物流价格 | 其他角色提交 |
| 1003 | 变更类型只能是 S / U / D / T / B | `changeType` 非法 |
| 1003 | 请至少提交一条价格变更 | `items` 为空 |
| 1003 | 一张变更单只能针对同一供应商与同一出发地，跨供应商请分开提交 | 明细里供应商 / 出发地不一致 |
| 1000 | 不支持的物流供应商：{code} | `supplierCode` 不在枚举内 |
| 1003 | 变更动作不合法：{action} | `action` 非法 |
| 1003 | 修改 / 删除 / 启停必须指定价格 id | 非 `CREATE` 动作缺 `priceId` |
| 1001 | 价格记录不存在或已被删除，请刷新后重试 | `priceId` 无效 |
| 1003 | 请填写完整的首重价与续重价 / 首重价与续重价不能为负数 | 价格缺失或为负 |
| 1003 | 首重与续重重量必须大于 0 | 重量非法 |
| 1003 | 该价格当前已是启用 / 停用状态，无需变更 | `STATUS` 动作目标状态与现值相同 |
| 1003 | 「{目的地}」未做任何修改，无需提交变更 | `UPDATE` 动作全部字段都没变（含目的地） |
| 1002 | 「{目的地}」已有价格，请改用「修改」提交 | `CREATE` 命中已存在的路线 |
| 1003 | 「{目的地}」已有待审批的变更，请等审批完成或撤销原单后再提交 | 同一 `priceId` 撞待审单 |
| 1003 | 「{目的地}」正在另一张待审批的单里新增，请等那张单处理完 | `CREATE` 撞待审单里的同路线新增 |
| 1003 | 系统里没有第二名管理级账号可以审批，请先在「员工维护」中添加一名总经理后再提交 | 管理级提交但无第二名管理级 |
| 1003 | 系统里没有物流主管或管理级账号可以审批，请先联系管理员添加审批人 | 专员提交但无主管 / 管理级 |

请求示例（批量设置全国价，只列 2 条）：

```json
{
  "changeType": "B",
  "reason": "顺丰 2026 年 11 月起华东区调价",
  "items": [
    { "action": "UPDATE", "priceId": 88, "supplierCode": "SF",
      "originProvince": "上海市", "originCity": "上海市", "originDistrict": "浦东新区",
      "destProvince": "广东省", "firstPrice": 14.00, "additionalPrice": 3.00, "estimatedDays": 2 },
    { "action": "CREATE", "supplierCode": "SF",
      "originProvince": "上海市", "originCity": "上海市", "originDistrict": "浦东新区",
      "destProvince": "西藏自治区", "firstPrice": 26.00, "additionalPrice": 8.00, "estimatedDays": 5 }
  ]
}
```

### LPC-06 审批变更单

`PUT /api/logistics/price-changes/{id}/approve` · 物流岗 + 管理级 · `LogisticsPriceChangeController#approve`

**入参**

- Path：`id`（Long，必填）
- Body（`ApproveRequest`）：`result`（`A` 通过 / `R` 驳回，必填）、`remark`（≤255，驳回时必填）

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "审批完成" }
```

审批通过时按明细的 `action` 逐条落库；驳回时把所有涉及到的价格 `status` 还原成 `before_status`。

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 不能审批自己提交的变更单，请交给其他审批人 | 申请人自己审批 |
| 403 | 这张变更单需要{物流主管审批 / 总经理审批}，当前账号无权审批 | 层级不够 |
| 403 | 只有物流岗与管理层可以维护物流价格 | 其他角色 |
| 1003 | 审批结果只能是 A（通过）或 R（驳回） | `result` 非法 |
| 1003 | 驳回时请填写驳回原因 | `result = R` 但 `remark` 为空 |
| 1000 | 这张变更单已处理，请刷新后查看 | 单子已不是待审批 |
| 1000 | 单据已被其他人处理，请刷新后查看最新状态 | 并发审批，条件更新影响 0 行 |
| 1001 | 变更单不存在或已被删除 | id 无效 |

### LPC-07 撤销变更单

`PUT /api/logistics/price-changes/{id}/cancel` · 物流岗 + 管理级 · `LogisticsPriceChangeController#cancel`

只有**申请人本人**、只有**待审批**的单能撤销；撤销后涉及到的价格 `status` 还原成 `before_status`。

**入参（Path）**：`id`（Long，必填）

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "已撤销" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只能撤销自己提交的变更单 | 非申请人撤销 |
| 403 | 只有物流岗与管理层可以维护物流价格 | 其他角色 |
| 1000 | 只有待审批的单可以撤销 | 单子已通过 / 已驳回 / 已撤销 |
| 1000 | 单据已被处理，请刷新后查看最新状态 | 并发撤销 |
| 1001 | 变更单不存在或已被删除 | id 无效 |

### LOG-08 运费报价查询

`GET /api/logistics/quote` · 登录用户 · `LogisticsPriceController#quote`

给定「出发地 + 目的地 + 重量」，返回各启用供应商的价格对比。

**入参（Query，`QuoteQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| originProvince | String | 否 | `上海市` | — | 出发地-省 |
| originCity | String | 否 | `上海市` | — | 出发地-市；传空则取 `originProvince` |
| originDistrict | String | 否 | `浦东新区` | — | 出发地-区/县，**仅影响展示文案，不参与价格匹配** |
| destProvince | String | **是** | — | 非空 | 目的地-省 |
| destCity | String | 否 | — | — | 目的地-市；留空 = 查该省统一价 |
| weight | BigDecimal | 否 | 1 | 0.1~500 | 重量（kg） |

匹配规则：

1. 只取 `status = 1` 且出发地省/市、目的地省完全相等的记录；
2. 同一供应商只保留一条：`destCity` 精确匹配的记录优先，否则用 `destCity` 为空的省级统一价；
3. 结果按总价升序、同价按时效升序；并列最低价全部标 `cheapest = true`，并列最快全部标 `fastest = true`；
4. 该路线无任何配置时返回 `items = []`、`count = 0`，`advice` 提示去维护价格。

示例：`GET /api/logistics/quote?destProvince=广东省&destCity=深圳市&weight=2.5`

**出参 `Result<QuoteResultVO>`**：结构见 §3.4

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "originLabel": "上海市 浦东新区",
    "destLabel": "广东省 深圳市",
    "zoneLabel": "华南",
    "weight": 2.5,
    "items": [
      {
        "supplierCode": "YUNDA",
        "supplierName": "韵达快递",
        "totalPrice": 8.50,
        "firstWeight": 1.00,
        "firstPrice": 5.50,
        "additionalWeight": 1.00,
        "additionalPrice": 1.50,
        "additionalUnits": 2,
        "formula": "首重 1kg 5.50 元 + 续重 2×1kg × 1.50 元",
        "estimatedDays": 3,
        "cheapest": true,
        "fastest": false,
        "remark": ""
      }
    ],
    "count": 1,
    "lowestPrice": 8.50,
    "lowestSupplier": "韵达快递",
    "fastestDays": 3,
    "advice": "韵达快递 价格最低且时效最快，优先选它"
  }
}
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 1003 | 请选择目的地省份 | destProvince 为空 |
| 1003 | 重量不能小于 0.1kg / 单票重量不能超过 500kg | weight 越界 |

### LOG-09 物流字典

`GET /api/logistics/dicts` · 登录用户 · `LogisticsPriceController#dicts`

维护页与查询页的下拉数据来源，避免前端硬编码省份/城市。

**入参**：无

**出参 `Result<Map>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| suppliers | `Supplier[]` | 8 家供应商，见下 |
| provinces | `Province[]` | 34 个省级行政区，见下 |
| zones | `Zone[]` | 10 个运费区域，见下 |
| origins | `Origin[]` | 已配置过价格的出发地，用于查询页下拉 |

`Supplier`：

| 字段 | 类型 | 说明 |
|---|---|---|
| code | String | 供应商编码 |
| label | String | 供应商名称 |
| baseFirstPrice | BigDecimal | 参考首重价（仅初始化用，不代表当前库中价格） |
| baseAdditionalPrice | BigDecimal | 参考续重价 |

`Province`：

| 字段 | 类型 | 说明 |
|---|---|---|
| name | String | 省名，如「广东省」 |
| zone | String | 运费区域编码，如 `SOUTH` |
| zoneLabel | String | 运费区域中文，如「华南」 |
| cities | String[] | 该省城市列表 |
| municipality | boolean | 是否直辖市 |

`Zone`：

| 字段 | 类型 | 说明 |
|---|---|---|
| code | String | 区域编码，如 `EAST` |
| label | String | 区域中文，如「华东」 |
| firstOffset | int | 首重加价（元），仅初始化用 |
| additionalOffset | int | 续重加价（元/kg），仅初始化用 |
| daysOffset | int | 时效增加（天），仅初始化用 |

`Origin`：

| 字段 | 类型 | 说明 |
|---|---|---|
| province | String | 出发地-省 |
| city | String | 出发地-市 |
| district | String | 出发地-区/县 |
| label | String | 展示文案，如「上海市 浦东新区」 |

**错误码**：`401`

### 7.2 物流单（发货运输单）

菜单：**物流管理 → 物流单列表**。一张物流单 = 一次发货，记录「包裹在路上」的事实，**不动库存** ——
库存增减仍由出入库单（§9）负责。一张出库单可能拆成多个包裹，一个包裹也可能合并多张出库单的货，
两者是多对多关系，所以单独立表而不是塞进 `inbound_order`（否则「库存」和「运输」两种事实会互相打架）。

> **v2.39 起「物流单列表」改为混合任务列表**：页面不再只列已生成的物流单，而是把上游两块业务的「待物流处理」单据与物流单合并展示 ——
> **① 销售订单待发货**（虚拟行，操作「发货物流」）、**② 回收单（退货）待收货 / 待验货**（虚拟行，操作「确认接收」）、
> **③ 已生成的物流单**（详情 / 确认到达 / 取消 / 仅历史已创建单可编辑删除）。
> 列表走 `LOD-09`、统计卡走 `LOD-10`、发货物流走 `LOD-11`、确认接收走 `LOD-12`；页面不再暴露独立「新增物流单」入口
> （`LOD-05` 仅保留接口兼容历史脚本，`LOD-06` 编辑只对历史「已创建」物流单可见）。
> 转储（`source_type = T`）**预留不实现**：当前单仓，库内转储不产生物流单；将来跨仓转储接入时按同一套来源字段落单即可。

落库两张表：

- `logistics_order`：主表（单号 / 供应商 / 运单号 / 状态 / 收发地址 / 件数重量 / 发货到达时间 / 经办人；v2.39 新增 `source_type / source_id / source_no` 记录来源单据：`source_type` 为 `S` 销售订单 / `T` 转储（预留）/ 空或 `M` 手工单（含历史单），索引 `idx_source(source_type, source_id)`）
- `logistics_order_item`：明细（手办 + 件数），`product_name` / `product_code` / `unit_weight` 为下单时快照；v2.39 起 `product_id` 允许为空（销售单快照明细可能来自未建档散货，重量按 0）

**状态机（单向，不可回退）**

| 当前状态 | 允许流转 | 触发接口 | 副作用 |
|---|---|---|---|
| `C` 已创建 | → `T` 运输中 | `LOD-07` | 写 `shipTime` |
| `C` 已创建 | → `X` 已取消 | `LOD-07` | 备注追加留痕 |
| `T` 运输中 | → `A` 已到达 | `LOD-07` | 写 `arriveTime` |
| `T` 运输中 | → `X` 已取消 | `LOD-07` | 备注追加留痕 |
| `A` / `X` | 终态，不可流转 | — | — |

> 不支持回退：包裹一旦发出，把状态改回「已创建」只会让列表和实际运输对不上。
> 真要纠正就取消重开一张单，留下痕迹比悄悄改状态更可靠。

**关键业务规则（后端强制）**

- **件数与重量后端重算**：`totalQuantity = Σ 明细件数`，`totalWeight = Σ（明细件数 × 商品带盒重量 g）`；前端传值不认。
- **明细快照**：`productName` / `productCode` / `unitWeight` 由后端按 `productId` 从商品档案回填；商品后来改名或删除，历史单仍显示发货时的信息。
- **收货省必填**；发货地留空按「上海市 / 上海市」兜底。
- **单号**：`LO + yyyyMMdd + 4 位序号`，同一天从 `0001` 起、撞号往后找；手填则校验未删除记录内唯一，重复返回 `1002`。
- **编辑 / 删除只对「已创建」开放**；运输中要止损请用「取消」，已到达是终态。
- **权限**：查询（`LOD-01`~`LOD-04`、`LOD-09`、`LOD-10`）对所有登录用户开放（客服、销售都要查包裹到哪了）；新增 / 编辑 / 状态流转 / 删除 / 发货物流（`LOD-05`~`LOD-08`、`LOD-11`）只给 **`LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM`** 四个角色编码 —— 按角色不按层级，因为物流专员是执行级，但录单发货正是他的日常操作；**确认接收**（`LOD-12`）放行物流岗、销售岗（`SALES_STAFF` / `SALES_MANAGER`）与主管级及以上（与回收单写权限同口径）。
- **来源字段**：`source_type` 目前只会是 `S`（销售发货 `LOD-11` 生成）或空（历史手工单，列表口径按 `M` 展示为「手工单」）；`T` 转储为预留值，当前没有接口写入。
- **发货物流**（`LOD-11`）：一步完成「生成物流单（直接 `T` 运输中）+ 销售单 `P→S` 已发货」，两件事同一事务；物流单明细按销售单明细快照生成（前端不传明细）；同一个销售单存在未取消（`C/T/A`）物流单时禁止重复发货，取消后可重发。
- **确认接收**（`LOD-12`）：物流列表只做入口，实际落库委托回收单模块（`RecycleOrderService#confirmReceipt`）：回收单 `P 待收货 → R 待验货` + 写 `received_time`，可顺带补录 / 覆盖客户寄回的快递公司与单号。
- **状态流转备注**以 `[yyyy-MM-dd HH:mm 操作人] 动作：备注` 追加到单据 `remark`，取消原因有地方留痕。
- **演示数据**：首次启动时 `LogisticsOrderDataInitializer` 在表为空时写入 4 条演示单（已创建 / 运输中 / 已到达 / 已取消各一条），开关 `app.init-logistics-order.enabled`。

#### LOD-01 分页查询物流单

`GET /api/logistics/orders/page` · 登录用户 · `LogisticsOrderController#page`

**入参（Query，`LogisticsOrderQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| keyword | String | 否 | — | — | 模糊匹配单号 / 运单号 / 收件人 / 电话，**以及明细里的商品名** |
| status | String | 否 | — | `C`/`T`/`A`/`X` | 状态精确匹配，留空查全部 |
| supplierCode | String | 否 | — | §13.3 枚举 | 物流供应商精确匹配 |
| startDate | LocalDate | 否 | — | `yyyy-MM-dd` | 创建日期起（含当天） |
| endDate | LocalDate | 否 | — | `yyyy-MM-dd` | 创建日期止（含当天） |

排序：`createTime` 倒序 → `id` 倒序（最新录的单在最上面）。

> `keyword` 匹配商品名的做法是：先在 `logistics_order_item.product_name` 里取出一批 `logistics_id`（上限 500），
> 再回主表做 `OR`。客户经常只报「那款初音到了没」，按商品名能直接定位到单。

**出参 `Result<PageResult<LogisticsOrderVO>>`**：列表**不返回** `items`，带 `itemCount` / `productSummary` 摘要

`LogisticsOrderVO`：

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| orderNo | String | 物流单号，`LO202611160001` |
| supplierCode | String | 物流供应商编码，可空 |
| supplierName | String | 供应商名称，未指定时为「未指定」 |
| waybillNo | String | 快递运单号，可空 |
| sourceType | String | 来源类型：`S` 销售订单 / `T` 转储（预留）/ 空为手工或历史单（v2.39） |
| sourceTypeText | String | 来源文案：销售订单 / 转储单 / 回收单 / 手工单（空值按手工单） |
| sourceId | Long | 来源单据 id（销售订单 id），手工单为空 |
| sourceNo | String | 来源单号（销售单号），手工单为空 |
| status | String | `C`/`T`/`A`/`X`，见 §13.27 |
| statusText | String | 状态文案 |
| originProvince / originCity / originDistrict | String | 发货地省 / 市 / 区 |
| originLabel | String | 发货地文案，直辖市去重，如「上海市 浦东新区」 |
| destProvince / destCity / destDistrict | String | 收货地省 / 市 / 区 |
| destAddress | String | 详细收货地址 |
| destLabel | String | 收货地文案，如「广东省 深圳市 南山区」 |
| receiverName | String | 收件人姓名 |
| receiverPhone | String | 收件人电话 |
| totalQuantity | Integer | 件数合计 |
| totalWeight | Integer | 重量合计（g） |
| weightLabel | String | 重量文案：`850 g` / `1.25 kg` |
| freightAmount | BigDecimal | 运费（元），可空 |
| shipTime | LocalDateTime | 发货时间，`C → T` 时写入 |
| arriveTime | LocalDateTime | 到达时间，`T → A` 时写入 |
| operator | String | 经办人 |
| remark | String | 备注（含状态流转留痕） |
| itemCount | Integer | 明细行数（几款手办） |
| productSummary | String | 手办摘要，如「初音未来 胡桃夹子 景品手办、孤独摇滚 后藤独 等 3 款」 |
| createTime / updateTime | LocalDateTime | 创建 / 更新时间 |
| items | `LogisticsOrderItemVO[]` | 明细，**仅详情接口返回** |
| canEdit | Boolean | 能否编辑（仅 `C`） |
| canCancel | Boolean | 能否取消（`C` / `T`） |
| canDelete | Boolean | 能否删除（仅 `C`） |
| nextStatus | String | 下一站：`C→T`、`T→A`，终态不返回该字段 |
| nextStatusText | String | 下一站按钮文案：`发货` / `确认到达`，终态不返回 |

> `canEdit` / `canCancel` / `canDelete` / `nextStatus` 的判定与写接口同源，前端直接用它控制按钮显隐，不用再抄一遍状态机。
> 全局 `non_null` 序列化：值为 `null` 的字段不会出现在响应里（终态时 `nextStatus` 就不存在）。

**错误码**：`401`、`1003`（status 不在 C/T/A/X）

#### LOD-02 物流单详情

`GET /api/logistics/orders/{id}` · 登录用户 · `LogisticsOrderController#detail`

**入参**：`id` 路径参数

**出参 `Result<LogisticsOrderVO>`**：主表 + `items` 完整明细 + `itemCount` / `productSummary`

`LogisticsOrderItemVO`：

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| productId | Long | 手办商品 ID；销售单快照生成的明细可能为空（散货未建档） |
| productName | String | 手办名称（快照） |
| productCode | String | 货号（快照） |
| quantity | Integer | 件数 |
| unitWeight | Integer | 单件带盒重量（g，快照） |
| totalWeight | Integer | 该行重量 = 件数 × 单件重量 |
| weightLabel | String | 该行重量文案 |
| remark | String | 行备注 |

**错误码**：`1001 物流单不存在或已被删除`

#### LOD-03 物流单统计

`GET /api/logistics/orders/summary` · 登录用户 · `LogisticsOrderController#summary`

**入参**：无

**出参 `Result<LogisticsOrderSummaryVO>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| total | long | 全部单数，**含已取消**（与列表默认条数一致） |
| created | long | 已创建（待发货） |
| inTransit | long | 运输中 |
| arrived | long | 已到达 |
| cancelled | long | 已取消 |
| monthCreated | long | 本月新增单数（按 `createTime`） |
| monthArrived | long | 本月到达单数（按 `arriveTime`） |

**错误码**：`401`

#### LOD-04 物流单字典

`GET /api/logistics/orders/dicts` · 登录用户 · `LogisticsOrderController#dicts`

**入参**：无

**出参 `Result<Map>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| suppliers | `[{code,label}]` | 8 家物流供应商，同 §13.3 |
| statuses | `[{value,label}]` | 状态字典，见 §13.27 |
| provinces | `[{name,cities,municipality}]` | 34 个省级行政区及城市，用于收发地址省市联动 |
| origins | `[{province,city,district,label}]` | 价格表里已配置过的发货地，与前台账同一份数据 |

**错误码**：`401`

#### LOD-05 新增物流单

`POST /api/logistics/orders` · 物流岗 + 管理级 · `LogisticsOrderController#create`

**入参（Body，`LogisticsOrderSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| orderNo | String | 否 | ≤30 | 留空自动生成 `LO + yyyyMMdd + 4 位` |
| supplierCode | String | 否 | 上传为供应商枚举编码 | 物流供应商，空表示暂未确定 |
| waybillNo | String | 否 | ≤50 | 快递运单号，下单时可能还没出号 |
| originProvince / originCity / originDistrict | String | 否 | ≤30 | 发货地，省留空按「上海市」，市留空与省相同 |
| destProvince | String | **是** | ≤30 | 收货地-省 |
| destCity / destDistrict | String | 否 | ≤30 | 收货地-市 / 区 |
| destAddress | String | 否 | ≤255 | 详细收货地址 |
| receiverName | String | 否 | ≤50 | 收件人姓名 |
| receiverPhone | String | 否 | ≤30 | 收件人电话 |
| freightAmount | BigDecimal | 否 | ≥0，2 位小数 | 运费（元） |
| operator | String | 否 | ≤50 | 留空取当前登录用户姓名 |
| remark | String | 否 | ≤500 | 备注 |
| items | `LogisticsOrderItemRequest[]` | **是** | 至少 1 条 | 手办明细 |

`LogisticsOrderItemRequest`：

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| productId | Long | 是 | 商品必须存在 | 手办商品 ID，名称/货号/重量由后端回填快照 |
| quantity | Integer | 是 | >0 | 件数 |
| remark | String | 否 | ≤255 | 行备注 |

**请求示例**

```json
{
  "supplierCode": "SF",
  "waybillNo": "SF1234567890",
  "originProvince": "上海市",
  "originCity": "上海市",
  "originDistrict": "浦东新区",
  "destProvince": "广东省",
  "destCity": "深圳市",
  "destDistrict": "南山区",
  "destAddress": "科技园南路 8 号 3 栋 1201",
  "receiverName": "林晓",
  "receiverPhone": "13800001111",
  "freightAmount": 18.00,
  "remark": "周末送到即可",
  "items": [
    { "productId": 1, "quantity": 2, "remark": "易碎，加气泡膜" },
    { "productId": 2, "quantity": 1 }
  ]
}
```

**出参 `Result<Long>`**：新建物流单 ID。初始状态固定为 `C 已创建`，不会因为录单就变成运输中。

**错误码**

| code | message | 场景 |
|---|---|---|
| 1003 | 请选择收货省份 | destProvince 为空 |
| 1003 | 请至少添加一条手办明细 | items 为空 |
| 1003 | 第 N 行请选择手办 | 明细 productId 为空 |
| 1003 | 第 N 行件数必须大于 0 | quantity ≤ 0 |
| 1003 | 物流供应商不存在：XXX | supplierCode 不在枚举内 |
| 1001 | 第 N 行的手办不存在或已被删除 | productId 查不到 |
| 1002 | 单号已存在：XXX | 手填单号与未删除记录重复 |
| 403 | 只有物流岗与管理层可以维护物流单 | 角色不在放行名单 |

#### LOD-06 编辑物流单

`PUT /api/logistics/orders/{id}` · 物流岗 + 管理级 · `LogisticsOrderController#update`

**入参**：`id` 路径参数 + 同一个 `LogisticsOrderSaveRequest`

**行为**：仅 `C 已创建` 可编辑；明细**整体替换**（先删旧行再插新行，同一事务内）；件数与重量重算；
`operator` 留空时保留原经办人，不会因为编辑把历史责任人抹掉。状态、发货/到达时间不在编辑范围内。

**出参 `Result<Void>`**

**错误码**：`1001`、`1003`、`1002`、`403`，以及
`1000 只有「已创建」的物流单可以编辑，当前状态：运输中`

#### LOD-07 物流单状态流转

`PUT /api/logistics/orders/{id}/status` · 物流岗 + 管理级 · `LogisticsOrderController#changeStatus`

**入参（Body，`LogisticsOrderStatusRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| status | String | 是 | `T` / `A` / `X` | 目标状态：发货 / 到达 / 取消 |
| remark | String | 否 | ≤200 | 操作备注（如取消原因），会追加到单据备注留痕 |

**请求示例**

```json
{ "status": "T", "remark": "顺丰已揽收" }
```

**行为**：按 §7.2 的状态机校验；`T` 写入 `shipTime`，`A` 写入 `arriveTime`；
备注追加为 `[2026-11-16 10:30 张三] 发货：顺丰已揽收`（超过 500 字截掉最早的部分、保留最新留痕）。

**出参 `Result<Void>`**

**错误码**

| code | message | 场景 |
|---|---|---|
| 1003 | 目标状态只能是 T（发货）、A（到达）、X（取消） | 传了 C 或其他值 |
| 1000 | 「已到达」不能直接变成「运输中」 | 非法流转（含终态再改） |
| 1001 | 物流单不存在或已被删除 | id 查不到 |
| 403 | 只有物流岗与管理层可以维护物流单 | 角色不在放行名单 |

#### LOD-08 删除物流单

`DELETE /api/logistics/orders/{id}` · 物流岗 + 管理级 · `LogisticsOrderController#delete`

**入参**：`id` 路径参数

**行为**：仅 `C 已创建` 可删除（逻辑删除，明细一并删除）。
已发货的单不给删，要走 `LOD-07` 改成「取消」，保留运输痕迹。

**出参 `Result<Void>`**

**错误码**：`1001`、`403`，以及
`1000 只有「已创建」的物流单可以删除；已发货的请改为「取消」，保留运输痕迹`

#### 7.2.1 混合任务列表口径（LOD-09 ~ LOD-12）

物流单列表 = 上游两块业务「待物流处理」的单据 + 已生成的物流单，**一个列表统一展示与操作**：

| 行类型 `kind` | 数据来源 | key | 行状态 `status` | 状态文案 | 可做的操作 |
|---|---|---|---|---|---|
| `SALE` | `sales_order.status = 'P'`（未删除） | `SALE-{salesId}` | `PENDING_SHIP` | 待发货 | 发货物流（`LOD-11`）、详情 |
| `RETURN` | `recycle_order.status IN ('P','R')`（未删除） | `RETURN-{recycleId}` | `PENDING_RECEIVE` / `RECEIVED` | 待接收 / 已接收 | 确认接收（`LOD-12`，仅 `PENDING_RECEIVE`）、详情 |
| `LOGISTICS` | `logistics_order`（未删除，`C/T/A/X`） | `LOGISTICS-{logisticsId}` | `C` / `T` / `A` / `X` | 已创建 / 运输中 / 已到达 / 已取消 | 详情、确认到达（`LOD-07`，仅 `T`）、取消（`C/T`）、编辑 / 删除（仅 `C`，历史手工单） |

- 三类行在数据库侧 `UNION ALL` 后统一过滤（`status` / `sourceType`）并 `ORDER BY create_time DESC, order_no DESC LIMIT`，不拉全表到内存分页（`LogisticsTaskMapper.xml`）。
- 来源筛选 `sourceType`：`S` = 销售来源（`SALE` 行 + 来源为 `S` 的物流单行）；`R` = 回收退货（`RETURN` 行）；`M` = 手工单（来源为空或 `M` 的物流单行）。
- 统一状态筛选 `status` 取值 `PENDING_SHIP / PENDING_RECEIVE / RECEIVED / C / T / A / X`，与物流单自身状态（§13.27）共用一个入参，按 `kind` 语义各自解释。
- 按钮开关由后端按当前登录用户算好：`canShip`（仅物流岗 / 管理级）、`canConfirmReceive`（物流岗 / 销售岗 / 主管级及以上）；`canEdit / canCancel / canDelete / nextStatus` 只按物流单状态算，前端再叠加 `canMaintainLogisticsOrder(role)` 判断显隐。

#### LOD-09 混合任务列表（销售待发货 / 退货待接收 / 物流单）

`GET /api/logistics/orders/tasks` · 登录用户 · `LogisticsOrderController#tasks`

**入参（Query，`LogisticsTaskQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| keyword | String | 否 | — | — | 模糊匹配单号 / 来源单号 / 运单号 / 收件人 / 电话 / 商品名（三段各自匹配） |
| status | String | 否 | — | `PENDING_SHIP` / `PENDING_RECEIVE` / `RECEIVED` / `C` / `T` / `A` / `X` | 统一状态精确匹配 |
| sourceType | String | 否 | — | `S` / `R` / `M` | 来源精确匹配 |
| startDate | LocalDate | 否 | — | `yyyy-MM-dd` | 创建日期起（含当天） |
| endDate | LocalDate | 否 | — | `yyyy-MM-dd` | 创建日期止（含当天） |

**出参 `Result<PageResult<LogisticsTaskVO>>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| key | String | 行唯一键 `SALE-{id}` / `RETURN-{id}` / `LOGISTICS-{id}` |
| kind | String | `SALE` / `RETURN` / `LOGISTICS` |
| sourceType / sourceTypeText | String | `S` 销售订单 / `R` 回收单 / `M` 手工单 |
| sourceId / sourceNo | Long / String | 来源单据 id 与单号（销售行 = 销售单；退货行 = 回收单；物流单行 = 生成时的来源） |
| logisticsId | Long | 物流单 id，仅 `LOGISTICS` 行有 |
| orderNo | String | 展示单号：销售单号 / 回收单号 / 物流单号 |
| status / statusText | String | 统一状态码与文案（见上表） |
| supplierCode / supplierName / waybillNo | String | 仅 `LOGISTICS` 行：物流供应商与运单号 |
| expressCompany / trackingNo | String | 仅 `RETURN` 行：客户寄回的快递公司 / 单号 |
| originProvince / originCity / originDistrict | String | 出发地省市区（`SALE`/`RETURN` 行为空） |
| originWarehouseName / originWarehouseAddress | String | 仅 `SALE` 行：发货仓名称与地址 |
| originLabel | String | 出发地文案：`SALE` 取发货仓名称（空则「发货仓」）；`RETURN` 固定「客户寄回」；`LOGISTICS` 按物流单省市区拼（跳过「市辖区 / 县」等占位层） |
| destProvince / destCity / destDistrict | String | 收货地省市区（`RETURN` 行为空） |
| destAddress | String | 详细地址；`SALE` 行取销售单 `address_detail`，与 `destLabel` 完全相同时不下发（避免重复） |
| destLabel | String | 目的地文案：`SALE` 按省市区拼（丢弃「市辖区 / 县 / 省直辖县级行政区划」占位层，缺结构化地址时退回 `receiverAddress`）；`RETURN` 固定「工作室」；`LOGISTICS` 按物流单省市区拼 |
| receiverName | String | 收件人（退货行为客户名） |
| receiverPhone / receiverPhoneMasked | String | 收件电话：`LOGISTICS` 行原样返回录入号码 + 掩码；`SALE` / `RETURN` 虚拟行**只返回掩码**（如 `139****1234`），`receiverPhone` 不下发 |
| totalQuantity / totalWeight / weightLabel | Integer / Integer / String | 件数 / 重量（g）/ 文案；`SALE` 行重量按销售明细件数 × 商品档案带盒重量现算（未建档按 0） |
| freightAmount | BigDecimal | 运费（元），可空 |
| operator / remark | String | 经办人 / 备注 |
| orderTime / shipTime / arriveTime / receivedTime | LocalDateTime | 销售下单（回收建单）时间 / 发货时间 / 到达时间 / 回收单确认收货时间 |
| createTime | LocalDateTime | 行创建时间（排序字段） |
| itemCount / productSummary | Integer / String | 手办款数 / 摘要（同名去重，最多前 2 款，超出加「等 N 款」，空明细「—」；退货行取回收商品名） |
| canShip | Boolean | 仅 `SALE` 行且当前用户为物流岗 / 管理级时为 `true` |
| canConfirmReceive | Boolean | 仅 `RETURN` 待接收行且当前用户为物流岗 / 销售岗 / 主管级及以上时为 `true` |
| canEdit / canCancel / canDelete | Boolean | 仅 `LOGISTICS` 行：按物流单状态计算（`C` 可编辑删除、`C/T` 可取消），不按角色；前端叠加角色判断 |
| nextStatus / nextStatusText | String | 仅 `LOGISTICS` 行：下一站 `C→T`（发货）、`T→A`（确认到达），终态不下发 |

**关键字匹配口径**

- 销售段：销售单号 / 客户名 / 客户电话 / `receiver_address` / 销售明细 `product_name`（`EXISTS` 子查询）；
- 物流段：物流单号 / 运单号 / 来源单号 / 收件人 / 电话 / 物流明细 `product_name`（`EXISTS` 子查询）；
- 回收段：回收单号 / 客户名 / 客户电话 / 回收商品名 / 快递单号 / 快递公司。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 请先登录 | 未登录 |
| 1003 | 状态只能是 PENDING_SHIP、PENDING_RECEIVE、RECEIVED、C、T、A、X | status 不在枚举内 |
| 1003 | 来源只能是 S、R、M | sourceType 不在枚举内 |
| 1003 | 每页条数不能超过 500 / 页码不能小于 1 | 分页参数越界 |

#### LOD-10 混合任务统计卡

`GET /api/logistics/orders/tasks/summary` · 登录用户 · `LogisticsOrderController#taskSummary`

**入参**：无

**出参 `Result<LogisticsTaskSummaryVO>`**

| 字段 | 类型 | 说明 |
|---|---|---|
| pendingShip | long | 销售订单待发货（`sales_order.status = 'P'`，未删除） |
| pendingReceive | long | 回收单待收货（`recycle_order.status = 'P'`，未删除） |
| receivedReturn | long | 回收单已接收待验货（`recycle_order.status = 'R'`，未删除） |
| created / inTransit / arrived / cancelled | long | 物流单 `C` / `T` / `A` / `X` 数量（未删除，含各来源） |
| total | long | `pendingShip + pendingReceive + receivedReturn + created + inTransit + arrived + cancelled`（与列表默认口径一致） |
| monthCreated | long | 本月新增物流单（`create_time >= 本月 1 日 00:00`） |
| monthArrived | long | 本月到达物流单（`status = 'A'` 且 `arrive_time >= 本月 1 日 00:00`） |

**错误码**：`401`

#### LOD-11 销售订单发货物流

`POST /api/logistics/orders/ship` · 物流岗 + 管理级 · `LogisticsOrderController#ship`

**入参（Body，`LogisticsShipRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| orderId | Long | **是** | 销售订单须存在且状态为 `P` | 待发货销售订单 id |
| supplierCode | String | 否 | `^$` 或 `^[A-Z]{2,5}$`，供应商枚举 | 物流供应商，空表示暂未确定 |
| waybillNo | String | 否 | ≤50 | 快递运单号，可后补 |
| originProvince / originCity / originDistrict | String | 否 | ≤30 | 发货地，留空按「上海市 / 上海市」兜底 |
| destProvince | String | **是** | ≤30 | 收货地-省（页面默认回填销售单省市区，缺失时手选） |
| destCity / destDistrict | String | 否 | ≤30 | 收货地-市 / 区 |
| destAddress | String | 否 | ≤255 | 详细收货地址 |
| receiverName / receiverPhone | String | 否 | ≤50 / ≤30 | 收件人姓名 / 电话 |
| freightAmount | BigDecimal | 否 | ≥0，最多 8 位整数 2 位小数 | 运费（元） |
| remark | String | 否 | ≤500 | 备注 |

> **不传手办明细**：明细由后端按销售订单明细快照生成（防前端漏传 / 改重量）。

**请求示例**

```json
{
  "orderId": 12,
  "supplierCode": "ZTO",
  "waybillNo": "ZTO789456123",
  "originProvince": "上海市",
  "originCity": "上海市",
  "originDistrict": "浦东新区",
  "destProvince": "浙江省",
  "destCity": "杭州市",
  "destDistrict": "西湖区",
  "destAddress": "文三路 90 号 3 幢 501",
  "receiverName": "小林",
  "receiverPhone": "13900001234",
  "freightAmount": 15.00,
  "remark": "周六前送到"
}
```

**行为（单事务）**

1. 销售单存在且状态 `P`（否则 `1000`）；同一销售订单没有未取消（`C/T/A`）的物流单（否则 `1000` 重复发货，取消后可重发）；销售明细非空；
2. 按 `sales_order_item` 生成物流明细快照：`productId / productName / productCode / quantity`，`unitWeight` 取商品档案 `weight_with_box`（未建档按 0），件数与重量后端重算；
3. 生成物流单：`source_type = 'S'`、`source_id = 销售单 id`、`source_no = 销售单号`，状态直接置 `T 运输中`，写 `ship_time`；
4. 销售订单条件更新 `WHERE id = ? AND status = 'P'`：置 `S 已发货`、写 `ship_time`，`remark` 追加 `[yyyy-MM-dd HH:mm 操作人] 已发货：物流单 LO…（供应商 运单号）`（最长 500 字，截头保尾）；
5. 第 4 步影响 0 行（并发状态变化）→ 抛 `1000 销售订单状态已变化，请刷新后重试`，整单回滚（物流单与明细都不留下）。

**出参 `Result<Long>`**：新生成的物流单 id

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 请先登录 | 未登录 |
| 403 | 只有物流岗与管理层可以维护物流单 | 角色不在放行名单 |
| 1003 | 请选择要发货的销售订单 | orderId 为空 |
| 1003 | 请选择收货省份 | destProvince 为空 |
| 1003 | 物流供应商编码格式不正确 | supplierCode 非空时须为 2~5 位大写字母（供应商编码） |
| 1003 | 运费不能为负数 / 运费最多 8 位整数、2 位小数 | freightAmount 越界 |
| 1003 | 物流供应商不存在：XXX | supplierCode 不在供应商枚举 |
| 1001 | 销售订单不存在或已被删除 | orderId 查不到 |
| 1000 | 销售订单当前是「…」，只有「待发货」可以发货物流 | 销售单不是 `P` |
| 1000 | 该销售订单已经生成过物流单，请勿重复发货 | 已存在 `C/T/A` 物流单 |
| 1000 | 销售订单没有手办明细，无法发货 | 销售单无明细 |
| 1000 | 销售订单状态已变化，请刷新后重试 | 并发条件更新影响 0 行 |

#### LOD-12 退货（回收单）确认接收

`POST /api/logistics/orders/returns/{id}/receive` · 物流岗 / 销售岗 / 主管级及以上 · `LogisticsOrderController#confirmReturn`

**入参**：`id` 路径参数为回收单 id；Body `LogisticsReceiveRequest`（可省略）

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| expressCompany | String | 否 | ≤50 | 客户寄回快递公司；`null`（不传）保持原值，空串清空 |
| trackingNo | String | 否 | ≤60 | 客户寄回快递单号；同上 |

**请求示例**

```json
{ "expressCompany": "韵达快递", "trackingNo": "YD1234567890" }
```

**行为（单事务，委托 `RecycleOrderService#confirmReceipt`）**

1. 权限：物流岗（`LOGISTICS_STAFF` / `LOGISTICS_MANAGER`）、销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上，否则 `403`；
2. 回收单存在且状态为 `P 待收货`，否则 `1001` / `1000`；
3. 条件更新 `WHERE id = ? AND status = 'P'`：置 `R 待验货`、写 `received_time`；`expressCompany` / `trackingNo` 仅在入参不为 `null` 时写入；影响 0 行 → `1000 回收单状态已变化，请刷新后重试`。

**出参 `Result<Void>`**，`message = 已确认接收，退货单进入待验货`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 请先登录 | 未登录 |
| 403 | 只有物流岗、销售岗或主管级及以上可以确认接收 | 角色不在放行名单 |
| 1003 | 快递公司不能超过 50 个字符 / 快递单号不能超过 60 个字符 | 入参超长 |
| 1001 | 回收单不存在或已被删除 | id 查不到 |
| 1000 | 回收单当前是「…」，只有「待收货」可以确认接收 | 状态不是 `P`（重复确认等） |
| 1000 | 回收单状态已变化，请刷新后重试 | 并发条件更新影响 0 行 |

> 确认后到「二手商品回收列表」继续验货收购或退回；回收单自身状态机与写权限口径保持不变。

---

## 8. 商品（手办）管理接口

手办商品档案：录入图片、长宽高、带盒重量等信息，并提供支持多条件查询的商品列表。图片先通过 `PRO-07` 单独上传，拿到可访问 URL 后随表单一并提交。

**关键业务规则（后端强制）：**

- **带盒重量**：`weightWithBox` 为正整数，单位 **克（g）**，指含外包装盒的总重量；必须 > 0。
- **建议零售价**：`retailPrice` 可空，≥ 0（最多 8 位整数 + 2 位小数）；录单选择该商品时带出作为单价，成交价低于它需主管审批；为空表示不设参考价，不带价、不参与低价判定；编辑时传 `null` 可清空。
- **图片容量**：商品图片必须 **3~4 张**（不足或多出均被拦截，`1003`）。
- **货号唯一**：`code` 可空；一旦填写，不可与其他商品重复（`1002`）。
- **权限**：查询 / 详情 / 上传图片——任意登录用户可用；新增 / 编辑 / 删除 / 启停——仅 ADMIN 或 MANAGER。
- **图片存储**：上传文件落盘到 `{user.dir}/uploads/products/`，由 `WebMvcConfig` 注册的静态资源处理器对外提供，URL 形如 `/uploads/products/<uuid>.<ext>`；该路径为静态文件服务，**不要求 `Authorization` 头，可直接访问**（需先登录拿到图片 URL）。

### PRO-01 分页查询手办商品

`GET /api/product/page` · 登录用户 · `FigureProductController#page`

**入参（Query，`FigureProductQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| name | String | 否 | — | 模糊 | 商品名称模糊匹配 |
| code | String | 否 | — | 模糊 | SKU 模糊匹配 |
| barcode | String | 否 | — | 模糊 | 条形码模糊匹配（扫码枪录入后可直接查商品） |
| manufacturerId | Long | 否 | — | 精确 | 厂商 ID 精确匹配（页面用下拉筛选，推荐） |
| brand | String | 否 | — | 模糊 | 品牌名称模糊匹配（兼容未关联厂商的老数据） |
| series | String | 否 | — | 模糊 | 系列模糊匹配 |
| characterName | String | 否 | — | 模糊 | 角色名模糊匹配 |
| status | Integer | 否 | — | 0/1 | 状态精确匹配 |

排序：按 `createTime` 倒序（新录入的在前）。空字符串参数按「不筛选」处理。

**出参 `Result<PageResult<FigureProductVO>>`**：元素结构见 §3.6

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "records": [
      {
        "id": 1,
        "name": "初音未来 雪未来 1/7 手办",
        "code": "GSC-0001",
        "manufacturerId": 5,
        "brand": "Good Smile Company",
        "series": "Scale",
        "characterName": "初音未来",
        "material": "PVC/ABS",
        "lengthCm": 28.5,
        "widthCm": 18.0,
        "heightCm": 30.0,
        "weightWithBox": 1200,
        "images": ["/uploads/products/4cc0d380-....png", "/uploads/products/90306187-....png", "/uploads/products/faa549b2-....png"],
        "specLabel": "28.5×18.0×30.0 cm / 带盒 1200 g",
        "remark": "",
        "status": 1,
        "retailPrice": 899.00,
        "createTime": "2026-11-01T13:09:39",
        "updateTime": "2026-11-01T13:09:39"
      }
    ],
    "total": 6,
    "page": 1,
    "size": 10,
    "pages": 1
  }
}
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 页码不能小于 1 / 每页条数不能超过 500 | 入参校验 |

### PRO-02 商品详情

`GET /api/product/{id}` · 登录用户 · `FigureProductController#detail`

**入参（Path）**：`id`（Long，必填）

**出参 `Result<FigureProductVO>`**：结构见 §3.6

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1001 | 商品不存在或已被删除 | id 无效或已逻辑删除 |
| 400 | 参数格式不正确：id | id 非数字 |

### PRO-03 新增商品

`POST /api/product` · 主管级及以上 · `FigureProductController#create`

**入参（JSON Body，`FigureProductSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| name | String | 是 | 非空 | 商品名称（手办全称） |
| code | String | 否 | 留空自动生成；手填则全局唯一 | **SKU 唯一编码**。留空时后端生成 `FP` + 6 位流水号（`FP000001` 起），取号包含已逻辑删除的商品以避免撞 `uk_code`；编辑时留空**沿用原值**，不会清空 |
| barcode | String | 否 | ≤ 50 字符 | 品类条形码（EAN-13 / UPC-A），可空；**不校验唯一**，同类商品可共用 |
| manufacturerId | Long | 否 | 必须存在 | 厂商 ID（来自「厂商目录」下拉，`GET /api/manufacturer/options`）；传了则 `brand` 自动写成厂商名称 |
| brand | String | 否 | — | 品牌名称；**仅在未传 manufacturerId 时生效**（兼容未关联厂商的老数据） |
| series | String | 否 | — | 系列 |
| characterName | String | 否 | — | 角色名 |
| workId | Long | 否 | 必须存在 | 作品 ID（来自「作品目录及维护」下拉，`GET /api/acg/options`）；传 `null` 表示清空关联 |
| material | String | 否 | — | 材质，如 PVC/ABS |
| lengthCm | BigDecimal | 否 | 0~9999.9 | 长（cm） |
| widthCm | BigDecimal | 否 | 0~9999.9 | 宽（cm） |
| heightCm | BigDecimal | 否 | 0~9999.9 | 高（cm） |
| weightWithBox | Integer | **是** | > 0 | **带盒重量（g，克）**，含包装盒 |
| images | String[] | **是** | 3~4 张 | 图片 URL 列表，来自 `PRO-07` 上传返回 |
| status | Integer | 否 | 0/1，默认 1 | 状态 |
| retailPrice | BigDecimal | 否 | ≥ 0，最多 8 位整数 + 2 位小数 | **建议零售价（元）**；录单选择该商品时带出作为单价，成交价低于它需走低价审批；不填 / 传 `null` 表示未设参考价 |
| remark | String | 否 | — | 备注 |

> `images` 的元素必须是 `PRO-07` 返回的真实 URL（形如 `/uploads/products/...`）；前端务必使用自定义上传收集服务端返回的 URL，不要传 `blob:` 临时地址。

**出参 `Result<Long>`**：新增商品 id

```json
{ "code": 200, "message": "新增成功", "data": 10 }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限维护手办商品，请联系管理员或主管 | 执行级操作 |
| 1003 | 请填写商品名称 / 请填写带盒重量 / 请至少上传 3 张商品图片 / 商品图片需 3~4 张 | 入参校验 |
| 1003 | 带盒重量必须大于 0 | 重量为 0 或负数（Service 兜底） |
| 1003 | 商品图片需 3~4 张 | 图片数量越界（Service 兜底） |
| 1002 | SKU 已存在：{code} | 手填的 SKU 与其他商品重复（自动生成的不会触发） |
| 1001 | 所选厂商不存在或已被删除 | `manufacturerId` 查不到对应厂商 |
| 1001 | 所选作品不存在或已被删除 | `workId` 查不到对应作品 |

### PRO-04 编辑商品

`PUT /api/product/{id}` · 主管级及以上 · `FigureProductController#update`

**入参**

- Path：`id`（Long，必填）
- Body：同 `FigureProductSaveRequest`（§PRO-03），字段全量覆盖（含图片列表——传几张就存几张，仍需 3~4 张）
- `retailPrice` 不传或传 `null` 会清空已设的建议零售价（实体字段 `FieldStrategy.ALWAYS`）；要保留请把原值一起回传

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "保存成功" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限维护手办商品，请联系管理员或主管 | 执行级操作 |
| 1001 | 商品不存在或已被删除 | id 无效 |
| 1003 | 入参校验失败 | 同 PRO-03 |
| 1002 | 货号已存在：{code} | 改后与另一条记录撞货号（排除自身） |
| 1001 | 所选厂商不存在或已被删除 | `manufacturerId` 查不到对应厂商 |

### PRO-05 删除商品

`DELETE /api/product/{id}` · 主管级及以上 · `FigureProductController#delete`

逻辑删除，数据仍在库中（`deleted = 1`）。图片文件**不会被自动清理**（仅解除数据库关联）。

**入参（Path）**：`id`（Long，必填）

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "删除成功" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限删除手办商品，请联系管理员或主管 | 执行级操作 |
| 1001 | 商品不存在或已被删除 | id 无效 |

### PRO-06 启用 / 停用商品

`PUT /api/product/{id}/status` · 主管级及以上 · `FigureProductController#updateStatus`

**入参**

| 位置 | 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|---|
| Path | id | Long | 是 | 商品 ID |
| Query | status | Integer | 是 | `1` 启用 / `0` 停用 |

示例：`PUT /api/product/3/status?status=0`

**出参**：`code = 200`，`data` 省略

```json
{ "code": 200, "message": "状态已更新" }
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限修改手办商品状态，请联系管理员或主管 | 执行级操作 |
| 400 | 缺少必要参数：status | 未传 status |
| 1001 | 商品不存在或已被删除 | id 无效 |
| 1000 | 状态值只能是 0 或 1 | status 非 0/1 |

### PRO-07 上传商品图片

`POST /api/product/upload` · 登录用户（任意角色） · `FigureProductController#upload` · `Content-Type: multipart/form-data`

上传**单张**图片，返回可访问的 URL；前端收集到 3~4 个 URL 后随 `PRO-03/04` 的 `images` 提交。

**入参（Form-Data）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| file | MultipartFile | 是 | 单张图片；一次请求只传一张 |

**校验（不通过返回 `1003`）**

- 文件非空；
- content-type 为 `image/jpeg`、`image/png`、`image/gif`、`image/webp` 之一；
- 扩展名在白名单 `jpg/jpeg/png/gif/webp`；
- 大小不超过 `app.upload.max-size-mb`（默认 5 MB，全局 `spring.servlet.multipart` 另有上限）。

**出参 `Result<String>`**：图片 URL

```json
{ "code": 200, "message": "上传成功", "data": "/uploads/products/4cc0d380-c60d-4b54-a081-98ee8b9f9702.png" }
```

> 返回的 URL 为相对路径，前端拼接 `Base URL`（或经 Vite 代理 `/uploads` → 后端）即可访问。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 请先登录 / 登录已过期，请重新登录 / 当前账号不存在或已被删除 | 未登录或账号已删 |
| 1003 | 上传文件为空 / 图片过大，单张不可超过 5 MB / 仅支持 JPG / PNG / GIF / WEBP 图片 / 不支持的图片格式：{ext} | 上传校验失败 |
| 500 | 文件保存失败：{msg} | 落盘 IO 异常 |

---

## 9. 库存管理接口（仓库 / 货架 / 出入库记录 / 转储 / 手办库存列表）

本节的 WH-* 是「库存管理 → 仓库设置 → 库位管理」页面的仓库档案（`warehouse` 表），SHELF-* 是「货架管理」页面的货架档案（`shelf` 表）。两者构成 `仓库 → 货架 → 库位` 的层级，是后续入库、库位、库存业务的底座主数据，所以放在同一章节。

> 原「区域配置」页面（`area` 表 / AREA-* 接口）已下线：区域这一层不参与业务，货架直接挂在仓库下。老库中的 `area` 表与各表的 `area_id` 列已不再被代码读写，可按需再清理。

INB-* 是「出入库记录」页面的出入库单（`inbound_order` + `inbound_item`），STK-* 是「手办库存列表」页面的库存（`stock` 表），TR-* 是「转储」页面的库位间转移单（`transfer_order` + `transfer_item`）。

**一张单表两个方向**：`inbound_order.direction` 区分 `IN` 入库 / `OUT` 出库，因此 INB-* 的路径仍叫 `/api/inbound`（表名与历史调用方都在用这个名字），语义则统一为「出入库」。入库沿用两步（`D` 待入库 → 确认 → `C`），出库**一步生效**（保存即 `C` 并扣库存，只有作废）。

**货架在明细行上，一张单可以跨多个货架**：库存唯一键是 `(product_id, warehouse_id, shelf_id)`，同一款手办散落在多层货架上很常见，所以 `shelf_id` 落在 `inbound_item` 上（每行一个落点），`inbound_order.shelf_id` 退化为「整单同货架」的快照。这一点决定了：出库表单的顺序必须是「选仓库 → 选手办（按仓库聚合）→ 选这款手办所在的货架」，而不是先选一个库位再挑货。

**库存不是手工维护的数据**：入库单确认时按明细累加，已入库单作废时按明细回退；出库单保存时按库位均价结转成本并扣减，作废时按单据金额加回；转储走审批流（待审核 → 转储中 → 已转储），新建 / 审核阶段不动库存，**完成转储时**才在两端库位同时增减并生成两条台账；已转储作废时两端库位反向回滚。因此 STK-* 只有查询接口。

**仓库（`warehouse`）**：原先 12 条仓库写死在前端，现已落库；页面的查询 / 新增 / 编辑 / 删除全部走接口，操作后列表会立即重新拉取，反映库中最新数据。

**关键业务规则（后端强制）：**

- **仓库代码唯一**：`warehouseCode` 必填；在**未删除记录**中不可重复（`1002`）。删除为逻辑删除，删除后同一代码可以重新创建。
- **状态与类型取值**：`status` ∈ `A`/`C`/`D`（使用中 / 盘库中 / 停用中），`isReturn` ∈ `N`/`Y`（正常仓 / 退货仓）；非法值返回 `1003`。
- **排序**：按 `sortNo` 升序、同序按 `id` 升序。初始 12 条数据由 `WarehouseDataInitializer` 在表为空时写入，排序号 10/20/…。
- **权限**：查询 / 详情——任意登录用户；新增 / 编辑 / 删除 / 改状态——仅 ADMIN 或 MANAGER。

### 9.1 共享结构 `WarehouseVO`

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| warehouseCode | String | 仓库代码，如 `3101` |
| warehouseName | String | 仓库名称，如 `上海库` |
| warehouseAddress | String | 仓库地址，可空 |
| isReturn | String | `N` 正常仓 / `Y` 退货仓 |
| isReturnText | String | 后端翻译好的类型文案：正常仓 / 退货仓 |
| status | String | `A` 使用中 / `C` 盘库中 / `D` 停用中 |
| statusText | String | 后端翻译好的状态文案：使用中 / 盘库中 / 停用中 |
| remark | String | 备注，可空 |
| sortNo | Integer | 排序号，越小越靠前 |
| createTime | String | 创建时间（ISO-8601） |
| updateTime | String | 更新时间（ISO-8601） |

### WH-01 分页查询仓库

`GET /api/warehouse/page` · 登录用户 · `WarehouseController#page`

**入参（Query，`WarehouseQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 20 | 1~500 | 每页条数 |
| warehouseCode | String | 否 | — | 模糊 | 仓库代码模糊匹配 |
| warehouseName | String | 否 | — | 模糊 | 仓库名称模糊匹配 |
| isReturn | String | 否 | — | N/Y | 退货类型精确匹配 |
| status | String | 否 | — | A/C/D | 状态精确匹配 |

排序：`sortNo` 升序，同序按 `id` 升序。空字符串参数按「不筛选」处理。

**出参 `Result<PageResult<WarehouseVO>>`**：元素结构见 §9.1

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "records": [
      {
        "id": 1,
        "warehouseCode": "3101",
        "warehouseName": "上海库",
        "warehouseAddress": "上海市浦东新区新川路180号",
        "isReturn": "N",
        "isReturnText": "正常仓",
        "status": "A",
        "statusText": "使用中",
        "sortNo": 10,
        "createTime": "2026-11-05T07:31:38",
        "updateTime": "2026-11-05T07:31:38"
      }
    ],
    "total": 12,
    "page": 1,
    "size": 20,
    "pages": 1
  }
}
```

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 页码不能小于 1 / 每页条数不能超过 500 | 入参校验 |

### WH-02 仓库详情

`GET /api/warehouse/{id}` · 登录用户 · `WarehouseController#detail`

**出参**：`Result<WarehouseVO>`，结构见 §9.1

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1001 | 仓库不存在或已被删除 | id 无效或已逻辑删除 |

### WH-03 新增仓库

`POST /api/warehouse` · 主管级及以上 · `WarehouseController#create`

**入参（Body，`WarehouseSaveRequest`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| warehouseCode | String | 是 | — | ≤50；未删除记录中唯一 | 仓库代码 |
| warehouseName | String | 是 | — | ≤100 | 仓库名称 |
| warehouseAddress | String | 否 | — | ≤255 | 仓库地址 |
| isReturn | String | 否 | N | N/Y | 正常仓 / 退货仓 |
| status | String | 否 | A | A/C/D | 状态 |
| remark | String | 否 | — | ≤500 | 备注 |
| sortNo | Integer | 否 | 0 | — | 排序号 |

**出参**：`Result<Long>`，`data` 为新仓库 id

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限维护仓库，请联系管理员或主管 | 非 主管级及以上 |
| 1003 | 请填写仓库代码 / 请填写仓库名称 / 仓库状态只能是 A、C 或 D / 是否退货库只能是 N 或 Y | 校验失败 |
| 1002 | 仓库代码已存在：{code} | 代码重复（未删除记录中） |

### WH-04 编辑仓库

`PUT /api/warehouse/{id}` · 主管级及以上 · `WarehouseController#update`

入参与 WH-03 相同（全量覆盖）。`sortNo` 不传时保留原值，不会清零。

**出参**：`Result<Void>`

**错误码**：同 WH-03，另加 `1001 仓库不存在或已被删除`。

### WH-05 删除仓库

`DELETE /api/warehouse/{id}` · 主管级及以上 · `WarehouseController#delete`

逻辑删除：数据保留在库中，列表不再返回；删除后同一 `warehouseCode` 可以重新创建。

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限删除仓库，请联系管理员或主管 | 非 主管级及以上 |
| 1001 | 仓库不存在或已被删除 | id 无效或已删除 |
| 1000 | 仓库「上海库」下还有 3 个货架，请先删除货架 | 该仓库仍挂着未删除的货架 |

### WH-06 修改仓库状态

`PUT /api/warehouse/{id}/status?status=A` · 主管级及以上 · `WarehouseController#updateStatus`

**入参**：Query `status`，取值 `A` / `C` / `D`

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限修改仓库状态，请联系管理员或主管 | 非 主管级及以上 |
| 1003 | 仓库状态只能是 A、C 或 D | 非法状态值 |
| 1001 | 仓库不存在或已被删除 | id 无效或已删除 |

### 9.2 共享结构 `ShelfVO`

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| shelfCode | String | 货架编号，如 `01-1`；**同一仓库内**唯一 |
| warehouseId | Long | 所属仓库 ID（`warehouse.id`） |
| warehouseCode | String | 所属仓库代码，后端按 `warehouseId` 关联返回 |
| warehouseName | String | 所属仓库名称，后端按 `warehouseId` 关联返回 |
| location | String | 库位信息，如 `01区-1层`，可空 |
| status | String | `A` 正常 / `B` 维护中 / `D` 停用 |
| statusText | String | 后端翻译好的状态文案 |
| remark | String | 状态描述 / 备注，可空 |
| sortNo | Integer | 排序号，越小越靠前 |
| createTime | String | 创建时间（ISO-8601） |
| updateTime | String | 更新时间（ISO-8601） |

> 列表里 `warehouseCode` / `warehouseName` 是后端批量关联查出来的，前端不需要为每一行再请求一次仓库接口。

**关键业务规则（后端强制）：**

- **货架编号唯一范围 = 同一仓库 + 未删除**：`3101 上海库` 的 `01-1` 和 `3301 杭州库` 的 `01-1` 可以并存，同一仓库内重复返回 `1002`。删除是逻辑删除，删除后同仓库下该编号可以重建。
- **所属仓库必须存在**：`warehouseId` 必填且必须指向未删除的仓库，否则 `1001`。
- **状态取值**：`status` ∈ `A`/`B`/`D`（正常 / 维护中 / 停用）；非法值返回 `1003`。注意与仓库状态的 `C` 盘库中区分，两套状态独立。
- **排序**：按 `sortNo` 升序、同序按 `id` 升序。初始 3 条数据由 `ShelfDataInitializer` 在表为空时按仓库代码关联写入。
- **删除保护**：仓库下还有未删除货架时，`WH-05` 返回 `1000` 拦住，避免货架指向不存在的仓库。
- **权限**：查询 / 详情——任意登录用户；新增 / 编辑 / 删除 / 改状态——仅 ADMIN 或 MANAGER。

### SHELF-01 分页查询货架

`GET /api/shelf/page` · 登录用户 · `ShelfController#page`

**入参（Query，`ShelfQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 20 | 1~500 | 每页条数 |
| keyword | String | 否 | — | 模糊 | 同时匹配货架编号与库位信息 |
| warehouseId | Long | 否 | — | 精确 | 所属仓库 |
| status | String | 否 | — | 精确 | `A` / `B` / `D` |

**出参**：`Result<PageResult<ShelfVO>>`，元素结构见 §9.2

**示例**

```http
GET /api/shelf/page?page=1&size=10&keyword=01区&warehouseId=1
```

```json
{ "code": 200, "message": "操作成功", "data": {
  "records": [
    { "id": 1, "shelfCode": "01-1", "warehouseId": 1, "warehouseCode": "3101",
      "warehouseName": "上海库", "location": "01区-1层", "status": "A", "statusText": "正常",
      "remark": "存储大件手办", "sortNo": 10,
      "createTime": "2026-11-06T07:53:49", "updateTime": "2026-11-06T07:53:49" }
  ],
  "total": 2, "page": 1, "size": 10, "pages": 1
} }
```

**错误码**：`401` 未登录

### SHELF-02 货架详情

`GET /api/shelf/{id}` · 登录用户 · `ShelfController#detail`

**出参**：`Result<ShelfVO>`，结构见 §9.2

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1001 | 货架不存在或已被删除 | id 无效或已删除 |

### SHELF-03 新增货架

`POST /api/shelf` · 主管级及以上 · `ShelfController#create`

**入参（Body，`ShelfSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| shelfCode | String | 是 | ≤50 | 货架编号，同一仓库内唯一 |
| warehouseId | Long | 是 | 必须存在 | 所属仓库 |
| location | String | 否 | ≤100 | 库位信息 |
| status | String | 否 | `A`/`B`/`D`，默认 `A` | 货架状态 |
| remark | String | 否 | ≤255 | 状态描述 / 备注 |
| sortNo | Integer | 否 | — | 排序号，默认 0 |

**出参**：`Result<Long>`，新货架 ID

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限维护货架，请联系管理员或主管 | 执行级 |
| 1003 | 请填写货架编号 / 货架状态只能是 A、B 或 D | 参数校验失败 |
| 1001 | 所属仓库不存在或已被删除 | `warehouseId` 无效 |
| 1002 | 该仓库下货架编号已存在：01-1 | 同仓库编号重复 |

### SHELF-04 编辑货架

`PUT /api/shelf/{id}` · 主管级及以上 · `ShelfController#update`

入参同 SHELF-03（全量提交）。改 `warehouseId` 时会按新仓库重新校验编号唯一性，所以可以把货架「搬到」另一个仓库，只要目标仓库下没有同号货架。

**出参**：`Result<Void>`

**错误码**：同 SHELF-03，另加 `1001` 货架不存在或已被删除

### SHELF-05 删除货架

`DELETE /api/shelf/{id}` · 主管级及以上 · `ShelfController#delete`

逻辑删除：数据保留在库中，列表不再返回；删除后同仓库下该编号可以重新使用。

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限删除货架，请联系管理员或主管 | 非 主管级及以上 |
| 1001 | 货架不存在或已被删除 | id 无效或已删除 |

### SHELF-06 修改货架状态

`PUT /api/shelf/{id}/status?status=B` · 主管级及以上 · `ShelfController#updateStatus`

**入参**：Query `status`，取值 `A` / `B` / `D`

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限修改货架状态，请联系管理员或主管 | 非 主管级及以上 |
| 1003 | 货架状态只能是 A、B 或 D | 非法状态值 |
| 1001 | 货架不存在或已被删除 | id 无效或已删除 |

---

### 9.3 共享结构 `InboundOrderVO` / `InboundItemVO`

`InboundOrderVO`（列表 / 详情共用，列表不返回 `items`）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| inboundNo | String | 单号：入库 `RK…` / 出库 `CK…`；**未删除记录内唯一** |
| direction | String | `IN` 入库 / `OUT` 出库（见 §13.20） |
| directionText | String | 后端翻译好的方向文案：入库 / 出库 |
| inboundType | String | 入库方向：`P` 采购 / `R` 退货 / `T` 调拨 / `O` 其他；出库方向：`S` 销售 / `D` 报损 / `U` 领用 / `A` 盘点盘亏（见 §13.14 / §13.21） |
| inboundTypeText | String | 后端翻译好的类型文案 |
| warehouseId | Long | 仓库 ID（`warehouse.id`） |
| warehouseCode | String | 仓库代码，后端关联返回 |
| warehouseName | String | 仓库名称，后端关联返回 |
| shelfId | Long | **整单只涉及一个货架时**才有值（= 该货架 ID）；明细跨多个货架时为 `null`，货架看每行明细的 `shelfId` |
| shelfCode | String | 货架展示文案：单货架给编号（如 `01-3`）；多货架给「`01-3 等 2 个货架`」；无明细且主表无快照时不返回 |
| shelfCount | Integer | 本单涉及的**不同货架数**（按明细去重）；0 表示还没有明细 |
| supplierId | Long | 供应商目录 ID（`supplier.id`），可空；**出库方向恒为 `null`** |
| supplier | String | 供应商名称**快照**，可空；从目录选则写入目录当前名称，手填则原样保存；**出库方向恒为 `null`** |
| status | String | `D` 待入库 / `C` 已入库（出库为「已出库」）/ `X` 已作废（见 §13.15） |
| statusText | String | 后端翻译好的状态文案 |
| totalQuantity | Integer | 明细数量合计，**后端按明细重算** |
| totalAmount | BigDecimal | 明细金额合计，**后端按明细重算** |
| itemCount | Integer | 明细行数（几款手办） |
| productSummary | String | 手办摘要，如「初音未来 雪未来 1/7 手办 等 2 款」 |
| inboundTime | String | 入库时间（ISO-8601） |
| operator | String | 经办人，新增时默认当前登录用户姓名 |
| remark | String | 备注，可空；出库单在这里记「出库原因 / 去向」 |
| transferId | Long | 来源转储单 ID；**不为空说明这行由转储自动生成**，只能到 TR-06 作废整张转储单 |
| createTime / updateTime | String | 审计时间（ISO-8601） |
| items | `InboundItemVO[]` | **仅详情接口返回**，列表不返回 |

`InboundItemVO`（明细）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| productId | Long | 手办商品 ID（`figure_product.id`） |
| productName | String | 手办名称**快照**，手办改名后历史单仍显示当时的名字 |
| productCode | String | 货号快照，可空 |
| shelfId | Long | **本行库存所在的货架** ID，可空（空 = 该仓库「未指定货架」那一层）；同款手办可以拆成两行放在不同货架 |
| shelfCode | String | 本行货架编号，如 `01-4`；`shelfId` 为空时不返回 |
| quantity | Integer | 入库 / 出库数量 |
| unitPrice | BigDecimal | 入库时是手填单价（可空表示不计金额）；**出库时由后端按源库位加权均价回填，请求里传了也会被覆盖** |
| amount | BigDecimal | 小计 = 数量 × 单价，后端计算 |
| remark | String | 明细备注，可空 |
| sortNo | Integer | 排序号 |

`InboundSummaryVO`（统计卡）

| 字段 | 类型 | 说明 |
|---|---|---|
| pendingCount | Long | 待入库单数（全量，不受月份限制） |
| monthOrderCount | Long | 本月已入库单数（`inboundTime` 落在当前自然月且状态为 `C`，只看 `direction=IN`） |
| monthQuantity | Long | 本月已入库件数（明细数量合计） |
| monthAmount | BigDecimal | 本月已入库金额（按入库单价累计） |
| monthOutboundCount | Long | 本月已出库单数（`direction=OUT` 且状态 `C`） |
| monthOutboundQuantity | Long | 本月已出库件数 |
| monthOutboundAmount | BigDecimal | 本月已出库成本（按源库位加权均价结转，**不是售价** —— 出库单上本来就没有售价） |

**关键业务规则（后端强制）：**

- **单号**：`inboundNo` 留空时后端按方向生成 —— 入库 `RK + yyyyMMdd + 4 位序号`（如 `RK202611070001`）、出库 `CK + …`（如 `CK202611100001`）；当天从 `0001` 递增、撞号自动往后找；手填则在未删除记录内唯一，重复返回 `1002`。
- **方向与类型必须匹配**：`direction=IN` 时 `inboundType` 只能取 `P`/`R`/`T`/`O`，`direction=OUT` 时只能取 `S`/`D`/`U`/`A`，否则 `1003`。`T` 两个方向都有（调拨入库 / 调拨出库），但**出库侧的 `T` 只由转储内部生成，不接受前端传入**（`OutboundType.isValid` 只认四项）。
- **仓库 / 货架**：`warehouseId` 必填且必须未删除（否则 `1001`）。货架**按明细行各自指定**（`items[].shelfId`）——它才是这一行库存的落点，所以**一张单可以同时涉及多个货架**。填了就必须存在且与 `warehouseId` 同仓库，否则 `1001` / `1003`；行内不填时回退表头 `shelfId`，表头也没填就落到该仓库「未指定货架」那一层（`stock.shelf_id IS NULL` 的库存行）。
- **表头 `shelfId` 只是快捷写法**：整单都在同一货架时可以只在表头写一次，明细不必重复；一旦明细各行货架不一致，后端把表头**自动写成 `null`**（它是快照字段，不是唯一事实来源）。出参同时给 `shelfCount`（涉及几个货架）与拼好的 `shelfCode`（`01-3` 或 `01-3 等 2 个货架`），列表可直接展示。
- **供应商优先取目录**：传了 `supplierId` 就按目录取名称写入 `supplier` 快照（请求里的 `supplier` 被忽略），目录不存在返回 `1001`；只传 `supplier` 不传 `supplierId` 时按自由文本存，用于「漫展现场 / 逛街顺手买」这类不入目录的一次性来源。出库方向两者都清 `null`。
- **明细**：至少一条（空数组返回 `1003`）；判重键是「**货架 + 手办**」——同一货架上的同一款手办只能出现一次（重复返回 `1003`），但同一款手办**可以从不同货架各提一行**（01-4 出 2 件、01-3 出 6 件是合法的两行）；`quantity` 必须 ≥ 1（`1003`）；`unitPrice` 可空、不可为负。
- **合计不信任前端**：`totalQuantity` / `totalAmount` / `amount` 全部由后端按明细重算，请求里传了也会被忽略。
- **入库状态流转**：`D` 待入库 →（INB-08 确认）→ `C` 已入库；`D` / `C` →（INB-09 作废）→ `X`。**只有 `D` 可编辑 / 删除**（否则 `1000`）；`C` 不能重复确认；`X` 不能确认、不能再作废。
- **出库一步生效**：`POST` 时直接校验所选库位库存并扣减、状态落 `C`（`statusText` 为「已出库」），**没有草稿态，因此也不支持编辑 / 删除**（填错只能作废重开，调用 INB-06 / INB-07 返回 `1000`）。出库单的 `unitPrice` / `amount` 由后端按**源库位加权均价**结转。
- **出库只认现有库存**：明细的 `productId` 必须在**该行货架**（`productId + warehouseId + shelfId`）上有库存（否则 `1001`）；同一款手办分散在多个货架时必须分行写、每行对准各自货架，不能靠一行跨货架扣；商品档案已下架但库存还在的款式仍可出库（名称 / 货号取库存快照），方便清仓。
- **成本结转不留下零头**：整行出完直接带走该行全部成本，出部分时按 `成本 × 出库数 / 在库数` 保留 2 位；作废时按单据上记的金额原样加回（不是按当时均价重算）。
- **部分更新保护**：确认 / 作废只更新 `status`（必要时补 `inboundTime`），不会改动供应商、货架、备注等其他字段。
- **库存联动**：库存增减**逐行定位**（`productId + warehouseId + 该行 shelfId`）。确认入库按明细累加 `stock`；已入库单作废按明细回退；出库保存按行内库位均价扣减、作废按单据金额加回。库存写失败则单据一并回滚。
- **转储台账只读**：`transferId` 不为空的记录由 TR-08「完成转储」自动生成（`ZZ…-OUT` / `ZZ…-IN` 两条），不能单独编辑 / 删除 / 作废，调用返回 `1000` 并提示到转储页处理。
- **权限**：查询 / 详情 / 统计 / 字典——任意登录用户；新增 / 编辑 / 删除 / 确认 / 作废——主管级及以上（ADMIN / GM / 各部门主管）。
- **初始数据**：`InboundDataInitializer` 在出入库单表为空时写入 6 条演示单（4 条入库 + 2 条出库，含货架关联），依赖仓库(5)→货架(20)→手办(30) 的初始化顺序；出库种子必须晚于入库，否则库里没货可出。

### INB-01 分页查询出入库单

`GET /api/inbound/page` · 登录用户 · `InboundController#page`

**入参（Query，`InboundQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| keyword | String | 否 | — | 模糊 | 同时匹配单号 / 供应商 / 经办人 / **明细里的手办名称** |
| direction | String | 否 | — | `IN` / `OUT` | 只看入库 / 只看出库，不传看全部（见 §13.20） |
| warehouseId | Long | 否 | — | 精确 | 仓库 |
| status | String | 否 | — | 精确 | `D` / `C` / `X` |
| inboundType | String | 否 | — | 精确 | 入库 `P`/`R`/`T`/`O`，出库 `S`/`D`/`U`/`A` |
| startDate | String | 否 | — | `yyyy-MM-dd` | 单据时间起，**含当天** |
| endDate | String | 否 | — | `yyyy-MM-dd` | 单据时间止，**含当天**（内部按次日 00:00 开区间） |

**出参**：`PageResult<InboundOrderVO>`，按 `inboundTime` 倒序、同时间按 `id` 倒序；**不含 `items`**。

**示例**

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "records": [
      {
        "id": 3,
        "inboundNo": "RK202611070003",
        "direction": "IN",
        "directionText": "入库",
        "inboundType": "P",
        "inboundTypeText": "采购入库",
        "warehouseId": 1,
        "warehouseCode": "3101",
        "warehouseName": "上海库",
        "shelfId": 1,
        "shelfCode": "01-1",
        "shelfCount": 1,
        "supplier": "ALTER 官方渠道",
        "status": "D",
        "statusText": "待入库",
        "totalQuantity": 14,
        "totalAmount": 5540.00,
        "itemCount": 2,
        "productSummary": "鏈鋸人 帕瓦 1/7 手办 等 2 款",
        "inboundTime": "2026-11-07T10:30:00",
        "operator": "系统管理员"
      }
    ],
    "total": 4,
    "page": 1,
    "size": 10,
    "pages": 1
  }
}
```

> 关键字命中手办名称时，后端先按 `inbound_item.product_name` 反查出单号，再与主表字段做 OR，不会漏掉「只记得手办名、不记得单号」的查询。

**错误码**：`401` 未登录。

### INB-02 出入库单详情

`GET /api/inbound/{id}` · 登录用户 · `InboundController#detail`

**出参**：`InboundOrderVO`，额外带 `items`（按 `sortNo`、`id` 升序）。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1001 | 单据不存在或已被删除 | id 无效或已删除 |

### INB-03 出入库统计

`GET /api/inbound/summary` · 登录用户 · `InboundController#summary`

**出参**

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "pendingCount": 1,
    "monthOrderCount": 2,
    "monthQuantity": 27,
    "monthAmount": 7960.00,
    "monthOutboundCount": 3,
    "monthOutboundQuantity": 9,
    "monthOutboundAmount": 2480.00
  }
}
```

> 「本月」= 当前自然月，只统计状态为 `C` 且 `inboundTime` 落在本月的单据，按 `direction` 分成入库 / 出库两组；`pendingCount` 是全量待入库，避免待办被月份切掉。作废单（`X`）不计入任何一组，避免「转错了再作废」把统计冲高。

**错误码**：`401`。

### INB-04 方向 / 类型 / 状态字典

`GET /api/inbound/dicts` · 登录用户 · `InboundController#dicts`

**出参**

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "directions": [
      { "code": "IN", "label": "入库" },
      { "code": "OUT", "label": "出库" }
    ],
    "types": [
      { "code": "P", "label": "采购入库" },
      { "code": "R", "label": "退货入库" },
      { "code": "T", "label": "调拨入库" },
      { "code": "O", "label": "其他入库" }
    ],
    "outboundTypes": [
      { "code": "S", "label": "销售出库" },
      { "code": "D", "label": "报损出库" },
      { "code": "U", "label": "领用出库" },
      { "code": "A", "label": "盘点盘亏" }
    ],
    "statuses": [
      { "code": "D", "label": "待入库" },
      { "code": "C", "label": "已入库" },
      { "code": "X", "label": "已作废" }
    ],
    "outboundStatuses": [
      { "code": "D", "label": "待出库" },
      { "code": "C", "label": "已出库" },
      { "code": "X", "label": "已作废" }
    ]
  }
}
```

> `outboundTypes` **不含 `T`（调拨出库）** —— 那个值只由转储自动生成，不开放手工选择；`outboundStatuses` 里的 `D` 是历史遗留占位，出库没有草稿态，前端下拉会过滤掉它。

**错误码**：`401`。

### INB-05 新增出入库单

`POST /api/inbound` · 主管级及以上 · `InboundController#create`

**入参（Body，`InboundSaveRequest`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| inboundNo | String | 否 | 自动生成 | ≤50，未删除内唯一 | 留空按方向生成：入库 `RK + 日期 + 序号`、出库 `CK + 日期 + 序号` |
| direction | String | 否 | `IN` | `IN` / `OUT` | 方向；不传按入库处理（见 §13.20） |
| inboundType | String | 是 | 入库 `P` / 出库 `S` | `^[A-Z]$`，且须与方向匹配 | 入库 `P`/`R`/`T`/`O`；出库 `S`/`D`/`U`/`A` |
| warehouseId | Long | **是** | — | 必须存在 | 仓库（出库即发货仓） |
| shelfId | Long | 否 | — | 须与仓库一致 | **表头快捷写法**：整单同货架时写一次，明细可省略；明细各自带 `shelfId` 时以明细为准，多货架时后端自动写 `null`。都为空 = 该仓库「未指定货架」那一层 |
| supplierId | Long | 否 | — | 必须存在 | 从供应商目录选（SUP-04）；传了则以目录名称为准写入 `supplier` 快照 |
| supplier | String | 否 | — | ≤100 | 供应商名称；**只在 `supplierId` 为空时生效**，作为不入目录的临时来源；出库方向会被忽略并落 `null` |
| inboundTime | String | 否 | 当前时间 | ISO-8601 | 单据时间 |
| operator | String | 否 | 当前登录用户姓名 | ≤50 | 经办人 |
| remark | String | 否 | — | ≤500 | 备注 |
| items | `InboundItemRequest[]` | **是** | — | 至少 1 条 | 手办明细 |

`InboundItemRequest`：`productId`（**必填**；入库须商品档案存在，出库须该行货架上有库存）、`shelfId`（**建议必填**；本行库存所在货架，不填回退表头，表头也没有则落「未指定货架」那一层）、`quantity`（**必填**，≥1）、`unitPrice`（可选，≥0；出库忽略，后端按库位均价结转）、`remark`（可选，≤255）。

> **一款手办散在多个货架时**：拆成多行提交，每行一个 `shelfId`，前端不要再按手办合并。

**出参**：`Result<Long>`，`data` 为新单 id。

**状态取决于方向**：`direction=IN` 落 `D` 待入库（还要再确认才动库存）；`direction=OUT` 落 `C` 已出库，**保存即扣库存**。

**示例请求**

入库：

```json
{
  "direction": "IN",
  "inboundType": "P",
  "warehouseId": 1,
  "shelfId": 1,
  "supplierId": 1,
  "inboundTime": "2026-11-07T10:30:00",
  "operator": "系统管理员",
  "remark": "双十一预热备货",
  "items": [
    { "productId": 1, "quantity": 5, "unitPrice": 520.00, "remark": "冬季限定款" },
    { "productId": 3, "quantity": 20, "unitPrice": 180.00 }
  ]
}
```

> 上面走的是「从供应商目录选」的主路径。不入目录的一次性来源改成 `"supplier": "上海漫展现场"`（不传 `supplierId`）即可，两者不要同时传。

出库（同一款手办从两个货架各取一件；库存不足会整单回滚）：

```json
{
  "direction": "OUT",
  "inboundType": "S",
  "warehouseId": 1,
  "inboundTime": "2026-11-10T09:15:00",
  "remark": "客户拆单发货，两箱分别从 01-4 / 01-3 取货",
  "items": [
    { "productId": 7, "shelfId": 4,  "quantity": 2 },
    { "productId": 7, "shelfId": 3,  "quantity": 6 },
    { "productId": 1, "shelfId": 18, "quantity": 1 }
  ]
}
```

> 上面 `productId=7` 出现两次是**合法**的（不同货架各一行）。合成一行 `quantity=8` 会被拒 —— 单行只扣一个货架，01-4 只有 2 件，改不动 01-3 的库存。整单只涉及一个货架时，可以省掉明细里的 `shelfId`、只在表头写一次（见上面的入库示例）。

> `inboundTime` 用 ISO-8601（`yyyy-MM-ddTHH:mm:ss`）。传 `yyyy-MM-dd HH:mm:ss`（空格分隔）会被 Jackson 判为请求体格式错误，返回 `400 请求体格式不正确`。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限维护出入库记录，请联系管理员或主管 | 执行级账号 |
| 400 | 请求体格式不正确 | 字段类型 / 时间格式不合法 |
| 1003 | 请至少添加一条手办明细 | `items` 为空 |
| 1003 | 入库数量必须大于 0 | `quantity` < 1（或参数校验 `400`） |
| 1003 | 同一货架上的同一款手办只能出现一次；要从另一个货架出货请另起一行 | 明细里 `productId + shelfId` 重复 |
| 1003 | 出库类型只能是 [S, D, U, A] | 出库方向传了入库类型 |
| 1001 | 仓库不存在或已被删除 | `warehouseId` 无效 |
| 1001 | 供应商不存在或已被删除 | `supplierId` 无效 / 已删除 |
| 1001 | 货架不存在或已被删除，请重新选择 | 行内 / 表头 `shelfId` 无效 |
| 1003 | 货架 01-3 不属于该仓库，请重新选择 | 货架与仓库不一致 |
| 1001 | 手办不存在或已被删除，请重新选择 | 入库方向 `productId` 无效 |
| 1001 | 所选货位没有这款手办的库存，请重新选择（productId=…） | 出库方向该行货架上无此货 |
| 1000 | 「xxx」在货架 01-4 只有 2 件，不够出库 8 件 | 出库数量超该行货架库存（整单回滚） |
| 1002 | 单号已存在：RK2026… / CK2026… | 手填单号重复 |

### INB-06 编辑出入库单

`PUT /api/inbound/{id}` · 主管级及以上 · `InboundController#update`

**入参**：`id` + `InboundSaveRequest`（同 INB-05）。

**规则**

- **仅入库方向的 `D` 待入库可编辑**；出库单保存时已扣库存，调用返回 `1000`「出库单保存时已扣减库存，不支持编辑；填错了请作废后重新开单」；`C` / `X` 同样返回 `1000`。
- **不支持把入库单改成出库单**：方向以库里那条记录为准，请求里的 `direction` 不参与更新。
- 明细**整体替换**：先逻辑删除旧明细再插入提交的明细，保证明细与提交内容完全一致。
- `inboundNo` 留空时沿用原单号；`inboundTime` 留空时沿用原时间；`operator` 留空时**沿用原经办人**（不要因为编辑把责任人抹掉）。
- **表头 `shelfId` 由明细反推**：编辑时后端按新明细重算——整单同货架写该货架，跨货架或无明细写 `null`，请求里的表头 `shelfId` 只在明细行没带货架时充当兜底。`supplier` / `remark` 传 `null` 或空串会真正清空（实体上标了 `FieldStrategy.ALWAYS`）。

**出参**：`Result<Void>`

**错误码**：同 INB-05，另加

| code | message | 场景 |
|---|---|---|
| 1000 | 只有「待入库」的单据可以编辑，当前状态：已出库 | 非草稿 |
| 1000 | 出库单保存时已扣减库存，不支持编辑；填错了请作废后重新开单 | `direction=OUT` |
| 1000 | 该记录由转储单自动生成，不能编辑，请到「转储」页面操作整张转储单 | `transferId` 非空 |
| 1001 | 单据不存在或已被删除 | id 无效 |

### INB-07 删除出入库单

`DELETE /api/inbound/{id}` · 主管级及以上 · `InboundController#delete`

**规则**：仅入库方向的 `D` 待入库可删（出库单已生效、只能作废，返回 `1000`）；逻辑删除主表 + 明细一起删，列表不再显示但数据留在库里。

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限删除出入库单，请联系管理员或主管 | 执行级账号 |
| 1000 | 只有「待入库」的单据可以删除，当前状态：已入库 | 非草稿 |
| 1000 | 出库单保存时已扣减库存，不支持删除；填错了请作废后重新开单 | `direction=OUT` |
| 1001 | 单据不存在或已被删除 | id 无效 |

### INB-08 确认入库

`PUT /api/inbound/{id}/confirm` · 主管级及以上 · `InboundController#confirm`

**规则**：`D` → `C`；只改状态列（若 `inboundTime` 为空则补当前时间），**不会清空供应商 / 货架 / 备注**；没有明细时返回 `1000`。**出库单没有这一步** —— 保存时已经生效，调用返回 `1000`「出库单在保存时已经扣减库存，不需要再确认」。

**同时累加库存**（同一事务）：按明细把 `数量` 累加到 `stock` 表「同手办 + 同仓库 + 同货架」那一行，没有就新建一行；成本按 `数量 × 单价` 累加到该行的 `total_cost`（单价为空时按现有均价折算，避免只加数量不加成本把均价冲低）。库存写失败则单据状态一并回滚。

**出参**：`Result<Void>`，`message` 为「已确认入库」

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限确认入库，请联系管理员或主管 | 执行级账号 |
| 1000 | 只有「待入库」的单据可以确认，当前状态：已入库 | 非草稿（含已作废） |
| 1000 | 该入库单没有手办明细，不能确认入库 | 明细为空 |
| 1001 | 入库单不存在或已被删除 | id 无效 |

### INB-09 作废出入库单

`PUT /api/inbound/{id}/cancel` · 主管级及以上 · `InboundController#cancel`

**规则**：`D` / `C` → `X`；同样只改状态列。已作废重复调用返回 `1000`。

**已生效单作废会回退库存**，按方向分开处理：

- **入库 `C`**：按明细从 `stock` 里扣掉对应数量和成本（按明细单价冲销，和当初累加的是同一笔钱）；扣到 0 件的库存行直接逻辑删除，不留下空行。
- **出库 `C`**：按单据上记的 `unitPrice` / `amount` 原样加回源库位，**不按当前均价重算** —— 中间入过货的话均价已经变了，按旧价回滚账才对得上。目标库位没有这一行就新建。
- **入库 `D` 草稿**：从未加过库存，只改状态。

**转储生成的台账不能在这里作废**：`transferId` 不为空时返回 `1000`「该记录由转储单自动生成，请到「转储」页面作废整张转储单」。

**出参**：`Result<Void>`，`message` 为「已作废」

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限作废出入库单，请联系管理员或主管 | 执行级账号 |
| 1000 | 该单据已经作废，无需重复操作 | 状态已是 `X` |
| 1000 | 该记录由转储单自动生成，请到「转储」页面作废整张转储单 | `transferId` 非空 |
| 1001 | 单据不存在或已被删除 | id 无效 |

### 9.4 共享结构 `StockVO` / `StockLocationVO` / `StockSummaryVO`

**`StockVO`（列表行 = 一款手办的库存汇总）**

| 字段 | 类型 | 说明 |
|---|---|---|
| productId | Long | 手办商品 ID |
| productName | String | 手办名称（商品还在时取档案当前值，已下架时取入库快照） |
| productCode | String | 货号 / SKU，未填为空 |
| brand | String | 品牌名称 |
| imageUrl | String | 首图 URL，商品已下架时为空 |
| productDeleted | Boolean | 商品是否已逻辑删除（下架） |
| productStatus | Integer | 商品状态：1 在售 / 0 停用；已下架时为 null |
| productStatusText | String | 在售 / 已停用 / 已下架 |
| totalQuantity | Integer | 在库件数合计 |
| totalAmount | BigDecimal | 库存金额合计（成本总额） |
| avgCost | BigDecimal | 均价 = 金额 / 件数，仅供展示 |
| locationCount | Integer | 分布在几个库位 |
| lastInboundTime | LocalDateTime | 最近一次入库时间 |
| inStockDays | Integer | **在库时间（天）** = 今天 − 最近入库日期（自然日差，最小 0）；`lastInboundTime` 为空时为 `null`（前端显示「—」）。用于识别周转慢的货 |

**`StockLocationVO`（库位明细）**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 库存行 ID |
| warehouseId / warehouseCode / warehouseName | Long / String / String | 仓库；仓库被删时只有 id |
| shelfId / shelfCode / shelfLocation | Long / String / String | 货架编号与库位描述（如 `01区-1层`） |
| quantity | Integer | 该库位在库件数 |
| avgCost | BigDecimal | 该库位均价 |
| amount | BigDecimal | 该库位库存金额 |
| lastInboundTime | LocalDateTime | 该库位最近入库时间 |
| inStockDays | Integer | 该库位在库时间（天），口径同上；入库时间为空时为 `null` |

**`StockSummaryVO`**：`skuCount`（在库款式数）/ `totalQuantity`（在库总件数）/ `totalAmount`（库存总金额）/ `warehouseCount`（涉及仓库数）/ `locationCount`（占用库位数）。

### STK-01 分页查询库存

`GET /api/stock/page` · 登录用户 · `StockController#page`

**入参 `StockQuery`**

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| page | Integer | 否 | 1 | 页码 |
| size | Integer | 否 | 10 | 每页条数，上限 200 |
| keyword | String | 否 | — | 模糊匹配手办名称 / 货号 / 品牌 |
| warehouseId | Long | 否 | — | 只看某个仓库的库存 |
| sortBy | String | 否 | QUANTITY | `QUANTITY` 件数降序 / `AMOUNT` 金额降序 / `RECENT` 最近入库优先 / `OLDEST` 在库最久优先（`lastInboundTime` 升序，无入库时间排最后）/ `NAME` 名称升序 |

**规则**

- 只统计 `quantity > 0` 的库存行；按 `product_id` 聚合（`SUM(quantity)` / `SUM(total_cost)` / `COUNT(*)` 作为库位数）。
- 排序与分页在服务端内存里完成：聚合行的排序键是聚合后的别名，统一放 Java 里处理，避免 SQL 别名与关联商品字段混用。
- 商品还在时名称 / 货号 / 品牌 / 图片以**商品档案的当前值**为准（厂商改名后自动同步）；商品已被逻辑删除时退回入库快照，并置 `productDeleted=true`。
- `inStockDays`（在库时间，天）由后端按「今天 − 最近入库日期」直接算好下发，只按日期相减、不看时分秒；同款多库位时取聚合后的 `lastInboundTime`（`MAX(last_inbound_time)`）作基数；入库时间缺失返回 `null`，异常的未来时间按 0 天处理。前端据此展示「N 天」并按 30 天 / 90 天着色（不改库表、无定时任务）。

**出参**：`Result<PageResult<StockVO>>`

**错误码**：`401`（未登录）、`1003`（`page < 1` 或 `size` 超范围）。

### STK-02 库存统计

`GET /api/stock/summary` · 登录用户 · `StockController#summary`

**出参**：`Result<StockSummaryVO>`，与列表同口径（只算 `quantity > 0`）。

### STK-03 手办的库位明细

`GET /api/stock/{productId}/locations` · 登录用户 · `StockController#locations`

**规则**：返回该手办在各仓库 / 货架上的库存行，按仓库 ID、货架 ID 升序；数量为 0 的行不返回；手办没有任何库存时返回空数组（不报 404）。每行同样带 `inStockDays`（该库位口径：今天 − 该行 `lastInboundTime` 日期）。

**出参**：`Result<StockLocationVO[]>`

**错误码**：`401`（未登录）。

### STK-04 某仓库（可指定货架）的库存行

`GET /api/stock/rows` · 登录用户 · `StockController#rows`

**用途**：出库单与转储单的明细选择器用它。与 STK-03 的分工是方向相反 ——

- STK-03「已知手办，看它在哪些库位」；
- STK-04「已知库位，看这里有哪些手办」。

出库 / 转储必须先选仓库，再从该仓库**实际有货**的清单里挑，这样商品档案已下架、但库存还在的款式也能正常出库清仓，不会因为「商品不存在」被挡在门外。

出库单第二步是「选手办 → 再选这款手办所在的货架」，所以前端**先不带 `shelfId`** 拿该仓库全部库存行，按 `productId` 聚合成「N 个货架 · 共 M 件」给手办下拉；选中手办后，再从这个产品名下的行里列出可选货架与各自件数。转储是单库位操作，可以直接带 `shelfId` 精确到一层。

**入参（Query）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| warehouseId | Long | **是** | 仓库 ID |
| shelfId | Long | 否 | 货架 ID；**不传 = 返回该仓库下全部货架的库存行**（按手办跨货架汇总用），传了就只看该货架 |
| keyword | String | 否 | 模糊匹配手办名称 / 货号 |

**`StockRowVO`**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 库存行 ID（`stock.id`） |
| productId | Long | 手办商品 ID |
| productName | String | 手办名称（商品已下架时取库存快照） |
| productCode | String | 货号，可空 |
| brand | String | 品牌快照，可空 |
| warehouseId / warehouseName | Long / String | 仓库 |
| shelfId / shelfCode | Long / String | 货架，可空 |
| quantity | Integer | 在库件数，即出库 / 转储的数量上限 |
| avgCost | BigDecimal | 加权平均成本，出库与转储按这个结转 |
| amount | BigDecimal | 库存金额 = 数量 × 均价 |
| productOffline | Boolean | 商品档案已下架，但库存还在 |

**规则**：只返回 `quantity > 0` 的行；按手办名称升序。仓库不存在返回 `1001`；货架不属于该仓库返回 `1003`。

### 9.5 共享结构 `TransferOrderVO` / `TransferItemVO` / `TransferSummaryVO`

**`TransferOrderVO`（转储单）**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| transferNo | String | 转储单号，如 `ZZ202611100001`；**未删除记录内唯一** |
| fromWarehouseId / fromWarehouseName / fromWarehouseCode | Long / String / String | 源仓库 |
| fromShelfId / fromShelfCode | Long / String | 源货架，可空 |
| toWarehouseId / toWarehouseName / toWarehouseCode | Long / String / String | 目标仓库 |
| toShelfId / toShelfCode | Long / String | 目标货架，可空 |
| status | String | `W` 待审核 / `A` 转储中 / `C` 已转储 / `R` 已驳回 / `X` 已作废（见 §13.22） |
| statusText | String | 后端翻译好的状态文案 |
| totalQuantity | Integer | 明细件数合计，**后端按明细重算** |
| totalCost | BigDecimal | 明细成本合计：待审核 / 转储中为按源库位当前加权均价的**预估**，完成转储时按实际均价重算落库 |
| itemCount | Integer | 明细行数（几款手办） |
| productSummary | String | 手办摘要，如「初音未来 雪未来 1/7 手办 等 2 款」 |
| transferTime | String | 转储（申请）时间（ISO-8601） |
| operator | String | 经办人 / 申请人，新建时默认当前登录用户姓名 |
| remark | String | 转储原因，可空 |
| approveUserId | Long | 审核人 ID；审核后才有值（通过或驳回），待审核为 `null` |
| approveUserName | String | 审核人姓名快照 |
| approveTime | String | 审核时间（ISO-8601） |
| approveRemark | String | 审核意见 / 驳回原因（驳回必填） |
| completeUserId | Long | 完成转储操作人 ID；仅完成转储后有值 |
| completeUserName | String | 完成转储操作人姓名快照 |
| completeTime | String | 完成转储时间（ISO-8601），即真正搬库存并生成台账的时间 |
| createTime / updateTime | String | 审计时间（ISO-8601） |
| items | `TransferItemVO[]` | **仅详情接口返回**，列表不返回 |

**`TransferItemVO`（明细）**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| productId | Long | 手办商品 ID |
| productName | String | 手办名称**快照** |
| productCode | String | 货号快照，可空 |
| quantity | Integer | 转储数量 |
| unitCost | BigDecimal | 成本单价：待审核 / 转储中为**预估**（源库位当前加权均价），完成转储时按实际均价回填 |
| amount | BigDecimal | 小计成本 = 数量 × 单位成本；同样在完成时按实际均价重算 |
| remark | String | 明细备注，可空 |
| sortNo | Integer | 排序号 |

**`TransferSummaryVO`（统计卡）**：`totalCount`（转储单总数，全量含已作废）/ `pendingCount`（待审核单数）/ `inTransitCount`（转储中单数）/ `monthCount`（本月已完成转储单数）/ `monthQuantity`（本月已完成转储件数）/ `monthCost`（本月已完成转储成本）。

> `month*` 只算 `status = C` 且 `completeTime` 落在当前自然月的单据（旧数据 `completeTime` 为空时回退看 `transferTime`），待审核 / 转储中 / 已驳回 / 已作废均不计入 —— 否则「还在审批」「转错了再作废」会把本月统计冲高。

**关键业务规则（后端强制）：**

- **审批流状态机**：`W 待审核 → A 转储中 → C 已转储`；`W → R 已驳回`（终态，驳回必须填原因）；`W` 不能直接完成（`1000`）也不能直接作废（先审核）；`A` 可直接作废 `X`（不动库存、不写台账）；`C` 可作废 `X`（双向回滚 + 台账置 X）；`R` / `X` 为终态，再操作返回 `1000`。状态流转都用「带原状态条件的更新」防并发，撞车返回 `1000`「转储单状态已变化，请刷新后重试」。
- **新建只落申请**：新建（TR-05）状态固定 `W`，只做只读库存校验与成本预估，**不动库存、不生成台账**；主管级及以上审核（TR-07）时再次只读校验源库位库存，通过 / 驳回都**不动库存、不生成台账**；只有「转储完成」（TR-08）才真正扣减源库位、增加目标库位并写两条台账。
- **成本预估 → 实际结转**：新建 / 审核通过时按源库位当前加权均价预估 `unitCost / amount / totalCost`；完成转储时按实际均价重算并落库明细与整单合计；整行转完直接带走该行全部成本，转部分时按比例保留 2 位，避免除不尽挂几分钱在空行上。
- **单号**：`transferNo` 留空时后端按 `ZZ + yyyyMMdd + 4 位序号` 自动生成（如 `ZZ202611100001`），当天从 `0001` 递增、撞号自动往后找；手填则在未删除记录内唯一，重复返回 `1002`。
- **源与目标必须不同**：同一仓库 + 同一货架（含都为空的「未指定货架」）会被挡下，返回 `1003`。
- **仓库 / 货架校验**：源与目标仓库都必须存在（`1001`）；货架可空，填了就必须属于对应仓库（`1001` / `1003`）。
- **明细**：至少一条（`1003`）；同一张单里同一款手办只能出现一次（`1003`）；`quantity` ≥ 1（`1003`）；每款手办在源库位必须有足够库存，否则返回 `1000`「「xxx」在源库位只有 N 件，不够转储 M 件」（新建 / 审核阶段拦下不落库，完成阶段整单回滚、状态退回 A）。
- **库存与台账只在完成时变动**：TR-08 完成后按实际均价扣减源库位、增加目标库位，并往 `inbound_order` 写 `ZZ…-OUT` / `ZZ…-IN` 两条只读记录（`direction=OUT` / `IN`，`inboundType=T`，`transferId` 指向本单，`inboundTime` = 完成时间），让「出入库记录」页一屏看到全部库存变动。这两条不能单独改 / 删 / 作废，作废要走 TR-06 整单作废。
- **转储保留「最近入库时间」**：转储只是库内移库，不算新的入库，库位明细的「最近入库 / 在库时间」不因转储消失。完成时目标库位若新建库存行，沿用源库位库存行的 `stock.last_inbound_time`；目标行已存在且有值则保持原值（历史空值才补源库位的）。源库位的最近入库时间同时快照到 `transfer_item.last_inbound_time`（内部字段，不下发接口），已转储单作废回滚、源行曾被整行转空删掉后重建时据此还原。
- **作废按阶段区分**：`A` 作废直接置 `X`（库存未动，无需回滚）；`C` 作废先校验目标库位仍有足够货（不够返回 `1000`），目标库位按明细扣回、源库位按原金额加回，台账两条置 `X`；`W` 须先审核、`R` 无需作废、`X` 重复作废，均返回 `1000`。
- **权限**：查询 / 详情 / 统计 / 字典——任意登录用户；新建申请 / 审核 / 作废——主管级及以上（`UserRole.canManage`）；完成转储——物流岗（`LOGISTICS_STAFF` / `LOGISTICS_MANAGER`）或管理级（`ADMIN` / `GM`），其余账号返回 `403`「只有物流人员或管理员可以完成转储」。

### TR-01 分页查询转储单

`GET /api/transfer/page` · 登录用户 · `TransferController#page`

**入参（Query，`TransferQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 10 | 1~500 | 每页条数 |
| keyword | String | 否 | — | 模糊 | 同时匹配转储单号 / 经办人 / 备注 / **明细里的手办名称** |
| fromWarehouseId | Long | 否 | — | 精确 | 源仓库 |
| toWarehouseId | Long | 否 | — | 精确 | 目标仓库 |
| status | String | 否 | — | `W` / `A` / `C` / `R` / `X` | 状态 |
| startDate | String | 否 | — | `yyyy-MM-dd` | 转储时间起，**含当天** |
| endDate | String | 否 | — | `yyyy-MM-dd` | 转储时间止，**含当天** |

> 源 / 目标仓库可以只填一个，也可以都填（查「上海库 → 上海退货库」这种固定路线）。

**出参**：`PageResult<TransferOrderVO>`，按 `transferTime` 倒序、同时间按 `id` 倒序；**不含 `items`**。

**错误码**：`401`（未登录）。

### TR-02 转储单详情

`GET /api/transfer/{id}` · 登录用户 · `TransferController#detail`

**出参**：`TransferOrderVO`，额外带 `items`（按 `sortNo`、`id` 升序）。

**错误码**：`401`、`1001`（转储单不存在或已被删除）。

### TR-03 转储统计

`GET /api/transfer/summary` · 登录用户 · `TransferController#summary`

**出参**

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "totalCount": 12,
    "pendingCount": 1,
    "inTransitCount": 2,
    "monthCount": 3,
    "monthQuantity": 45,
    "monthCost": 21600.00
  }
}
```

> `totalCount` 为全量单数（含已作废）；`pendingCount` / `inTransitCount` 分别统计 `W` 待审核 / `A` 转储中；`month*` 只算 `status = C` 且 `completeTime` 在本月（旧数据回退 `transferTime`）。

**错误码**：`401`。

### TR-04 转储状态字典

`GET /api/transfer/dicts` · 登录用户 · `TransferController#dicts`

**出参**

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "statuses": [
      { "code": "W", "label": "待审核" },
      { "code": "A", "label": "转储中" },
      { "code": "C", "label": "已转储" },
      { "code": "R", "label": "已驳回" },
      { "code": "X", "label": "已作废" }
    ]
  }
}
```

**错误码**：`401`。

### TR-05 新建转储申请

`POST /api/transfer` · 主管级及以上 · `TransferController#create`

**入参（Body，`TransferSaveRequest`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| transferNo | String | 否 | 自动生成 | ≤50，未删除内唯一 | 留空按 `ZZ + 日期 + 序号` 生成 |
| fromWarehouseId | Long | **是** | — | 必须存在 | 源仓库 |
| fromShelfId | Long | 否 | — | 须与源仓库一致 | 源货架；空 = 未指定货架那一层 |
| toWarehouseId | Long | **是** | — | 必须存在，且不能与源完全相同 | 目标仓库 |
| toShelfId | Long | 否 | — | 须与目标仓库一致 | 目标货架 |
| transferTime | String | 否 | 当前时间 | ISO-8601 | 转储（申请）时间 |
| operator | String | 否 | 当前登录用户姓名 | ≤50 | 经办人 / 申请人 |
| remark | String | 否 | — | ≤500 | 转储原因，建议写清，如「外箱破损转退货库」 |
| items | `TransferItemRequest[]` | **是** | — | 至少 1 条 | 手办明细 |

`TransferItemRequest`：`productId`（**必填**，源库位须有库存）、`quantity`（**必填**，≥1）、`remark`（可选，≤255）。

**示例请求**

```json
{
  "fromWarehouseId": 1,
  "fromShelfId": 18,
  "toWarehouseId": 2,
  "toShelfId": null,
  "transferTime": "2026-11-10T10:30:00",
  "remark": "外箱破损，转退货库",
  "items": [{ "productId": 1, "quantity": 2 }]
}
```

**出参**：`Result<Long>`，`data` 为新建的转储单 id；`message` 为「已提交转储申请，等待审核」；状态固定为 `W` 待审核。**提交后库存不变、不生成台账**；申请阶段只读校验源库位库存并按当前均价预估 `unitCost / amount / totalCost`（预估不等于最终成本，完成时按实际均价重算）。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限新建转储单，请联系管理员或主管 | 执行级账号 |
| 400 | 请求体格式不正确 | 字段类型 / 时间格式不合法 |
| 1003 | 请至少添加一条手办明细 | `items` 为空 |
| 1003 | 同一张转储单里同一款手办只能出现一次 | 明细里 `productId` 重复 |
| 1003 | 源库位和目标库位是同一个，请选择不同的仓库或货架 | 源与目标相同 |
| 1003 | 源货架不属于所选仓库，请重新选择 | 货架与仓库不一致 |
| 1001 | 源仓库不存在或已被删除 | `fromWarehouseId` 无效 |
| 1001 | 源库位没有这款手办的库存，请重新选择（productId=…） | 该库位无此货 |
| 1000 | 「xxx」在源库位只有 N 件，不够转储 M 件 | 超量（仅只读校验，不落库存） |
| 1002 | 转储单号已存在：ZZ2026… | 手填单号重复 |

### TR-06 作废转储

`PUT /api/transfer/{id}/cancel` · 主管级及以上 · `TransferController#cancel`

**规则**：按当前状态分阶段处理：

- `A` 转储中 → `X`：尚未搬动库存，直接置 `X`，**不动库存、不写台账**；
- `C` 已转储 → `X`：回滚两端库存并作废台账：
  1. 校验目标库位仍有足够的货（被别人出库了就先拦下，返回 `1000`）；
  2. 目标库位按明细数量与成本扣回；
  3. 源库位按原金额加回（没有该行就新建）；
  4. 把 `ZZ…-OUT` / `ZZ…-IN` 两条台账批量置为 `X`；
- `W` 待审核 → `1000`「待审核的转储单请先审核（通过或驳回），不能直接作废」；
- `R` 已驳回 → `1000`「该转储单已驳回，无需作废」；
- `X` 已作废 → `1000`「该转储单已经作废，无需重复操作」。

**出参**：`Result<Void>`，`message` 为「已作废」。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限作废转储单，请联系管理员或主管 | 执行级账号 |
| 1000 | 该转储单已经作废，无需重复操作 | 状态已是 `X` |
| 1000 | 该转储单已驳回，无需作废 | 状态是 `R`（终态） |
| 1000 | 待审核的转储单请先审核（通过或驳回），不能直接作废 | 状态是 `W` |
| 1000 | 转储单状态已变化，请刷新后重试 | 并发 / 状态已变 |
| 1000 | 「xxx」在目标库位只剩 N 件，不够退回 M 件 | 已转储单目标货已被出库 |
| 1001 | 转储单不存在或已被删除 | id 无效 |

### TR-07 审核转储

`PUT /api/transfer/{id}/approve` · 主管级及以上 · `TransferController#approve`

**入参（Body，`TransferApproveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| approved | Boolean | **是** | — | `true` 通过 → `A` 转储中；`false` 驳回 → `R` 已驳回（终态） |
| remark | String | 否 | ≤255 | 审核意见（通过选填）/ 驳回原因（**驳回必填**） |

**示例请求**

```json
{ "approved": true, "remark": "同意" }
```

**规则**：仅 `W` 待审核可审核（其它状态 `1000`「转储单当前是「…」，不需要审核」）；通过前再次只读校验源库位库存是否仍然足够（不足 `1000`）；无论通过 / 驳回都**不动库存、不生成台账**，只记录 `approveUserId / approveUserName / approveTime / approveRemark` 并用「带原状态条件的更新」防并发重复审核。

**出参**：`Result<Void>`，`message`：通过 →「审核通过，转储单进入「转储中」」；驳回 →「已驳回该转储单」。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限审核转储单，请联系管理员或主管 | 执行级账号 |
| 400 | 请求体格式不正确 | `approved` 缺失或类型错误 |
| 1003 | 驳回请填写原因 | `approved=false` 且 `remark` 为空 |
| 1000 | 转储单当前是「…」，不需要审核 | 状态不是 `W` |
| 1000 | 转储单状态已变化，请刷新后重试 | 并发重复审核 |
| 1000 | 「xxx」在源库位只有 N 件，不够转储 M 件 | 审核通过时源库位库存不足 |
| 1001 | 转储单不存在或已被删除 | id 无效 |

### TR-08 转储完成

`PUT /api/transfer/{id}/complete` · 物流岗（物流专员 / 物流主管）或管理级（管理员 / 总经理） · `TransferController#complete`

**入参**：无 Body，仅路径 `id`。

**规则**：仅 `A` 转储中可完成（否则 `1000`「只有「转储中」的转储单可以完成转储，当前是「…」」）。同一事务内依次完成：

1. 状态条件更新 `A → C`，写入 `completeUserId / completeUserName / completeTime`（当前时间）；
2. 按源库位实际加权均价重算明细 `unitCost / amount` 与整单 `totalQuantity / totalCost`；
3. 扣减源库位库存、增加目标库位库存；
4. 往 `inbound_order` 生成 `ZZ…-OUT` / `ZZ…-IN` 两条只读台账（`direction=OUT / IN`，`inboundType=T`，`transferId` 指向本单，`inboundTime` = 完成时间）。

源库位库存不足会整单回滚（状态退回 `A`）并返回 `1000`；条件更新 rows==0 返回 `1000`「转储单状态已变化，请刷新后重试」。

**出参**：`Result<Void>`，`message` 为「转储完成，库存已更新」。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 只有物流人员或管理员可以完成转储 | 非物流岗且非管理级（如销售主管 / 销售专员 / 财务） |
| 1000 | 只有「转储中」的转储单可以完成转储，当前是「…」 | 状态不是 `A`（待审核 / 已转储 / 已驳回 / 已作废） |
| 1000 | 转储单状态已变化，请刷新后重试 | 并发重复完成 |
| 1000 | 「xxx」在源库位只有 N 件，不够转储 M 件 | 完成时源库位库存不足 |
| 1001 | 转储单不存在或已被删除 | id 无效 |

---

## 10. 目录维护接口（作品目录 / 厂商目录 / 供应商目录 / 大客户目录）

> 页面入口：左侧菜单 → **目录维护**，下含「作品目录及维护」（§10.1~§10.5 + ACG-01~ACG-12）、「厂商目录维护」（§10.6~§10.8 + MFG-01~MFG-10）、「供应商目录维护」（§10.9~§10.11 + SUP-01~SUP-09）与「大客户目录维护」（§10.12~§10.15 + CUS-01~CUS-08）。

ACG 作品是**主数据**：一方面给商品、订单等业务表提供「作品」下拉选项（ACG-10），另一方面通过热度快照回答「哪些作品现在火、哪些更可能卖得好」（ACG-09）。

厂商目录同样是**主数据**：维护厂牌 Logo、公司名称、创立时间、国家地区，供商品、入库等业务作为「厂商」下拉选项；停用后档案保留但不再出现在下拉中。

供应商目录是**进货渠道档案**：一条记录回答「这批货是从哪进的、谁去进的」。渠道分企业合作 / 个人商户 / 电商平台 / 线下门店四类，后两类要求填平台或购买地点；敏感字段按权限脱敏（规则见 §1.7）。

### 10.1 数据模型

| 表 | 作用 | 关键约束 |
|---|---|---|
| `acg_work` | 作品档案，一部作品一行 | `name` 必填；`work_code` 未删除记录内唯一；`heat_score` 当前热度 0~100；`monthly_sales` 近 30 天销量；`status` 1 可选 / 0 停用 |
| `acg_heat_log` | 热度快照，作品 + 日期一行 | 同一作品同一天只有一条，重复录入**覆盖**；`work_id + record_date` 建普通索引 |

**为什么不用一张表只存当前值**：只存当前热度算不出「在涨还是在跌」，而选品判断恰恰依赖趋势。快照让每次录入都留痕，趋势图与环比直接由它算，不需要维护冗余字段。

**为什么 `work_code` 不建 UNIQUE**：本表逻辑删除，被删记录会长期占用索引导致无法重建同编号；唯一性由 Service 在「未删除记录」内校验（同 `warehouse`）。

### 10.2 潜力分与四象限口径

```
潜力分（0~100）= 热度 × 45% + 销量分 × 35% + 趋势分 × 20%
  销量分 = 本作品近 30 天销量 ÷ 全库最高月销量 × 100
  趋势分 = 50 + 热度环比涨跌幅(%) × 2，夹在 0~100（无历史快照按 50 中性）
等级：S ≥ 75 重点主推 / A ≥ 62 积极备货 / B ≥ 48 常规跟进 / C < 48 谨慎·淘汰
```

四象限的十字线取**全库平均热度 / 平均月销**，不是固定阈值——作品整体水平变化后象限自动重算，避免全部挤在一角：

| quadrant | 文案 | 含义 |
|---|---|---|
| STAR | 双高 · 主推 | 既火又好卖，优先备货 |
| HEAT_ONLY | 高热度 · 待转化 | 叫好不叫座，看是否缺货/定价问题 |
| SALES_ONLY | 低热度 · 闷声卖货 | 话题度低但卖得动，可加推 |
| LOW | 双低 · 谨慎 | 控制库存深度 |

系数、阈值集中在 `AcgPotentialCalculator`；调整口径只改这一处，页面展示的 `formula` 也来自同一套定义。

### 10.3 查询参数 `AcgWorkQuery`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| page / size | Integer | 否 | 默认 1 / 10，size ≤ 100 |
| name | String | 否 | 作品名或原名，模糊 |
| workCode | String | 否 | 编号，模糊 |
| workType | String | 否 | 类型精确匹配，见 §13.5 |
| releaseStatus | String | 否 | 连载状态精确匹配，见 §13.6 |
| tag | String | 否 | 标签模糊 |
| releaseYear | Integer | 否 | 发行年份精确匹配 |
| minHeat / maxHeat | Integer | 否 | 热度区间（含端点），0~100 |
| status | Integer | 否 | 1 可选 / 0 停用 |
| sortBy | String | 否 | `heatDesc`（默认）/ `heatAsc` / `salesDesc` / `salesAsc` / `yearDesc` / `createDesc` |

### 10.4 保存参数 `AcgWorkSaveRequest`

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| name | String | **是** | ≤ 120 字符；同一 `workType` 下不可重名 |
| workType | String | **是** | §13.5 |
| workCode | String | 否 | ≤ 50；未删除记录内唯一 |
| originalName | String | 否 | ≤ 160 |
| ipOwner / studio / author | String | 否 | 各 ≤ 100 |
| releaseYear | Integer | 否 | 1950~2100 |
| releaseStatus | String | 否 | §13.6，默认 `FINISHED` |
| heatScore | Integer | 否 | 0~100；新增时填写会顺带写一条当日快照 |
| monthlySales / totalSales | Integer | 否 | ≥ 0 |
| tags | String[] | 否 | 去重后逗号拼接落库 |
| coverImage | String | 否 | 必须来自 ACG-12 返回的 URL，不要传 `blob:` |
| remark | String | 否 | ≤ 500 |
| status | Integer | 否 | 默认 1 |

> 编辑时若 `heatScore` 与库中不同，会额外写一条当日快照（同日覆盖），保证趋势与列表一致；不传 `heatScore` 则保持原值不动。

### 10.5 热度录入 `HeatRecordRequest`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| heatScore | Integer | **是** | 0~100 |
| monthlySales | Integer | 否 | ≥ 0；传入时同步作品的当前月销 |
| recordDate | Date | 否 | 默认今天，不可晚于今天；同日重复录入覆盖当天值 |
| remark | String | 否 | ≤ 255，如「新番开播」「剧场版上映」 |

---

### ACG-01 分页查询作品

`GET /api/acg/page` · 登录用户 · `AcgWorkController#page`

**入参**：Query，见 §10.3。

**出参**：`Result<PageResult<AcgWorkVO>>`，每条都带算好的 `trendRate` / `potentialScore` / `potentialLevel`。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 页码从 1 开始 / 每页最多 100 条 / 热度不能大于 100 | 分页或热度区间越界 |

### ACG-02 作品详情

`GET /api/acg/{id}` · 登录用户 · `AcgWorkController#detail`

**出参**：`Result<AcgWorkVO>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1001 | 作品不存在或已被删除 | id 无效或已删除 |

### ACG-03 新增作品

`POST /api/acg` · 主管级及以上 · `AcgWorkController#create`

**入参**：Body `AcgWorkSaveRequest`（§10.4）

**出参**：`Result<Long>`（新作品 id）

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限维护 ACG 作品，请联系管理员或主管 | 执行级 |
| 1002 | 该作品已存在：xxx（动画） | 同类型下重名 |
| 1002 | 作品编号已存在：xxx | 编号重复 |
| 1003 | 作品类型不合法，可选值：… | 类型不在字典内 |
| 1003 | 连载状态不合法，可选值：… | 状态不在字典内 |
| 1003 | 热度不能大于 100 / 热度必须在 0~100 之间 | 热度越界 |

### ACG-04 编辑作品

`PUT /api/acg/{id}` · 主管级及以上 · `AcgWorkController#update`

**入参**：Path `id` + Body `AcgWorkSaveRequest`

**出参**：`Result<Void>`

**错误码**：同 ACG-03，另加 `1001 作品不存在或已被删除`。重名校验会排除自身。

### ACG-05 删除作品

`DELETE /api/acg/{id}` · 主管级及以上 · `AcgWorkController#delete`

逻辑删除作品，并**一并逻辑删除它的热度快照**（避免以后 id 复用时读到旧曲线）。

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限删除 ACG 作品，请联系管理员或主管 | 执行级 |
| 1001 | 作品不存在或已被删除 | id 无效或已删除 |

### ACG-06 启用 / 停用作品

`PUT /api/acg/{id}/status?status=1` · 主管级及以上 · `AcgWorkController#updateStatus`

停用后该作品不再出现在 ACG-10 的下拉选项中，但历史数据与统计仍保留。

**入参**：Query `status`，`1` 可选 / `0` 停用

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限修改 ACG 作品状态，请联系管理员或主管 | 执行级 |
| 1003 | 状态值只能是 0 或 1 | 非法状态 |
| 1001 | 作品不存在或已被删除 | id 无效 |

### ACG-07 录入当期热度

`POST /api/acg/{id}/heat` · 主管级及以上 · `AcgWorkController#recordHeat`

写一条热度快照（**同一天重复录入则覆盖当天那条**），并把作品的 `heatScore` / `monthlySales` / `heatUpdatedAt` 同步为最新值。这是趋势分析的唯一数据来源，日常运营应走这个接口而不是编辑档案。

**入参**：Path `id` + Body `HeatRecordRequest`（§10.5）

**出参**：`Result<Void>`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限录入 ACG 作品热度，请联系管理员或主管 | 执行级 |
| 1003 | 记录日期不能晚于今天 | recordDate 在未来 |
| 1003 | 热度不能大于 100 | 热度越界 |
| 1001 | 作品不存在或已被删除 | id 无效 |

### ACG-08 作品热度趋势

`GET /api/acg/{id}/trend?days=90` · 登录用户 · `AcgWorkController#trend`

**入参**：Path `id`；Query `days` 可选，默认 90，范围 7~730（超出按边界截断）

**出参**：`Result<AcgHeatPointVO[]>`，按日期正序：

| 字段 | 类型 | 说明 |
|---|---|---|
| recordDate | Date | 记录日期，`yyyy-MM-dd` |
| heatScore | Integer | 当日热度 |
| monthlySales | Integer | 当日近 30 天销量 |
| remark | String | 备注 |

> 新建作品当日只录过一次时会只有一个点，图上表现为单点——这是数据事实，不是接口异常。

### ACG-09 选品分析总览

`GET /api/acg/analysis` · 登录用户 · `AcgWorkController#analysis`

**出参**：`Result<AcgAnalysisVO>`，结构见 §3.8。包含 KPI、潜力排行、四象限点、类型分布、中文结论与口径说明。

**示例（节选）**

```json
{
  "code": 200,
  "data": {
    "kpi": {
      "workCount": 14, "selectableCount": 14, "avgHeat": 76.4,
      "monthlySalesTotal": 64600, "avgPotential": 62.7,
      "levelSCount": 5, "levelACount": 3, "levelBCount": 2, "levelCCount": 4,
      "topTypeText": "动画", "topTypeCount": 5
    },
    "insights": [
      "当前带货王：《咒术回战》近 30 天卖出 9,200 件，热度 95，属于「重点主推」档，优先保证它的备货与排期。",
      "涨得最快：《蓝色监狱》热度环比 20.0%，是近期话题度上升最明显的作品，适合提前锁定下一批货。"
    ],
    "formula": "潜力分 = 热度 × 45% + 销量分 × 35% + 趋势分 × 20%；…"
  }
}
```

### ACG-10 作品下拉选项

`GET /api/acg/options?keyword=xxx` · 登录用户 · `AcgWorkController#options`

供其他业务表选择作品。**只返回 `status=1` 的作品**，按热度倒序，最多 200 条。

**出参**：`Result<AcgOptionVO[]>`

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 作品 ID（其他表存这个） |
| name | String | 作品名称 |
| workType / workTypeText | String | 类型码 / 中文 |
| releaseYear | Integer | 发行年份 |
| heatScore | Integer | 当前热度，选品时参考 |

### ACG-11 作品类型字典

`GET /api/acg/types` · 登录用户 · `AcgWorkController#types`

**出参**：`Result<Map>`，形如：

```json
{
  "code": 200,
  "data": {
    "workTypes": { "ANIME": "动画", "MANGA": "漫画", "GAME": "游戏", "NOVEL": "轻小说", "MOVIE": "剧场版", "OTHER": "其他" },
    "releaseStatuses": { "ONGOING": "连载中", "FINISHED": "已完结", "UPCOMING": "待播出" }
  }
}
```

> 前端也内置了一份同码值字典（`front/src/views/acg/acgDict.ts`），此接口供外部系统或后续做动态字典时使用。

### ACG-12 上传作品封面

`POST /api/acg/upload` · 登录用户 · `AcgWorkController#upload`

**入参**：Multipart `file`，仅图片（jpg / jpeg / png / gif / webp），单张 ≤ 5MB

**出参**：`Result<String>`，返回可直访 URL，形如 `/uploads/acg/<uuid>.png`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 上传文件为空 / 图片过大，单张不可超过 5 MB | 空文件或超限 |
| 1003 | 仅支持 JPG / PNG / GIF / WEBP 图片 | content-type 不是图片 |

> 文件落盘到 `server/uploads/acg/`，通过 `WebMvcConfig` 的 `/uploads/**` 静态映射对外访问；与商品图片（`/uploads/products/`）分目录存放，便于分别清理与备份。

### 10.6 厂商数据模型

| 表 | 作用 | 关键约束 |
|---|---|---|
| `manufacturer` | 厂商档案，一家厂商一行 | `name` 必填且未删除记录内唯一；`status` 1 启用 / 0 停用；`logo` / `founded_date` / `country` / `remark` 可空 |

**为什么 `name` 不建 UNIQUE**：本表逻辑删除，被删记录会长期占用索引导致无法重建同名厂商；唯一性由 Service 在「未删除记录」内校验（同 `warehouse` / `acg_work`）。

**为什么编辑用 UpdateWrapper 显式 set 每一列**：用户可能把 Logo / 国家 / 备注清空，`updateById` 默认跳过 null 会把「清空」当成「不修改」，因此编辑时显式写 null。

### 10.7 查询参数 `ManufacturerQuery`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| page / size | Integer | 否 | 默认 1 / 10，size ≤ 100 |
| keyword | String | 否 | 公司名称或国家地区，模糊 |
| country | String | 否 | 国家 / 地区，精确匹配 |
| status | Integer | 否 | 1 启用 / 0 停用 |
| sortBy | String | 否 | `createDesc`（默认）/ `nameAsc` / `foundedAsc` / `foundedDesc` |

### 10.8 保存参数 `ManufacturerSaveRequest`

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| name | String | **是** | ≤ 120 字符；未删除记录内不可重名 |
| logo | String | 否 | ≤ 255；须来自 MFG-10 返回的 URL，不要传 `blob:` |
| foundedDate | String | 否 | `yyyy-MM-dd`，可空 |
| country | String | 否 | ≤ 50，如 日本 / 中国香港 / 美国 |
| remark | String | 否 | ≤ 500 |
| status | Integer | 否 | 0 / 1，新增默认 1；编辑不传则保持原状态 |

> 编辑时传空字符串（`logo` / `country` / `remark`）或 `null`（`foundedDate`）表示**清空**该字段。

### MFG-01 分页查询厂商

`GET /api/manufacturer/page` · 登录用户 · `ManufacturerController#page`

**入参**：`ManufacturerQuery`（见 §10.7）

**出参**：`Result<PageResult<ManufacturerVO>>`，`records` 为 §3.9 结构，按 `createDesc` 默认倒序。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 页码从 1 开始 / 每页最多 100 条 | page / size 越界 |

### MFG-02 厂商详情

`GET /api/manufacturer/{id}` · 登录用户 · `ManufacturerController#detail`

**出参**：`Result<ManufacturerVO>`

| code | message | 场景 |
|---|---|---|
| 1001 | 厂商不存在或已被删除 | id 无效 / 已删除 |

### MFG-03 新增厂商

`POST /api/manufacturer` · 主管级及以上 · `ManufacturerController#create`

**入参**：`ManufacturerSaveRequest`（见 §10.8）

**出参**：`Result<Long>`，返回新增厂商 ID。

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限维护厂商目录，请联系管理员或主管 | 执行级账号 |
| 1002 | 该厂商已存在：{name} | 名称重复 |
| 1003 | 公司名称不能为空 / 状态值只能是 0 或 1 | 校验失败 |

### MFG-04 编辑厂商

`PUT /api/manufacturer/{id}` · 主管级及以上 · `ManufacturerController#update`

**入参**：`id` + `ManufacturerSaveRequest`（见 §10.8）

**出参**：`Result<Void>`

> 全量保存：传空字符串 / null 会**清空**对应字段；不传 `status` 则保持原状态。重名校验排除自身。

| code | message | 场景 |
|---|---|---|
| 403 | 同上 | 执行级账号 |
| 1001 | 厂商不存在或已被删除 | id 无效 |
| 1002 | 该厂商已存在：{name} | 改成与其他厂商同名 |

### MFG-05 删除厂商

`DELETE /api/manufacturer/{id}` · 主管级及以上 · `ManufacturerController#delete`

**出参**：`Result<Void>`（逻辑删除，`deleted=1`）

| code | message | 场景 |
|---|---|---|
| 403 | 同上 | 执行级账号 |
| 1001 | 厂商不存在或已被删除 | id 无效 |

### MFG-06 启用 / 停用厂商

`PUT /api/manufacturer/{id}/status?status=0|1` · 主管级及以上 · `ManufacturerController#updateStatus`

**出参**：`Result<Void>`

> 停用后不再出现在 MFG-09 下拉选项；详情 / 列表仍可查到。

| code | message | 场景 |
|---|---|---|
| 403 | 同上 | 执行级账号 |
| 1001 | 厂商不存在或已被删除 | id 无效 |
| 1003 | 状态值只能是 0 或 1 | status 非法 |

### MFG-07 厂商目录统计

`GET /api/manufacturer/summary` · 登录用户 · `ManufacturerController#summary`

**出参**：`Result<ManufacturerSummaryVO>`

| 字段 | 类型 | 说明 |
|---|---|---|
| total | Long | 厂商总数（未删除） |
| enabled | Long | 启用数量 |
| disabled | Long | 停用数量 |
| countryCount | Long | 覆盖国家 / 地区数 |

### MFG-08 国家地区筛选项

`GET /api/manufacturer/countries` · 登录用户 · `ManufacturerController#countries`

**出参**：`Result<String[]>`，已录入厂商出现过的国家地区，去重升序。

### MFG-09 厂商下拉选项

`GET /api/manufacturer/options?keyword=&includeDisabled=` · 登录用户 · `ManufacturerController#options`

**入参（Query）**

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| keyword | String | 否 | — | 名称模糊匹配 |
| includeDisabled | boolean | 否 | false | `false` 只返回启用厂商（用于录入表单）；`true` 连停用厂商一起返回（用于列表筛选历史数据） |

**出参**：`Result<ManufacturerOptionVO[]>`，最多 200 条，按名称升序：

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 厂商 ID（其他表存这个） |
| name | String | 公司 / 厂牌名称 |
| logo | String | 厂牌 Logo URL，可空 |
| country | String | 国家 / 地区 |

### MFG-10 上传厂商 Logo

`POST /api/manufacturer/upload` · 登录用户 · `ManufacturerController#upload`

**入参**：Multipart `file`，仅图片（jpg / jpeg / png / gif / webp），单张 ≤ 5MB

**出参**：`Result<String>`，返回可直访 URL，形如 `/uploads/manufacturer/<uuid>.png`

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 上传文件为空 / 图片过大，单张不可超过 5 MB | 空文件或超限 |
| 1003 | 仅支持 JPG / PNG / GIF / WEBP 图片 | content-type 不是图片 |

> 文件落盘到 `server/uploads/manufacturer/`，与商品图片、作品封面分目录存放。

### 10.9 供应商数据模型

| 表 | 作用 | 关键约束 |
|---|---|---|
| `supplier` | 进货渠道档案，一个渠道一行 | `name` 必填且未删除记录内唯一；`type` 必填（`C`/`I`/`P`/`S`）；`type=P` 必填 `platform`，且 `shop_name` 与 `purchase_place` **至少填一个**；`type=S` 必填 `purchase_place`；`buyer_id` 必填；`status` 1 启用 / 0 停用 |

字段清单（`columns` 与实体一一对应）

| 列 | 类型 | 说明 |
|---|---|---|
| `name` | varchar(120) | 名称：企业全称 / 个体户或店名 / 平台店铺名 |
| `type` | char(1) | 渠道类型 `C` / `I` / `P` / `S` |
| `platform` | varchar(8) | 电商平台编码，仅 `P`；切类型时清空 |
| `shop_name` | varchar(120) | 平台店铺名，仅 `P` |
| `purchase_place` | varchar(200) | 购买地点，`P` / `S` |
| `buyer_id` | bigint | 责任人 `sys_user.id` |
| `buyer_name` | varchar(50) | 责任人姓名快照 |
| `contact_name` | varchar(60) | 对方联系人 |
| `contact_phone` | varchar(30) | 联系电话 |
| `province` / `city` / `district` | varchar(50) | 省 / 市 / 区县，**拆三段存** |
| `address` | varchar(200) | 详细门牌，脱敏时整段隐藏 |
| `tax_no` | varchar(50) | 纳税人识别号 |
| `remark` | varchar(500) | 备注 |
| `status` | tinyint | 1 启用 / 0 停用 |

**为什么渠道拆成四个枚举值而不是一个自由文本的「类型」**：四类的差别在「怎么联系、要不要发票、能不能退货」，后续对账和复购策略都要按这个分。企业合作走对公、有合同；个人商户多是微信口头约定；平台和门店是一次性、难复购。枚举能让统计卡和筛选直接按类目算，自由文本做不到。

**为什么地址拆省 / 市 / 区县三段存**：脱敏要求「只精确到区县」。如果只存一整串地址，脱敏时就得用正则去猜哪里是区县，遇到开发区、直辖市的写法很容易猜错。拆开存，脱敏时直接丢掉第四段即可，不依赖任何行政区划库。

**为什么 `buyer_name` 要冗余一份快照**：用户改名或离职后，历史记录仍应显示「当时是谁去进的货」。只存 `buyer_id` 再关联查询，会变成「现在这个人叫什么」，责任人字段就失去留痕意义了。

**为什么 `name` 不建 UNIQUE**：本表逻辑删除，被删记录会长期占用索引导致无法重建同名渠道；唯一性由 Service 在「未删除记录」内校验（同 `manufacturer` / `warehouse`）。

**为什么可空字段全部 `FieldStrategy.ALWAYS`**：用户可能把电话、地址、备注清空，`updateById` 默认跳过 null 会把「清空」当成「不修改」，导致清空操作不生效。编辑改用 `LambdaUpdateWrapper.set()` 显式写每一列。

**切换类型时清掉不属于该类型的字段**：`C`/`I` 不保留 `platform` / `shopName` / `purchasePlace`，`P` 不保留 `taxNo` 以外的企业字段 —— 否则库里会出现「企业合作里挂着拼多多平台」这种脏数据，后续统计按平台分组时会串。

**初始数据**：`SupplierDataInitializer`（`@Order(60)`，在仓库 5 → 货架 20 → 手办 30 → 入库单 40 → 库存 50 之后）在 `supplier` 表为空时写入 8 条演示渠道，覆盖四类场景，责任人统一挂管理员，电话用 `1380000000x` 假号。

### 10.10 查询参数 `SupplierQuery`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| page / size | Integer | 否 | 默认 1 / 10，size ≤ 100 |
| keyword | String | 否 | **匹配范围随权限变化**：主管级及以上匹配名称 / 联系人 / 电话 / 店铺名 / 购买地点；其余人只匹配名称 / 店铺名 / 购买地点（侧信道防护，见 §1.7） |
| type | String | 否 | 渠道类型 `C` / `I` / `P` / `S`，精确 |
| platform | String | 否 | 电商平台编码，精确；选了平台通常同时把 `type` 传 `P` |
| status | Integer | 否 | 1 启用 / 0 停用 |
| buyerId | Long | 否 | 责任人，用于筛「我负责的渠道」 |
| sortBy | String | 否 | `createDesc`（默认）/ `nameAsc` / `typeAsc` |

> `buyerId` 不作为权限手段：传别人的 `buyerId` 只能看到打码后的数据，看不到明文。数据范围由 Service 逐条判定，不由入参决定。

### 10.11 保存参数 `SupplierSaveRequest`

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| name | String | **是** | ≤ 120；未删除记录内不可重名 |
| type | String | **是** | 只能 `C` / `I` / `P` / `S` |
| platform | String | `type=P` 时**是** | 平台编码，须在 §13.24 内，否则 `1003` |
| shopName | String | 否 | ≤ 120；`type=P` 时与 `purchasePlace` 至少填一个 |
| purchasePlace | String | `type=S` 时**是** | ≤ 200 |
| buyerId | Long | 否 | 责任人；**不传取当前登录用户**；非主管级只能填自己 |
| contactName | String | 否 | ≤ 60 |
| contactPhone | String | 否 | ≤ 30 |
| province / city / district | String | 否 | 各 ≤ 50 |
| address | String | 否 | ≤ 200 |
| taxNo | String | 否 | ≤ 50 |
| remark | String | 否 | ≤ 500 |
| status | Integer | 否 | 0 / 1，新增默认 1；编辑不传则保持原状态 |

> 编辑是全量保存：传空字符串 / `null` 表示**清空**该字段。切类型后不属于该类型的字段由后端强制清空，前端传了也没用。

### SUP-01 分页查询供应商

`GET /api/supplier/page` · 登录用户 · `SupplierController#page`

**入参**：`SupplierQuery`（见 §10.10）

**出参**：`Result<PageResult<SupplierVO>>`，`records` 为 §3.10 结构，默认按创建时间倒序。**每条记录的敏感字段已按当前用户处理**，逐条判定（同一页里可能既有自己的明文、也有别人的打码）。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 页码从 1 开始 / 每页最多 100 条 | page / size 越界 |

### SUP-02 供应商统计

`GET /api/supplier/summary` · 登录用户 · `SupplierController#summary`

**出参**：`Result<SupplierSummaryVO>`（见 §3.10），统计口径为**全量（含停用）**，按渠道结构分组而非启停 —— 用户更关心「货从哪几类渠道来」，停用与否在列表里用标签区分。

### SUP-03 供应商字典

`GET /api/supplier/dicts` · 登录用户 · `SupplierController#dicts`

**出参 `Result<Map>`**

| key | 类型 | 说明 |
|---|---|---|
| types | `{code,label}[]` → `Map` | `C` 企业合作 / `I` 个人商户 / `P` 电商平台 / `S` 线下门店（有序） |
| platforms | `Map` | `PDD` 拼多多 / `DY` 抖音 / `TB` 淘宝 / `TM` 天猫 / `XY` 闲鱼 / `OTHER` 其他平台（有序） |
| statuses | `{code,label}[]` | `1` 启用 / `0` 停用 |

### SUP-04 供应商下拉选项

`GET /api/supplier/options?keyword=&includeDisabled=` · 登录用户 · `SupplierController#options`

**入参（Query）**

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| keyword | String | 否 | — | 名称模糊匹配 |
| includeDisabled | boolean | 否 | false | `false` 只返回启用渠道（用于入库表单）；`true` 连停用渠道一起返回（用于列表筛选历史数据） |

**出参**：`Result<SupplierOptionVO[]>`，最多 200 条，按名称升序。**名称同样按权限脱敏**（`masked=true`）。

> 下拉是最容易漏的脱敏出口：如果这里返回完整名称，逐页翻下拉接口就能还原全部供应商名单，列表脱敏就白做了。因此列表 / 详情 / 下拉三个出口共用同一个 Converter。

### SUP-05 供应商详情

`GET /api/supplier/{id}` · 登录用户 · `SupplierController#detail`

**出参**：`Result<SupplierVO>`，敏感字段按当前用户处理。

| code | message | 场景 |
|---|---|---|
| 1001 | 供应商不存在或已被删除 | id 无效 / 已删除 |

### SUP-06 新增供应商

`POST /api/supplier` · 登录用户 · `SupplierController#create`

**入参**：`SupplierSaveRequest`（见 §10.11）

**出参**：`Result<Long>`，返回新增记录 ID。

> **执行级也能录**：采购经手人往往就是执行级员工，不让他录就只能事后补，责任人字段会失真。代价是必须限制「非主管级只能把自己设为责任人」，否则「责任人 = 买的人」这条规则名存实亡。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 只能把自己设为供应商责任人 | 执行级传了别人的 `buyerId` |
| 1002 | 该供应商已存在：{name} | 名称重复 |
| 1003 | 供应商名称不能为空 / 请选择渠道类型 | 必填缺失 |
| 1003 | 渠道类型只能是 C / I / P / S / 渠道类型不合法 | `type` 不在枚举内 |
| 1003 | 电商平台请选择具体平台 / 平台编码不合法 | `type=P` 未传平台或平台码非法 |
| 1003 | 电商渠道请填写店铺名或购买地点，便于追溯货源 | `type=P` 两者皆空 |
| 1003 | 线下门店请填写购买地点 | `type=S` 未填购买地点 |
| 1003 | 责任人不存在 / 状态值只能是 0 或 1 | `buyerId` 无效 / `status` 越界 |

### SUP-07 编辑供应商

`PUT /api/supplier/{id}` · 本人或主管级及以上 · `SupplierController#update`

**入参**：`id` + `SupplierSaveRequest`（见 §10.11）

**出参**：`Result<Void>`

> 全量保存：传空字符串 / `null` 会**清空**对应字段；不传 `status` 则保持原状态。重名校验排除自身。**打码记录改不了** —— 看不到明文就代表没有这条记录的处置权。

| code | message | 场景 |
|---|---|---|
| 403 | 只能修改自己负责的供应商档案 | 非主管级改他人记录 |
| 1001 | 供应商不存在或已被删除 | id 无效 |
| 1002 | 该供应商已存在：{name} | 改成与其它渠道同名 |
| 1003 | 同上（校验项同 SUP-06） | 类型相关字段缺失 |

### SUP-08 删除供应商

`DELETE /api/supplier/{id}` · 本人或主管级及以上 · `SupplierController#delete`

**出参**：`Result<Void>`（逻辑删除，`deleted=1`）

> 已开过的入库单不受影响：单据里存的是供应商**名称快照**，不依赖这条档案是否还在。

| code | message | 场景 |
|---|---|---|
| 403 | 只能删除自己负责的供应商档案 | 非主管级删他人记录 |
| 1001 | 供应商不存在或已被删除 | id 无效 |

### SUP-09 启用 / 停用供应商

`PUT /api/supplier/{id}/status?status=0|1` · 主管级及以上 · `SupplierController#updateStatus`

**出参**：`Result<Void>`

> 停用后不再出现在 SUP-04 的下拉里（`includeDisabled=false`），详情 / 列表仍可查到。**只能主管改**：它影响全员的下拉选项，不是个人偏好。

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限修改供应商状态，请联系管理员或主管 | 执行级账号 |
| 1001 | 供应商不存在或已被删除 | id 无效 |
| 1003 | 状态值只能是 0 或 1 | status 非法 |

### 10.12 大客户数据模型

| 表 | 作用 | 关键约束 |
|---|---|---|
| `key_customer` | 大客户档案，一位客户一行 | `name` 必填且未删除记录内唯一；`phone` 未删除记录内不可与他人重复（Service 校验，不建唯一索引）；`birthday` 可空且**不得为未来日期**；`status` 1 维护中 / 0 停止维护 |
| `sales_order.customer_id` | 订单指向客户档案 | 可空（散客不挂档案）；仅 `Order → Customer` 单向依赖，客户模块不反向注入订单 Service |

字段清单

| 列 | 类型 | 说明 |
|---|---|---|
| `name` | varchar(80) | 客户姓名 / 称呼 |
| `phone` | varchar(30) | 手机号，生日祝福与历史订单匹配用 |
| `birthday` | date | 生日**含年份**，既算「还有几天」也算年龄 |
| `province` / `city` / `district` | varchar(50) | 省 / 市 / 区县，拆三段存 |
| `address` | varchar(200) | 常用收货地址（街道 / 门牌） |
| `remark` | varchar(500) | 偏好、送礼习惯等 |
| `status` | tinyint | 1 维护中 / 0 停止维护 |

**为什么不做删除接口**：客户一旦成过交，`sales_order.customer_id` 就指向这条档案，物理 / 逻辑删除都会让「这位客户买过什么」变成孤儿数据。用 `status=0 停止维护` 表达「不再维护」：档案与历史单都保留，只是退出生日提醒与录单下拉。这也是本模块**没有 CUS-09 delete** 的原因。

**为什么生日存完整日期而不是「月-日」**：只存月-日能发祝福，但永远算不出年龄，送礼档位（学生党 / 上班族 / 老客答谢）就没依据；而列表只显示 `MM-dd` 与年代称呼 `generationText`（按出生年份每 5 年一档：1985~1989 → `85后`、1990~1994 → `90后`、1995~1999 → `95后`、2000~2004 → `00后`、2005~2009 → `05后` …），不露年份与具体岁数；完整生日与 `age` 只在 CUS-05 详情（前端「查看」弹窗）展示。

**为什么 `customer_id` 而不是靠姓名 / 电话匹配**：订单上的 `customer_name` 是下单当时的昵称快照（可能一人多名），手机号也可能换。用 id 关联才不会因为客户改个昵称就断链。历史数据回填由 `KeyCustomerDataInitializer`（`@Order(70)`）按手机号补一次，且只补 `customer_id IS NULL` 的行，**绝不覆盖已有归属、也不改订单上的姓名快照**。

**为什么 `name` / `phone` 不建物理唯一索引**：本表逻辑删除，被删记录会长期占用索引导致无法重建同名 / 同号客户；唯一性由 Service 在「未删除记录」内校验（同 `supplier` / `manufacturer`）。

**为什么列表脱敏、详情可见**：客户资料是全公司共用的经营信息（客服查电话、物流查地址），查询仍对所有登录用户开放；但列表一屏多行、容易被顺手截图或旁人扫到，所以 CUS-01 分页接口**不下发明文手机号、完整生日与具体年龄**（`phone / birthday / age` 三个字段不回传），只给脱敏后的 `phoneMasked`（保留前 3 后 4，如 `138****8001`；带空格 / 短横线 / `+86` 前缀先规整再打码）、`birthdayText`（MM-dd）与 `generationText`（年代称呼）。需要联系客户或看具体生日 / 年龄时，在列表点「查看」调 CUS-05 详情，才返回完整手机号、完整生日与 `age`。写操作仍按角色收紧。

**初始数据**：`app.init-key-customer.enabled`（默认 true）在 `key_customer` 为空时写入 7 条演示客户（含 1 条停止维护、1 条未填生日），生日按「今天 + N 天」生成，因此任何一天首次启动都能看到临近提醒。

### 10.13 查询参数 `KeyCustomerQuery`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| page / size | Integer | 否 | 默认 1 / 10，size ≤ 100 |
| keyword | String | 否 | 姓名 / 手机号 / 备注 模糊 |
| status | Integer | 否 | 1 维护中 / 0 停止维护 |
| birthMonth | Integer | 否 | 生日月份 1~12，用于筛「本月过生日的客户」 |
| sortBy | String | 否 | `createDesc`（默认）/ `birthdayAsc` / `nameAsc` |

> `birthdayAsc` 排的是**「谁的生日先到」**，不是按月份：今天 12-10 时，1 月 17 日生的只剩 38 天，而 12 月 13 日生的只剩 3 天，单纯 `ORDER BY MONTH()` 会把 1 月排到最前，正好反了。实现用「今年还没到（含今天）的分一组排前、今年已过的分一组排后，组内按 月→日 升序」，跨年自然正确，且不需要做日期加法。未填生日者固定沉底。

### 10.14 保存参数 `KeyCustomerSaveRequest`

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| name | String | **是** | ≤ 80；未删除记录内唯一，重名返回 1002 |
| phone | String | 否 | ≤ 30；`^[0-9+\-\s]{6,30}$`；与其它客户重复返回 1002（提示占用者姓名） |
| birthday | LocalDate | 否 | `yyyy-MM-dd`；**不得晚于今天**，否则 1003 |
| province / city / district | String | 否 | 各 ≤ 50 |
| address | String | 否 | ≤ 200 |
| remark | String | 否 | ≤ 500 |
| status | Integer | 否 | 1 / 0；**新增不传默认 1，编辑不传保持原值** |

> 只有姓名必填：大客户常常先加微信、后补资料，卡「手机号必填」会让人干脆不录。编辑传空字符串 / `null` 表示**清空**该字段（`FieldStrategy.ALWAYS` + `LambdaUpdateWrapper.set()` 显式写列）。

### 10.15 大客户接口

#### CUS-01 分页查询大客户

`GET /api/customer/page` · 登录用户 · `KeyCustomerController#page`

**入参**：`KeyCustomerQuery`（§10.13）

**出参**：`Result<PageResult<KeyCustomerVO>>`

`KeyCustomerVO` 关键字段：

| 字段 | 说明 |
|---|---|
| phone | **分页接口不下发**（不下发明文手机号），完整号码只在 CUS-05 详情返回 |
| phoneMasked | 打码手机号，如 `138****8001`（保留前 3 后 4；未填手机号为 `null`） |
| birthday | **分页接口不下发**完整生日（含年份），只在 CUS-05 详情返回 |
| birthdayText | `08-12`，只显月日不显年份 |
| generationText | 年代称呼，如 `85后 / 90后 / 95后 / 00后`（按出生年份每 5 年一档），列表展示用；未填生日为 `null` |
| age | **分页接口不下发**具体岁数，只在 CUS-05 详情返回（弹窗中展示） |
| daysToBirthday | 距下一次生日天数，**0 = 今天** |
| birthdaySoon | 是否 7 天内（含今天）过生日，前端据此标红 |
| fullAddress | 省市区 + 详细地址，直辖市自动去重 |
| orderCount / orderAmount | 有效成交笔数 / 累计实付，**剔除已取消（X）与已删除订单** |
| lastOrderTime / firstOrderTime | 最近 / 首次成交时间 |
| canEdit / canStop | 后端算好的操作权，前端照着渲染按钮 |

> 一页的成交汇总用**一条 GROUP BY** 批量取回（`KeyCustomerMapper#selectOrderStats`），不对客户逐行查订单。

#### CUS-02 大客户统计

`GET /api/customer/summary` · 登录用户 · `KeyCustomerController#summary`

**出参**：`Result<KeyCustomerSummaryVO>` — `{ total, maintaining, stopped, birthdayThisMonth, withOrders }`

> `birthdayThisMonth` 只算**维护中**的客户（已停止维护的人不该再占礼品预算）；`withOrders` 为有有效成交的客户数，与 `total` 的差值即「建了档案还没下过单」。

#### CUS-03 维护状态字典

`GET /api/customer/dicts` · 登录用户

**出参**：`Result<Map>` — `{ statuses: { "1": "维护中", "0": "停止维护" } }`

#### CUS-04 大客户下拉选项

`GET /api/customer/options?keyword=` · 登录用户 · 录销售订单时选客户

**出参**：`Result<List<KeyCustomerOptionVO>>` — `[{ id, name, phone }]`

> 只返回 `status=1 维护中` 的客户，最多 200 条。停止维护的人不该再产生新单，历史单仍可用 id 回查。

#### CUS-05 大客户详情

`GET /api/customer/{id}` · 登录用户

**出参**：`Result<KeyCustomerVO>`（同 CUS-01 单行结构，但 `phone` 为**完整手机号**、`birthday` 为完整日期、`age` 为具体岁数——这三个字段列表接口不下发，只在这里返回；`phoneMasked` / `birthdayText` / `generationText` 仍一并返回）

> 前端大客户目录「查看」弹窗与「编辑」回填都走这个接口；列表点「查看」即可看到完整手机号与具体生日 / 年龄。

| code | message | 场景 |
|---|---|---|
| 1001 | 客户不存在或已被删除 | id 无效 |

#### CUS-06 新增大客户

`POST /api/customer` · 销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上 · `KeyCustomerController#create`

**入参**：`KeyCustomerSaveRequest`（§10.14）

**出参**：`Result<Long>` — 新客户 id

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护大客户档案 | 执行级非销售岗 |
| 1002 | 已存在同名客户：{name} | 姓名重复 |
| 1002 | 手机号 {phone} 已被客户「{name}」使用 | 手机号重复 |
| 1003 | 生日不能是未来日期 / 状态值只能是 1（维护中）或 0（停止维护） | 入参越界 |

#### CUS-07 编辑大客户

`PUT /api/customer/{id}` · 销售岗或主管级及以上

**入参**：`id` + `KeyCustomerSaveRequest`

**出参**：`Result<Void>`

> 全量保存：空字符串 / `null` 会**清空**对应字段；不传 `status` 保持原状态。重名与手机号查重均排除自身。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护大客户档案 | 无写权限 |
| 1001 | 客户不存在或已被删除 | id 无效 |
| 1002 | 同 CUS-06 | 改名 / 改号撞车 |
| 1003 | 同 CUS-06 | 入参越界 |

#### CUS-08 停止 / 恢复维护

`PUT /api/customer/{id}/status?status=0|1` · 主管级及以上 · `KeyCustomerController#updateStatus`

**出参**：`Result<Void>`

> 停止后档案与历史订单全部保留，仅退出生日提醒与 CUS-04 下拉；重复设置同一状态直接返回成功（幂等）。

| code | message | 场景 |
|---|---|---|
| 403 | 没有权限修改大客户维护状态，请联系管理员或主管 | 非主管级 |
| 1001 | 客户不存在或已被删除 | id 无效 |
| 1003 | 状态值只能是 1（维护中）或 0（停止维护） | status 非法 |

---

## 11. 个人消息接口

> 页面入口：右上角用户菜单 → **个人消息**（不占左侧菜单）。点开后是右侧抽屉：看列表 → 点某条看详情 → 填处理备注后「去处理」跳转到关联业务页面；抽屉底部「查看全部消息」进入 `/message/list` 列表页。

**隔离规则**：所有接口都限定「接收人 = 当前登录用户」，Service 逐条校验，查/改他人消息统一返回 `403`。入参里没有 `receiverId`，从设计上杜绝越权。

**状态流转**：`U 未读` → （查看详情 / 标记已读）→ `R 已读` → （去处理）→ `H 已处理`。已处理是终态，用来区分「看过了」和「办完了」；`handled=true` 的消息前端不再显示「去处理」按钮。

**给其他模块用**：审批流、订单、库存预警要推消息时，**不要**直接写 `sys_message` 表，调用 `MessageService.push(MessagePush)`：

```java
messageService.push(MessagePush.ofBiz(
        receiverId, "入库单待审批", "单号 RK20261106001，共 86 件",
        MessageDict.TYPE_APPROVAL, "INBOUND", inboundId, "/stock/inbound"));
```

`push` 不做权限校验（供内部流程调用），只做数据兜底：类型 / 优先级非法时回落到 `SYSTEM` / `N`，标题为空返回 `1003`。

### MSG-01 分页查询我的消息

`GET /api/message/page` · 登录用户 · `MessageController#page`

**入参**：Query

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| page | long | 否 | 1 | 页码，从 1 开始 |
| size | long | 否 | 20 | 每页条数，1~200 |
| msgType | String | 否 | — | 类型精确匹配，见 §13.8 |
| status | String | 否 | — | `U` / `R` / `H`，见 §13.9 |
| priority | String | 否 | — | `N` 普通 / `U` 紧急 |
| keyword | String | 否 | — | 标题或正文模糊匹配 |

**出参**：`Result<PageResult<MessageVO>>`

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 消息 ID |
| title | String | 标题 |
| content | String | 正文 |
| msgType / msgTypeText | String | 类型码 / 中文 |
| bizType | String | 业务对象类型，如 `ORDER` / `PRODUCT` / `INBOUND` |
| bizId | Long | 业务对象 ID，用于从消息定位单据 |
| bizUrl | String | 「去处理」跳转的前端路由；为空表示纯通知 |
| senderName | String | 发送人姓名，系统产生的消息为 `系统` |
| priority / priorityText | String | 优先级码 / 中文 |
| status / statusText | String | 状态码 / 中文 |
| unread / handled / urgent | Boolean | 派生布尔值，前端打红点、控按钮直接用 |
| readTime | DateTime | 首次读取时间 |
| handleTime | DateTime | 处理完成时间 |
| handleRemark | String | 处理备注 |
| createTime | DateTime | 创建时间 |

> 排序固定为「创建时间倒序 + id 倒序」，同秒创建的记录分页也不会重复或漏项。

**错误码**：`401` 未登录

### MSG-02 未读统计

`GET /api/message/summary` · 登录用户 · `MessageController#summary`

右上角头像红点、菜单里的未读数、下拉面板与消息中心顶部统计都用这一个接口，前端默认 60 秒轮询一次。

**出参**：`Result<MessageSummaryVO>`

| 字段 | 类型 | 说明 |
|---|---|---|
| total | Long | 消息总数 |
| unread | Long | 未读数 |
| urgentUnread | Long | 紧急且未读的条数 |
| handled | Long | 已处理条数 |
| byType | Array | 按类型统计，**固定返回全部类型**（含 0），顺序为审批 → 订单 → 库存 → 系统 |

`byType` 元素：

| 字段 | 类型 | 说明 |
|---|---|---|
| type | String | 类型码 |
| typeText | String | 类型中文 |
| total | Long | 该类型总数 |
| unread | Long | 该类型未读数 |

### MSG-03 消息类型字典

`GET /api/message/types` · 登录用户 · `MessageController#types`

**出参**：`Result<Array<{code, text}>>`，顺序固定：

```json
{ "code": 200, "data": [
  { "code": "APPROVAL", "text": "审批消息" },
  { "code": "ORDER", "text": "订单消息" },
  { "code": "INVENTORY", "text": "库存消息" },
  { "code": "SYSTEM", "text": "系统消息" }
] }
```

> 以后新增消息种类只需在 `MessageDict` 里追加一项，表结构不用改；前端 Tab 也按这个接口渲染。

### MSG-04 消息详情

`GET /api/message/{id}` · 登录用户 · `MessageController#detail`

**未读消息查看详情会自动置为已读**（并写 `readTime`），前端不用再单独调一次标记已读。

**出参**：`Result<MessageVO>`，结构见 MSG-01。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 无权操作他人的消息 | id 属于别人 |
| 1001 | 消息不存在或已被删除 | id 无效 |

### MSG-05 标记已读

`PUT /api/message/{id}/read` · 登录用户 · `MessageController#markRead`

幂等：已读 / 已处理的消息重复调用不报错，也不改 `readTime`。

**出参**：`Result<Void>`

### MSG-06 全部标为已读

`PUT /api/message/read-all?msgType=APPROVAL` · 登录用户 · `MessageController#markAllRead`

**入参**：Query `msgType` 可选；不传表示所有类型。只会把 `U` 的记录改成 `R`，不动已处理和已读的。

**出参**：`Result<Integer>`，实际更新条数（0 时 message 为「没有未读消息」）。

### MSG-07 处理消息

`PUT /api/message/{id}/handle` · 登录用户 · `MessageController#handle`

把状态置为 `H 已处理`、写 `handleTime`；如果消息从没读过，顺带补 `readTime`，避免出现「已处理但从未读」的矛盾数据。

**入参**：Path `id` + Body `MessageHandleRequest`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| remark | String | 否 | 处理备注 / 处理结果，≤ 255 字 |

**出参**：`Result<Void>`

### MSG-08 删除消息

`DELETE /api/message/{id}` · 登录用户 · `MessageController#delete`

逻辑删除，只能删自己的消息。

**出参**：`Result<Void>`

**错误码**：`403` 无权操作他人的消息 / `1001` 消息不存在或已被删除

### MSG-09 发送消息

`POST /api/message` · 主管级及以上 · `MessageController#send`

手工给指定员工发一条站内消息，用于运营通知与联调。业务模块内部的自动推送走 `MessageService.push`，不经过这个接口。

**入参**：Body `MessageSendRequest`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| receiverId | Long | 是 | 接收人 ID（`sys_user.id`），必须存在 |
| title | String | 是 | 标题，≤ 120 字 |
| content | String | 否 | 正文，≤ 1000 字 |
| msgType | String | 否 | `APPROVAL` / `ORDER` / `INVENTORY` / `SYSTEM`，默认 `SYSTEM` |
| bizType | String | 否 | 业务对象类型，≤ 30 字 |
| bizId | Long | 否 | 业务对象 ID |
| bizUrl | String | 否 | 「去处理」跳转路由，≤ 255 字 |
| priority | String | 否 | `N` 普通 / `U` 紧急，默认 `N` |
| remark | String | 否 | 备注，≤ 500 字 |

**出参**：`Result<Long>`，新消息 ID

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限发送消息，请联系管理员或主管 | 执行级 |
| 1003 | 请填写消息标题 / 标题不能超过 120 个字符 … | 参数校验失败 |
| 1001 | 接收人不存在或已被删除 | receiverId 无效 |

---

## 12. 个人待办接口

页面：**工作台**（`/home`）→ 今日工作计划。所有角色都能用，数据按当前登录用户隔离 —— 没有「查看别人待办」的接口，也没有「主管才能建待办」的限制，待办就是每个人的记事本。

表 `work_todo`，一条记录 = 某个人给自己排的一件事，用 `plan_date` 落到某一天。与 §11 个人消息的分工：

| | 个人消息 `sys_message` | 个人待办 `work_todo` |
|---|---|---|
| 谁产生 | 别人推给你（审批 / 订单 / 库存 / 系统） | 自己记下来 |
| 结束状态 | `H` 已处理 | `D` 已完成 |
| 在工作台的位置 | 右栏「待办事项」，点「去处理」跳业务页 | 左栏「今日工作计划」，勾选框直接完成 |

两者并排展示但**互不生成**：消息点「去处理」不会自动建待办，避免系统臆测「谁该干什么」。

### 12.1 共享结构 `TodoVO`

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| title | String | 待办标题 |
| content | String | 补充说明，可空 |
| planDate | String | 计划日期（`yyyy-MM-dd`） |
| priority | String | `H` 高 / `N` 普通 / `L` 低，见 §13.12 |
| priorityText | String | 后端翻译好的优先级文案 |
| status | String | `P` 待办 / `D` 已完成，见 §13.13 |
| statusText | String | 后端翻译好的状态文案 |
| done | Boolean | 是否已完成（= `status === 'D'`），前端勾选框直接用 |
| overdue | Boolean | 是否逾期（`planDate` 早于今天且未完成） |
| finishTime | String | 完成时间，未完成为空 |
| sortNo | Integer | 排序号 |
| createTime | String | 创建时间（ISO-8601） |

### 12.2 共享结构 `TodayTodoVO`

| 字段 | 类型 | 说明 |
|---|---|---|
| date | String | 今天日期（`yyyy-MM-dd`） |
| weekdayText | String | 星期文案，如 `星期六` |
| total | Long | 今日待办总数 |
| done | Long | 今日已完成 |
| pending | Long | 今日未完成（= `total - done`） |
| overdue | Long | 逾期未完成条数：`plan_date < 今天` 且 `status = 'P'`，**不含今天** |
| rate | Integer | 今日完成率 0~100，`total = 0` 时为 0 |
| items | `TodoVO[]` | 今日待办列表，排序规则见 TODO-01 |

**关键业务规则（后端强制）：**

- **数据只属于自己**：查询恒带 `user_id = 当前登录用户`；按 id 操作时先查出来比对归属，别人的待办返回 `403 只能操作自己的待办`。
- **状态只能通过 `TODO-07` 改**：编辑接口不接受 `status`，避免「编辑标题时顺手把已完成改回待办」。标记完成时写 `finish_time`，改回 `P` 时清空（字段策略 `ALWAYS`，否则 MyBatis-Plus 会跳过 null）。
- **优先级只能是 `H` / `N` / `L`**，不传默认 `N`；非法值返回 `1003 优先级只能是 H、N 或 L`。
- **排序**：未完成在前 → 优先级（高 → 普通 → 低）→ `sortNo` → 新建的在前（`id` 倒序）。分页接口用 SQL 的 `plan_date DESC, FIELD(status,'P','D'), sort_no ASC, id DESC`，口径一致。
- **计划日期默认今天**：新增时不传 `planDate` 就落到今天，工作台只展示当天；传昨天的日期会立刻计入 `overdue`。

### TODO-01 今日待办汇总

`GET /api/todo/today` · 登录用户 · `WorkTodoController#today`

工作台首屏只发这一个请求：列表 + 统计一次返回。

**出参**：`Result<TodayTodoVO>`，结构见 §12.2

**示例**

```json
{ "code": 200, "message": "操作成功", "data": {
  "date": "2026-11-07", "weekdayText": "星期六",
  "total": 5, "done": 2, "pending": 3, "overdue": 1, "rate": 40,
  "items": [
    { "id": 1, "title": "整理 11 月新品上架清单", "content": "按 IP 分类，标出限定款",
      "planDate": "2026-11-07", "priority": "H", "priorityText": "高",
      "status": "P", "statusText": "待办", "done": false, "overdue": false,
      "sortNo": 0, "createTime": "2026-11-07T09:07:29" }
  ]
} }
```

**错误码**：`401` 未登录

### TODO-02 分页查询我的待办

`GET /api/todo/page` · 登录用户 · `WorkTodoController#page`

**入参（Query，`TodoQuery`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| page | long | 否 | 1 | ≥1 | 页码 |
| size | long | 否 | 20 | 1~200 | 每页条数 |
| keyword | String | 否 | — | 模糊 | 同时匹配标题与补充说明 |
| status | String | 否 | — | 精确 | `P` / `D` |
| priority | String | 否 | — | 精确 | `H` / `N` / `L` |
| startDate | String | 否 | — | `yyyy-MM-dd` | 计划日期起（含） |
| endDate | String | 否 | — | `yyyy-MM-dd` | 计划日期止（含） |

**出参**：`Result<PageResult<TodoVO>>`，元素结构见 §12.1

**示例**

```http
GET /api/todo/page?page=1&size=20&startDate=2026-11-01&endDate=2026-11-30&status=P
```

**错误码**：`401` 未登录；`1003` 页码 / 每页条数越界

### TODO-03 待办字典

`GET /api/todo/dicts` · 登录用户 · `WorkTodoController#dicts`

**出参**：`Result<Map>`，两个固定顺序的数组

```json
{ "code": 200, "message": "操作成功", "data": {
  "priorities": [ { "code": "H", "text": "高" }, { "code": "N", "text": "普通" }, { "code": "L", "text": "低" } ],
  "statuses":   [ { "code": "P", "text": "待办" }, { "code": "D", "text": "已完成" } ]
} }
```

### TODO-04 待办详情

`GET /api/todo/{id}` · 登录用户 · `WorkTodoController#detail`

**出参**：`Result<TodoVO>`，结构见 §12.1

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1001 | 待办不存在或已被删除 | id 无效或已删除 |
| 403 | 只能操作自己的待办 | 该待办属于别人 |

### TODO-05 新增待办

`POST /api/todo` · 登录用户 · `WorkTodoController#create`

**入参（Body，`TodoSaveRequest`）**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| title | String | 是 | ≤120 | 待办标题，空白返回 `1003 请填写待办标题` |
| content | String | 否 | ≤500 | 补充说明 |
| planDate | String | 否 | `yyyy-MM-dd` | 不传默认今天 |
| priority | String | 否 | `H`/`N`/`L` | 不传默认 `N` |
| sortNo | Integer | 否 | — | 排序号，默认 0 |

**出参**：`Result<Long>`，新待办 ID

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 请填写待办标题 / 标题不能超过 120 个字符 / 优先级只能是 H、N 或 L | 参数校验失败 |

### TODO-06 编辑待办

`PUT /api/todo/{id}` · 登录用户 · `WorkTodoController#update`

入参同 TODO-05（全量提交）。**不含 `status`**：勾选完成请用 TODO-07。`content` 传空字符串表示清空（后端写 NULL）。

**出参**：`Result<Void>`

**错误码**：同 TODO-05，另加 `1001` 待办不存在或已被删除、`403` 只能操作自己的待办

### TODO-07 勾选 / 取消完成

`PUT /api/todo/{id}/status?status=D` · 登录用户 · `WorkTodoController#updateStatus`

**入参**：Query `status`，`P` 待办 / `D` 已完成

**出参**：`Result<Void>`；message 为「已完成」或「已恢复为待办」

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 1003 | 待办状态只能是 P 或 D | 非法状态值 |
| 1001 | 待办不存在或已被删除 | id 无效或已删除 |
| 403 | 只能操作自己的待办 | 该待办属于别人 |

### TODO-08 删除待办

`DELETE /api/todo/{id}` · 登录用户 · `WorkTodoController#delete`

逻辑删除：数据保留在库中，列表不再返回。

**出参**：`Result<Void>`

**错误码**：`401` 未登录、`1001` 待办不存在或已被删除、`403` 只能操作自己的待办

---

## 13. 枚举与常量

> 13.2「涉密等级」已随业务调整移除（v1.9），后续小节编号保持不变，避免破坏既有引用。

### 13.1 角色 `role`

| code | 文案 | group 板块 | level 层级 |
|---|---|---|:--:|
| ADMIN | 管理员 | 系统 | 3 管理级 |
| GM | 总经理 | 管理层 | 3 管理级 |
| FINANCE_MANAGER | 财务主管 | 财务 | 2 主管级 |
| FINANCE_STAFF | 财务专员 | 财务 | 1 执行级 |
| SALES_MANAGER | 销售主管 | 销售 | 2 主管级 |
| SALES_STAFF | 销售专员 | 销售 | 1 执行级 |
| LOGISTICS_MANAGER | 物流主管 | 物流 | 2 主管级 |
| LOGISTICS_STAFF | 物流专员 | 物流 | 1 执行级 |
| HR_MANAGER | 人事主管 | 人事 | 2 主管级 |
| HR_STAFF | 人事专员 | 人事 | 1 执行级 |
| MANAGER | 主管（通用） | 通用 | 2 主管级 |
| STAFF | 员工（通用） | 通用 | 1 执行级 |

> `MANAGER` / `STAFF` 是旧版通用角色，只为兼容存量账号保留，新录入请选具体角色。
> 新增角色只需在 `UserRole` 枚举追加一行（指定 group 与 level），表结构不用改，字典接口与前端下拉自动带上。

### 13.3 物流供应商 `supplierCode`

| code | 名称 | 参考首重价（元） | 参考续重价（元/kg） |
|---|---|---|---|
| SF | 顺丰速运 | 12.00 | 2.00 |
| JD | 京东物流 | 10.00 | 2.00 |
| ZTO | 中通快递 | 6.00 | 1.50 |
| YTO | 圆通速递 | 6.00 | 1.50 |
| YUNDA | 韵达快递 | 5.50 | 1.50 |
| STO | 申通快递 | 5.50 | 1.50 |
| JTSD | 极兔速递 | 5.00 | 1.50 |
| EMS | 中国邮政EMS | 12.00 | 3.00 |

### 13.4 运费区域 `zone`

| code | 中文 | 首重加价 | 续重加价 | 时效加价 |
|---|---|---|---|---|
| EAST | 华东 | 0 | 0 | 0 |
| NORTH | 华北 | 2 | 1 | 1 |
| CENTRAL | 华中 | 2 | 1 | 1 |
| SOUTH | 华南 | 2 | 1 | 1 |
| NORTHEAST | 东北 | 4 | 2 | 2 |
| SOUTHWEST | 西南 | 4 | 2 | 2 |
| NORTHWEST | 西北 | 6 | 3 | 3 |
| XINJIANG | 新疆 | 10 | 5 | 4 |
| TIBET | 西藏 | 13 | 8 | 5 |
| HMT | 港澳台 | 20 | 10 | 4 |

> 偏移量仅在 `LogisticsDataInitializer` 首次生成全国参考价时叠加到供应商基准价上；之后一律以 `logistics_price` 表为准。

### 13.5 ACG 作品类型 `workType`

| code | 文案 | 说明 |
|---|---|---|
| ANIME | 动画 | TV 动画 / 网络动画 |
| MANGA | 漫画 | 连载漫画 / 已完结漫画 |
| GAME | 游戏 | 手游 / 主机游戏 / 音游 |
| NOVEL | 轻小说 | 轻小说原作 |
| MOVIE | 剧场版 | 剧场版动画 / 电影 |
| OTHER | 其他 | 虚拟歌手、舞台剧等不好归类的 IP |

### 13.6 ACG 连载状态 `releaseStatus`

| code | 文案 | 说明 |
|---|---|---|
| ONGOING | 连载中 | 仍在更新，热度通常波动大 |
| FINISHED | 已完结 | 已完结，周边多为常青款 |
| UPCOMING | 待播出 | 已公布未上线，适合提前备货 |

### 13.7 ACG 潜力等级 `potentialLevel`

| code | 文案 | 潜力分 | 建议动作 |
|---|---|---|---|
| S | 重点主推 | ≥ 75 | 优先备货、主推位、锁定量 |
| A | 积极备货 | ≥ 62 | 正常加量，观察趋势 |
| B | 常规跟进 | ≥ 48 | 按常规节奏补货 |
| C | 谨慎 / 淘汰 | < 48 | 控制库存深度，逐步清货 |

> 等级是 `potentialScore` 的派生值，不落库、不可手工修改；潜力分口径见 §10.2。想调整分级只改 `AcgPotentialCalculator` 的阈值常量。

### 13.8 消息类型 `msgType`

| code | 文案 | 典型来源 |
|---|---|---|
| APPROVAL | 审批消息 | 入库单、商品资料变更等待审批 |
| ORDER | 订单消息 | 新订单、发货、签收异常 |
| INVENTORY | 库存消息 | 库位容量预警、盘点任务 |
| SYSTEM | 系统消息 | 维护通知、账号与权限变更 |

> 扩展方式：只在 `MessageDict.TYPE_ENTRIES` 里追加一项，数据库 `msg_type` 是 varchar 不用改表，前端 Tab 由 MSG-03 自动生成。

### 13.9 消息状态 `status`

| code | 文案 | 含义 | 可执行动作 |
|---|---|---|---|
| U | 未读 | 还没看过 | 查看（自动已读）、标记已读、处理、删除 |
| R | 已读 | 看过了，还没办 | 处理、删除 |
| H | 已处理 | 已办完（终态） | 删除 |

### 13.10 消息优先级 `priority`

| code | 文案 | 前端表现 |
|---|---|---|
| N | 普通 | 无额外标识 |
| U | 紧急 | 卡片左侧红色边框 + 红色「紧急」标签；未读紧急数在 summary 里单独统计 |

### 13.11 货架状态 `status`

| code | 文案 | 含义 | 前端表现 |
|---|---|---|---|
| A | 正常 | 可正常存取 | 绿色标签 |
| B | 维护中 | 检修 / 整理中，暂不存取 | 橙色标签 |
| D | 停用 | 已停用 | 灰色标签 |

> 注意与仓库状态区分：仓库的「盘库中」是 `C`，货架的「维护中」是 `B`，两套状态互不影响。

### 13.12 待办优先级 `priority`

| code | 文案 | 前端表现 |
|---|---|---|
| H | 高 | 红色标签，排序最靠前 |
| N | 普通 | 蓝色标签 |
| L | 低 | 灰色标签，排在同状态最后 |

### 13.13 待办状态 `status`

| code | 文案 | 含义 | 前端表现 |
|---|---|---|---|
| P | 待办 | 还没做 | 复选框未勾选 |
| D | 已完成 | 已勾掉，`finish_time` 有值 | 复选框勾选 + 标题划线置灰 |

### 13.14 入库类型 `inboundType`（`direction = IN`）

| code | 文案 | 含义 |
|---|---|---|
| P | 采购入库 | 向供应商采购到货 |
| R | 退货入库 | 客户 / 渠道退货入库 |
| T | 调拨入库 | 其他仓库调入（转储自动生成，也可手工录入） |
| O | 其他入库 | 盘点盈亏、赠品等 |

> 新增类型只需在 `InboundType` 常量类追加一行，字典接口与前端下拉自动带上；已入库的历史数据不要改 code。

### 13.15 出入库单状态 `status`

两个方向共用同一套编码，但文案不同：

入库（`direction = IN`）：

| code | 文案 | 含义 | 可编辑 | 可删除 | 可确认 | 可作废 |
|---|---|:--:|:--:|:--:|:--:|:--:|
| D | 待入库 | 草稿，还没确认 | ✅ | ✅ | ✅ | ✅ |
| C | 已入库 | 已确认，计入本月入库统计 | ❌ | ❌ | ❌ | ✅ |
| X | 已作废 | 单据作废，仅留档 | ❌ | ❌ | ❌ | ❌ |

出库（`direction = OUT`）：

| code | 文案 | 含义 | 可编辑 | 可删除 | 可确认 | 可作废 |
|---|---|:--:|:--:|:--:|:--:|:--:|
| C | 已出库 | 保存即生效，库存已扣减 | ❌ | ❌ | — | ✅ |
| X | 已作废 | 单据作废，库存已加回 | ❌ | ❌ | — | ❌ |

> 出库**没有 `D` 草稿态**，也就没有「编辑 / 删除 / 确认」这三个动作 —— 填错只能作废重开。
> 具体文案一律走 `InboundStatus.labelOf(status, direction)`，只传 status 会按入库翻译（历史重载，新代码不要用）。

### 13.16 请假类型 `leaveType`

| code | 文案 | 说明 |
|---|---|---|
| A | 事假 | 个人事务，按天 / 半天计 |
| B | 病假 | 建议在事由里写明就诊情况 |
| C | 年假 | 计入年假余额（余额功能暂未开放，仅做类型区分） |
| D | 调休 | 与加班时长对应，用于抵扣 |
| E | 婚假 | 长期假，跨天按天数累加 |
| F | 产假 | 长期假，跨天按天数累加 |
| G | 其他 | 兜底类型，需在事由里说明 |

> 新增类型只需在 `LeaveType` 常量类追加一行，`LV-04` 字典接口与前端下拉自动带上；历史数据不要改 code。

### 13.17 加班类型 `overtimeType`

| code | 文案 | 说明 |
|---|---|---|
| W | 工作日加班 | 下班后继续工作 |
| O | 休息日加班 | 周六 / 周日 |
| H | 节假日加班 | 法定节假日 |

> 三种类型目前只做分类标记与统计区分，不参与薪资折算；后续接薪资时按类型配不同倍率。

### 13.18 申请单状态 `status`（请假 / 加班共用）

| code | 文案 | 可编辑 | 可撤销 | 可审批 | 可删除 |
|---|---|:--:|:--:|:--:|:--:|
| P | 待审批 | ✅ | ✅ | ✅ | ✅ |
| A | 已通过 | ❌ | ❌ | ❌ | ❌ |
| R | 已驳回 | ❌ | ❌ | ❌ | ❌ |
| C | 已撤销 | ❌ | ❌ | ❌ | ❌ |

- `A` / `R` / `C` 都是终态，要改只能重新提交一张新单；
- 审批只认 `P`，且**不能审批自己提交的单**（服务端拦截，返回 `403`）；
- 审批更新带 `status = 'P'` 条件，并发下第二个人会拿到「单据已被处理」。

### 13.19 考勤状态 `checkInStatus` / `checkOutStatus`

上班卡（`checkInStatus`）：

| code | 文案 | 判定 |
|---|---|---|
| N | 正常 | 打卡时间 ≤ 09:00 |
| L | 迟到 | 打卡时间 > 09:00 |

下班卡（`checkOutStatus`）：

| code | 文案 | 判定 |
|---|---|---|
| N | 正常 | 打卡时间 ≥ 18:00 |
| E | 早退 | 打卡时间 < 18:00 |
| M | 未打卡 | 非销售岗但下班时间留空 |
| X | 免打卡 | 销售岗（`SALES_MANAGER` / `SALES_STAFF`）只打上班卡 |

> 判定统一由 `AttendanceRule` 一处实现，Service 与种子数据初始化器共用，避免两套规则漂移；
> 两个状态的 code 空间独立（上班只有 N / L，下班有 N / E / M / X），互不干扰。
> 销售岗下班时间一律落库为 `NULL`，前端表单选中销售员工后自动禁用下班时间选择器。

### 13.20 出入库方向 `direction`

| code | 文案 | 含义 | 状态集 | 单号前缀 |
|---|---|---|---|---|
| IN | 入库 | 货进仓库 | `D` 待入库 / `C` 已入库 / `X` 已作废 | `RK` |
| OUT | 出库 | 货出仓库（销售 / 报损 / 领用 / 盘亏等） | `C` 已出库 / `X` 已作废 | `CK` |

> 存 `char(3)`。`StockDirection.isOut(direction)` 是唯一判断入口，别在各处散写 `"OUT".equals(...)`。
> 不传 `direction` 时一律按 `IN` 处理，保证老调用方（v2.0 的入库单接口）行为不变。

### 13.21 出库类型 `inboundType`（`direction = OUT`）

| code | 文案 | 含义 | 前端可选 |
|---|---|---|:--:|
| S | 销售出库 | 正常销售发货 | ✅ |
| D | 报损出库 | 破损、报废、过期 | ✅ |
| U | 领用出库 | 内部领用、样品、赠品 | ✅ |
| A | 盘点盘亏 | 盘点发现少了 | ✅ |
| T | 调拨出库 | 库位间转移（转储自动生成） | ❌ |

> `T` 只由 `TransferService` 内部写入，`OutboundType.isValid()` 只认前四项 —— 手工出库单传 `T` 会被 `1003` 挡下。
> 出库只记录「成本」，不记录售价：`unitPrice` / `amount` 由后端按源库位加权均价结转。

### 13.22 转储状态 `status`

| code | 文案 | 含义 | 可作废 |
|---|---|---|:--:|
| W | 待审核 | 新建申请已提交，库存未变动，等待主管级及以上审核（可通过 / 驳回） | ❌（需先审核） |
| A | 转储中 | 审核已通过，库存尚未变动，等待物流岗或管理员点击「完成转储」 | ✅（直接作废，不动库存） |
| C | 已转储 | 库存已搬动、两条台账已生成，计入本月转储统计（按 `completeTime`） | ✅（回滚两端库存、台账置 X） |
| R | 已驳回 | 审核未通过，库存未变动，终态 | ❌ |
| X | 已作废 | 已作废，终态；`completeTime` 有值说明是已转储后作废（库存已回滚），为空说明完成前作废 | ❌ |

> 流程：`W 待审核 → A 转储中 → C 已转储`；`W → R 已驳回`；`A / C → X 已作废`。审核与查询的所有流转都会校验当前状态，非法流转返回 `1000`。

### 13.23 供应商渠道类型 `type`

| code | 文案 | 含义 | 必填项 |
|---|---|---|---|
| C | 企业合作 | 公司对公司批发，有合同和发票，走对公账户 | 名称 |
| I | 个人商户 | 个体户 / 同行个人转让，多为微信口头约定 | 名称 |
| P | 电商平台 | 拼多多 / 抖音 / 淘宝等线上店铺 | 名称、`platform`，且 `shopName` 与 `purchasePlace` 至少一个 |
| S | 线下门店 | 实体店 / 漫展 / 逛街顺手买 | 名称、`purchasePlace` |

> 后两类的共同点是「一次性、难复购」，所以额外要求能说清「在哪买的」—— 否则事后无法追溯这批货的来源。
> 切类型时后端会清掉不属于该类型的字段：`C`/`I` 不保留 `platform`/`shopName`/`purchasePlace`，只有 `P` 保留店铺信息。

### 13.24 电商平台 `platform`

只在 `type=P` 时有值。

| code | 文案 |
|---|---|
| PDD | 拼多多 |
| DY | 抖音 |
| TB | 淘宝 |
| TM | 天猫 |
| XY | 闲鱼 |
| OTHER | 其他平台 |

> 编码用 2~3 位字母而不是单字符：单字符会和渠道类型的 `C`/`I`/`P`/`S` 撞车，排查日志时「P 是平台还是拼多多」会成为负担。
> 新增平台只需在 `SupplyPlatform` 里加一行，SUP-03 字典与前端下拉自动带上，不用改表结构。

---

### 13.25 价格变更类型 `changeType`

描述**整张单在做什么**，只影响展示与筛选，不参与权限判断（谁能提交、谁能审由申请人层级决定）。

| code | 文案 | 含义 |
|---|---|---|
| S | 单条新增 | 给某条路线补一档价格 |
| U | 单条修改 | 调整某条路线的首重 / 续重 / 时效 / 目的地 |
| D | 单条删除 | 下线某条路线 |
| T | 启停变更 | 只改状态，不动价格 |
| B | 批量设置全国价 | 某供应商从固定出发地发往全国的一整套价格，明细里 `CREATE` 与 `UPDATE` 混在一起 |

> 拆这五类是为了让审批人一眼看出改动的性质：单条调价要逐条核对，批量设置要核对整套价格体系，删除和启停则直接影响能不能报出价。

### 13.26 价格变更明细动作 `action`

描述**这一条明细在做什么**。批量设置全国价里既有已存在省份的 `UPDATE`，也有第一次录入的 `CREATE`，审批通过时要分别走 update 与 insert。

| code | 文案 | 通过时 | 驳回 / 撤销时 |
|---|---|---|---|
| CREATE | 新增 | `insert` 一条价格，回写 `price_id` | 无副作用 |
| UPDATE | 修改 | 按明细新值覆盖该条价格 | 还原 `status` 为 `before_status` |
| DELETE | 删除 | 逻辑删除该条价格 | 还原 `status` 为 `before_status` |
| STATUS | 启停 | 只改 `status` | 还原 `status` 为 `before_status` |

> 单据状态复用 §13.18 的申请单状态（`P` 待审批 / `A` 已通过 / `R` 已驳回 / `C` 已撤销），不另立枚举。

### 13.27 物流单状态 `status`

物流单（`logistics_order`）专用，与出入库单状态（§13.15）不是一套：那边是「库存是否生效」，这边是「包裹在哪」。

| code | 文案 | 含义 | 可做的操作 |
|---|---|---|---|
| C | 已创建 | 刚录单，还没交给快递 | 编辑、删除、发货、取消 |
| T | 运输中 | 快递已揽收，`shipTime` 有值 | 确认到达、取消 |
| A | 已到达 | 终态，`arriveTime` 有值 | 只读 |
| X | 已取消 | 终态 | 只读 |

流转：`C → T → A`、`C → X`、`T → X`，**单向不可回退**。

> 物流单列表（`LOD-09`）的「统一状态」是列表口径，除本表的 `C/T/A/X` 外还有三个虚拟行状态：`PENDING_SHIP`（销售待发货）、`PENDING_RECEIVE`（回收待接收）、`RECEIVED`（回收已接收），仅用于 `LOD-09` / `LOD-10` 的 `status` 入参与返回，不落库。

### 13.28 员工信息变更单状态 `status`

`sys_user_change.status` 专用，复用 P/A/R/C 四个字母，但**不是** §13.18 的请假 / 加班状态。

| code | 文案 | 含义 | 可做的操作 |
|---|---|---|---|
| P | 待审批 | 人事专员已提交，员工档案尚未改动 | 主管通过 / 驳回、申请人撤销 |
| A | 已通过 | `afterData` 已写回员工档案 | 只读（终态） |
| R | 已驳回 | 员工档案未改动 | 只读（终态） |
| C | 已撤销 | 申请人主动撤回，员工档案未改动 | 只读（终态） |

流转：`P → A / R / C`，**单向不可回退**。

### 13.29 大客户维护状态 `status`

`key_customer.status` 专用。

| code | 文案 | 含义 | 可做的操作 |
|---|---|---|---|
| 1 | 维护中 | 在服务名单内 | 参与生日提醒、出现在录单客户下拉、可编辑 |
| 0 | 停止维护 | 客户暂不跟进（不是删除） | 档案与历史订单保留，退出生日提醒与录单下拉，可随时恢复 |

> 本模块**不提供删除**：客户成过交后订单里留有 `customer_id`，删档案会让「买过什么」断链。停止维护是唯一的下线方式。
> 与 `sales_order.status` 的 `X 已取消` 无关，两个 `status` 字段分属不同表。

### 13.30 回收单状态 `status`

`recycle_order.status` 专用（`RecycleStatus`），二手商品回收单的生命周期。

| code | 文案 | 含义 | 可做的操作 |
|---|---|---|---|
| P | 待收货 | 回收单已建，等客户把货寄到工作室 | 可编辑；可确认收货（→ R）；可取消（→ X） |
| R | 待验货 | 工作室已收到客户寄来的包裹，等验货 | 可验货处理：收购打款（→ D）或退回（→ J） |
| D | 已收购 | 验货通过，已按最终收购价打款给客户 | 终态，只读（二次上架 / 拍卖不在本系统） |
| J | 已退回 | 验货未通过，货已寄回客户（必填退回原因） | 终态，只读 |
| X | 已取消 | 待收货阶段客户反悔 / 录错 | 终态；**仅此状态可删除** |

流转：`P → R / X`，`R → D / J`，**单向不可回退**，原地不动也拒绝（返回 `1000`）。
`D / J / X` 为终态，不再流转。`P → R` 写入 `receivedTime`；`R → D` 必须传 `payAmount` 并写入 `purchasedTime` / `payTime`；`R → J` 必须传 `rejectReason`；`P → X` 只改状态。

### 13.31 回收商品成色 `itemCondition`

`recycle_order.item_condition` 专用（`RecycleItemCondition`），可空（客户说不清成色时先不填）。

| code | 文案 | 含义 |
|---|---|---|
| MISB | 全新未拆 | 盒未拆封（Mint In Sealed Box） |
| OPENED | 已拆未摆 | 盒在、内袋未拆或仅开盒检查 |
| DISPLAYED | 已摆无盒 | 摆件 / 无原盒 |
| DAMAGED | 有损 / 缺件 | 断件、掉漆、配件缺失 |

> 成色为客户建单时自述，最终以工作室验货为准（直接决定最终收购价 `payAmount`）。

### 13.32 储值卡模板状态 `status`

`prepaid_card_template.status` 专用（`PrepaidTemplateStatus`），模板是否可用于售卡。

| code | 文案 | 含义 |
|---|---|---|
| 1 | 启用 | 默认值；出现在「客户购买储值卡」的模板下拉里，可售卡 |
| 0 | 停用 | 不出现在售卡下拉（`PRE-03` 默认只返回启用）；**已售出的卡不受影响**，仍按售卡快照执行。有售卡记录的模板不能删除，只能停用 |

### 13.33 储值卡订单状态 `status` / 显示状态 `displayStatus`

`prepaid_card_order` 落库的 `status`（`PrepaidCardStatus`）只记**交易事实**，过期与否由到期时间推导，不跑定时任务。

**落库状态 `status`**

| code | 文案 | 含义 |
|---|---|---|
| A | 生效 | 默认值；售出的卡未作废、未退卡（是否过期看 `expireTime`） |
| C | 已作废 | 终态；不可恢复，**仅此状态可删除** |
| R | 已退卡 | 终态（售后退卡结算）；记录 `refundType / refundAmount / refundTime / refundReason / refundOperator`，不可作废 / 延期 / 删除 / 重复退卡 |

**显示状态 `displayStatus`**（出参 `PrepaidOrderVO.displayStatus` / 列表筛选 `status` 入参，`PrepaidCardStatus.displayOf` 推导）

| code | 文案 | 推导条件 | 可做的操作 |
|---|---|---|---|
| A | 生效中 | `status = A` 且 `expireTime` 非空且 `expireTime > now` | 可申请一次延期（模板 `extendMonths > 0` 且未延期过）、可作废 |
| E | 已过期 | `status = A` 且 `expireTime` 非空且 `expireTime <= now` | 可申请一次延期（同上，延后到期时间从 `now` 起算）、可作废 |
| L | 长期有效 | `status = A` 且 `expireTime IS NULL`（模板无有效期月数） | 无到期日、不支持延期；可作废 |
| C | 已作废 | `status = C` | 终态，可删除 |
| R | 已退卡 | `status = R` | 终态，保留记录与流水，不可退卡 / 消费 / 退货回退 / 作废 / 延期 / 删除 |

> 筛选 `status=A` 是「生效中（未过期）」，不包含长期有效（`L` 单独筛）；`status=E` 只看已过期未作废的卡。`expired` 字段等价于 `displayStatus = E`。

### 13.34 储值卡售后流水类型 `type`（`prepaid_card_flow.type`）

| code | 文案 | 含义 |
|---|---|---|
| C | 消费扣款 | 客户用卡内余额消费：按到账面额减少余额（含赠送部分），`consumed_amount` 累加 |
| T | 退货回退 | 用卡消费的订单发生退货：把消费金额退回卡内，`returned_amount` 累加（余额回补） |
| F | 退卡结算 | 办理退卡时按规则退款，写 `status = R` 与 `refund_*` 字段 |

### 13.35 退卡方式 `refundType` / `refundMode`（`PrepaidRefundType`）

| code | 文案 | 条件 / 计算 |
|---|---|---|
| FULL | 全额退（未消费） | 净消费（`consumed_amount − returned_amount`）为 0（从未消费，或消费已全部退货回退）→ 退实付 `payAmount` |
| PROPORTIONAL | 按比例退（已消费） | 净消费 > 0 → 应退 = 剩余余额（到账 − 已消费 + 退货回退）× 折扣率（`payAmount ÷ totalAmount`），四舍五入保留 2 位 |

---

## 14. 销售订单接口

> 页面：**订单管理 → 所有订单**。落库 `sales_order`（主表）+ `sales_order_item`（明细）。
> 设计原则：订单只记「交易事实」，**不直接扣库存**（库存增减由出库单负责）；金额一律由后端按明细重算，前端只显示。

### 14.0 通用约定

| 项 | 约定 |
|---|---|
| 金额口径 | `itemAmount = Σ(unitPrice × quantity)`；`payAmount = itemAmount + freightAmount − discountAmount`，结果小于 0 时收口为 `0`。**前端不参与计算**，避免两边差一分钱 |
| 单号 `orderNo` | 留空时后端生成 `SO + yyyyMMdd + 4 位流水`；手填时要求**同一渠道内**不重复（不同渠道的原始单号允许撞车，不设数据库唯一索引），重复报 `1002` |
| 状态流转 | `W 待审批 ──审批通过──▶ P 待发货 → S 已发货 → D 已完成`；`W / P / S` 可取消成 `X`；`W ──审批驳回──▶ R 已驳回`（终态）。单向不可回退，原地不动也拒绝；**`W→P` / `W→R` 只能走审批接口 `ORD-10`**，`ORD-07` 传 `P` / `R` 会返回 `1000` |
| 编辑 / 删除限制 | 仅「待发货 P」可改商品明细（待审批中禁止编辑改价，避免绕过审批）；**待审批 / 待发货 / 已驳回 / 已取消可删**，`S` / `D` 不可删（已产生真实履约，需保留对账） |
| 商品明细 | `productId` 可空（渠道独有款未建档，只留名称快照）；`productName` / `productCode` / `unitPrice` / `retailPrice` 均为**下单时快照**，商品后来改名改价不影响历史单 |
| 建议零售价与低价审批 | 保存明细时按 `productId` 回查 `figure_product.retail_price` 写入 `sales_order_item.retail_price`（不信任前端传的零售价）；任一行满足 `retailPrice > 0 && unitPrice < retailPrice` 即视为低价单：`ORD-05` 新增落 `W 待审批`（否则 `P`），`ORD-06` 编辑后出现低价行重新进入 `W` 并清空旧审批留痕。审批（`ORD-10`）仅**主管级及以上**（`UserRole.canManage`）可操作，销售专员可录低价单但不能自审；通过 → `P`，驳回 → `R`（驳回原因必填） |
| 权限 | 查询对所有登录用户开放；写操作限**销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上**，越权返回 `code=403`「只有销售岗或主管可以…」 |
| 关联大客户 | `customerId` 可空。传了则校验 `key_customer` 存在；`customerName` / `customerPhone` 未填时用档案值补齐，填了则以入参为准（渠道昵称常与档案姓名不同）。查询时可按 `customerId` 过滤 |
| 客户电话脱敏 | 列表查询（`ORD-01`）**不下发完整手机号**：`customerPhone` 不出现在响应 JSON（为 `null` 被 Jackson 省略），只返回 `customerPhoneMasked`（保留前 3 后 4、固定 4 个星号，如 `138****8001`；带空格 / `-` / `+86` 前缀先规整再打码）；详情接口（`ORD-04`）仍返回完整 `customerPhone`（供前端操作栏「眼睛」按需查看与编辑弹窗回填）；`keyword` 仍支持按完整客户电话模糊搜索，但出参同样脱敏 |

**渠道枚举（`channel`）**

| 编码 | 名称 |
|---|---|
| `PDD` | 拼多多 |
| `DOUYIN` | 抖音直播 |
| `MINIAPP` | 微信小程序 |
| `TAOBAO` | 淘宝 / 天猫 |
| `JD` | 京东 |
| `XHS` | 小红书 |
| `WECHAT` | 微信私域 |
| `OFFLINE` | 线下门店 |
| `OTHER` | 其他 |

**状态枚举（`status`）**

| 编码 | 名称 | 可做的操作 |
|---|---|---|
| `W` | 待审批 | 存在低于建议零售价的明细，**不可编辑**；主管级及以上可审批通过 → `P` / 审批驳回 → `R`（`ORD-10`）；可取消 → `X`、可删除 |
| `P` | 待发货 | 编辑明细、发货 → `S`、取消 → `X`、删除 |
| `S` | 已发货 | 标记完成 → `D`、取消 → `X` |
| `D` | 已完成 | 终态，无操作 |
| `R` | 已驳回 | 终态（低价审批被驳回），可删除 |
| `X` | 已取消 | 终态，可删除 |

### 14.1 `SalesOrderVO`（订单）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| orderNo | String | 订单号 |
| channel / channelText | String / String | 渠道编码 / 中文名 |
| status / statusText | String / String | 状态码 / 文案：`W` 待审批 / `P` 待发货 / `S` 已发货 / `D` 已完成 / `R` 已驳回 / `X` 已取消 |
| customerName | String | 客户昵称 / 姓名 |
| customerPhone | String | 客户电话（**仅 `ORD-04` 详情返回明文；`ORD-01` 列表不下发，恒为 `null` 不序列化**） |
| customerPhoneMasked | String | 客户电话掩码，如 `138****8001`（列表与详情都返回；未留电话为 `null`） |
| warehouseId | Long | 发货仓库 ID（`warehouse.id`），即发货地址；老订单可为空 |
| warehouseName | String | 发货仓库名称，如「上海库」；仓库已删除时为空 |
| warehouseAddress | String | 发货仓库地址，如「上海市浦东新区新川路180号」 |
| province / city / district | String | 收货地址三级：省 / 市 / 区。直辖市与省直辖县的 `city` 是「市辖区」「县」这类占位层 |
| addressDetail | String | 收货地址：街道 / 路名 + 门牌号 |
| receiverAddress | String | 完整收货地址，后端按「省 市 区 门牌号」拼好（占位市跳过），列表 / 详情 / 面单都读它 |
| orderTime | LocalDateTime | 下单时间 |
| totalQuantity | Integer | 件数合计，按明细重算 |
| itemAmount | BigDecimal | 商品金额合计（元） |
| freightAmount | BigDecimal | 运费（元） |
| discountAmount | BigDecimal | 优惠（元） |
| payAmount | BigDecimal | 实付（元） |
| shipTime / finishTime | LocalDateTime | 发货 / 完成时间，由状态流转写入 |
| approveUserId | Long | 审批人 ID（审批过的订单才有值；未审批为空，不出现在 JSON 中） |
| approveUserName | String | 审批人姓名快照 |
| approveTime | LocalDateTime | 审批时间 |
| approveRemark | String | 审批意见（通过可留空；驳回必填原因） |
| belowRetail | Boolean | 是否存在低于建议零售价的明细（列表 / 详情都返回；无零售价或不低于时为 `false`） |
| canApprove | Boolean | 当前登录用户能否审批本单：仅「待审批 `W`」且**主管级及以上**为 `true` |
| operator | String | 经办人（下单时的登录用户姓名） |
| remark | String | 备注；状态流转追加「[时间] 状态：备注」、审批追加「[时间] 审批通过 / 审批驳回：意见」留痕行 |
| itemCount | Integer | 明细行数（几款） |
| productSummary | String | 商品摘要，如「初音未来、Saber 等 3 款」 |
| items | `List<SalesOrderItemVO>` | 明细，**仅详情接口返回** |
| canEdit | Boolean | 仅「待发货 `P`」为 true；待审批 / 已发货 / 已完成 / 已驳回 / 已取消均不可编辑 |
| canDelete | Boolean | 待审批 / 待发货 / 已驳回 / 已取消为 true |
| canCancel | Boolean | 待审批 / 待发货 / 已发货为 true |
| nextStatus / nextStatusText | String | 下一站状态与按钮文案：`S/发货`、`D/标记完成`；**待审批（走审批接口）与终态为空** |
| createTime / updateTime | LocalDateTime | 审计字段 |

**`SalesOrderItemVO`（明细）**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | Long | 主键 |
| productId | Long | 手办商品 ID，可空 |
| productName | String | 商品名称快照 |
| productCode | String | SKU 快照 |
| unitPrice | BigDecimal | 成交单价（元），可改价（可与建议零售价不同） |
| retailPrice | BigDecimal | 建议零售价快照（元）；未关联商品 / 商品已删除 / 未设零售价时为空（不出现在 JSON 中） |
| belowRetail | Boolean | 本行成交单价是否低于建议零售价：`retailPrice > 0 && unitPrice < retailPrice` |
| quantity | Integer | 件数 |
| amount | BigDecimal | 小计 = 单价 × 件数，后端算 |
| remark | String | 备注 |

### 14.2 `SalesOrderSaveRequest`（新增 / 编辑入参）

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| orderNo | String | 否 | ≤ 40，同渠道内唯一 | 留空自动生成 |
| channel | String | 是 | 渠道枚举 | 销售渠道 |
| customerName | String | 否 | ≤ 50 | 客户昵称 / 姓名 |
| customerPhone | String | 否 | ≤ 30 | 客户电话 |
| warehouseId | Long | 否 | 须为未删除的正常仓 | 发货仓库（发货地址）。**留空**：新增默认取首个「使用中 + 正常仓」（上海库），编辑保持原值；退货仓（`is_return='Y'`）传了返回 `1003` |
| province / city / district | String | 否 | 各 ≤ 50 | 收货地址三级（省 / 市 / 区）。三段要么都不传（走 `receiverAddress` 整串），要么传齐；有市无省、有区无市返回 `1003` |
| addressDetail | String | 否 | ≤ 200 | 收货地址：街道 / 路名 + 门牌号 |
| receiverAddress | String | 否 | ≤ 500 | 完整收货地址。**新前端不用传**：后端按三段 + 门牌号拼；仅老版本前端 / 接口直传整串地址时才读，三段都不为空时以拼接结果为准 |
| orderTime | LocalDateTime | 是 | `yyyy-MM-dd HH:mm:ss` | 下单时间 |
| freightAmount | BigDecimal | 否 | ≥ 0，默认 0 | 运费 |
| discountAmount | BigDecimal | 否 | ≥ 0，默认 0 | 优惠 |
| remark | String | 否 | ≤ 500 | 备注 |
| items | `List<SalesOrderItemRequest>` | 是 | 至少 1 行 | 商品明细 |

**`SalesOrderItemRequest`**：`productId`（可选）、`productName`（必填 ≤ 200）、`productCode`（可选 ≤ 50）、`unitPrice`（必填 ≥ 0，2 位小数）、`quantity`（必填 ≥ 1）、`remark`（可选 ≤ 255）。**不含零售价**：零售价快照由后端按 `productId` 回查商品档案写入。同一商品允许多行，分别按各自 `unitPrice` 计价。

**`SalesOrderApprovalRequest`**（`ORD-10` 审批入参）：`approved`（Boolean，必填，`true` 通过 / `false` 驳回）、`remark`（可选 ≤ 500；**驳回时必填**，通过可留空）。

**`SalesOrderStatusRequest`**：`status`（必填，`S` / `D` / `X`；`W` 只能改成 `X`，`P` / `R` 必须走 `ORD-10`）、`remark`（可选，追加到订单备注留痕）。

### ORD-01 分页查询订单

`GET /api/orders/page` · 登录用户 · `SalesOrderController#page`

**查询参数（`SalesOrderQuery`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| page | long | 页码，默认 1，≥ 1 |
| size | long | 每页条数，默认 10，1~500 |
| keyword | String | 订单号 / 客户名 / 客户电话 / **商品名**模糊匹配 |
| channel | String | 渠道编码精确匹配 |
| status | String | `W` / `P` / `S` / `D` / `R` / `X`，留空查全部 |
| startDate / endDate | LocalDate | 下单时间区间（含当天），按 `order_time` 过滤 |

排序：`orderTime` 倒序，同时间按 id 倒序。

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "records": [
      {
        "id": 1,
        "orderNo": "SO202612010001",
        "channel": "PDD",
        "channelText": "拼多多",
        "status": "P",
        "statusText": "待发货",
        "customerName": "小林",
        "customerPhoneMasked": "138****8001",
        "orderTime": "2026-12-01T10:30:00",
        "totalQuantity": 1,
        "itemAmount": 699.00,
        "freightAmount": 8.00,
        "discountAmount": 0.00,
        "payAmount": 707.00,
        "itemCount": 1,
        "productSummary": "初音未来 雪未来 1/7",
        "belowRetail": false,
        "canEdit": true,
        "canCancel": true,
        "canDelete": true,
        "canApprove": false,
        "nextStatus": "S",
        "nextStatusText": "发货"
      }
    ],
    "total": 1,
    "page": 1,
    "size": 10,
    "pages": 1
  }
}
```

> 说明：上方示例为 `ORD-01` 列表出参，**不含 `customerPhone`**；`ORD-04` 详情在 `customerPhoneMasked` 之外额外返回完整 `"customerPhone": "13800138001"`（前端列表点操作栏「眼睛」时按 id 调详情取完整号码，刷新 / 翻页 / 重新查询恢复打码）。
> 低价单相关字段：`belowRetail` 表示订单存在低于建议零售价的明细；`canApprove` 仅「待审批 `W`」且当前登录用户为主管级及以上时为 `true`（前端据此在操作列显示「审批通过 / 审批驳回」按钮，待审批单无编辑按钮）。

### ORD-02 订单统计

`GET /api/orders/summary` · 登录用户

| 字段 | 类型 | 说明 |
|---|---|---|
| total | long | 订单总数（未删除） |
| pending | long | 待发货单数（`P`） |
| pendingApproval | long | 待审批单数（`W`，待主管审批的低价单） |
| monthOrders | long | 本月订单数（按 `orderTime` 所在自然月，**排除已取消 `X` 与已驳回 `R`**） |
| monthAmount | BigDecimal | 本月销售额（实付金额合计，排除已取消 `X` 与已驳回 `R`） |

### ORD-03 渠道 / 状态字典

`GET /api/orders/dicts` · 登录用户

```json
{ "code": 200, "message": "操作成功", "data": {
  "channels": { "PDD": "拼多多", "DOUYIN": "抖音直播", "MINIAPP": "微信小程序" },
  "statuses": { "P": "待发货", "W": "待审批", "S": "已发货", "D": "已完成", "R": "已驳回", "X": "已取消" }
} }
```

### ORD-04 订单详情

`GET /api/orders/{id}` · 登录用户 · 返回 `SalesOrderVO`（含 `belowRetail` / `canApprove` / 审批四字段），`items` 为完整明细（每行带 `retailPrice` / `belowRetail`）。**详情返回完整 `customerPhone`**（同时仍返回 `customerPhoneMasked`），供列表操作栏「眼睛」按需查看与编辑弹窗回填。

**错误码**：`1001 订单不存在或已删除`

### ORD-05 新增订单

`POST /api/orders` · 销售岗 / 主管级及以上 · `SalesOrderSaveRequest` → `Long`（新订单 id）

规则：`operator` 取当前登录用户姓名；金额按明细重算后落库；**初始状态由是否低价决定** —— 明细均未低于商品建议零售价（或无建议零售价）落 `P 待发货`，任一行成交单价低于零售价落 `W 待审批`（保存后不会直接变成待发货，需主管走 `ORD-10` 审批）。零售价快照由后端按 `productId` 回查商品档案写入明细，前端不传。

**发货地址口径**：`warehouseId` 指向 `warehouse.id`（只读仓库主数据，必须是正常仓，退货仓返回 `1003`）。留空时新增默认取首个「使用中 + 正常仓」（按 `sort_no` 升序，当前即上海库），编辑不传则保留原值；目前实际发货只有上海库，以后在仓库设置里新增正常仓即可直接选，不用改表。

**收货地址口径**：传 `province` / `city` / `district` / `addressDetail` 时，后端拼成 `receiverAddress`（单空格分隔，跳过 `市辖区` / `县` / `省直辖县级行政区划` 等占位市级节点）后落库；三段都不传时，把 `addressDetail`（或 `receiverAddress`）原样存进 `receiverAddress`，兼容接口直传整串地址。拼接结果超过 500 字返回 `1003`，不静默截断。

**错误码**

| code | message | 场景 |
|---|---|---|
| 1003 | 请选择销售渠道 / 请选择下单时间 / 请至少添加一款商品 / 件数至少为 1 … | 参数校验 |
| 1003 | 销售渠道不存在：xxx | `channel` 不在枚举内 |
| 1003 | 发货仓库不存在或已被删除 | `warehouseId` 查不到 |
| 1003 | 退货仓不能作为发货地址 | `warehouseId` 指向 `is_return='Y'` 的仓库 |
| 1003 | 收货地址请先选择省份 / 请选择城市 / 请选择区县 | 三级只传了后两级 |
| 1003 | 收货地址过长（xxx 字），请精简门牌号（最多 500 字） | 拼接结果超列宽 |
| 1002 | 该渠道下已存在订单号：xxx | 同渠道单号重复 |
| 403 | 只有销售岗或主管可以新增订单 | 无写权限 |

### ORD-06 编辑订单

`PUT /api/orders/{id}` · 销售岗 / 主管级及以上 · 明细**整体替换**（先删后插，同一事务）。

**仅「待发货 P」可编辑**；待审批 `W` 不允许编辑（避免改价绕过审批），其他状态也不可编辑。明细重建后重新判定低价：仍低于零售价 → 保持 / 重新进入 `W 待审批`，并清空审批人 / 审批时间 / 审批意见留痕；全部不低于 → `P 待发货`。

发货地址与新增同口径：传 `warehouseId` 时校验并更新，不传则保留原值。收货地址与新增同口径：传三级 + 门牌号时后端重拼 `receiverAddress`；老订单（三列为空、只有整串地址）不传三级时，`addressDetail` / `receiverAddress` 原样保存。

**错误码**：`1001 订单不存在或已删除`；`1000 「xxx」的订单不能改商品明细，只有「待发货」可以编辑`（`xxx` 为当前状态文案，如「待审批」「已发货」）；发货仓库 / 地址相关同 ORD-05。

### ORD-07 订单状态流转

`PUT /api/orders/{id}/status` · 销售岗 / 主管级及以上

合法流转：`P→S`（写 `shipTime`）、`S→D`（写 `finishTime`）、`P→X`、`S→X`、`W→X`。备注非空时追加一行留痕。

**待审批单限制**：`W→P`（通过）与 `W→R`（驳回）必须走 `ORD-10` 审批接口（有审批权限校验），用本接口改 `P` / `R` 会返回 `1000`；`R` 为终态、`X` 为终态，均不可再流转。

**错误码**：`1000 待审批订单请使用「审批通过 / 审批驳回」，不能直接改状态`；`1000 订单当前是「已发货」，不能改成「待发货」`

### ORD-08 删除订单

`DELETE /api/orders/{id}` · 销售岗 / 主管级及以上 · 逻辑删除，明细一并删除。

可删状态：`W 待审批`、`P 待发货`、`R 已驳回`、`X 已取消`。`S 已发货` / `D 已完成` 已产生真实履约记录，不可删除（要作废请走取消）。

**错误码**：`1000 「已发货」的订单不能删除：已经发货或完成，产生了真实履约记录…`（文案随当前状态变化）

### ORD-09 大客户购买记录

`GET /api/orders/purchase-history/{customerId}` · 登录用户 · `SalesOrderController#purchaseHistory`

大客户页面「购买记录」抽屉专用：一次返回**汇总 + 订单 + 每单明细**，前端不必先查订单再逐单查明细。

**入参**：`customerId`（`key_customer.id`）

**出参**：`Result<CustomerPurchaseHistoryVO>`

```
CustomerPurchaseHistoryVO {
  customerId, customerName,
  orderCount,        // 有效成交笔数，剔除 status='X'
  totalAmount,       // 累计实付，剔除 status='X'
  firstOrderTime, lastOrderTime,
  orders: [{
    id, orderNo, channel, channelText, status, statusText,
    orderTime, payAmount, totalQuantity,
    lines: [{ productName, productCode, quantity, unitPrice, amount }]
  }]
}
```

> **两个口径要分清**：汇总（`orderCount` / `totalAmount`）剔除已取消单 —— 取消单没产生成交；但 `orders` 列表**仍然带上已取消单并标注状态**，直接藏起来会让人以为漏单。前端在「列表条数 > 成交笔数」时提示「汇总不含已取消订单」。
> **上限保护**：单次最多返回 200 笔，避免极端客户一次拉爆页面；要看更早的单，去 ORD-01 按 `customerId` 筛选更合适。

| code | message | 场景 |
|---|---|---|
| 1001 | 客户不存在或已被删除 | `customerId` 无效 |

### ORD-10 订单审批（低价单）

`PUT /api/orders/{id}/approval` · **主管级及以上**（`UserRole.canManage`）· `SalesOrderController#approve`

低价单审批入口：录单 / 编辑时产生低于建议零售价的明细，订单进入 `W 待审批`，由主管在此通过或驳回。

**入参**

- Path：`id`（Long，必填）
- Body：`SalesOrderApprovalRequest`

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| approved | Boolean | **是** | `true` / `false` | `true` 通过 → `P 待发货`；`false` 驳回 → `R 已驳回` |
| remark | String | 否 | ≤ 500 字；**驳回必填** | 审批意见；通过可留空 |

**出参**：`Result<Void>`，`message` 为「已审批通过」或「已驳回」

```json
{ "code": 200, "message": "已审批通过" }
```

**规则**

- 仅「待审批 `W`」可审批；已通过 / 已驳回 / 已取消等状态返回 `1000`；
- 通过 → `P 待发货`（此后按正常订单发货）；驳回 → `R 已驳回`（终态，可删除）；
- 落库审批留痕：`approveUserId / approveUserName / approveTime / approveRemark`，备注追加 `[时间] 审批通过：意见` 或 `[时间] 审批驳回：意见`；
- 审批权只给主管级及以上：销售专员可以录低价单，但不能自审自己的单。

**错误码**

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以审批订单 | 执行级 / 销售专员调用 |
| 1001 | 订单不存在或已删除 | id 无效 |
| 1000 | 订单当前是「xxx」，不需要审批 | 状态不是 `W` |
| 1003 | 驳回请填写原因 | `approved=false` 且 `remark` 为空 / 纯空格 |

---

## 15. 回收系统接口

> 页面：**菜单 → 回收系统 → 二手商品回收列表**（`/recycle/list`，列表与统计）、**新增回收单**（`/recycle/create`，独立建单 / 编辑页）。
> 落库 `recycle_order`（单表，无明细表：一张回收单就是一位客户寄回的一件 / 一批货，名称与件数合计录在单头）。
> 业务流程：客户同意把闲置手办卖回工作室 → 建单（待收货）→ 客户寄货到工作室 → 工作室确认收货（待验货）→ 验货通过则按最终收购价收购并打款（已收购）；验货不通过则退回（已退回）。
> 二次上架 / 拍卖**不在本系统内**（后续由其他模块承接，回收单只负责把货从客户手里收回来并记清打款）。

### 15.0 通用约定

| 项 | 约定 |
|---|---|
| 金额口径 | `expectedAmount` 客户期望价 / `offerAmount` 我方初估报价 / `payAmount` 最终收购价（即打款金额）。三个金额互不换算，**最终成交以验货时的 `payAmount` 为准**；只有 `R → D` 才写 `payAmount`，退回 / 取消不产生打款 |
| 单号 `recycleNo` | 留空时后端生成 `RC + yyyyMMdd + 4 位流水`（取号包含已逻辑删除的记录，避免重号）；手填要求在未删除记录内唯一，重复报 `1002`；**编辑时忽略 `recycleNo`，保留原单号** |
| 状态流转 | `P 待收货 → R 待验货 → D 已收购`；`R → J 已退回`；`P → X 已取消`。单向不可回退、原地不动也拒绝（`1000`）；详见 §13.30 |
| 编辑 / 删除限制 | 仅「待收货」可编辑（`REC-06`）；仅「已取消」可删除（`REC-08`，逻辑删除）。已收购 / 已退回的单据要留档对账，不可删 |
| 可空字段 | 建单只强制客户姓名 + 回收商品名称 + 件数（≥1），展示图片 / 电话 / 成色 / 期望价 / 初估 / 寄回物流 / 备注都可后补；编辑传空（`null` 或空串）表示清空该项（实体可空字段均为 `FieldStrategy.ALWAYS`，如清掉填错的快递单号 / 初估报价 / 展示图片） |
| 展示图片 `imageUrl` | 每单一张展示图（≤500 字符，可空）：可填 `/uploads/products/...`（复用商品上传接口 `PRO-07 POST /api/product/upload` 返回地址，登录即可，任意角色，JPG / PNG / GIF / WEBP、≤5MB）或外链；列表在「回收单号」后单独一列展示缩略图（无图为「无图」占位，有图可点击放大），详情抽屉同步展示 |
| 客户电话脱敏 | 列表查询（`REC-01`）**不下发完整手机号**：`customerPhone` 不出现在响应 JSON（为 `null` 被 Jackson 省略），只返回 `customerPhoneMasked`（保留前 3 后 4、固定 4 个星号，如 `138****8001`；带空格 / `-` / `+86` 前缀先规整再打码）；详情接口（`REC-04`）仍返回完整 `customerPhone`（供前端操作栏「眼睛」查看与编辑回填）；`keyword` 仍支持按完整客户电话模糊搜索，但出参同样脱敏 |
| 关联大客户 | `customerId` 可空（散客也能收）；传了必须存在（未删除的 `key_customer`），否则 `1003`。`customerName` / `customerPhone` 未填时用档案补齐，填了则以入参为准（均为建单时的快照，档案改名换号不影响历史单） |
| 权限 | 查询（`REC-01`~`REC-04`）对所有登录用户开放；写操作（`REC-05`~`REC-08`）限**销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上**，越权返回 `code=403`「只有销售岗或主管级及以上可以维护回收单」。前端菜单「新增回收单」与 `/recycle/create` 路由守卫同口径 |
| 出参操作标识 | `RecycleOrderVO` 带 `canEdit / canReceive / canInspect / canCancel / canDelete`，由后端按「当前用户有写权限且状态允许」算好（`canReceive` = P 可确认收货，`canInspect` = R 可验货处理），前端据此渲染列表操作栏，避免「按钮能点但接口 403」 |

### 15.1 `RecycleOrderVO`（回收单）

```json
{
  "id": 1,
  "recycleNo": "RC202612180001",
  "imageUrl": "/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg",
  "customerId": 1,
  "customerName": "沈亦舟",
  "customerPhoneMasked": "138****8001",
  "itemName": "初音未来 1/7 手办 日版初版",
  "itemCondition": "MISB",
  "itemConditionText": "全新未拆",
  "quantity": 1,
  "expectedAmount": 680.00,
  "offerAmount": 600.00,
  "payAmount": null,
  "expressCompany": null,
  "trackingNo": null,
  "status": "P",
  "statusText": "待收货",
  "receivedTime": null,
  "purchasedTime": null,
  "payTime": null,
  "rejectReason": null,
  "remark": null,
  "operator": "系统管理员",
  "createTime": "2026-12-18T10:20:00",
  "updateTime": "2026-12-18T10:20:00",
  "canEdit": true,
  "canReceive": true,
  "canInspect": false,
  "canCancel": true,
  "canDelete": false
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 主键 |
| `recycleNo` | String | 回收单号 `RC + yyyyMMdd + 4 位` |
| `imageUrl` | String | 展示图片 URL（可空；`/uploads/products/...` 或外链），列表缩略图与详情共用 |
| `customerId` | Long | 关联大客户 `key_customer.id`，可空（散客） |
| `customerName` / `customerPhone` / `customerPhoneMasked` | String | 客户姓名 / **完整电话（仅 `REC-04` 详情返回；`REC-01` 列表不下发，恒为 `null` 不序列化）** / 打码电话（列表与详情都返回，如 `138****8001`） |
| `itemName` | String | 回收商品名称 / 描述 |
| `itemCondition` / `itemConditionText` | String | 成色编码（§13.31，可空）/ 中文名 |
| `quantity` | Integer | 回收件数 |
| `expectedAmount` / `offerAmount` / `payAmount` | BigDecimal | 客户期望价 / 我方初估报价 / 最终收购价（打款金额，仅 `R→D` 写入） |
| `expressCompany` / `trackingNo` | String | 客户寄回快递公司 / 快递单号（可空） |
| `status` / `statusText` | String | 状态编码（§13.30）/ 中文名 |
| `receivedTime` | LocalDateTime | 确认收货时间（`P → R`） |
| `purchasedTime` / `payTime` | LocalDateTime | 验货收购时间 / 打款时间（`R → D` 同时写入） |
| `rejectReason` | String | 验货未通过 / 退回原因（`R → J` 必填） |
| `remark` | String | 备注 |
| `operator` | String | 建单人（当前登录用户姓名） |
| `createTime` / `updateTime` | LocalDateTime | 建单 / 更新时间 |
| `canEdit` / `canReceive` / `canInspect` / `canCancel` / `canDelete` | Boolean | 当前用户可做的操作（见 §15.0） |

> 说明：上方示例为 `REC-01` 列表出参，**不含 `customerPhone`**；`REC-04` 详情在 `customerPhoneMasked` 之外额外返回完整 `"customerPhone": "13800138001"`（前端列表点操作栏「眼睛」时按 id 调详情取完整号码，刷新 / 翻页恢复打码）。

### 15.2 `RecycleOrderQuery`（`REC-01` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` | long | 否 | 页码，默认 `1` |
| `size` | long | 否 | 每页条数，默认 `10`（1~100） |
| `keyword` | String | 否 | 模糊匹配：回收单号 / 客户姓名 / 客户电话 / 商品名称 / 快递单号 |
| `status` | String | 否 | 状态精确过滤：`P / R / D / J / X`，留空查全部（非法值参数校验报错） |
| `itemCondition` | String | 否 | 成色过滤：`MISB / OPENED / DISPLAYED / DAMAGED`，留空查全部 |
| `startDate` / `endDate` | LocalDate | 否 | **建单日期**区间（含当天，`yyyy-MM-dd`） |
| `sortBy` | String | 否 | `createDesc` 最近建单（默认）/ `createAsc` 最早建单 / `payAmountDesc` 收购价从高到低 |

### 15.3 `RecycleOrderSaveRequest`（`REC-05` / `REC-06` 入参）

| 字段 | 类型 | 必填 | 校验 / 说明 |
|---|---|---|---|
| `recycleNo` | String | 否 | ≤40；新增留空自动生成，手填校验未删除记录内唯一；**编辑忽略** |
| `imageUrl` | String | 否 | ≤500（`@Size`「展示图片地址最多 500 个字符」）；展示图片 URL，可传 `/api/product/upload` 返回的 `/uploads/products/...` 或外链；传 `null` / 空串清空 |
| `customerId` | Long | 否 | 关联大客户 ID，传了必须存在（`1003`） |
| `customerName` | String | **是** | `@NotBlank` ≤80 |
| `customerPhone` | String | 否 | ≤30；`^$|^[0-9+\-\s]{6,30}$`（只接受数字、空格、+、-） |
| `itemName` | String | **是** | `@NotBlank` ≤200 |
| `itemCondition` | String | 否 | ≤20；填了必须是 `MISB / OPENED / DISPLAYED / DAMAGED`（`1003`） |
| `quantity` | Integer | **是** | `@NotNull @Min(1)` |
| `expectedAmount` | BigDecimal | 否 | ≥0，最多 10 位整数 2 位小数 |
| `offerAmount` | BigDecimal | 否 | ≥0，最多 10 位整数 2 位小数 |
| `expressCompany` | String | 否 | ≤50 |
| `trackingNo` | String | 否 | ≤60 |
| `remark` | String | 否 | ≤500 |

### 15.4 `RecycleOrderStatusRequest`（`REC-07` 入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | String | **是** | 目标状态：`R` 确认收货 / `D` 验货收购 / `J` 验货退回 / `X` 取消（`^[RDJX]$`） |
| `payAmount` | BigDecimal | 条件 | 目标为 `D` 时**必填**（最终收购价 / 打款金额，≥0，10 位整数 2 位小数），否则 `1003`「验货通过请填写最终收购（打款）金额」 |
| `rejectReason` | String | 条件 | 目标为 `J` 时**必填**（≤255），否则 `1003`「验货退回请填写退回原因」 |

### 15.5 接口详情

#### REC-01 `GET /api/recycle/page` 分页查询回收单

- 权限：登录用户。
- 入参：`RecycleOrderQuery`（§15.2），query string 绑定。
- 出参：`PageResult<RecycleOrderVO>`。
- 说明：默认按建单时间倒序；`endDate` 按次日零点前比较，包含当天最后一刻的单。**列表出参脱敏**：`customerPhone` 恒为 `null`（不序列化），只下发 `customerPhoneMasked`；`imageUrl` 随行返回。

#### REC-02 `GET /api/recycle/summary` 回收单统计

- 权限：登录用户。
- 出参：`RecycleSummaryVO`：

```json
{ "total": 5, "pendingReceive": 1, "pendingInspect": 1, "purchasedCount": 1, "purchasedAmount": 860.00 }
```

| 字段 | 说明 |
|---|---|
| `total` | 回收单总数（未删除） |
| `pendingReceive` | 待收货（`P`）单数 |
| `pendingInspect` | 待验货（`R`）单数 |
| `purchasedCount` | 已收购（`D`）单数 |
| `purchasedAmount` | 已收购单累计打款金额（仅统计状态 `D` 的 `payAmount`，退回 / 取消不计） |

- 说明：统计口径为全量未删除回收单，不随列表筛选条件变化。

#### REC-03 `GET /api/recycle/dicts` 回收单字典

- 权限：登录用户。
- 出参：`Map`，固定两个键：

```json
{
  "statuses": { "P": "待收货", "R": "待验货", "D": "已收购", "J": "已退回", "X": "已取消" },
  "conditions": { "MISB": "全新未拆", "OPENED": "已拆未摆", "DISPLAYED": "已摆无盒", "DAMAGED": "有损 / 缺件" }
}
```

#### REC-04 `GET /api/recycle/{id}` 回收单详情

- 权限：登录用户。
- 出参：`RecycleOrderVO`。不存在或已删除返回 `1001`「回收单不存在或已被删除」。**详情返回完整 `customerPhone`**（同时仍返回 `customerPhoneMasked`），供列表操作栏「眼睛」按需查看与编辑回填。

#### REC-05 `POST /api/recycle` 新增回收单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：`RecycleOrderSaveRequest`（§15.3）。
- 出参：`Long`（新单 id）。
- 规则：初始状态固定 `P 待收货`；`operator` 取当前登录用户姓名；`recycleNo` 留空按 `RC + yyyyMMdd + 4 位` 生成（含已删除记录取最大号 +1），手填则校验未删除记录内唯一；`imageUrl` 去空格后落库（空存 `NULL`）；`customerPhone` 未填且传了 `customerId` 时取档案电话补齐；`customerName` 始终以入参为准。

```json
{ "imageUrl": "/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg", "customerId": 1, "customerName": "沈亦舟", "customerPhone": "", "itemName": "初音未来 1/7 手办 日版初版", "itemCondition": "MISB", "quantity": 1, "expectedAmount": 680, "offerAmount": 600, "remark": "客户说盒角有磕碰，已拍图确认" }
```

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护回收单 | 无写权限角色调用 |
| 1002 | 回收单号已存在：xxx | 手填单号与未删除记录重复 |
| 1003 | 成色只能是 MISB（全新未拆）/ OPENED（已拆未摆）/ DISPLAYED（已摆无盒）/ DAMAGED（有损 / 缺件） | `itemCondition` 非字典值 |
| 1003 | 关联的大客户不存在或已被删除 | `customerId` 无效 |
| 1003 | （各字段校验文案，如「客户姓名不能为空」「回收商品名称不能为空」「请填写回收件数」） | `@Valid` 校验未过 |

#### REC-06 `PUT /api/recycle/{id}` 编辑回收单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `RecycleOrderSaveRequest`（§15.3）。
- 规则：**仅「待收货」可编辑**，否则 `1000`「只有「待收货」的回收单可以编辑，当前状态：xxx」；`recycleNo` 忽略（不改单号）、状态不改；传空（`null` / 空串）清空对应可空字段（`imageUrl`、`customerId`、`customerPhone`、`itemCondition`、`expectedAmount`、`offerAmount`、`expressCompany`、`trackingNo`、`remark`）；`customerPhone` 传空时若关联了 `customerId` 会以档案电话补齐（与新增一致）。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护回收单 | 无写权限角色调用 |
| 1000 | 只有「待收货」的回收单可以编辑，当前状态：xxx | 状态非 `P` |
| 1001 | 回收单不存在或已被删除 | `id` 无效 |
| 1003 | 成色只能是 … / 关联的大客户不存在或已被删除 / 参数校验 | 同 `REC-05` |

#### REC-07 `PUT /api/recycle/{id}/status` 回收单状态流转

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `RecycleOrderStatusRequest`（§15.4）。
- 合法流转：
  - `P → R` 确认收货：写 `receivedTime = now`；
  - `P → X` 取消：仅改状态；
  - `R → D` 验货通过收购：必填 `payAmount`，写 `payAmount`、`purchasedTime = now`、`payTime = now`；
  - `R → J` 验货未通过退回：必填 `rejectReason`。
- 其余流转（回退、原地不动、终态再流转）返回 `1000`「回收单当前是「x」，不能改成「y」」。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护回收单 | 无写权限角色调用 |
| 1000 | 回收单当前是「xxx」，不能改成「xxx」 | 不允许的流转 |
| 1001 | 回收单不存在或已被删除 | `id` 无效 |
| 1003 | 验货通过请填写最终收购（打款）金额 / 收购价不能为负数 | `R → D` 未填或负数 `payAmount` |
| 1003 | 验货退回请填写退回原因 | `R → J` 未填 `rejectReason` |
| — | 状态只能是 P、R、D、J、X / 目标状态只能是 R、D、J、X | `@Valid` / 状态值非法 |

#### REC-08 `DELETE /api/recycle/{id}` 删除回收单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 规则：**仅「已取消」（`X`）可删**，否则 `1000`「只有「已取消」的回收单可以删除，当前状态：xxx」；逻辑删除。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护回收单 | 无写权限角色调用 |
| 1000 | 只有「已取消」的回收单可以删除，当前状态：xxx | 状态非 `X` |
| 1001 | 回收单不存在或已被删除 | `id` 无效 |

---

## 16. 储值卡充值接口

> 页面：**菜单 → 储值卡充值** 一级目录（排在「回收系统」下方），含 5 个页面：
> **储值卡模板列表**（`/prepaid/template/list`）、**新增储值卡模板**（`/prepaid/template/create`，`?id=` 进入编辑）、
> **储值卡购买记录**（`/prepaid/order/list`）、**客户购买储值卡**（`/prepaid/order/create`）、**储值卡售后**（`/prepaid/aftersale`）。
> 落库三张表：`prepaid_card_template`（模板 = 充值档位 + 有效期 + 延期规则）、`prepaid_card_order`（售卡订单：一张卡一条记录，快照模板规则 + 消费 / 退货回退 / 退卡汇总）与 `prepaid_card_flow`（消费扣款 / 退货回退 / 退卡结算流水）。
> 业务口径：客户充值 `payAmount` 实付，赠送 `bonusAmount`，到账 `totalAmount = payAmount + bonusAmount`（例如充 500 送 100，到账 600）。
> 客户买一张卡 = 建一条售卡订单 + 一个卡号，有效期自购买时间起算，到期后可申请**一次**延期（按模板可延期月数顺延）。
> 售后口径：未消费（净消费 = 0）全额退实付；已消费按折扣率（实付 ÷ 到账）退还剩余余额（到账 − 已消费 + 退货回退）；消费的订单发生退货时先把消费金额回退卡内，再按净消费重算。

### 16.0 通用约定

| 项 | 约定 |
|---|---|
| 金额口径 | `payAmount` 充值金额（客户实付）`> 0`；`bonusAmount` 赠送金额 `≥ 0`；`totalAmount = payAmount + bonusAmount` 由后端算好下发（`PrepaidTemplateVO` / `PrepaidTemplateOptionVO` / `PrepaidOrderVO` 同名字段），前端只显示 |
| 有效期 | 模板 `validityMonths` 为固定月数（`1~600`）或 `null` = **长期有效**（不受时间限制）；出参 `longTerm` / `validityText`（`24 个月` / `长期有效`）便于展示。售卡时 `expireTime = buyTime.plusMonths(validityMonths)`，长期卡 `expireTime = null` |
| 延期规则 | 模板 `extendMonths` `0~120`（`0` = 不支持延期，出参 `extendable = extendMonths > 0 && 非长期`）。**每张售出的卡限申请一次延期**；长期有效模板必须 `extendMonths = 0`（否则 `1003`）。延期时 `base = expireTime > now ? expireTime : now`，`newExpire = base.plusMonths(extendMonths)`（未到期从原到期日顺延，已过期从当前时间顺延），写 `extended = 1` / `extendTime = now` |
| 模板快照 | 售卡时把 `templateName / payAmount / bonusAmount / validityMonths / extendMonths` 抄进订单；模板后来改档位 / 改有效期 / 停用，**不影响已售出的卡**（历史卡按快照执行） |
| 状态推导 | 订单落库 `status` 只有 `A 生效 / C 已作废 / R 已退卡`；出参 `displayStatus`（§13.33）按 `status` + `expireTime` + 当前时间推导为 `A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡`，不跑定时任务。列表筛选 `status` 直接用显示状态 `A / E / L / C / R`，与展示口径一致 |
| 单号 / 卡号 | 售卡时后端生成：`orderNo = PC + yyyyMMdd + 4 位流水`、`cardNo = CD + yyyyMMdd + 4 位流水`（取号 SQL 包含已逻辑删除的记录，取同前缀最大流水 +1 防重号）；生成后不可修改 |
| 编辑 / 删除限制 | 售卡订单**不提供编辑**（金额规则按快照）；**仅「已作废」（`C`）可删除**（`PPO-08`，逻辑删除），生效中 / 已过期 / 长期卡 / 已退卡是已发生交易要留档。模板**已有未删除售卡记录时不能删除**（`1000`，请改为停用）；模板可编辑，但只影响之后新售出的卡 |
| 作废 | `PPO-07` 幂等保护：已作废再作废返回 `1000`；作废后可填原因（`reason` ≤255，可空 / body 可省略），写 `status = C` / `cancelTime` / `cancelReason`，**不可恢复**；已退卡（`R`）不能作废（`1000`） |
| 消费与余额 | 消费登记按**到账面额**从余额扣减（含赠送部分），`consumed_amount` 累加；退货回退把消费金额补回卡内，`returned_amount` 累加（≤ 已消费未回退金额）。`balanceAmount = totalAmount − consumedAmount + returnedAmount`；`netConsumedAmount = max(consumedAmount − returnedAmount, 0)`。仅「生效可用」（`status = A`、未退卡、未过期）的卡可以登记消费 / 退货回退 |
| 退卡计算 | `discountRate = payAmount ÷ totalAmount`（4 位小数），`discountText` 如「8 折」；未消费（净消费 = 0）→ `FULL` 全额退 `payAmount`；已消费 → `PROPORTIONAL` 应退 = 剩余余额 × 折扣率（HALF_UP 保留 2 位）；消费已全部退货回退 → 回到 `FULL` 全额退；已过期 / 已作废 / 已退卡 / 余额为 0 不可退卡（`1000`）。计算统一由 `PrepaidRefundCalculator` 完成，列表 / 试算 / 结算同源 |
| 售后退卡 | `PPA-07` 退卡成功写 `status = R`、`refund_type`、`refund_amount`、`refund_time`、`refund_reason`、`refund_operator`，并记一条 `F 退卡结算` 流水；退卡为终态不可撤销，不可再作废 / 延期 / 删除 / 重复退卡 |
| 售后流水 | `prepaid_card_flow` 记 `C 消费扣款 / T 退货回退 / F 退卡结算`（金额统一存正数，方向由 `type` 决定）；`flowTime` 为业务发生时间（选填，默认当前），不能晚于当前、不能早于购卡时间（`1003`）；流水不可修改 / 删除 |
| 可空字段 | 模板 `validityMonths`（`null` = 长期有效）、`remark`；订单 `customerId`（散客）、`customerPhone`、`remark`、`cancelReason`。编辑模板传空（`null` / 空串）清空对应可空字段（实体可空列均为 `FieldStrategy.ALWAYS`）；模板编辑时 `validityMonths` 改为 `null` 会同时把 `extendMonths` 强制归 0 |
| 关联大客户 | `customerId` 可空（散客也能买）；传了必须存在（未删除的 `key_customer`），否则 `1003`。`customerName` / `customerPhone` 入参优先，电话没填且传了 `customerId` 时用档案补齐（姓名 / 电话为售卡时快照） |
| 权限 | 查询（`PRE-01`~`PRE-04`、`PPO-01`~`PPO-04`、`PPA-01`~`PPA-04`）对所有登录用户开放；**模板维护**（`PRE-05`~`PRE-08`：新增 / 编辑 / 启停 / 删除）限**主管级及以上**，越权 `403`「只有主管级及以上可以维护储值卡模板」；**售卡订单维护**（`PPO-05`~`PPO-08`：售卡 / 延期 / 作废 / 删除）与**售后写操作**（`PPA-05`~`PPA-07`：消费登记 / 退货回退 / 退卡）限**销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上**，越权 `403`「只有销售岗或主管级及以上可以维护储值卡订单 / 储值卡售后」。前端菜单「新增储值卡模板」「客户购买储值卡」「储值卡售后」、`/prepaid/template/create`、`/prepaid/order/create` 与 `/prepaid/aftersale` 路由守卫、按钮显隐同口径 |
| 出参操作标识 | `PrepaidTemplateVO` 带 `canEdit / canToggle / canDelete`（`canDelete` 还需 `usedCount = 0`）；`PrepaidOrderVO` 带 `canExtend`（有写权限 + 生效 / 过期 + 可延期 + 未延期过）、`canCancel`（有写权限 + 未作废）、`canDelete`（有写权限 + 已作废）、`canConsume`（有写权限 + 生效可用 + 余额 > 0）、`canRollback`（有写权限 + 生效可用 + 有已消费未回退金额）、`canRefund`（有写权限 + 业务上可退）；`refundBlockReason` 给出不可退原因，前端据此渲染按钮与提示，避免「按钮能点但接口报错」 |
| 演示数据 | `PrepaidCardDataInitializer`（`@Order(80)`，`app.init-prepaid-card.enabled`，默认开启）：模板表为空时写 4 个档位（充100送10 / 充200送50 / 充500送150 长期 / 充1000送400 已停用），订单表为空时写 5 条售卡单（已过期 / 已延期 / 生效中 / 长期有效 / 已作废各一条），并在流水表为空时给演示卡补售后样例：苏晚棠（充200送50）消费 80、退货回退 20；温以宁（充500送150 长期）消费 200 |

### 16.1 `PrepaidTemplateVO`（储值卡模板）

```json
{
  "id": 1,
  "name": "充100送10",
  "payAmount": 100.00,
  "bonusAmount": 10.00,
  "totalAmount": 110.00,
  "validityMonths": 12,
  "validityText": "12 个月",
  "longTerm": false,
  "extendMonths": 3,
  "extendable": true,
  "status": 1,
  "statusText": "启用",
  "remark": "新人首选档位（演示数据）",
  "operator": "系统管理员",
  "createTime": "2026-12-20T12:36:25",
  "updateTime": "2026-12-20T12:36:25",
  "usedCount": 3,
  "canEdit": true,
  "canToggle": true,
  "canDelete": false
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 主键 |
| `name` | String | 模板名称（未删除模板内唯一） |
| `payAmount` / `bonusAmount` | BigDecimal | 充值金额（客户实付）/ 赠送金额 |
| `totalAmount` | BigDecimal | 到账金额 = `payAmount + bonusAmount`，后端计算 |
| `validityMonths` | Integer | 有效期月数，`null` = 长期有效 |
| `validityText` | String | 有效期文案：`N 个月` / `长期有效` |
| `longTerm` | Boolean | 是否长期有效（`validityMonths == null`） |
| `extendMonths` | Integer | 可延期月数（`0` = 不支持；每张售出的卡可申请一次延期，顺延该月数） |
| `extendable` | Boolean | 是否支持延期：`!longTerm && extendMonths > 0` |
| `status` / `statusText` | Integer / String | 模板状态（§13.32）：`1 启用 / 0 停用` / 中文名 |
| `remark` | String | 备注 |
| `operator` | String | 创建 / 最近编辑人姓名 |
| `createTime` / `updateTime` | LocalDateTime | 创建 / 更新时间 |
| `usedCount` | Long | 已售卡数量（未删除售卡订单数，`deleted = 0` 的订单，含已作废订单） |
| `canEdit` / `canToggle` | Boolean | 当前用户可编辑 / 可启停（= 主管级及以上） |
| `canDelete` | Boolean | 当前用户可删除（= 主管级及以上 且 `usedCount == 0`） |

### 16.2 `PrepaidTemplateQuery`（`PRE-01` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` | long | 否 | 页码，默认 `1`（≥1） |
| `size` | long | 否 | 每页条数，默认 `10`（1~100） |
| `keyword` | String | 否 | 模板名称模糊匹配 |
| `status` | Integer | 否 | 模板状态精确过滤：`1 启用 / 0 停用`，留空查全部（非 0/1 参数校验报错） |
| `sortBy` | String | 否 | `createDesc` 最近创建（默认）/ `createAsc` 最早创建 / `payAmountDesc` 充值金额从高到低 |

### 16.3 `PrepaidTemplateSaveRequest`（`PRE-05` / `PRE-06` 入参）

| 字段 | 类型 | 必填 | 校验 / 说明 |
|---|---|---|---|
| `name` | String | **是** | `@NotBlank` ≤80；未删除模板内唯一（重复 `1002`） |
| `payAmount` | BigDecimal | **是** | `@NotNull @DecimalMin("0.01")`，≤10 位整数 2 位小数；充值（实付）金额必须大于 0 |
| `bonusAmount` | BigDecimal | **是** | `@NotNull @DecimalMin("0.00")`，≤10 位整数 2 位小数；不赠送填 `0` |
| `validityMonths` | Integer | 否 | 固定有效期月数 `1~600`；**留空 / `null` = 长期有效**（不受时间限制） |
| `extendMonths` | Integer | **是** | `@NotNull @Min(0) @Max(120)`；每张卡可申请一次延期时顺延的月数，`0` = 不支持；**长期有效时必须为 0**，否则 `1003` |
| `remark` | String | 否 | ≤500 |

### 16.4 `PrepaidTemplateStatusRequest`（`PRE-07` 入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | Integer | **是** | 目标模板状态：`1 启用 / 0 停用`（`@NotNull @Min(0) @Max(1)`） |

### 16.5 `PrepaidTemplateOptionVO`（`PRE-03` 出参）与 `PrepaidTemplateSummaryVO`（`PRE-02` 出参）

`PRE-03` 返回 `List<PrepaidTemplateOptionVO>`（按 `payAmount` 升序、`id` 升序）：

```json
{
  "id": 3,
  "name": "充500送150",
  "payAmount": 500.00,
  "bonusAmount": 150.00,
  "totalAmount": 650.00,
  "validityMonths": null,
  "validityText": "长期有效",
  "longTerm": true,
  "extendMonths": 0,
  "extendable": false
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `name` | Long / String | 模板 ID / 名称 |
| `payAmount` / `bonusAmount` / `totalAmount` | BigDecimal | 充值 / 赠送 / 到账金额 |
| `validityMonths` / `validityText` / `longTerm` | Integer / String / Boolean | 有效期月数（`null` = 长期）/ 文案 / 是否长期 |
| `extendMonths` / `extendable` | Integer / Boolean | 可延期月数 / 是否支持延期 |

`PRE-02` 返回 `PrepaidTemplateSummaryVO`：

```json
{ "total": 4, "enabled": 3, "disabled": 1, "longTerm": 1 }
```

| 字段 | 说明 |
|---|---|
| `total` | 模板总数（未删除） |
| `enabled` / `disabled` | 启用（`status = 1`）/ 停用（`status = 0`）模板数 |
| `longTerm` | 长期有效模板数（`validity_months IS NULL`） |

### 16.6 `PrepaidOrderVO`（售卡订单 / 购买记录）

```json
{
  "id": 11,
  "orderNo": "PC202612200004",
  "cardNo": "CD202612200004",
  "templateId": 5,
  "templateName": "充500送100",
  "payAmount": 500.00,
  "bonusAmount": 100.00,
  "totalAmount": 600.00,
  "validityMonths": 24,
  "validityText": "24 个月",
  "longTerm": false,
  "extendMonths": 6,
  "extendable": true,
  "extended": false,
  "extendTime": null,
  "customerId": 1,
  "customerName": "沈亦舟",
  "customerPhone": "13800138001",
  "buyTime": "2026-12-20T12:43:18",
  "expireTime": "2028-12-20T12:43:18",
  "status": "A",
  "displayStatus": "A",
  "statusText": "生效中",
  "expired": false,
  "daysLeft": 731,
  "cancelReason": null,
  "cancelTime": null,
  "remark": null,
  "operator": "系统管理员",
  "createTime": "2026-12-20T12:43:19",
  "updateTime": "2026-12-20T12:43:19",
  "canExtend": true,
  "canCancel": true,
  "canDelete": false,
  "consumedAmount": 0.00,
  "returnedAmount": 0.00,
  "netConsumedAmount": 0.00,
  "balanceAmount": 600.00,
  "discountRate": 0.8333,
  "discountText": "8.33 折",
  "refundMode": "FULL",
  "refundModeText": "全额退（未消费）",
  "refundableAmount": 500.00,
  "refundRuleText": "未消费（或消费已全部退货回退）：全额退还实付金额 ¥500.00",
  "refundType": null,
  "refundTypeText": null,
  "refundAmount": null,
  "refundTime": null,
  "refundReason": null,
  "refundOperator": null,
  "canConsume": true,
  "canRollback": false,
  "canRefund": true,
  "refundBlockReason": null
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 主键 |
| `orderNo` | String | 售卡订单号 `PC + yyyyMMdd + 4 位` |
| `cardNo` | String | 卡号 `CD + yyyyMMdd + 4 位`（与订单 1:1） |
| `templateId` / `templateName` | Long / String | 来源模板 ID / 模板名称快照 |
| `payAmount` / `bonusAmount` | BigDecimal | 实付（充值）/ 赠送金额快照 |
| `totalAmount` | BigDecimal | 到账金额 = `payAmount + bonusAmount` |
| `validityMonths` / `validityText` / `longTerm` | Integer / String / Boolean | 有效期月数快照（`null` = 长期）/ 文案 / 是否长期 |
| `extendMonths` / `extendable` | Integer / Boolean | 可延期月数快照（`0` = 不支持）/ 是否支持延期 |
| `extended` / `extendTime` | Boolean / LocalDateTime | 是否已延期（每卡限一次）/ 延期办理时间 |
| `customerId` | Long | 关联大客户 ID，可空（散客） |
| `customerName` / `customerPhone` | String | 客户姓名 / 电话快照 |
| `buyTime` | LocalDateTime | 购买时间（有效期起算点） |
| `expireTime` | LocalDateTime | 到期时间 = `buyTime + validityMonths`；长期有效为 `null` |
| `status` / `statusText` | String | 落库状态（§13.33）：`A 生效 / C 已作废 / R 已退卡`；`statusText` 为显示状态中文名（与 `displayStatus` 对应） |
| `displayStatus` | String | 显示状态：`A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡`（推导规则见 §13.33） |
| `expired` | Boolean | 是否已过期（等价 `displayStatus = E`） |
| `daysLeft` | Long | 距到期天数（`ChronoUnit.DAYS`，已过期为负数；长期有效 `null`） |
| `cancelReason` / `cancelTime` | String / LocalDateTime | 作废原因 / 作废时间（`status = C` 时写入） |
| `remark` | String | 备注 |
| `operator` | String | 经办人（售卡时登录用户姓名） |
| `createTime` / `updateTime` | LocalDateTime | 建单 / 更新时间 |
| `consumedAmount` / `returnedAmount` | BigDecimal | 累计消费金额（含赠送，按面额扣）/ 累计退货回退金额（退回卡内） |
| `netConsumedAmount` / `balanceAmount` | BigDecimal | 净消费 = `max(consumedAmount − returnedAmount, 0)` / 剩余余额 = `totalAmount − consumedAmount + returnedAmount` |
| `discountRate` / `discountText` | BigDecimal / String | 折扣率 = `payAmount ÷ totalAmount`（4 位小数）/ 文案如「8 折」 |
| `refundMode` / `refundModeText` | String | 按当前消费情况判定的退卡方式（§13.35）：`FULL / PROPORTIONAL` 与中文 |
| `refundableAmount` / `refundRuleText` | BigDecimal / String | 按规则当前应退金额与计算过程文案 |
| `refundType` / `refundTypeText` | String | 已记录的退卡方式（`status = R` 时才有；§13.35） |
| `refundAmount` / `refundTime` / `refundReason` / `refundOperator` | BigDecimal / LocalDateTime / String / String | 已退卡时的退款金额 / 退卡时间 / 退卡原因 / 退卡经办人 |
| `canExtend` | Boolean | 当前用户可申请延期：有写权限 且 `status = A` 且非长期 且 `extendMonths > 0` 且 `!extended`（已过期也可延，从当前时间顺延） |
| `canCancel` | Boolean | 当前用户可作废：有写权限 且 `status = A` |
| `canDelete` | Boolean | 当前用户可删除：有写权限 且 `status = C` |
| `canConsume` | Boolean | 当前用户可登记消费：有写权限 且 `status = A` 且未过期（长期有效可用）且 `balanceAmount > 0` |
| `canRollback` | Boolean | 当前用户可登记退货回退：有写权限 且 生效可用 且 `netConsumedAmount > 0` |
| `canRefund` | Boolean | 当前用户可办理退卡：有写权限 且 `refundBlockReason == null` |
| `refundBlockReason` | String | 不可退卡原因（如「已过期的储值卡不支持退卡」「该储值卡已退卡，不能重复退卡」「卡内余额已用完，无可退金额」）；可退时为 `null` |

### 16.7 `PrepaidOrderQuery`（`PPO-01` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` | long | 否 | 页码，默认 `1`（≥1） |
| `size` | long | 否 | 每页条数，默认 `10`（1~100） |
| `keyword` | String | 否 | 模糊匹配：订单号 / 卡号 / 客户姓名 / 客户电话 / 模板名称 |
| `status` | String | 否 | 显示状态过滤（§13.33）：`A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡`，留空查全部（`^$|^[AELCR]$`，非法值参数校验报错）。`A` 不含长期有效 |
| `templateId` | Long | 否 | 按储值卡模板 ID 精确过滤（含已停用模板的历史卡） |
| `startDate` / `endDate` | LocalDate | 否 | **购买日期**区间（含当天，`yyyy-MM-dd`），按 `buyTime` 比较，`endDate` 按次日零点前 |
| `sortBy` | String | 否 | `buyTimeDesc` 购买时间倒序（默认）/ `buyTimeAsc` 购买时间正序 / `payAmountDesc` 实付金额从高到低 |

### 16.8 `PrepaidOrderCreateRequest`（`PPO-05` 入参）

| 字段 | 类型 | 必填 | 校验 / 说明 |
|---|---|---|---|
| `templateId` | Long | **是** | `@NotNull`；必须是存在且 `status = 1 启用` 的模板（否则 `1003`「所选储值卡模板不存在或已停用」）；金额 / 有效期 / 延期月数按该模板拍快照 |
| `customerId` | Long | 否 | 关联大客户 ID；传了必须存在（未删除 `key_customer`），否则 `1003`「关联的大客户不存在或已被删除」 |
| `customerName` | String | **是** | `@NotBlank` ≤80 |
| `customerPhone` | String | 否 | ≤30；`^$|^[0-9+\-\s]{6,30}$`（只接受数字、空格、+、-）；没填且传了 `customerId` 用档案电话补齐 |
| `buyTime` | LocalDateTime | **是** | `@NotNull @JsonFormat("yyyy-MM-dd HH:mm:ss")`；购买时间，有效期起算点 |
| `remark` | String | 否 | ≤500 |

### 16.9 `PrepaidOrderCancelRequest`（`PPO-07` 入参，可选）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | String | 否 | 作废原因 ≤255（`@Size(max = 255)`）；可不传 body / 传空对象 / 空串（落库为 `null`） |

### 16.10 `PrepaidOrderSummaryVO`（`PPO-02` 出参）

```json
{
  "total": 5,
  "activeCount": 2,
  "expiredCount": 1,
  "longTermCount": 1,
  "cancelledCount": 1,
  "totalPayAmount": 900.00,
  "totalBonusAmount": 220.00,
  "refundedCount": 0,
  "refundedAmount": 0.00
}
```

| 字段 | 说明 |
|---|---|
| `total` | 售卡订单总数（未删除） |
| `activeCount` | 生效中张数：`status = A` 且 `expire_time` 非空且 `> now` |
| `expiredCount` | 已过期张数：`status = A` 且 `expire_time` 非空且 `<= now`（仍未作废，可申请延期） |
| `longTermCount` | 长期有效张数：`status = A` 且 `expire_time IS NULL` |
| `cancelledCount` | 已作废张数：`status = C` |
| `totalPayAmount` / `totalBonusAmount` | 累计实收 / 累计赠送金额（**仅统计未作废 `status = A` 的卡**，含已过期；长期卡也计入） |
| `refundedCount` / `refundedAmount` | 已退卡张数 / 累计退卡金额（`status = R` 的 `refund_amount` 之和） |

- 说明：统计口径为全量未删除售卡订单，不随列表筛选条件变化。

### 16.11 储值卡售后入参（`PPA-05` / `PPA-06` / `PPA-07`）

**`PrepaidAfterSaleQuery`（`PPA-01` 查询入参）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` / `size` | long | 否 | 页码默认 `1`（≥1）/ 每页条数默认 `10`（1~100） |
| `keyword` | String | 否 | 模糊匹配：卡号 / 订单号 / 客户姓名 / 客户电话 / 模板名称 |
| `status` | String | 否 | 显示状态（§13.33）：`A 生效中 / E 已过期 / L 长期有效 / R 已退卡`，留空查全部（`^$|^[AELR]$`；售后列表不含已作废） |
| `consumeState` | String | 否 | 消费情况：`UNUSED` 净消费为 0（未消费）/ `USED` 净消费 > 0（已消费），留空查全部 |
| `sortBy` | String | 否 | `buyTimeDesc` 购买时间倒序（默认）/ `buyTimeAsc` 购买时间正序 / `consumedDesc` 已消费金额从高到低 |

**`PrepaidFlowRequest`（`PPA-05` 消费登记 / `PPA-06` 退货回退入参）**

| 字段 | 类型 | 必填 | 校验 / 说明 |
|---|---|---|---|
| `amount` | BigDecimal | **是** | `@NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2)`，传正数；消费 ≤ 当前剩余余额，退货回退 ≤ 已消费未回退金额（超限 `1000`） |
| `flowTime` | LocalDateTime | 否 | `@JsonFormat("yyyy-MM-dd HH:mm:ss")`，业务发生时间，默认当前；不能晚于当前、不能早于购卡时间（`1003`） |
| `remark` | String | 否 | 备注 ≤255 |

**`PrepaidRefundRequest`（`PPA-07` 退卡入参，body 可省略）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | String | 否 | 退卡原因 ≤255，可空 / 空串转 `null` |

### 16.12 储值卡售后出参

**`PrepaidAfterSaleSummaryVO`（`PPA-02`）**

```json
{ "total": 5, "unusedPending": 2, "usedPending": 2, "refundedCount": 0, "refundedAmount": 0.00 }
```

| 字段 | 说明 |
|---|---|
| `total` | 售后卡总数（未删除且未作废：`status IN ('A','R')`，含已过期与已退卡） |
| `unusedPending` | 未消费待退张数：`status = A`、未过期、`consumed_amount <= returned_amount` 且余额 > 0（可全额退） |
| `usedPending` | 已消费待退张数：`status = A`、未过期、`consumed_amount > returned_amount` 且余额 > 0（按比例退） |
| `refundedCount` / `refundedAmount` | 已退卡张数 / 累计退卡金额 |

**`PrepaidCardFlowVO`（`PPA-04` 列表项）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `cardId` / `cardNo` | Long / Long / String | 流水 ID / 储值卡订单 ID / 卡号快照 |
| `type` / `typeText` | String | 流水类型（§13.34）：`C 消费扣款 / T 退货回退 / F 退卡结算` / 中文名 |
| `amount` | BigDecimal | 金额（正数；按 `type` 区分扣减 / 回补 / 退卡结算） |
| `flowTime` / `remark` / `operator` / `createTime` | LocalDateTime / String / String / LocalDateTime | 业务发生时间 / 备注 / 经办人 / 记录创建时间 |

**`PrepaidRefundPreviewVO`（`PPA-03` 退卡试算）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `cardId` / `orderNo` / `cardNo` / `templateId` / `templateName` / `customerName` / `customerPhone` | — | 卡与客户快照信息 |
| `status` / `displayStatus` / `statusText` | String | 落库状态 / 显示状态 / 中文名（§13.33） |
| `payAmount` / `bonusAmount` / `totalAmount` | BigDecimal | 实付 / 赠送 / 到账金额 |
| `consumedAmount` / `returnedAmount` / `netConsumedAmount` / `balanceAmount` | BigDecimal | 已消费 / 退货回退 / 净消费 / 剩余余额 |
| `discountRate` / `discountText` | BigDecimal / String | 折扣率（4 位）/ 折扣文案（如「8 折」） |
| `refundMode` / `refundModeText` | String | 按当前消费判定的退卡方式（§13.35）与中文 |
| `refundableAmount` / `refundRuleText` | BigDecimal / String | 试算应退金额与计算过程文案（不落库） |
| `canRefund` / `blockReason` | Boolean / String | 业务上是否可退 / 不可退原因（不含当前用户权限） |
| `refundType` / `refundTypeText` / `refundAmount` / `refundTime` / `refundReason` / `refundOperator` | — | 已退卡时的落库记录；未退卡为 `null` |

### 16.13 接口详情

#### PRE-01 `GET /api/prepaid/template/page` 分页查询储值卡模板

- 权限：登录用户。
- 入参：`PrepaidTemplateQuery`（§16.2），query string 绑定。
- 出参：`PageResult<PrepaidTemplateVO>`（§16.1），每行带已售卡数量 `usedCount` 与操作标识。
- 说明：默认按创建时间倒序；`usedCount` 按页批量统计一次（`GROUP BY template_id`），无 N+1。

#### PRE-02 `GET /api/prepaid/template/summary` 储值卡模板统计

- 权限：登录用户。
- 出参：`PrepaidTemplateSummaryVO`（§16.5）。
- 说明：统计口径为全量未删除模板，不随列表筛选条件变化。

#### PRE-03 `GET /api/prepaid/template/options` 储值卡模板下拉选项

- 权限：登录用户。
- 入参：query `includeDisabled`（boolean，默认 `false`）：
  - `false`：只返回启用中的模板 —— 「客户购买储值卡」选模板用；
  - `true`：含停用模板 —— 「储值卡购买记录」按模板筛选时用（历史订单可能来自已停用模板）。
- 出参：`List<PrepaidTemplateOptionVO>`（§16.5），按 `payAmount` 升序、`id` 升序。

#### PRE-04 `GET /api/prepaid/template/{id}` 储值卡模板详情

- 权限：登录用户。
- 出参：`PrepaidTemplateVO`（§16.1）。不存在或已删除返回 `1001`「储值卡模板不存在或已被删除」。

#### PRE-05 `POST /api/prepaid/template` 新增储值卡模板

- 权限：主管级及以上（否则 `403`）。
- 入参：`PrepaidTemplateSaveRequest`（§16.3）。
- 出参：`Long`（新模板 id）。
- 规则：初始状态固定 `1 启用`；`operator` 取当前登录用户姓名；名称在未删除模板内唯一（逻辑删除后允许复用旧名）；`validityMonths = null`（长期有效）时 `extendMonths` 必须为 `0`。

```json
{ "name": "充500送100 · 周年庆", "payAmount": 500, "bonusAmount": 100, "validityMonths": 24, "extendMonths": 6, "remark": "周年庆专享，不与其他优惠同享" }
```

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以维护储值卡模板 | 无维护权限角色调用 |
| 1002 | 储值卡模板名称已存在：xxx | 名称与未删除模板重复 |
| 1003 | 长期有效的储值卡不支持设置延期月数，请将可延期月数填 0 | `validityMonths = null` 且 `extendMonths > 0` |
| 1003 | 充值金额必须大于 0 / 赠送金额不能为负数 / 有效期月数必须在 1~600 之间（长期有效请留空）/ 可延期月数必须在 0~120 之间（0 表示不支持延期） | 业务兜底校验 |
| 1003 | 模板名称不能为空 / 请填写充值金额 / 请填写赠送金额（不赠送填 0）/ 请填写可延期月数（不支持延期填 0）/ 备注最多 500 个字符 等 | `@Valid` 校验未过 |

#### PRE-06 `PUT /api/prepaid/template/{id}` 编辑储值卡模板

- 权限：主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PrepaidTemplateSaveRequest`（§16.3）。
- 规则：整表单替换可空字段（传空清空 `remark`；`validityMonths` 传 `null` 改为长期有效并把 `extendMonths` 归 0）；**不改模板状态**（启停走 `PRE-07`），不改 `operator`；名称唯一校验排除自身；修改只影响之后新售出的卡，已售出的卡按售卡时快照执行。

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以维护储值卡模板 | 无维护权限角色调用 |
| 1001 | 储值卡模板不存在或已被删除 | `id` 无效 |
| 1002 | 储值卡模板名称已存在：xxx | 名称与其他未删除模板重复 |
| 1003 | 同 `PRE-05` | 参数校验 / 长期卡带延期月数 |

#### PRE-07 `PUT /api/prepaid/template/{id}/status` 启用 / 停用储值卡模板

- 权限：主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PrepaidTemplateStatusRequest`（§16.4）。
- 规则：`status = 0` 停用后模板不再出现在 `PRE-03` 默认下拉（不能用于新售卡），**已售出的卡不受影响**；`status = 1` 重新启用。入口是列表操作栏的停用 / 启用按钮（有售卡记录的模板不能删，只能停用）。

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以维护储值卡模板 | 无维护权限角色调用 |
| 1001 | 储值卡模板不存在或已被删除 | `id` 无效 |
| 1003 | 状态只能是 1（启用）或 0（停用） | `status` 非 0/1 |

#### PRE-08 `DELETE /api/prepaid/template/{id}` 删除储值卡模板

- 权限：主管级及以上（否则 `403`）。
- 规则：**仅未被任何未删除售卡订单引用的模板可删**，否则 `1000`「该模板已有 N 条售卡记录，不能删除，可改为停用」；逻辑删除（`deleted = 1`），删除后名称可被重新使用、`PRE-03` 不再返回该模板，历史订单仍保留 `templateName` 快照。

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以维护储值卡模板 | 无维护权限角色调用 |
| 1000 | 该模板已有 N 条售卡记录，不能删除，可改为停用 | 存在未删除售卡订单 |
| 1001 | 储值卡模板不存在或已被删除 | `id` 无效 |

#### PPO-01 `GET /api/prepaid/order/page` 分页查询售卡订单（购买记录）

- 权限：登录用户。
- 入参：`PrepaidOrderQuery`（§16.7），query string 绑定。
- 出参：`PageResult<PrepaidOrderVO>`（§16.6）。
- 说明：默认按购买时间倒序、同时间按 `id` 倒序；`status` 过滤与展示用同一个当前时间点推导 `displayStatus`，保证筛「已过期」看到的行标签也是「已过期」。

#### PPO-02 `GET /api/prepaid/order/summary` 售卡订单统计

- 权限：登录用户。
- 出参：`PrepaidOrderSummaryVO`（§16.10）。

#### PPO-03 `GET /api/prepaid/order/dicts` 售卡订单字典

- 权限：登录用户。
- 出参：`Map`，固定一个键 `statuses`（显示状态字典）：

```json
{ "statuses": { "A": "生效中", "E": "已过期", "L": "长期有效", "C": "已作废" } }
```

#### PPO-04 `GET /api/prepaid/order/{id}` 售卡订单详情

- 权限：登录用户。
- 出参：`PrepaidOrderVO`（§16.6）。不存在或已删除返回 `1001`「储值卡订单不存在或已被删除」。

#### PPO-05 `POST /api/prepaid/order` 客户购买储值卡（新建售卡订单）

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：`PrepaidOrderCreateRequest`（§16.8）。
- 出参：`Long`（新售卡订单 id）。
- 规则：
  - 所选模板必须存在且 `status = 1 启用`，否则 `1003`「所选储值卡模板不存在或已停用」；
  - 把模板的 `name / payAmount / bonusAmount / validityMonths / extendMonths` 拍快照进订单（长期有效或 `validityMonths = null` 时 `extendMonths` 记 `0`）；
  - `expireTime = buyTime.plusMonths(validityMonths)`，长期有效为 `null`；`extended = 0`、`status = A`、`operator` = 当前登录用户姓名；
  - 生成 `orderNo = PC + yyyyMMdd + 4 位` 与 `cardNo = CD + yyyyMMdd + 4 位`（取号包含已逻辑删除的记录，取最大流水 +1）；
  - `customerId` 可空；传了必须存在（未删除 `key_customer`），否则 `1003`；`customerName` 始终以入参为准，`customerPhone` 入参优先、没填时用档案电话补齐。

```json
{ "templateId": 1, "customerId": 1, "customerName": "沈亦舟", "customerPhone": "", "buyTime": "2026-12-20 14:30:00", "remark": "客户到店购买，已当面说明有效期与延期规则" }
```

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡订单 | 无写权限角色调用 |
| 1003 | 所选储值卡模板不存在或已停用 | 模板不存在 / 已逻辑删除 / `status = 0` |
| 1003 | 关联的大客户不存在或已被删除 | `customerId` 无效 |
| 1003 | 请选择储值卡模板 / 请选择购买时间 / 客户姓名不能为空 / 客户电话格式不正确（只接受数字、空格、+ 和 -）/ 客户姓名最多 80 个字符 / 备注最多 500 个字符 等 | `@Valid` 校验未过 |

#### PPO-06 `PUT /api/prepaid/order/{id}/extend` 申请延期（每卡限一次）

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id`（无 body）。
- 规则：
  - 已作废（`C`）→ `1000`「已作废的储值卡不能申请延期」；
  - 长期有效（`expireTime = null`）→ `1000`「长期有效的储值卡没有到期日，无需延期」；
  - 模板快照 `extendMonths <= 0` → `1000`「该储值卡不支持延期（可延期月数为 0）」；
  - 已延期过（`extended = 1`）→ `1000`「每张储值卡只能申请一次延期，该卡已延期过」；
  - 成功：`base = expireTime > now ? expireTime : now`（未到期从原到期日顺延，已过期从当前时间顺延相当于重新激活到期日），`newExpire = base.plusMonths(extendMonths)`，写 `expireTime / extended = 1 / extendTime = now`（条件更新 `status = A AND extended = 0` 防并发重复延期）。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡订单 | 无写权限角色调用 |
| 1000 | 已作废的储值卡不能申请延期 | `status = C` |
| 1000 | 长期有效的储值卡没有到期日，无需延期 | `expireTime = null` |
| 1000 | 该储值卡不支持延期（可延期月数为 0） | `extendMonths = 0` |
| 1000 | 每张储值卡只能申请一次延期，该卡已延期过 | `extended = 1` |
| 1001 | 储值卡订单不存在或已被删除 | `id` 无效 |

#### PPO-07 `PUT /api/prepaid/order/{id}/cancel` 作废储值卡

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PrepaidOrderCancelRequest`（§16.9，**body 可省略**）。
- 规则：已作废再次作废返回 `1000`「该储值卡已作废，无需重复操作」；成功写 `status = C` / `cancelTime = now` / `cancelReason`（空串转 `null`），**不可恢复**；条件更新 `status = A` 防并发。作废后该卡从统计的实收 / 赠送金额中剔除。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡订单 | 无写权限角色调用 |
| 1000 | 该储值卡已作废，无需重复操作 | `status = C` |
| 1001 | 储值卡订单不存在或已被删除 | `id` 无效 |
| 1003 | 作废原因最多 255 个字符 | `reason` 超长 |

#### PPO-08 `DELETE /api/prepaid/order/{id}` 删除售卡订单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 规则：**仅「已作废」（`C`）可删**，否则 `1000`「只有「已作废」的储值卡订单可以删除，当前状态：xxx（显示状态中文：生效中 / 已过期 / 长期有效）」；逻辑删除。删除后 `usedCount` 相应减少，未被引用的模板恢复可删。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡订单 | 无写权限角色调用 |
| 1000 | 只有「已作废」的储值卡订单可以删除，当前状态：xxx | 状态非 `C` |
| 1001 | 储值卡订单不存在或已被删除 | `id` 无效 |

#### PPA-01 `GET /api/prepaid/aftersale/page` 分页查询储值卡售后列表

- 权限：登录用户。
- 入参：`PrepaidAfterSaleQuery`（§16.11）。
- 出参：`PageResult<PrepaidOrderVO>`（§16.6，含消费 / 余额 / 折扣 / 应退 / 退卡记录与 `canConsume / canRollback / canRefund / refundBlockReason`）。
- 说明：只列未作废的卡（`status IN ('A','R')`，含已过期）；默认按购买时间倒序。

#### PPA-02 `GET /api/prepaid/aftersale/summary` 储值卡售后统计

- 权限：登录用户。
- 出参：`PrepaidAfterSaleSummaryVO`（§16.12）。
- 说明：统计未删除且未作废的卡（`status IN ('A','R')`），不随列表筛选变化。

#### PPA-03 `GET /api/prepaid/aftersale/{id}/refund-preview` 退卡试算

- 权限：登录用户。
- 入参：路径 `id`。
- 出参：`PrepaidRefundPreviewVO`（§16.12）。
- 规则：按当前消费 / 退货回退数据试算，不落库；未消费（净消费 = 0）→ `FULL` 退实付；已消费 → `PROPORTIONAL` 退「剩余余额 × 折扣率」；`canRefund = false` 时 `blockReason` 给出原因（已过期 / 已作废 / 已退卡 / 余额为 0）。
- 错误码：`1001` 储值卡订单不存在或已被删除。

#### PPA-04 `GET /api/prepaid/aftersale/{id}/flows` 储值卡售后流水

- 权限：登录用户。
- 入参：路径 `id`。
- 出参：`List<PrepaidCardFlowVO>`（§16.12），按 `flowTime` 倒序、`id` 倒序。
- 错误码：`1001` 储值卡订单不存在或已被删除。

#### PPA-05 `POST /api/prepaid/aftersale/{id}/consume` 登记消费扣款

- 权限：销售岗 / 主管级及以上（否则 `403`「只有销售岗或主管级及以上可以维护储值卡售后」）。
- 入参：路径 `id` + `PrepaidFlowRequest`（§16.11）。
- 规则：仅「生效可用」（`status = A`、未退卡、未过期）可登记；`amount <= 当前剩余余额`（按到账面额扣减，含赠送）；成功写 `consumed_amount += amount` 并记一条 `C` 流水，`flowTime` 默认当前。
- 错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡售后 | 无写权限角色调用 |
| 1000 | 已退卡的储值卡不能登记消费 / 已作废的储值卡不能登记消费 / 已过期的储值卡不能登记消费 | 卡状态不允许 |
| 1000 | 消费金额超过卡内余额（当前余额 ¥xxx） | `amount > balanceAmount` |
| 1001 | 储值卡订单不存在或已被删除 | `id` 无效 |
| 1003 | 金额必须大于 0 / 请填写金额 / 发生时间不能晚于当前时间 / 发生时间不能早于购卡时间 等 | 参数校验未过 |

#### PPA-06 `POST /api/prepaid/aftersale/{id}/rollback` 登记退货回退

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PrepaidFlowRequest`（§16.11）。
- 规则：仅生效可用的卡可登记；`amount <= 已消费未回退金额`（`consumed_amount − returned_amount`），没有可回退金额时拒绝；成功写 `returned_amount += amount` 并记一条 `T` 流水，余额回补，退卡试算按净消费重新计算（全部回退则回到 `FULL` 全额退）。
- 错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡售后 | 无写权限角色调用 |
| 1000 | 已退卡的储值卡不能登记退货回退 / 已作废的储值卡不能登记退货回退 / 已过期的储值卡不能登记退货回退 | 卡状态不允许 |
| 1000 | 当前没有已消费未回退的金额，无需退货回退 | 净消费为 0 |
| 1000 | 退货回退金额不能超过已消费未回退金额（当前 ¥xxx） | `amount > 净消费` |
| 1001 | 储值卡订单不存在或已被删除 | `id` 无效 |
| 1003 | 同 `PPA-05` | 参数校验未过 |

#### PPA-07 `POST /api/prepaid/aftersale/{id}/refund` 办理退卡结算

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PrepaidRefundRequest`（§16.11，**body 可省略**）。
- 规则：按 `PrepaidRefundCalculator` 同一口径重新计算（不信任前端试算值）；未消费 → `FULL` 退 `payAmount`；已消费 → `PROPORTIONAL` 退「剩余余额 × 折扣率」；成功条件更新 `status = R`、写 `refund_type / refund_amount / refund_time / refund_reason / refund_operator`，并记一条 `F 退卡结算` 流水；退卡为终态不可撤销。
- 错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以维护储值卡售后 | 无写权限角色调用 |
| 1000 | 该储值卡已退卡，不能重复退卡 | `status = R` |
| 1000 | 已作废的储值卡不能退卡 | `status = C` |
| 1000 | 已过期的储值卡不支持退卡 | `expireTime` 非空且 `<= now` |
| 1000 | 卡内余额已用完，无可退金额 / 按当前消费与折扣计算，可退金额为 0 | 余额或应退为 0 |
| 1000 | 储值卡状态已变化，请刷新后重试 | 并发状态变更（条件更新未命中） |
| 1001 | 储值卡订单不存在或已被删除 | `id` 无效 |
| 1003 | 退卡原因最多 255 个字符 | `reason` 超长 |

---

## 17. 数据概览接口

> 页面：**首页 → 数据概览**（`/dashboard`）。原页面为写死的演示数据，现全部改为读库实时聚合：
> 一个接口一次返回首屏所有区块 —— 顶部 4 张核心指标卡、运营速览 6 项、近 N 天出入库趋势、
> 库存分布（品牌 / 仓库两套）、最新入库记录、最新销售订单。
> 数据不做缓存、不落统计表、无定时任务，每次进入页面（或切换趋势天数 / 点击刷新）实时计算，保证看板数字与各业务列表一致。

### 17.0 通用约定

| 项 | 约定 |
|---|---|
| 权限 | 看板含销售额、库存成本、储值余额等经营数据，只对**管理员（`ADMIN`）/ 总经理（`GM`）/ 销售主管（`SALES_MANAGER`）**开放，其余角色调用 `DSH-01` 返回 `403`「只有管理员、总经理或销售主管可以查看数据概览」；前端菜单「数据概览」、`/dashboard` 路由守卫（`canViewDashboard`）同口径，无权直连被送回 `/home` |
| 聚合方式 | 全部由 `DashboardMapper` 只读 SQL 直接聚合业务表（自定义 SQL 显式带 `deleted = 0`，不会被逻辑删除插件改写）；不缓存、不建统计表；`updatedAt` 为本次数据生成时间（服务器当前时间） |
| 库存口径 | `stock` 未删除记录：`stockQuantity = SUM(quantity)`、`stockCost = SUM(total_cost)`；`stockSkuCount = COUNT(DISTINCT product_id) WHERE quantity > 0`（有货的款数） |
| 今日入库 | `inbound_order` 入库方向（`direction = 'IN'`）且已入库（`status = 'C'`），`inbound_time ∈ [今天 00:00, 明天 00:00)`，件数取 `total_quantity` |
| 待发货 | `sales_order` 状态 `P 待发货`：单数 + `SUM(pay_amount)` |
| 本月销售 | `sales_order` 状态 `P / S / D`（**排除已取消 `X`**），`order_time ∈ [本月 1 日 00:00, 下月 1 日 00:00)`：单数 / 件数 `SUM(total_quantity)` / 实付 `SUM(pay_amount)` |
| 出入库趋势 | `inbound_order` 已完成（`status = 'C'`）且**排除转储调拨**（`inbound_type <> 'T'`，调拨只是货在库位间挪动，计入会让出入库同时虚高），按 `DATE_FORMAT(inbound_time, '%Y-%m-%d')` 分天汇总；区间为 `[今天 − (days − 1), 今天]` 共 `days` 天（含今天），**无业务的天由 Service 补 0** 保证横轴连续；每点 `label` 为 `MM-dd` |
| 库存分布 | 只统计有货行（`quantity > 0`），按件数降序（同件数按成本降序）；**按品牌**：`stock.brand` 去空格后为空归入「未填写品牌」；**按仓库**：`LEFT JOIN warehouse w ON w.id = s.warehouse_id AND w.deleted = 0`，仓库被删 / 未挂仓库归入「未分配仓库」；每项含件数 / 成本 / 涉及 SKU 款数 |
| 运营速览 | 待入库单：`inbound_order` 入库方向且 `status = 'D'`（草稿未确认）；待处理回收单：`recycle_order` 状态 `P 待收货` + `R 待验货`；有效储值卡：`prepaid_card_order` `status = 'A'`（未作废、未退卡）且 `expire_time IS NULL OR expire_time > 当前时间`；储值余额：上述有效卡的 `SUM(pay_amount + bonus_amount − consumed_amount + returned_amount)`（到账余额含赠送）；维护中大客户：`key_customer` `status = 1`；在售商品：`figure_product` `status = 1` |
| 最新入库记录 | 入库方向、已入库，按 `inbound_time DESC, id DESC` 取 6 条；`itemCount` 与 `productSummary` 由 Service 按单批量查 `inbound_item` 拼接（一款为商品名称，多款为「首款名称 等 N 款」）；`inboundTypeText` 按 `InboundType` 转文案 |
| 最新销售订单 | `sales_order` 未删除，按 `order_time DESC, id DESC` 取 6 条（**含已取消单**，状态列会标出）；`channelText` / `statusText` 由 Service 按 `SalesChannel` / `SalesOrderStatus` 填好 |
| 空数据 | 聚合结果为空时数字兜底为 `0` / `0.00`，列表为空数组；趋势始终返回 `days` 个点（全 0），前端展示「近 N 天暂无出入库记录」空态 |
| 前端呈现 | `Dashboard.vue` 四段白卡片：头部（更新时间 + 刷新按钮 + 4 KPI）→ 运营速览（6 项可点击跳转对应列表页）→ 趋势（7 / 30 / 90 天切换，ECharts 面积折线）+ 库存分布（品牌 / 仓库切换，ECharts 环形图）→ 最新入库 + 最新销售订单（各 6 条，带「查看全部」）；切换趋势天数时整包重取 `DSH-01` |

### 17.1 `DashboardQuery`（`DSH-01` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `days` | Integer | 否 | 出入库趋势天数（含今天），默认 `30`，可选 `7 / 30 / 90`；校验 `1 ~ 365`，越界 `1003`「天数不能小于 1 / 天数不能超过 365」。其余区块与天数无关，一次返回 |

### 17.2 `DashboardOverviewVO`（数据概览总览）

```json
{
  "days": 30,
  "updatedAt": "2026-12-20T17:26:13",
  "summary": {
    "stockQuantity": 14,
    "stockSkuCount": 2,
    "stockCost": 1680.00,
    "todayInboundQuantity": 0,
    "todayInboundCount": 0,
    "pendingShipCount": 2,
    "pendingShipAmount": 762.00,
    "monthSalesCount": 2,
    "monthSalesQuantity": 2,
    "monthSalesAmount": 762.00
  },
  "ops": {
    "pendingInboundCount": 7,
    "pendingRecycleCount": 1,
    "activePrepaidCount": 4,
    "prepaidBalance": 1400.00,
    "customerCount": 6,
    "productCount": 2
  },
  "inboundTrend": [
    { "date": "2026-11-21", "label": "11-21", "inboundQuantity": 6, "outboundQuantity": 37, "inboundCount": 1, "outboundCount": 2 }
  ],
  "stockByBrand": [
    { "name": "FuRyu", "quantity": 8, "cost": 480.00, "skuCount": 1 }
  ],
  "stockByWarehouse": [
    { "name": "上海库", "quantity": 14, "cost": 1680.00, "skuCount": 2 }
  ],
  "recentInbound": [
    {
      "id": 6,
      "inboundNo": "RK202611210001",
      "inboundType": "P",
      "inboundTypeText": "采购入库",
      "warehouseName": "上海库",
      "totalQuantity": 6,
      "totalAmount": 1200.00,
      "itemCount": 1,
      "productSummary": "初音未来 胡桃夹子 景品手办",
      "inboundTime": "2026-11-21T10:00:00",
      "operator": "系统管理员"
    }
  ],
  "recentOrders": [
    {
      "id": 8,
      "orderNo": "SO202612170001",
      "channel": "DOUYIN",
      "channelText": "抖音直播",
      "customerName": "江砚",
      "totalQuantity": 1,
      "payAmount": 55.00,
      "status": "P",
      "statusText": "待发货",
      "orderTime": "2026-12-17T20:30:00"
    }
  ]
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `days` | Integer | 本次返回的趋势天数 |
| `updatedAt` | LocalDateTime | 数据生成时间（服务器当前时间） |
| `summary` | `DashboardSummaryVO` | 核心指标（§17.3） |
| `ops` | `DashboardOpsVO` | 运营速览（§17.4） |
| `inboundTrend` | `List<InboundTrendPointVO>` | 近 N 天出入库趋势，按日期升序、连续补 0（§17.5） |
| `stockByBrand` / `stockByWarehouse` | `List<StockDistributionItemVO>` | 库存品牌分布 / 仓库分布，按件数降序（§17.6） |
| `recentInbound` | `List<RecentInboundVO>` | 最新入库记录，最多 6 条（§17.7） |
| `recentOrders` | `List<RecentOrderVO>` | 最新销售订单，最多 6 条（§17.8） |

### 17.3 `DashboardSummaryVO`（核心指标）

| 字段 | 类型 | 说明 |
|---|---|---|
| `stockQuantity` | Long | 在库件数（`stock.quantity` 合计） |
| `stockSkuCount` | Long | 在库 SKU 款数（有货的去重商品数） |
| `stockCost` | BigDecimal | 库存成本总额（元） |
| `todayInboundQuantity` / `todayInboundCount` | Long | 今日已入库件数 / 单数（入库方向、已入库、`inbound_time` 落在今天） |
| `pendingShipCount` / `pendingShipAmount` | Long / BigDecimal | 待发货订单数 / 实付金额合计（`sales_order.status = P`） |
| `monthSalesCount` / `monthSalesQuantity` / `monthSalesAmount` | Long / Long / BigDecimal | 本月订单数 / 件数 / 销售额（实付，已排除已取消单，按 `order_time` 落在当前自然月） |

### 17.4 `DashboardOpsVO`（运营速览）

| 字段 | 类型 | 说明 |
|---|---|---|
| `pendingInboundCount` | Long | 待入库单数（入库方向、待入库草稿 `D`） |
| `pendingRecycleCount` | Long | 待处理回收单数（待收货 `P` + 待验货 `R`） |
| `activePrepaidCount` | Long | 有效储值卡张数（未作废、未退卡、未过期，长期有效也算） |
| `prepaidBalance` | BigDecimal | 有效储值卡余额合计（元，到账余额 = 实付 + 赠送 − 已消费 + 退货回退） |
| `customerCount` | Long | 维护中大客户数（`key_customer.status = 1`） |
| `productCount` | Long | 启用中手办商品数（`figure_product.status = 1`） |

### 17.5 `InboundTrendPointVO`（出入库趋势点）

| 字段 | 类型 | 说明 |
|---|---|---|
| `date` | String | 日期 `yyyy-MM-dd` |
| `label` | String | 横轴短标签 `MM-dd` |
| `inboundQuantity` / `outboundQuantity` | Long | 当日入库 / 出库件数（`direction = IN / OUT`） |
| `inboundCount` / `outboundCount` | Long | 当日入库 / 出库单数 |

### 17.6 `StockDistributionItemVO`（库存分布项）

| 字段 | 类型 | 说明 |
|---|---|---|
| `name` | String | 维度名称：品牌名 / 仓库名（缺失归入「未填写品牌」/「未分配仓库」） |
| `quantity` | Long | 在库件数 |
| `cost` | BigDecimal | 库存成本（元） |
| `skuCount` | Long | 涉及 SKU 款数 |

### 17.7 `RecentInboundVO`（最新入库记录）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 入库单 ID |
| `inboundNo` | String | 入库单号，如 `RK202611210001` |
| `inboundType` / `inboundTypeText` | String | 入库类型编码 / 文案（`P 采购 / R 退货 / T 调拨 / O 其他`） |
| `warehouseName` | String | 仓库名称 |
| `totalQuantity` / `totalAmount` | Integer / BigDecimal | 入库件数合计 / 入库金额合计（元） |
| `itemCount` | Integer | 明细款数 |
| `productSummary` | String | 商品摘要（一款为商品名，多款为「首款名称 等 N 款」） |
| `inboundTime` | LocalDateTime | 入库时间 |
| `operator` | String | 经办人 |

### 17.8 `RecentOrderVO`（最新销售订单）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 订单 ID |
| `orderNo` | String | 订单号，如 `SO202612170001` |
| `channel` / `channelText` | String | 销售渠道编码 / 中文名（§13.1） |
| `customerName` | String | 客户姓名 / 昵称 |
| `totalQuantity` | Integer | 件数合计 |
| `payAmount` | BigDecimal | 实付金额（元） |
| `status` / `statusText` | String | 订单状态编码 / 中文名（`P 待发货 / S 已发货 / D 已完成 / X 已取消`） |
| `orderTime` | LocalDateTime | 下单时间 |

### 17.9 接口详情

#### DSH-01 `GET /api/dashboard/overview` 数据概览总览

- 权限：**管理员 / 总经理 / 销售主管**（否则 `403`「只有管理员、总经理或销售主管可以查看数据概览」）；前端菜单「数据概览」与 `/dashboard` 路由守卫同口径。
- 入参：Query `DashboardQuery`（§17.1），`days` 可选、默认 `30`。
- 出参：`DashboardOverviewVO`（§17.2）。
- 规则：一次返回看板全部区块（核心指标 / 运营速览 / 趋势 / 库存分布 / 最新入库 / 最新订单），口径见 §17.0；趋势按 `days` 连续补 0；不做缓存、每次实时聚合。
- 错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有管理员、总经理或销售主管可以查看数据概览 | 无权限角色调用 |
| 1003 | 天数不能小于 1 / 天数不能超过 365 | `days` 越界（不在 `1 ~ 365`） |
| 401 | 未登录或登录已过期 | 未携带有效 token |

---

## 18. 拍卖订单接口

> 页面：**菜单 → 订单管理 → 拍卖订单**（`/order/auction/list`，列表 + 统计）、**新增拍卖订单**（`/order/auction/create`，独立建单 / 编辑页，`?id=` 进入编辑）。
> 落库 `auction_order`（单表，一件拍品一单，不设明细表：拍品名称 / SKU / 一口价 / 件数直接录在单头）。
> 业务口径：直播间一口价拍卖，拍品多为二手，也可以是全新；**产品状态可多选、可留空**（沿用回收成色的编码 `MISB / OPENED / DISPLAYED / DAMAGED`，但**多选**存逗号分隔串，两模块互不引用）；每单可附一张**展示图片** `imageUrl` 用于列表辨认具体拍品；**只记交易、不扣库存**；买家手机号在列表接口不下发，只给掩码 `customerPhoneMasked`，完整号码只在详情接口返回，前端在操作栏点「眼睛」按需获取。

### 18.0 通用约定

| 项 | 约定 |
|---|---|
| 金额口径 | `price` 一口价（含税成交单价，>0）、`quantity` 件数（≥1）、`totalAmount = price × quantity` 由后端重算（保留 2 位小数） |
| 拍品类型与产品状态 | `secondHand` 不传按 `true`（二手），只表示拍品分类（二手拍品 / 全新拍品），不再影响产品状态。`productStatuses` 为**产品状态编码数组（多选，可留空）**，合法编码：`MISB 全新未拆 / OPENED 已拆未摆 / DISPLAYED 已摆无盒 / DAMAGED 有损 / 缺件`；二手与全新拍品都可选、可选多项，后端按入参顺序去重后以 `,` 拼接落库 `product_status`，全空存 `NULL`；任一编码非法返回 `1003`「产品状态不存在：xxx」 |
| 展示图片 `imageUrl` | 每单一张展示图（≤500 字符，可空）：可填 `/uploads/products/...`（复用商品上传接口 `PRO-07 POST /api/product/upload` 返回的地址，登录即可，任意角色，JPG / PNG / GIF / WEBP、≤5MB）或外链；列表在「拍卖单号」后单独一列展示缩略图（无图为「无图」占位，有图可点击放大）；编辑传 `null` / 空串清空 |
| 买家电话脱敏 | 列表查询（`AUC-01`）**不下发完整手机号**：`customerPhone` 不出现在响应 JSON（为 `null` 被 Jackson 省略），只返回 `customerPhoneMasked`（保留前 3 后 4、固定 4 个星号，如 `138****8001`；带空格 / `-` / `+86` 前缀先规整再打码）；详情接口（`AUC-04`）仍返回完整 `customerPhone`（供前端操作栏「眼睛」查看与编辑回填）；`keyword` 仍支持按完整买家电话模糊搜索，但出参同样脱敏 |
| 单号 `auctionNo` | 留空时后端生成 `AU + yyyyMMdd + 4 位流水`（取号包含已逻辑删除的记录，避免重号；当日用尽 `1000`「当日拍卖单号已用尽，请手动填写拍卖单号」）；手填要求在未删除记录内唯一，重复报 `1002`「拍卖单号已存在：xxx」；**编辑时忽略 `auctionNo`，保留原单号** |
| 状态流转 | 与销售订单同一状态机（`SalesOrderStatus`）：`P 待发货 → S 已发货 → D 已完成`，`P / S` 可取消成 `X`；单向不可回退、原地不动也拒绝（`1000`）。`P → S` 写 `shipTime`、`S → D` 写 `finishTime`；流转备注以 `[yyyy-MM-dd HH:mm] 状态：备注` 追加到 `remark` |
| 编辑 / 删除限制 | 仅「待发货」（`P`）可编辑（`AUC-06`），编辑传空（`null` / 空串）清空展示图片 / 产品状态 / 客户 / 地址 / 备注等可空字段；仅「待发货」与「已取消」可删除（`AUC-08`，逻辑删除），已发货 / 已完成要留档对账不可删 |
| 可空字段 | 建单只强制拍品名称 + 成交时间 + 一口价 + 件数 + 买家姓名（或关联大客户）；直播场次 / SKU / 展示图片 / 产品状态 / 电话 / 仓库 / 地址 / 备注都可空 |
| 关联大客户 | `customerId` 可空（散客也能拍下）；传了必须存在（未删除的 `key_customer`），否则 `1003`；`customerName` / `customerPhone` 未填时用档案补齐，填了以入参为准（均为成交时快照） |
| 发货地址 / 收货地址 | `warehouseId` 可空：不传默认取首个「使用中 + 正常仓」（按 `sort_no` 升序，当前即上海库）；传了必须存在且不能是退货仓（否则 `1003`「发货仓库不存在或已被删除」/「退货仓不能作为发货地址」）。收货地址支持省市区三段 + 门牌号，完整地址由后端拼（口径同 §14.0） |
| 权限 | 查询（`AUC-01`~`AUC-04`）对所有登录用户开放；写操作（`AUC-05`~`AUC-08`）限**销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上**，越权返回 `code=403`「只有销售岗或主管可以维护拍卖订单」。前端菜单「新增拍卖订单」与 `/order/auction/create` 路由守卫同口径 |
| 出参操作标识 | `AuctionOrderVO` 带 `canEdit / canCancel / canDelete / nextStatus / nextStatusText`，由后端按「当前用户有写权限且状态允许」算好（`nextStatusText`：`S` → 发货、`D` → 完成），前端据此渲染列表操作栏 |

### 18.1 `AuctionOrderVO`（拍卖订单）

```json
{
  "id": 1,
  "auctionNo": "AU202612200001",
  "imageUrl": "/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg",
  "auctionSession": "抖音直播 · 12月20日晚场",
  "auctionTime": "2026-12-20T20:30:00",
  "productId": null,
  "productName": "初音未来 雪未来 1/7 手办",
  "productCode": null,
  "secondHand": true,
  "secondHandText": "二手",
  "productStatuses": ["OPENED", "DAMAGED"],
  "productStatusTexts": ["已拆未摆", "有损 / 缺件"],
  "price": 680.00,
  "quantity": 1,
  "totalAmount": 680.00,
  "customerId": 1,
  "customerName": "沈亦舟",
  "customerPhoneMasked": "138****8001",
  "warehouseId": 1,
  "warehouseName": "上海库",
  "warehouseAddress": "上海市浦东新区新川路180号",
  "province": "上海市",
  "city": "市辖区",
  "district": "浦东新区",
  "addressDetail": "张江路 88 号",
  "receiverAddress": "上海市 浦东新区 张江路 88 号",
  "status": "P",
  "statusText": "待发货",
  "shipTime": null,
  "finishTime": null,
  "operator": "系统管理员",
  "remark": "二手拍品，盒说齐",
  "createTime": "2026-12-20T18:03:33",
  "updateTime": "2026-12-20T18:03:33",
  "canEdit": true,
  "canCancel": true,
  "canDelete": true,
  "nextStatus": "S",
  "nextStatusText": "发货"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 主键 |
| `auctionNo` | String | 拍卖单号 `AU + yyyyMMdd + 4 位` |
| `imageUrl` | String | 展示图片 URL（可空；`/uploads/products/...` 或外链），列表缩略图与详情共用 |
| `auctionSession` | String | 直播场次说明（可空） |
| `auctionTime` | LocalDateTime | 成交时间 |
| `productId` | Long | 关联手办商品 `figure_product.id`，可空（未建档拍品） |
| `productName` / `productCode` | String | 拍品名称 / SKU 快照 |
| `secondHand` / `secondHandText` | Boolean / String | 是否二手拍品 / 文案（二手 / 全新），仅作分类 |
| `productStatuses` / `productStatusTexts` | List\<String\> / List\<String\> | 产品状态编码数组（多选，保序去重，可空数组）/ 对应中文名（`MISB 全新未拆`、`OPENED 已拆未摆`、`DISPLAYED 已摆无盒`、`DAMAGED 有损 / 缺件`）；列表单独一列展示 |
| `price` / `quantity` / `totalAmount` | BigDecimal / Integer / BigDecimal | 一口价 / 件数 / 成交金额（`price × quantity`，后端算） |
| `customerId` | Long | 关联大客户 `key_customer.id`，可空（散客） |
| `customerName` / `customerPhone` / `customerPhoneMasked` | String | 买家姓名 / **完整电话（仅 `AUC-04` 详情返回；`AUC-01` 列表不下发，恒为 `null` 不序列化）** / 打码电话（列表与详情都返回，如 `138****8001`） |
| `warehouseId` / `warehouseName` / `warehouseAddress` | Long / String / String | 发货仓库 ID / 名称 / 地址（列表与详情按页批量补齐） |
| `province` / `city` / `district` / `addressDetail` | String | 收货地址三段 + 门牌号（可空） |
| `receiverAddress` | String | 完整收货地址（后端拼接，列表 / 详情唯一读口） |
| `status` / `statusText` | String | 状态编码（`P 待发货 / S 已发货 / D 已完成 / X 已取消`）/ 中文名 |
| `shipTime` / `finishTime` | LocalDateTime | 发货时间（`P→S`）/ 完成时间（`S→D`） |
| `operator` | String | 建单人（当前登录用户姓名） |
| `remark` | String | 备注（状态流转备注追加留痕） |
| `createTime` / `updateTime` | LocalDateTime | 创建 / 更新时间 |
| `canEdit` / `canCancel` / `canDelete` | Boolean | 当前用户可做的操作（见 §18.0） |
| `nextStatus` / `nextStatusText` | String | 下一步状态与动作文案（`P` → `S` 发货，`S` → `D` 完成，终态为 `null`） |

> 说明：上方示例为 `AUC-01` 列表出参，**不含 `customerPhone`**；`AUC-04` 详情在 `customerPhoneMasked` 之外额外返回完整 `"customerPhone": "13800138001"`（前端列表点操作栏「眼睛」时按 id 调详情取完整号码，刷新 / 翻页恢复打码）。

### 18.2 `AuctionOrderQuery`（`AUC-01` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` | Integer | 否 | 页码，默认 `1` |
| `size` | Integer | 否 | 每页条数，默认 `10`（≤100） |
| `keyword` | String | 否 | 模糊匹配：拍卖单号 / 拍品名称 / 买家姓名 / 买家电话 / 直播场次 |
| `status` | String | 否 | 状态过滤：`P / S / D / X`（`^$|^[PSDX]$`），留空查全部 |
| `secondHand` | Boolean | 否 | `true` 只看二手拍品 / `false` 只看全新拍品，不传查全部 |
| `startDate` / `endDate` | LocalDate | 否 | **成交日期**区间（含当天，`yyyy-MM-dd`，按 `auction_time` 比较） |

### 18.3 `AuctionOrderSaveRequest`（`AUC-05` / `AUC-06` 入参）

| 字段 | 类型 | 必填 | 校验 / 说明 |
|---|---|---|---|
| `auctionNo` | String | 否 | ≤40；新增留空自动生成，手填校验未删除记录内唯一；**编辑忽略** |
| `imageUrl` | String | 否 | ≤500（`@Size`「展示图片地址最多 500 个字符」）；展示图片 URL，可传 `/api/product/upload` 返回的 `/uploads/products/...` 或外链；传 `null` / 空串清空 |
| `auctionSession` | String | 否 | ≤100 |
| `auctionTime` | LocalDateTime | **是** | `@NotNull`，格式 `yyyy-MM-dd HH:mm:ss` |
| `productId` | Long | 否 | 关联商品 ID（不校验存在，仅作关联展示） |
| `productName` | String | **是** | `@NotBlank` ≤200 |
| `productCode` | String | 否 | ≤50 |
| `secondHand` | Boolean | 否 | 不传按 `true`；仅表示二手 / 全新分类，**不再影响**产品状态 |
| `productStatuses` | List\<String\> | 否 | 产品状态多选（`@Size(max = 10)`「产品状态最多选择 10 项」）；每项须为 `MISB / OPENED / DISPLAYED / DAMAGED`，非法返回 `1003`「产品状态不存在：xxx」；后端去重保序后以 `,` 拼接落库，空数组 / 不传存 `NULL`；二手与全新均可选 |
| `price` | BigDecimal | **是** | `@NotNull @DecimalMin("0.01")`，最多 10 位整数 2 位小数；≤0 返回 `1003`「一口价必须大于 0」 |
| `quantity` | Integer | **是** | `@NotNull @Min(1)` |
| `customerId` | Long | 否 | 关联大客户 ID，传了必须存在（`1003`） |
| `customerName` | String | 条件 | ≤80；未填且传了 `customerId` 时取档案姓名，两者都没有返回 `1003`「请填写买家姓名（或选择关联大客户）」 |
| `customerPhone` | String | 否 | ≤30；`^$|^[0-9+\-\s]{6,30}$`；未填且关联大客户时取档案电话 |
| `warehouseId` | Long | 否 | 发货仓库；不传新增默认首个使用中正常仓、编辑保持原值（见 §18.0） |
| `province` / `city` / `district` | String | 否 | ≤50；三段需按「省 → 市 → 区」顺序成对出现，否则 `1003` |
| `addressDetail` | String | 否 | ≤200，门牌号 |
| `receiverAddress` | String | 否 | ≤500；不传由后端按三段 + 门牌号拼接 |
| `remark` | String | 否 | ≤500 |

### 18.4 `AuctionOrderStatusRequest`（`AUC-07` 入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | String | **是** | 目标状态：`S` 发货 / `D` 完成 / `X` 取消（`^[SDX]$`） |
| `remark` | String | 否 | ≤255；非空时以 `[时间] 状态：备注` 追加到订单备注 |

### 18.5 接口详情

#### AUC-01 `GET /api/auction-orders/page` 分页查询拍卖订单

- 权限：登录用户。
- 入参：`AuctionOrderQuery`（§18.2），query string 绑定。
- 出参：`PageResult<AuctionOrderVO>`。
- 说明：按成交时间倒序、再按 id 倒序；`endDate` 按次日零点前比较，包含当天最后一刻的单；列表与详情均按权限填好 `canEdit / canCancel / canDelete / nextStatus / nextStatusText`。**列表出参脱敏**：`customerPhone` 恒为 `null`（不序列化），只下发 `customerPhoneMasked`；`imageUrl`、`productStatuses`、`productStatusTexts` 随行返回。

#### AUC-02 `GET /api/auction-orders/summary` 拍卖订单统计

- 权限：登录用户。
- 出参：`AuctionSummaryVO`：

```json
{ "total": 4, "pendingShip": 1, "finishedCount": 1, "totalAmount": 1999.00 }
```

| 字段 | 说明 |
|---|---|
| `total` | 拍卖单总数（未删除） |
| `pendingShip` | 待发货（`P`）单数 |
| `finishedCount` | 已完成（`D`）单数 |
| `totalAmount` | 累计成交额（状态 `P / S / D` 的 `total_amount` 合计，不含已取消） |

- 说明：统计口径为全量未删除拍卖单，不随列表筛选条件变化。

#### AUC-03 `GET /api/auction-orders/dicts` 拍卖订单字典

- 权限：登录用户。
- 出参：`Map`，固定两个键（`conditions` 键名沿用，值为产品状态多选字典 `编码 → 中文名`）：

```json
{
  "statuses": { "P": "待发货", "S": "已发货", "D": "已完成", "X": "已取消" },
  "conditions": { "MISB": "全新未拆", "OPENED": "已拆未摆", "DISPLAYED": "已摆无盒", "DAMAGED": "有损 / 缺件" }
}
```

- 说明：前端新增 / 编辑页「产品状态」多选下拉与筛选选项均取 `conditions`；`productStatuses` 入参传其键名数组。

#### AUC-04 `GET /api/auction-orders/{id}` 拍卖订单详情

- 权限：登录用户。
- 出参：`AuctionOrderVO`。不存在或已删除返回 `1001`「拍卖订单不存在或已删除」。**详情返回完整 `customerPhone`**（同时仍返回 `customerPhoneMasked`），供列表操作栏「眼睛」按需查看与编辑页回填。

#### AUC-05 `POST /api/auction-orders` 新增拍卖订单

- 权限：销售岗 / 主管级及以上（否则 `403`「只有销售岗或主管可以维护拍卖订单」）。
- 入参：`AuctionOrderSaveRequest`（§18.3）。
- 出参：`Long`（新单 id）。
- 规则：初始状态固定 `P 待发货`；`operator` 取当前登录用户姓名；`auctionNo` 留空按 `AU + yyyyMMdd + 4 位` 生成，手填校验未删除记录内唯一；`totalAmount = price × quantity`；`productStatuses` 逐项校验合法性（非法 `1003`「产品状态不存在：xxx」）、去重保序后逗号拼接落库（空则不存）；`imageUrl` 去空格后落库（空存 `NULL`）；`customerId` 不存在返回 `1003`；`customerName` 未填时取档案姓名；出参仍为 `Long` 新单 id。

```json
{ "imageUrl": "/uploads/products/43b0f93b-38d8-438e-958c-94d12b66e3c1.jpg", "auctionSession": "抖音直播 · 12月20日晚场", "auctionTime": "2026-12-20 20:30:00", "productName": "初音未来 雪未来 1/7 手办", "secondHand": true, "productStatuses": ["OPENED", "DAMAGED"], "price": 680, "quantity": 1, "customerId": 1, "province": "上海市", "city": "市辖区", "district": "浦东新区", "addressDetail": "张江路 88 号", "remark": "盒说齐全" }
```

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护拍卖订单 | 无写权限角色调用 |
| 1000 | 当日拍卖单号已用尽，请手动填写拍卖单号 | 自动取号超过 9999 |
| 1002 | 拍卖单号已存在：xxx | 手填单号与未删除记录重复 |
| 1003 | 产品状态不存在：xxx | `productStatuses` 含非字典编码 |
| 1003 | 产品状态最多选择 10 项 / 展示图片地址最多 500 个字符 | `productStatuses` / `imageUrl` 超限 |
| 1003 | 一口价必须大于 0 / 件数至少为 1 | 金额 / 件数越界 |
| 1003 | 请填写买家姓名（或选择关联大客户） / 关联的大客户不存在或已被删除 | 买家信息缺失或无效 |
| 1003 | 发货仓库不存在或已被删除 / 退货仓不能作为发货地址 | `warehouseId` 无效 |
| 1003 | 收货地址请先选择省份，再选城市 / 收货地址请选择城市 / 收货地址请选择区 / 县 | 省市区三段不完整 |
| 1003 | （其余 `@Valid` 校验文案） | 必填 / 长度 / 格式未过 |

#### AUC-06 `PUT /api/auction-orders/{id}` 编辑拍卖订单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `AuctionOrderSaveRequest`（§18.3）。
- 规则：**仅「待发货」可编辑**，否则 `1000`「「xxx」的拍卖订单不能编辑，只有「待发货」可以编辑」；`auctionNo` 忽略（不改单号）、状态不改；传空清空对应可空字段（展示图片 `imageUrl: null` / `productStatuses: []` / 客户 / 电话 / 地址 / 备注等）；金额与成交额按入参重算。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护拍卖订单 | 无写权限角色调用 |
| 1000 | 「xxx」的拍卖订单不能编辑，只有「待发货」可以编辑 | 状态非 `P` |
| 1001 | 拍卖订单不存在或已删除 | `id` 无效 |
| 1003 | 同 `AUC-05` | 字段校验未过 |

#### AUC-07 `PUT /api/auction-orders/{id}/status` 拍卖订单状态流转

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `AuctionOrderStatusRequest`（§18.4）。
- 合法流转：`P → S` 发货（写 `shipTime`）、`S → D` 完成（写 `finishTime`）、`P / S → X` 取消；其余流转返回 `1000`「拍卖订单当前是「xxx」，不能改成「xxx」」。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护拍卖订单 | 无写权限角色调用 |
| 1000 | 拍卖订单当前是「xxx」，不能改成「xxx」 | 不允许的流转（回退 / 原地 / 终态再流转） |
| 1001 | 拍卖订单不存在或已删除 | `id` 无效 |
| 1003 | 请选择目标状态 / 目标状态只能是 S、D、X | `status` 缺失或非法 |

#### AUC-08 `DELETE /api/auction-orders/{id}` 删除拍卖订单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 规则：**仅「待发货」或「已取消」可删**，否则 `1000`「「xxx」的拍卖订单不能删除：只有「待发货」或「已取消」可以删除，已履约的订单请保留对账」；逻辑删除。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护拍卖订单 | 无写权限角色调用 |
| 1000 | 「xxx」的拍卖订单不能删除：只有「待发货」或「已取消」可以删除，已履约的订单请保留对账 | 状态为 `S / D` |
| 1001 | 拍卖订单不存在或已删除 | `id` 无效 |

---

## 19. 预售订单接口

> 页面：**菜单 → 订单管理 → 预售订单**（`/order/presale/list`，列表 + 统计）、**新增预售订单**（`/order/presale/create`，独立建单 / 编辑页，`?id=` 进入编辑）。
> 落库 `presale_order`（单表，一个预售商品一条单，不设明细表）。
> 业务口径：预告新货预售 —— 客户先付一部分定金，货到后通知补尾款。**交期不定、不受时效影响**：表中没有任何到期 / 失效字段，也没有定时任务或按时间判断的逾期 / 自动取消逻辑，`arrivalNote` 仅为自由文本说明。

### 19.0 通用约定

| 项 | 约定 |
|---|---|
| 金额口径 | `unitPrice` 预售价（单价，>0）、`quantity` 件数（≥1）、`totalAmount = unitPrice × quantity`；`depositAmount` 定金（>0 且 **< 订单总额**，必须留尾款）、`balanceAmount = totalAmount − depositAmount`；全部由后端重算（保留 2 位小数） |
| 状态流转 | `P 待付定金 → A 已付定金 → B 待付尾款 → D 已完成`；`P / A / B` 可取消成 `X`。单向不可回退、原地不动也拒绝（`1000`）；目标状态非法返回 `1003`「状态只能是 P、A、B、D、X」。`P → A` 写 `depositTime`、`A → B` 写 `arrivalTime`、`B → D` 写 `balanceTime` + `finishTime`、取消写 `cancelTime` + `cancelReason`（取请求 `remark`）；非空 `remark` 同时以 `[yyyy-MM-dd HH:mm] 状态：备注` 追加留痕 |
| 交期 / 时效 | **不设时效**：没有到期日、失效时间、自动取消或逾期字段；`arrivalNote`（≤200）仅作到货说明（如「预计 2027 年 3 月到货，以实际到货为准」），状态只能人工推进 |
| 单号 `presaleNo` | 留空生成 `PS + yyyyMMdd + 4 位流水`（取号包含已逻辑删除的记录；当日用尽 `1000`「当日预售单号已用尽，请手动填写预售单号」）；手填未删除内唯一，重复 `1002`「预售单号已存在：xxx」；**编辑忽略并保留原单号** |
| 编辑 / 删除限制 | 「待付定金」「已付定金」「待付尾款」（`P / A / B`）可编辑（`PRS-06`），传空清空可空字段；仅「待付定金」「已取消」（`P / X`）可删除（`PRS-08`，逻辑删除），已收定金 / 已完成要留档对账不可删 |
| 可空字段 | 建单只强制预售商品名称 + 预售时间 + 预售价 + 件数 + 定金 + 客户姓名（或关联大客户）；SKU / 到货说明 / 电话 / 仓库 / 地址 / 备注都可空 |
| 客户电话脱敏 | `customer_phone` 明文仍落库（建单快照）；列表接口（`PRS-01`）不下发明文，`customerPhone` 恒为 `null`、只给 `customerPhoneMasked`（保留前 3 后 4，如 `138****8001`）；详情接口（`PRS-04`）返回完整 `customerPhone`，供列表操作栏「眼睛」按需查看与编辑页回填。`keyword` 仍可按完整电话搜索（出参脱敏） |
| 关联大客户 / 地址 | 同 §18.0（`customerId` 可空、传了必须存在；电话未填用档案补齐；发货仓库缺省首个使用中正常仓；收货地址三段 + 门牌号由后端拼接）；编辑时不传 `warehouseId` 保持原发货仓 |
| 权限 | 查询（`PRS-01`~`PRS-04`）对所有登录用户开放；写操作（`PRS-05`~`PRS-08`）限**销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上**，越权返回 `code=403`「只有销售岗或主管可以维护预售订单」。前端菜单「新增预售订单」与 `/order/presale/create` 路由守卫同口径 |
| 出参操作标识 | `PresaleOrderVO` 带 `canEdit / canCancel / canDelete / nextStatus / nextStatusText`，由后端按「当前用户有写权限且状态允许」算好（`nextStatusText`：`A` → 确认收定金、`B` → 确认到货、`D` → 确认收尾款），前端据此渲染列表操作栏 |

### 19.1 `PresaleOrderVO`（预售订单）

```json
{
  "id": 1,
  "presaleNo": "PS202612190001",
  "presaleTime": "2026-12-19T18:00:00",
  "productId": null,
  "productName": "初音未来 2027 春季交响乐 1/7 手办",
  "productCode": null,
  "quantity": 1,
  "unitPrice": 1099.00,
  "totalAmount": 1099.00,
  "depositAmount": 300.00,
  "balanceAmount": 799.00,
  "arrivalNote": "预计 2027 年 3 月到货，以实际到货为准",
  "customerId": 1,
  "customerName": "沈亦舟",
  "customerPhoneMasked": "138****8001",
  "warehouseId": 1,
  "warehouseName": "上海库",
  "warehouseAddress": "上海市浦东新区新川路180号",
  "province": "上海市",
  "city": "市辖区",
  "district": "浦东新区",
  "addressDetail": "张江路 88 号",
  "receiverAddress": "上海市 浦东新区 张江路 88 号",
  "status": "P",
  "statusText": "待付定金",
  "depositTime": null,
  "arrivalTime": null,
  "balanceTime": null,
  "finishTime": null,
  "cancelTime": null,
  "cancelReason": null,
  "operator": "系统管理员",
  "remark": null,
  "createTime": "2026-12-19T18:00:00",
  "updateTime": "2026-12-19T18:00:00",
  "canEdit": true,
  "canCancel": true,
  "canDelete": true,
  "nextStatus": "A",
  "nextStatusText": "确认收定金"
}
```

> 说明：上方示例为 `PRS-01` 列表出参，**不含 `customerPhone`**；`PRS-04` 详情在 `customerPhoneMasked` 之外额外返回完整 `"customerPhone": "13800138001"`（前端列表点操作栏「眼睛」时按 id 调详情取完整号码，刷新 / 翻页恢复打码）。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 主键 |
| `presaleNo` | String | 预售单号 `PS + yyyyMMdd + 4 位` |
| `presaleTime` | LocalDateTime | 预售下单时间 |
| `productId` | Long | 关联手办商品 `figure_product.id`，可空 |
| `productName` / `productCode` | String | 预售商品名称 / SKU 快照 |
| `quantity` | Integer | 件数 |
| `unitPrice` / `totalAmount` | BigDecimal | 预售价（单价）/ 订单总额（`unitPrice × quantity`） |
| `depositAmount` / `balanceAmount` | BigDecimal | 定金 / 尾款（`totalAmount − depositAmount`） |
| `arrivalNote` | String | 到货说明（自由文本，不设时效） |
| `customerId` | Long | 关联大客户 `key_customer.id`，可空（散客） |
| `customerName` | String | 客户姓名 / 昵称 |
| `customerPhone` | String | 完整客户电话：仅 `PRS-04` 详情返回；`PRS-01` 列表不下发，恒为 `null` |
| `customerPhoneMasked` | String | 客户电话掩码（保留前 3 后 4，如 `138****8001`），列表展示用 |
| `warehouseId` / `warehouseName` / `warehouseAddress` | Long / String / String | 发货仓库 ID / 名称 / 地址 |
| `province` / `city` / `district` / `addressDetail` | String | 收货地址三段 + 门牌号 |
| `receiverAddress` | String | 完整收货地址（后端拼接） |
| `status` / `statusText` | String | 状态编码（`P 待付定金 / A 已付定金 / B 待付尾款 / D 已完成 / X 已取消`）/ 中文名 |
| `depositTime` | LocalDateTime | 收定金时间（`P → A`） |
| `arrivalTime` | LocalDateTime | 确认到货时间（`A → B`） |
| `balanceTime` / `finishTime` | LocalDateTime | 收尾款时间 / 完成时间（`B → D` 同时写入） |
| `cancelTime` / `cancelReason` | LocalDateTime / String | 取消时间 / 取消原因（`→ X` 写入，原因取请求 `remark`，可空） |
| `operator` | String | 建单人 |
| `remark` | String | 备注（状态流转备注追加留痕） |
| `createTime` / `updateTime` | LocalDateTime | 创建 / 更新时间 |
| `canEdit` / `canCancel` / `canDelete` | Boolean | 当前用户可做的操作（见 §19.0） |
| `nextStatus` / `nextStatusText` | String | 下一步状态与动作文案（`P` → `A` 确认收定金，`A` → `B` 确认到货，`B` → `D` 确认收尾款，终态为 `null`） |

### 19.2 `PresaleOrderQuery`（`PRS-01` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` | Integer | 否 | 页码，默认 `1` |
| `size` | Integer | 否 | 每页条数，默认 `10`（≤100） |
| `keyword` | String | 否 | 模糊匹配：预售单号 / 商品名称 / 客户姓名 / 客户电话 |
| `status` | String | 否 | 状态过滤：`P / A / B / D / X`（`^$|^[PABDX]$`），留空查全部 |
| `startDate` / `endDate` | LocalDate | 否 | **预售日期**区间（含当天，`yyyy-MM-dd`，按 `presale_time` 比较） |

### 19.3 `PresaleOrderSaveRequest`（`PRS-05` / `PRS-06` 入参）

| 字段 | 类型 | 必填 | 校验 / 说明 |
|---|---|---|---|
| `presaleNo` | String | 否 | ≤40；新增留空自动生成，手填校验未删除内唯一；**编辑忽略** |
| `presaleTime` | LocalDateTime | **是** | `@NotNull`，格式 `yyyy-MM-dd HH:mm:ss` |
| `productId` | Long | 否 | 关联商品 ID（不校验存在） |
| `productName` | String | **是** | `@NotBlank` ≤200 |
| `productCode` | String | 否 | ≤50 |
| `quantity` | Integer | **是** | `@NotNull @Min(1)` |
| `unitPrice` | BigDecimal | **是** | `@NotNull @DecimalMin("0.01")`，≤10 位整数 2 位小数；≤0 返回 `1003`「预售价必须大于 0」 |
| `depositAmount` | BigDecimal | **是** | `@NotNull @DecimalMin("0.01")`；≤0 返回 `1003`「定金必须大于 0」；≥ 订单总额返回 `1003`「定金必须小于订单总额（需留尾款）」 |
| `arrivalNote` | String | 否 | ≤200；仅到货说明文本，不参与任何时效判断 |
| `customerId` | Long | 否 | 关联大客户 ID，传了必须存在（`1003`） |
| `customerName` | String | 条件 | ≤80；未填且关联大客户时取档案姓名，否则 `1003`「请填写客户姓名（或选择关联大客户）」 |
| `customerPhone` | String | 否 | ≤30；`^$|^[0-9+\-\s]{6,30}$` |
| `warehouseId` | Long | 否 | 发货仓库；不传新增默认首个使用中正常仓、编辑保持原值 |
| `province` / `city` / `district` | String | 否 | ≤50；三段需按顺序成对出现，否则 `1003` |
| `addressDetail` | String | 否 | ≤200，门牌号 |
| `receiverAddress` | String | 否 | ≤500；不传由后端拼接 |
| `remark` | String | 否 | ≤500 |

### 19.4 `PresaleOrderStatusRequest`（`PRS-07` 入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | String | **是** | 目标状态：`A` 确认收定金 / `B` 确认到货 / `D` 确认收尾款 / `X` 取消（`^[ABDX]$`） |
| `remark` | String | 否 | ≤255；取消时同时记为 `cancelReason`；非空时以 `[时间] 状态：备注` 追加到备注 |

### 19.5 接口详情

#### PRS-01 `GET /api/presale-orders/page` 分页查询预售订单

- 权限：登录用户。
- 入参：`PresaleOrderQuery`（§19.2），query string 绑定。
- 出参：`PageResult<PresaleOrderVO>`。
- 说明：按预售时间倒序、再按 id 倒序；`endDate` 按次日零点前比较；列表与详情均按权限填好 `canEdit / canCancel / canDelete / nextStatus / nextStatusText`。**列表脱敏**：`customerPhone` 不下发（恒为 `null`），只给 `customerPhoneMasked`；`keyword` 仍可按完整电话搜索，出参脱敏。

#### PRS-02 `GET /api/presale-orders/summary` 预售订单统计

- 权限：登录用户。
- 出参：`PresaleSummaryVO`：

```json
{
  "total": 5,
  "pendingDeposit": 1,
  "depositPaid": 1,
  "pendingBalance": 1,
  "finishedCount": 1,
  "depositReceived": 800.00,
  "balancePending": 1598.00,
  "finishedAmount": 799.00
}
```

| 字段 | 说明 |
|---|---|
| `total` | 预售单总数（未删除） |
| `pendingDeposit` / `depositPaid` / `pendingBalance` | 待付定金（`P`）/ 已付定金（`A`）/ 待付尾款（`B`）单数 |
| `finishedCount` | 已完成（`D`）单数 |
| `depositReceived` | 已收定金合计（状态 `A / B / D` 的 `deposit_amount`，已取消不计） |
| `balancePending` | 待收尾款合计（状态 `A / B` 的 `balance_amount`，定金已收但尾款未收） |
| `finishedAmount` | 已完成成交额（状态 `D` 的 `total_amount`） |

- 说明：统计口径为全量未删除预售单，不随列表筛选条件变化。

#### PRS-03 `GET /api/presale-orders/dicts` 预售订单字典

- 权限：登录用户。
- 出参：`Map`，固定一个键：

```json
{
  "statuses": { "P": "待付定金", "A": "已付定金", "B": "待付尾款", "D": "已完成", "X": "已取消" }
}
```

#### PRS-04 `GET /api/presale-orders/{id}` 预售订单详情

- 权限：登录用户。
- 出参：`PresaleOrderVO`。不存在或已删除返回 `1001`「预售订单不存在或已删除」。**详情返回完整 `customerPhone`**（同时仍返回 `customerPhoneMasked`），供列表操作栏「眼睛」按需查看与编辑页回填。

#### PRS-05 `POST /api/presale-orders` 新增预售订单

- 权限：销售岗 / 主管级及以上（否则 `403`「只有销售岗或主管可以维护预售订单」）。
- 入参：`PresaleOrderSaveRequest`（§19.3）。
- 出参：`Long`（新单 id）。
- 规则：初始状态固定 `P 待付定金`；`operator` 取当前登录用户姓名；`presaleNo` 留空按 `PS + yyyyMMdd + 4 位` 生成，手填校验未删除内唯一；`totalAmount = unitPrice × quantity`、`balanceAmount = totalAmount − depositAmount`；定金必须大于 0 且小于订单总额。

```json
{ "presaleTime": "2026-12-19 18:00:00", "productName": "初音未来 2027 春季交响乐 1/7 手办", "quantity": 1, "unitPrice": 1099, "depositAmount": 300, "arrivalNote": "预计 2027 年 3 月到货，以实际到货为准", "customerId": 1, "remark": "到货后微信通知补尾款" }
```

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护预售订单 | 无写权限角色调用 |
| 1000 | 当日预售单号已用尽，请手动填写预售单号 | 自动取号超过 9999 |
| 1002 | 预售单号已存在：xxx | 手填单号与未删除记录重复 |
| 1003 | 预售价必须大于 0 / 件数至少为 1 | 价格 / 件数越界 |
| 1003 | 定金必须大于 0 / 定金必须小于订单总额（需留尾款） | 定金越界 |
| 1003 | 请填写客户姓名（或选择关联大客户） / 关联的大客户不存在或已被删除 | 客户信息缺失或无效 |
| 1003 | 发货仓库不存在或已被删除 / 退货仓不能作为发货地址 | `warehouseId` 无效 |
| 1003 | 收货地址请先选择省份，再选城市 / 收货地址请选择城市 / 收货地址请选择区 / 县 | 省市区三段不完整 |
| 1003 | （其余 `@Valid` 校验文案） | 必填 / 长度 / 格式未过 |

#### PRS-06 `PUT /api/presale-orders/{id}` 编辑预售订单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PresaleOrderSaveRequest`（§19.3）。
- 规则：**仅「待付定金」「已付定金」「待付尾款」可编辑**，否则 `1000`「「xxx」的预售订单不能编辑，只有「待付定金」「已付定金」「待付尾款」可以编辑」；`presaleNo` 忽略（不改单号）、状态与各时间节点不改；传空清空可空字段；金额按入参重算。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护预售订单 | 无写权限角色调用 |
| 1000 | 「xxx」的预售订单不能编辑，只有「待付定金」「已付定金」「待付尾款」可以编辑 | 状态为 `D / X` |
| 1001 | 预售订单不存在或已删除 | `id` 无效 |
| 1003 | 同 `PRS-05` | 字段校验未过 |

#### PRS-07 `PUT /api/presale-orders/{id}/status` 预售订单状态流转

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 入参：路径 `id` + `PresaleOrderStatusRequest`（§19.4）。
- 合法流转：`P → A` 确认收定金（写 `depositTime`）、`A → B` 确认到货（写 `arrivalTime`，进入待付尾款）、`B → D` 确认收尾款（写 `balanceTime` + `finishTime`）、`P / A / B → X` 取消（写 `cancelTime` + `cancelReason`）；其余流转返回 `1000`「预售订单当前是「xxx」，不能改成「xxx」」。
- 说明：交期不定、不设时效，状态只能由人工推进；系统不会自动取消或标记逾期。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护预售订单 | 无写权限角色调用 |
| 1000 | 预售订单当前是「xxx」，不能改成「xxx」 | 不允许的流转（回退 / 原地 / 终态再流转） |
| 1001 | 预售订单不存在或已删除 | `id` 无效 |
| 1003 | 请选择目标状态 / 目标状态只能是 A、B、D、X | `status` 缺失或非法 |

#### PRS-08 `DELETE /api/presale-orders/{id}` 删除预售订单

- 权限：销售岗 / 主管级及以上（否则 `403`）。
- 规则：**仅「待付定金」或「已取消」可删**，否则 `1000`「「xxx」的预售订单不能删除：只有「待付定金」或「已取消」可以删除，已收定金 / 已完成的订单请保留对账」；逻辑删除。

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管可以维护预售订单 | 无写权限角色调用 |
| 1000 | 「xxx」的预售订单不能删除：只有「待付定金」或「已取消」可以删除，已收定金 / 已完成的订单请保留对账 | 状态为 `A / B / D` |
| 1001 | 预售订单不存在或已删除 | `id` 无效 |

---

## 20. 优惠券接口（优惠管理）

> 页面：**菜单 → 优惠管理 → 创建优惠券**（`/promo/coupon/create`，左侧分节表单 + 右侧发放摘要吸顶）、**优惠券列表**（`/promo/coupon/list`，6 张统计卡 + 筛选 + 表格 + 核销弹窗 + 详情抽屉；创建成功后带 `?couponId=` 跳到列表只看本批券）。
> 落库两张表：`promo_coupon`（券规则 / 模板，一次创建一条）、`promo_coupon_issue`（发到客户手上的券，每人每张一条、唯一券码）。
> 业务口径：创建券时一次完成「建规则 + 发券」；已发出的券把规则与客户资料全部拍成快照，之后修改规则不影响手上的券。

### 20.0 通用约定

| 项 | 约定 |
|---|---|
| 券类型 `type` | `FULL_REDUCTION` 满减券：`thresholdAmount`（门槛，0 = 无门槛）+ `reduceAmount`（满减金额，必须 > 0；门槛 > 0 时必须小于门槛）；`DISCOUNT` 折扣券：`discountRate`（0 < 折扣率 < 1，如 9.5 折传 `0.9500`）+ `maxDiscount`（最高优惠封顶，必须 > 0）。与券类型无关的字段置空落库 |
| 规则文案 `ruleText` | 后端按规则拼好快照：满减券「满100减20」/ 无门槛「无门槛减10」；折扣券「9.5折，最高优惠30元」，有门槛时「满200元可用，9.5折，最高优惠30元」。列表与详情直接展示 `ruleText` |
| 有效期 `validityType` | `FIXED` 固定时间：必填 `validStart` / `validEnd`，`validEnd` 必须晚于 `validStart` 且晚于当前时间，整批券共用同一对起止时间；`DAYS` 发放后 N 天有效：必填 `validDays`（1~3650），发放时换算成每张券自己的 `validStart = 发放时刻`、`validEnd = 发放时刻 + N 天` |
| 发放对象 `targetType` | `USER` 指定客户：传 `customerIds`（去重保序，为空 `1003`；客户须存在且处于「维护中」`status = 1`，否则 `1003`）；`GROUP` 客群：传 `groupCode`（6 个预设客群，见下表），按大客户档案与有效销售订单实时圈定，客群为空 `1003` |
| 每人张数 / 单次上限 | `perUserCount` 1~99；单次发放总数 = 客户数 × 每人张数，**上限 500 张**，超出返回 `1003`「单次发放数量不能超过 500 张（本次 N 张）…」 |
| 发放 | `CPN-03` 在**一个事务**内完成：先插入券规则 `promo_coupon`，再按客户 × 张数逐张插入 `promo_coupon_issue`（每张一行、唯一券码；券名 / 类型 / 规则文案 / 门槛 / 减免 / 折扣率 / 封顶 / 客户 id / 姓名 / 电话 / 备注全部快照）；返回本次批次号、覆盖客户数与发放张数；任一步失败整批回滚 |
| 券码 / 批次号 | 券码 `CP + yyyyMMdd + 至少 6 位流水`（流水取券记录自增 id，`%06d`）；批次号 `GB + yyyyMMddHHmmss + 4 位随机`（同一次发放共用一个批次号，可按批次号追溯） |
| 状态 `status` | 库里只存 `U` 未使用 / `D` 已核销 / `V` 已作废；**「已过期」不落库**，出参 / 列表筛选 / 统计统一按 `status = 'U' 且 valid_end < NOW()` 实时推导为 `E` 已过期（不依赖定时任务） |
| 核销计算 | 优惠金额一律由**后端**按券快照规则计算（不信任前端）：满减券 = `reduceAmount`；折扣券 = `orderAmount × (1 − discountRate)` 四舍五入到分，再受 `maxDiscount` 封顶；最后限制 `0 ≤ 优惠 ≤ orderAmount` |
| 核销校验 | 依次校验：已核销（`1000`）→ 已作废（`1000`）→ 未到生效时间（`1000`「优惠券尚未到生效时间，不能核销」）→ 已过期（`1000`）→ 订单金额 < 门槛（`1000`「订单金额未达到使用门槛（满X元可用），不能核销」）。写库带 `status = 'U'` 条件，并发 / 重复点击只会有一次成功，其余返回 `1000`「优惠券状态已变化（可能已被核销或作废），请刷新后重试」 |
| 作废 | 仅主管级及以上；只能作废**未使用且未过期**的券（已核销 / 已作废 / 已过期分别返回 `1000`）；记录 `voidTime / voidBy / voidReason`（原因选填），作废为终态、不可恢复 |
| 发放方式 `sourceType` | `USER` 指定客户 / `GROUP` 客群；`sourceName` 为展示文案：「指定客户」/「客群：近30天成交客户」 |
| 客户电话脱敏 | `customer_phone` 明文落库（发券时快照）；列表 `CPN-04` 不下发明文，`customerPhone` 恒为 `null`（不序列化）、只给 `customerPhoneMasked`（保留前 3 后 4，如 `138****8001`）；详情 `CPN-06` 返回完整 `customerPhone`。`keyword` 仍可按完整电话搜索（出参脱敏） |
| 权限 | 查询（`CPN-01` / `CPN-02` / `CPN-04`~`CPN-06`）对所有登录用户开放；**创建并发放**（`CPN-03`）与**作废**（`CPN-08`）限主管级及以上（否则 `403`「只有主管级及以上可以创建并发放优惠券」/「只有主管级及以上可以作废优惠券」）；**核销**（`CPN-07`）限销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上（否则 `403`「只有销售岗或主管级及以上可以核销优惠券」）。前端菜单「创建优惠券」与 `/promo/coupon/create` 路由守卫同口径 |
| 出参操作标识 | `CouponIssueVO` 带 `expired` / `notStarted` / `canRedeem` / `canVoid`，由后端按当前登录用户权限与券状态算好：`canRedeem = 可核销角色 && status = U && 当前时间在 [validStart, validEnd] 内`；`canVoid = 主管级及以上 && status = U && 未过期`；前端据此渲染列表操作栏与按钮 |
| 统计口径 | `CPN-05` 统计全部未删除券，不随列表筛选变化：`unused` = `U` 且未过期、`expired` = `U` 且已过期、`used` = `D`、`voidCount` = `V`、`usedDiscountAmount` = 已核销券 `used_discount_amount` 合计（与列表筛选同口径） |

**预设客群（`groupCode`，`CPN-01`）**

| code | 名称 | 圈定口径 |
|---|---|---|
| `ALL` | 全部维护中客户 | 大客户档案 `status = 1`（维护中） |
| `NO_ORDER` | 未成交客户 | 已建档但无有效成交（无订单或订单全部为已取消 `X` / 已驳回 `R`） |
| `HAS_ORDER` | 有成交客户 | 有过有效成交（排除 `X` / `R` 订单）的维护中客户 |
| `RECENT_30` | 近30天成交客户 | 近 30 天内有有效成交的维护中客户 |
| `DORMANT` | 沉睡客户 | 有过成交但近 90 天没有新成交的维护中客户 |
| `BIRTHDAY` | 本月生日客户 | 本月过生日的维护中客户 |

**枚举**

| 枚举 | 取值 |
|---|---|
| 券类型 `couponType` | `FULL_REDUCTION` 满减券 / `DISCOUNT` 折扣券 |
| 有效期类型 `validityType` | `FIXED` 固定时间 / `DAYS` 发放后 N 天有效 |
| 发放方式 `sourceType` | `USER` 指定客户 / `GROUP` 客群 |
| 展示状态 `status` | `U` 未使用 / `D` 已核销 / `E` 已过期 / `V` 已作废 |

### 20.1 `CouponIssueVO`（已发放优惠券）

`CPN-04`（列表）与 `CPN-06`（详情）共用；列表不下发明文 `customerPhone`（只给 `customerPhoneMasked`），详情返回完整 `customerPhone`。

```json
{
  "id": 101,
  "couponId": 12,
  "couponCode": "CP20261226000101",
  "couponName": "周年庆满100减20",
  "couponType": "FULL_REDUCTION",
  "couponTypeText": "满减券",
  "ruleText": "满100减20",
  "thresholdAmount": 100.00,
  "reduceAmount": 20.00,
  "discountRate": null,
  "maxDiscount": null,
  "customerId": 1,
  "customerName": "江砚",
  "customerPhone": null,
  "customerPhoneMasked": "135****5005",
  "sourceType": "USER",
  "sourceTypeText": "指定客户",
  "sourceCode": null,
  "sourceName": "指定客户",
  "batchNo": "GB20261226101530A1B2",
  "validStart": "2026-12-26T00:00:00",
  "validEnd": "2027-01-31T23:59:59",
  "issuedTime": "2026-12-26T10:15:30",
  "issuedBy": "张主管",
  "remark": "周年庆专享，不与其他优惠同享",
  "status": "U",
  "statusText": "未使用",
  "expired": false,
  "notStarted": false,
  "canRedeem": true,
  "canVoid": true,
  "usedTime": null,
  "usedBy": null,
  "usedOrderNo": null,
  "usedOrderAmount": null,
  "usedDiscountAmount": null,
  "usedRemark": null,
  "voidTime": null,
  "voidBy": null,
  "voidReason": null
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 券记录 id（`promo_coupon_issue.id`），核销 / 作废 / 详情接口的路径参数 |
| `couponId` | Long | 所属券规则 id（`promo_coupon.id`），列表可按它筛选同批发放的券 |
| `couponCode` | String | 券码：`CP + yyyyMMdd + 至少 6 位流水` |
| `couponName` | String | 券名称快照 |
| `couponType` / `couponTypeText` | String | 券类型编码 / 中文名（满减券 / 折扣券） |
| `ruleText` | String | 规则文案快照，如「满100减20」「9.5折，最高优惠30元」 |
| `thresholdAmount` | BigDecimal | 使用门槛（元）；0 表示无门槛 |
| `reduceAmount` | BigDecimal | 满减金额（元）；满减券有值，折扣券为 `null` |
| `discountRate` | BigDecimal | 折扣率（0~1，如 `0.9500` = 9.5 折）；折扣券有值，满减券为 `null` |
| `maxDiscount` | BigDecimal | 最高优惠金额（元）；折扣券有值 |
| `customerId` / `customerName` | Long / String | 大客户 id / 姓名快照 |
| `customerPhone` | String | 客户手机号，**仅 `CPN-06` 详情返回**；`CPN-04` 列表恒为 `null` 不序列化 |
| `customerPhoneMasked` | String | 客户手机号掩码（保留前 3 后 4），列表与详情都返回 |
| `sourceType` / `sourceTypeText` | String | 发放方式编码 / 中文名（指定客户 / 客群） |
| `sourceCode` | String | 客群编码（`GROUP` 时有值，如 `RECENT_30`） |
| `sourceName` | String | 发放来源文案，如「指定客户」「客群：近30天成交客户」 |
| `batchNo` | String | 发放批次号：`GB + yyyyMMddHHmmss + 4 位随机` |
| `validStart` / `validEnd` | LocalDateTime | 有效期起 / 止 |
| `issuedTime` / `issuedBy` | LocalDateTime / String | 发放时间 / 发放人姓名 |
| `remark` | String | 券备注 / 使用说明快照 |
| `status` / `statusText` | String | **展示状态**（实时推导）：`U` 未使用 / `D` 已核销 / `E` 已过期 / `V` 已作废 及其中文名 |
| `expired` | Boolean | 是否已过期（`status = E`） |
| `notStarted` | Boolean | 是否尚未到生效时间（`status = U` 且当前时间 < `validStart`） |
| `canRedeem` | Boolean | 当前登录用户能否核销：可核销角色 + 未使用 + 当前时间在有效期内（见 §20.0） |
| `canVoid` | Boolean | 当前登录用户能否作废：主管级及以上 + 未使用 + 未过期 |
| `usedTime` / `usedBy` | LocalDateTime / String | 核销时间 / 核销人姓名 |
| `usedOrderNo` | String | 核销关联订单号（选填） |
| `usedOrderAmount` | BigDecimal | 核销时订单金额（元） |
| `usedDiscountAmount` | BigDecimal | 核销时实际优惠金额（元），后端按规则计算 |
| `usedRemark` | String | 核销备注 |
| `voidTime` / `voidBy` / `voidReason` | LocalDateTime / String / String | 作废时间 / 作废人 / 作废原因 |

### 20.2 其它出参

**`CouponIssueSummaryVO`（`CPN-05` 优惠券统计）**

```json
{
  "total": 12,
  "unused": 8,
  "used": 2,
  "expired": 1,
  "voidCount": 1,
  "usedDiscountAmount": 25.00
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `total` | Long | 发放总张数（未删除） |
| `unused` | Long | 未使用张数（`U` 且 `valid_end >= NOW()`） |
| `used` | Long | 已核销张数（`D`） |
| `expired` | Long | 已过期张数（`U` 且 `valid_end < NOW()`） |
| `voidCount` | Long | 已作废张数（`V`） |
| `usedDiscountAmount` | BigDecimal | 累计核销优惠金额（已核销券 `used_discount_amount` 之和，保留 2 位） |

**`CouponCreateResultVO`（`CPN-03` 创建并发放结果）**

```json
{
  "couponId": 12,
  "couponName": "周年庆满100减20",
  "typeText": "满减券",
  "ruleText": "满100减20",
  "batchNo": "GB20261226101530A1B2",
  "customerCount": 1,
  "issuedCount": 1,
  "validStart": "2026-12-26T00:00:00",
  "validEnd": "2027-01-31T23:59:59"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `couponId` | Long | 券规则 id（`promo_coupon.id`） |
| `couponName` / `typeText` / `ruleText` | String | 券名称 / 券类型中文名 / 规则文案 |
| `batchNo` | String | 本批发放批次号 |
| `customerCount` | Integer | 本次覆盖客户数（去重后的客户人数） |
| `issuedCount` | Integer | 本次发放张数（客户数 × 每人张数） |
| `validStart` / `validEnd` | LocalDateTime | 本批券有效期起 / 止（`DAYS` 为发放时刻与发放时刻 + N 天） |

**`CouponRedeemResultVO`（`CPN-07` 核销结果）**

```json
{
  "couponCode": "CP20261226000101",
  "couponName": "周年庆满100减20",
  "ruleText": "满100减20",
  "orderNo": "SO202612260001",
  "orderAmount": 168.00,
  "discountAmount": 20.00,
  "usedTime": "2026-12-26T11:20:00"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `couponCode` / `couponName` / `ruleText` | String | 券码 / 券名称 / 规则文案 |
| `orderNo` | String | 关联订单号（请求未填为 `null`） |
| `orderAmount` | BigDecimal | 订单金额（元） |
| `discountAmount` | BigDecimal | 本次实际优惠金额（元），后端计算 |
| `usedTime` | LocalDateTime | 核销时间 |

**`CustomerGroupVO`（`CPN-01` 预设客群）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | String | 客群编码：`ALL` / `NO_ORDER` / `HAS_ORDER` / `RECENT_30` / `DORMANT` / `BIRTHDAY` |
| `name` | String | 客群名称 |
| `description` | String | 圈定口径说明 |
| `customerCount` | Long | 当前命中客户数（实时计算） |
| `sampleNames` | List\<String\> | 示例客户姓名（最多 5 个，供发放前预览） |

### 20.3 `CouponCreateRequest`（`CPN-03` 创建并发放入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `name` | String | 是 | 券名称，≤ 80 字符 |
| `type` | String | 是 | 券类型：`FULL_REDUCTION` / `DISCOUNT` |
| `thresholdAmount` | BigDecimal | 是 | 使用门槛（元），≥ 0，最多 8 位整数 2 位小数；0 = 无门槛 |
| `reduceAmount` | BigDecimal | 满减券必填 | 满减金额（元），> 0，最多 8 位整数 2 位小数；门槛 > 0 时必须小于门槛 |
| `discountRate` | BigDecimal | 折扣券必填 | 折扣率，`0.01`~`0.99`（9.5 折传 `0.9500`），最多 4 位小数 |
| `maxDiscount` | BigDecimal | 折扣券必填 | 最高优惠金额（元），> 0，最多 8 位整数 2 位小数（优惠封顶） |
| `validityType` | String | 是 | 有效期类型：`FIXED` / `DAYS` |
| `validStart` | LocalDateTime | `FIXED` 必填 | 固定有效期开始时间 |
| `validEnd` | LocalDateTime | `FIXED` 必填 | 固定有效期结束时间，必须晚于开始时间与当前时间 |
| `validDays` | Integer | `DAYS` 必填 | 发放后有效天数，1~3650 |
| `remark` | String | 否 | 备注 / 使用说明，≤ 255 字符 |
| `targetType` | String | 是 | 发放对象方式：`USER` 指定客户 / `GROUP` 客群 |
| `customerIds` | List\<Long\> | `USER` 必填 | 指定客户的大客户 id 列表（去重保序；全部客户须存在且为维护中） |
| `groupCode` | String | `GROUP` 必填 | 预设客群编码，≤ 30 字符 |
| `perUserCount` | Integer | 是 | 每位客户发放张数，1~99 |

### 20.4 `CouponIssueQuery`（`CPN-04` 查询入参）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `page` | long | 否 | 页码，从 1 开始，默认 1 |
| `size` | long | 否 | 每页条数，1~100，默认 10 |
| `keyword` | String | 否 | 关键字，模糊匹配券码 / 券名称 / 客户姓名 / 客户手机号 / 核销订单号 |
| `type` | String | 否 | 券类型：`FULL_REDUCTION` / `DISCOUNT`，留空查全部 |
| `status` | String | 否 | 展示状态：`U` / `D` / `E` / `V`，留空查全部（与出参 `status` 同口径，过期实时推导） |
| `sourceType` | String | 否 | 发放方式：`USER` / `GROUP`，留空查全部 |
| `couponId` | Long | 否 | 按券规则 id 过滤（创建成功后跳转列表把 `?couponId=` 带过来，只看本批） |

### 20.5 核销 / 作废入参

**`CouponRedeemRequest`（`CPN-07` 入参）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `orderNo` | String | 否 | 关联订单号，≤ 64 字符 |
| `orderAmount` | BigDecimal | 是 | 订单金额（元），> 0，最多 8 位整数 2 位小数；用于校验门槛并作为折扣券计算基数 |
| `remark` | String | 否 | 核销备注，≤ 255 字符 |

**`CouponVoidRequest`（`CPN-08` 入参，请求体可省略）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | String | 否 | 作废原因，≤ 255 字符 |

### 20.6 接口详情

#### CPN-01 `GET /api/promo/customer-groups` 预设客群列表

- 权限：登录用户。
- 入参：无。
- 出参：`List<CustomerGroupVO>`，固定返回 6 个客群（顺序：`ALL` / `NO_ORDER` / `HAS_ORDER` / `RECENT_30` / `DORMANT` / `BIRTHDAY`），`customerCount` 与 `sampleNames` 每次实时计算。
- 示例：

```json
[
  {
    "code": "ALL",
    "name": "全部维护中客户",
    "description": "所有状态为「维护中」的大客户档案",
    "customerCount": 6,
    "sampleNames": ["江砚", "苏晚棠", "温以宁", "沈知意", "谢云舟"]
  },
  {
    "code": "BIRTHDAY",
    "name": "本月生日客户",
    "description": "本月过生日的维护中客户（适合发生日礼券）",
    "customerCount": 1,
    "sampleNames": ["温以宁"]
  }
]
```

#### CPN-02 `GET /api/promo/coupons/dicts` 优惠券字典

- 权限：登录用户。
- 入参：无。
- 出参：`Map`，固定四个键：

```json
{
  "types": { "FULL_REDUCTION": "满减券", "DISCOUNT": "折扣券" },
  "validityTypes": { "FIXED": "固定时间", "DAYS": "发放后 N 天有效" },
  "statuses": { "U": "未使用", "D": "已核销", "E": "已过期", "V": "已作废" },
  "sourceTypes": { "USER": "指定客户", "GROUP": "客群" }
}
```

#### CPN-03 `POST /api/promo/coupons` 创建优惠券并发放

- 权限：主管级及以上（否则 `403`「只有主管级及以上可以创建并发放优惠券」）。
- 入参：`CouponCreateRequest`（§20.3）。
- 出参：`CouponCreateResultVO`（§20.2）。
- 说明：一个事务内「建券规则 + 逐张发券」，失败整批回滚；成功提示语为「创建成功，已发放 N 张优惠券」（`N = issuedCount`）。
- 校验与错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以创建并发放优惠券 | 无写权限角色调用 |
| 1003 | 券类型只能是满减券（FULL_REDUCTION）或折扣券（DISCOUNT） | `type` 非法 |
| 1003 | 有效期类型只能是固定时间（FIXED）或发放后 N 天有效（DAYS） | `validityType` 非法 |
| 1003 | 发放对象方式只能是 指定客户（USER）或 客群（GROUP） | `targetType` 非法 |
| 1003 | 满减券请填写大于 0 的满减金额 | 满减券未填 / 填 0 `reduceAmount` |
| 1003 | 满减金额必须小于使用门槛金额 | 门槛 > 0 且 `reduceAmount >= thresholdAmount` |
| 1003 | 折扣券请填写折扣率（如 9.5 折传 0.95） | 折扣券未填 `discountRate` |
| 1003 | 折扣率必须在 0~1 之间（如 9.5 折传 0.95） | `discountRate` 不在 (0, 1) |
| 1003 | 折扣券请填写大于 0 的最高优惠金额 | 折扣券未填 / 填 0 `maxDiscount` |
| 1003 | 固定有效期请填写开始时间与结束时间 | `FIXED` 缺少 `validStart` / `validEnd` |
| 1003 | 有效期结束时间必须晚于开始时间 | `validEnd <= validStart` |
| 1003 | 有效期结束时间必须晚于当前时间 | `validEnd <= 当前时间` |
| 1003 | 发放后有效天数必须在 1~3650 之间 | `DAYS` 的 `validDays` 越界 |
| 1003 | 每人发放张数必须在 1~99 之间 | `perUserCount` 越界 |
| 1003 | 请选择要发放的客户 | `USER` 但 `customerIds` 为空 |
| 1003 | 所选客户中有不存在或已停止维护的客户，请刷新后重试 | 客户不存在或 `status != 1` |
| 1003 | 客群不存在或已下线 | `groupCode` 非法 |
| 1003 | 该客群当前没有可发放的客户 | 客群命中 0 人 |
| 1003 | 单次发放数量不能超过 500 张（本次 N 张），请缩小发放范围或减少每人张数 | 客户数 × 每人张数 > 500 |

#### CPN-04 `GET /api/promo/coupons/page` 分页查询优惠券

- 权限：登录用户。
- 入参：`CouponIssueQuery`（§20.4），query string 绑定。
- 出参：`PageResult<CouponIssueVO>`。
- 说明：按发放时间倒序、再按 id 倒序；**列表脱敏**：`customerPhone` 不下发（恒为 `null`），只给 `customerPhoneMasked`；`keyword` 仍可按完整电话搜索，出参脱敏。`status` 用展示状态筛选：`U` = 未使用且未过期、`E` = 未使用且已过期、`D` = 已核销、`V` = 已作废；非法值查不到数据。

#### CPN-05 `GET /api/promo/coupons/summary` 优惠券统计

- 权限：登录用户。
- 入参：无。
- 出参：`CouponIssueSummaryVO`（§20.2）。
- 说明：统计全部未删除券，不随列表筛选条件变化；未使用与已过期按 `status = 'U'` + `valid_end` 与当前时间拆分，与列表筛选同口径。

#### CPN-06 `GET /api/promo/coupons/{id}` 优惠券详情

- 权限：登录用户。
- 入参：路径 `id`。
- 出参：`CouponIssueVO`（§20.1）。
- 说明：返回完整 `customerPhone` 与全部发放 / 核销 / 作废信息；`id` 不存在或已删除返回 `1001`「优惠券不存在或已删除」。

#### CPN-07 `PUT /api/promo/coupons/{id}/redeem` 核销优惠券

- 权限：销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上（否则 `403`「只有销售岗或主管级及以上可以核销优惠券」）。
- 入参：路径 `id` + `CouponRedeemRequest`（§20.5）。
- 出参：`CouponRedeemResultVO`（§20.2）；成功提示语为「核销成功，本次优惠 ¥X.XX」。
- 说明：按快照规则计优惠金额并落库（`status → D`，写 `used_time / used_by / used_order_no / used_order_amount / used_discount_amount / used_remark`）；更新带 `status = 'U'` 条件防并发重复核销。
- 错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有销售岗或主管级及以上可以核销优惠券 | 无核销权限角色调用 |
| 1001 | 优惠券不存在或已删除 | `id` 无效 |
| 1000 | 优惠券已核销，不能重复核销 | `status = D` |
| 1000 | 优惠券已作废，不能核销 | `status = V` |
| 1000 | 优惠券尚未到生效时间，不能核销 | 当前时间 < `valid_start` |
| 1000 | 优惠券已过期，不能核销 | 当前时间 > `valid_end` |
| 1000 | 订单金额未达到使用门槛（满X元可用），不能核销 | `orderAmount < threshold_amount`（X 为门槛，去掉多余的 0，如「满100元可用」） |
| 1000 | 优惠券状态已变化（可能已被核销或作废），请刷新后重试 | 并发 / 重复提交时条件更新影响 0 行 |

#### CPN-08 `PUT /api/promo/coupons/{id}/void` 作废优惠券

- 权限：主管级及以上（否则 `403`「只有主管级及以上可以作废优惠券」）。
- 入参：路径 `id` + `CouponVoidRequest`（§20.5，请求体可省略）。
- 出参：无；成功提示语为「优惠券已作废」。
- 说明：仅未使用且未过期的券可作废（`status → V`，写 `void_time / void_by / void_reason`）；作废为终态、不可恢复；更新带 `status = 'U'` 条件防并发。
- 错误码：

| code | message | 场景 |
|---|---|---|
| 403 | 只有主管级及以上可以作废优惠券 | 无作废权限角色调用 |
| 1001 | 优惠券不存在或已删除 | `id` 无效 |
| 1000 | 优惠券已核销，不能作废 | `status = D` |
| 1000 | 优惠券已作废，无需重复操作 | `status = V` |
| 1000 | 优惠券已过期，不能作废 | 当前时间 > `valid_end` |
| 1000 | 优惠券状态已变化（可能已被核销或作废），请刷新后重试 | 并发 / 重复提交时条件更新影响 0 行 |

---

## 21. 变更记录

| 版本 | 日期 | 变更类型 | 涉及接口 | 内容 |
|---|---|---|---|---|
| v1.0 | 2026-11-01 | 初始 | 全部 | 建立契约文档，共 22 个接口：系统 3、认证 3、员工 7、物流 9 |
| v1.1 | 2026-11-03 | 新增 | PRO-01~PRO-07 | 新增「商品（手办）」模块：分页查询/详情/新增/编辑/删除/启停 + 图片上传，落库 `figure_product` 表；接口总数 22 → 29 |
| v1.2 | 2026-11-05 | 新增 | WH-01~WH-06 | 新增「仓库（库存）」模块：库存管理 → 仓库设置 → 库位管理 页面由前端写死改为接口驱动，落库 `warehouse` 表（代码/名称/地址/退货类型/状态）；接口总数 29 → 35 |
| v1.3 | 2026-11-05 | 新增 | ACG-01~ACG-12 | 新增「ACG 作品目录」模块：作品档案维护、热度快照录入与趋势、选品分析（KPI / 潜力排行 / 四象限 / 类型分布 / 文字结论）、供其他业务表使用的下拉选项、封面上传；落库 `acg_work` + `acg_heat_log`；接口总数 35 → 47 |
| v1.4 | 2026-11-06 | 新增 | MSG-01~MSG-09 | 新增「个人消息」：右上角用户菜单 → 个人消息，落库 `sys_message` 表；支持分页查询、未读统计、类型字典、详情自动已读、标记已读、全部已读、处理、删除与手工发送；消息按接收人隔离，`MessageService.push` 作为其他模块推送消息的统一入口；接口总数 47 → 56 |
| v1.5 | 2026-11-06 | 新增 | SHELF-01~SHELF-06 | 库存管理 → 仓库设置 → 货架管理 由前端写死改为接口驱动，落库 `shelf` 表（编号/所属仓库/库位信息/状态/状态描述）；货架编号在同一仓库内唯一；仓库下还有货架时禁止删除仓库；接口总数 56 → 62 |
| v1.6 | 2026-11-07 | 变更 | USER-03~07 / §1.6 / §13.1 | 角色由 3 个扩展为 12 个：新增总经理、财务/销售/物流/人事主管与专员，角色分「管理级 3 / 主管级 2 / 执行级 1」三层，权限判断改为按层级；员工录入时角色必填（DB 去默认值 + 枚举校验）；`UserVO` 新增 `roleGroup` / `roleLevel`，字典接口 roles 新增 `group` / `level`；接口总数不变（62） |
| v1.7 | 2026-11-07 | 新增 | AREA-01~AREA-06 / SHELF-01、03 / WH-05 | 库存管理 → 仓库设置 → 区域配置 由前端写死改为接口驱动，落库 `area` 表（编号/名称/所属仓库/位置/容量/状态），`AreaVO` 额外返回 `shelfCount`（已放货架数）；`shelf` 新增可空 `area_id`，货架可挂区域且必须与仓库一致，`ShelfVO` 新增 `areaId`/`areaName`、`ShelfQuery`/`ShelfSaveRequest` 新增 `areaId`；仓库/区域删除增加下层占用保护；接口总数 62 → 68 |
| v1.8 | 2026-11-07 | 新增 | TODO-01~TODO-08 / §1.6 / §12 / §13.12~13.13 | 新增「工作台」（`/home`）：今日工作计划 + 待办事项，落库 `work_todo` 表（标题/说明/计划日期/优先级/状态/完成时间），按 plan_date 统计今日总数/完成/未完成/逾期与完成率；待办按登录用户隔离，勾选完成走独立 status 接口；首页按角色分流：`/dashboard` 数据概览只作为总经理、销售主管的首页，其他角色进工作台，越权直连被守卫送回；接口总数 68 → 76 |
| v1.9 | 2026-11-07 | 变更（移除字段） | SYS-03 / AUTH-01~02 / USER-01~04 / §3.1 / §13.2 | 移除「涉密等级」：`UserVO` 去掉 `securityLevel` / `securityLevelLabel`，`UserQuery` / `UserSaveRequest` 去掉 `securityLevel`（含必填校验），字典接口不再返回 `securityLevels`，JWT 不再携带 `level` claim，实体与 `sys_user` 表删除 `security_level` 列及索引；前端员工列表/维护、右上角、个人信息同步移除；接口总数不变（76） |
| v2.0 | 2026-11-07 | 新增 | INB-01~INB-09 / §9.4 / §13.14~13.15 | 库存管理 → 入库记录 由占位页改为接口驱动：新增入库单主表 `inbound_order`（单号/类型/仓库/区域/货架/供应商/状态/数量金额合计/入库时间/经办人）与明细表 `inbound_item`（手办/数量/单价/小计，含名称与货号快照）；支持分页筛选（单号/供应商/经办人/手办名称模糊 + 仓库/类型/状态/日期区间）、详情含明细、顶部统计卡（待入库数、本月单数/件数/金额）、单号自动生成、明细整体替换、确认入库与作废流转；合计一律后端重算；接口总数 76 → 85 |
| v2.1 | 2026-11-08 | 新增 | MFG-01~MFG-10 / §3.9 / §10.6~10.8 | 目录维护 → 厂商目录维护 由占位页改为接口驱动：新增 `manufacturer` 表（公司名称/厂牌 Logo/创立时间/国家地区/备注/状态），支持分页筛选（名称或国家地区模糊 + 国家地区/状态/排序）、详情、新增、编辑、删除、启用/停用、统计卡（总数/启用/停用/覆盖国家地区数）、国家地区筛选项、供其他业务表使用的下拉选项、Logo 上传；同名校验在未删除记录内；接口总数 85 → 95 |
| v2.2 | 2026-11-08 | 变更 | PRO-01~PRO-04 / MFG-09 / §3.6 | 商品列表「品牌」接入厂商目录：`figure_product` 新增 `manufacturer_id`（厂商 ID，品牌来源），`brand` 改为保存时写入的厂商名称快照；PRO-01 新增 `manufacturerId` 精确过滤（`brand` 保留模糊匹配以兼容老数据）；PRO-03/04 支持 `manufacturerId`，传了则以厂商目录名称为准、厂商不存在返回 `1001`；§3.6 出参新增 `manufacturerId` / `manufacturerLogo`，`brand` 改为解析厂商当前名称；MFG-09 新增 `includeDisabled` 参数（录入表单只取启用厂商，列表筛选取全部）；接口总数仍为 95（仅参数与字段扩展） |
| v2.3 | 2026-11-08 | 新增 | STK-01~STK-03 / §9.5 / INB-08 / INB-09 | 库存管理 → 手办列表 由占位页改为接口驱动：新增 `stock` 表（手办 + 仓库/区域/货架 + 在库件数 + 成本总额 + 最近入库时间），一行 = 某款手办在某个库位的库存；确认入库（INB-08）按明细累加、已入库单作废（INB-09）按明细单价冲销回退，扣到 0 件自动删行；提供按手办聚合的分页（名称/货号/品牌关键字、按仓库过滤、按件数/金额/入库时间/名称排序）、库存统计卡、库位明细；商品下架后仍用入库快照展示并标「已下架」；库存不提供手工增删改接口；接口总数 95 → 98 |
| v2.4 | 2026-11-09 | 移除 | AREA-01~AREA-06 / §9.3 / §9.2 / INB-01~INB-09 / STK-01~STK-03 | 下线「库存管理 → 仓库设置 → 区域配置」整块功能：删除 `area` 表定义与 `AreaController/Service/Mapper/AreaVO/AreaQuery/AreaSaveRequest/AreaConverter`、`AreaDataInitializer` 及前端 `AreaConfig.vue`、`api/area.ts`、路由与菜单项；货架、入库单、库存三处去掉 `area_id` 依赖（`ShelfVO`/`ShelfQuery`/`ShelfSaveRequest`、`InboundOrderVO`/`InboundSaveRequest`、`StockLocationVO` 均不再有 `areaId`/`areaName`），层级简化为 `仓库 → 货架 → 库位`；仓库删除保护只校货架；接口总数 98 → 92（老库的 `area` 表与 `area_id` 列保留未删，代码已不读写） |
| v2.5 | 2026-11-09 | 新增 | ATT-01~ATT-07 / LV-01~LV-09 / OT-01~OT-09 / §6 / §13.16~13.19 | 「员工权限管理」下新增三块功能：①**员工考勤记录**（`attendance_record`）记录上班/下班打卡时间，固定 9:00–18:00 判定迟到早退，销售岗（`SALES_MANAGER`/`SALES_STAFF`）只打上班卡、下班时间落 `NULL` 且下班状态记「免打卡」，打卡方式为手工录入（不做实时打卡按钮）；②**员工请假申请**（`leave_apply`）与③**员工加班申请**（`overtime_apply`），状态 P 待审批 → A 已通过 / R 已驳回，本人可撤销为 C，审批仅主管级及以上且**不可自审**（并发下带 status 条件保护），请假按跨天天数或同天 >240 分钟折 1 天、加班按小时保留 1 位小数并允许跨天；三块均提供分页/详情/顶部统计卡/字典接口，数据范围「执行级只看自己，主管与人事看全部」；新增 `AttendanceRule`、`ApplyStatus`、`ApproveRequest` 与 `UserRole.isSales/isHr`；种子数据开关 `app.init-attendance/leave/overtime`；接口总数 92 → 117 |
| v2.6 | 2026-11-10 | 变更 + 新增 | INB-01~INB-09 / STK-04 / TR-01~TR-06 / §2 / §9 / §13.14~13.15 / §13.20~13.22 | ①**「入库记录」升级为「出入库记录」**：`inbound_order` 新增 `direction`（IN/OUT，char(3)）与 `transfer_id`，一张单表承载两个方向，路径仍为 `/api/inbound`；出库**一步生效**（保存即扣 `C` 已出库并扣库存，无草稿态，故不开放编辑 / 删除），出库类型 `S` 销售 / `D` 报损 / `U` 领用 / `A` 盘点盘亏，成本按源库位加权均价结转并在作废时按单据金额加回；单号按方向分前缀 `RK` / `CK`；统计卡扩为「待入库 / 本月入库件数 / 本月出库件数 / 本月出库成本」；②新增**「转储」**页面（库存管理 → 转储），落库 `transfer_order` + `transfer_item`，把某个库位的货搬到另一个库位（如上海库破损 → 上海退货库、上海库 → 外地仓），一步生效、源减目标增、作废双向回滚，并自动往出入库台账写 `ZZ…-OUT` / `ZZ…-IN` 两条只读记录；③新增 STK-04 `GET /api/stock/rows`「某库位的库存行」，供出库 / 转储表单先选库位再从实际有货的清单里挑，商品档案已下架但库存还在的款式也能正常出库清仓；④新增 `StockDirection` / `OutboundType` / `TransferStatus` 常量，`InboundStatus.labelOf` 增加带方向的重载；接口总数 117 → 124 |
| v2.7 | 2026-11-10 | 变更（权限收紧） | LV-01~LV-09 / §2 / —— | 请假列表做**个人数据隔离**：可见范围由「执行级只看自己，主管级及以上 + 人事岗看全部」收紧为「**只有管理级（`ADMIN` / `GM`）看全部，其余角色一律只看自己**」，各级主管与人事岗不再能看他人申请；过滤在 SQL 层完成，列表 / 详情 / 统计三处共用同一判断（`LeaveService#canViewAll` 改为 `UserRole.isAdmin`），统计卡口径随之与列表一致、非管理级隐藏「涉及员工」；连带影响：`LV-08` 审批由「主管级及以上」收紧为「管理级」（看不到单就无法审批，权限口径必须一致），`LV-05` 代提、`LV-06` / `LV-09` 改删他人单据同样收归管理级，`LeaveVO.canApprove / canEdit / canDelete` 同步按管理级计算；`LV-01` 的 `userId` 参数改为仅管理级生效；前端 `LeaveApply.vue` 权限判断由 `canManageBusiness || HR_*` 改为 `isAdminRole`，非管理级申请人下拉只保留本人、筛选栏增加「仅显示我提交的申请」提示；接口总数不变（124） |
| v2.8 | 2026-11-12 | 新增 + 变更 | SUP-01~SUP-09 / §1.6 / §1.7 / §3.10 / §9.3 / INB-05~INB-06 / §10 / §13.23~13.24 | ①**目录维护 → 供应商目录维护** 由占位页改为接口驱动：新增 `supplier` 表（名称/渠道类型/电商平台/店铺名/购买地点/责任人/联系人/电话/省市区/详细地址/纳税人识别号/备注/状态），渠道分四类 **`C` 企业合作 / `I` 个人商户 / `P` 电商平台 / `S` 线下门店**；`P` 必须选平台且店铺名或购买地点至少一个，`S` 必须填购买地点（都能回答「这批货在哪买的」）；责任人记 `buyer_id` + `buyer_name` 快照，**执行级也能录但只能把自己设为责任人**，编辑删除限本人或主管级，启停限主管级（影响全员的入库下拉）；提供分页筛选（关键字/类型/平台/状态/责任人/排序）、统计卡（总数·启用·四类渠道各多少）、详情、新增、编辑、删除、启停、字典、供入库单使用的下拉；②**敏感字段后端脱敏**（新增 §1.7）：`name` 留前 2 字、`contactName` 保姓、`contactPhone` 保前 3 后 4、`address` 与 `taxNo` 整段 `****`、`fullAddress` 只到区县，可见范围为「主管级及以上 + 该记录责任人本人」，其余人 `masked=true`；列表 / 详情 / 下拉**三个出口共用同一个 Converter**，且非主管级的 `keyword` **不匹配**联系人 / 电话（防逐位试探的侧信道）；`canEdit`/`canDelete` 与「能否看明文」同口径；③**入库单打通供应商目录**：`inbound_order` 新增 `supplier_id`，`supplier` 改为名称快照；INB-05/INB-06 支持 `supplierId`，传了以目录名称为准（前端传的名称被忽略、目录不存在返回 `1001`），不传仍兼容自由文本（漫展现场 / 逛街顺手买这类不入目录的来源）；`InboundOrderVO` 新增 `supplierId`；④新增 `SupplierType` / `SupplyPlatform` 常量与 `SupplierDataInitializer`（`@Order(60)`，8 条种子覆盖四类渠道）；接口总数 124 → 133 |
| v2.9 | 2026-11-13 | 破坏性 + 新增 | LOG-03~LOG-07（下线）/ LPC-01~LPC-07 / §1.6 / §2 / §3.3 / §3.11~3.12 / §7 / §13.25~13.26 / §13.18 | **物流价格由「直接改」改为「审批后才生效」**：①**下线 5 个直改接口** `LOG-03` 新增 / `LOG-04` 编辑 / `LOG-05` 删除 / `LOG-06` 启停 / `LOG-07` 批量保存，前端 `createPriceApi`/`updatePriceApi`/`deletePriceApi`/`updatePriceStatusApi`/`batchSavePricesApi` 与 `LogisticsPriceSaveRequest`/`BatchPriceRequest` 一并移除 —— 只要还留着直接改价的口子，审批就是摆设；②新增**变更单** `logistics_price_change` + `logistics_price_change_item` 两张表，五个写动作统一走 `LPC-05`，差别只在 `changeType`（`S`新增/`U`修改/`D`删除/`T`启停/`B`批量）与明细 `action`（`CREATE`/`UPDATE`/`DELETE`/`STATUS`），明细同时存**改前 / 改后**两套值（`before_*`）供驳回还原与审批对照；③**审批流向按申请人层级**：物流专员 → 物流主管审（`requiredLevel=2`）、物流主管 → 管理级审（`3`）、管理级 → **另一名**管理级审（`3`），`requiredLevel` 落在单头上而非审批时按当前角色重算，**一律不可自审**；④**提交即下线**：`submit` 后涉及到的旧价 `status` 立刻置 `0`，`LOG-08` 报价当场报不出这一档，通过才写新价、驳回或撤销按 `before_status` 还原；⑤同一条价格**同时只能有一张待审单**、`CREATE` 也不能撞待审单里的同路线，避免两张单先后通过互相覆盖；⑥提交前预检「有没有够层级的审批人」，没有就报错，不会出现「旧价已下线但单子永远卡在待审批」；⑦`LogisticsPriceVO` 新增 `pendingChangeNo` / `pendingChangeId`，列表能标出「变更待审」；⑧**权限收紧**：价格维护页与变更单接口只对 `LOGISTICS_STAFF`/`LOGISTICS_MANAGER`/`ADMIN`/`GM` 四个角色编码开放（按角色不按层级 —— 物流专员是 level 1 但正是发起人；其他部门 level 2 主管不该看物流价目表），菜单 `roles` + 路由 `meta.roles` + 守卫三层拦截，`LOG-01`/`LOG-08`/`LOG-09` 查询侧仍对全部登录用户开放；⑨单号 `LPC + yyyyMMdd + 4 位`，变更单是审计流水、不提供删除接口；接口总数 133 → 135（下线 5、新增 7）
| v2.10 | 2026-11-15 | 新增 | PRO-03 / PRO-04 / §3.6 | 商品新增「**作品来自**」：`figure_product` 增 `work_id bigint`（+ `idx_work_id`），`FigureProductSaveRequest` / `FigureProductVO` 增 `workId`，出参另带 `workName` / `workTypeText`。取值来自「作品目录及维护」（`ACG-10` 的 `/api/acg/options`），**作品名不落快照**、统一按 `work_id` 回查，作品改名后商品自动跟随；字段可空，`workId` 查不到时返回 `1001 所选作品不存在或已被删除`；编辑传 `null` 才能真正清空（实体字段 `FieldStrategy.ALWAYS`）；接口总数不变（135） |
| v2.11 | 2026-11-16 | 新增 | LOD-01~LOD-08 / §7.2 / §13.27 | 物流管理新增「**物流单列表**」板块：落库 `logistics_order`（单号/供应商/运单号/状态/收发地址/件数重量/发货到达时间/经办人）与 `logistics_order_item`（手办 + 件数，名称/货号/带盒重量为下单快照）两张表；**只记录运输事实、不动库存** —— 一张出库单可拆成多个包裹、一个包裹也可合并多张出库单的货，与出入库单是多对多关系，故独立建表；状态机 `C 已创建 → T 运输中 → A 已到达`，`C`/`T` 可取消成 `X`，**单向不可回退**，发货写 `shipTime`、到达写 `arriveTime`，流转备注以 `[时间 操作人] 动作：备注` 追加留痕；件数与重量一律后端按明细重算（重量 = Σ 件数 × 商品带盒重量），明细快照不随商品改名变动；单号 `LO + yyyyMMdd + 4 位`，手填校验未删除记录内唯一；编辑 / 删除仅 `C` 可做，已发货只能取消；**权限**：查询（`LOD-01`~`LOD-04`）对所有登录用户开放（客服、销售都要查件），写操作只给 `LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM` 四个角色编码（按角色不按层级 —— 物流专员是执行级但录单发货正是其职责）；`keyword` 额外匹配明细商品名；出参带 `canEdit` / `canCancel` / `canDelete` / `nextStatus` 供前端控制按钮；新增 `LogisticsOrderDataInitializer` 首启写 4 条演示单（开关 `app.init-logistics-order.enabled`）；接口总数 135 → 143 |

| v2.12 | 2026-11-16 | 新增 | UPC-01~UPC-06 / USER-01、02、04 / §3.1、§3.1.1 / §13.28 | 员工维护新增**隐私信息**与**变更单审批流**：`sys_user` 增 `gender` / `birthDate` / `id_card` / `native_place` / `household_address`（均可空，隐私字段实体为 `FieldStrategy.ALWAYS`，可清空）；落库 `sys_user_change`（单头 + 前后字段 JSON 快照 + P/A/R/C + 申请/审批人 + 事由）。**可见性**：仅管理级 + 人事岗下发隐私栏，其他角色字段为 null；身份证号管理级**明文**、人事主管/专员**掩码**（前 6 后 4），性别 / 出生日期 / 户籍地址一律明文、不掩码。**写权限**：管理级与人事主管可直接编辑（`USER-04`），人事专员直改返回 403，必须走 `UPC-04` 提交 → 人事主管 `UPC-05` 审批；**提交时员工档案不变，审批通过才整份写回**，驳回 / 撤销不留改动。同一员工只允许一张待审单；审批时比对 `beforeData` 防止覆盖并发修改。看不到原号的人事岗用 `idCardNew` 填新号码，回传的掩码串绝不会入库（管理级 `idCard` 仍是明文入口），专员可申请修改**整个编辑表单**（含姓名 / 角色 / 状态）。变更单详情的身份证号按权限掩码。接口总数 143 → 149 |
| v2.13 | 2026-11-18 | 变更 | LV-01、02、08；OT-01、02、05、06、08、09；§1.6 | **请假 / 加班审批链改为按申请人层级流转**：专员提交 → 本部门主管审批（通过即完成），主管提交 → 总经理审批，总经理提交 → 管理员审批；管理员是超级审批人，可审批任意部门、任意层级的单；任何角色不能审批自己提交的单。**数据范围同步调整**：管理级与人事岗看全部，各级主管看「自己 + 本部门下属」（按单据 `role` 快照匹配），其他角色只看自己 —— 此前请假只有管理级能看全部、主管无法审批，加班则任何主管都能跨部门审批，两条线口径不一致。系统暂无部门字段，「本部门」由角色映射推导（`SALES_STAFF → SALES_MANAGER`、`FINANCE_STAFF → FINANCE_MANAGER`、`LOGISTICS_STAFF → LOGISTICS_MANAGER`、`HR_STAFF → HR_MANAGER`、`STAFF → MANAGER`），同部门多名主管时任意一名可审批。管理员提交时若系统内没有其他管理级，单据自动通过，避免无人可审。列表 / 详情 / 统计共用同一套范围判断。不新增接口，接口总数仍 149 | 

| v2.14 | 2026-11-18 | 变更（权限收紧） | OT-05、OT-06、OT-09；§1.6 / §2 | **加班单改为只能本人提交**：`OT-05` 不再接受代提，`OvertimeSaveRequest.userId` 传他人 ID 直接 `403`「加班申请只能由本人提交，不能代他人申请」，留空或不传时申请人落当前登录人；`OT-06` 编辑、`OT-09` 删除同步收紧为**仅本人**（此前管理级 / 人事可改删他人单据），主管对下属的单只保留审批权；`OvertimeVO.canEdit` / `canDelete` 由「待审批 + 本人或管理级」改为「待审批 + 本人」，`canApprove` 不变。前端 `OvertimeApply.vue` 申请人由下拉选择改为只读显示本人，去掉员工列表请求与「代提」提示，`userId` 校验规则移除。请假单（`LV-05` / `LV-06` / `LV-09`）仍保留管理级代提，不受影响。不新增接口，接口总数仍 149 |

| v2.15 | 2026-11-21 | 变更 | INB-01~INB-06 / STK-04 / §9 / §9.3 | **出入库单支持一单多货架**：`inbound_item` 新增 `shelf_id`（+ `idx_shelf_id`），货架从「整单一个」下沉到「明细行各一个」。起因是库存唯一键为 `(product_id, warehouse_id, shelf_id)`，同一款手办常散在多层货架上，而一张单只能挂一个货架，导致「2 件在 01-4、6 件在 01-3」的货根本无法出库。①明细判重键由 `productId` 改为 `productId + shelfId`：**同一货架**上的同一款手办只能一行，**同款不同货架**是合法两行；②`InboundItemRequest` / `InboundItemVO` 增 `shelfId` / `shelfCode`；`InboundOrderVO.shelfId` 改为「整单同货架才有值、多货架为 `null`」，新增 `shelfCount`（涉及几个货架），`shelfCode` 在多货架时返回「`01-3 等 2 个货架`」；③`inbound_order.shelf_id` 退化为快照字段（整单同货架写值、多货架写 `NULL`），入库确认 / 作废、出库扣减 / 回退、转储台账全部改为逐行按 `productId + warehouseId + 行 shelfId` 定位库存，出库不足的报错也带上具体货架（「在货架 01-4 只有 2 件」）；④出库表单顺序改为「选仓库 → 选手办（按仓库聚合成『N 个货架 · 共 M 件』）→ 选这款手办实际有货的货架」，消除同一款手办在货架下拉里重复成「2 件」「6 件」两条的问题；入库表单同样在明细行内选货架，可一次把货分摊到多层；⑤`STK-04` 明确「不传 `shelfId` = 返回该仓库全部货架的库存行」（原文档写「未指定货架那一层」，与实现不符）。不新增接口，接口总数仍 149 |
| v2.16 | 2026-11-28 | 变更 | PRO-01 / PRO-03 / PRO-04 / §3.6 | **SKU 收敛为系统唯一标识 + 新增条形码**：①`code` 语义从「可选货号」改为「SKU 唯一编码」—— 新增商品留空时由后端 `SkuCodeGenerator` 生成 `FP` + 6 位流水（`FP000001` 起），取号 SQL 用原生 `MAX(CAST(SUBSTRING(code,3) AS UNSIGNED))` **把逻辑删除的记录也计入**（`uk_code` 是物理唯一索引，跳过已删记录会取到重复号）；编辑时留空**沿用库中原值**，避免唯一标识被清空；手填仍受 `uk_code` 约束，重复报 `1002 SKU 已存在`（原「货号已存在」文案同步改）。②`figure_product` 新增 `barcode varchar(50)` + `idx_barcode`，可空、**不设唯一**（同品类的不同商品可共用同一个码）；`FigureProductSaveRequest` / `FigureProductVO` / `FigureProductQuery` 同步增字段，`PRO-01` 支持按 `barcode` 模糊查询（便于扫码枪直接检索），编辑传空可清空（实体 `FieldStrategy.ALWAYS`）。③历史 `code IS NULL` 的商品由新增的 `ProductSkuBackfillRunner` 在启动时补齐，幂等，且不受 `app.init-product.enabled` 开关影响。不新增接口，接口总数仍 149 |
| v2.17 | 2026-11-29 | 变更（配置） | §1.1 | **CORS 白名单由精确源改为通配模式，放行局域网访问**：`CorsConfig` 从 `allowedOrigins` 改为 `allowedOriginPatterns`，配置项 `app.cors.allowed-origins` 更名 `app.cors.allowed-origin-patterns`（可用环境变量 `APP_CORS_ALLOWED_ORIGIN_PATTERNS` 覆盖）。起因：浏览器对**同源 POST 也会带 `Origin` 头**，Vite 的 `/api` 代理会原样转给 8080，用电脑 IP（`http://192.168.x.x:5173`）打开前端时 Origin 就是该 IP，精确白名单让 Spring 直接返回 HTTP 403 `Invalid CORS request`，表现为「页面能打开，但登录请求一直 403」。现在默认放行 `localhost` / `127.0.0.1` / `192.168.*` / `10.*` / `172.*` 的**任意端口**（5173 被占用时 Vite 会顺延到 5174/5175，端口写死同样会 403）；生产用环境变量收窄为正式域名。接口、入参、出参均无变化，总数仍 149 |
| v2.18 | 2026-12-01 | 新增 | ORD-01~ORD-08 / §2 / §14 | **新增「销售订单（全渠道）」模块**：订单管理 → 所有订单 由占位页改为可用功能，落库 `sales_order` + `sales_order_item`（新表，`db/schema.sql` 已含建表段与增量说明）。①渠道覆盖拼多多 / 抖音直播 / 微信小程序 / 淘宝天猫 / 京东 / 小红书 / 微信私域 / 线下门店 / 其他，存编码不存中文名（`SalesChannel`）；②订单主表存单号、渠道、状态、客户、收货地址、下单时间、件数、商品金额、运费、优惠、实付、发货/完成时间、经办人、备注；明细存「商品快照 + 单价 + 件数 + 小计」，`product_id` 可空（渠道独有款未建档可只填名称）；③金额一律后端重算：`itemAmount = Σ(单价×件数)`，`payAmount = 商品 + 运费 − 优惠`（不足 0 收口为 0），前端只显示；④状态机 `P 待发货 → S 已发货 → D 已完成`，`P/S` 可取消成 `X`，单向不可回退，仅「待发货」可编辑明细、「待发货」与「已取消」可删除；⑤权限：查询对所有登录用户开放，写操作限销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上；⑥单号留空生成 `SO + yyyyMMdd + 4 位`，手填要求同渠道内唯一（不设库唯一索引，避免不同渠道原始单号撞车）；⑦新增 `app.init-sales-order` 演示数据开关（订单表为空时写 6 条，覆盖 6 个渠道与 4 种状态）。接口总数 149 → 157 |
| v2.19 | 2026-12-10 | 新增 | ORD-09 / CUS-01~CUS-08 / §2 / §10.12~§10.15 / §14 | **新增「大客户目录维护」模块**，目录维护 → 大客户目录维护 由占位页改为可用功能，落库新表 `key_customer`，并给 `sales_order` 增加可空列 `customer_id`（`db/schema.sql` 已含建表段与 v2.19 增量说明）。①档案字段：姓名（未删除内唯一）、手机号（未删除内不可与他人重复）、生日（含年份）、省市区、常用地址、备注、维护状态；②生日由后端算好三个值下发：`birthdayText`（MM-dd，不露年份）、`age`（年龄）、`daysToBirthday`（0 = 今天），`birthdaySoon` 标记 7 天内，列表据此标红备礼；`sortBy=birthdayAsc` 排的是「谁的生日先到」而非月份，跨年正确；③**不做删除**：客户成过交即与订单绑定，删档案会让购买记录断链，用 `status=0 停止维护` 代替 —— 档案与历史单保留，仅退出生日提醒与录单下拉；④成交汇总（笔数 / 累计实付 / 最近成交）由一条 GROUP BY 按页批量取回，口径剔除已取消与已删除订单；⑤新增 ORD-09 `GET /api/orders/purchase-history/{customerId}`，一次返回汇总 + 订单 + 每单明细（上限 200 笔），汇总不含已取消但列表保留并标注；⑥录单弹窗新增「关联大客户」下拉（远程搜索维护中客户，选中回填姓名电话），`customerName` / `customerPhone` 未填时由档案补齐；⑦权限：查询对所有登录用户开放（客户资料是全公司共用的经营信息，未做字段脱敏），新增 / 编辑限销售岗或主管级及以上，停止维护限主管级及以上；⑧新增 `app.init-key-customer` 演示开关（表空时写 7 条客户，含 1 条停止维护、1 条未填生日，并按手机号回填历史订单的 `customer_id`，只补空值、不改订单姓名快照）。接口总数 157 → 166 |
| v2.20 | 2026-12-10 | 变更 | ORD-01~ORD-06 / §14.1 / §14.2 | **销售订单收货地址改为「省市区三级联动 + 门牌号」**（订单管理 → 所有订单 → 新增订单）。①`sales_order` 新增 `province` / `city` / `district` / `address_detail` 四列，`receiver_address` 由 `varchar(255)` 放宽到 `varchar(500)`（`db/schema.sql` 已改建表段并补 v2.20 增量说明，**老库需执行一次 ALTER**）；②三段单独存是为了按省统计运费、对接物流面单、改地址回填联动框，不必再解析字符串；③完整地址仍由**后端**拼（单空格分隔，跳过 `市辖区` / `县` / `省直辖县级行政区划` 这类占位市级节点），`receiverAddress` 继续作为列表 / 详情 / 面单 / 导出的唯一读口；④入参兼容两路：传三段 + 门牌号则重拼，三段都不传则 `addressDetail` / `receiverAddress` 原样保存（老前端与接口直传不受影响）；有市无省、有区无市返回 `1003`，拼接超 500 字返回 `1003` 不静默截断；⑤出参 `SalesOrderVO` 增加三段 + 门牌号，前端编辑老订单时从 `receiverAddress` 反解，拆不出来则整串放门牌号（不丢字）；⑥区划数据放前端静态资源 `front/public/area/pca-code.json`（34 省级 / 369 市级 / 3450 区县，含港澳台），换区划只换 JSON 不改代码；接口数量不变（166） |
| v2.21 | 2026-12-16 | 变更 | ORD-01~ORD-06 / §14.1 / §14.2 | **订单新增「发货地址」（发货仓库）**（订单管理 → 所有订单 → 新增 / 编辑订单）。①`sales_order` 新增可空列 `warehouse_id` + 索引 `idx_warehouse_id`（`db/schema.sql` 已改建表段并补 v2.21 增量说明，**老库需执行一次 ALTER**；本地库已执行并把在库订单回填为上海库）；②发货地址不存文本，只存 `warehouse.id`：以后新增仓库在「仓库设置」里建好（使用中 + 正常仓）即可在下拉里直接选，不用改表改代码；③`warehouseId` 可不传：**新增**默认取首个「使用中 + 正常仓」（按 `sort_no` 升序，当前即上海库），**编辑**不传保持原值；退货仓（`is_return='Y'`）或不存在均返回 `1003`；④出参 `SalesOrderVO` 增加 `warehouseId` / `warehouseName` / `warehouseAddress`（列表 / 详情按页批量补齐仓库名称与地址，无 N+1）；⑤前端新增订单弹窗增加「发货地址」下拉（默认上海库并显示仓库地址），详情抽屉显示发货地址；同时把原收货地址预览文案从「发货地址」改为「收货地址预览」，避免与发货地址混淆；⑥弹窗「商品明细 → 关联商品」由远程搜索改为**本地下拉选择 + 输入筛选**（一次性拉启用商品，最多 500 条；输入名称或 SKU 都能筛，选中自动带出名称与 SKU）；接口数量不变（166） |
| v2.22 | 2026-12-19 | 新增 | REC-01~REC-08 / §2 / §13.30~13.31 / §15 | **新增「回收系统」（二手商品回收）**：在左侧菜单「订单管理」下方新增一级目录「回收系统」，含「二手商品回收」列表页（`/recycle/list`）与「新增回收单」独立建单页（`/recycle/create`，`?id=` 进入编辑）；落库 `recycle_order` 表（单表，23 列，`db/schema.sql` 已含建表段与 v2.22 增量说明）。①业务流程：客户同意把闲置手办卖回工作室 → 建单（`P 待收货`）→ 客户寄货到工作室 → 确认收货（`R 待验货`）→ 验货通过按最终收购价收购打款（`D 已收购`）或验货不通过退回（`J 已退回`）；待收货阶段客户反悔可取消（`X 已取消`），**仅已取消可删除**；二次上架 / 拍卖不在本系统内；②状态机 `RecycleStatus`：`P → R / X`、`R → D / J`，单向不可回退、原地不动也拒绝；`R → D` 必填 `payAmount` 并写 `purchasedTime` / `payTime`，`R → J` 必填 `rejectReason`，`P → R` 写 `receivedTime`；③成色枚举 `RecycleItemCondition`：`MISB 全新未拆 / OPENED 已拆未摆 / DISPLAYED 已摆无盒 / DAMAGED 有损缺件`，可空；④单号留空生成 `RC + yyyyMMdd + 4 位`（取号含已删除记录防重），手填校验未删除记录内唯一（重复 `1002`）；编辑忽略 `recycleNo`、仅 `P` 可编辑、传空清空可选项；⑤关联大客户 `customerId` 可空（散客也能收），传了必须存在（`1003`），电话未填时用档案补齐，姓名 / 电话为建单快照；⑥权限：查询对所有登录用户开放，写操作限销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上（越权 `403`），菜单「新增回收单」与 `/recycle/create` 路由守卫同口径；⑦出参 `RecycleOrderVO` 带 `canEdit / canReceive / canInspect / canCancel / canDelete`；列表页含统计卡（总数 / 待收货 / 待验货 / 已收购单数 / 累计打款金额）、状态 / 成色 / 关键字 / 建单日期筛选与三种排序；⑧新增 `RecycleOrderDataInitializer`（`@Order(75)`，表空时写 5 条演示单覆盖 5 种状态，开关 `app.init-recycle-order.enabled`）；接口总数 166 → 174 |
| v2.23 | 2026-12-20 | 新增 | PRE-01~PRE-08 / PPO-01~PPO-08 / §2 / §13.32~13.33 / §16 | **新增「储值卡充值」一级目录**：排在「回收系统」下方，含 4 个页面 —— 储值卡模板列表（`/prepaid/template/list`）、新增储值卡模板（`/prepaid/template/create`，`?id=` 进入编辑）、储值卡购买记录（`/prepaid/order/list`）、客户购买储值卡（`/prepaid/order/create`）；落库新表 `prepaid_card_template`（模板）与 `prepaid_card_order`（售卡订单，一张卡一条记录），`db/schema.sql` 已含建表段与 v2.23 增量说明（老库需建这两张表）。①充值档位：`payAmount` 充值（实付）>0、`bonusAmount` 赠送 ≥0、`totalAmount = 两者之和` 由后端算好下发（如充 500 送 100 到账 600），模板名称未删除内唯一（重复 `1002`）；②有效期：`validityMonths` 固定 `1~600` 个月，或 `null` = **长期有效**（不受时间限制、无到期日）；售卡时 `expireTime = buyTime.plusMonths(validityMonths)`，长期为 `null`；③延期规则：模板 `extendMonths` `0~120`（`0` = 不支持，长期模板必须为 0，否则 `1003`），**每张售出的卡限申请一次**；延期时未到期从原到期日顺延、已过期从当前时间顺延 `extendMonths` 个月并写 `extended=1 / extendTime`，已作废 / 长期 / 不可延期 / 已延期过均返回 `1000`；④售卡：`PPO-05` 生成 `orderNo = PC+yyyyMMdd+4 位` 与 `cardNo = CD+yyyyMMdd+4 位`（取号含已删除记录），把模板名称 / 金额 / 有效期 / 可延期月数拍**快照**进订单，之后改模板或停用不影响已售出的卡；只能选启用中模板（否则 `1003`）；关联大客户 `customerId` 可空、传了必须存在（`1003`），电话未填用档案补齐；⑤状态：落库 `status` 只有 `A 生效 / C 已作废`，出参 `displayStatus` 由 `status + expireTime + 当前时间` 推导为 `A 生效中 / E 已过期 / L 长期有效 / C 已作废`（无定时任务），列表筛选 `status` 直接用显示状态 `A/E/L/C` 与展示同口径；⑥作废（`PPO-07`，原因选填、body 可省略，重复作废 `1000`，不可恢复）与删除（`PPO-08` 仅已作废可删，逻辑删除）；订单不提供编辑；已有未删除售卡记录的模板不能删（`1000`，可改为停用，逻辑删除后名称可复用）；⑦出参操作标识：`PrepaidTemplateVO` 带 `usedCount / canEdit / canToggle / canDelete`；`PrepaidOrderVO` 带 `displayStatus / expired / daysLeft / canExtend / canCancel / canDelete`；模板列表 4 个统计卡（总数 / 启用 / 停用 / 长期有效）、2 个筛选项（关键字 / 状态）+ 3 种排序；购买记录 5 个统计卡（总数 / 生效中 / 已过期 / 长期有效 / 累计实收）、关键字 / 显示状态 / 模板（含停用，`PRE-03&includeDisabled=true`）/ 购买日期区间筛选 + 3 种排序；⑧权限：查询对所有登录用户开放；模板维护（新增 / 编辑 / 启停 / 删除）限主管级及以上（`403`），售卡 / 延期 / 作废 / 删除限销售岗（`SALES_STAFF` / `SALES_MANAGER`）或主管级及以上（`403`），菜单「新增储值卡模板」「客户购买储值卡」、路由守卫与按钮显隐同口径；⑨新增 `PrepaidCardDataInitializer`（`@Order(80)`，`app.init-prepaid-card.enabled`，默认开启；模板表空时写 4 个档位、订单表空时写 5 条售卡单覆盖已过期 / 已延期 / 生效中 / 长期 / 已作废）。接口总数 174 → 190 |
| v2.24 | 2026-12-20 | 变更 | STK-01 / STK-03 / §9.4 | **手办列表新增「在库时间」列**：`StockVO` 与 `StockLocationVO` 新增 `inStockDays`（Integer，今天 − 最近入库日期 的自然日差，最小 0，入库时间为空为 `null`），由后端统一算好下发，前端展示「N 天」并按 <30 天绿 / 30~89 天黄 / ≥90 天红着色（仅展示、不落库、无定时任务）；`STK-01` 新增排序值 `OLDEST`（在库最久优先，`lastInboundTime` 升序、无入库时间排最后），页面排序下拉新增「在库最久↓」；库位明细抽屉在「最近入库」下方同时显示「在库 N 天」；不新增接口、不改表结构，接口总数仍 190 |
| v2.25 | 2026-12-20 | 新增 + 改名 | PRE-01~PRE-08 / PPO-01~PPO-08 / PPA-01~PPA-07 / §2 / §13.33~13.35 / §16 | **「预售充值卡」统一更名为「储值卡充值」**（页面 / 菜单 / 接口说明 / 字段文案 / 错误提示全部由「预售卡」改为「储值卡」；接口路径 `/api/prepaid/**` 与表名不变）。①**新增「储值卡售后」页面**（`/prepaid/aftersale`，一级目录第 5 个页面），落库新表 `prepaid_card_flow`（消费扣款 C / 退货回退 T / 退卡结算 F 流水），`prepaid_card_order` 新增 `consumed_amount / returned_amount / refund_type / refund_amount / refund_time / refund_reason / refund_operator` 七列，`status` 新增 `R 已退卡`（`db/schema.sql` 已补建表段与 v2.25 增量说明，老库需执行 ALTER + CREATE TABLE）；②**消费登记** `PPA-05`：按到账面额从余额扣减（含赠送），金额 ≤ 当前余额，生效可用卡才能登记；**退货回退** `PPA-06`：金额 ≤ 已消费未回退金额，退货把消费金额回补卡内（`returned_amount` 累加）；业务时间不早于购卡、不晚于当前；③**退卡口径**（`PrepaidRefundCalculator`，列表 / 试算 / 结算共用）：未消费（净消费 = 0）全额退实付 `payAmount`；已消费按折扣率 `payAmount ÷ totalAmount`（如充 200 送 50 → 8 折）退「剩余余额（到账 − 已消费 + 退货回退）× 折扣率」（保留 2 位）；消费已全部退货回退则回到全额退；已过期 / 已作废 / 已退卡 / 余额为 0 不可退卡（`1000`）；④**退卡试算** `PPA-03` 返回实付 / 赠送 / 到账 / 已消费 / 退货回退 / 净消费 / 剩余余额 / 折扣 / 退卡方式 / 应退金额 / 计算过程与不可退原因；**办理退卡** `PPA-07` 按同一口径重算并落库 `status = R` + `refund_*` + F 流水，退卡为终态（不可作废 / 延期 / 删除 / 重复退卡）；⑤查询（列表 / 统计 / 试算 / 流水）对所有登录用户开放，消费登记 / 退货回退 / 退卡限销售岗或主管级及以上（`403`），菜单「储值卡售后」与 `/prepaid/aftersale` 路由守卫同口径；⑥`PrepaidOrderVO` 新增消费 / 余额 / 折扣 / 应退 / 退卡记录字段与 `canConsume / canRollback / canRefund / refundBlockReason`，购买记录 `PPO-01/02` 同步支持 `status=R` 与已退卡 / 累计退卡金额统计；⑦`PrepaidCardDataInitializer` 补充售后演示（苏晚棠消费 80、退货回退 20；温以宁消费 200）；接口总数 190 → 197 |
| v2.26 | 2026-12-20 | 变更 | SYS-01 / 部署 | **新增 dev / test / prod 三套环境与发布脚本**：`SYS-01` 健康检查出参新增 `env`（`dev` / `test` / `prod`，来自 `application.yml` 的 `app.env`，由 `deploy/env/<env>.env` 的 `APP_ENV` 注入；旧调用方忽略即可，兼容）。新增 `application-test.yml`，完善 `application-prod.yml`（端口 8081 / 8082、独立上传目录与日志、生产关闭 Swagger 与演示数据初始化）；前端构建按环境注入 `VITE_APP_ENV` / `VITE_APP_ENV_LABEL`，登录页与顶栏显示「测试环境 / 生产环境」徽标；`deploy/` 提供 build / deploy / start / stop / status / init-db / smoke / serve（静态托管 + `/api`、`/uploads` 反向代理）。不新增接口，接口总数仍 197 |
| v2.27 | 2026-12-20 | 新增 | DSH-01 / §2 / §17 | **数据概览由写死的演示数据改为读库实时聚合**：新增 `GET /api/dashboard/overview`（`DSH-01`），一次返回首屏全部区块 —— ①顶部 4 张核心指标（在库件数 / 款数 / 成本、今日入库件数 / 单数、待发货单数 / 金额、本月订单数 / 件数 / 销售额，销售额与订单数排除已取消单）；②运营速览 6 项（待入库草稿单、待处理回收单、有效储值卡张数与到账余额、维护中大客户、在售商品）；③近 N 天出入库趋势（`days` 默认 30、`1~365`，已完成单且排除转储调拨，连续日期补 0）；④库存分布（按品牌 / 按仓库两套，有货行按件数降序，缺失归「未填写品牌」/「未分配仓库」）；⑤最新入库记录 6 条（含明细款数与商品摘要）；⑥最新销售订单 6 条（含已取消单，渠道 / 状态文案由后端填好）。数据全部由 `DashboardMapper` 只读 SQL 实时聚合，不缓存、不建统计表；权限限管理员 / 总经理 / 销售主管（其余角色 `403`「只有管理员、总经理或销售主管可以查看数据概览」，前端菜单与路由守卫同口径）。前端 `Dashboard.vue` 重写为与项目一致的白卡片风格（4 KPI + 6 项可跳转运营速览 + ECharts 趋势折线与品牌 / 仓库环形图 + 最新入库 / 最新销售订单两张表，含更新时间、刷新、加载失败重试与响应式布局）。接口总数 197 → 198 |
| v2.28 | 2026-12-20 | 变更（仅前端命名） | ——（仅页面命名，接口不变） | **订单管理菜单下的独立录单页「新增订单」更名为「创建常规销售订单」**：左侧菜单项、路由 `meta.title`（浏览器标签 / 标签页 / 面包屑「订单管理 / 创建常规销售订单」）、页面标题、无权限提示「没有创建常规销售订单的权限」与保存成功提示「创建常规销售订单成功」同步更新；路由 `/order/create` 与接口 `ORD-05 POST /api/orders`（接口名仍为「新增订单」）不变；「所有订单」页内原有的「新增订单」弹窗与按钮保留原名。不新增接口，接口总数仍 198 |
| v2.29 | 2026-12-20 | 新增 | AUC-01~AUC-08 / PRS-01~PRS-08 / §2 / §18 / §19 | **订单管理新增「拍卖订单」与「预售订单」两套单据**：①**拍卖订单**（`auction_order`）记录直播间一口价拍卖 —— 拍品多为二手（`secondHand` + 成色 `MISB / OPENED / DISPLAYED / DAMAGED`，全新强制清空成色），也可全新；一件一单不设明细，`totalAmount = price × quantity` 由后端重算；**只记交易、不扣库存**；复用销售订单状态机 `P 待发货 → S 已发货 → D 已完成`、`P / S` 可取消，仅 `P` 可编辑、`P / X` 可删除；单号 `AU + yyyyMMdd + 4 位`；②**预售订单**（`presale_order`）记录新货预售：`unitPrice × quantity = totalAmount`，客户先付定金 `depositAmount`（>0 且 < 总额）货到后补尾款 `balanceAmount = totalAmount − depositAmount`，全部后端重算；**交期不定、不设时效** —— 无到期 / 失效字段、无定时任务与自动取消逻辑，`arrivalNote` 仅自由文本；状态 `P 待付定金 → A 已付定金 → B 待付尾款 → D 已完成`、`P / A / B` 可取消、`P / X` 可删除；单号 `PS + yyyyMMdd + 4 位`；③两者单号取号均含已删除记录、手填未删除内唯一；新建只强制拍品 / 商品 + 客户姓名（或关联大客户），发货仓库缺省取首个使用中正常仓，收货地址沿用省市区三段 + 门牌号后端拼接；④权限：查询对所有登录用户开放，写操作限销售岗或主管级及以上（`403`），前端菜单「新增拍卖订单」「新增预售订单」与 `/order/auction/create`、`/order/presale/create` 路由守卫同口径，列表操作按钮按 `canEdit / canCancel / canDelete / nextStatus` 渲染；⑤新增 4 个前端页面（拍卖订单列表 `/order/auction/list`、新增拍卖订单 `/order/auction/create`、预售订单列表 `/order/presale/list`、新增预售订单 `/order/presale/create`，新增页 `?id=` 进入编辑），列表含 KPI / 资金概览、筛选、状态流转与详情抽屉；⑥新增 `AuctionOrderDataInitializer`（`@Order(85)`，表空写 4 条拍卖演示单）与 `PresaleOrderDataInitializer`（`@Order(86)`，表空写 5 条预售演示单），开关 `app.init-auction-order.enabled` / `app.init-presale-order.enabled`（dev / test 开、prod 关）。接口总数 198 → 214 |
| v2.30 | 2026-12-22 | 变更 | CUS-01 / CUS-05 / §10.12 / §10.15 | **大客户目录列表隐私口径调整（手机号打码 + 生日只显示年代）**：①`KeyCustomerVO` 新增 `phoneMasked`（打码手机号，保留前 3 后 4，如 `138****8001`；带空格 / `-` / `+86` 前缀先规整再打码）与 `generationText`（年代称呼，按出生年份每 5 年一档：`85后` / `90后` / `95后` / `00后` / `05后` …）；②`CUS-01` 分页查询**不下发明文手机号、完整生日与具体年龄**（`phone / birthday / age` 字段不回传），只返回 `phoneMasked`、`birthdayText`（MM-dd）与 `generationText`；`CUS-05` 详情继续返回完整 `phone`、完整 `birthday` 与 `age`，供「查看」弹窗与编辑回填；③前端大客户目录操作栏新增「查看」按钮与详情弹窗（完整手机号、完整生日、年代、具体年龄、下次生日、地址、成交、备注、建档 / 最近成交时间），列表生日列只显示月日 + 年代（不显示具体岁数），编辑改为先调详情接口回填完整手机号与生日；`CUS-04` 录单下拉仍返回完整手机号（自动带出客户电话），不变；不新增接口，接口总数仍 214 |
| v2.31 | 2026-12-23 | 变更 | AUC-01 / AUC-03~AUC-06 / §18.0~§18.5 | **拍卖订单列表与建单优化（展示图片 + 产品状态多选 + 买家电话打码）**：①`auction_order` 新增 `image_url varchar(500)`（可空，展示图片，复用 `PRO-07 /api/product/upload` 上传，返回 `/uploads/products/...`）与 `product_status varchar(120)`（逗号分隔多选），删除旧单选列 `item_condition`（存量值已迁入 `product_status`；`db/schema.sql` 已改建表段并补 v2.31 增量说明，**老库需执行一次 ALTER + UPDATE + DROP**）；②`AuctionOrderSaveRequest` 删除 `itemCondition`，新增 `imageUrl`（≤500）与 `productStatuses: List<String>`（≤10 项，合法编码 `MISB / OPENED / DISPLAYED / DAMAGED`，非法 `1003`「产品状态不存在：xxx」；二手与全新均可选、可留空，后端 `LinkedHashSet` 去重保序后 `,` 拼接，全空存 `NULL`）—— 不再「全新强制清空」；③`AuctionOrderVO` 新增 `imageUrl`、`productStatuses`（List）、`productStatusTexts`（List，中文名）、`customerPhoneMasked`，删除 `itemCondition / itemConditionText`；④**买家电话脱敏**：公共 `PrivacyUtil.maskPhone`（`KeyCustomerConverter` 同步委托），`AUC-01` 列表 `customerPhone` 恒为 `null` 不序列化、只下发 `customerPhoneMasked`（保留前 3 后 4，如 `138****8001`；`keyword` 仍可搜完整电话），`AUC-04` 详情继续返回完整 `customerPhone` 供前端点「眼睛」查看与编辑回填；⑤`AUC-03` 字典键不变（`conditions` 现为产品状态多选字典，前端多选下拉取用）；⑥前端：拍卖订单列表「拍卖单号」后新增「展示图片」列（缩略图可放大、无图占位），原拍品列里的二手 / 全新与成色拆出独立「产品状态」列多选标签展示，买家列手机号默认打码、点眼睛调详情显示完整号码（再点 / 刷新 / 翻页恢复打码），详情抽屉同步；新增 / 编辑页新增展示图片上传（选关联商品自动带出首图，可更换 / 移除）与产品状态多选下拉，编辑回填与清空同步；⑦`AuctionOrderDataInitializer` 演示数据改为多选状态并给首条带商品图（仅空表首启生效）。不新增接口，接口总数仍 214 |
| v2.32 | 2026-12-24 | 变更 | REC-01 / REC-04~REC-06 / §15.0~§15.5 | **二手商品回收列表优化（改名 + 展示图片 + 客户电话打码）**：①菜单 / 路由标题 / 页标题改名为「二手商品回收列表」（路由 `/recycle/list` 不变）；②`recycle_order` 新增 `image_url varchar(500)`（可空，展示图，复用 `PRO-07 /api/product/upload`；`db/schema.sql` 已同步并补 v2.32 增量说明，老库需执行一次 ALTER）；③`RecycleOrderSaveRequest` 新增 `imageUrl`（≤500）；`RecycleOrderVO` 新增 `imageUrl`、`customerPhoneMasked`，`customerPhone` 仅 `REC-04` 详情返回、`REC-01` 列表不下发恒为 `null`（只给掩码如 `138****8001`，`keyword` 仍可搜完整电话但出参脱敏）；④`REC-05/06` 支持 `imageUrl` 落库与清空；⑤前端列表「回收单号」后新增「展示图片」列（缩略图可放大、无图占位），客户手机号默认打码、点小眼睛调详情查看完整号码（再点 / 刷新 / 翻页恢复打码），详情抽屉与新增 / 编辑页同步展示图片上传与回填；⑥接口总数仍 214 |
| v2.33 | 2026-12-24 | 变更 | STK-01~STK-03 / §9 | **「手办列表」更名为「手办库存列表」**：库存管理菜单项、路由 `meta.title`（面包屑 / 标签页 / 浏览器标题）、工作台「常用入口」快捷跳转与相关文档统一改名，路由 `/stock/figure`、接口路径、字段与业务逻辑均不变；接口总数仍 214 |
| v2.34 | 2026-12-25 | 变更 | PRS-01 / PRS-04 / §19.0 / §19.1 / §19.5 | **预售订单列表客户手机号打码 + 操作栏眼睛查看完整号码**：①`PresaleOrderVO` 新增 `customerPhoneMasked`（复用公共 `PrivacyUtil.maskPhone`），`customerPhone` 仅 `PRS-04` 详情返回、`PRS-01` 列表不下发恒为 `null`（只给掩码如 `138****8001`；`keyword` 仍可搜完整电话，出参脱敏）；`PresaleOrderConverter.toVO(order, canWrite, exposePhone)` 按场景决定是否下发完整号码；②前端预售列表客户列默认显示打码手机号，操作栏最前新增眼睛按钮：点击调 `PRS-04` 取完整号码显示在客户列、再点隐藏（已展开时高亮），刷新 / 翻页 / 搜索恢复打码；无电话客户按钮置灰；查看详情按钮改用文档图标避免与眼睛混淆；③操作栏加宽至 176 并收紧单元格左右留白、各列宽度（1440 / 1280 均无横向滚动），详情抽屉与编辑页仍展示 / 回填完整电话；④不新增接口、不改表结构，接口总数仍 214 |
| v2.35 | 2026-12-25 | 变更 | ORD-01 / ORD-04 / §14.0 / §14.1 / §15.0 / §18.0 / §19.0 | **所有订单列表客户手机号打码；拍卖订单 / 二手商品回收列表 / 所有订单把查看电话的眼睛统一移到操作列**：①`SalesOrderVO` 新增 `customerPhoneMasked`（复用公共 `PrivacyUtil.maskPhone`），`customerPhone` 仅 `ORD-04` 详情返回明文、`ORD-01` 列表不下发恒为 `null`（只给掩码如 `138****8001`；`keyword` 仍可搜完整电话，出参脱敏）；`SalesOrderConverter.toVO(order, exposePhone)` 按场景决定是否下发完整号码，`SalesOrderService` 列表传 `false`、详情传 `true`；②前端「所有订单」客户列默认打码，操作列最前新增眼睛按钮：点击调 `ORD-04` 取完整号码显示在客户列、再点隐藏（已展开时高亮），重新查询 / 翻页恢复打码；无电话客户按钮置灰；编辑弹窗改为等详情返回后回填完整电话，避免保存时把原电话冲空；③拍卖订单（v2.31）与二手商品回收列表（v2.32）的手机号眼睛从「买家 / 客户」列移到操作列最前（列内只保留掩码文本），交互与预售一致；三个列表的「查看详情」按钮统一改用文档图标，避免与眼睛按钮混淆；④操作列加宽至 176 并收紧单元格左右留白与各列宽度（1440 / 1280 均无横向滚动）；详情抽屉与编辑页仍展示 / 回填完整电话；⑤不新增接口、不改表结构，接口总数仍 214 |
| v2.36 | 2026-12-25 | 新增 + 变更 | ORD-01~ORD-08、ORD-10 / PRO-01~PRO-04 / §3.6 / §8 / §14 | **商品新增「建议零售价」；录单带价、可改价，低于零售价走审批**：①`figure_product` 新增 `retail_price decimal(10,2)`（可空，为空不参与低价判定；`FigureProductSaveRequest` 校验 ≥ 0、最多 8 位整数 2 位小数，编辑传 `null` 可清空），`FigureProductVO` / `PRO-01` / `PRO-03` / `PRO-04` 同步增 `retailPrice`，商品列表与新增 / 编辑弹窗可维护；`ProductDataInitializer` 演示商品补零售价；②`sales_order_item` 新增 `retail_price decimal(10,2)` 快照（保存明细时按 `productId` 回查商品档案写入，不信任前端传值），`SalesOrderItemVO` 新增 `retailPrice` / `belowRetail`，判定口径 `retailPrice > 0 && unitPrice < retailPrice`；③**状态机扩展**：`SalesOrderStatus` 新增 `W 待审批` 与 `R 已驳回`；`ORD-05` 新增时任一行低于零售价落 `W`、否则 `P`；`ORD-06` 仅 `P` 可编辑，编辑后出现低价行重新进入 `W` 并清空旧审批留痕；`W` 不可编辑、可取消（`→X`）、可删除；`R` 为终态、可删除；`ORD-07` 通用状态接口不允许 `W→P` / `W→R`（返回 `1000`），`W` 只能取消；`SalesOrderVO` 新增 `approveUserId / approveUserName / approveTime / approveRemark / belowRetail / canApprove`；④**新增 `ORD-10 PUT /api/orders/{id}/approval`**（入参 `SalesOrderApprovalRequest { approved, remark }`）：仅主管级及以上可审批（否则 `403`），仅 `W` 可审批（否则 `1000`），驳回必须填 `remark`（否则 `1003`）；通过 → `P`，驳回 → `R`；写审批人 / 时间 / 意见并追加 `[时间] 审批通过 / 审批驳回：意见` 留痕；⑤`ORD-02` 统计新增 `pendingApproval`（待审批单数），本月订单 / 销售额排除「已取消 + 已驳回」；`ORD-03` 字典补 `W` / `R`；⑥前端：录单（所有订单页新增 / 编辑弹窗 + `/order/create` 独立录单页）选商品自动带出建议零售价作为单价，可直接在单价栏改价，同一商品可多行分别定价；低于零售价时明细区出现红色审批提示，列表标「低于零售价」、待审批单操作列出现「审批通过 / 审批驳回」按钮（驳回必填原因），详情抽屉展示审批信息与建议零售价列；⑦不新增表，接口总数 214 → 215 |
| v2.37 | 2026-12-26 | 新增 | CPN-01~CPN-08 / §2 / §20 | **新增「优惠管理」模块（优惠券）**：左侧菜单「优惠管理」含「创建优惠券」（`/promo/coupon/create`）与「优惠券列表」（`/promo/coupon/list`）两页，落库新表 `promo_coupon`（券规则 / 模板）与 `promo_coupon_issue`（已发到客户的券）。①券类型两种：满减券（门槛 + 满减金额，门槛 0 = 无门槛，满减必须小于门槛）与折扣券（折扣率 0~1 + 最高优惠封顶）；规则文案由后端拼好快照（如「满100减20」「9.5折，最高优惠30元」）；②有效期两种：`FIXED` 固定起止时间（整批共用）与 `DAYS` 发放后 N 天有效（1~3650 天，发放时换算成每张券自己的起止时间）；③创建即发放（`CPN-03`，主管级及以上，单事务）：发放对象可指定客户（`USER`，客户须存在且维护中）或按 6 个预设客群（`GROUP`：`ALL` 全部维护中 / `NO_ORDER` 未成交 / `HAS_ORDER` 有成交 / `RECENT_30` 近30天成交 / `DORMANT` 沉睡90天 / `BIRTHDAY` 本月生日，按大客户档案 + 有效销售订单实时圈定，`CPN-01` 返回人数与示例客户），每人张数 1~99、单次上限 500 张；每张券一行、唯一券码 `CP + yyyyMMdd + 至少 6 位流水`，批次号 `GB + yyyyMMddHHmmss + 4 位随机`，规则与客户资料全部快照；④状态只落库 `U` 未使用 / `D` 已核销 / `V` 已作废，「已过期 `E`」由 `status='U' 且 valid_end < NOW()` 实时推导（无定时任务），列表筛选与统计同口径；⑤核销 `CPN-07`（销售岗或主管级及以上）：校验已核销 / 已作废 / 未生效 / 已过期 / 订单金额未达门槛；优惠金额由后端按快照计算（满减券 = 满减金额；折扣券 = 订单金额 × (1 − 折扣率) 四舍五入到分后受最高优惠封顶，且不超过订单金额），带 `status='U'` 条件更新防并发；⑥作废 `CPN-08`（主管级及以上）：仅未使用且未过期可作废，记录作废人 / 时间 / 原因（选填），终态不可恢复；⑦列表 `CPN-04`（全员）支持券码 / 券名 / 客户姓名 / 手机号 / 核销订单号关键字与券类型 / 展示状态 / 发放方式 / 券规则 id 筛选，手机号列表脱敏（`customerPhone` 不下发，只给 `customerPhoneMasked`）、详情 `CPN-06` 返回完整号码；出参带 `expired / notStarted / canRedeem / canVoid`；统计 `CPN-05` 返回总数 / 未使用 / 已核销 / 已过期 / 已作废 / 累计核销优惠金额；⑧前端：菜单与路由守卫按权限（创建页仅主管级及以上可见）、列表 6 张 KPI 卡 + 筛选 + 表格 + 核销弹窗（订单额未达门槛即时提示并禁用提交）+ 详情抽屉 + 作废确认（原因选填），≤1366 宽自动隐藏「发放信息」列保证 1440 / 1280 无横向滚动；接口总数 215 → 223 |
| v2.38 | 2026-12-27 | 新增 + 变更 | TR-05~TR-08 / INB-*（台账口径）/ §1.6 / §2 / §9 / §9.5 / §13.22 | **转储改为审批流：待审核 `W` → 转储中 `A` → 已转储 `C`，新建 / 审核阶段不动库存，物流岗或管理员点「完成转储」才真正搬库并生成台账**：①数据库 `transfer_order` 新增审批 / 完成 7 列（`approve_user_id / approve_user_name / approve_time / approve_remark / complete_user_id / complete_user_name / complete_time`），`status` 默认改 `W`、取值扩为 `W / A / C / R / X`；旧 `C` 记录回填 `complete_time = transfer_time`、`complete_user_name = operator`（`db/schema.sql` 已改建表段并补 v2.38 增量说明，dev / test / prod 三库已执行）；②`TR-05 POST /api/transfer` 改为**新建转储申请**（主管级及以上）：状态固定 `W`，只读校验源库位库存并**预估** `unitCost / amount / totalCost`，不动库存、不写台账，`message` 改「已提交转储申请，等待审核」；③新增 **`TR-07 PUT /api/transfer/{id}/approve` 审核**（主管级及以上，入参 `TransferApproveRequest { approved, remark? }`）：仅 `W` 可审，通过前再次只读校验源库位库存，`approved=true → A`、`false → R`（驳回必须填 `remark`，否则 `1003`），写审核人 / 时间 / 意见，条件更新防并发；④新增 **`TR-08 PUT /api/transfer/{id}/complete` 完成**（限物流岗 `LOGISTICS_STAFF / LOGISTICS_MANAGER` 或管理级 `ADMIN / GM`，否则 `403`）：仅 `A` 可完成，同一事务 `A → C` + 写完成人 / 时间 + 按实际均价重算明细与整单成本 + 扣减源库位 / 增加目标库位 + 往 `inbound_order` 写 `ZZ…-OUT / -IN` 两条只读台账（`inboundType=T`、`transferId` 指向本单、`inboundTime` = 完成时间）；源库位不足整单回滚；⑤`TR-06 cancel` 按阶段区分：`A` 直接作废（不动库存、不写台账）、`C` 双向回滚并台账置 `X`、`W` 须先审核、`R` / `X` 返回 `1000`；⑥`TransferOrderVO` 新增 7 个审批 / 完成出参字段；`TransferSummaryVO` 新增 `pendingCount` / `inTransitCount`，`month*` 改按 `completeTime` 归属本月（旧数据回退 `transferTime`）且只算 `status=C`；⑦`TR-01 status` 与 `TR-04` 字典扩为五值；⑧前端 `Transfer.vue`：新增审核弹窗（通过 / 驳回，驳回必填原因）、「完成转储」确认（物流岗 / 管理级可见）、五态标签与筛选、详情抽屉审核 / 完成信息区块与预估成本说明、按角色展示权限提示；`role.ts` 新增 `canCompleteTransfer`；⑨接口总数 223 → 225；⑩转储保留库存明细的「最近入库时间」：完成时目标库位新建行沿用源库位 `last_inbound_time`（在库时间不消失），`transfer_item` 新增内部字段 `last_inbound_time` 快照用于作废回滚/源行重建时还原（不下发接口） |
| v2.39 | 2026-12-27 | 新增 + 变更 | LOD-09~LOD-12 / LOD-01~LOD-02 / §1.6 / §2 / §7.2 / §13.27 | **物流单列表改为混合任务列表（销售发货 / 退货确认接收 / 物流单统一管理）**：①数据库 `logistics_order` 新增 `source_type char(1)`（`S` 销售订单 / `T` 转储预留 / 空 = 手工单）、`source_id bigint`、`source_no varchar(40)` 与索引 `idx_source(source_type, source_id)`，`logistics_order_item.product_id` 改为可空；`db/schema.sql` 已补 v2.39 增量说明，dev / test / prod 三库已执行；②新增 **`LOD-09 GET /api/logistics/orders/tasks`** 混合任务分页：`SALE`（销售待发货 `P`）+ `RETURN`（回收 `P/R`）+ `LOGISTICS`（物流单 `C/T/A/X`）三条 `UNION ALL` 在数据库侧分页，统一状态码 `PENDING_SHIP / PENDING_RECEIVE / RECEIVED / C / T / A / X`，来源筛选 `S/R/M`，`canShip / canConfirmReceive` 按当前用户算好，销售行重量按明细 × 商品带盒重量现算、虚拟行手机号只给掩码；③新增 **`LOD-10 GET /api/logistics/orders/tasks/summary`**：`pendingShip / pendingReceive / receivedReturn / created / inTransit / arrived / cancelled / total / monthCreated / monthArrived`；④新增 **`LOD-11 POST /api/logistics/orders/ship`**（物流岗 + 管理级）：销售待发货单一步发货 → 生成物流单（`T` 运输中、`source_type=S`、`source_id / source_no`、明细按销售明细快照、写 `ship_time`）+ 销售单条件更新 `P→S` 写 `ship_time` 并在 `remark` 追加发货留痕，重复发货 / 非待发货 / 并发变化返回 `1000` 并整单回滚；⑤新增 **`LOD-12 POST /api/logistics/orders/returns/{id}/receive`**（物流岗 / 销售岗 / 主管级及以上）：回收单 `P→R` 写 `received_time`，可补录 / 覆盖 `expressCompany / trackingNo`（传 `null` 保持原值、空串清空）；⑥`LogisticsOrderVO` 新增 `sourceType / sourceTypeText / sourceId / sourceNo`，`LogisticsOrderItemVO.productId` 可空；⑦新增结构 `LogisticsTaskVO / LogisticsTaskSummaryVO / LogisticsTaskQuery / LogisticsShipRequest / LogisticsReceiveRequest`；⑧前端 `LogisticsOrderList.vue` 整页改版：5 张统计卡（点击筛选）、来源 / 状态 / 日期筛选、三类行操作（发货物流 / 确认接收 / 确认到达 / 编辑 / 取消 / 删除）与详情抽屉按来源分支、发货物流弹窗（销售单地址 / 收件人 / 运费回填）、确认接收弹窗（补录快递）、编辑弹窗（仅历史已创建单），移除独立「新增物流单」入口；`role.ts` 沿用 `canMaintainLogisticsOrder / canMaintainRecycle`；⑨转储产生物流单暂不实现（当前单仓，`source_type = T` 预留）；⑩接口总数 225 → 229，`LOD-05~08` 保留（页面不再暴露新增入口） |

<!--
新增变更请追加在表格末尾，并把顶部「文档版本 / 最后更新」同步改掉。
模板：
| v1.1 | 2026-11-05 | 新增 | LOG-10 | 新增加油附加费字段 fuelSurcharge，出参新增同名字段 |
| v2.0 | 2026-11-10 | 破坏性 | LOG-08 | destProvince 改名为 destinationProvince，前端需同步 |
-->
