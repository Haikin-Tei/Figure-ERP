# 接口契约（API Contract）

> 适用代码：`server/`（Spring Boot 4.1.2 + MyBatis-Plus）
> 文档版本：**v2.16**
> 最后更新：2026-11-28
> 在线调试：`http://localhost:8080/swagger-ui.html`（字段中文说明与本文一致，本文额外记录了权限、错误码与业务规则）

本文档是前后端之间的**唯一约定来源**。前端按本文对接，后端按本文实现；两者不一致时，以本文为准并立即修正代码或文档。

---

## 0. 维护规则（改后端必读）

**任何触及对外契约的代码改动，必须在同一次提交里更新本文件**，具体三处：

1. §2 接口总览表（增 / 删 / 改行）
2. §3~§11 对应接口详情（共享结构、入参、出参、权限、错误码、示例）
3. §14 变更记录（新增一行，并把顶部「文档版本 / 最后更新」一起改掉）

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
| 跨域 | 允许来源 `http://localhost:5173`、`http://127.0.0.1:5173` |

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
| 新建转储 / 作废转储 | ✓ | ✓ | ✗ |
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

共 **149** 个接口。「权限」列中「登录用户」= 任意已登录账号。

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
| TR-05 | 转储 | POST | `/api/transfer` | 新建转储（一步生效，两端库存同时变动） | 主管级及以上 | `TransferSaveRequest` | `Long` |
| TR-06 | 转储 | PUT | `/api/transfer/{id}/cancel` | 作废转储（两端库存回滚） | 主管级及以上 | `id` | — |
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

菜单：**物流管理 → 物流单列表**。一张单 = 一次发货，记录「包裹在路上」的事实，**不动库存** ——
库存增减仍由出入库单（§9）负责。一张出库单可能拆成多个包裹，一个包裹也可能合并多张出库单的货，
两者是多对多关系，所以单独立表而不是塞进 `inbound_order`（否则「库存」和「运输」两种事实会互相打架）。

落库两张表：

- `logistics_order`：主表（单号 / 供应商 / 运单号 / 状态 / 收发地址 / 件数重量 / 发货到达时间 / 经办人）
- `logistics_order_item`：明细（手办 + 件数），`product_name` / `product_code` / `unit_weight` 为下单时快照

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
- **权限**：查询（`LOD-01`~`LOD-04`）对所有登录用户开放（客服、销售都要查包裹到哪了）；新增 / 编辑 / 状态流转 / 删除只给 **`LOGISTICS_STAFF` / `LOGISTICS_MANAGER` / `ADMIN` / `GM`** 四个角色编码 —— 按角色不按层级，因为物流专员是执行级，但录单发货正是他的日常操作。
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
| productId | Long | 手办商品 ID |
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

---

## 8. 商品（手办）管理接口

手办商品档案：录入图片、长宽高、带盒重量等信息，并提供支持多条件查询的商品列表。图片先通过 `PRO-07` 单独上传，拿到可访问 URL 后随表单一并提交。

**关键业务规则（后端强制）：**

- **带盒重量**：`weightWithBox` 为正整数，单位 **克（g）**，指含外包装盒的总重量；必须 > 0。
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

## 9. 库存管理接口（仓库 / 货架 / 出入库记录 / 转储 / 手办列表）

本节的 WH-* 是「库存管理 → 仓库设置 → 库位管理」页面的仓库档案（`warehouse` 表），SHELF-* 是「货架管理」页面的货架档案（`shelf` 表）。两者构成 `仓库 → 货架 → 库位` 的层级，是后续入库、库位、库存业务的底座主数据，所以放在同一章节。

> 原「区域配置」页面（`area` 表 / AREA-* 接口）已下线：区域这一层不参与业务，货架直接挂在仓库下。老库中的 `area` 表与各表的 `area_id` 列已不再被代码读写，可按需再清理。

INB-* 是「出入库记录」页面的出入库单（`inbound_order` + `inbound_item`），STK-* 是「手办列表」页面的库存（`stock` 表），TR-* 是「转储」页面的库位间转移单（`transfer_order` + `transfer_item`）。

**一张单表两个方向**：`inbound_order.direction` 区分 `IN` 入库 / `OUT` 出库，因此 INB-* 的路径仍叫 `/api/inbound`（表名与历史调用方都在用这个名字），语义则统一为「出入库」。入库沿用两步（`D` 待入库 → 确认 → `C`），出库**一步生效**（保存即 `C` 并扣库存，只有作废）。

**货架在明细行上，一张单可以跨多个货架**：库存唯一键是 `(product_id, warehouse_id, shelf_id)`，同一款手办散落在多层货架上很常见，所以 `shelf_id` 落在 `inbound_item` 上（每行一个落点），`inbound_order.shelf_id` 退化为「整单同货架」的快照。这一点决定了：出库表单的顺序必须是「选仓库 → 选手办（按仓库聚合）→ 选这款手办所在的货架」，而不是先选一个库位再挑货。

**库存不是手工维护的数据**：入库单确认时按明细累加，已入库单作废时按明细回退；出库单保存时按库位均价结转成本并扣减，作废时按单据金额加回；转储在两端库位同时增减。因此 STK-* 只有查询接口。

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
- **转储台账只读**：`transferId` 不为空的记录由 TR-05 自动生成（`ZZ…-OUT` / `ZZ…-IN` 两条），不能单独编辑 / 删除 / 作废，调用返回 `1000` 并提示到转储页处理。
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
| sortBy | String | 否 | QUANTITY | `QUANTITY` 件数降序 / `AMOUNT` 金额降序 / `RECENT` 最近入库优先 / `NAME` 名称升序 |

**规则**

- 只统计 `quantity > 0` 的库存行；按 `product_id` 聚合（`SUM(quantity)` / `SUM(total_cost)` / `COUNT(*)` 作为库位数）。
- 排序与分页在服务端内存里完成：聚合行的排序键是聚合后的别名，统一放 Java 里处理，避免 SQL 别名与关联商品字段混用。
- 商品还在时名称 / 货号 / 品牌 / 图片以**商品档案的当前值**为准（厂商改名后自动同步）；商品已被逻辑删除时退回入库快照，并置 `productDeleted=true`。

**出参**：`Result<PageResult<StockVO>>`

**错误码**：`401`（未登录）、`1003`（`page < 1` 或 `size` 超范围）。

### STK-02 库存统计

`GET /api/stock/summary` · 登录用户 · `StockController#summary`

**出参**：`Result<StockSummaryVO>`，与列表同口径（只算 `quantity > 0`）。

### STK-03 手办的库位明细

`GET /api/stock/{productId}/locations` · 登录用户 · `StockController#locations`

**规则**：返回该手办在各仓库 / 货架上的库存行，按仓库 ID、货架 ID 升序；数量为 0 的行不返回；手办没有任何库存时返回空数组（不报 404）。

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
| status | String | `C` 已转储 / `X` 已作废（见 §13.22） |
| statusText | String | 后端翻译好的状态文案 |
| totalQuantity | Integer | 明细件数合计，**后端按明细重算** |
| totalCost | BigDecimal | 明细成本合计（按源库位加权均价结转） |
| itemCount | Integer | 明细行数（几款手办） |
| productSummary | String | 手办摘要，如「初音未来 雪未来 1/7 手办 等 2 款」 |
| transferTime | String | 转储时间（ISO-8601） |
| operator | String | 经办人，新建时默认当前登录用户姓名 |
| remark | String | 转储原因，可空 |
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
| unitCost | BigDecimal | 结转单位成本（源库位加权均价），后端计算 |
| amount | BigDecimal | 小计成本 = 数量 × 单位成本，后端计算 |
| remark | String | 明细备注，可空 |
| sortNo | Integer | 排序号 |

**`TransferSummaryVO`（统计卡）**：`totalCount`（转储单总数，全量含已作废）/ `monthCount`（本月已转储单数）/ `monthQuantity`（本月已转储件数）/ `monthCost`（本月已转储成本）。

> `month*` 只算 `status = C` 且 `transferTime` 落在当前自然月的单据，作废单不计入 —— 否则「转错了再作废」会把统计冲高。

**关键业务规则（后端强制）：**

- **单号**：`transferNo` 留空时后端按 `ZZ + yyyyMMdd + 4 位序号` 自动生成（如 `ZZ202611100001`），当天从 `0001` 递增、撞号自动往后找；手填则在未删除记录内唯一，重复返回 `1002`。
- **一步生效，没有草稿**：新建时立刻校验源库位库存、改掉两端库存，状态直接落 `C`。填错了只能作废（作废会把两端反向回滚），**不提供编辑 / 删除接口**。
- **源与目标必须不同**：同仓库 + 同货架（含都为空的「未指定货架」）会被挡下，返回 `1003`。
- **仓库 / 货架校验**：源与目标仓库都必须存在（`1001`）；货架可空，填了就必须属于对应仓库（`1001` / `1003`）。
- **明细**：至少一条（`1003`）；同一张单里同一款手办只能出现一次（`1003`）；`quantity` ≥ 1（`1003`）；每款手办在源库位必须有足够库存，否则 `1000`「源库位只有 N 件，不够转储 M 件」并整单回滚。
- **成本结转**：按源库位当前加权均价结转；整行转完直接带走该行全部成本，转部分时按比例保留 2 位，避免除不尽挂几分钱在空行上。
- **自动写两条台账**：成功后往 `inbound_order` 写 `ZZ…-OUT` / `ZZ…-IN` 两条只读记录（`direction=OUT` / `IN`，`inboundType=T`，`transferId` 指向本单），让「出入库记录」页一屏看到全部库存变动。这两条不能单独改 / 删 / 作废，作废要走 TR-06。
- **作废双向回滚**：目标库位先减（不够减则整单拦下）、源库位再加，同时把台账两条置为 `X`；重复作废返回 `1000`。
- **权限**：查询 / 详情 / 统计 / 字典——任意登录用户；新建 / 作废——主管级及以上。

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
| status | String | 否 | — | `C` / `X` | 状态 |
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
    "monthCount": 3,
    "monthQuantity": 45,
    "monthCost": 21600.00
  }
}
```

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
      { "code": "C", "label": "已转储" },
      { "code": "X", "label": "已作废" }
    ]
  }
}
```

**错误码**：`401`。

### TR-05 新建转储

`POST /api/transfer` · 主管级及以上 · `TransferController#create`

**入参（Body，`TransferSaveRequest`）**

| 字段 | 类型 | 必填 | 默认 | 约束 | 说明 |
|---|---|---|---|---|---|
| transferNo | String | 否 | 自动生成 | ≤50，未删除内唯一 | 留空按 `ZZ + 日期 + 序号` 生成 |
| fromWarehouseId | Long | **是** | — | 必须存在 | 源仓库 |
| fromShelfId | Long | 否 | — | 须与源仓库一致 | 源货架；空 = 未指定货架那一层 |
| toWarehouseId | Long | **是** | — | 必须存在，且不能与源完全相同 | 目标仓库 |
| toShelfId | Long | 否 | — | 须与目标仓库一致 | 目标货架 |
| transferTime | String | 否 | 当前时间 | ISO-8601 | 转储时间 |
| operator | String | 否 | 当前登录用户姓名 | ≤50 | 经办人 |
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

**出参**：`Result<Long>`，`data` 为新建的转储单 id；状态固定为 `C` 已转储。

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
| 1000 | 「xxx」在源库位只有 N 件，不够转储 M 件 | 超量（整单回滚） |
| 1002 | 转储单号已存在：ZZ2026… | 手填单号重复 |

### TR-06 作废转储

`PUT /api/transfer/{id}/cancel` · 主管级及以上 · `TransferController#cancel`

**规则**：`C` → `X`，同时回滚两端库存并作废台账：

1. 校验目标库位仍有足够的货（被别人出库了就先拦下，返回 `1000`）；
2. 目标库位按明细数量与成本扣回；
3. 源库位按原金额加回（没有该行就新建）；
4. 把 `ZZ…-OUT` / `ZZ…-IN` 两条台账批量置为 `X`。

重复作废返回 `1000`「该转储单已经作废，无需重复操作」。

**出参**：`Result<Void>`，`message` 为「已作废」。

**错误码**

| code | message | 场景 |
|---|---|---|
| 401 | 见 §1.1 | 未登录 |
| 403 | 没有权限作废转储单，请联系管理员或主管 | 执行级账号 |
| 1000 | 该转储单已经作废，无需重复操作 | 状态已是 `X` |
| 1000 | 「xxx」在目标库位只剩 N 件，不够退回 M 件 | 目标货已被出库 |
| 1001 | 转储单不存在或已被删除 | id 无效 |

---

## 10. 目录维护接口（作品目录 / 厂商目录 / 供应商目录）

> 页面入口：左侧菜单 → **目录维护**，下含「作品目录及维护」（§10.1~§10.5 + ACG-01~ACG-12）、「厂商目录维护」（§10.6~§10.8 + MFG-01~MFG-10）与「供应商目录维护」（§10.9~§10.11 + SUP-01~SUP-09）。大客户仍是占位页，暂未接入接口。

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
| C | 已转储 | 两端库存已变动，计入本月转储统计 | ✅ |
| X | 已作废 | 两端库存已回滚，台账两条一并作废 | ❌ |

> 转储一步生效，没有草稿态，所以只有「已转储 / 已作废」两个值。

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

### 13.28 员工信息变更单状态 `status`

`sys_user_change.status` 专用，复用 P/A/R/C 四个字母，但**不是** §13.18 的请假 / 加班状态。

| code | 文案 | 含义 | 可做的操作 |
|---|---|---|---|
| P | 待审批 | 人事专员已提交，员工档案尚未改动 | 主管通过 / 驳回、申请人撤销 |
| A | 已通过 | `afterData` 已写回员工档案 | 只读（终态） |
| R | 已驳回 | 员工档案未改动 | 只读（终态） |
| C | 已撤销 | 申请人主动撤回，员工档案未改动 | 只读（终态） |

流转：`P → A / R / C`，**单向不可回退**。

---

## 14. 变更记录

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

<!--
新增变更请追加在表格末尾，并把顶部「文档版本 / 最后更新」同步改掉。
模板：
| v1.1 | 2026-11-05 | 新增 | LOG-10 | 新增加油附加费字段 fuelSurcharge，出参新增同名字段 |
| v2.0 | 2026-11-10 | 破坏性 | LOG-08 | destProvince 改名为 destinationProvince，前端需同步 |
-->
